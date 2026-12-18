package moonahmc.bubble;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Run-long buffs from the wheel (1.55.0): good news for everyone that lasts until the world ends. Unlike a run
 * modifier a buff has levels: landing on it again adds one, up to its "max"; at the top it pays a little Strange
 * Matter instead, so the slice is never a dud.
 * <p>
 * What a buff does is written in the wheel file (config/bubble-wheel.json), not here. A "buff" action has an "id",
 * a "max" (levels, 1 if left out), a "text" (what one level gives, for chat and the HUD) and any of:
 * <ul>
 * <li>"attribute" + "amount" (+ "op": "add", "multiply_base" or "multiply_total"; "add" if left out), or a list of
 * those in "attributes": any attribute a player has, by id;</li>
 * <li>"damage": that much more damage dealt to mobs, as a fraction (0.1 = +10%), whatever the weapon;</li>
 * <li>"matter": that much more Strange Matter earned (0.15 = +15%);</li>
 * <li>"regen": health points given back every 5 seconds;</li>
 * <li>"consolation": Strange Matter for everyone when it's already at "max" (100 if left out).</li>
 * </ul>
 * Each level adds the same again. What's on is kept in the world's bubble-buffs.json (with what it does, so a later
 * change to the wheel file doesn't alter a run in progress). /bubble buffs lists them; /bubble wheel clear buffs
 * takes them off.
 */
final class RunBuffs {
	record Part(String attribute, double amount, AttributeModifier.Operation op) {
	}

	private static final class Buff {
		String id;
		String name;
		String text = "";
		int level;
		int max = 1;
		double damage;
		double matter;
		double regen;
		final List<Part> parts = new ArrayList<>();
	}

	private static final Map<String, Buff> buffs = new LinkedHashMap<>();
	/** Attribute changes of buffs that were taken off, still to be removed from the players who have them. */
	private record Stale(String attribute, ResourceLocation key) {
	}

	private static final List<Stale> stale = new ArrayList<>();
	private static MinecraftServer server;
	private static Path file;

	private RunBuffs() {
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerStartedEvent e) -> {
			server = e.getServer();
			file = server.getWorldPath(LevelResource.ROOT).resolve("bubble-buffs.json");
			load();
		});
		bus.addListener((ServerStoppedEvent e) -> server = null);
		bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
			if (e.getEntity() instanceof ServerPlayer p) {
				p.server.execute(() -> apply(p));
			}
		});
		bus.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
			if (e.getEntity() instanceof ServerPlayer p) {
				p.server.execute(() -> apply(p));
			}
		});
		bus.addListener((ServerTickEvent.Post e) -> {
			if (buffs.isEmpty() && stale.isEmpty()) {
				return;
			}
			long t = e.getServer().getTickCount();
			if (t % 40 == 0) {
				e.getServer().getPlayerList().getPlayers().forEach(RunBuffs::apply);
				stale.clear();
			}
			if (t % 100 == 0 && !Lobby.active()) {
				double heal = 0;
				for (Buff b : buffs.values()) {
					heal += b.regen * b.level;
				}
				if (heal > 0) {
					for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
						if (BubbleServer.counts(p) && !Revive.isDown(p) && p.getHealth() < p.getMaxHealth()) {
							p.heal((float) heal);
						}
					}
				}
			}
		});
		// more damage dealt: on the damage itself, so it covers bows, magic and modded weapons (never other players)
		bus.addListener((LivingIncomingDamageEvent e) -> {
			if (buffs.isEmpty() || e.getEntity().level().isClientSide || e.getEntity() instanceof Player
					|| !(e.getSource().getEntity() instanceof ServerPlayer)) {
				return;
			}
			double bonus = damageBonus();
			if (bonus > 0) {
				e.setAmount((float) (e.getAmount() * (1 + bonus)));
			}
		});
	}

	static double damageBonus() {
		double sum = 0;
		for (Buff b : buffs.values()) {
			sum += b.damage * b.level;
		}
		return sum;
	}

	/** How much more Strange Matter everyone earns, as a fraction (Matter.earn). */
	static double matterBonus() {
		double sum = 0;
		for (Buff b : buffs.values()) {
			sum += b.matter * b.level;
		}
		return sum;
	}

	static boolean any() {
		return !buffs.isEmpty();
	}

	/** Wheel action {"type": "buff", ...}: one more level of it for everyone, or the consolation at the top. */
	static void gain(JsonObject a, String sliceName) {
		if (server == null) {
			return;
		}
		String id = a.has("id") ? a.get("id").getAsString() : sliceName.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
		Buff b = buffs.get(id);
		if (b == null) {
			b = new Buff();
			b.id = id;
			b.name = sliceName;
			read(b, a);
			if (b.parts.isEmpty() && b.damage == 0 && b.matter == 0 && b.regen == 0) {
				Bubble.LOG.warn("Wheel: the buff '{}' does nothing (no attribute, damage, matter or regen)", id);
				return;
			}
		}
		if (buffs.containsKey(id) && b.level >= b.max) {
			double sorry = a.has("consolation") ? a.get("consolation").getAsDouble() : 100;
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (sorry > 0) {
					Matter.earn(p, sorry);
				}
			}
			server.getPlayerList().broadcastSystemMessage(Component.literal("★ " + b.name + " is already at its highest level"
					+ (sorry > 0 ? ": +" + Matter.format(sorry) + " Strange Matter each instead." : ".")).withStyle(ChatFormatting.GOLD), false);
			return;
		}
		b.level++;
		buffs.put(id, b);
		save();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			double healthBefore = p.getMaxHealth();
			apply(p);
			if (p.isAlive() && p.getMaxHealth() > healthBefore) {
				p.heal((float) (p.getMaxHealth() - healthBefore)); // new hearts arrive full
			}
			BubbleServer.title(p, Component.literal(b.name.toUpperCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					Component.literal(b.text.isEmpty() ? "For the rest of the run" : b.text + ", for the rest of the run").withStyle(ChatFormatting.WHITE), 5, 50, 15);
			p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.9f, 0.8f);
		}
		server.getPlayerList().broadcastSystemMessage(Component.literal("★ " + label(b)).withStyle(ChatFormatting.GOLD)
				.append(Component.literal(b.text.isEmpty() ? " for the rest of the run" : ": " + b.text + ", for the rest of the run")
						.withStyle(ChatFormatting.GRAY)), false);
		Goals.broadcast();
		Bubble.LOG.info("Run buff: {} is now level {} of {}", id, b.level, b.max);
	}

	private static String label(Buff b) {
		return b.max > 1 ? b.name + " " + b.level + "/" + b.max : b.name;
	}

	/** Takes every buff off (/bubble wheel clear). Returns how many there were. */
	static int clear() {
		int n = buffs.size();
		if (n == 0) {
			return 0;
		}
		for (Buff b : buffs.values()) {
			for (int i = 0; i < b.parts.size(); i++) {
				stale.add(new Stale(b.parts.get(i).attribute, key(b, i)));
			}
		}
		buffs.clear();
		save();
		if (server != null) {
			server.getPlayerList().getPlayers().forEach(RunBuffs::apply);
			stale.clear();
		}
		Goals.broadcast();
		return n;
	}

	/** For the goals HUD, under the run modifiers: a few lines at most. */
	static List<String> hudLines() {
		List<String> out = new ArrayList<>();
		int shown = 0;
		for (Buff b : buffs.values()) {
			if (shown == 3 && buffs.size() > 4) {
				out.add("+" + (buffs.size() - 3) + " more buffs (/bubble buffs)");
				break;
			}
			out.add("★ " + label(b));
			shown++;
		}
		return out;
	}

	/** /bubble buffs: what's on, for whoever asks. */
	static List<Component> describe() {
		List<Component> out = new ArrayList<>();
		if (buffs.isEmpty()) {
			out.add(Component.literal("No run buffs yet. They come from the wheel.").withStyle(ChatFormatting.GRAY));
			return out;
		}
		out.add(Component.literal("Run buffs (everyone has them, until the run ends):").withStyle(ChatFormatting.GOLD));
		for (Buff b : buffs.values()) {
			out.add(Component.literal("  ★ " + label(b)).withStyle(ChatFormatting.YELLOW)
					.append(Component.literal(b.text.isEmpty() ? "" : "  " + b.text + (b.level > 1 ? " (×" + b.level + ")" : "")).withStyle(ChatFormatting.GRAY)));
		}
		return out;
	}

	private static ResourceLocation key(Buff b, int part) {
		String safe = b.id.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_]+", "_");
		return ResourceLocation.fromNamespaceAndPath(Bubble.MOD_ID, "buff_" + safe + "_" + part);
	}

	/** Puts every buff's attribute changes on this player, at the level it has now (and takes off what's gone). */
	static void apply(ServerPlayer p) {
		for (Stale old : stale) {
			var attr = BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.parse(old.attribute));
			AttributeInstance inst = attr.isEmpty() ? null : p.getAttribute(attr.get());
			if (inst != null) {
				inst.removeModifier(old.key);
			}
		}
		for (Buff b : buffs.values()) {
			for (int i = 0; i < b.parts.size(); i++) {
				Part part = b.parts.get(i);
				var attr = BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.parse(part.attribute));
				if (attr.isEmpty()) {
					continue;
				}
				AttributeInstance inst = p.getAttribute(attr.get());
				if (inst == null) {
					continue;
				}
				ResourceLocation rl = key(b, i);
				double amount = part.amount * b.level;
				AttributeModifier current = inst.getModifier(rl);
				if (current == null || current.amount() != amount || current.operation() != part.op) {
					inst.addOrUpdateTransientModifier(new AttributeModifier(rl, amount, part.op));
				}
			}
		}
		if (p.getHealth() > p.getMaxHealth()) {
			p.setHealth(p.getMaxHealth());
		}
	}

	// ------------------------------------------------------------------ reading and the file

	private static AttributeModifier.Operation op(String name) {
		return switch (name == null ? "" : name) {
			case "multiply_base" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
			case "multiply_total" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
			default -> AttributeModifier.Operation.ADD_VALUE;
		};
	}

	private static String opName(AttributeModifier.Operation op) {
		return switch (op) {
			case ADD_MULTIPLIED_BASE -> "multiply_base";
			case ADD_MULTIPLIED_TOTAL -> "multiply_total";
			default -> "add";
		};
	}

	private static void part(Buff b, JsonObject o) {
		if (!o.has("attribute") || !o.has("amount")) {
			return;
		}
		String attribute = o.get("attribute").getAsString();
		ResourceLocation rl = ResourceLocation.tryParse(attribute);
		if (rl == null || !BuiltInRegistries.ATTRIBUTE.containsKey(rl)) {
			Bubble.LOG.warn("Wheel: the buff '{}' names an attribute that doesn't exist: {}", b.id, attribute);
			return;
		}
		b.parts.add(new Part(attribute, o.get("amount").getAsDouble(), op(o.has("op") ? o.get("op").getAsString() : null)));
	}

	/** Fills a buff in from a wheel action, or from the saved file (same shape). */
	private static void read(Buff b, JsonObject a) {
		b.max = Math.max(1, a.has("max") ? a.get("max").getAsInt() : 1);
		b.text = a.has("text") ? a.get("text").getAsString() : "";
		b.damage = a.has("damage") ? a.get("damage").getAsDouble() : 0;
		b.matter = a.has("matter") ? a.get("matter").getAsDouble() : 0;
		b.regen = a.has("regen") ? a.get("regen").getAsDouble() : 0;
		b.parts.clear();
		part(b, a);
		if (a.has("attributes")) {
			for (JsonElement e : a.getAsJsonArray("attributes")) {
				part(b, e.getAsJsonObject());
			}
		}
	}

	private static void load() {
		buffs.clear();
		stale.clear();
		try {
			if (Files.exists(file)) {
				JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				for (String id : root.keySet()) {
					JsonObject o = root.getAsJsonObject(id);
					Buff b = new Buff();
					b.id = id;
					b.name = o.has("name") ? o.get("name").getAsString() : id;
					read(b, o);
					b.level = Math.max(1, Math.min(b.max, o.has("level") ? o.get("level").getAsInt() : 1));
					buffs.put(id, b);
				}
			}
		} catch (Exception e) {
			Bubble.LOG.error("Could not read {}", file, e);
		}
	}

	private static void save() {
		if (file == null) {
			return;
		}
		try {
			JsonObject root = new JsonObject();
			for (Buff b : buffs.values()) {
				JsonObject o = new JsonObject();
				o.addProperty("name", b.name);
				o.addProperty("level", b.level);
				o.addProperty("max", b.max);
				o.addProperty("text", b.text);
				if (b.damage != 0) {
					o.addProperty("damage", b.damage);
				}
				if (b.matter != 0) {
					o.addProperty("matter", b.matter);
				}
				if (b.regen != 0) {
					o.addProperty("regen", b.regen);
				}
				JsonArray parts = new JsonArray();
				for (Part part : b.parts) {
					JsonObject po = new JsonObject();
					po.addProperty("attribute", part.attribute);
					po.addProperty("amount", part.amount);
					po.addProperty("op", opName(part.op));
					parts.add(po);
				}
				o.add("attributes", parts);
				root.add(b.id, o);
			}
			Files.writeString(file, root.toString());
		} catch (Exception e) {
			Bubble.LOG.error("Could not save {}", file, e);
		}
	}
}
