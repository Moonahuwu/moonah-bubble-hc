package moonahmc.bubble;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.joml.Vector3f;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The TUFFium Sword's right-click (1.53.0), a molten take on Cataclysm's Ceraunus wave: hold to charge, let go, and a
 * fan of erupting magma, netherrack and glowing TUFFium rolls out in front of you (a full ring if you're sneaking),
 * burning, hurting and throwing up whatever it passes. Two Molten Golems (friendly iron golems wreathed in fire) climb
 * out beside you and fight for you for 30 seconds: they go after what you hit and what hits you, set what they hit on
 * fire, and drop nothing.
 */
public final class MoltenSurge {
	public static final int COOLDOWN = 20 * 20, GOLEM_LIFE = 30 * 20, MIN_CHARGE = 8;
	private static final String GOLEM_TAG = "bubble_molten_golem", PILLAR_TAG = "bubble_molten_pillar";
	/** The eruption displays that are meant to exist right now (any other one, e.g. saved by a restart, is dropped). */
	private static final Set<UUID> liveDisplays = new HashSet<>();
	private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(0.85f, 0.12f, 0.05f), 1.6f);
	private static final DustParticleOptions ORANGE = new DustParticleOptions(new Vector3f(1f, 0.45f, 0.08f), 1.2f);

	private static final List<Wave> waves = new ArrayList<>();
	private static final List<Pillar> pillars = new ArrayList<>();
	/** Live Molten Golems: golem -> owner, and when they go. */
	private static final Map<UUID, Golem> golems = new HashMap<>();

	private record Golem(UUID owner, long until, ServerLevel level) {
	}

	private static final class Wave {
		final ServerLevel level;
		final UUID owner;
		final Vec3 origin;
		final float yaw, half, maxR, damage;
		final Set<Integer> hit = new HashSet<>();
		int r;

		Wave(ServerLevel level, UUID owner, Vec3 origin, float yaw, float half, float maxR, float damage) {
			this.level = level;
			this.owner = owner;
			this.origin = origin;
			this.yaw = yaw;
			this.half = half;
			this.maxR = maxR;
			this.damage = damage;
		}
	}

	private record Pillar(Display.BlockDisplay display, long born, float height, float spin) {
	}

	private MoltenSurge() {
	}

	// ------------------------------------------------------------------ casting

	/** Called by the sword on release (server side). charge 0..1. */
	static void cast(ServerPlayer p, float charge, boolean ring) {
		ServerLevel level = p.serverLevel();
		float maxR = ring ? 6 + 3 * charge : 8 + 7 * charge;
		float half = ring ? 180 : 50;
		waves.add(new Wave(level, p.getUUID(), p.position(), p.getYRot(), half, maxR, 10 + 10 * charge));
		level.playSound(null, p.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7f, 0.5f);
		level.playSound(null, p.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1f, 0.6f);
		level.sendParticles(ParticleTypes.LAVA, p.getX(), p.getY() + 0.2, p.getZ(), 14, 0.6, 0.1, 0.6, 0.2);
		summonGolems(p);
	}

	private static void summonGolems(ServerPlayer p) {
		// one pair per player: the old pair goes when a new one comes
		golems.entrySet().removeIf(e -> {
			if (!e.getValue().owner().equals(p.getUUID())) {
				return false;
			}
			Entity g = e.getValue().level().getEntity(e.getKey());
			if (g != null) {
				poof(g);
			}
			return true;
		});
		ServerLevel level = p.serverLevel();
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		for (int side = -1; side <= 1; side += 2) {
			double x = p.getX() + Math.cos(yaw) * 2.2 * side - Math.sin(yaw) * 0.8;
			double z = p.getZ() + Math.sin(yaw) * 2.2 * side + Math.cos(yaw) * 0.8;
			Integer gy = ground(level, x, p.getY(), z);
			IronGolem g = EntityType.IRON_GOLEM.create(level);
			if (g == null) {
				continue;
			}
			g.moveTo(x, gy == null ? p.getY() : gy, z, p.getYRot(), 0);
			g.setPlayerCreated(true);
			g.setCustomName(Component.literal("Molten Golem").withStyle(ChatFormatting.RED));
			g.addTag(GOLEM_TAG);
			g.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, GOLEM_LIFE + 40, 0, false, false));
			g.setRemainingFireTicks(80);
			golems.put(g.getUUID(), new Golem(p.getUUID(), level.getGameTime() + GOLEM_LIFE, level));
			level.addFreshEntity(g);
			level.sendParticles(ParticleTypes.LAVA, g.getX(), g.getY() + 0.5, g.getZ(), 10, 0.5, 0.4, 0.5, 0.1);
			level.sendParticles(RED, g.getX(), g.getY() + 1, g.getZ(), 30, 0.6, 1, 0.6, 0);
		}
		level.playSound(null, p.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.PLAYERS, 1f, 0.6f);
	}

	private static void poof(Entity g) {
		if (g.level() instanceof ServerLevel sl) {
			sl.sendParticles(ParticleTypes.LARGE_SMOKE, g.getX(), g.getY() + 1.2, g.getZ(), 20, 0.5, 0.8, 0.5, 0.02);
			sl.sendParticles(ParticleTypes.LAVA, g.getX(), g.getY() + 1, g.getZ(), 8, 0.4, 0.6, 0.4, 0.1);
			sl.playSound(null, g.blockPosition(), SoundEvents.LAVA_EXTINGUISH, SoundSource.NEUTRAL, 0.8f, 0.8f);
		}
		g.discard();
	}

	public static boolean isGolem(Entity e) {
		return e.getTags().contains(GOLEM_TAG);
	}

	/** The top of the solid ground near (x, y, z): the block you'd stand on, as the y of its top face. */
	private static Integer ground(ServerLevel level, double x, double y, double z) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int bx = Mth.floor(x), bz = Mth.floor(z), by = Mth.floor(y);
		for (int dy = 3; dy >= -5; dy--) {
			m.set(bx, by + dy, bz);
			BlockState s = level.getBlockState(m);
			if (s.blocksMotion() && !level.getBlockState(m.above()).blocksMotion()) {
				return by + dy + 1;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ the wave

	private static void tickWaves() {
		for (Iterator<Wave> it = waves.iterator(); it.hasNext();) {
			Wave w = it.next();
			w.r++;
			if (w.r > w.maxR) {
				it.remove();
				continue;
			}
			Player owner = w.level.getPlayerByUUID(w.owner);
			// the eruptions along this arc
			double step = 1.35 / w.r;
			double from = (w.yaw + 90 - w.half) * Mth.DEG_TO_RAD, to = (w.yaw + 90 + w.half) * Mth.DEG_TO_RAD;
			if (w.half >= 180) {
				to = from + Math.PI * 2 - step;
			}
			int n = 0;
			for (double a = from; a <= to + 1e-6; a += step, n++) {
				double x = w.origin.x + Math.cos(a) * w.r, z = w.origin.z + Math.sin(a) * w.r;
				Integer gy = ground(w.level, x, w.origin.y, z);
				if (gy == null) {
					continue;
				}
				erupt(w.level, Mth.floor(x), gy, Mth.floor(z));
				if (n % 2 == 0) {
					w.level.sendParticles(RED, x, gy + 0.9, z, 3, 0.3, 0.3, 0.3, 0);
					w.level.sendParticles(ParticleTypes.FLAME, x, gy + 0.6, z, 2, 0.25, 0.25, 0.25, 0.02);
				}
				if (n % 5 == 0) {
					w.level.sendParticles(ParticleTypes.LAVA, x, gy + 0.5, z, 1, 0.2, 0.1, 0.2, 0);
				}
			}
			if (w.r % 2 == 1) {
				double mid = (w.yaw + 90) * Mth.DEG_TO_RAD;
				BlockPos at = BlockPos.containing(w.origin.x + Math.cos(mid) * w.r, w.origin.y, w.origin.z + Math.sin(mid) * w.r);
				w.level.playSound(null, at, SoundEvents.BASALT_BREAK, SoundSource.PLAYERS, 1f, 0.6f);
				w.level.playSound(null, at, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.4f, 0.7f);
			}
			// whatever the arc passes over
			AABB box = new AABB(w.origin, w.origin).inflate(w.r + 1, 3, w.r + 1);
			for (LivingEntity e : w.level.getEntitiesOfClass(LivingEntity.class, box)) {
				// monsters, and anything else that's after a player (not villagers, animals or a village's golems)
				boolean hostile = e instanceof net.minecraft.world.entity.monster.Enemy || e instanceof Mob m && m.getTarget() instanceof Player;
				if (w.hit.contains(e.getId()) || isGolem(e) || !hostile || !DevItems.target(e, owner)) {
					continue;
				}
				double dx = e.getX() - w.origin.x, dz = e.getZ() - w.origin.z;
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d > w.r + 0.6 || d < w.r - 1.6) {
					continue;
				}
				float ang = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
				if (Math.abs(Mth.wrapDegrees(ang - w.yaw)) > w.half + 6) {
					continue;
				}
				w.hit.add(e.getId());
				if (DEVTEST) {
					Bubble.LOG.info("surgetest: wave hit {} at r={} for {}", e.getType().toShortString(), w.r, w.damage);
				}
				e.invulnerableTime = 0;
				e.hurt(owner != null ? w.level.damageSources().playerAttack(owner) : w.level.damageSources().inFire(), w.damage);
				e.igniteForSeconds(5);
				Vec3 away = d > 0.01 ? new Vec3(dx / d, 0, dz / d) : Vec3.ZERO;
				e.setDeltaMovement(e.getDeltaMovement().add(away.scale(0.45)).add(0, 0.75, 0));
				e.hurtMarked = true;
			}
		}
	}

	/** A block bursting up out of the ground at (x, top of ground, z) and sinking back (a block display, never real). */
	private static void erupt(ServerLevel level, int x, int y, int z) {
		var r = level.getRandom();
		float roll = r.nextFloat();
		BlockState state = roll < 0.15f ? ModContent.TUFFIUM_ORE.get().defaultBlockState()
				: roll < 0.35f ? Blocks.NETHERRACK.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
		CompoundTag tag = new CompoundTag();
		tag.putString("id", "minecraft:block_display");
		tag.put("block_state", net.minecraft.nbt.NbtUtils.writeBlockState(state));
		tag.put("transformation", transform(-1.0f, 0.85f, 0));
		CompoundTag bright = new CompoundTag();
		bright.putInt("sky", 15);
		bright.putInt("block", 15);
		tag.put("brightness", bright);
		Entity e = EntityType.loadEntityRecursive(tag, level, ent -> {
			ent.moveTo(x + 0.5, y, z + 0.5, 0, 0);
			return ent;
		});
		if (e instanceof Display.BlockDisplay d) {
			d.addTag(PILLAR_TAG);
			liveDisplays.add(d.getUUID());
			if (!level.addFreshEntity(d)) {
				liveDisplays.remove(d.getUUID());
				return;
			}
			pillars.add(new Pillar(d, level.getGameTime(), 0.35f + r.nextFloat() * 0.75f, (r.nextFloat() - 0.5f) * 0.6f));
		}
	}

	/** A display transformation: a block of `size`, centred, with its bottom at `y`, tilted by `tilt` radians. */
	private static CompoundTag transform(float y, float size, float tilt) {
		CompoundTag t = new CompoundTag();
		t.put("translation", floats(-size / 2, y, -size / 2));
		float s = Mth.sin(tilt / 2), c = Mth.cos(tilt / 2);
		t.put("left_rotation", floats(s * 0.7f, 0, s * 0.7f, c));
		t.put("scale", floats(size, size, size));
		t.put("right_rotation", floats(0, 0, 0, 1));
		return t;
	}

	private static ListTag floats(float... v) {
		ListTag l = new ListTag();
		for (float f : v) {
			l.add(FloatTag.valueOf(f));
		}
		return l;
	}

	private static void animate(Display.BlockDisplay d, CompoundTag transformation, int ticks) {
		CompoundTag tag = d.saveWithoutId(new CompoundTag());
		tag.put("transformation", transformation);
		tag.putInt("interpolation_duration", ticks);
		tag.putInt("start_interpolation", 0);
		d.load(tag);
	}

	private static void tickPillars() {
		for (Iterator<Pillar> it = pillars.iterator(); it.hasNext();) {
			Pillar p = it.next();
			long age = p.display().level().getGameTime() - p.born();
			if (p.display().isRemoved()) {
				liveDisplays.remove(p.display().getUUID());
				it.remove();
			} else if (age == 1) {
				animate(p.display(), transform(p.height() - 1, 0.95f, p.spin()), 3); // burst up
			} else if (age == 7) {
				animate(p.display(), transform(-1.0f, 0.85f, 0), 6); // sink back
			} else if (age >= 14) {
				liveDisplays.remove(p.display().getUUID());
				p.display().discard();
				it.remove();
			}
		}
	}

	// ------------------------------------------------------------------ the golems

	private static void tickGolems(net.minecraft.server.MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Golem>> it = golems.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Golem> en = it.next();
			Golem info = en.getValue();
			Entity g = info.level().getEntity(en.getKey());
			if (g == null) {
				it.remove(); // died, or its chunk went (EntityJoinLevel takes it away if it comes back)
				continue;
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(info.owner());
			if (info.level().getGameTime() >= info.until() || owner == null || owner.isSpectator()) {
				poof(g);
				it.remove();
				continue;
			}
			if (!g.isInWaterRainOrBubble()) {
				g.setRemainingFireTicks(Math.max(g.getRemainingFireTicks(), 40));
			}
			info.level().sendParticles(RED, g.getX(), g.getY() + 1.4, g.getZ(), 4, 0.5, 0.9, 0.5, 0);
			info.level().sendParticles(ORANGE, g.getX(), g.getY() + 0.3, g.getZ(), 2, 0.4, 0.2, 0.4, 0);
			// keep up with the owner
			if (g instanceof Mob m && m.getTarget() == null && g.distanceToSqr(owner) > 12 * 12 && g.level() == owner.level()) {
				m.getNavigation().moveTo(owner, 1.0);
			}
		}
	}

	private static void sic(UUID owner, LivingEntity target) {
		if (target == null || isGolem(target) || target instanceof Player || !target.isAlive()) {
			return;
		}
		for (Map.Entry<UUID, Golem> en : golems.entrySet()) {
			if (en.getValue().owner().equals(owner) && en.getValue().level().getEntity(en.getKey()) instanceof IronGolem g
					&& g.level() == target.level()) {
				g.setTarget(target);
			}
		}
	}

	/** Testing only (-Dbubble.devtest=true at server start): /surgetest casts a full surge from a stand-in player. */
	private static final boolean DEVTEST = Boolean.getBoolean("bubble.devtest");

	public static void init() {
		if (DEVTEST) {
			NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(
					net.minecraft.commands.Commands.literal("surgetest").requires(src -> src.hasPermission(2)).executes(ctx -> {
						ServerLevel level = ctx.getSource().getLevel();
						BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
								BlockPos.containing(ctx.getSource().getPosition()));
						ServerPlayer fake = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
						fake.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
						for (int i = -2; i <= 2; i++) {
							var z = EntityType.ZOMBIE.create(level);
							z.moveTo(at.getX() + 0.5 + i * 2, at.getY() + 1, at.getZ() + 6.5, 0, 0);
							z.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 400));
							level.addFreshEntity(z);
						}
						cast(fake, 1f, false);
						Bubble.LOG.info("surgetest: cast at {}, golems {}, waves {}", at, golems.size(), waves.size());
						return 1;
					})));
		}
		NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
			if (waves.isEmpty() && pillars.isEmpty() && golems.isEmpty()) {
				return;
			}
			tickWaves();
			long now = e.getServer().overworld().getGameTime();
			if (!pillars.isEmpty()) {
				tickPillars();
				if (DEVTEST && now % 4 == 0) {
					Bubble.LOG.info("surgetest: {} eruption blocks up, {} in liveDisplays", pillars.size(), liveDisplays.size());
				}
			}
			if (now % 10 == 0) {
				tickGolems(e.getServer());
			}
		});
		NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
			LivingEntity victim = e.getEntity();
			Entity by = e.getSource().getEntity();
			if (by instanceof ServerPlayer p && victim != p) {
				if (isGolem(victim)) {
					e.setCanceled(true); // your own (or a friend's) golem: no friendly fire
					return;
				}
				sic(p.getUUID(), victim); // the golems go after what you hit
			} else if (victim instanceof ServerPlayer p && by instanceof LivingEntity attacker) {
				sic(p.getUUID(), attacker); // ...and what hits you
			} else if (by != null && isGolem(by)) {
				victim.igniteForSeconds(4); // molten fists
			}
		});
		NeoForge.EVENT_BUS.addListener((LivingDropsEvent e) -> {
			if (isGolem(e.getEntity())) {
				e.setCanceled(true);
			}
		});
		NeoForge.EVENT_BUS.addListener((LivingExperienceDropEvent e) -> {
			if (isGolem(e.getEntity())) {
				e.setCanceled(true);
			}
		});
		// a golem saved with its chunk (or left over from a restart) doesn't come back
		NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
			if (e.getLevel().isClientSide()) {
				return;
			}
			Entity ent = e.getEntity();
			if (isGolem(ent) && !golems.containsKey(ent.getUUID())
					|| ent.getTags().contains(PILLAR_TAG) && !liveDisplays.contains(ent.getUUID())) {
				e.setCanceled(true);
			}
		});
	}
}
