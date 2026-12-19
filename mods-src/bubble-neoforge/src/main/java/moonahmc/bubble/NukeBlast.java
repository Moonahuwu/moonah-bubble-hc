package moonahmc.bubble;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The nuke (nuke creepers, /bubble nuke, Lucky Blocks): a crater with shockwaves running out from it and a scorched rim,
 * the same shape as Oritech's large reactor explosion, which this used to set off. That one did it all in one tick:
 * every removed block searched the whole blast for entities and hurt them again, fired a break event and could load or
 * generate chunks, which froze servers and games. This makes the same shape but keeps everything smooth:
 * <ul>
 * <li>it works for a few milliseconds a tick (BubbleConfig.Nuke.msPerTick) and carries on next tick, so the server
 * keeps its 20 ticks a second and the crater visibly grows outwards over a few seconds;</li>
 * <li>one chunk section at a time, nearest first, so each section changes once (a game rebuilds it once), and sections
 * of only air are skipped; it can stop after any 16x16 layer of a section when its time is up;</li>
 * <li>entities are hurt once per ball of the blast, not once per block;</li>
 * <li>only chunks that are already loaded: it never loads or generates terrain, and a wave that reaches the edge of
 * the loaded world stops there;</li>
 * <li>no break events, no drops, no neighbour shape updates (as Oritech's own flags); light is worked out on
 * Minecraft's own light thread as usual.</li>
 * </ul>
 * Without Oritech it is the same (only its sound is missing).
 */
final class NukeBlast {
	/**
	 * One ball of the blast, at block (x, y, z). Blocks within r go (if they're no more blast resistant than power), the
	 * ones near the edge only partly, and the rim out to r + rim gets scorched. remove = false: scorch only (where a wave
	 * runs out). dist: from the middle of the blast, which is also when it happens.
	 */
	private record Ball(int x, int y, int z, int r, float power, int rim, boolean remove, double dist) {
		boolean touches(int x0, int y0, int z0) {
			int reach = r + rim;
			return x + reach >= x0 && x - reach <= x0 + 15 && y + reach >= y0 && y - reach <= y0 + 15 && z + reach >= z0 && z - reach <= z0 + 15;
		}
	}

	private static final List<NukeBlast> ACTIVE = new ArrayList<>();
	private static final ResourceLocation ORITECH_SOUND = ResourceLocation.fromNamespaceAndPath("oritech", "nuke_explosion");
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	/** As Oritech: tell the players' games, don't update neighbours' shapes, no drops. */
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

	private final ServerLevel level;
	private final BlockPos center;
	private final String what;
	private final long seed;
	private final int size;
	private final boolean scorch;
	/** Nearest first. */
	private final Ball[] balls;
	/** Chunk section keys (SectionPos.asLong), nearest first. */
	private final long[] sections;
	private int nextSection;
	/** The next layer of sections[nextSection] to do (15 = its top), -1 = not started; and the balls that reach it. */
	private int layer = -1;
	private List<Ball> near;
	/** Balls before this one have hurt what was in them. */
	private int nextBall;
	private int removed;
	private int scorched;
	private final long startNanos = System.nanoTime();
	private long busyNanos;
	/** Working out the shape (when it goes off), this tick's share, and the most it took in any one tick. */
	private final long planNanos;
	private long tickNanos;
	private long maxTickNanos;

	private NukeBlast(ServerLevel level, BlockPos center, BubbleConfig.Nuke cfg, String what) {
		this.level = level;
		this.center = center.immutable();
		this.what = what;
		this.size = cfg.size;
		this.scorch = cfg.scorch;
		RandomSource rnd = level.random;
		this.seed = rnd.nextLong();
		long planStart = System.nanoTime();

		// Oritech's shape: a crater (size + 7, breaks anything up to blast resistance 200), then size / 2 + 3 waves
		// running out roughly flat, each a chain of balls one block smaller every time, shrinking twice as fast through
		// ground that takes more power to break than a ball of that size has.
		List<Ball> list = new ArrayList<>();
		list.add(new Ball(center.getX(), center.getY(), center.getZ(), size + 7, 200f, 3, true, 0));
		int rays = size / 2 + 3;
		double step = Math.PI * 2 / rays;
		for (int i = 0; i < rays; i++) {
			double angle = i * step + (rnd.nextFloat() - 0.5) * step / 2;
			Vec3 dir = new Vec3(Math.cos(angle) + jitter(rnd), jitter(rnd), Math.sin(angle) + jitter(rnd));
			BlockPos at = center.offset(0, rnd.nextIntBetweenInclusive(-size / 2, size / 2), 0);
			int last = size;
			int shrink = 1;
			while (true) {
				int r = last - shrink;
				if (r <= 1) {
					break;
				}
				Vec3 offset = dir.scale(r);
				at = at.offset(BlockPos.containing(offset));
				if (!loaded(at)) {
					break; // the loaded world ends here: never load or generate chunks for a blast
				}
				float power = r * 3f;
				if (resistance(at, r, power) > (double) r * r * r * 3) {
					shrink = 2;
				}
				last = r;
				list.add(new Ball(at.getX(), at.getY(), at.getZ(), r, power, 3, true, Math.sqrt(at.distSqr(center))));
				if (r - shrink <= 1) {
					// where the wave runs out, the ground around it is scorched
					BlockPos tip = at.offset(BlockPos.containing(offset.scale(3)));
					if (loaded(tip)) {
						list.add(new Ball(tip.getX(), tip.getY(), tip.getZ(), 0, 0f, 8, false, Math.sqrt(tip.distSqr(center))));
					}
				}
			}
		}
		list.sort(Comparator.comparingDouble(Ball::dist));
		this.balls = list.toArray(new Ball[0]);

		// every chunk section a ball reaches, in loaded chunks and inside the world's height, nearest first
		LongOpenHashSet keys = new LongOpenHashSet();
		int minSection = level.getMinSection();
		int maxSection = level.getMaxSection() - 1;
		for (Ball b : balls) {
			int reach = b.r() + b.rim();
			for (int sx = (b.x() - reach) >> 4; sx <= (b.x() + reach) >> 4; sx++) {
				for (int sz = (b.z() - reach) >> 4; sz <= (b.z() + reach) >> 4; sz++) {
					if (level.getChunkSource().getChunkNow(sx, sz) == null) {
						continue;
					}
					for (int sy = Math.max(minSection, (b.y() - reach) >> 4); sy <= Math.min(maxSection, (b.y() + reach) >> 4); sy++) {
						keys.add(SectionPos.asLong(sx, sy, sz));
					}
				}
			}
		}
		long[] all = keys.toLongArray();
		Long[] boxed = new Long[all.length];
		for (int i = 0; i < all.length; i++) {
			boxed[i] = all[i];
		}
		Arrays.sort(boxed, Comparator.comparingDouble(k -> {
			double dx = (SectionPos.x(k) << 4) + 8 - center.getX();
			double dy = (SectionPos.y(k) << 4) + 8 - center.getY();
			double dz = (SectionPos.z(k) << 4) + 8 - center.getZ();
			return dx * dx + dy * dy + dz * dz;
		}));
		this.sections = new long[boxed.length];
		for (int i = 0; i < boxed.length; i++) {
			sections[i] = boxed[i];
		}
		planNanos = System.nanoTime() - planStart;
		busyNanos += planNanos;
	}

	static void init() {
		NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
		NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> ACTIVE.clear());
	}

	/** Sets one off at pos (it starts this tick and carries on over the next few seconds). */
	static void start(ServerLevel level, BlockPos pos, String what) {
		BubbleConfig.Nuke cfg = BubbleServer.config != null && BubbleServer.config.nuke != null ? BubbleServer.config.nuke : new BubbleConfig.Nuke();
		NukeBlast blast = new NukeBlast(level, pos, cfg, what);
		ACTIVE.add(blast);
		double x = pos.getX() + 0.5;
		double y = pos.getY() + 0.5;
		double z = pos.getZ() + 0.5;
		var sound = BuiltInRegistries.SOUND_EVENT.getOptional(ORITECH_SOUND);
		if (sound.isPresent()) {
			level.playSound(null, x, y, z, sound.get(), SoundSource.BLOCKS, 30f, 1f);
		} else {
			level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 30f, 0.5f);
			level.playSound(null, x, y, z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.BLOCKS, 30f, 0.6f);
		}
		blast.particles(x, y, z, 6, cfg.size / 2.0);
		Bubble.LOG.info("{} went off at {} {} {} in {}: {} balls over {} chunk sections", what, pos.getX(), pos.getY(), pos.getZ(),
				level.dimension().location(), blast.balls.length, blast.sections.length);
	}

	static int active() {
		return ACTIVE.size();
	}

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		int ms = BubbleServer.config != null && BubbleServer.config.nuke != null ? BubbleServer.config.nuke.msPerTick : 10;
		long end = System.nanoTime() + ms * 1_000_000L;
		for (NukeBlast b : ACTIVE) {
			b.tickNanos = 0;
		}
		// several at once share the time, a section each in turn
		boolean any = true;
		while (any && System.nanoTime() < end) {
			any = false;
			for (NukeBlast b : ACTIVE) {
				if (b.level.getServer().getLevel(b.level.dimension()) != b.level) {
					b.nextSection = b.sections.length; // that world is gone (a new run)
					b.nextBall = b.balls.length;
					continue;
				}
				long t = System.nanoTime();
				any |= b.step(end);
				long dt = System.nanoTime() - t;
				b.busyNanos += dt;
				b.tickNanos += dt;
			}
		}
		for (NukeBlast b : ACTIVE) {
			b.maxTickNanos = Math.max(b.maxTickNanos, b.tickNanos);
		}
		ACTIVE.removeIf(NukeBlast::finished);
	}

	/**
	 * Does (some of) one chunk section and hurts whatever the blast has reached. Past the deadline it stops after the
	 * layer it's on and carries on from there next time. false = nothing left to do.
	 */
	private boolean step(long deadline) {
		if (nextSection < sections.length) {
			long key = sections[nextSection];
			if (!section(key, deadline)) {
				return true; // out of time partway through this section
			}
			nextSection++;
			double dx = (SectionPos.x(key) << 4) + 8 - center.getX();
			double dy = (SectionPos.y(key) << 4) + 8 - center.getY();
			double dz = (SectionPos.z(key) << 4) + 8 - center.getZ();
			double front = Math.sqrt(dx * dx + dy * dy + dz * dz) - 8;
			while (nextBall < balls.length && balls[nextBall].dist() <= front) {
				hurt(balls[nextBall++]);
			}
			return true;
		}
		while (nextBall < balls.length) {
			hurt(balls[nextBall++]);
		}
		return false;
	}

	private boolean finished() {
		if (nextSection < sections.length || nextBall < balls.length) {
			return false;
		}
		Bubble.LOG.info("{} at {} {} {} is done: {} blocks gone, {} scorched, {} s, {} ms of server time ({} ms working out the shape, "
				+ "at most {} ms in a tick after that)", what, center.getX(), center.getY(), center.getZ(), removed, scorched,
				String.format("%.1f", (System.nanoTime() - startNanos) / 1e9), busyNanos / 1_000_000, planNanos / 1_000_000,
				maxTickNanos / 1_000_000);
		return true;
	}

	/**
	 * Works out and makes the changes in one chunk section, a 16x16 layer at a time from the top down (so fire lands on
	 * what's left). false = the deadline passed before the bottom layer: call again to carry on.
	 */
	private boolean section(long key, long deadline) {
		int sx = SectionPos.x(key);
		int sy = SectionPos.y(key);
		int sz = SectionPos.z(key);
		LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
		if (chunk == null) {
			layer = -1; // unloaded since: leave it
			near = null;
			return true;
		}
		LevelChunkSection sec = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
		int x0 = sx << 4;
		int y0 = sy << 4;
		int z0 = sz << 4;
		if (layer < 0) {
			if (sec.hasOnlyAir()) {
				return true; // nothing to break or scorch
			}
			near = new ArrayList<>();
			for (Ball b : balls) {
				if (b.touches(x0, y0, z0)) {
					near.add(b);
				}
			}
			if (near.isEmpty()) {
				near = null;
				return true;
			}
			layer = 15;
		}
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		while (layer >= 0) {
			int y = y0 + layer;
			for (int z = z0; z < z0 + 16; z++) {
				for (int x = x0; x < x0 + 16; x++) {
					BlockState state = sec.getBlockState(x & 15, y & 15, z & 15);
					if (state.isAir()) {
						continue;
					}
					// 2 = goes, 1 = scorched rim, 0 = untouched
					int verdict = 0;
					float power = 0;
					for (Ball b : near) {
						long dx = x - b.x();
						long dy = y - b.y();
						long dz = z - b.z();
						long d2 = dx * dx + dy * dy + dz * dz;
						long r2 = (long) b.r() * b.r();
						if (b.remove() && d2 <= r2) {
							// the outer half of a ball only partly goes (Oritech's ragged edge): the rest is scorched
							double removal = (d2 - r2 / 2.0) / r2;
							if (rand(x, y, z, 1 + b.r()) < removal - 0.2) {
								verdict = Math.max(verdict, 1);
							} else {
								verdict = 2;
								power = Math.max(power, b.power());
							}
						} else if (d2 <= (long) (b.r() + b.rim()) * (b.r() + b.rim())) {
							verdict = Math.max(verdict, 1);
						}
					}
					if (verdict == 0) {
						continue;
					}
					p.set(x, y, z);
					if (verdict == 2) {
						if (state.getDestroySpeed(level, p) >= 0 && state.getBlock().getExplosionResistance() <= power) {
							level.setBlock(p, AIR, FLAGS);
							removed++;
							continue;
						}
						continue; // too tough for this ball: it stays as it is
					}
					if (scorch && state.getDestroySpeed(level, p) >= 0) {
						BlockState burnt = scorched(state, x, y, z);
						if (burnt != null) {
							level.setBlock(p, burnt, FLAGS);
							scorched++;
							BlockPos up = p.above();
							if (rand(x, y, z, 99) > 0.97f && level.getBlockState(up).canBeReplaced()) {
								level.setBlock(up, Blocks.FIRE.defaultBlockState(), FLAGS);
							}
						}
					}
				}
			}
			layer--;
			if (layer >= 0 && System.nanoTime() > deadline) {
				return false;
			}
		}
		layer = -1;
		near = null;
		return true;
	}

	/** What a block on the rim turns into (Oritech's rules: closer to the middle is more burnt), or null for unchanged. */
	private BlockState scorched(BlockState state, int x, int y, int z) {
		double distSq = center.distSqr(new BlockPos(x, y, z));
		double maxDist = (double) size * size;
		double varied = distSq / (maxDist * maxDist) * 8.0 * (rand(x, y, z, 7) * 0.6 - 0.3 + 1.0);
		float a = rand(x, y, z, 11);
		float b = rand(x, y, z, 13);
		if (state.is(BlockTags.LOGS)) {
			return varied < 0.4 ? AIR : a < 0.8f ? Blocks.BASALT.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
		}
		if (state.is(BlockTags.LEAVES)) {
			return varied < 0.6 || a <= 0.4f ? AIR : Blocks.MANGROVE_ROOTS.defaultBlockState();
		}
		if (state.is(BlockTags.SAPLINGS) || state.is(Blocks.SHORT_GRASS)) {
			return varied < 0.5 || a <= 0.4f ? AIR : Blocks.DEAD_BUSH.defaultBlockState();
		}
		if (state.is(Blocks.GRASS_BLOCK)) {
			if (b > 0.7f) {
				return null;
			}
			if (varied < 0.3) {
				return a > (varied < 0.05 ? 0.5f : 0.2f) ? Blocks.TUFF.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
			}
			return varied < 0.55 ? (a > 0.1f ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState()) : Blocks.DIRT.defaultBlockState();
		}
		if (state.is(Blocks.DIRT)) {
			if (b > 0.1f || varied >= 0.65) {
				return null;
			}
			if (varied < 0.15) {
				return a > 0.6f ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
			}
			if (varied < 0.3) {
				return a > 0.3f ? Blocks.TUFF.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
			}
			return a > 0.2f ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.TUFF.defaultBlockState();
		}
		if (state.is(BlockTags.BASE_STONE_OVERWORLD)) {
			if (varied >= 0.7) {
				return null;
			}
			if (varied < 0.3) {
				return a > 0.5f ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
			}
			if (varied < 0.5) {
				return a > 0.3f ? Blocks.STONE.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
			}
			return a > 0.2f ? Blocks.GRANITE.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
		}
		if (state.is(BlockTags.SAND) || state.is(Blocks.SANDSTONE)) {
			if (varied > 0.8) {
				return null;
			}
			return varied < 0.2 ? (a > 0.7f ? Blocks.SANDSTONE.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState()) : Blocks.GLASS.defaultBlockState();
		}
		return null;
	}

	/** Hurts what's in a ball, once (Oritech's damage: lethal near the middle of a big ball, less further out). */
	private void hurt(Ball b) {
		if (b.r() <= 0) {
			return;
		}
		if (b.r() >= 6 && b.dist() > 0) {
			particles(b.x() + 0.5, b.y() + 0.5, b.z() + 0.5, 1, b.r() / 3.0);
		}
		AABB box = new AABB(b.x() - b.r(), b.y() - b.r(), b.z() - b.r(), b.x() + b.r() + 1, b.y() + b.r() + 1, b.z() + b.r() + 1);
		DamageSource source = level.damageSources().explosion(null, null);
		double r2 = (double) b.r() * b.r();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
				EntitySelector.LIVING_ENTITY_STILL_ALIVE.and(EntitySelector.NO_CREATIVE_OR_SPECTATOR))) {
			double d2 = Math.max(1, e.distanceToSqr(b.x() + 0.5, b.y() + 0.5, b.z() + 0.5));
			e.hurt(source, (float) Math.min(1_000_000, r2 * r2 / d2));
		}
	}

	/** Big explosion puffs, seen from far away (normal particles only reach players within 32 blocks). */
	private void particles(double x, double y, double z, int count, double spread) {
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(x, y, z) < 256 * 256) {
				level.sendParticles(player, ParticleTypes.EXPLOSION_EMITTER, true, x, y, z, count, spread, spread / 2, spread, 0);
			}
		}
	}

	/** How much blast resistance a ball would have to get through (sampled every few blocks; only loaded chunks). */
	private double resistance(BlockPos at, int r, float power) {
		int s = Math.max(1, r / 6);
		double total = 0;
		long r2 = (long) r * r;
		for (int dx = -r; dx <= r; dx += s) {
			for (int dy = -r; dy <= r; dy += s) {
				for (int dz = -r; dz <= r; dz += s) {
					if ((long) dx * dx + (long) dy * dy + (long) dz * dz > r2) {
						continue;
					}
					BlockState state = peek(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					if (!state.isAir()) {
						float res = state.getBlock().getExplosionResistance();
						if (res <= power) {
							total += res * s * s * s;
						}
					}
				}
			}
		}
		return total;
	}

	private BlockState peek(int x, int y, int z) {
		if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) {
			return AIR;
		}
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		return chunk == null ? AIR : chunk.getSection(chunk.getSectionIndex(y)).getBlockState(x & 15, y & 15, z & 15);
	}

	private boolean loaded(BlockPos pos) {
		return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
	}

	private static double jitter(RandomSource rnd) {
		return rnd.nextFloat() * 0.15 - 0.075;
	}

	/** 0..1, the same every time for this blast and block (so it doesn't matter which order the sections go in). */
	private float rand(int x, int y, int z, int salt) {
		long h = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ salt * 0x27D4EB2F165667C5L;
		h = (h ^ (h >>> 33)) * 0xFF51AFD7ED558CCDL;
		h = (h ^ (h >>> 33)) * 0xC4CEB9FE1A85EC53L;
		h ^= h >>> 33;
		return (h >>> 40) / (float) (1 << 24);
	}
}
