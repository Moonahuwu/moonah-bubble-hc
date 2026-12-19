package moonahmc.bubble;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Holder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The mid-run wheel's "Reverse Tag": one player is IT and holds a bundle of mobility items (they get Speed, Jump Boost
 * and Glowing to run with). The first player to hit them steals it all and becomes IT. Whoever is IT when the time runs
 * out keeps the bundle; everyone else who landed a tag gets one mobility item. Tags do no damage, IT can't hurt anyone,
 * and IT doesn't count toward the bubble's center while it lasts (running away doesn't drag the bubble along).
 */
final class ReverseTag {
	private static final int GRACE_TICKS = 40; // the new IT can't be tagged straight away
	private static final int NO_TAGBACK_TICKS = 100; // and the old IT can't tag them back for a bit longer
	private static final List<Holder<MobEffect>> RUN_EFFECTS = List.of(MobEffects.MOVEMENT_SPEED, MobEffects.JUMP, MobEffects.GLOWING);

	private static UUID it;
	private static UUID lastIt;
	private static int endAt;
	private static int startedAt;
	private static int graceUntil;
	private static int noTagBackUntil;
	private static final List<JsonElement> bundle = new ArrayList<>();
	private static final List<JsonElement> pool = new ArrayList<>();
	private static final Set<UUID> taggers = new HashSet<>();
	private static ServerBossEvent bar;

	private ReverseTag() {
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
		bus.addListener((ServerStoppedEvent e) -> reset());
		bus.addListener(ReverseTag::onAttack);
		if (Boolean.getBoolean("bubble.devtest")) {
			// stand-ins: A plays alone (gets the bundle), then B is IT, A tags B, B tries to tag straight back
			bus.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(
					net.minecraft.commands.Commands.literal("tagtest").requires(src -> src.hasPermission(2)).executes(ctx -> {
						var level = ctx.getSource().getLevel();
						JsonObject action = Wheel.midAction("reverse_tag");
						ServerPlayer a = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "TagA"));
						ServerPlayer b = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "TagB"));
						var at = ctx.getSource().getPosition();
						a.moveTo(at.x, at.y, at.z);
						b.moveTo(at.x + 1, at.y, at.z);
						start(level.getServer(), List.of(a), a, action);
						List<String> inv = new ArrayList<>();
						a.getInventory().items.stream().filter(st -> !st.isEmpty()).forEach(st -> inv.add(st.getCount() + "x " + BuiltInRegistries.ITEM.getKey(st.getItem())));
						Bubble.LOG.info("tagtest: solo pool {} entries, A got {}", pool.size(), inv);
						start(level.getServer(), List.of(a, b), b, action);
						Bubble.LOG.info("tagtest: running {}, B is IT {}, B speed {}", running(), isIt(b), b.hasEffect(MobEffects.MOVEMENT_SPEED));
						graceUntil = 0;
						float hb = b.getHealth();
						a.attack(b);
						Bubble.LOG.info("tagtest: after A hits B: A is IT {}, B is IT {}, taggers {}, B health {} -> {}, B speed {}, A speed {}",
								isIt(a), isIt(b), taggers.size(), hb, b.getHealth(), b.hasEffect(MobEffects.MOVEMENT_SPEED), a.hasEffect(MobEffects.MOVEMENT_SPEED));
						graceUntil = 0;
						b.attack(a);
						Bubble.LOG.info("tagtest: B tags straight back: A still IT {} (no tag-backs)", isIt(a));
						return 1;
					})));
		}
		bus.addListener((LivingIncomingDamageEvent e) -> {
			if (it == null) {
				return;
			}
			// no hurting between IT and the chasers while it's on (arrows, swords, anything)
			if (e.getSource().getEntity() instanceof Player attacker && e.getEntity() instanceof Player victim
					&& (isIt(victim) || isIt(attacker)) && attacker != victim) {
				e.setCanceled(true);
			}
		});
	}

	static boolean running() {
		return it != null;
	}

	/** The player who is IT right now (they don't move the bubble's center). */
	static boolean isIt(Player p) {
		return it != null && it.equals(p.getUUID());
	}

	static void start(MinecraftServer server, List<ServerPlayer> players, ServerPlayer target, JsonObject a) {
		if (target == null) {
			return;
		}
		if (running()) {
			server.getPlayerList().broadcastSystemMessage(Component.literal("🏃 A game of Reverse Tag is already on.").withStyle(ChatFormatting.GRAY), false);
			return;
		}
		pool.clear();
		if (a.has("pool")) {
			for (JsonElement el : a.getAsJsonArray("pool")) {
				if (exists(el)) {
					pool.add(el);
				}
			}
		}
		if (pool.isEmpty()) {
			Bubble.LOG.warn("Reverse Tag: no items in the pool exist");
			return;
		}
		List<JsonElement> shuffled = new ArrayList<>(pool);
		java.util.Collections.shuffle(shuffled, new java.util.Random(target.getRandom().nextLong()));
		int size = Math.max(1, Math.min(shuffled.size(), a.has("bundle") ? a.get("bundle").getAsInt() : 3));
		bundle.clear();
		bundle.addAll(shuffled.subList(0, size));
		MutableComponent names = names(bundle);

		long others = players.stream().filter(p -> p != target && BubbleServer.counts(p)).count();
		if (others == 0) {
			server.getPlayerList().broadcastSystemMessage(Component.literal("🏃 Reverse Tag, but nobody's around to chase " + target.getGameProfile().getName()
					+ ". They just keep: ").withStyle(ChatFormatting.GREEN).append(names), false);
			bundle.forEach(el -> give(target, el));
			bundle.clear();
			return;
		}
		int now = server.getTickCount();
		int seconds = Math.max(10, Math.min(300, a.has("seconds") ? a.get("seconds").getAsInt() : 30));
		startedAt = now;
		endAt = now + seconds * 20;
		it = target.getUUID();
		lastIt = null;
		graceUntil = now + GRACE_TICKS;
		noTagBackUntil = 0;
		taggers.clear();
		bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_10);
		server.getPlayerList().getPlayers().forEach(bar::addPlayer);
		applyRun(target);
		updateBar(server);
		server.getPlayerList().broadcastSystemMessage(Component.literal("🏃 Reverse Tag! ").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
				.append(Component.literal(target.getGameProfile().getName() + " is IT and holding ").withStyle(ChatFormatting.GREEN))
				.append(names)
				.append(Component.literal(". Hit them to steal it all; whoever has it after " + seconds
						+ " seconds keeps it. Everyone who lands a tag gets a mobility item too. Tags don't hurt.").withStyle(ChatFormatting.GREEN)), false);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			p.playNotifySound(SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), SoundSource.MASTER, 0.9f, 1.2f);
		}
		Bubble.LOG.info("Reverse Tag: {} is IT for {}s, bundle {}", target.getGameProfile().getName(), seconds, bundle);
	}

	private static void onAttack(AttackEntityEvent e) {
		if (it == null || !(e.getEntity() instanceof ServerPlayer attacker) || !(e.getTarget() instanceof ServerPlayer victim)) {
			return;
		}
		if (isIt(attacker)) {
			e.setCanceled(true); // IT can't hurt the chasers
			return;
		}
		if (!isIt(victim)) {
			return;
		}
		e.setCanceled(true); // a tag, not a hit
		if (!BubbleServer.counts(attacker)) {
			return;
		}
		int now = attacker.server.getTickCount();
		if (now < graceUntil) {
			attacker.displayClientMessage(Component.literal("Just tagged, give them a second!").withStyle(ChatFormatting.YELLOW), true);
			return;
		}
		if (attacker.getUUID().equals(lastIt) && now < noTagBackUntil) {
			attacker.displayClientMessage(Component.literal("No tag-backs yet!").withStyle(ChatFormatting.YELLOW), true);
			return;
		}
		pass(attacker.server, victim, attacker, true);
	}

	/** IT moves from {@code from} (null if they left) to {@code to}. */
	private static void pass(MinecraftServer server, ServerPlayer from, ServerPlayer to, boolean tagged) {
		int now = server.getTickCount();
		if (from != null) {
			clearRun(from);
		}
		lastIt = from != null ? from.getUUID() : null;
		it = to.getUUID();
		graceUntil = now + GRACE_TICKS;
		noTagBackUntil = now + NO_TAGBACK_TICKS;
		if (tagged) {
			taggers.add(to.getUUID());
		}
		applyRun(to);
		updateBar(server);
		String msg = tagged ? to.getGameProfile().getName() + " tagged " + from.getGameProfile().getName() + "! " + to.getGameProfile().getName() + " is IT."
				: "IT passes to " + to.getGameProfile().getName() + ".";
		server.getPlayerList().broadcastSystemMessage(Component.literal("🏃 " + msg).withStyle(ChatFormatting.GREEN), false);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 1f, p == to ? 1.6f : 0.8f);
		}
		to.displayClientMessage(Component.literal("You're IT! Run!").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), true);
	}

	private static void tick(MinecraftServer server) {
		if (it == null) {
			return;
		}
		int now = server.getTickCount();
		ServerPlayer holder = server.getPlayerList().getPlayer(it);
		List<ServerPlayer> playing = server.getPlayerList().getPlayers().stream().filter(BubbleServer::counts).toList();
		if (holder == null || !BubbleServer.counts(holder)) {
			List<ServerPlayer> options = playing.stream().filter(p -> holder == null || p != holder).toList();
			if (options.size() < 2) {
				end(server, options.isEmpty() ? null : options.get(0));
				return;
			}
			pass(server, holder, options.get(server.overworld().random.nextInt(options.size())), false);
			return;
		}
		if (playing.size() < 2 || now >= endAt) {
			end(server, holder);
			return;
		}
		if (now % 10 == 0) {
			server.getPlayerList().getPlayers().forEach(bar::addPlayer);
			updateBar(server);
		}
		if (now % 20 == 0) {
			applyRun(holder);
			int left = (endAt - now) / 20;
			if (left <= 5) {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					p.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.MASTER, 1f, 1.4f);
				}
			}
		}
	}

	private static void end(MinecraftServer server, ServerPlayer holder) {
		List<JsonElement> prize = new ArrayList<>(bundle);
		Set<UUID> tagged = new HashSet<>(taggers);
		List<JsonElement> rewards = new ArrayList<>(pool);
		if (holder != null) {
			clearRun(holder);
		}
		reset();
		if (holder == null) {
			server.getPlayerList().broadcastSystemMessage(Component.literal("🏃 Reverse Tag is over: nobody's left to keep the prize.").withStyle(ChatFormatting.GRAY), false);
			return;
		}
		server.getPlayerList().broadcastSystemMessage(Component.literal("🏃 Time! ").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
				.append(Component.literal(holder.getGameProfile().getName() + " keeps ").withStyle(ChatFormatting.GREEN))
				.append(names(prize)).append(Component.literal(".").withStyle(ChatFormatting.GREEN)), false);
		holder.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1f, 1f);
		prize.forEach(el -> give(holder, el));
		for (UUID id : tagged) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null && p != holder && !rewards.isEmpty()) {
				JsonElement el = rewards.get(p.getRandom().nextInt(rewards.size()));
				p.sendSystemMessage(Component.literal("🏃 For your tag: ").withStyle(ChatFormatting.GREEN).append(names(List.of(el))));
				give(p, el);
			}
		}
		Bubble.LOG.info("Reverse Tag: {} kept the bundle, {} tagger(s) rewarded", holder.getGameProfile().getName(), tagged.size());
	}

	private static void reset() {
		if (bar != null) {
			bar.removeAllPlayers();
		}
		bar = null;
		it = null;
		lastIt = null;
		bundle.clear();
		taggers.clear();
	}

	private static void updateBar(MinecraftServer server) {
		if (bar == null) {
			return;
		}
		ServerPlayer holder = server.getPlayerList().getPlayer(it);
		int now = server.getTickCount();
		int left = Math.max(0, (endAt - now + 19) / 20);
		bar.setName(Component.literal("🏃 IT: " + (holder != null ? holder.getGameProfile().getName() : "?") + " · hit them to steal the prize · " + left + "s")
				.withStyle(ChatFormatting.GREEN));
		bar.setProgress(Math.max(0f, Math.min(1f, (endAt - now) / (float) Math.max(1, endAt - startedAt))));
	}

	private static void applyRun(ServerPlayer p) {
		int ticks = Math.max(40, endAt - p.server.getTickCount() + 20);
		p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 1, false, false, true));
		p.addEffect(new MobEffectInstance(MobEffects.JUMP, ticks, 1, false, false, true));
		p.addEffect(new MobEffectInstance(MobEffects.GLOWING, ticks, 0, false, false, false));
	}

	private static void clearRun(ServerPlayer p) {
		RUN_EFFECTS.forEach(p::removeEffect);
	}

	/** A pool entry is one give ({"item": ..., "count": ..., "charged": ...}) or a list of them given together. */
	private static boolean exists(JsonElement el) {
		JsonObject first = el.isJsonArray() ? (el.getAsJsonArray().isEmpty() ? null : el.getAsJsonArray().get(0).getAsJsonObject()) : el.getAsJsonObject();
		return first != null && first.has("item") && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(first.get("item").getAsString()));
	}

	private static void give(ServerPlayer p, JsonElement el) {
		if (el.isJsonArray()) {
			for (JsonElement x : el.getAsJsonArray()) {
				Wheel.givePlayer(p, x.getAsJsonObject());
			}
		} else {
			Wheel.givePlayer(p, el.getAsJsonObject());
		}
	}

	private static MutableComponent names(List<JsonElement> entries) {
		MutableComponent out = Component.empty();
		for (int i = 0; i < entries.size(); i++) {
			if (i > 0) {
				out.append(Component.literal(i == entries.size() - 1 ? " and " : ", ").withStyle(ChatFormatting.GREEN));
			}
			JsonElement el = entries.get(i);
			JsonArray list = el.isJsonArray() ? el.getAsJsonArray() : null;
			JsonObject first = list != null ? list.get(0).getAsJsonObject() : el.getAsJsonObject();
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(first.get("item").getAsString())));
			int count = first.has("count") ? first.get("count").getAsInt() : 1;
			out.append(stack.getHoverName().copy().withStyle(ChatFormatting.AQUA))
					.append(Component.literal(count > 1 ? " ×" + count : "").withStyle(ChatFormatting.AQUA))
					.append(Component.literal(list != null && list.size() > 1 ? " (+ extras)" : "").withStyle(ChatFormatting.GRAY));
		}
		return out;
	}
}
