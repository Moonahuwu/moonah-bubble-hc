package moonahmc.bubble;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Bubble's own structures (1.57.0), made from builds and generated in new worlds.
 * <p>
 * Every {@code <id>.nbt} in config/bubble/structures (a vanilla structure file: from {@code /bubble structure save}, a
 * structure block, or bundled in the jar under bubble_structures/) becomes the structure {@code bubble:<id>}. Bubble
 * serves the data pack for them itself, made fresh at every server start: the structure, its template pool and
 * structure set (where and how often it generates), and its chests' loot table. Each chest, trapped chest and barrel in
 * the build gets the loot table {@code bubble:chests/<id>} (Bubble's items, plus cases, spins and one-use items from
 * ChestExtras); a build without one gets a chest on its floor. Settings per structure (name, biomes, spacing,
 * objectives and rewards) are in config/bubble/structures/structures.json; a loot table of its own can go in
 * config/bubble/structures/loot/{@code <id>}.json.
 * <p>
 * Objectives per structure: "find" (someone steps inside), "loot" (every chest in it opened), "clear" (no hostile mobs
 * left inside; "spawn" puts some there when it's found) and "guardian" (a mob that spawns when it's found, and has to
 * die). Each pays everyone (Strange Matter, cases, Wheel Spins), and the structure's own "reward" pays when all are done.
 * Progress is kept per world, per structure that generated.
 */
final class BubbleStructures {
	static final String NS = Bubble.MOD_ID;
	/** The shared loot table in the jar that every structure's own table rolls. */
	static final String COMMON_LOOT = "chests/structure_common";
	private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,40}");
	private static final Pattern BIOMES = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+");
	private static final List<String> TERRAIN = List.of("none", "bury", "beard_thin", "beard_box", "encapsulate");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private BubbleStructures() {
	}

	static Path folder() {
		return FMLPaths.CONFIGDIR.get().resolve("bubble").resolve("structures");
	}

	private static Path configFile() {
		return folder().resolve("structures.json");
	}

	// ------------------------------------------------------------------ settings

	/** structures.json, with an entry added for every build that has none yet (and bundled builds copied in once). */
	static synchronized JsonObject settings() {
		JsonObject root = new JsonObject();
		try {
			Files.createDirectories(folder());
			if (Files.exists(configFile())) {
				root = JsonParser.parseString(Files.readString(configFile())).getAsJsonObject();
			}
			boolean changed = !Files.exists(configFile());
			if (!root.has("structures") || !root.get("structures").isJsonObject()) {
				root.add("structures", new JsonObject());
				changed = true;
			}
			changed |= copyBundled(root);
			JsonObject all = root.getAsJsonObject("structures");
			for (String id : builds()) {
				if (!all.has(id)) {
					all.add(id, defaultsFor(id));
					Bubble.LOG.info("Structures: new build '{}', added to config/bubble/structures/structures.json", id);
					changed = true;
				}
			}
			if (changed) {
				Files.writeString(configFile(), GSON.toJson(root));
			}
			Path readme = folder().resolve("README.txt");
			if (!Files.exists(readme)) {
				Files.writeString(readme, README);
			}
		} catch (Exception e) {
			Bubble.LOG.error("Structures: could not read config/bubble/structures/structures.json", e);
		}
		return root;
	}

	/** The ids of the .nbt builds in the folder. */
	private static List<String> builds() {
		List<String> out = new ArrayList<>();
		try (Stream<Path> s = Files.list(folder())) {
			s.forEach(p -> {
				String n = p.getFileName().toString();
				if (n.endsWith(".nbt")) {
					String id = n.substring(0, n.length() - 4).toLowerCase(Locale.ROOT);
					if (ID.matcher(id).matches() && !("chests/" + id).equals(COMMON_LOOT)) {
						out.add(id);
					} else {
						Bubble.LOG.warn("Structures: {} left out (names are a-z, 0-9 and _ only)", n);
					}
				}
			});
		} catch (Exception e) {
			// no folder yet
		}
		out.sort(String::compareTo);
		return out;
	}

	/** Builds shipped in the jar (bubble_structures/), copied into the folder once each (a deleted one stays deleted). */
	private static boolean copyBundled(JsonObject root) {
		JsonArray seen = root.has("bundledSeen") ? root.getAsJsonArray("bundledSeen") : new JsonArray();
		root.add("bundledSeen", seen);
		boolean changed = false;
		try {
			var file = ModList.get().getModFileById(NS);
			if (file == null) {
				return false;
			}
			Path dir = file.getFile().findResource("bubble_structures");
			if (!Files.isDirectory(dir)) {
				return false;
			}
			JsonObject bundledSettings = null;
			Path bs = dir.resolve("structures.json");
			if (Files.exists(bs)) {
				bundledSettings = JsonParser.parseString(Files.readString(bs)).getAsJsonObject();
			}
			try (Stream<Path> s = Files.list(dir)) {
				for (Path p : s.toList()) {
					String n = p.getFileName().toString();
					if (!n.endsWith(".nbt")) {
						continue;
					}
					String id = n.substring(0, n.length() - 4);
					if (seen.contains(new com.google.gson.JsonPrimitive(id))) {
						continue;
					}
					seen.add(id);
					changed = true;
					Path to = folder().resolve(n);
					if (!Files.exists(to)) {
						Files.copy(p, to);
						Bubble.LOG.info("Structures: added the bundled build '{}'", id);
					}
					JsonObject all = root.getAsJsonObject("structures");
					if (bundledSettings != null && bundledSettings.has(id) && !all.has(id)) {
						all.add(id, bundledSettings.get(id));
					}
				}
			}
		} catch (Exception e) {
			Bubble.LOG.error("Structures: could not copy the bundled builds", e);
		}
		return changed;
	}

	private static JsonObject defaultsFor(String id) {
		String name = title(id);
		JsonObject o = new JsonObject();
		o.addProperty("name", name);
		o.addProperty("enabled", true);
		o.addProperty("biomes", "#minecraft:is_overworld");
		o.addProperty("spacing", 40);
		o.addProperty("separation", 12);
		o.addProperty("y_offset", 0);
		o.addProperty("terrain", "beard_thin");
		o.addProperty("case_chance", 0.5);
		o.addProperty("spin_chance", 0.2);
		o.addProperty("one_use_chance", 0.35);
		JsonArray obj = new JsonArray();
		JsonObject find = new JsonObject();
		find.addProperty("type", "find");
		find.addProperty("text", "Find the " + name);
		find.addProperty("matter", 25);
		obj.add(find);
		JsonObject loot = new JsonObject();
		loot.addProperty("type", "loot");
		loot.addProperty("text", "Open every chest in it");
		loot.addProperty("matter", 50);
		obj.add(loot);
		o.add("objectives", obj);
		JsonObject reward = new JsonObject();
		reward.addProperty("matter", 50);
		reward.addProperty("case", "mod");
		reward.addProperty("cases", 1);
		o.add("reward", reward);
		return o;
	}

	private static String title(String id) {
		StringBuilder sb = new StringBuilder();
		for (String w : id.split("_")) {
			if (!w.isEmpty()) {
				sb.append(sb.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
			}
		}
		return sb.toString();
	}

	private static int num(JsonObject o, String key, int def, int min, int max) {
		try {
			return o.has(key) ? Math.max(min, Math.min(max, o.get(key).getAsInt())) : def;
		} catch (Exception e) {
			return def;
		}
	}

	private static double dbl(JsonObject o, String key, double def) {
		try {
			return o.has(key) ? o.get(key).getAsDouble() : def;
		} catch (Exception e) {
			return def;
		}
	}

	private static String str(JsonObject o, String key, String def) {
		try {
			return o.has(key) ? o.get(key).getAsString() : def;
		} catch (Exception e) {
			return def;
		}
	}

	// ------------------------------------------------------------------ the data pack

	/** Mod bus: Bubble's structure data pack, always on, whenever there's at least one build. */
	static void addPacks(AddPackFindersEvent e) {
		if (e.getPackType() != PackType.SERVER_DATA) {
			return;
		}
		e.addRepositorySource(add -> {
			if (builds().isEmpty() && !hasBundled()) {
				return;
			}
			PackLocationInfo info = new PackLocationInfo("bubble/structures", Component.literal("Bubble structures"), PackSource.BUILT_IN, Optional.empty());
			Pack.ResourcesSupplier supplier = new Pack.ResourcesSupplier() {
				@Override
				public PackResources openPrimary(PackLocationInfo i) {
					return new StructurePack(i);
				}

				@Override
				public PackResources openFull(PackLocationInfo i, Pack.Metadata m) {
					return new StructurePack(i);
				}
			};
			Pack.Metadata meta = new Pack.Metadata(Component.literal("Builds from config/bubble/structures"), PackCompatibility.COMPATIBLE,
					FeatureFlagSet.of(), List.of(), false);
			add.accept(new Pack(info, supplier, meta, new PackSelectionConfig(true, Pack.Position.TOP, false)));
		});
	}

	private static boolean hasBundled() {
		try {
			var file = ModList.get().getModFileById(NS);
			if (file == null) {
				return false;
			}
			Path dir = file.getFile().findResource("bubble_structures");
			if (!Files.isDirectory(dir)) {
				return false;
			}
			try (Stream<Path> s = Files.list(dir)) {
				return s.anyMatch(p -> p.getFileName().toString().endsWith(".nbt"));
			}
		} catch (Exception e) {
			return false;
		}
	}

	/** The pack's files, made in memory from the folder when the server (re)loads its data packs. */
	private static final class StructurePack extends AbstractPackResources {
		private final Map<ResourceLocation, byte[]> files = new LinkedHashMap<>();

		StructurePack(PackLocationInfo info) {
			super(info);
			build();
		}

		private void build() {
			JsonObject all = settings().getAsJsonObject("structures");
			for (String id : builds()) {
				JsonObject s = all.has(id) && all.get(id).isJsonObject() ? all.getAsJsonObject(id) : defaultsFor(id);
				if (s.has("enabled") && !s.get("enabled").getAsBoolean()) {
					continue;
				}
				try {
					CompoundTag nbt = NbtIo.readCompressed(folder().resolve(id + ".nbt"), NbtAccounter.unlimitedHeap());
					int chests = lootChests(nbt, id);
					ByteArrayOutputStream out = new ByteArrayOutputStream();
					NbtIo.writeCompressed(nbt, out);
					files.put(rl("structure/" + id + ".nbt"), out.toByteArray());
					json("worldgen/structure/" + id, structureJson(id, s));
					json("worldgen/template_pool/" + id + "/start", poolJson(id));
					json("worldgen/structure_set/" + id, setJson(id, s));
					Path ownLoot = folder().resolve("loot").resolve(id + ".json");
					if (Files.exists(ownLoot)) {
						files.put(rl("loot_table/chests/" + id + ".json"), Files.readAllBytes(ownLoot));
					} else {
						json("loot_table/chests/" + id, defaultLoot());
					}
					Bubble.LOG.info("Structures: bubble:{} ready ({} chest(s) with Bubble loot)", id, chests);
				} catch (Exception e) {
					Bubble.LOG.error("Structures: could not use config/bubble/structures/{}.nbt", id, e);
				}
			}
		}

		private static ResourceLocation rl(String path) {
			return ResourceLocation.fromNamespaceAndPath(NS, path);
		}

		private void json(String path, JsonObject o) {
			files.put(rl(path + ".json"), GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
		}

		@Override
		public IoSupplier<InputStream> getRootResource(String... path) {
			if (path.length == 1 && path[0].equals(PACK_META)) {
				byte[] b = "{\"pack\":{\"pack_format\":48,\"description\":\"Bubble structures\"}}".getBytes(StandardCharsets.UTF_8);
				return () -> new ByteArrayInputStream(b);
			}
			return null;
		}

		@Override
		public IoSupplier<InputStream> getResource(PackType type, ResourceLocation loc) {
			byte[] b = type == PackType.SERVER_DATA ? files.get(loc) : null;
			return b == null ? null : () -> new ByteArrayInputStream(b);
		}

		@Override
		public void listResources(PackType type, String namespace, String path, PackResources.ResourceOutput output) {
			if (type != PackType.SERVER_DATA || !namespace.equals(NS)) {
				return;
			}
			String prefix = path.endsWith("/") ? path : path + "/";
			files.forEach((loc, b) -> {
				if (loc.getPath().startsWith(prefix)) {
					output.accept(loc, () -> new ByteArrayInputStream(b));
				}
			});
		}

		@Override
		public Set<String> getNamespaces(PackType type) {
			return type == PackType.SERVER_DATA && !files.isEmpty() ? Set.of(NS) : Set.of();
		}

		@Override
		public void close() {
		}
	}

	private static JsonObject structureJson(String id, JsonObject s) {
		String biomes = str(s, "biomes", "#minecraft:is_overworld");
		if (!BIOMES.matcher(biomes).matches()) {
			Bubble.LOG.warn("Structures: '{}' biomes '{}' isn't a biome or #tag, using #minecraft:is_overworld", id, biomes);
			biomes = "#minecraft:is_overworld";
		}
		String terrain = str(s, "terrain", "beard_thin");
		if (!TERRAIN.contains(terrain)) {
			terrain = "beard_thin";
		}
		JsonObject o = new JsonObject();
		o.addProperty("type", "minecraft:jigsaw");
		o.addProperty("biomes", biomes);
		o.add("spawn_overrides", new JsonObject());
		o.addProperty("step", "surface_structures");
		o.addProperty("terrain_adaptation", terrain);
		o.addProperty("start_pool", NS + ":" + id + "/start");
		o.addProperty("size", 1);
		JsonObject height = new JsonObject();
		height.addProperty("absolute", num(s, "y_offset", 0, -64, 64));
		o.add("start_height", height);
		o.addProperty("project_start_to_heightmap", "WORLD_SURFACE_WG");
		o.addProperty("max_distance_from_center", 80);
		o.addProperty("use_expansion_hack", false);
		return o;
	}

	private static JsonObject poolJson(String id) {
		JsonObject element = new JsonObject();
		element.addProperty("element_type", "minecraft:single_pool_element");
		element.addProperty("location", NS + ":" + id);
		element.addProperty("projection", "rigid");
		element.addProperty("processors", "minecraft:empty");
		JsonObject entry = new JsonObject();
		entry.addProperty("weight", 1);
		entry.add("element", element);
		JsonArray elements = new JsonArray();
		elements.add(entry);
		JsonObject o = new JsonObject();
		o.addProperty("fallback", "minecraft:empty");
		o.add("elements", elements);
		return o;
	}

	private static JsonObject setJson(String id, JsonObject s) {
		int spacing = num(s, "spacing", 40, 2, 4096);
		int separation = num(s, "separation", 12, 0, spacing - 1);
		JsonObject placement = new JsonObject();
		placement.addProperty("type", "minecraft:random_spread");
		placement.addProperty("spacing", spacing);
		placement.addProperty("separation", separation);
		placement.addProperty("salt", (("bubble:" + id).hashCode() & 0x7FFFFFFF) % 1_000_000_000);
		JsonObject entry = new JsonObject();
		entry.addProperty("structure", NS + ":" + id);
		entry.addProperty("weight", 1);
		JsonArray list = new JsonArray();
		list.add(entry);
		JsonObject o = new JsonObject();
		o.add("structures", list);
		o.add("placement", placement);
		return o;
	}

	/** A structure's own loot table when it has none in loot/: Bubble's shared one (in the jar). */
	private static JsonObject defaultLoot() {
		JsonObject entry = new JsonObject();
		entry.addProperty("type", "minecraft:loot_table");
		entry.addProperty("value", NS + ":" + COMMON_LOOT);
		JsonArray entries = new JsonArray();
		entries.add(entry);
		JsonObject pool = new JsonObject();
		pool.addProperty("rolls", 1);
		pool.add("entries", entries);
		JsonArray pools = new JsonArray();
		pools.add(pool);
		JsonObject o = new JsonObject();
		o.addProperty("type", "minecraft:chest");
		o.add("pools", pools);
		return o;
	}

	/**
	 * Every chest, trapped chest and barrel in the build gets {@code bubble:chests/<id>} (its items go). A build with
	 * none gets a chest on the floor nearest its middle. Returns how many there are.
	 */
	static int lootChests(CompoundTag nbt, String id) {
		String table = NS + ":chests/" + id;
		ListTag blocks = nbt.getList("blocks", Tag.TAG_COMPOUND);
		int n = 0;
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompound(i);
			if (!b.contains("nbt", Tag.TAG_COMPOUND)) {
				continue;
			}
			CompoundTag be = b.getCompound("nbt");
			String beId = be.getString("id");
			if (beId.endsWith("chest") || beId.endsWith("barrel")) {
				be.remove("Items");
				be.remove("LootTableSeed");
				be.putString("LootTable", table);
				n++;
			}
		}
		if (n == 0 && nbt.contains("palette", Tag.TAG_LIST) && addChest(nbt, table)) {
			n = 1;
		}
		return n;
	}

	/** Puts a chest with the loot table on an air block over a solid one, nearest the middle and lowest. */
	private static boolean addChest(CompoundTag nbt, String table) {
		ListTag size = nbt.getList("size", Tag.TAG_INT);
		ListTag palette = nbt.getList("palette", Tag.TAG_COMPOUND);
		ListTag blocks = nbt.getList("blocks", Tag.TAG_COMPOUND);
		if (size.size() != 3 || palette.isEmpty()) {
			return false;
		}
		int sx = size.getInt(0), sy = size.getInt(1), sz = size.getInt(2);
		Map<Long, Integer> at = new HashMap<>();
		for (int i = 0; i < blocks.size(); i++) {
			ListTag pos = blocks.getCompound(i).getList("pos", Tag.TAG_INT);
			at.put(BlockPos.asLong(pos.getInt(0), pos.getInt(1), pos.getInt(2)), i);
		}
		long best = 0;
		double bestScore = Double.MAX_VALUE;
		for (Map.Entry<Long, Integer> e : at.entrySet()) {
			CompoundTag b = blocks.getCompound(e.getValue());
			if (!air(palette, b.getInt("state")) || b.contains("nbt")) {
				continue;
			}
			BlockPos p = BlockPos.of(e.getKey());
			Integer below = at.get(BlockPos.asLong(p.getX(), p.getY() - 1, p.getZ()));
			Integer above = at.get(BlockPos.asLong(p.getX(), p.getY() + 1, p.getZ()));
			if (p.getY() == 0 || below == null || !solid(palette, blocks.getCompound(below).getInt("state"))
					|| (above != null && !air(palette, blocks.getCompound(above).getInt("state")))) {
				continue;
			}
			double dx = p.getX() - (sx - 1) / 2.0, dz = p.getZ() - (sz - 1) / 2.0;
			double score = dx * dx + dz * dz + p.getY() * 4.0;
			if (score < bestScore) {
				bestScore = score;
				best = e.getKey();
			}
		}
		if (bestScore == Double.MAX_VALUE) {
			return false;
		}
		CompoundTag chest = new CompoundTag();
		chest.putString("Name", "minecraft:chest");
		CompoundTag props = new CompoundTag();
		props.putString("facing", "north");
		props.putString("type", "single");
		props.putString("waterlogged", "false");
		chest.put("Properties", props);
		palette.add(chest);
		CompoundTag b = blocks.getCompound(at.get(best));
		b.putInt("state", palette.size() - 1);
		CompoundTag be = new CompoundTag();
		be.putString("id", "minecraft:chest");
		be.putString("LootTable", table);
		b.put("nbt", be);
		Bubble.LOG.info("Structures: no chest in {}, put one at {} {} {} (size {}x{}x{})", table, BlockPos.of(best).getX(), BlockPos.of(best).getY(),
				BlockPos.of(best).getZ(), sx, sy, sz);
		return true;
	}

	private static boolean air(ListTag palette, int state) {
		String name = state >= 0 && state < palette.size() ? palette.getCompound(state).getString("Name") : "";
		return name.equals("minecraft:air") || name.equals("minecraft:cave_air");
	}

	private static boolean solid(ListTag palette, int state) {
		String name = state >= 0 && state < palette.size() ? palette.getCompound(state).getString("Name") : "";
		return !name.isEmpty() && !name.endsWith("air") && !name.equals("minecraft:water") && !name.equals("minecraft:lava")
				&& !name.contains("glass_pane") && !name.contains("fence") && !name.contains("torch") && !name.contains("carpet");
	}

	/** ChestExtras: a Bubble structure's chest also rolls cases, Wheel Spins and one-use items (chances per structure). */
	static void chestLoot(List<ItemStack> loot, RandomSource r, String id) {
		JsonObject all = cached();
		JsonObject s = all != null && all.has(id) && all.get(id).isJsonObject() ? all.getAsJsonObject(id) : new JsonObject();
		if (r.nextDouble() < dbl(s, "case_chance", 0.5)) {
			List<String> ids = new ArrayList<>(Gamble.ids());
			String caseId = str(s, "chest_case", "");
			if (!Gamble.exists(caseId) && !ids.isEmpty()) {
				caseId = ids.get(r.nextInt(ids.size()));
			}
			if (Gamble.exists(caseId)) {
				loot.add(CaseItem.of(caseId, 1));
			}
		}
		if (r.nextDouble() < dbl(s, "spin_chance", 0.2)) {
			loot.add(new ItemStack(ModContent.WHEEL_SPIN.get()));
		}
		if (r.nextDouble() < dbl(s, "one_use_chance", 0.35)) {
			OneUseLoot.addTo(loot, r);
		}
	}

	// ------------------------------------------------------------------ objectives

	/** One structure that generated: where, and how far its objectives are. Saved per world. */
	static final class Instance {
		String id;
		String dim;
		int cx;
		int cz;
		boolean found;
		long foundAt;
		List<Integer> done = new ArrayList<>();
		/** The chests in it when it was found (packed positions), and which of those someone has opened. */
		List<Long> chests = new ArrayList<>();
		List<Long> opened = new ArrayList<>();
		/** Mobs the objectives spawned: index of the objective -> UUIDs. */
		Map<Integer, List<String>> spawned = new HashMap<>();
		boolean complete;
	}

	private static final class State {
		Map<String, Instance> instances = new LinkedHashMap<>();
	}

	private static State state = new State();
	private static Path stateFile;
	private static boolean dirty;
	private static MinecraftServer server;
	/** structures.json as last read (for ChestExtras and the objectives; re-read at each server start). */
	private static volatile JsonObject settingsCache;

	private static JsonObject cached() {
		JsonObject c = settingsCache;
		if (c == null) {
			c = settings().getAsJsonObject("structures");
			settingsCache = c;
		}
		return c;
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerStartedEvent e) -> {
			server = e.getServer();
			settingsCache = settings().getAsJsonObject("structures");
			stateFile = server.getWorldPath(LevelResource.ROOT).resolve("bubble-structures.json");
			state = new State();
			try {
				if (Files.exists(stateFile)) {
					State s = GSON.fromJson(Files.readString(stateFile), State.class);
					if (s != null && s.instances != null) {
						state = s;
					}
				}
			} catch (Exception ex) {
				Bubble.LOG.error("Could not read {}", stateFile, ex);
			}
			var reg = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
			long n = reg.keySet().stream().filter(k -> k.getNamespace().equals(NS)).count();
			if (n > 0) {
				Bubble.LOG.info("Structures: {} Bubble structure(s) generate in this world", n);
			}
		});
		bus.addListener((ServerStoppingEvent e) -> {
			save();
			server = null;
		});
		bus.addListener((ServerTickEvent.Post e) -> {
			int t = e.getServer().getTickCount();
			if (t % 20 == 0) {
				tick(e.getServer());
			}
			if (dirty && t % 600 == 0) {
				save();
			}
		});
		bus.addListener((PlayerInteractEvent.RightClickBlock e) -> {
			if (e.getEntity() instanceof ServerPlayer p && e.getLevel() instanceof ServerLevel level) {
				opened(p, level, e.getPos());
			}
		});
	}

	private static void save() {
		if (stateFile == null || !dirty) {
			return;
		}
		try {
			Files.writeString(stateFile, GSON.toJson(state));
			dirty = false;
		} catch (Exception e) {
			Bubble.LOG.error("Could not save {}", stateFile, e);
		}
	}

	/** The Bubble structure (and its start) that {@code pos} is inside, or null. */
	private static Map.Entry<String, StructureStart> at(ServerLevel level, BlockPos pos) {
		var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
		for (Structure s : level.structureManager().getAllStructuresAt(pos).keySet()) {
			ResourceLocation key = reg.getKey(s);
			if (key == null || !key.getNamespace().equals(NS)) {
				continue;
			}
			StructureStart start = level.structureManager().getStructureAt(pos, s);
			if (start.isValid()) {
				return Map.entry(key.getPath(), start);
			}
		}
		return null;
	}

	private static String key(ServerLevel level, String id, ChunkPos c) {
		return level.dimension().location() + "|" + id + "|" + c.x + "," + c.z;
	}

	private static Instance instance(ServerLevel level, String id, StructureStart start) {
		String k = key(level, id, start.getChunkPos());
		return state.instances.computeIfAbsent(k, x -> {
			Instance in = new Instance();
			in.id = id;
			in.dim = level.dimension().location().toString();
			in.cx = start.getChunkPos().x;
			in.cz = start.getChunkPos().z;
			dirty = true;
			return in;
		});
	}

	private static JsonObject settingsOf(String id) {
		JsonObject all = cached();
		return all != null && all.has(id) && all.get(id).isJsonObject() ? all.getAsJsonObject(id) : defaultsFor(id);
	}

	private static List<JsonObject> objectives(JsonObject s) {
		List<JsonObject> out = new ArrayList<>();
		if (s.has("objectives") && s.get("objectives").isJsonArray()) {
			for (JsonElement e : s.getAsJsonArray("objectives")) {
				if (e.isJsonObject()) {
					out.add(e.getAsJsonObject());
				}
			}
		}
		return out;
	}

	private static void tick(MinecraftServer s) {
		Set<String> nearby = new HashSet<>();
		for (ServerPlayer p : s.getPlayerList().getPlayers()) {
			if (p.isSpectator() || !p.isAlive()) {
				continue;
			}
			ServerLevel level = p.serverLevel();
			var hit = at(level, p.blockPosition());
			if (hit == null) {
				continue;
			}
			Instance in = instance(level, hit.getKey(), hit.getValue());
			nearby.add(key(level, in.id, hit.getValue().getChunkPos()));
			if (!in.found) {
				found(p, level, in, hit.getValue());
			}
			check(level, in, hit.getValue());
			hud(p, in, hit.getValue(), level);
		}
	}

	/** Someone stepped inside for the first time: tell everyone, count its chests, spawn what its objectives need. */
	private static void found(ServerPlayer p, ServerLevel level, Instance in, StructureStart start) {
		JsonObject s = settingsOf(in.id);
		String name = str(s, "name", title(in.id));
		in.found = true;
		in.foundAt = level.getGameTime();
		dirty = true;
		BoundingBox box = start.getBoundingBox();
		in.chests = new ArrayList<>(chestsIn(level, box));
		List<JsonObject> obj = objectives(s);
		MinecraftServer srv = level.getServer();
		srv.getPlayerList().broadcastSystemMessage(Component.literal("🏛 " + p.getGameProfile().getName() + " found the " + name + "!")
				.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
		for (JsonObject o : obj) {
			srv.getPlayerList().broadcastSystemMessage(Component.literal("   ◇ " + str(o, "text", str(o, "type", "?")))
					.withStyle(ChatFormatting.YELLOW), false);
		}
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(5, 50, 15));
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(
				Component.literal(obj.isEmpty() ? "" : obj.size() + " objective" + (obj.size() == 1 ? "" : "s")).withStyle(ChatFormatting.YELLOW)));
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
				Component.literal("🏛 " + name).withStyle(ChatFormatting.GOLD)));
		p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 0.6f, 1.2f);
		for (int i = 0; i < obj.size(); i++) {
			JsonObject o = obj.get(i);
			String type = str(o, "type", "");
			if (type.equals("guardian")) {
				Entity g = spawn(level, box, str(o, "entity", "minecraft:ravager"), name + " Guardian");
				in.spawned.put(i, g == null ? List.of() : List.of(g.getStringUUID()));
			} else if (type.equals("clear") && o.has("spawn") && o.get("spawn").isJsonArray()) {
				List<String> ids = new ArrayList<>();
				JsonArray kinds = o.getAsJsonArray("spawn");
				int count = num(o, "count", kinds.size(), 1, 40);
				for (int k = 0; k < count && !kinds.isEmpty(); k++) {
					Entity m = spawn(level, box, kinds.get(k % kinds.size()).getAsString(), null);
					if (m != null) {
						ids.add(m.getStringUUID());
					}
				}
				in.spawned.put(i, ids);
			}
		}
		Bubble.LOG.info("Structures: {} found {} at chunk {}, {} ({} chests)", p.getGameProfile().getName(), in.id, in.cx, in.cz, in.chests.size());
	}

	/** The chests (with a Bubble loot table, or Lootr's) in the box, in loaded chunks. */
	private static List<Long> chestsIn(ServerLevel level, BoundingBox box) {
		List<Long> out = new ArrayList<>();
		for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
			for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (!box.isInside(be.getBlockPos()) || !(be instanceof RandomizableContainer rc)) {
						continue;
					}
					var table = rc.getLootTable();
					if (table != null && table.location().getNamespace().equals(NS) || be.getClass().getName().contains("lootr")) {
						out.add(be.getBlockPos().asLong());
					}
				}
			}
		}
		return out;
	}

	/** A mob of that kind on a free spot inside the box, nearest its middle (named, if a name is given). */
	private static Entity spawn(ServerLevel level, BoundingBox box, String id, String name) {
		Optional<EntityType<?>> type = EntityType.byString(id);
		if (type.isEmpty()) {
			Bubble.LOG.warn("Structures: no mob called {}", id);
			return null;
		}
		BlockPos spot = freeSpot(level, box);
		Entity e = type.get().create(level);
		if (e == null) {
			return null;
		}
		e.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.random.nextFloat() * 360, 0);
		if (e instanceof Mob m) {
			m.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.EVENT, null);
			m.setPersistenceRequired();
		}
		if (name != null) {
			e.setCustomName(Component.literal(name).withStyle(ChatFormatting.GOLD));
			e.setCustomNameVisible(true);
		}
		level.addFreshEntity(e);
		return e;
	}

	private static BlockPos freeSpot(ServerLevel level, BoundingBox box) {
		BlockPos c = box.getCenter();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int r = 0; r <= 6; r++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					for (int y = box.minY() + 1; y < box.maxY(); y++) {
						p.set(c.getX() + dx, y, c.getZ() + dz);
						if (box.isInside(p) && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
								&& level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
								&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) {
							return p.immutable();
						}
					}
				}
			}
		}
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c);
	}

	/** A chest was right-clicked: if it's in a Bubble structure, it counts as opened. */
	private static void opened(ServerPlayer p, ServerLevel level, BlockPos pos) {
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof RandomizableContainer)) {
			return;
		}
		var hit = at(level, pos);
		if (hit == null) {
			return;
		}
		Instance in = instance(level, hit.getKey(), hit.getValue());
		long l = pos.asLong();
		if (!in.opened.contains(l)) {
			in.opened.add(l);
			dirty = true;
		}
	}

	/** Every second while someone is inside: which objectives are done now. */
	private static void check(ServerLevel level, Instance in, StructureStart start) {
		if (in.complete) {
			return;
		}
		JsonObject s = settingsOf(in.id);
		String name = str(s, "name", title(in.id));
		List<JsonObject> obj = objectives(s);
		boolean all = true;
		for (int i = 0; i < obj.size(); i++) {
			if (in.done.contains(i)) {
				continue;
			}
			JsonObject o = obj.get(i);
			if (done(level, in, start, i, o)) {
				in.done.add(i);
				dirty = true;
				pay(level.getServer(), name, str(o, "text", str(o, "type", "?")), o, false);
			} else {
				all = false;
			}
		}
		if (all) {
			in.complete = true;
			dirty = true;
			JsonObject reward = s.has("reward") && s.get("reward").isJsonObject() ? s.getAsJsonObject("reward") : new JsonObject();
			pay(level.getServer(), name, "Every objective done", reward, true);
		}
	}

	private static boolean done(ServerLevel level, Instance in, StructureStart start, int i, JsonObject o) {
		return switch (str(o, "type", "")) {
			case "find" -> in.found;
			case "loot" -> {
				if (in.chests.isEmpty() && level.getGameTime() - in.foundAt < 200) {
					in.chests = new ArrayList<>(chestsIn(level, start.getBoundingBox())); // a part of it wasn't loaded yet
					yield false;
				}
				yield in.opened.containsAll(in.chests);
			}
			case "guardian" -> dead(level, in.spawned.getOrDefault(i, List.of()));
			case "clear" -> level.getGameTime() - in.foundAt > 60 && dead(level, in.spawned.getOrDefault(i, List.of()))
					&& level.getEntitiesOfClass(Mob.class, AABB.of(start.getBoundingBox()), m -> m instanceof Enemy && m.isAlive()).isEmpty();
			default -> false;
		};
	}

	private static boolean dead(ServerLevel level, List<String> ids) {
		for (String id : ids) {
			Entity e = level.getEntity(UUID.fromString(id));
			if (e != null && e.isAlive()) {
				return false;
			}
		}
		return true;
	}

	/** An objective (or the whole structure) is done: everyone online gets the reward. */
	private static void pay(MinecraftServer srv, String name, String text, JsonObject o, boolean whole) {
		double matter = dbl(o, "matter", 0);
		String caseId = str(o, "case", "");
		int cases = Gamble.exists(caseId) ? num(o, "cases", 1, 0, 64) : 0;
		int spins = num(o, "spins", 0, 0, 64);
		List<String> parts = new ArrayList<>();
		if (matter > 0) {
			parts.add(Math.round(matter) + " Strange Matter");
		}
		if (cases > 0) {
			parts.add(cases + " " + Gamble.caseName(caseId) + (cases == 1 ? "" : "s"));
		}
		if (spins > 0) {
			parts.add(spins + " Wheel Spin" + (spins == 1 ? "" : "s"));
		}
		srv.getPlayerList().broadcastSystemMessage(Component.literal("🏛 " + name + ": " + (whole ? "★ " : "✔ ") + text
				+ (parts.isEmpty() ? "" : " (" + String.join(", ", parts) + " each)")).withStyle(whole ? ChatFormatting.GOLD : ChatFormatting.GREEN), false);
		for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
			if (matter > 0) {
				Matter.earn(p, matter);
			}
			if (cases > 0) {
				give(p, CaseItem.of(caseId, cases));
			}
			if (spins > 0) {
				give(p, new ItemStack(ModContent.WHEEL_SPIN.get(), spins));
			}
			p.playNotifySound(whole ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 0.6f, whole ? 1f : 1.4f);
		}
	}

	private static void give(ServerPlayer p, ItemStack stack) {
		if (!p.getInventory().add(stack)) {
			p.drop(stack, false);
		}
	}

	/** Above the hotbar while you're inside: what's left to do here. */
	private static void hud(ServerPlayer p, Instance in, StructureStart start, ServerLevel level) {
		JsonObject s = settingsOf(in.id);
		String name = str(s, "name", title(in.id));
		if (in.complete) {
			p.displayClientMessage(Component.literal("🏛 " + name + " ★ done").withStyle(ChatFormatting.GOLD), true);
			return;
		}
		List<JsonObject> obj = objectives(s);
		List<String> bits = new ArrayList<>();
		for (int i = 0; i < obj.size(); i++) {
			JsonObject o = obj.get(i);
			boolean d = in.done.contains(i);
			String type = str(o, "type", "");
			String what = switch (type) {
				case "loot" -> "chests " + in.opened.stream().filter(in.chests::contains).count() + "/" + in.chests.size();
				case "clear" -> "clear it";
				case "guardian" -> "guardian";
				case "find" -> "found";
				default -> type;
			};
			bits.add((d ? "✔ " : "◇ ") + what);
		}
		p.displayClientMessage(Component.literal("🏛 " + name + "  " + String.join("  ", bits)).withStyle(ChatFormatting.YELLOW), true);
	}

	// ------------------------------------------------------------------ /bubble structure

	static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("structure").requires(s -> s.hasPermission(2))
				.then(Commands.literal("save")
						.then(Commands.argument("id", StringArgumentType.word())
								.then(Commands.argument("from", BlockPosArgument.blockPos())
										.then(Commands.argument("to", BlockPosArgument.blockPos())
												.executes(c -> save(c.getSource(), StringArgumentType.getString(c, "id"),
														BlockPosArgument.getLoadedBlockPos(c, "from"), BlockPosArgument.getLoadedBlockPos(c, "to"), true))
												.then(Commands.argument("keepAir", BoolArgumentType.bool())
														.executes(c -> save(c.getSource(), StringArgumentType.getString(c, "id"),
																BlockPosArgument.getLoadedBlockPos(c, "from"), BlockPosArgument.getLoadedBlockPos(c, "to"),
																BoolArgumentType.getBool(c, "keepAir"))))))))
				.then(Commands.literal("place")
						.then(Commands.argument("id", StringArgumentType.word())
								.suggests((c, b) -> SharedSuggestionProvider.suggest(builds(), b))
								.executes(c -> place(c.getSource(), StringArgumentType.getString(c, "id")))))
				.then(Commands.literal("goto")
						.then(Commands.argument("id", StringArgumentType.word())
								.suggests((c, b) -> SharedSuggestionProvider.suggest(builds(), b))
								.executes(c -> go(c.getSource(), StringArgumentType.getString(c, "id")))))
				.then(Commands.literal("list").executes(c -> list(c.getSource())));
	}

	/** Finds the nearest bubble:<id> (up to 100 chunks away) and puts you inside it. */
	private static int go(CommandSourceStack src, String id) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		ServerLevel level = src.getLevel();
		var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
		var holder = reg.getHolder(net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath(NS, id)));
		if (holder.isEmpty()) {
			src.sendFailure(Component.literal("bubble:" + id + " doesn't generate in this world (new builds need a restart)."));
			return 0;
		}
		var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, net.minecraft.core.HolderSet.direct(holder.get()),
				p.blockPosition(), 100, false);
		if (found == null) {
			src.sendFailure(Component.literal("No bubble:" + id + " within 100 chunks here (its biomes, or another dimension?)."));
			return 0;
		}
		ChunkPos c = new ChunkPos(found.getFirst());
		var chunk = level.getChunk(c.x, c.z, net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS);
		StructureStart start = chunk.getStartForStructure(holder.get().value());
		BlockPos to;
		if (start != null && start.isValid()) {
			level.getChunk(c.x, c.z); // generate it, so the build is there
			to = freeSpot(level, start.getBoundingBox());
		} else {
			to = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, found.getFirst());
		}
		p.teleportTo(level, to.getX() + 0.5, to.getY(), to.getZ() + 0.5, p.getYRot(), p.getXRot());
		src.sendSuccess(() -> Component.literal("Took you to bubble:" + id + " at " + to.toShortString()), false);
		return 1;
	}

	/** Saves the box between two corners as config/bubble/structures/<id>.nbt (structure voids are left out). */
	private static int save(CommandSourceStack src, String rawId, BlockPos a, BlockPos b, boolean keepAir) {
		String id = rawId.toLowerCase(Locale.ROOT);
		if (!ID.matcher(id).matches()) {
			src.sendFailure(Component.literal("Names are a-z, 0-9 and _ only (up to 40)."));
			return 0;
		}
		BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
		BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
		var size = max.subtract(min).offset(1, 1, 1);
		if (size.getX() > 160 || size.getZ() > 160 || size.getY() > 256) {
			src.sendFailure(Component.literal("That's " + size.getX() + "x" + size.getY() + "x" + size.getZ()
					+ "; keep builds within 160x256x160 (they generate as one piece)."));
			return 0;
		}
		ServerLevel level = src.getLevel();
		StructureTemplate t = new StructureTemplate();
		t.fillFromWorld(level, min, size, false, keepAir ? Blocks.STRUCTURE_VOID : Blocks.AIR);
		t.setAuthor("Bubble");
		try {
			Files.createDirectories(folder());
			CompoundTag nbt = t.save(new CompoundTag());
			NbtIo.writeCompressed(nbt, folder().resolve(id + ".nbt"));
			int chests = lootChests(nbt.copy(), id);
			settingsCache = settings().getAsJsonObject("structures");
			src.sendSuccess(() -> Component.literal("Saved " + id + " (" + size.getX() + "x" + size.getY() + "x" + size.getZ() + ", " + chests
					+ " chest(s) with Bubble loot) to config/bubble/structures. It generates in worlds from the next server start;"
					+ " /bubble structure place " + id + " shows it after /reload.").withStyle(ChatFormatting.GREEN), true);
			return 1;
		} catch (Exception e) {
			Bubble.LOG.error("Structures: could not save {}", id, e);
			src.sendFailure(Component.literal("Could not save it: " + e.getMessage()));
			return 0;
		}
	}

	/** Places bubble:<id> (as the pack serves it: chests with loot) at your feet, to look at. */
	private static int place(CommandSourceStack src, String id) {
		ServerLevel level = src.getLevel();
		Optional<StructureTemplate> t = level.getStructureManager().get(ResourceLocation.fromNamespaceAndPath(NS, id));
		if (t.isEmpty()) {
			src.sendFailure(Component.literal("No structure bubble:" + id + " loaded (a new build needs /reload or a restart first)."));
			return 0;
		}
		BlockPos at = BlockPos.containing(src.getPosition());
		t.get().placeInWorld(level, at, at, new StructurePlaceSettings(), level.random, Block.UPDATE_CLIENTS);
		src.sendSuccess(() -> Component.literal("Placed bubble:" + id + " at " + at.toShortString()), true);
		return 1;
	}

	private static int list(CommandSourceStack src) {
		JsonObject all = settings().getAsJsonObject("structures");
		settingsCache = all;
		var reg = src.getServer().registryAccess().registryOrThrow(Registries.STRUCTURE);
		List<String> ids = builds();
		if (ids.isEmpty()) {
			src.sendSuccess(() -> Component.literal("No builds in config/bubble/structures yet. /bubble structure save <id> <from> <to> makes one.")
					.withStyle(ChatFormatting.GRAY), false);
			return 0;
		}
		for (String id : ids) {
			JsonObject s = settingsOf(id);
			boolean live = reg.containsKey(ResourceLocation.fromNamespaceAndPath(NS, id));
			boolean on = !s.has("enabled") || s.get("enabled").getAsBoolean();
			long found = state.instances.values().stream().filter(i -> i.id.equals(id) && i.found).count();
			src.sendSuccess(() -> Component.literal(id + " (" + str(s, "name", title(id)) + "): " + (on ? live ? "generating" : "on from the next start" : "off")
					+ ", " + objectives(s).size() + " objective(s), found " + found + " this world").withStyle(live ? ChatFormatting.GREEN : ChatFormatting.YELLOW), false);
		}
		return ids.size();
	}

	private static final String README = """
			Bubble structures
			=================
			Every <id>.nbt here becomes the structure bubble:<id> in new chunks, from the next server start.
			Make one with /bubble structure save <id> <corner> <corner> [keepAir] (ops), or drop in any vanilla
			structure file (a structure block's save, from generated/minecraft/structure in a world).
			Chests, trapped chests and barrels in it get Bubble loot (bubble:chests/<id>); a build without one gets a chest.

			structures.json, per structure:
			  name            shown when someone finds it
			  enabled         false: it stops generating (from the next start)
			  biomes          a biome or #tag, like #minecraft:is_overworld, #minecraft:is_forest, minecraft:desert
			  spacing         about one per this many chunks (40 = one per 40x40 chunks)
			  separation      at least this many chunks between two (less than spacing)
			  y_offset        blocks up (+) or down (-) from the surface; -1 sinks a floor into the ground
			  terrain         none, bury, beard_thin, beard_box or encapsulate (how the ground fits around it)
			  case_chance, spin_chance, one_use_chance   extras in each chest
			  chest_case      which case the chests give ("" = a random one)
			  objectives      a list, each with "type", "text" and a reward: "matter", "case" + "cases", "spins"
			                  find      someone steps inside
			                  loot      every chest in it opened
			                  clear     no hostile mobs left inside ("spawn": ["minecraft:zombie", ...], "count": 6 puts some there)
			                  guardian  "entity": "minecraft:ravager" spawns when it's found and has to die
			  reward          paid when every objective is done (same fields)

			Ops: /bubble structure list | place <id> (at your feet, to look at) | goto <id> (the nearest one).

			loot/<id>.json: a loot table of its own for that structure's chests (otherwise bubble:chests/structure_common).
			To ship builds with Bubble: put the .nbt files (and a structures.json with their settings) in
			src/main/resources/bubble_structures/ in the mod's source; they're copied here once.
			""";
}
