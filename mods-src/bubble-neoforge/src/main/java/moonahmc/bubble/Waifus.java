package moonahmc.bubble;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Waifucraft (an MCreator mod) tied into the run. Its code can't change, so all of this goes through its items, its
 * mobs and the game's events:
 * <ul>
 * <li>Pets come along: Bubble moves players a lot (Pull, Wrap, following through portals, Swap!, Another life), and
 * pets don't. Any time a player jumps more than 48 blocks or changes dimension, the tamed pets that were following them
 * (waifus and vanilla pets: not sitting, wandering, leashed or away on a job) come too.</li>
 * <li>Stage locks: Golden Bouquets (+3 levels) and Diamond Rings (level 10, which opens jobs and Ocarina songs) can't be
 * given until enough stages are cleared, wherever they came from. The shop shows those offers locked until then.</li>
 * <li>Milestones: Eidolons, a chat line, the Senpai title and the hall of fame when a waifu reaches level 10, and
 * Eidolons for finishing the run with a waifu alive. Everyone hears when a tamed waifu dies.</li>
 * </ul>
 * Waifucraft keeps each waifu's level on the player (one number per waifu, `level_rem` and so on), read here by name.
 * All of it does nothing when Waifucraft isn't installed. Settings: Admin > Casino > Waifus.
 */
final class Waifus {
	static final String NS = "waifucraft";
	private static final double JUMP = 48;
	private static final double RANGE = 32;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static MinecraftServer server;

	private record Spot(ResourceKey<Level> dim, Vec3 pos) {
	}

	private static final Map<UUID, Spot> last = new HashMap<>();
	/** "player-uuid:waifu" pairs that reached level 10 in this world. */
	private static final Set<String> tens = new LinkedHashSet<>();
	private static boolean dirty;
	private static Holder<Attribute> moveMode;
	private static Holder<MobEffect> wander;
	private static Holder<MobEffect> task;
	private static AttachmentType<?> vars;
	private static List<Field> levelFields;
	private static boolean noLevels;

	private Waifus() {
	}

	static boolean present() {
		return ModList.get().isLoaded(NS);
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerStartedEvent e) -> {
			server = e.getServer();
			last.clear();
			load();
			lookups();
		});
		bus.addListener((ServerStoppingEvent e) -> {
			save();
			server = null;
		});
		bus.addListener((PlayerTickEvent.Post e) -> {
			if (e.getEntity() instanceof ServerPlayer p) {
				moved(p);
			}
		});
		bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> last.remove(e.getEntity().getUUID()));
		bus.addListener((ServerTickEvent.Post e) -> {
			if (server == null || !present()) {
				return;
			}
			int t = server.getTickCount();
			if (t % 100 == 0) {
				checkLevels();
			}
			if (dirty && t % 600 == 0) {
				save();
			}
		});
		bus.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteract e) -> {
			if (refuseGift(e.getEntity(), e.getItemStack(), e.getTarget())) {
				e.setCanceled(true);
				e.setCancellationResult(InteractionResult.FAIL);
			}
		});
		bus.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteractSpecific e) -> {
			if (refuseGift(e.getEntity(), e.getItemStack(), e.getTarget())) {
				e.setCanceled(true);
				e.setCancellationResult(InteractionResult.FAIL);
			}
		});
		bus.addListener(Waifus::died);
	}

	private static void lookups() {
		moveMode = BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.fromNamespaceAndPath(NS, "movement_mode")).orElse(null);
		wander = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.fromNamespaceAndPath(NS, "wander")).orElse(null);
		task = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.fromNamespaceAndPath(NS, "task")).orElse(null);
		vars = null;
		levelFields = null;
		noLevels = false;
		if (!present()) {
			return;
		}
		try {
			Class<?> c = Class.forName("net.mcreator.waifucraft.network.WaifucraftModVariables");
			Object sup = c.getField("PLAYER_VARIABLES").get(null);
			vars = (AttachmentType<?>) ((Supplier<?>) sup).get();
		} catch (ReflectiveOperationException | ClassCastException | LinkageError ex) {
			noLevels = true;
			Bubble.LOG.warn("Waifus: couldn't find Waifucraft's per-player levels ({}); level-10 milestones are off", ex.toString());
		}
	}

	// ------------------------------------------------------------------ pets come along

	/** Called every player tick: a jump or a dimension change brings the pets that were following. */
	private static void moved(ServerPlayer p) {
		if (server == null || p.isSpectator()) {
			return; // a spectator keeps their last spot, so Another life brings the pets from where they went down
		}
		Spot was = last.get(p.getUUID());
		Spot now = new Spot(p.level().dimension(), p.position());
		last.put(p.getUUID(), now);
		if (was == null || !Casino.on("bringPets")) {
			return;
		}
		if (was.dim.equals(now.dim) && was.pos.distanceToSqr(now.pos) < JUMP * JUMP) {
			return;
		}
		ServerLevel from = server.getLevel(was.dim);
		if (from == null) {
			return;
		}
		for (TamableAnimal pet : followers(p, from, was.pos)) {
			bring(pet, p);
		}
	}

	private static List<TamableAnimal> followers(ServerPlayer p, ServerLevel level, Vec3 at) {
		return level.getEntitiesOfClass(TamableAnimal.class, new AABB(at, at).inflate(RANGE), t -> t.isAlive() && t.isTame()
				&& p.getUUID().equals(t.getOwnerUUID()) && !t.isOrderedToSit() && !t.isLeashed() && !t.isPassenger() && following(t));
	}

	/** Waifus have their own modes: follow (0), wander, sit (2); and a job away. */
	private static boolean following(TamableAnimal t) {
		if (moveMode != null && t.getAttributes().hasAttribute(moveMode) && t.getAttributeValue(moveMode) != 0) {
			return false;
		}
		return (wander == null || !t.hasEffect(wander)) && (task == null || !t.hasEffect(task));
	}

	private static void bring(TamableAnimal pet, ServerPlayer p) {
		Vec3 to = p.position();
		if (pet.level() == p.level()) {
			pet.teleportTo(to.x, to.y, to.z);
			pet.getNavigation().stop();
			pet.fallDistance = 0;
			return;
		}
		Entity moved = pet.changeDimension(new DimensionTransition(p.serverLevel(), to, Vec3.ZERO, pet.getYRot(), pet.getXRot(),
				DimensionTransition.DO_NOTHING));
		if (moved != null) {
			moved.fallDistance = 0;
		}
	}

	// ------------------------------------------------------------------ stage locks

	private static boolean isWaifu(Entity e) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals(NS);
	}

	/** Stages that must be cleared before this item works on a waifu (0 = no lock). */
	static int stageFor(ItemStack s) {
		if (s == null || s.isEmpty()) {
			return 0;
		}
		ResourceLocation id = BuiltInRegistries.ITEM.getKey(s.getItem());
		if (!id.getNamespace().equals(NS)) {
			return 0;
		}
		return switch (id.getPath()) {
			case "golden_bouquet" -> (int) Casino.num("bouquetStage");
			case "diamond_ring" -> (int) Casino.num("ringStage");
			default -> 0;
		};
	}

	/** A shop offer's lock: the Waifu Case, or a Bouquet or Ring sold on its own. */
	static int stageFor(Shop.Entry e) {
		if (!present()) {
			return 0;
		}
		if ("case:waifu".equals(e.action)) {
			return (int) Casino.num("waifuCaseStage");
		}
		return e.action == null ? stageFor(e.stack) : 0;
	}

	static boolean locked(int stage) {
		return stage > 0 && Goals.stagesCleared() < stage;
	}

	static String lockLine(int stage) {
		return "Locked until " + stage + (stage == 1 ? " stage is" : " stages are") + " cleared (" + Goals.stagesCleared() + " so far)";
	}

	private static boolean refuseGift(Player player, ItemStack held, Entity target) {
		if (!(player instanceof ServerPlayer p) || !isWaifu(target)) {
			return false;
		}
		int stage = stageFor(held);
		if (!locked(stage)) {
			return false;
		}
		p.displayClientMessage(Component.literal(held.getHoverName().getString() + ": " + lockLine(stage)).withStyle(ChatFormatting.RED), true);
		p.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6f, 1.2f);
		return true;
	}

	// ------------------------------------------------------------------ milestones

	private static void checkLevels() {
		if (noLevels || vars == null) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Object v;
			try {
				v = p.getData(vars);
			} catch (RuntimeException ex) {
				continue;
			}
			if (v == null) {
				continue;
			}
			if (levelFields == null) {
				levelFields = Arrays.stream(v.getClass().getFields()).filter(f -> f.getName().startsWith("level_") && f.getType() == double.class).toList();
				Bubble.LOG.info("Waifus: watching {} waifu levels", levelFields.size());
			}
			for (Field f : levelFields) {
				double level;
				try {
					level = f.getDouble(v);
				} catch (IllegalAccessException ex) {
					continue;
				}
				if (level >= 10 && tens.add(p.getStringUUID() + ":" + f.getName().substring(6))) {
					dirty = true;
					reachedTen(p, pretty(f.getName().substring(6)));
				}
			}
		}
	}

	private static void reachedTen(ServerPlayer p, String waifu) {
		server.getPlayerList().broadcastSystemMessage(Component.literal("♥ " + p.getGameProfile().getName() + " and " + waifu + " reached level 10!")
				.withStyle(ChatFormatting.LIGHT_PURPLE), false);
		RunLog.add(RunLog.EVENT, p.getGameProfile().getName() + " got " + waifu + " to level 10");
		Eidolons.waifuTen(p, (long) Casino.num("msWaifu10"), waifu);
	}

	/** Victory: Eidolons for everyone with a tamed waifu still alive (out of her totem, anywhere loaded). */
	static void victory() {
		long n = (long) Casino.num("msWaifuWin");
		if (server == null || !present() || n <= 0) {
			return;
		}
		Set<UUID> owners = new HashSet<>();
		for (ServerLevel level : server.getAllLevels()) {
			for (Entity e : level.getAllEntities()) {
				if (e instanceof TamableAnimal t && t.isAlive() && t.isTame() && t.getOwnerUUID() != null && isWaifu(t)) {
					owners.add(t.getOwnerUUID());
				}
			}
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (owners.contains(p.getUUID())) {
				Eidolons.award(p, n, "for finishing the run with your waifu");
			}
		}
	}

	private static void died(LivingDeathEvent e) {
		if (!(e.getEntity() instanceof TamableAnimal t) || t.level().isClientSide() || server == null || !t.isTame() || !isWaifu(t)
				|| !Casino.on("waifuDeaths") || t.getOwnerUUID() == null) {
			return;
		}
		UUID owner = t.getOwnerUUID();
		ServerPlayer o = server.getPlayerList().getPlayer(owner);
		Component msg = Component.literal("✖ ").withStyle(ChatFormatting.RED)
				.append(t.getCombatTracker().getDeathMessage().copy().withStyle(ChatFormatting.GRAY))
				.append(Component.literal(o != null ? " (" + o.getGameProfile().getName() + "'s waifu)" : "").withStyle(ChatFormatting.DARK_GRAY));
		for (ServerPlayer q : server.getPlayerList().getPlayers()) {
			if (!q.getUUID().equals(owner)) { // the owner already gets the game's own death message
				q.sendSystemMessage(msg);
			}
		}
		RunLog.add(RunLog.EVENT, t.getName().getString() + " (" + (o != null ? o.getGameProfile().getName() : "someone") + "'s waifu) died");
	}

	private static final Map<String, String> NAMES = Map.ofEntries(Map.entry("zerotwo", "Zero Two"), Map.entry("earthchan", "Earth-Chan"),
			Map.entry("vaultgirl", "Vault Girl"), Map.entry("hex", "Hex Maniac"), Map.entry("internet", "Internet Explorer-Chan"),
			Map.entry("peach", "Princess Peach"), Map.entry("glados", "GLaDOS"));

	static String pretty(String id) {
		String n = NAMES.get(id);
		return n != null ? n : id.isEmpty() ? id : Character.toUpperCase(id.charAt(0)) + id.substring(1);
	}

	static String status() {
		if (!present()) {
			return "Waifus: Waifucraft isn't installed";
		}
		return "Waifus: pets come along " + (Casino.on("bringPets") ? "on" : "off") + ", bouquets after " + (int) Casino.num("bouquetStage")
				+ " stages, rings after " + (int) Casino.num("ringStage") + ", " + tens.size() + " at level 10 this world";
	}

	// ------------------------------------------------------------------ world file

	private static Path file() {
		return server.getWorldPath(LevelResource.ROOT).resolve("bubble-waifus.json");
	}

	private static void load() {
		tens.clear();
		dirty = false;
		try {
			Path f = file();
			if (Files.exists(f)) {
				JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
				if (o.has("levelTen")) {
					o.getAsJsonArray("levelTen").forEach(x -> tens.add(x.getAsString()));
				}
			}
		} catch (Exception ex) {
			Bubble.LOG.warn("Waifus: couldn't read bubble-waifus.json", ex);
		}
	}

	private static void save() {
		if (server == null || !dirty) {
			return;
		}
		try {
			JsonObject o = new JsonObject();
			JsonArray a = new JsonArray();
			new ArrayList<>(tens).forEach(a::add);
			o.add("levelTen", a);
			Files.writeString(file(), GSON.toJson(o));
			dirty = false;
		} catch (Exception ex) {
			Bubble.LOG.warn("Waifus: couldn't save bubble-waifus.json", ex);
		}
	}
}
