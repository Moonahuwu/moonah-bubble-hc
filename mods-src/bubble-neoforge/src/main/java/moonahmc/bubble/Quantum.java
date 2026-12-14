package moonahmc.bubble;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Quantum chests: every so often a loot chest (a Lootr chest when Lootr is installed, so everyone gets their own loot)
 * turns up behind someone or tucked in a corner nearby, where nobody is looking. It's only there while it's observed:
 * once someone has seen it, the moment nobody can see it any more it's gone (loot and all). Never noticed at all, it
 * fades after a while too. A faint chime where it appears is the only clue.
 *
 * "Seeing" = in front of a player's eyes (within about 62° of where they look) with nothing solid in the way.
 * Settings: config/bubble-quantum.json. /bubble quantum [on|off|spawn [player]].
 */
public final class Quantum {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final RandomSource RNG = RandomSource.create();
	/** cos(62°): further off to the side than this and you can't see it. */
	private static final double VIEW_COS = 0.47;
	private static final double VIEW_RANGE = 80;

	private static boolean enabled = true;
	private static int minMinutes = 3;
	private static int maxMinutes = 8;
	private static int maxAlive = 3;
	/** Ticks out of sight (after being seen) before it goes. */
	private static int graceTicks = 4;
	/** Never noticed: gone after this long. */
	private static int unnoticedSeconds = 120;
	private static boolean onlyDuringRun = true;
	private static final Map<String, Integer> tables = new LinkedHashMap<>();

	private static final class Chest {
		final ResourceKey<Level> dim;
		final BlockPos pos;
		final long born;
		final Block block;
		boolean seen;
		long lastSeen;

		Chest(ResourceKey<Level> dim, BlockPos pos, long born, Block block) {
			this.dim = dim;
			this.pos = pos;
			this.born = born;
			this.block = block;
		}
	}

	private static final List<Chest> alive = new ArrayList<>();
	private static MinecraftServer server;
	private static long nextAt;
	private static int spawned;
	private static int vanished;

	private Quantum() {
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerStartedEvent e) -> {
			server = e.getServer();
			load();
			schedule();
		});
		bus.addListener((ServerStoppingEvent e) -> {
			// none of them survive a restart
			for (Chest c : new ArrayList<>(alive)) {
				vanish(c);
			}
			alive.clear();
			server = null;
		});
		bus.addListener((ServerTickEvent.Post e) -> tick());
	}

	// ------------------------------------------------------------------ settings

	private static Path file() {
		return FMLPaths.CONFIGDIR.get().resolve("bubble-quantum.json");
	}

	private static void defaults() {
		tables.clear();
		tables.put("minecraft:chests/simple_dungeon", 30);
		tables.put("minecraft:chests/abandoned_mineshaft", 25);
		tables.put("minecraft:chests/desert_pyramid", 15);
		tables.put("minecraft:chests/jungle_temple", 10);
		tables.put("minecraft:chests/buried_treasure", 8);
		tables.put("minecraft:chests/bastion_treasure", 5);
		tables.put("minecraft:chests/end_city_treasure", 4);
		tables.put("minecraft:chests/ancient_city", 3);
	}

	private static void load() {
		defaults();
		try {
			if (Files.exists(file())) {
				JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
				enabled = !o.has("enabled") || o.get("enabled").getAsBoolean();
				minMinutes = Math.max(1, o.has("minMinutes") ? o.get("minMinutes").getAsInt() : 3);
				maxMinutes = Math.max(minMinutes, o.has("maxMinutes") ? o.get("maxMinutes").getAsInt() : 8);
				maxAlive = Math.max(1, o.has("maxAlive") ? o.get("maxAlive").getAsInt() : 3);
				graceTicks = Math.max(1, o.has("graceTicks") ? o.get("graceTicks").getAsInt() : 4);
				unnoticedSeconds = Math.max(10, o.has("unnoticedSeconds") ? o.get("unnoticedSeconds").getAsInt() : 120);
				onlyDuringRun = !o.has("onlyDuringRun") || o.get("onlyDuringRun").getAsBoolean();
				if (o.has("lootTables")) {
					tables.clear();
					for (var e : o.getAsJsonObject("lootTables").entrySet()) {
						tables.put(e.getKey(), Math.max(0, e.getValue().getAsInt()));
					}
				}
			}
		} catch (Exception e) {
			Bubble.LOG.error("Could not read {}", file(), e);
		}
		save();
	}

	private static void save() {
		JsonObject o = new JsonObject();
		o.addProperty("enabled", enabled);
		o.addProperty("minMinutes", minMinutes);
		o.addProperty("maxMinutes", maxMinutes);
		o.addProperty("maxAlive", maxAlive);
		o.addProperty("graceTicks", graceTicks);
		o.addProperty("unnoticedSeconds", unnoticedSeconds);
		o.addProperty("onlyDuringRun", onlyDuringRun);
		JsonObject t = new JsonObject();
		tables.forEach(t::addProperty);
		o.add("lootTables", t);
		try {
			Files.writeString(file(), GSON.toJson(o));
		} catch (Exception e) {
			Bubble.LOG.error("Could not save {}", file(), e);
		}
	}

	private static void schedule() {
		int span = Math.max(0, maxMinutes - minMinutes) * 1200;
		nextAt = now() + minMinutes * 1200L + (span > 0 ? RNG.nextInt(span) : 0);
	}

	private static long now() {
		return server == null ? 0 : server.getTickCount();
	}

	// ------------------------------------------------------------------ the loop

	private static void tick() {
		if (server == null) {
			return;
		}
		long now = now();
		if (enabled && now >= nextAt) {
			schedule();
			if (!onlyDuringRun || BubbleServer.playing() && !Lobby.active()) {
				List<ServerPlayer> ps = candidates();
				if (!ps.isEmpty()) {
					spawnFor(ps.get(RNG.nextInt(ps.size())));
				}
			}
		}
		if (alive.isEmpty() || now % 2 != 0) {
			return;
		}
		for (Iterator<Chest> it = alive.iterator(); it.hasNext(); ) {
			Chest c = it.next();
			ServerLevel level = server.getLevel(c.dim);
			if (level == null) {
				it.remove();
				continue;
			}
			if (!level.isLoaded(c.pos)) {
				continue; // nobody near; it goes when it's loaded again and still unseen
			}
			if (!level.getBlockState(c.pos).is(c.block)) {
				it.remove(); // broken or replaced
				continue;
			}
			if (watched(level, c.pos)) {
				c.seen = true;
				c.lastSeen = now;
			} else if (c.seen ? now - c.lastSeen >= graceTicks : now - c.born >= unnoticedSeconds * 20L) {
				vanish(c);
				it.remove();
			}
		}
	}

	private static List<ServerPlayer> candidates() {
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.isAlive() && !p.isSpectator() && !p.isCreative() && !Revive.isDown(p)) {
				out.add(p);
			}
		}
		return out;
	}

	/** Can any player see this block right now? */
	static boolean watched(ServerLevel level, BlockPos pos) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.isAlive() && sees(level, p, pos)) {
				return true;
			}
		}
		return false;
	}

	private static boolean sees(ServerLevel level, ServerPlayer p, BlockPos pos) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getViewVector(1f);
		for (double dy : new double[] {0.45, 0.85, 0.1}) {
			Vec3 target = new Vec3(pos.getX() + 0.5, pos.getY() + dy, pos.getZ() + 0.5);
			Vec3 d = target.subtract(eye);
			double dist = d.length();
			if (dist > VIEW_RANGE) {
				return false;
			}
			if (dist < 0.6) {
				return true;
			}
			if (look.dot(d) / dist < VIEW_COS) {
				continue;
			}
			BlockHitResult hit = level.clip(new ClipContext(eye, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
			if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ appearing

	/** Puts one behind the player or in a corner near them, out of everyone's sight. False if there was nowhere. */
	static boolean spawnFor(ServerPlayer p) {
		if (alive.size() >= maxAlive) {
			return false;
		}
		ServerLevel level = p.serverLevel();
		BlockPos best = null;
		int bestScore = -1;
		for (int attempt = 0; attempt < 120 && bestScore < 3; attempt++) {
			double yaw;
			double dist;
			boolean behind = attempt % 2 == 0;
			if (behind) {
				yaw = Math.toRadians(p.getYRot() + 180 + (RNG.nextDouble() - 0.5) * 120);
				dist = 3 + RNG.nextDouble() * 5;
			} else {
				yaw = RNG.nextDouble() * Math.PI * 2;
				dist = 3 + RNG.nextDouble() * 8;
			}
			int x = (int) Math.floor(p.getX() - Math.sin(yaw) * dist);
			int z = (int) Math.floor(p.getZ() + Math.cos(yaw) * dist);
			for (int dy : new int[] {0, -1, 1, -2, 2, -3, 3}) {
				BlockPos pos = new BlockPos(x, (int) Math.floor(p.getY()) + dy, z);
				if (!fits(level, pos)) {
					continue;
				}
				if (watched(level, pos)) {
					break; // someone would see it pop in
				}
				int score = walls(level, pos) + (behind ? 1 : 0);
				if (score > bestScore) {
					best = pos;
					bestScore = score;
				}
				break;
			}
		}
		if (best == null) {
			return false;
		}
		boolean chips = Casino.quantumChips();
		Block block = chips ? Blocks.CHEST : chestBlock();
		BlockState st = block.defaultBlockState();
		Direction facing = Direction.getNearest(p.getX() - (best.getX() + 0.5), 0, p.getZ() - (best.getZ() + 0.5));
		if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && facing.getAxis().isHorizontal()) {
			st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
		}
		level.setBlock(best, st, 3);
		BlockEntity be = level.getBlockEntity(best);
		String table = chips ? "table chips" : pickTable();
		if (chips && be instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c) {
			Casino.fillChips(c);
		} else if (be instanceof RandomizableContainerBlockEntity r && table != null) {
			r.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(table)), RNG.nextLong());
			r.setChanged();
		}
		alive.add(new Chest(level.dimension(), best, now(), block));
		spawned++;
		// the only clue: a faint chime from where it is
		level.playSound(null, best, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.2f, 0.55f);
		Bubble.LOG.info("Quantum chest for {} at {} ({}), {}", p.getGameProfile().getName(), best.toShortString(), table, bestScore >= 2 ? "in a corner" : "behind them");
		return true;
	}

	/** Spawns one at a spot (ops testing). */
	static void spawnAt(ServerLevel level, BlockPos pos) {
		Block block = chestBlock();
		level.setBlock(pos, block.defaultBlockState(), 3);
		if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity r && pickTable() != null) {
			r.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.parse(pickTable())), RNG.nextLong());
		}
		alive.add(new Chest(level.dimension(), pos, now(), block));
		spawned++;
	}

	private static boolean fits(ServerLevel level, BlockPos pos) {
		if (!level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
			return false;
		}
		BlockState here = level.getBlockState(pos);
		if (!here.canBeReplaced() || !here.getFluidState().isEmpty() || here.is(Blocks.LAVA)) {
			return false;
		}
		BlockPos below = pos.below();
		if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
			return false;
		}
		for (Chest c : alive) {
			if (c.pos.distSqr(pos) < 9) {
				return false;
			}
		}
		return level.getBlockEntity(pos) == null;
	}

	/** How many sides are walled in (2+ = a corner). */
	private static int walls(ServerLevel level, BlockPos pos) {
		int n = 0;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos o = pos.relative(d);
			if (level.getBlockState(o).isFaceSturdy(level, o, d.getOpposite())) {
				n++;
			}
		}
		return n;
	}

	private static Block chestBlock() {
		var lootr = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("lootr", "lootr_chest"));
		return lootr.orElse(Blocks.CHEST);
	}

	private static String pickTable() {
		int total = tables.values().stream().mapToInt(Integer::intValue).sum();
		if (total <= 0) {
			return null;
		}
		int r = RNG.nextInt(total);
		for (var e : tables.entrySet()) {
			r -= e.getValue();
			if (r < 0) {
				return e.getKey();
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ vanishing

	private static void vanish(Chest c) {
		if (server == null) {
			return;
		}
		ServerLevel level = server.getLevel(c.dim);
		if (level == null || !level.isLoaded(c.pos) || !level.getBlockState(c.pos).is(c.block)) {
			return;
		}
		if (level.getBlockEntity(c.pos) instanceof Container box) {
			box.clearContent(); // the loot goes with it (nothing spills)
		}
		level.removeBlockEntity(c.pos);
		level.setBlock(c.pos, Blocks.AIR.defaultBlockState(), 3);
		vanished++;
		Bubble.LOG.info("Quantum chest at {} is gone ({})", c.pos.toShortString(), c.seen ? "nobody was looking" : "never noticed");
	}

	// ------------------------------------------------------------------ admin

	static String status() {
		if (!enabled) {
			return "Quantum chests: off";
		}
		long secs = Math.max(0, nextAt - now()) / 20;
		return "Quantum chests: " + alive.size() + " out there, next in about " + (secs >= 60 ? secs / 60 + " min" : secs + " s")
				+ " (" + spawned + " appeared, " + vanished + " vanished)";
	}

	/** /bubble quantum [on|off|spawn [player]|at <pos>] */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("quantum").requires(s -> s.hasPermission(2))
				.executes(c -> reply(c.getSource()))
				.then(Commands.literal("on").executes(c -> {
					enabled = true;
					save();
					schedule();
					return reply(c.getSource());
				}))
				.then(Commands.literal("off").executes(c -> {
					enabled = false;
					save();
					return reply(c.getSource());
				}))
				.then(Commands.literal("spawn")
						.executes(c -> spawn(c.getSource(), c.getSource().getPlayerOrException()))
						.then(Commands.argument("player", EntityArgument.player())
								.executes(c -> spawn(c.getSource(), EntityArgument.getPlayer(c, "player")))))
				.then(Commands.literal("at").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
					spawnAt(c.getSource().getLevel(), BlockPosArgument.getLoadedBlockPos(c, "pos"));
					return reply(c.getSource());
				})));
	}

	private static int spawn(CommandSourceStack src, ServerPlayer p) {
		boolean ok = spawnFor(p);
		src.sendSuccess(() -> Component.literal(ok ? "A quantum chest is somewhere behind " + p.getGameProfile().getName() + "."
				: "Nowhere to put one out of sight (or " + maxAlive + " are already out).").withStyle(ok ? ChatFormatting.AQUA : ChatFormatting.RED), false);
		return ok ? 1 : 0;
	}

	private static int reply(CommandSourceStack src) {
		src.sendSuccess(() -> Component.literal(status()), false);
		return 1;
	}
}
