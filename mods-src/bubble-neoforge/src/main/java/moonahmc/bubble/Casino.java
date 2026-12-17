package moonahmc.bubble;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Everything around the live table (1.46.0):
 * <ul>
 * <li><b>Table Chips</b>: an item worth {@code chipValue} at the table only (spent before Strange Matter, never sold).
 * They come from chests, elites, bosses, swarm kills, cleared stages, and now and then a quantum chest full of them.</li>
 * <li><b>House money</b>: a free stake per player (House Round, Last Call, Lucky Seat, the House Money slice). It's spent
 * first; a bet made with it pays only its winnings, and losing it costs nothing.</li>
 * <li><b>Bets grow with the run</b>: the most you can bet starts low and rises with each stage cleared.</li>
 * <li><b>Table perks</b> (Eidolon upgrades): Cashback, High Roller, Insurance, Lucky Seat. <b>Milestones</b> pay Eidolons:
 * the jackpot, 3 blackjack wins in a row, a 20× Crash cash-out.</li>
 * <li><b>Table items</b> (right-click to arm): Loaded Dice, Crash Shield, Plinko Magnet, Second Chance.</li>
 * <li><b>Scratch cards</b>, the <b>slot machine</b> block, <b>The Dealer</b> (a random event), the <b>House Round</b>
 * (a random event: the run pauses and everyone is dealt in for free) and <b>Last Call</b> (a free bet when a shop window
 * is about to close).</li>
 * </ul>
 * Settings: config/bubble-casino.json, edited in Bubble menu &gt; Admin &gt; Casino. This run's house money, losses and
 * milestones: bubble-casino-run.json in the world folder (a new world starts fresh).
 */
public final class Casino {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Random RNG = new Random();

	// ------------------------------------------------------------------ settings (the admin page is built from these)

	record Setting(String key, String section, String label, String desc, double[] values, String[] names, double def) {
		boolean bool() {
			return values.length == 2 && values[0] == 0 && values[1] == 1 && names[0].equals("Off");
		}
	}

	static final Map<String, Setting> SETTINGS = new LinkedHashMap<>();
	private static final Map<String, Double> vals = new HashMap<>();
	/** What a chip is worth, as the client last heard (for the tooltip). */
	public static volatile int shownChipValue = 25;

	private static void def(String key, String section, String label, String desc, double def, double[] values, String... names) {
		SETTINGS.put(key, new Setting(key, section, label, desc, values, names, def));
	}

	private static void bool(String key, String section, String label, String desc, boolean def) {
		def(key, section, label, desc, def ? 1 : 0, new double[]{0, 1}, "Off", "On");
	}

	private static void chance(String key, String section, String label, String desc, double def, double... values) {
		String[] names = new String[values.length];
		for (int i = 0; i < values.length; i++) {
			names[i] = values[i] == 0 ? "Off" : pct(values[i]);
		}
		def(key, section, label, desc, def, values, names);
	}

	private static void count(String key, String section, String label, String desc, double def, String unit, double... values) {
		String[] names = new String[values.length];
		for (int i = 0; i < values.length; i++) {
			names[i] = values[i] == 0 ? "Off" : Matter.format(values[i]) + unit;
		}
		def(key, section, label, desc, def, values, names);
	}

	private static String pct(double v) {
		double p = v * 100;
		return (p == Math.floor(p) ? String.valueOf((long) p) : String.format(java.util.Locale.ROOT, "%.1f", p)) + "%";
	}

	static {
		String s = "Chips";
		count("chipValue", s, "Table Chip value", "What one chip is worth at the table", 25, "", 5, 10, 25, 50, 100);
		chance("chestChips", s, "Chips in chests", "Chance a chest has 1-3 chips", 0.15, 0, 0.05, 0.1, 0.15, 0.25, 0.4);
		chance("eliteChips", s, "Chips from elites", "Elites and mini-bosses drop 2-4 chips", 0.5, 0, 0.25, 0.5, 0.75, 1);
		count("bossChips", s, "Chips per boss", "Each player who helped take a boss down", 8, "", 0, 3, 5, 8, 12, 20);
		chance("swarmChips", s, "Chips from swarms", "Chance a swarm zombie drops a chip", 0.03, 0, 0.01, 0.03, 0.05, 0.1);
		count("stageChips", s, "Chips per stage", "Everyone, each time a stage is cleared", 2, "", 0, 1, 2, 3, 5, 8);
		chance("quantumChips", s, "Chip quantum chests", "Chance a quantum chest is full of chips", 0.15, 0, 0.1, 0.15, 0.25, 0.5);
		count("dealerChips", s, "Chips from The Dealer", "What The Dealer drops if you kill it", 6, "", 0, 3, 6, 10, 20);

		s = "Items";
		chance("chestScratch", s, "Scratch cards in chests", "Chance a chest has a scratch card", 0.06, 0, 0.02, 0.04, 0.06, 0.1, 0.15);
		chance("mobScratch", s, "Scratch cards from mobs", "Chance a hostile mob you kill drops one", 0.005, 0, 0.002, 0.005, 0.01, 0.02);
		chance("bossScratch", s, "Scratch cards from bosses", "Chance each boss helper gets one", 0.5, 0, 0.25, 0.5, 1);
		chance("chestTableItem", s, "Table items in chests", "Loaded Dice, Crash Shield, Plinko Magnet, Second Chance", 0.02, 0, 0.01, 0.02, 0.04, 0.08);
		chance("chestSlotMachine", s, "Slot machines in chests", "Chance a chest has a slot machine", 0.003, 0, 0.002, 0.003, 0.005, 0.01);
		count("slotCost", s, "Slot machine pull", "Costs 1 chip, or this much Strange Matter with no chips", 20, "", 5, 10, 20, 50, 100);

		s = "Table";
		bool("stageScaling", s, "Bets grow with the run", "The most you can bet rises with each stage cleared", true);
		count("startMax", s, "Biggest bet at the start", "Before any stage is cleared", 100, "", 50, 100, 200, 500, 1000);
		count("perStage", s, "More per stage", "Added to the biggest bet per stage cleared", 150, "", 50, 100, 150, 250, 500);
		chance("jackpotCut", s, "Jackpot share", "Of every bet, into the jackpot", 0.02, 0, 0.01, 0.02, 0.05);
		count("jackpotSeed", s, "Jackpot starts at", "The pot after someone wins it", 250, "", 100, 250, 500, 1000);

		s = "Events";
		count("houseSeconds", s, "House Round length", "Mobs freeze and nobody takes damage", 45, " s", 30, 45, 60, 90);
		count("houseStake", s, "House Round stake", "House money everyone is dealt in with", 50, "", 25, 50, 100, 200);
		bool("houseOpen", s, "House Round opens the table", "Opens the table on everyone's screen", true);
		count("lastCall", s, "Last Call", "House money when a shop window has 10 s left", 25, "", 0, 10, 25, 50, 100);
		count("houseMoney", s, "House Money slice", "House money for everyone (wheel)", 100, "", 25, 50, 100, 200, 500);
		count("jackpotBoost", s, "Jackpot Boost slice", "Added to the jackpot (wheel)", 500, "", 100, 250, 500, 1000, 2500);
		chance("antePercent", s, "Mandatory Ante", "Of everyone's Strange Matter (wheel)", 0.1, 0.05, 0.1, 0.2, 0.3);
		count("anteMax", s, "Ante cap", "The most anyone puts in", 500, "", 100, 250, 500, 1000, 5000);
		count("dealerMinutes", s, "The Dealer stays", "Before it walks off", 3, " min", 1, 2, 3, 5);
		count("dealerStake", s, "The Dealer's stake", "One hand of high card", 50, "", 10, 25, 50, 100, 250);

		s = "Eidolons";
		bool("perks", s, "Table perks", "Cashback, High Roller, Insurance, Lucky Seat (Eidolon upgrades)", true);
		bool("milestones", s, "Milestones", "Eidolons for big moments at the table", true);
		count("msJackpot", s, "Winning the jackpot", "Eidolons", 5, "", 0, 1, 3, 5, 10);
		count("msStreak", s, "3 blackjack wins in a row", "Eidolons", 3, "", 0, 1, 2, 3, 5);
		count("msCrash", s, "Cashing out at 20× in Crash", "Eidolons", 3, "", 0, 1, 2, 3, 5);
		count("msCap", s, "Each milestone, per run", "At most this many times", 3, "×", 1, 2, 3, 5, 10);

		s = "Waifus"; // Waifucraft (Waifus.java); does nothing without it
		bool("bringPets", s, "Pets come along", "Waifus and pets following you come too when Bubble, a portal or a command moves you", true);
		stages("bouquetStage", s, "Golden Bouquets work after", "Stages cleared before a waifu takes one (+3 levels)", 1);
		stages("ringStage", s, "Diamond Rings work after", "Stages cleared before a ring (level 10: her job and her song)", 2);
		stages("waifuCaseStage", s, "Waifu Case unlocks after", "Stages cleared before it can be bought", 0);
		count("waifuPity", s, "Waifu Case pity", "An Epic or better at least this often", 20, " opens", 0, 10, 20, 30, 50);
		count("msWaifu10", s, "A waifu reaches level 10", "Eidolons, once per waifu per run (and the Senpai title)", 3, "", 0, 1, 2, 3, 5);
		count("msWaifuWin", s, "Victory with your waifu", "Eidolons for each player whose waifu is alive at the end", 2, "", 0, 1, 2, 3, 5);
		bool("waifuDeaths", s, "Waifu deaths in chat", "Everyone hears when a tamed waifu dies", true);
	}

	private static void stages(String key, String section, String label, String desc, double def) {
		def(key, section, label, desc, def, new double[]{0, 1, 2, 3, 4}, "No lock", "1 stage", "2 stages", "3 stages", "4 stages");
	}

	static double num(String key) {
		Double v = vals.get(key);
		if (v != null) {
			return v;
		}
		Setting s = SETTINGS.get(key);
		return s == null ? 0 : s.def;
	}

	static boolean on(String key) {
		return num(key) != 0;
	}

	static int chipValue() {
		return (int) Math.max(1, num("chipValue"));
	}

	private static Path configFile() {
		return FMLPaths.CONFIGDIR.get().resolve("bubble-casino.json");
	}

	private static void loadConfig() {
		vals.clear();
		try {
			if (Files.exists(configFile())) {
				JsonObject o = JsonParser.parseString(Files.readString(configFile())).getAsJsonObject();
				for (String k : SETTINGS.keySet()) {
					if (o.has(k) && o.get(k).isJsonPrimitive()) {
						vals.put(k, o.get(k).getAsDouble());
					}
				}
			}
		} catch (Exception e) {
			Bubble.LOG.error("Could not read {}", configFile(), e);
		}
		saveConfig();
	}

	private static void saveConfig() {
		JsonObject o = new JsonObject();
		for (Setting s : SETTINGS.values()) {
			o.addProperty(s.key, num(s.key));
		}
		try {
			Files.writeString(configFile(), GSON.toJson(o));
		} catch (Exception e) {
			Bubble.LOG.error("Could not save {}", configFile(), e);
		}
	}

	/** The admin page: every setting, its options, and what it's set to. */
	static JsonObject settingsMsg() {
		JsonObject o = new JsonObject();
		o.addProperty("t", "casino");
		JsonArray list = new JsonArray();
		for (Setting s : SETTINGS.values()) {
			JsonObject j = new JsonObject();
			j.addProperty("k", s.key);
			j.addProperty("s", s.section);
			j.addProperty("l", s.label);
			j.addProperty("d", s.desc);
			j.addProperty("b", s.bool());
			JsonArray v = new JsonArray();
			for (double d : s.values) {
				v.add(d);
			}
			j.add("v", v);
			JsonArray n = new JsonArray();
			for (String name : s.names) {
				n.add(name);
			}
			j.add("n", n);
			j.addProperty("now", num(s.key));
			list.add(j);
		}
		o.add("settings", list);
		o.addProperty("status", status());
		return o;
	}

	/** An op changed a setting from the admin page. */
	static void set(ServerPlayer p, String key, double value) {
		Setting s = SETTINGS.get(key);
		if (s == null || !p.hasPermissions(2)) {
			return;
		}
		boolean ok = false;
		for (double d : s.values) {
			ok |= d == value;
		}
		if (!ok) {
			return;
		}
		vals.put(key, value);
		saveConfig();
		Bubble.LOG.info("Casino: {} set {} to {}", p.getGameProfile().getName(), key, value);
		Table.casinoChanged();
		Table.sendTo(p, settingsMsg());
	}

	// ------------------------------------------------------------------ this run (house money, losses, milestones)

	static final class Run {
		Map<String, Double> free = new HashMap<>();
		/** Losses since the last cashback. */
		Map<String, Double> lost = new HashMap<>();
		Map<String, Integer> insured = new HashMap<>();
		Map<String, Map<String, Integer>> milestones = new HashMap<>();
		Map<String, Integer> streak = new HashMap<>();
		Map<String, Double> net = new HashMap<>();
	}

	private static Run run = new Run();
	private static boolean dirty;
	private static MinecraftServer server;

	private static Path runFile() {
		return server.getWorldPath(LevelResource.ROOT).resolve("bubble-casino-run.json");
	}

	private static void loadRun() {
		run = new Run();
		try {
			if (Files.exists(runFile())) {
				Run r = GSON.fromJson(Files.readString(runFile()), Run.class);
				if (r != null) {
					run = r;
				}
			}
		} catch (Exception e) {
			Bubble.LOG.error("Could not read {}", runFile(), e);
		}
		if (run.free == null) run.free = new HashMap<>();
		if (run.lost == null) run.lost = new HashMap<>();
		if (run.insured == null) run.insured = new HashMap<>();
		if (run.milestones == null) run.milestones = new HashMap<>();
		if (run.streak == null) run.streak = new HashMap<>();
		if (run.net == null) run.net = new HashMap<>();
	}

	private static void saveRun() {
		dirty = false;
		if (server == null) {
			return;
		}
		try {
			Files.writeString(runFile(), GSON.toJson(run));
		} catch (Exception e) {
			Bubble.LOG.error("Could not save {}", runFile(), e);
		}
	}

	static double free(UUID id) {
		return run.free.getOrDefault(id.toString(), 0.0);
	}

	/** House money: a free stake at the table. */
	static void addFree(UUID id, double amount) {
		if (amount <= 0) {
			return;
		}
		run.free.merge(id.toString(), Math.floor(amount), Double::sum);
		dirty = true;
		Table.walletChanged(id);
	}

	/** Everyone playing gets house money (the House Money slice). */
	static void freeAll(double amount, String why) {
		if (server == null) {
			return;
		}
		for (ServerPlayer p : playing()) {
			addFree(p.getUUID(), amount);
			p.sendSystemMessage(Component.literal("★ ").withStyle(ChatFormatting.GOLD)
					.append(Component.literal("+" + Matter.format(amount) + " house money").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
					.append(Component.literal(" (" + why + "): a free bet at the live table, Shop › Gamble").withStyle(ChatFormatting.GRAY)));
		}
	}

	private static List<ServerPlayer> playing() {
		List<ServerPlayer> ps = server.getPlayerList().getPlayers().stream().filter(BubbleServer::counts).toList();
		return ps.isEmpty() ? server.getPlayerList().getPlayers() : ps;
	}

	// ------------------------------------------------------------------ paying in and out

	/** What a bet was paid with. `free` is house money: only its winnings come back. */
	record Stake(double total, double free, int chips, double matter) {
	}

	static int chips(ServerPlayer p) {
		int n = 0;
		for (ItemStack s : p.getInventory().items) {
			if (s.is(ModContent.TABLE_CHIP.get())) {
				n += s.getCount();
			}
		}
		for (ItemStack s : p.getInventory().offhand) {
			if (s.is(ModContent.TABLE_CHIP.get())) {
				n += s.getCount();
			}
		}
		return n;
	}

	/** Everything `p` could bet with right now. */
	static double spendable(ServerPlayer p) {
		return Matter.balance(p) + free(p.getUUID()) + (double) chips(p) * chipValue();
	}

	/** Takes a stake: house money first, then chips, then Strange Matter. Null if they can't cover it (nothing taken). */
	static Stake stake(ServerPlayer p, double bet) {
		double f = Math.min(free(p.getUUID()), bet);
		double rest = bet - f;
		int cv = chipValue();
		int have = chips(p);
		int use = (int) Math.min(have, Math.floor(rest / cv));
		double matter = rest - (double) use * cv;
		double change = 0;
		if (matter > 0 && Matter.balance(p) < matter && have > use) {
			use++; // one more chip covers it; what's over comes back as house money
			change = (double) use * cv - rest;
			matter = 0;
		}
		if (matter > 0 && !Matter.add(p, -matter)) {
			return null;
		}
		if (use > 0) {
			p.getInventory().clearOrCountMatchingItems(s -> s.is(ModContent.TABLE_CHIP.get()), use, p.inventoryMenu.getCraftSlots());
			p.containerMenu.broadcastChanges();
		}
		if (f > 0) {
			run.free.merge(p.getStringUUID(), -f, Double::sum);
			dirty = true;
		}
		if (change > 0) {
			run.free.merge(p.getStringUUID(), change, Double::sum);
			dirty = true;
		}
		return new Stake(bet, f, use, matter);
	}

	/** Gives a stake back (the table closed, the server stopped): house money as house money, the rest as Strange Matter. */
	static void refund(UUID id, double bet, double free) {
		if (free > 0) {
			run.free.merge(id.toString(), free, Double::sum);
			dirty = true;
		}
		pay(id, bet - free);
	}

	/** Pays anyone, online or not. */
	static void pay(UUID id, double amount) {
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

	/**
	 * A bet is over: `gross` is what it paid at face value (0 for a loss, bet × multiplier for a win). The house-money part
	 * pays only its winnings. Pays it, keeps the run's tally (cashback, insurance) and returns what they got.
	 */
	static double settle(UUID id, double gross, double bet, double free) {
		if (bet <= 0) {
			return 0;
		}
		double real = bet - free;
		double mult = gross / bet;
		double got = real * mult + Math.max(0, free * mult - free);
		got = Math.floor(got * 100) / 100;
		pay(id, got);
		double net = got - real;
		run.net.merge(id.toString(), net, Double::sum);
		if (net < 0) {
			run.lost.merge(id.toString(), -net, Double::sum);
			insure(id, -net);
		}
		dirty = true;
		return got;
	}

	private static int perk(ServerPlayer p, String id) {
		return p == null || !on("perks") ? 0 : Eidolons.level(p, id);
	}

	/** The most `p` can bet: the table's limit, lower early in the run, more with High Roller. */
	static double maxFor(ServerPlayer p, double tableMax, double tableMin) {
		double m = tableMax;
		if (on("stageScaling")) {
			m = Math.min(m, num("startMax") + num("perStage") * Goals.stagesCleared());
		}
		m *= 1 + 0.5 * perk(p, "high_roller");
		return Math.max(tableMin, Math.floor(m));
	}

	/** Insurance (Eidolon perk): the first loss of 200+ in a run (two with level 2) comes back. */
	private static void insure(UUID id, double loss) {
		ServerPlayer p = server == null ? null : server.getPlayerList().getPlayer(id);
		int lvl = perk(p, "insurance");
		if (lvl <= 0 || loss < 200 || run.insured.getOrDefault(id.toString(), 0) >= lvl) {
			return;
		}
		run.insured.merge(id.toString(), 1, Integer::sum);
		double back = Math.min(loss, 2000);
		pay(id, back);
		run.lost.merge(id.toString(), -back, Double::sum);
		run.net.merge(id.toString(), back, Double::sum);
		p.sendSystemMessage(Component.literal("✦ Insurance paid out: " + Matter.format(back) + " Strange Matter back").withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	/** Cashback (Eidolon perk): 5% a level of what you lost since the last one. Each stage cleared, and when the run ends. */
	private static double cashback(ServerPlayer p) {
		int lvl = perk(p, "cashback");
		double lost = run.lost.getOrDefault(p.getStringUUID(), 0.0);
		if (lvl <= 0 || lost <= 0) {
			return 0;
		}
		double back = Math.floor(lost * 0.05 * lvl);
		run.lost.put(p.getStringUUID(), 0.0);
		dirty = true;
		if (back > 0) {
			Matter.add(p, back);
		}
		return back;
	}

	/** Eidolons for a big moment at the table, a few times a run at most. */
	static void milestone(UUID id, String kind) {
		if (server == null || !on("milestones")) {
			return;
		}
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p == null) {
			return;
		}
		String key = switch (kind) {
			case "jackpot" -> "msJackpot";
			case "streak" -> "msStreak";
			default -> "msCrash";
		};
		long amount = (long) num(key);
		Map<String, Integer> mine = run.milestones.computeIfAbsent(p.getStringUUID(), k -> new HashMap<>());
		if (amount <= 0 || mine.getOrDefault(kind, 0) >= num("msCap")) {
			return;
		}
		mine.merge(kind, 1, Integer::sum);
		dirty = true;
		Eidolons.award(p, amount, switch (kind) {
			case "jackpot" -> "for winning the table jackpot";
			case "streak" -> "for 3 blackjack wins in a row";
			default -> "for a 20× cash-out in Crash";
		});
	}

	/** Blackjack: a hand ended (1 win, 0 push, -1 loss). Three wins in a row is a milestone. */
	static void blackjackResult(UUID id, int r) {
		if (r == 0) {
			return;
		}
		int s = r > 0 ? run.streak.getOrDefault(id.toString(), 0) + 1 : 0;
		if (s >= 3) {
			milestone(id, "streak");
			s = 0;
		}
		run.streak.put(id.toString(), s);
		dirty = true;
	}

	/** A stage was cleared: chips, Lucky Seat house money and cashback for everyone. */
	static void stageCleared() {
		if (server == null) {
			return;
		}
		int chips = (int) num("stageChips");
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!BubbleServer.counts(p)) {
				continue;
			}
			List<String> got = new ArrayList<>();
			if (chips > 0) {
				giveChips(p, chips);
				got.add(chips + (chips == 1 ? " Table Chip" : " Table Chips"));
			}
			int seat = perk(p, "lucky_seat");
			if (seat > 0) {
				addFree(p.getUUID(), 25.0 * seat);
				got.add(25 * seat + " house money (Lucky Seat)");
			}
			double back = cashback(p);
			if (back > 0) {
				got.add(Matter.format(back) + " cashback");
			}
			if (!got.isEmpty()) {
				p.sendSystemMessage(Component.literal("★ Stage cleared: " + String.join(", ", got)).withStyle(ChatFormatting.GOLD));
			}
		}
	}

	/** The run is over (from Eidolons, before Strange Matter turns into Eidolons): the last cashback. */
	static void runEnding() {
		if (server == null) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			double back = cashback(p);
			if (back > 0) {
				p.sendSystemMessage(Component.literal("✦ Table cashback: " + Matter.format(back) + " Strange Matter").withStyle(ChatFormatting.LIGHT_PURPLE));
			}
		}
		saveRun();
	}

	// ------------------------------------------------------------------ table items (right-click to arm)

	static final String[] ITEM_KINDS = {"loaded_dice", "crash_shield", "plinko_magnet", "second_chance"};
	private static final Map<UUID, java.util.Set<String>> armed = new HashMap<>();

	static String itemName(String kind) {
		return switch (kind) {
			case "loaded_dice" -> "Loaded Dice";
			case "crash_shield" -> "Crash Shield";
			case "plinko_magnet" -> "Plinko Magnet";
			default -> "Second Chance";
		};
	}

	/** True if it was armed (use one up). */
	static boolean arm(ServerPlayer p, String kind) {
		java.util.Set<String> mine = armed.computeIfAbsent(p.getUUID(), k -> new java.util.HashSet<>());
		if (!mine.add(kind)) {
			p.displayClientMessage(Component.literal(itemName(kind) + " is already armed.").withStyle(ChatFormatting.RED), true);
			return false;
		}
		String when = switch (kind) {
			case "loaded_dice" -> "your next roulette bet pays double if it wins";
			case "crash_shield" -> "your next Crash bet comes back if it crashes on you";
			case "plinko_magnet" -> "your next Plinko ball leans to the edges (the jackpot slots)";
			default -> "your next blackjack bust is taken back";
		};
		p.displayClientMessage(Component.literal(itemName(kind) + " armed: " + when).withStyle(ChatFormatting.GOLD), false);
		p.playNotifySound(SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
		Table.walletChanged(p.getUUID());
		return true;
	}

	/** Uses up an armed item, if it's armed. */
	static boolean useArmed(UUID id, String kind) {
		java.util.Set<String> mine = armed.get(id);
		if (mine == null || !mine.remove(kind)) {
			return false;
		}
		Table.walletChanged(id);
		return true;
	}

	static boolean isArmed(UUID id, String kind) {
		java.util.Set<String> mine = armed.get(id);
		return mine != null && mine.contains(kind);
	}

	static ItemStack randomTableItem() {
		return new ItemStack(switch (RNG.nextInt(4)) {
			case 0 -> ModContent.LOADED_DICE.get();
			case 1 -> ModContent.CRASH_SHIELD.get();
			case 2 -> ModContent.PLINKO_MAGNET.get();
			default -> ModContent.SECOND_CHANCE.get();
		});
	}

	/** For the table screen: chips, house money, the most you can bet, what's armed. */
	static JsonObject wallet(ServerPlayer p, double tableMax, double tableMin) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "wallet");
		o.addProperty("chips", chips(p));
		o.addProperty("cv", chipValue());
		o.addProperty("free", free(p.getUUID()));
		o.addProperty("max", maxFor(p, tableMax, tableMin));
		JsonArray a = new JsonArray();
		java.util.Set<String> mine = armed.get(p.getUUID());
		if (mine != null) {
			mine.forEach(k -> a.add(itemName(k)));
		}
		o.add("armed", a);
		return o;
	}

	// ------------------------------------------------------------------ items

	static void giveChips(ServerPlayer p, int n) {
		while (n > 0) {
			int c = Math.min(64, n);
			p.getInventory().placeItemBackInInventory(new ItemStack(ModContent.TABLE_CHIP.get(), c));
			n -= c;
		}
		p.containerMenu.broadcastChanges();
	}

	private static void dropAt(ServerLevel level, Vec3 at, ItemStack stack) {
		ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, stack);
		e.setDeltaMovement((RNG.nextDouble() - 0.5) * 0.15, 0.3 + RNG.nextDouble() * 0.15, (RNG.nextDouble() - 0.5) * 0.15);
		e.setDefaultPickUpDelay();
		level.addFreshEntity(e);
	}

	/** Chest loot (ChestExtras). */
	static void chestLoot(List<ItemStack> loot, net.minecraft.util.RandomSource r) {
		if (r.nextDouble() < num("chestChips")) {
			loot.add(new ItemStack(ModContent.TABLE_CHIP.get(), 1 + r.nextInt(3)));
		}
		if (r.nextDouble() < num("chestScratch")) {
			loot.add(new ItemStack(ModContent.SCRATCH_CARD.get()));
		}
		if (r.nextDouble() < num("chestTableItem")) {
			loot.add(randomTableItem());
		}
		if (r.nextDouble() < num("chestSlotMachine")) {
			loot.add(new ItemStack(ModContent.SLOT_MACHINE_ITEM.get()));
		}
	}

	/** A quantum chest full of chips? (Quantum, when it places one.) */
	static boolean quantumChips() {
		return RNG.nextDouble() < num("quantumChips");
	}

	static void fillChips(ChestBlockEntity chest) {
		int slots = 5 + RNG.nextInt(5);
		for (int i = 0; i < slots; i++) {
			chest.setItem(RNG.nextInt(chest.getContainerSize()), new ItemStack(ModContent.TABLE_CHIP.get(), 1 + RNG.nextInt(3)));
		}
		chest.setChanged();
	}

	/** Bosses: each player who helped. */
	static void bossReward(ServerPlayer p) {
		int n = (int) num("bossChips");
		if (n > 0) {
			giveChips(p, n);
		}
		if (RNG.nextDouble() < num("bossScratch")) {
			p.getInventory().placeItemBackInInventory(new ItemStack(ModContent.SCRATCH_CARD.get()));
		}
	}

	// ------------------------------------------------------------------ scratch cards

	private record Scratch(String text, Runnable prize, long due) {
	}

	private static final Map<UUID, Scratch> scratching = new HashMap<>();
	static final String[] SYMBOLS = {"matter", "chip", "star", "case", "wheel", "dice", "diamond", "skull"};

	/** A scratch card was used: rolls it now, pays when they've scratched it (or after a while). False = keep the card. */
	static boolean scratch(ServerPlayer p) {
		if (scratching.containsKey(p.getUUID())) {
			deliver(p.getUUID()); // the last one never got scratched (or the screen didn't open): pay it now
		}
		int roll = RNG.nextInt(100);
		String sym;
		String text;
		Runnable prize;
		if (roll < 44) {
			sym = null;
			text = "No luck this time.";
			prize = () -> {
			};
		} else if (roll < 66) {
			int amt = 25 + 5 * RNG.nextInt(16);
			sym = "matter";
			text = amt + " Strange Matter";
			prize = () -> Matter.add(p, amt);
		} else if (roll < 80) {
			int n = 2 + RNG.nextInt(4);
			sym = "chip";
			text = n + " Table Chips";
			prize = () -> giveChips(p, n);
		} else if (roll < 83) {
			sym = "star";
			text = "500 Strange Matter!";
			prize = () -> Matter.add(p, 500);
		} else if (roll < 88) {
			sym = "case";
			text = "A Case";
			prize = () -> {
				List<String> ids = new ArrayList<>(Gamble.ids());
				if (!ids.isEmpty()) {
					p.getInventory().placeItemBackInInventory(CaseItem.of(ids.get(RNG.nextInt(ids.size())), 1));
				}
			};
		} else if (roll < 92) {
			sym = "wheel";
			text = "A Wheel Spin";
			prize = () -> p.getInventory().placeItemBackInInventory(new ItemStack(ModContent.WHEEL_SPIN.get()));
		} else if (roll < 98) {
			ItemStack item = randomTableItem();
			sym = "dice";
			text = item.getHoverName().getString();
			prize = () -> p.getInventory().placeItemBackInInventory(item);
		} else {
			sym = "diamond";
			text = "4 Diamonds";
			prize = () -> p.getInventory().placeItemBackInInventory(new ItemStack(Items.DIAMOND, 4));
		}
		JsonArray syms = new JsonArray();
		if (sym != null) {
			for (int i = 0; i < 3; i++) {
				syms.add(sym);
			}
		} else {
			// a near miss now and then
			String a = SYMBOLS[RNG.nextInt(SYMBOLS.length)];
			String b = RNG.nextBoolean() ? a : SYMBOLS[RNG.nextInt(SYMBOLS.length)];
			String c;
			do {
				c = SYMBOLS[RNG.nextInt(SYMBOLS.length)];
			} while (c.equals(a) && c.equals(b));
			List<String> l = new ArrayList<>(List.of(a, b, c));
			java.util.Collections.shuffle(l, RNG);
			l.forEach(syms::add);
		}
		scratching.put(p.getUUID(), new Scratch(text, prize, server.getTickCount() + 600));
		JsonObject o = new JsonObject();
		o.addProperty("t", "scratch");
		o.add("s", syms);
		o.addProperty("win", sym != null);
		o.addProperty("prize", text);
		if (!Table.sendTo(p, o)) {
			deliver(p.getUUID()); // no Bubble on the client: just pay
		}
		p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.3f);
		return true;
	}

	/** The card was scratched (or time's up): give the prize. */
	static void deliver(UUID id) {
		Scratch s = scratching.remove(id);
		if (s == null || server == null) {
			return;
		}
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p == null) {
			return;
		}
		s.prize.run();
		p.containerMenu.broadcastChanges();
		boolean won = !s.text.startsWith("No luck");
		p.displayClientMessage(Component.literal("Scratch card: " + s.text).withStyle(won ? ChatFormatting.GOLD : ChatFormatting.GRAY), true);
		if (won) {
			p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
		}
	}

	// ------------------------------------------------------------------ the slot machine (a block)

	private record Spin(UUID who, ResourceKey<Level> dim, BlockPos pos, Direction facing, int[] reels, long start) {
	}

	private static final List<Spin> spins = new ArrayList<>();
	private static final String[] REEL = {"7", "◆", "★", "♣", "☠"};
	private static final ChatFormatting[] REEL_COLOR = {ChatFormatting.RED, ChatFormatting.AQUA, ChatFormatting.YELLOW, ChatFormatting.GREEN, ChatFormatting.DARK_GRAY};
	private static final int[] REEL_WEIGHT = {3, 6, 8, 10, 10};
	private static final int SPIN_TICKS = 34;

	private static int reel() {
		int total = 0;
		for (int w : REEL_WEIGHT) {
			total += w;
		}
		int r = RNG.nextInt(total);
		for (int i = 0; i < REEL_WEIGHT.length; i++) {
			r -= REEL_WEIGHT[i];
			if (r < 0) {
				return i;
			}
		}
		return REEL.length - 1;
	}

	/** Someone pulled the lever. */
	static void pull(ServerPlayer p, ServerLevel level, BlockPos pos, Direction facing) {
		for (Spin s : spins) {
			if (s.pos.equals(pos) && s.dim == level.dimension()) {
				return; // still spinning
			}
		}
		int cv = chipValue();
		boolean chip = chips(p) > 0;
		if (chip) {
			p.getInventory().clearOrCountMatchingItems(st -> st.is(ModContent.TABLE_CHIP.get()), 1, p.inventoryMenu.getCraftSlots());
			p.containerMenu.broadcastChanges();
		} else if (!Matter.add(p, -num("slotCost"))) {
			p.displayClientMessage(Component.literal("A pull costs a Table Chip or " + Matter.format(num("slotCost")) + " Strange Matter.")
					.withStyle(ChatFormatting.RED), true);
			p.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6f, 1.2f);
			return;
		}
		spins.add(new Spin(p.getUUID(), level.dimension(), pos.immutable(), facing, new int[]{reel(), reel(), reel()}, server.getTickCount()));
		level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.8f, 0.8f);
		if (chip && cv > 0) {
			run.net.merge(p.getStringUUID(), (double) -cv, Double::sum);
		}
	}

	private static MutableComponent reels(int[] shown, int stopped) {
		MutableComponent c = Component.literal("[ ").withStyle(ChatFormatting.GOLD);
		for (int i = 0; i < 3; i++) {
			c.append(Component.literal(REEL[shown[i]]).withStyle(i < stopped ? REEL_COLOR[shown[i]] : ChatFormatting.WHITE, ChatFormatting.BOLD));
			c.append(Component.literal(i < 2 ? " | " : " ]").withStyle(ChatFormatting.GOLD));
		}
		return c;
	}

	private static void tickSpins() {
		long now = server.getTickCount();
		for (Iterator<Spin> it = spins.iterator(); it.hasNext(); ) {
			Spin s = it.next();
			ServerLevel level = server.getLevel(s.dim);
			long age = now - s.start;
			if (level == null) {
				it.remove();
				continue;
			}
			if (age % 3 == 0 && age < SPIN_TICKS) {
				int stopped = age >= 26 ? 2 : age >= 16 ? 1 : 0;
				int[] shown = new int[3];
				for (int i = 0; i < 3; i++) {
					shown[i] = i < stopped ? s.reels[i] : RNG.nextInt(REEL.length);
				}
				show(level, s.pos, reels(shown, stopped));
				level.playSound(null, s.pos, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS, 0.5f, 1.2f + stopped * 0.3f);
			}
			if (age >= SPIN_TICKS) {
				it.remove();
				payout(level, s);
			}
		}
	}

	private static void show(ServerLevel level, BlockPos pos, Component line) {
		for (ServerPlayer p : level.players()) {
			if (p.blockPosition().distSqr(pos) < 12 * 12) {
				p.displayClientMessage(line, true);
			}
		}
	}

	private static void payout(ServerLevel level, Spin s) {
		int[] r = s.reels;
		ServerPlayer p = server.getPlayerList().getPlayer(s.who);
		Vec3 out = Vec3.atCenterOf(s.pos).add(s.facing.getStepX() * 0.7, 0.2, s.facing.getStepZ() * 0.7);
		List<ItemStack> prize = new ArrayList<>();
		String what;
		boolean three = r[0] == r[1] && r[1] == r[2];
		if (three) {
			switch (r[0]) {
				case 0 -> { // 777
					prize.add(new ItemStack(ModContent.TABLE_CHIP.get(), 25));
					List<String> ids = new ArrayList<>(Gamble.ids());
					if (!ids.isEmpty()) {
						prize.add(CaseItem.of(ids.get(RNG.nextInt(ids.size())), 1));
					}
					what = "JACKPOT! 25 chips and a Case";
				}
				case 1 -> {
					prize.add(new ItemStack(Items.DIAMOND, 3));
					prize.add(new ItemStack(ModContent.TABLE_CHIP.get(), 8));
					what = "3 diamonds and 8 chips";
				}
				case 2 -> {
					prize.add(new ItemStack(ModContent.WHEEL_SPIN.get()));
					prize.add(new ItemStack(ModContent.TABLE_CHIP.get(), 4));
					what = "a Wheel Spin and 4 chips";
				}
				case 3 -> {
					prize.add(new ItemStack(ModContent.SCRATCH_CARD.get()));
					prize.add(new ItemStack(ModContent.TABLE_CHIP.get(), 2));
					what = "a scratch card and 2 chips";
				}
				default -> {
					what = "three skulls... something's coming out";
					var z = EntityType.ZOMBIE.create(level);
					if (z != null) {
						z.moveTo(out.x, s.pos.getY() + 0.0, out.z, RNG.nextFloat() * 360, 0);
						BlockPos at = BlockPos.containing(out.x, s.pos.getY(), out.z);
						if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
							z.moveTo(s.pos.getX() + 0.5, s.pos.getY() + 1.0, s.pos.getZ() + 0.5);
						}
						z.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
						if (p != null) {
							z.setTarget(p);
						}
						level.addFreshEntity(z);
						WheelStatus.markLeaving(z, 120);
					}
				}
			}
		} else if ((r[0] == r[1] || r[1] == r[2] || r[0] == r[2]) && !(r[1] == 4 && (r[0] == 4 || r[2] == 4)) && !(r[0] == 4 && r[2] == 4)) {
			prize.add(new ItemStack(ModContent.TABLE_CHIP.get(), 1));
			what = "a pair: your chip back";
		} else {
			what = "nothing";
		}
		for (ItemStack st : prize) {
			dropAt(level, out, st);
		}
		boolean won = !prize.isEmpty();
		show(level, s.pos, reels(r, 3).append(Component.literal("  " + what).withStyle(won ? ChatFormatting.GOLD : ChatFormatting.GRAY)));
		level.playSound(null, s.pos, won ? (three ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.EXPERIENCE_ORB_PICKUP) : SoundEvents.NOTE_BLOCK_BASS.value(),
				SoundSource.BLOCKS, three ? 0.7f : 0.6f, won ? 1.1f : 0.7f);
		if (three && r[0] != 4) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, out.x, out.y + 0.3, out.z, 20, 0.4, 0.4, 0.4, 0.1);
		}
		if (three && r[0] == 0 && p != null) {
			server.getPlayerList().broadcastSystemMessage(Component.literal("★ ").withStyle(ChatFormatting.GOLD)
					.append(Component.literal(p.getGameProfile().getName() + " hit 7-7-7 on a slot machine!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)), false);
		}
	}

	// ------------------------------------------------------------------ The Dealer (a random event)

	private static final String DEALER_TAG = "bubble_dealer";
	private static final Map<UUID, Long> lastHand = new HashMap<>();
	/** The Dealers out there now (entity uuid -> its level). */
	private static final Map<UUID, ResourceKey<Level>> dealers = new HashMap<>();

	/** The Dealer walks up to the group: right-click it for a hand of high card. */
	static boolean dealer(ServerPlayer target) {
		if (server == null || target == null) {
			return false;
		}
		ServerLevel level = target.serverLevel();
		WanderingTrader d = EntityType.WANDERING_TRADER.create(level);
		if (d == null) {
			return false;
		}
		Vec3 at = target.position();
		for (int i = 0; i < 20; i++) {
			double a = RNG.nextDouble() * Math.PI * 2;
			double dist = 6 + RNG.nextDouble() * 4;
			BlockPos bp = BlockPos.containing(target.getX() + Math.cos(a) * dist, target.getY(), target.getZ() + Math.sin(a) * dist);
			for (int dy = 2; dy >= -3; dy--) {
				BlockPos b = bp.above(dy);
				if (level.getBlockState(b).getCollisionShape(level, b).isEmpty() && level.getBlockState(b.above()).getCollisionShape(level, b.above()).isEmpty()
						&& !level.getBlockState(b.below()).getCollisionShape(level, b.below()).isEmpty()) {
					at = Vec3.atBottomCenterOf(b);
					i = 99;
					break;
				}
			}
		}
		d.moveTo(at.x, at.y, at.z, RNG.nextFloat() * 360, 0);
		d.setCustomName(Component.literal("The Dealer").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		d.setCustomNameVisible(true);
		d.setDespawnDelay((int) (num("dealerMinutes") * 1200));
		d.addTag(DEALER_TAG);
		level.addFreshEntity(d);
		dealers.put(d.getUUID(), level.dimension());
		level.sendParticles(ParticleTypes.ENCHANT, at.x, at.y + 1, at.z, 40, 0.4, 0.8, 0.4, 0.5);
		level.playSound(null, d.blockPosition(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.NEUTRAL, 1f, 1.2f);
		Bubble.LOG.info("The Dealer arrived near {}", target.getGameProfile().getName());
		return true;
	}

	private static String card(int rank, int suit) {
		String r = switch (rank) {
			case 14 -> "A";
			case 13 -> "K";
			case 12 -> "Q";
			case 11 -> "J";
			default -> String.valueOf(rank);
		};
		return r + "♠♥♦♣".charAt(suit);
	}

	private static void dealerHand(ServerPlayer p, Entity dealer) {
		long now = server.getTickCount();
		if (now - lastHand.getOrDefault(p.getUUID(), -100L) < 30) {
			return;
		}
		lastHand.put(p.getUUID(), now);
		double bet = num("dealerStake");
		Stake s = stake(p, bet);
		if (s == null) {
			p.displayClientMessage(Component.literal("The Dealer wants " + Matter.format(bet) + " (chips, house money or Strange Matter).")
					.withStyle(ChatFormatting.RED), true);
			return;
		}
		Table.feedJackpot(bet);
		int mine = 2 + RNG.nextInt(13);
		int theirs = 2 + RNG.nextInt(13);
		String a = card(mine, RNG.nextInt(4));
		String b = card(theirs, RNG.nextInt(4));
		double gross = mine > theirs ? Table.win(bet * 2, bet) : mine == theirs ? bet : 0;
		double got = settle(p.getUUID(), gross, bet, s.free());
		String outcome = mine > theirs ? "wins " + Matter.format(got) : mine == theirs ? "a push" : "loses " + Matter.format(bet);
		MutableComponent line = Component.literal("The Dealer: ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(p.getGameProfile().getName() + " draws " + a + ", the Dealer " + b + ": ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal(outcome).withStyle(mine > theirs ? ChatFormatting.GREEN : mine == theirs ? ChatFormatting.WHITE : ChatFormatting.RED));
		for (ServerPlayer o : p.serverLevel().players()) {
			if (o.distanceToSqr(dealer) < 32 * 32) {
				o.sendSystemMessage(line);
			}
		}
		p.playNotifySound(mine > theirs ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.7f, mine > theirs ? 1.2f : 0.7f);
		if (dealer instanceof Mob m) {
			m.getLookControl().setLookAt(p);
		}
		if (mine < theirs) {
			Table.lostBet(p.getUUID());
		}
	}

	private static void tickDealers() {
		for (var it = dealers.entrySet().iterator(); it.hasNext(); ) {
			var en = it.next();
			ServerLevel level = server.getLevel(en.getValue());
			Entity e = level == null ? null : level.getEntity(en.getKey());
			if (!(e instanceof WanderingTrader d) || !e.isAlive()) {
				it.remove(); // dead, walked off, or out of loaded chunks (it leaves on its own timer anyway)
				continue;
			}
			{
				ServerPlayer near = null;
				double best = 64 * 64;
				for (ServerPlayer p : level.players()) {
					double ds = p.distanceToSqr(d);
					if (ds < best && !p.isSpectator()) {
						best = ds;
						near = p;
					}
				}
				if (near != null && best > 16) {
					d.getNavigation().moveTo(near, 0.6);
				}
				if (d.isInvisible()) {
					d.setInvisible(false); // no potion tricks: it's here to play
				}
			}
		}
	}

	// ------------------------------------------------------------------ House Round (a random event)

	private static boolean houseWas;

	/** The run pauses: mobs freeze, nobody takes damage, and everyone is dealt into the live table for free. */
	static boolean houseRound() {
		if (server == null || WheelStatus.isOn("house_round")) {
			return false;
		}
		int secs = (int) num("houseSeconds");
		WheelStatus.start("house_round", secs * 20);
		double stake = num("houseStake");
		for (ServerPlayer p : playing()) {
			addFree(p.getUUID(), stake);
			BubbleServer.title(p, Component.literal("HOUSE ROUND").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					Component.literal("Everyone's dealt in. The house pays the stake.").withStyle(ChatFormatting.YELLOW), 5, 50, 15);
			p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 1.2f);
			Table.houseDeal(p, stake);
			if (on("houseOpen")) {
				JsonObject o = new JsonObject();
				o.addProperty("t", "open");
				Table.sendTo(p, o);
			}
		}
		server.getPlayerList().broadcastSystemMessage(Component.literal("★ ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal("House Round!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
				.append(Component.literal(" For " + secs + " s nothing can hurt you. Everyone got " + Matter.format(stake)
						+ " house money and a free bet at the live table (Shop › Gamble).").withStyle(ChatFormatting.GRAY)), false);
		return true;
	}

	private static void tickHouse() {
		boolean on = WheelStatus.isOn("house_round");
		if (houseWas && !on) {
			server.getPlayerList().broadcastSystemMessage(Component.literal("The House Round is over. Back to it.").withStyle(ChatFormatting.GRAY), false);
		}
		houseWas = on;
		if (!on) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(48), m -> m instanceof Enemy && m.isAlive())) {
				Stunned.stun(m, 40);
				m.setTarget(null);
			}
		}
	}

	// ------------------------------------------------------------------ Last Call

	private static final Map<UUID, Integer> lastCalled = new HashMap<>();

	/** ShopWindows: `p`'s window has about 10 seconds left. */
	static void lastCall(ServerPlayer p) {
		double amount = num("lastCall");
		int now = server == null ? 0 : server.getTickCount();
		if (amount <= 0 || now - lastCalled.getOrDefault(p.getUUID(), -10000) < 600 || !BubbleServer.counts(p)) {
			return;
		}
		lastCalled.put(p.getUUID(), now);
		addFree(p.getUUID(), amount);
		p.sendSystemMessage(Component.literal("★ Last call: ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(Matter.format(amount) + " house money for a free bet at the live table (Shop › Gamble)").withStyle(ChatFormatting.GRAY)));
	}

	// ------------------------------------------------------------------ setup

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		loadConfig();
		bus.addListener((ServerStartedEvent e) -> {
			server = e.getServer();
			loadConfig();
			loadRun();
			armed.clear();
			dealers.clear();
			spins.clear();
			scratching.clear();
			lastCalled.clear();
			houseWas = false;
		});
		bus.addListener((ServerStoppingEvent e) -> {
			for (UUID id : new ArrayList<>(scratching.keySet())) {
				deliver(id);
			}
			saveRun();
			server = null;
		});
		bus.addListener((ServerTickEvent.Post e) -> {
			if (server == null) {
				return;
			}
			tickSpins();
			long now = server.getTickCount();
			if (now % 20 == 0) {
				tickHouse();
				tickDealers();
				for (var it = scratching.entrySet().iterator(); it.hasNext(); ) {
					var en = it.next();
					if (now >= en.getValue().due) {
						UUID id = en.getKey();
						server.execute(() -> deliver(id));
					}
				}
			}
			if (dirty && now % 100 == 0) {
				saveRun();
			}
		});
		bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
			deliver(e.getEntity().getUUID());
			armed.remove(e.getEntity().getUUID());
		});
		// House Round: nobody takes damage
		bus.addListener((LivingIncomingDamageEvent e) -> {
			if (e.getEntity() instanceof ServerPlayer && WheelStatus.isOn("house_round")) {
				e.setCanceled(true);
			}
		});
		// The Dealer: right-click plays a hand instead of trading
		bus.addListener((PlayerInteractEvent.EntityInteract e) -> {
			if (!e.getTarget().getTags().contains(DEALER_TAG)) {
				return;
			}
			e.setCanceled(true);
			e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
			if (!e.getLevel().isClientSide && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND && e.getEntity() instanceof ServerPlayer p) {
				dealerHand(p, e.getTarget());
			}
		});
		// drops: chips from elites, mini-bosses, swarms and The Dealer; scratch cards from hostile mobs
		bus.addListener((LivingDeathEvent e) -> {
			if (server == null || !(e.getEntity().level() instanceof ServerLevel level)) {
				return;
			}
			Entity dead = e.getEntity();
			Vec3 at = dead.position().add(0, 0.5, 0);
			if (dead.getTags().contains(DEALER_TAG)) {
				int n = (int) num("dealerChips");
				if (n > 0) {
					dropAt(level, at, new ItemStack(ModContent.TABLE_CHIP.get(), n));
				}
				level.playSound(null, dead.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 1f, 0.8f);
				return;
			}
			if (!(dead instanceof Mob mob) || !(e.getSource().getEntity() instanceof ServerPlayer p)
					|| p instanceof net.neoforged.neoforge.common.util.FakePlayer || Bosses.handles(mob)) {
				return;
			}
			String type = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
			if ((ApothElites.isElite(mob) || Bosses.MINIBOSSES.contains(type)) && RNG.nextDouble() < num("eliteChips")) {
				dropAt(level, at, new ItemStack(ModContent.TABLE_CHIP.get(), 2 + RNG.nextInt(3)));
			} else if ((mob instanceof Swarmling || mob instanceof SwarmZombie) && RNG.nextDouble() < num("swarmChips")) {
				dropAt(level, at, new ItemStack(ModContent.TABLE_CHIP.get()));
			}
			if (mob instanceof Enemy && RNG.nextDouble() < num("mobScratch")) {
				dropAt(level, at, new ItemStack(ModContent.SCRATCH_CARD.get()));
			}
		});
	}

	/** Admin > Casino > Run now. */
	static void adminDo(ServerPlayer p, String what) {
		String done = switch (what) {
			case "house" -> houseRound() ? "House Round started." : "A House Round is already on.";
			case "dealer" -> dealer(p) ? "The Dealer is on its way." : "Couldn't place The Dealer.";
			case "roulette" -> Table.rouletteRoulette() ? "Roulette Roulette is spinning." : "A spin is already on.";
			case "ante" -> Table.ante() ? "Mandatory Ante: spinning." : "Nobody had anything to put in (or a spin is on).";
			case "stage" -> {
				stageCleared();
				yield "Stage rewards handed out.";
			}
			case "chips" -> {
				giveChips(p, 10);
				yield "10 Table Chips.";
			}
			case "scratch" -> {
				p.getInventory().placeItemBackInInventory(new ItemStack(ModContent.SCRATCH_CARD.get()));
				yield "A scratch card.";
			}
			default -> null;
		};
		if (done != null) {
			p.displayClientMessage(Component.literal(done).withStyle(ChatFormatting.GOLD), true);
			Bubble.LOG.info("Casino: {} ran '{}'", p.getGameProfile().getName(), what);
		}
	}

	/** For /bubble casino and the admin card. */
	static String status() {
		long frees = run.free.values().stream().filter(v -> v > 0).count();
		return "Casino: chips worth " + chipValue() + ", " + (on("stageScaling") ? "bets grow with stages" : "flat bet limit")
				+ (WheelStatus.isOn("house_round") ? ", HOUSE ROUND on" : "") + (frees > 0 ? ", " + frees + " with house money" : "");
	}

	/** /bubble casino [house|dealer|ante|free <amount>|stage|chips <n>] */
	static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> command() {
		return net.minecraft.commands.Commands.literal("casino").requires(s -> s.hasPermission(2))
				.executes(c -> {
					c.getSource().sendSuccess(() -> Component.literal(status()), false);
					return 1;
				})
				.then(net.minecraft.commands.Commands.literal("house").executes(c -> {
					boolean ok = houseRound();
					c.getSource().sendSuccess(() -> Component.literal(ok ? "House Round started." : "One is already on."), false);
					return ok ? 1 : 0;
				}))
				.then(net.minecraft.commands.Commands.literal("ante").executes(c -> {
					boolean ok = Table.ante();
					c.getSource().sendSuccess(() -> Component.literal(ok ? "Mandatory Ante: spinning." : "Nobody had anything to put in (or a spin is on)."), false);
					return ok ? 1 : 0;
				}))
				.then(net.minecraft.commands.Commands.literal("dealer").executes(c -> {
					ServerPlayer p = c.getSource().getPlayer();
					if (p == null) {
						p = server.getPlayerList().getPlayers().stream().findFirst().orElse(null);
					}
					boolean ok = dealer(p);
					c.getSource().sendSuccess(() -> Component.literal(ok ? "The Dealer is here." : "Nobody to send The Dealer to."), false);
					return ok ? 1 : 0;
				}))
				.then(net.minecraft.commands.Commands.literal("stage").executes(c -> {
					stageCleared();
					c.getSource().sendSuccess(() -> Component.literal("Stage rewards handed out."), false);
					return 1;
				}))
				.then(net.minecraft.commands.Commands.literal("free")
						.then(net.minecraft.commands.Commands.argument("amount", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100000))
								.executes(c -> {
									freeAll(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "amount"), "an admin");
									c.getSource().sendSuccess(() -> Component.literal("House money handed out."), false);
									return 1;
								})));
	}
}
