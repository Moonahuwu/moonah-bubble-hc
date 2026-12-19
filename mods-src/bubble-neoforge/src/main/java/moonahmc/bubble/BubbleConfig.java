package moonahmc.bubble;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Settings stored in config/bubble.json on the server. */
public final class BubbleConfig {
	public static final int MIN_RADIUS = 2;
	public static final int MAX_RADIUS = 500;
	public static final int DEFAULT_RADIUS = 50;
	public static final int MIN_REVIVE_SECONDS = 5;
	public static final int MAX_REVIVE_SECONDS = 300;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Keep everyone inside the bubble. */
	public boolean bubbleEnabled = true;
	/** false = teleport leavers to the nearest player, true = push them back towards the group. */
	public boolean pushMode = false;
	/** Bubble wrap: leave by one side, come back in on the opposite side (like screen wrap). Wins over pushMode. */
	public boolean wrapMode = false;
	/** Everyone on one scoreboard team (friendly fire on), so allied-checking weapons and abilities skip teammates. */
	public boolean teamUp = true;
	/** Everyone shares one health bar. */
	public boolean soulLink = false;
	/** Any death ends the run: kill cam, post-game stats, then a vote on what's next. */
	public boolean hardcoreReset = true;
	/** New worlds get closer Nether Fortresses and Strongholds (a data pack written when the world is made). */
	public boolean closerStructures = true;
	/** true = the bubble is a sphere (it also limits how far apart people can be up and down). */
	public boolean vertical = false;
	public int radius = DEFAULT_RADIUS;
	/** Which run (world) this is; goes up by one on every reset. */
	public int run = 1;
	/** Extra lives used in this run ("Another life" votes). */
	public int livesUsed = 0;
	/** Extra Lives the group has banked this run (the wheel's "Extra Life" slice); one is spent by "Another life". */
	public int extraLives = 0;
	/** Going down instead of dying: a teammate standing next to you gets you back up (see Revive). */
	public boolean reviveEnabled = true;
	/** Seconds you have while you're down before you bleed out. */
	public int reviveSeconds = 30;
	/** Seconds a teammate has to stand next to you to get you up (0 = straight away). */
	public int reviveHoldSeconds = 3;
	/** After you're revived, seconds before you can go down again (0 = no wait). Go down in that time and you just die. */
	public int reviveCooldownSeconds = 300;
	/** The shop only opens for a while at key moments of a run (ShopWindows). Seconds for each (0 = that one doesn't open it). */
	public boolean shopWindows = true;
	public int shopStartSeconds = 120;
	public int shopDimensionSeconds = 90;
	public int shopBossSeconds = 120;
	public int shopEliteSeconds = 60;
	public int shopChestSeconds = 60;
	/** A stage of the run's goals being cleared opens the shop for everyone for this long (0 = it doesn't). */
	public int shopGoalSeconds = 90;
	/** How long a Shop Key opens the shop for whoever uses it. */
	public int shopKeySeconds = 60;
	/** Lootr chests a player opens per shop window. */
	public int shopChests = 10;
	/** Shop tabs that stay open between shop windows (by tab name). Charging is the Charging tab. */
	public java.util.List<String> shopAlwaysOpen = new java.util.ArrayList<>(java.util.List.of("Essentials", "Video", "Charging", "Guns"));
	/** How fragile everyone is (Ragdoll Reactions / Sable Ragdolls), set from Admin > Ragdolls. */
	public RagdollTuning.Tune ragdolls = new RagdollTuning.Tune();
	/** With Sable Ragdolls installed: going down turns you into a ragdoll until you're revived. */
	public boolean ragdollDowns = true;
	/** Most mob ragdolls (Sable Ragdolls) on the whole server at once; over it the oldest go: dead ones vanish, live mobs get up. Players' ragdolls don't count. 0 = no limit. */
	public int maxRagdolls = 15;
	/** Artifacts (Reliquified Artifacts) push, hurt and debuff other players too, as the mod does by itself (see ArtifactsOnPlayers). */
	public boolean artifactsHitPlayers = false;
	/** A fall from at least this many blocks kills you outright, no going down (0 = falls always let you go down). */
	public int noReviveFallBlocks = 30;
	/** How much of your armour bullets ignore (0 = none, 1 = all). Gun damage is TACZ's DamageBaseMultiplier (tacz-server.toml). */
	public double gunArmorPen = 0.8;
	/** Seed for the next new world (set with /bubble seed). Empty = random. */
	public String nextSeed = "";
	/** The nuke (nuke creepers, /bubble nuke, Lucky Blocks): see NukeBlast. */
	public Nuke nuke = new Nuke();
	/** Mobs holding a TACZ gun (the rare gunner zombie, skeleton, piglin or illager): how they shoot. See GunMobs. */
	public MobGuns mobGuns = new MobGuns();

	public static final class MobGuns {
		/** false = they carry the gun but never fire it (as before 1.57.0). */
		public boolean shoot = true;
		/**
		 * How far off their aim is, in degrees (each shot is off by a random amount around this, usually less). 6 hits
		 * about 1 shot in 3 at 5 blocks, 1 in 7 at 10 and hardly any at 20. 0 to 30.
		 */
		public double spread = 6;
		/** Their bullets' damage is multiplied by this (and gunArmorPen doesn't apply to them: armour counts in full). 0 to 2. */
		public double damage = 0.5;
		/** They only shoot at what's within this many blocks (and in sight). 4 to 96. */
		public int range = 32;

		void clamp() {
			spread = Double.isNaN(spread) ? 6 : Math.max(0, Math.min(30, spread));
			damage = Double.isNaN(damage) ? 0.5 : Math.max(0, Math.min(2, damage));
			range = Math.max(4, Math.min(96, range));
		}
	}

	public static final class Nuke {
		/**
		 * How big: 20 is Oritech's large reactor explosion (14 its medium one, 9 its small one). The crater's radius is
		 * this + 7, and this / 2 + 3 shockwaves run out from it, a block smaller every block they go (twice as fast
		 * through solid ground). 3 to 40.
		 */
		public int size = 20;
		/** At most this many milliseconds of each server tick (50 ms) go to a nuke; it carries on next tick. Lower is smoother and slower. 1 to 40. */
		public int msPerTick = 10;
		/** The scorched rim (burnt logs, magma, tuff, glass from sand, the odd fire). false = only the hole. */
		public boolean scorch = true;

		void clamp() {
			size = Math.max(3, Math.min(40, size));
			msPerTick = Math.max(1, Math.min(40, msPerTick));
		}
	}

	public static BubbleConfig load(Path path) {
		BubbleConfig config = new BubbleConfig();
		if (Files.exists(path)) {
			try {
				BubbleConfig read = GSON.fromJson(Files.readString(path), BubbleConfig.class);
				if (read != null) {
					config = read;
				}
			} catch (Exception e) {
				Bubble.LOG.warn("config/bubble.json could not be read, using defaults: {}", e.toString());
			}
		}
		config.clamp();
		config.save(path);
		return config;
	}

	public void clamp() {
		radius = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, radius));
		run = Math.max(1, run);
		livesUsed = Math.max(0, livesUsed);
		extraLives = Math.max(0, Math.min(99, extraLives));
		if (reviveSeconds <= 0) {
			reviveSeconds = 30; // a config from before revive existed
		}
		reviveSeconds = Math.max(MIN_REVIVE_SECONDS, Math.min(MAX_REVIVE_SECONDS, reviveSeconds));
		reviveHoldSeconds = Math.max(0, Math.min(30, reviveHoldSeconds));
		reviveCooldownSeconds = Math.max(0, Math.min(3600, reviveCooldownSeconds));
		noReviveFallBlocks = Math.max(0, Math.min(400, noReviveFallBlocks));
		shopStartSeconds = Math.max(0, Math.min(3600, shopStartSeconds));
		shopDimensionSeconds = Math.max(0, Math.min(3600, shopDimensionSeconds));
		shopBossSeconds = Math.max(0, Math.min(3600, shopBossSeconds));
		shopEliteSeconds = Math.max(0, Math.min(3600, shopEliteSeconds));
		shopChestSeconds = Math.max(0, Math.min(3600, shopChestSeconds));
		shopChests = Math.max(1, Math.min(500, shopChests));
		shopGoalSeconds = Math.max(0, Math.min(3600, shopGoalSeconds));
		shopKeySeconds = Math.max(5, Math.min(3600, shopKeySeconds));
		if (ragdolls == null) {
			ragdolls = new RagdollTuning.Tune();
		}
		ragdolls.clamp();
		if (shopAlwaysOpen == null) {
			shopAlwaysOpen = new java.util.ArrayList<>();
		}
		gunArmorPen = Double.isNaN(gunArmorPen) ? 0.8 : Math.max(0, Math.min(1, gunArmorPen));
		if (nextSeed == null) {
			nextSeed = "";
		}
		maxRagdolls = Math.max(0, Math.min(500, maxRagdolls));
		if (nuke == null) {
			nuke = new Nuke();
		}
		nuke.clamp();
		if (mobGuns == null) {
			mobGuns = new MobGuns();
		}
		mobGuns.clamp();
	}

	public void save(Path path) {
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(this));
		} catch (IOException e) {
			Bubble.LOG.error("Could not save config/bubble.json", e);
		}
	}
}
