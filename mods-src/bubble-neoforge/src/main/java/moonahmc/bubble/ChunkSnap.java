package moonahmc.bubble;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.joml.Vector3f;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The mid-run wheel's "Chunk Snap": a chunk next to a player is deleted, top to bottom (bedrock stays), after a warning
 * with the chunk outlined in red. It's never a chunk a player is standing in, nor one with chests or other storage,
 * beds or someone's spawn point. Anyone still in the hole (or who walks into it within two minutes) gets slow falling.
 */
final class ChunkSnap {
	private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(1f, 0.08f, 0.08f), 1.6f);
	private static final int SAFE_TICKS = 20 * 120;

	private record Pending(ServerLevel level, ChunkPos chunk, int at, String near) {
	}

	private record Hole(ServerLevel level, ChunkPos chunk, int until) {
	}

	private static final List<Pending> pending = new ArrayList<>();
	private static final List<Hole> holes = new ArrayList<>();

	private ChunkSnap() {
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
		bus.addListener((ServerStoppedEvent e) -> {
			pending.clear();
			holes.clear();
		});
		if (DEVTEST) {
			// chests in seven of the eight chunks around you: the snap has to pick the eighth (east)
			bus.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(
					net.minecraft.commands.Commands.literal("snaptest").requires(src -> src.hasPermission(2)).executes(ctx -> {
						ServerLevel level = ctx.getSource().getLevel();
						BlockPos at = BlockPos.containing(ctx.getSource().getPosition());
						ServerPlayer fake = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
						fake.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
						ChunkPos home = new ChunkPos(at);
						for (int dx = -1; dx <= 1; dx++) {
							for (int dz = -1; dz <= 1; dz++) {
								if ((dx != 0 || dz != 0) && !(dx == 1 && dz == 0)) {
									ChunkPos c = new ChunkPos(home.x + dx, home.z + dz);
									BlockPos chest = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
											new BlockPos(c.getMiddleBlockX(), 0, c.getMiddleBlockZ()));
									level.setBlockAndUpdate(chest, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
								}
							}
						}
						start(fake, 3, 2);
						Bubble.LOG.info("snaptest: home chunk {}, {}; pending {}", home.x, home.z,
								pending.stream().map(p -> p.chunk.x + "," + p.chunk.z).toList());
						return 1;
					})));
		}
	}

	/** Testing only (-Dbubble.devtest=true at server start). */
	private static final boolean DEVTEST = Boolean.getBoolean("bubble.devtest");

	/** Picks a chunk next to {@code near} (up to {@code maxDist} chunks away) and deletes it after {@code warnSeconds}. */
	static void start(ServerPlayer near, int warnSeconds, int maxDist) {
		ServerLevel level = near.serverLevel();
		ChunkPos home = new ChunkPos(near.blockPosition());
		ChunkPos picked = null;
		for (int ring = 1; ring <= Math.max(1, Math.min(4, maxDist)) && picked == null; ring++) {
			List<ChunkPos> options = new ArrayList<>();
			for (int dx = -ring; dx <= ring; dx++) {
				for (int dz = -ring; dz <= ring; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) == ring) {
						ChunkPos c = new ChunkPos(home.x + dx, home.z + dz);
						if (allowed(level, c)) {
							options.add(c);
						}
					}
				}
			}
			if (!options.isEmpty()) {
				picked = options.get(level.random.nextInt(options.size()));
			}
		}
		MinecraftServer server = level.getServer();
		String name = near.getGameProfile().getName();
		if (picked == null) {
			server.getPlayerList().broadcastSystemMessage(Component.literal("🕳 The wheel wanted a chunk near " + name
					+ ", but every one around them is protected. Lucky.").withStyle(ChatFormatting.GRAY), false);
			return;
		}
		int seconds = Math.max(3, Math.min(60, warnSeconds));
		pending.add(new Pending(level, picked, server.getTickCount() + seconds * 20, name));
		server.getPlayerList().broadcastSystemMessage(Component.literal("🕳 Chunk Snap! ").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD)
				.append(Component.literal("The chunk " + direction(home, picked) + " of " + name + " (outlined in red) gets deleted in "
						+ seconds + " seconds. Get out of it!").withStyle(ChatFormatting.RED)), false);
		Bubble.LOG.info("Chunk Snap: chunk {}, {} in {} near {} in {}s", picked.x, picked.z, level.dimension().location(), name, seconds);
	}

	/** No player in it, nothing worth keeping in it, loaded, and not already going. */
	private static boolean allowed(ServerLevel level, ChunkPos c) {
		if (!level.hasChunk(c.x, c.z) || pending.stream().anyMatch(p -> p.level == level && p.chunk.equals(c))
				|| holes.stream().anyMatch(h -> h.level == level && h.chunk.equals(c))) {
			return false;
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			if (p.level() == level && new ChunkPos(p.blockPosition()).equals(c)) {
				return false;
			}
			BlockPos spawn = p.getRespawnPosition();
			if (spawn != null && p.getRespawnDimension() == level.dimension() && new ChunkPos(spawn).equals(c)) {
				return false;
			}
		}
		LevelChunk chunk = level.getChunk(c.x, c.z);
		for (BlockEntity be : chunk.getBlockEntities().values()) {
			if (be instanceof Container || be instanceof BedBlockEntity
					|| level.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null) != null) {
				return false;
			}
		}
		return true;
	}

	private static String direction(ChunkPos from, ChunkPos to) {
		int dx = Integer.signum(to.x - from.x);
		int dz = Integer.signum(to.z - from.z);
		String ns = dz < 0 ? "north" : dz > 0 ? "south" : "";
		String ew = dx < 0 ? "west" : dx > 0 ? "east" : "";
		return ns + ew;
	}

	private static boolean inside(ServerPlayer p, ServerLevel level, ChunkPos c) {
		return p.level() == level && new ChunkPos(p.blockPosition()).equals(c);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (Iterator<Pending> it = pending.iterator(); it.hasNext();) {
			Pending s = it.next();
			int left = s.at - now;
			if (left <= 0) {
				it.remove();
				snap(server, s);
				continue;
			}
			if (left % 10 == 0) {
				outline(s.level, s.chunk);
			}
			if (left % 20 == 0) {
				int secs = left / 20;
				for (ServerPlayer p : s.level.players()) {
					double cx = s.chunk.getMiddleBlockX() + 0.5, cz = s.chunk.getMiddleBlockZ() + 0.5;
					if (p.distanceToSqr(cx, p.getY(), cz) < 64 * 64) {
						boolean in = inside(p, s.level, s.chunk);
						p.displayClientMessage(Component.literal(in ? "🕳 You're in the chunk that gets deleted in " + secs + "s! Move!"
								: "🕳 Chunk Snap in " + secs + "s").withStyle(in ? ChatFormatting.DARK_RED : ChatFormatting.RED), true);
						if (secs <= 5 || in) {
							p.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.MASTER, 1f, 0.5f + 0.1f * (5 - Math.min(5, secs)));
						}
					}
				}
			}
		}
		for (Iterator<Hole> it = holes.iterator(); it.hasNext();) {
			Hole h = it.next();
			if (now > h.until) {
				it.remove();
			} else if (DEVTEST && now % 40 == 0) {
				int left = 0;
				BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
				for (int y = h.level.getMinBuildHeight(); y < h.level.getMaxBuildHeight(); y++) {
					for (int x = h.chunk.getMinBlockX(); x <= h.chunk.getMaxBlockX(); x++) {
						for (int z = h.chunk.getMinBlockZ(); z <= h.chunk.getMaxBlockZ(); z++) {
							var st = h.level.getBlockState(pos.set(x, y, z));
							if (!st.isAir() && st.getDestroySpeed(h.level, pos) >= 0) {
								left++;
							}
						}
					}
				}
				Bubble.LOG.info("snaptest: chunk {}, {} has {} breakable blocks left", h.chunk.x, h.chunk.z, left);
			}
			if (now <= h.until && now % 10 == 0) {
				for (ServerPlayer p : h.level.players()) {
					if (inside(p, h.level, h.chunk)) {
						p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false, true));
					}
				}
			}
		}
	}

	private static void snap(MinecraftServer server, Pending s) {
		for (ServerPlayer p : s.level.players()) {
			if (inside(p, s.level, s.chunk)) {
				p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false, true));
			}
		}
		DevItems.clearChunk(s.level, s.chunk);
		holes.add(new Hole(s.level, s.chunk, server.getTickCount() + SAFE_TICKS));
		BlockPos mid = new BlockPos(s.chunk.getMiddleBlockX(), 64, s.chunk.getMiddleBlockZ());
		for (ServerPlayer p : s.level.players()) {
			if (p.distanceToSqr(mid.getX(), p.getY(), mid.getZ()) < 96 * 96) {
				p.playNotifySound(SoundEvents.GENERIC_EXPLODE.value(), SoundSource.MASTER, 1f, 0.5f);
				p.playNotifySound(SoundEvents.WARDEN_SONIC_BOOM, SoundSource.MASTER, 0.8f, 0.6f);
				s.level.sendParticles(p, ParticleTypes.EXPLOSION_EMITTER, true, mid.getX() + 0.5, p.getY(), mid.getZ() + 0.5, 2, 4, 2, 4, 0);
			}
		}
		server.getPlayerList().broadcastSystemMessage(Component.literal("🕳 A chunk near " + s.near + " is gone.")
				.withStyle(ChatFormatting.DARK_RED), false);
		Bubble.LOG.info("Chunk Snap: deleting chunk {}, {} in {}", s.chunk.x, s.chunk.z, s.level.dimension().location());
	}

	/** Red edges around the chunk, at each nearby player's height (only they see their own). */
	private static void outline(ServerLevel level, ChunkPos c) {
		int x0 = c.getMinBlockX(), z0 = c.getMinBlockZ(), x1 = c.getMaxBlockX() + 1, z1 = c.getMaxBlockZ() + 1;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(x0 + 8, p.getY(), z0 + 8) > 64 * 64) {
				continue;
			}
			for (double y : new double[] {p.getY() + 0.2, p.getY() + 1.6, p.getY() + 3}) {
				for (double t = 0; t <= 16; t += 1) {
					level.sendParticles(p, RED, true, x0 + t, y, z0, 1, 0, 0, 0, 0);
					level.sendParticles(p, RED, true, x0 + t, y, z1, 1, 0, 0, 0, 0);
					level.sendParticles(p, RED, true, x0, y, z0 + t, 1, 0, 0, 0, 0);
					level.sendParticles(p, RED, true, x1, y, z0 + t, 1, 0, 0, 0, 0);
				}
			}
		}
	}
}
