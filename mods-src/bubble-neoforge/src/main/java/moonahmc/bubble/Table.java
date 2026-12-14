package moonahmc.bubble;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import moonahmc.bubble.net.PayloadTypeRegistry;
import moonahmc.bubble.net.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The live table on the Gamble side of the shop: one shared game at a time (Plinko, Roulette, Blackjack, Crash) that
 * switches to the next one every few minutes. Everyone at the table sees everyone's bets, balls, hands and cash-outs;
 * big wins and each switch are told to the whole server. All the dice are rolled here (clients only draw).
 *
 * The client screen is client/TableScreen. Messages are small JSON strings both ways (see {@link Msg} / {@link Act}).
 * Settings: config/bubble-table.json (ops change them from the table's Admin row).
 */
public final class Table {
	public static final String[] GAMES = {"plinko", "roulette", "blackjack", "crash"};
	public static final String[] NAMES = {"Plinko", "Roulette", "Blackjack", "Crash"};

	// Plinko: 12 rows, a ball takes this many ticks per row
	public static final int PLINKO_ROWS = 12;
	public static final int PLINKO_ROW_TICKS = 5;
	/** Multipliers for the 13 slots, by risk (Low, Medium, High). About 99% back on average. */
	public static final double[][] PLINKO = {
			{10, 3, 1.6, 1.4, 1.1, 1, 0.5, 1, 1.1, 1.4, 1.6, 3, 10},
			{33, 11, 4, 2, 1.1, 0.6, 0.3, 0.6, 1.1, 2, 4, 11, 33},
			{170, 24, 8.1, 2, 0.7, 0.2, 0.2, 0.2, 0.7, 2, 8.1, 24, 170}};
	private static final int PLINKO_IN_FLIGHT = 6;

	// Roulette: a 15-slot wheel, 0 green (x14), 1-7 red (x2), 8-14 black (x2), in this order around the strip
	public static final int[] ROULETTE_ORDER = {0, 11, 5, 10, 6, 9, 7, 8, 1, 14, 2, 13, 3, 12, 4};
	public static final int ROULETTE_SPIN = 120;

	/** Crash: the multiplier is e^(K * ticks since the start): 2x at 10 s, 4x at 20 s, 10x at 33 s. */
	public static final double CRASH_K = 0.0035;
	private static final double CRASH_MAX = 100;

	// Round phases (Plinko has none: every ball is its own round)
	public static final int IDLE = 0; // waiting for the first bet
	public static final int BETTING = 1; // counting down, bets still welcome
	public static final int RUN = 2; // spinning / playing / rising
	public static final int DEALER = 3; // blackjack: the dealer's turn
	public static final int DONE = 4; // showing the result

	private static final int BET_TICKS_ROULETTE = 300;
	private static final int BET_TICKS_CRASH = 200;
	private static final int BET_TICKS_BLACKJACK = 240;
	private static final int PLAY_TICKS_BLACKJACK = 500;
	public static final int DEALER_CARD_TICKS = 16;
	private static final int DONE_TICKS = 80;
	private static final int MAX_SEATS = 6;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final RandomSource RNG = RandomSource.create();

	// ------------------------------------------------------------------ settings

	private static boolean on = true;
	private static int minutes = 5;
	private static int minBet = 5;
	private static int maxBet = 1000;

	/** The jackpot: a share of every bet goes in; edge-slot Plinko balls, 50x+ cash-outs and Roulette Roulette's green win it. */
	private static double jackpot = 250;
	public static final double JACKPOT_SEED = 250;
	public static final double JACKPOT_CUT = 0.02;
	public static final double CRASH_JACKPOT = 50;
	/** Hot Table: winning payouts are this much bigger. */
	public static final double HOT = 1.5;
	private static boolean infoDirty;
	private static String lastBuffs = "";
	private static final Map<UUID, Long> lastBadBeat = new java.util.HashMap<>();
	/** Roulette Roulette: where it lands (an index into ROULETTE_ORDER) and when the result is applied. */
	private static int rrLanded = -1;
	private static long rrAt;
	private static final boolean[] inRotation = {true, true, true, true};

	// ------------------------------------------------------------------ state

	private static MinecraftServer server;
	private static int game;
	private static long rotateAt;
	/** Time's up: switch as soon as the current round is over. */
	private static boolean wantRotate;
	/** An op picked the next game (-1 = just the next in line). */
	private static int forced = -1;
	private static final Set<UUID> watchers = new HashSet<>();
	private static int phase = IDLE;
	private static long phaseStart;
	private static long phaseEnd;
	private static final ArrayDeque<Double> history = new ArrayDeque<>();
	private static final ArrayDeque<JsonObject> feed = new ArrayDeque<>();

	private record Ball(UUID id, String name, double bet, double mult, long due) {
	}

	private static final List<Ball> balls = new ArrayList<>();

	private static final class Bet {
		final UUID id;
		final String name;
		String on = "";
		double bet;
		double auto;
		double cashed;
		final List<Integer> cards = new ArrayList<>();
		boolean done;
		boolean doubled;
		String result = "";
		double paid;

		Bet(ServerPlayer p) {
			id = p.getUUID();
			name = p.getGameProfile().getName();
		}
	}

	/** This round's bets (roulette: one per player and colour, keyed id+colour; crash and blackjack: one per player). */
	private static final LinkedHashMap<String, Bet> bets = new LinkedHashMap<>();
	private static int rouletteResult;
	private static double crashAt;
	private static final List<Integer> dealer = new ArrayList<>();

	private Table() {
	}

	// ------------------------------------------------------------------ packets

	/** Server → client: {"t":"info"|"state"|"ball"|"say", ...}. */
	public record Msg(String json) implements CustomPacketPayload {
		public static final Type<Msg> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(Bubble.MOD_ID, "table_msg"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Msg> CODEC = StreamCodec.ofMember((m, buf) -> buf.writeUtf(m.json, 1 << 16),
				buf -> new Msg(buf.readUtf(1 << 16)));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	/** Client → server: {"a":"watch"|"drop"|"bet"|"cash"|"hit"|"stand"|"double"|"admin", ...}. */
	public record Act(String json) implements CustomPacketPayload {
		public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(Bubble.MOD_ID, "table_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.ofMember((m, buf) -> buf.writeUtf(m.json, 1024),
				buf -> new Act(buf.readUtf(1024)));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	static void register(PayloadTypeRegistry<RegistryFriendlyByteBuf> s2c, PayloadTypeRegistry<RegistryFriendlyByteBuf> c2s) {
		s2c.register(Msg.ID, Msg.CODEC);
		c2s.register(Act.ID, Act.CODEC);
	}

	static void init() {
		ServerPlayNetworking.registerGlobalReceiver(Act.ID, (payload, context) -> context.server().execute(() -> act(context.player(), payload.json())));
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerStartedEvent e) -> {
			server = e.getServer();
			load();
			if (!inRotation[game]) {
				game = nextGame();
			}
			rotateAt = server.getTickCount() + minutes * 1200L;
		});
		bus.addListener((ServerStoppingEvent e) -> {
			refundAll();
			server = null;
		});
		bus.addListener((ServerTickEvent.Post e) -> tick());
		bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
			if (e.getEntity() instanceof ServerPlayer p) {
				send(p, info());
			}
		});
		bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> watchers.remove(e.getEntity().getUUID()));
	}

	// ------------------------------------------------------------------ settings file

	private static Path file() {
		return FMLPaths.CONFIGDIR.get().resolve("bubble-table.json");
	}

	private static void load() {
		try {
			if (Files.exists(file())) {
				JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
				on = !o.has("enabled") || o.get("enabled").getAsBoolean();
				minutes = clamp(o.has("minutes") ? o.get("minutes").getAsInt() : 5, 1, 60);
				minBet = clamp(o.has("minBet") ? o.get("minBet").getAsInt() : 5, 1, 1_000_000);
				maxBet = clamp(o.has("maxBet") ? o.get("maxBet").getAsInt() : 1000, minBet, 10_000_000);
				jackpot = o.has("jackpot") ? Math.max(JACKPOT_SEED, o.get("jackpot").getAsDouble()) : JACKPOT_SEED;
				if (o.has("games")) {
					JsonObject g = o.getAsJsonObject("games");
					for (int i = 0; i < GAMES.length; i++) {
						inRotation[i] = !g.has(GAMES[i]) || g.get(GAMES[i]).getAsBoolean();
					}
				}
				if (o.has("current")) {
					int i = List.of(GAMES).indexOf(o.get("current").getAsString());
					game = Math.max(0, i);
				}
			}
		} catch (Exception e) {
			Bubble.LOG.error("Could not read {}", file(), e);
		}
		if (!anyInRotation()) {
			inRotation[0] = true;
		}
		save();
	}

	private static void save() {
		JsonObject o = new JsonObject();
		o.addProperty("enabled", on);
		o.addProperty("minutes", minutes);
		o.addProperty("minBet", minBet);
		o.addProperty("maxBet", maxBet);
		JsonObject g = new JsonObject();
		for (int i = 0; i < GAMES.length; i++) {
			g.addProperty(GAMES[i], inRotation[i]);
		}
		o.add("games", g);
		o.addProperty("current", GAMES[game]);
		o.addProperty("jackpot", Math.floor(jackpot));
		try {
			Files.writeString(file(), GSON.toJson(o));
		} catch (Exception e) {
			Bubble.LOG.error("Could not save {}", file(), e);
		}
	}

	private static boolean anyInRotation() {
		for (boolean b : inRotation) {
			if (b) {
				return true;
			}
		}
		return false;
	}

	private static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	// ------------------------------------------------------------------ the clock

	private static long now() {
		return server == null ? 0 : server.getTickCount();
	}

	private static boolean busy() {
		return phase != IDLE || !balls.isEmpty();
	}

	private static int nextGame() {
		if (forced >= 0 && inRotation[forced]) {
			return forced;
		}
		for (int k = 1; k <= GAMES.length; k++) {
			int i = (game + k) % GAMES.length;
			if (inRotation[i]) {
				return i;
			}
		}
		return game;
	}

	private static void tick() {
		if (server == null) {
			return;
		}
		long now = now();
		if (on && now >= rotateAt) {
			wantRotate = true;
		}
		if (wantRotate && !busy()) {
			rotate(nextGame());
		}
		switch (GAMES[game]) {
			case "plinko" -> tickPlinko(now);
			case "roulette" -> tickRoulette(now);
			case "crash" -> tickCrash(now);
			case "blackjack" -> tickBlackjack(now);
			default -> {
			}
		}
		if (now % 40 == 0 && !watchers.isEmpty()) {
			sendState(); // keeps the countdowns honest
		}
		if (now % 40 == 0) {
			String buffs = hot() + "/" + WheelStatus.isOn("bad_beat");
			if (infoDirty || !buffs.equals(lastBuffs)) {
				infoDirty = false;
				lastBuffs = buffs;
				save();
				JsonObject i = info();
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					send(p, i);
				}
			}
		}
		if (rrLanded >= 0 && now >= rrAt) {
			int n = ROULETTE_ORDER[rrLanded];
			rrLanded = -1;
			rouletteOutcome(n);
		}
	}

	private static void rotate(int to) {
		boolean changed = to != game;
		game = to;
		forced = -1;
		wantRotate = false;
		phase = IDLE;
		bets.clear();
		dealer.clear();
		if (changed) {
			history.clear();
			feed.clear();
		}
		rotateAt = now() + minutes * 1200L;
		save();
		JsonObject i = info();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			send(p, i);
		}
		sendState();
		if (changed && on) { // on the action bar: every few minutes in chat would be a lot
			Component line = Component.literal("Live table: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(NAMES[game]).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
					.append(Component.literal(" for " + minutes + " min (Shop › Gamble)").withStyle(ChatFormatting.GRAY));
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				p.displayClientMessage(line, true);
			}
			Bubble.LOG.info("Live table: now {}", NAMES[game]);
		}
	}

	private static void setPhase(int p, int ticks) {
		phase = p;
		phaseStart = now();
		phaseEnd = phaseStart + ticks;
		sendState();
	}

	// ------------------------------------------------------------------ money

	/** Pays anyone, online or not. */
	private static void pay(UUID id, double amount) {
		if (amount <= 0 || server == null) {
			return;
		}
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p != null) {
			Matter.add(p, amount);
		} else {
			Matter.setBalance(id, Matter.balance(id) + amount);
		}
	}

	/** Takes a bet. False (and tells them why) if it's out of limits or they can't afford it. */
	private static boolean take(ServerPlayer p, double bet) {
		if (bet < minBet || bet > maxBet) {
			say(p, "Bets are " + minBet + " to " + Matter.format(maxBet) + ".");
			return false;
		}
		if (!Matter.add(p, -bet)) {
			say(p, "Not enough Strange Matter.");
			return false;
		}
		feedPot(bet);
		return true;
	}

	private static void feedPot(double bet) {
		jackpot += bet * JACKPOT_CUT;
		infoDirty = true;
	}

	// ------------------------------------------------------------------ hot table, bad beat, the jackpot

	static boolean hot() {
		return WheelStatus.isOn("hot_table");
	}

	/** A winning payout, bigger during Hot Table. */
	private static double win(double paid, double bet) {
		return paid > bet && hot() ? paid * HOT : paid;
	}

	/** Bad Beat (wheel): a lost bet brings a zombie right next to you (at most one a second each). */
	private static void lost(UUID id) {
		if (!WheelStatus.isOn("bad_beat") || WheelStatus.dispelled("bad_beat", id)) {
			return;
		}
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p == null || !BubbleServer.counts(p)) {
			return;
		}
		long now = now();
		if (now - lastBadBeat.getOrDefault(id, -100L) < 20) {
			return;
		}
		lastBadBeat.put(id, now);
		var level = p.serverLevel();
		var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
		if (z == null) {
			return;
		}
		net.minecraft.world.phys.Vec3 at = p.position();
		for (int i = 0; i < 12; i++) {
			double a = RNG.nextDouble() * Math.PI * 2;
			double d = 2 + RNG.nextDouble() * 2;
			net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(p.getX() + Math.cos(a) * d, p.getY(), p.getZ() + Math.sin(a) * d);
			if (level.getBlockState(bp).getCollisionShape(level, bp).isEmpty() && level.getBlockState(bp.above()).getCollisionShape(level, bp.above()).isEmpty()
					&& !level.getBlockState(bp.below()).getCollisionShape(level, bp.below()).isEmpty()) {
				at = net.minecraft.world.phys.Vec3.atBottomCenterOf(bp);
				break;
			}
		}
		z.moveTo(at.x, at.y, at.z, RNG.nextFloat() * 360, 0);
		z.finalizeSpawn(level, level.getCurrentDifficultyAt(z.blockPosition()), net.minecraft.world.entity.MobSpawnType.EVENT, null);
		z.setTarget(p);
		level.addFreshEntity(z);
		WheelStatus.markLeaving(z, 120);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, at.x, at.y + 1, at.z, 12, 0.3, 0.5, 0.3, 0.02);
		p.displayClientMessage(Component.literal("Bad beat!").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
	}

	/** Pays the whole pot to one player and starts it again. */
	private static void jackpotTo(UUID id, String name, String how) {
		double won = Math.floor(jackpot);
		jackpot = JACKPOT_SEED;
		infoDirty = true;
		pay(id, won);
		announceJackpot(name + " won the JACKPOT", how, won);
		RunLog.add(RunLog.EVENT, name + " won the table jackpot (" + Matter.format(won) + ", " + how + ")");
	}

	/** Splits the pot between everyone playing. */
	private static void jackpotSplit(String how) {
		List<ServerPlayer> ps = server.getPlayerList().getPlayers().stream().filter(BubbleServer::counts).toList();
		if (ps.isEmpty()) {
			ps = server.getPlayerList().getPlayers();
		}
		if (ps.isEmpty()) {
			return;
		}
		double won = Math.floor(jackpot);
		double each = Math.floor(won / ps.size());
		jackpot = JACKPOT_SEED;
		infoDirty = true;
		for (ServerPlayer p : ps) {
			pay(p.getUUID(), each);
		}
		announceJackpot("JACKPOT for everyone", how + ": " + Matter.format(each) + " each", won);
		RunLog.add(RunLog.EVENT, "The table jackpot was split (" + Matter.format(won) + ", " + how + ")");
	}

	private static void announceJackpot(String headline, String how, double won) {
		server.getPlayerList().broadcastSystemMessage(Component.literal("★ ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(headline + "!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
				.append(Component.literal(" " + Matter.format(won) + " Strange Matter (" + how + ")").withStyle(ChatFormatting.GRAY)), false);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			BubbleServer.title(p, Component.literal("JACKPOT").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					Component.literal(headline.replace(" JACKPOT", " the jackpot") + ": " + Matter.format(won)).withStyle(ChatFormatting.YELLOW), 5, 60, 15);
			p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1f);
		}
		JsonObject o = new JsonObject();
		o.addProperty("t", "jackpot");
		o.addProperty("m", headline + ": " + Matter.format(won));
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			send(p, o);
		}
	}

	// ------------------------------------------------------------------ Roulette Roulette (a random event)

	/** Spins a roulette on everyone's screen: red = a horde, black = a supply drop, green = the jackpot for everyone. */
	static boolean rouletteRoulette() {
		return rouletteRoulette(false);
	}

	private static boolean rouletteRoulette(boolean evenEmpty) {
		if (server == null || rrLanded >= 0 || !evenEmpty && server.getPlayerList().getPlayers().isEmpty()) {
			return false;
		}
		rrLanded = RNG.nextInt(ROULETTE_ORDER.length);
		rrAt = now() + Wheel.SPIN_TICKS + 10;
		List<String> names = new ArrayList<>();
		List<Integer> colors = new ArrayList<>();
		for (int n : ROULETTE_ORDER) {
			int c = rouletteColor(n);
			names.add(c == 0 ? "0 Jackpot" : c == 1 ? n + " Horde" : n + " Supply");
			colors.add(c == 0 ? 0xFF2FA866 : c == 1 ? 0xFFC8362B : 0xFF2B2F36);
		}
		Wheel.sendSpin(new Wheel.Spin("Roulette Roulette", names, colors, rrLanded, Wheel.SPIN_TICKS),
				"Roulette Roulette is spinning: red = a horde, black = a supply drop, green = the jackpot for everyone...");
		return true;
	}

	private static void rouletteOutcome(int n) {
		int c = rouletteColor(n);
		String what = c == 0 ? "GREEN: the jackpot for everyone!" : c == 1 ? "RED: here comes a horde." : "BLACK: a supply drop.";
		server.getPlayerList().broadcastSystemMessage(Component.literal("Roulette Roulette landed on " + n + ", ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(what).withStyle(c == 0 ? ChatFormatting.GREEN : c == 1 ? ChatFormatting.RED : ChatFormatting.WHITE, ChatFormatting.BOLD)), false);
		switch (c) {
			case 0 -> jackpotSplit("Roulette Roulette");
			case 1 -> RandomEvents.fireId("zombie_siege", false);
			default -> RandomEvents.fireId("supply_drop", true);
		}
	}

	private static void refundAll() {
		for (Ball b : balls) {
			pay(b.id, b.bet * b.mult);
		}
		balls.clear();
		if (phase != IDLE && phase != DONE) {
			for (Bet b : bets.values()) {
				if (b.cashed <= 0 && b.paid <= 0) {
					pay(b.id, b.bet);
				}
			}
		}
		bets.clear();
		dealer.clear();
		phase = IDLE;
	}

	private static void bigWin(String who, String how, double mult, double won) {
		server.getPlayerList().broadcastSystemMessage(Component.literal("★ ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(who).withStyle(ChatFormatting.WHITE))
				.append(Component.literal(" hit ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal(fmt(mult) + "x").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
				.append(Component.literal(" on " + how + " (+" + Matter.format(won) + ")!").withStyle(ChatFormatting.GRAY)), false);
	}

	private static String fmt(double m) {
		return m == Math.floor(m) ? String.valueOf((long) m) : String.format(java.util.Locale.ROOT, "%.2f", m).replaceAll("0$", "");
	}

	private static void ding(UUID id, boolean win) {
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p != null) {
			p.playNotifySound(win ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.6f, win ? 1.2f : 0.7f);
		}
	}

	private static void addHistory(double v) {
		history.addFirst(v);
		while (history.size() > 12) {
			history.removeLast();
		}
	}

	private static void addFeed(UUID id, String name, double mult, double won, double bet) {
		JsonObject f = new JsonObject();
		f.addProperty("id", id.toString());
		f.addProperty("n", name);
		f.addProperty("m", mult);
		f.addProperty("w", won);
		f.addProperty("b", bet);
		feed.addFirst(f);
		while (feed.size() > 10) {
			feed.removeLast();
		}
	}

	// ------------------------------------------------------------------ actions

	private static void act(ServerPlayer p, String json) {
		if (server == null) {
			return;
		}
		JsonObject a;
		try {
			a = JsonParser.parseString(json).getAsJsonObject();
		} catch (Exception e) {
			return;
		}
		String what = str(a, "a");
		if (what.equals("watch")) {
			if (a.has("on") && a.get("on").getAsBoolean()) {
				boolean joined = watchers.add(p.getUUID());
				if (joined) {
					sendState(); // everyone sees the new face at the table
				} else {
					send(p, state());
				}
			} else if (watchers.remove(p.getUUID())) {
				sendState();
			}
			return;
		}
		if (what.equals("admin")) {
			admin(p, a);
			return;
		}
		if (!on) {
			say(p, "The table is closed right now.");
			return;
		}
		if (!str(a, "g").equals(GAMES[game])) {
			say(p, "The table just switched to " + NAMES[game] + ".");
			return;
		}
		double bet = a.has("bet") ? Math.floor(a.get("bet").getAsDouble()) : 0;
		switch (GAMES[game]) {
			case "plinko" -> {
				if (what.equals("drop")) {
					drop(p, bet, a.has("risk") ? clamp(a.get("risk").getAsInt(), 0, 2) : 0);
				}
			}
			case "roulette" -> {
				if (what.equals("bet")) {
					rouletteBet(p, str(a, "on"), bet);
				}
			}
			case "crash" -> {
				if (what.equals("bet")) {
					crashBet(p, bet, a.has("auto") ? a.get("auto").getAsDouble() : 0);
				} else if (what.equals("cash")) {
					cashOut(p);
				}
			}
			case "blackjack" -> blackjack(p, what, bet);
			default -> {
			}
		}
	}

	private static String str(JsonObject o, String k) {
		return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
	}

	private static void admin(ServerPlayer p, JsonObject a) {
		if (p.hasPermissions(2)) {
			admin(str(a, "op"), a.has("v") ? a.get("v").getAsInt() : 0);
		}
	}

	private static void admin(String op, int v) {
		if (server == null) {
			return;
		}
		switch (op) {
			case "next" -> { // switch now (a round in play finishes first)
				forced = v >= 0 && v < GAMES.length ? v : -1;
				if (forced >= 0 && !inRotation[forced]) {
					inRotation[forced] = true;
				}
				wantRotate = true;
			}
			case "minutes" -> {
				minutes = clamp(v, 1, 60);
				rotateAt = now() + minutes * 1200L;
			}
			case "on" -> {
				on = v != 0;
				if (!on) {
					refundAll();
				} else {
					rotateAt = now() + minutes * 1200L;
				}
			}
			case "game" -> {
				if (v >= 0 && v < GAMES.length) {
					inRotation[v] = !inRotation[v];
					if (!anyInRotation()) {
						inRotation[v] = true;
					}
					if (!inRotation[game]) {
						wantRotate = true;
					}
				}
			}
			case "maxbet" -> maxBet = clamp(v, minBet, 10_000_000);
			default -> {
				return;
			}
		}
		save();
		JsonObject i = info();
		for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
			send(sp, i);
		}
		sendState();
	}

	// ------------------------------------------------------------------ plinko

	private static void drop(ServerPlayer p, double bet, int risk) {
		if (wantRotate) {
			say(p, "The table is switching games...");
			return;
		}
		long mine = balls.stream().filter(b -> b.id.equals(p.getUUID())).count();
		if (mine >= PLINKO_IN_FLIGHT) {
			return;
		}
		if (!take(p, bet)) {
			return;
		}
		StringBuilder path = new StringBuilder();
		int right = 0;
		for (int i = 0; i < PLINKO_ROWS; i++) {
			boolean r = RNG.nextBoolean();
			path.append(r ? 'R' : 'L');
			right += r ? 1 : 0;
		}
		double mult = PLINKO[risk][right];
		balls.add(new Ball(p.getUUID(), p.getGameProfile().getName(), bet, mult, now() + PLINKO_ROWS * PLINKO_ROW_TICKS + 4));
		JsonObject b = new JsonObject();
		b.addProperty("t", "ball");
		b.addProperty("id", p.getUUID().toString());
		b.addProperty("n", p.getGameProfile().getName());
		b.addProperty("path", path.toString());
		b.addProperty("risk", risk);
		b.addProperty("bet", bet);
		b.addProperty("m", mult);
		toWatchers(b);
	}

	private static void tickPlinko(long now) {
		boolean any = false;
		for (Iterator<Ball> it = balls.iterator(); it.hasNext(); ) {
			Ball b = it.next();
			if (now >= b.due) {
				it.remove();
				double won = win(b.bet * b.mult, b.bet);
				pay(b.id, won);
				if (b.mult < 1) {
					lost(b.id);
				}
				if (b.mult == PLINKO[0][0] || b.mult == PLINKO[1][0] || b.mult == PLINKO[2][0]) {
					jackpotTo(b.id, b.name, "Plinko edge slot");
				}
				addFeed(b.id, b.name, b.mult, won, b.bet);
				ding(b.id, b.mult >= 1);
				if (b.mult >= 10) {
					bigWin(b.name, "Plinko", b.mult, won);
				}
				any = true;
			}
		}
		if (any) {
			sendState();
		}
	}

	// ------------------------------------------------------------------ roulette

	public static int rouletteColor(int n) {
		return n == 0 ? 0 : n <= 7 ? 1 : 2; // green, red, black
	}

	private static void rouletteBet(ServerPlayer p, String color, double bet) {
		int c = List.of("green", "red", "black").indexOf(color);
		if (c < 0) {
			return;
		}
		if (phase != IDLE && phase != BETTING) {
			say(p, "Bets are closed for this spin.");
			return;
		}
		String key = p.getUUID() + ":" + color;
		Bet b = bets.get(key);
		if (b != null && b.bet + bet > maxBet) {
			say(p, "That's the most you can put on " + color + ".");
			return;
		}
		if (!take(p, bet)) {
			return;
		}
		if (b == null) {
			b = new Bet(p);
			b.on = color;
			bets.put(key, b);
		}
		b.bet += bet;
		if (phase == IDLE) {
			setPhase(BETTING, BET_TICKS_ROULETTE);
		} else {
			sendState();
		}
	}

	private static void tickRoulette(long now) {
		if (phase == BETTING && now >= phaseEnd) {
			rouletteResult = RNG.nextInt(15);
			setPhase(RUN, ROULETTE_SPIN);
		} else if (phase == RUN && now >= phaseEnd) {
			int color = rouletteColor(rouletteResult);
			for (Bet b : bets.values()) {
				int c = List.of("green", "red", "black").indexOf(b.on);
				if (c == color) {
					double mult = c == 0 ? 14 : 2;
					b.paid = win(b.bet * mult, b.bet);
					pay(b.id, b.paid);
					ding(b.id, true);
					if (c == 0) {
						bigWin(b.name, "Roulette green", mult, b.paid);
					}
				}
			}
			for (Bet b : bets.values()) {
				if (b.paid <= 0) {
					lost(b.id);
				}
			}
			addHistory(rouletteResult);
			setPhase(DONE, DONE_TICKS);
		} else if (phase == DONE && now >= phaseEnd) {
			bets.clear();
			setPhase(IDLE, 0);
		}
	}

	// ------------------------------------------------------------------ crash

	public static double crashMult(long ticks) {
		return Math.exp(CRASH_K * Math.max(0, ticks));
	}

	private static void crashBet(ServerPlayer p, double bet, double auto) {
		if (phase != IDLE && phase != BETTING) {
			say(p, "Wait for the next round.");
			return;
		}
		if (bets.containsKey(p.getUUID().toString())) {
			say(p, "You're already in this round.");
			return;
		}
		if (!take(p, bet)) {
			return;
		}
		Bet b = new Bet(p);
		b.bet = bet;
		b.auto = auto >= 1.01 ? Math.min(auto, CRASH_MAX) : 0;
		bets.put(p.getUUID().toString(), b);
		if (phase == IDLE) {
			setPhase(BETTING, BET_TICKS_CRASH);
		} else {
			sendState();
		}
	}

	private static void cashOut(ServerPlayer p) {
		Bet b = bets.get(p.getUUID().toString());
		if (phase != RUN || b == null || b.cashed > 0) {
			return;
		}
		double m = Math.floor(crashMult(now() - phaseStart) * 100) / 100;
		if (m >= crashAt) {
			return; // too late (the crash is handled this tick)
		}
		cash(b, m);
		sendState();
	}

	private static void cash(Bet b, double m) {
		b.cashed = m;
		b.paid = win(b.bet * m, b.bet);
		pay(b.id, b.paid);
		ding(b.id, true);
		if (m >= CRASH_JACKPOT) {
			jackpotTo(b.id, b.name, "cashed out at " + fmt(m) + "x in Crash");
		}
		if (m >= 10) {
			bigWin(b.name, "Crash", m, b.paid);
		}
	}

	private static void tickCrash(long now) {
		if (phase == BETTING && now >= phaseEnd) {
			double u = RNG.nextDouble();
			crashAt = Math.max(1.0, Math.min(CRASH_MAX, Math.floor(96.0 / (1.0 - u)) / 100.0));
			setPhase(RUN, Integer.MAX_VALUE / 2);
		}
		if (phase == RUN) {
			double m = crashMult(now - phaseStart);
			double reach = Math.min(m, crashAt);
			boolean changed = false;
			for (Bet b : bets.values()) {
				if (b.cashed <= 0 && b.auto > 0 && b.auto <= reach) {
					cash(b, b.auto);
					changed = true;
				}
			}
			if (m >= crashAt) {
				for (Bet b : bets.values()) {
					if (b.cashed <= 0) {
						ding(b.id, false);
						lost(b.id);
					}
				}
				addHistory(crashAt);
				setPhase(DONE, DONE_TICKS);
			} else if (changed) {
				sendState();
			}
		} else if (phase == DONE && now >= phaseEnd) {
			bets.clear();
			setPhase(IDLE, 0);
		}
	}

	// ------------------------------------------------------------------ blackjack

	/** A card: rank (1 = ace .. 13 = king) * 4 + suit. */
	private static int card() {
		return (1 + RNG.nextInt(13)) * 4 + RNG.nextInt(4);
	}

	public static int total(List<Integer> cards) {
		int t = 0;
		int aces = 0;
		for (int c : cards) {
			int r = c / 4;
			if (r == 1) {
				aces++;
				t += 11;
			} else {
				t += Math.min(10, r);
			}
		}
		while (t > 21 && aces > 0) {
			t -= 10;
			aces--;
		}
		return t;
	}

	private static boolean natural(List<Integer> cards) {
		return cards.size() == 2 && total(cards) == 21;
	}

	private static void blackjack(ServerPlayer p, String what, double bet) {
		Bet b = bets.get(p.getUUID().toString());
		switch (what) {
			case "bet" -> {
				if (phase != IDLE && phase != BETTING) {
					say(p, "Wait for the next hand.");
					return;
				}
				if (b != null) {
					say(p, "You're already in this hand.");
					return;
				}
				if (bets.size() >= MAX_SEATS) {
					say(p, "The table is full this hand.");
					return;
				}
				if (!take(p, bet)) {
					return;
				}
				b = new Bet(p);
				b.bet = bet;
				bets.put(p.getUUID().toString(), b);
				if (phase == IDLE) {
					setPhase(BETTING, BET_TICKS_BLACKJACK);
				} else {
					sendState();
				}
			}
			case "hit", "stand", "double" -> {
				if (phase != RUN || b == null || b.done) {
					return;
				}
				if (what.equals("double")) {
					if (b.cards.size() != 2 || b.doubled) {
						return;
					}
					if (!Matter.add(p, -b.bet)) {
						say(p, "Not enough Strange Matter to double.");
						return;
					}
					b.bet *= 2;
					b.doubled = true;
					b.cards.add(card());
					b.done = true;
				} else if (what.equals("hit")) {
					b.cards.add(card());
					b.done = total(b.cards) >= 21;
				} else {
					b.done = true;
				}
				if (bets.values().stream().allMatch(h -> h.done)) {
					dealerTurn();
				} else {
					sendState();
				}
			}
			default -> {
			}
		}
	}

	private static void tickBlackjack(long now) {
		if (phase == BETTING && now >= phaseEnd) {
			dealer.clear();
			dealer.add(card());
			dealer.add(card());
			for (Bet b : bets.values()) {
				b.cards.add(card());
				b.cards.add(card());
				b.done = natural(b.cards);
			}
			if (natural(dealer) || bets.values().stream().allMatch(h -> h.done)) {
				for (Bet b : bets.values()) {
					b.done = true;
				}
				dealerTurn();
			} else {
				setPhase(RUN, PLAY_TICKS_BLACKJACK);
			}
		} else if (phase == RUN && now >= phaseEnd) {
			for (Bet b : bets.values()) {
				b.done = true; // too slow: stand
			}
			dealerTurn();
		} else if (phase == DEALER && now >= phaseEnd) {
			settleBlackjack();
			setPhase(DONE, DONE_TICKS);
		} else if (phase == DONE && now >= phaseEnd) {
			bets.clear();
			dealer.clear();
			setPhase(IDLE, 0);
		}
	}

	private static void dealerTurn() {
		boolean live = bets.values().stream().anyMatch(b -> total(b.cards) <= 21 && !natural(b.cards));
		if (live && !natural(dealer)) {
			while (total(dealer) < 17) {
				dealer.add(card());
			}
		}
		setPhase(DEALER, 20 + DEALER_CARD_TICKS * (dealer.size() - 1));
	}

	private static void settleBlackjack() {
		int d = total(dealer);
		boolean dNat = natural(dealer);
		for (Bet b : bets.values()) {
			int t = total(b.cards);
			boolean nat = natural(b.cards);
			double mult;
			if (t > 21) {
				b.result = "Bust";
				mult = 0;
			} else if (nat && dNat) {
				b.result = "Push";
				mult = 1;
			} else if (nat) {
				b.result = "Blackjack!";
				mult = 2.5;
			} else if (dNat) {
				b.result = "Dealer BJ";
				mult = 0;
			} else if (d > 21 || t > d) {
				b.result = "Win";
				mult = 2;
			} else if (t == d) {
				b.result = "Push";
				mult = 1;
			} else {
				b.result = "Lose";
				mult = 0;
			}
			b.paid = win(b.bet * mult, b.bet);
			pay(b.id, b.paid);
			ding(b.id, mult > 1);
			if (mult < 1) {
				lost(b.id);
			}
		}
		addHistory(d > 21 ? 0 : d);
	}

	// ------------------------------------------------------------------ what clients see

	private static JsonObject info() {
		JsonObject o = new JsonObject();
		o.addProperty("t", "info");
		o.addProperty("on", on);
		o.addProperty("game", GAMES[game]);
		o.addProperty("name", NAMES[game]);
		o.addProperty("next", NAMES[nextGame()]);
		o.addProperty("rotateIn", Math.max(0, rotateAt - now()));
		o.addProperty("jackpot", Math.floor(jackpot));
		o.addProperty("hot", hot());
		o.addProperty("badBeat", WheelStatus.isOn("bad_beat"));
		return o;
	}

	private static JsonObject state() {
		long now = now();
		JsonObject o = info();
		o.addProperty("t", "state");
		o.addProperty("switching", wantRotate);
		o.addProperty("min", minBet);
		o.addProperty("max", maxBet);
		o.addProperty("minutes", minutes);
		o.addProperty("watching", watchers.size());
		JsonArray seen = new JsonArray();
		for (UUID id : watchers) {
			seen.add(id.toString());
		}
		o.add("watchers", seen);
		JsonArray rot = new JsonArray();
		for (boolean b : inRotation) {
			rot.add(b);
		}
		o.add("rotation", rot);
		o.addProperty("phase", phase);
		o.addProperty("phaseLeft", phase == IDLE ? 0 : Math.max(0, phaseEnd - now));
		o.addProperty("phaseLen", phase == IDLE ? 0 : Math.max(1, phaseEnd - phaseStart));
		o.addProperty("phaseAge", phase == IDLE ? 0 : now - phaseStart);
		JsonArray h = new JsonArray();
		history.forEach(h::add);
		o.add("history", h);
		JsonArray f = new JsonArray();
		feed.forEach(f::add);
		o.add("feed", f);
		JsonArray list = new JsonArray();
		for (Bet b : bets.values()) {
			JsonObject j = new JsonObject();
			j.addProperty("id", b.id.toString());
			j.addProperty("n", b.name);
			j.addProperty("b", b.bet);
			j.addProperty("on", b.on);
			j.addProperty("auto", b.auto);
			j.addProperty("cash", b.cashed);
			j.addProperty("paid", b.paid);
			if (GAMES[game].equals("blackjack")) {
				JsonArray cards = new JsonArray();
				b.cards.forEach(cards::add);
				j.add("cards", cards);
				j.addProperty("total", total(b.cards));
				j.addProperty("done", b.done);
				j.addProperty("dbl", b.doubled);
				j.addProperty("res", phase == DONE ? b.result : "");
			}
			list.add(j);
		}
		o.add("bets", list);
		switch (GAMES[game]) {
			case "roulette" -> o.addProperty("result", phase == RUN || phase == DONE ? rouletteResult : -1);
			case "crash" -> o.addProperty("crash", phase == DONE ? crashAt : 0);
			case "blackjack" -> {
				JsonArray d = new JsonArray();
				for (int i = 0; i < dealer.size(); i++) {
					d.add(i == 1 && phase == RUN ? 0 : dealer.get(i)); // the hole card stays face down while you play
				}
				o.add("dealer", d);
				o.addProperty("dealerTotal", phase == DEALER || phase == DONE ? total(dealer) : 0);
			}
			default -> {
			}
		}
		return o;
	}

	private static void sendState() {
		if (server != null && !watchers.isEmpty()) {
			toWatchers(state());
		}
	}

	private static void toWatchers(JsonObject o) {
		String json = o.toString();
		for (UUID id : watchers) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null && ServerPlayNetworking.canSend(p, Msg.ID)) {
				ServerPlayNetworking.send(p, new Msg(json));
			}
		}
	}

	private static void send(ServerPlayer p, JsonObject o) {
		if (ServerPlayNetworking.canSend(p, Msg.ID)) {
			ServerPlayNetworking.send(p, new Msg(o.toString()));
		}
	}

	private static void say(ServerPlayer p, String text) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "say");
		o.addProperty("m", text);
		send(p, o);
		p.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.5f, 1.2f);
	}

	/** /bubble table [next [game]|on|off|minutes <n>] */
	static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> command() {
		return net.minecraft.commands.Commands.literal("table").requires(s -> s.hasPermission(2))
				.executes(c -> reply(c.getSource()))
				.then(net.minecraft.commands.Commands.literal("on").executes(c -> {
					admin("on", 1);
					return reply(c.getSource());
				}))
				.then(net.minecraft.commands.Commands.literal("off").executes(c -> {
					admin("on", 0);
					return reply(c.getSource());
				}))
				.then(net.minecraft.commands.Commands.literal("next").executes(c -> {
					admin("next", -1);
					return reply(c.getSource());
				}).then(net.minecraft.commands.Commands.argument("game", com.mojang.brigadier.arguments.StringArgumentType.word())
						.suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(GAMES, b))
						.executes(c -> {
							admin("next", List.of(GAMES).indexOf(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "game")));
							return reply(c.getSource());
						})))
				.then(net.minecraft.commands.Commands.literal("roulette").executes(c -> {
					boolean ok = rouletteRoulette(true);
					c.getSource().sendSuccess(() -> Component.literal(ok ? "Roulette Roulette is spinning." : "One is already spinning."), false);
					return ok ? 1 : 0;
				}))
				.then(net.minecraft.commands.Commands.literal("minutes")
						.then(net.minecraft.commands.Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 60))
								.executes(c -> {
									admin("minutes", com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n"));
									return reply(c.getSource());
								})));
	}

	private static int reply(net.minecraft.commands.CommandSourceStack src) {
		src.sendSuccess(() -> Component.literal(status() + ", jackpot " + Matter.format(Math.floor(jackpot)) + (hot() ? ", HOT" : "") + " " + debug()), false);
		return 1;
	}

	/** For /bubble table and the admin status card. */
	static String status() {
		if (!on) {
			return "Live table: off";
		}
		long left = Math.max(0, rotateAt - now()) / 20;
		return "Live table: " + NAMES[game] + " (" + NAMES[nextGame()] + " in " + left / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", left % 60) + ")";
	}

	static Map<String, Object> debug() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("game", GAMES[game]);
		m.put("phase", phase);
		m.put("bets", bets.size());
		m.put("balls", balls.size());
		m.put("watchers", watchers.size());
		return m;
	}
}
