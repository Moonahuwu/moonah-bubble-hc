package moonahmc.metacelestial;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Everything about the fight that can be set, stored in config/metacelestial.json (made with these defaults on first
 * start, read again by /metacelestial reload, and changed one setting at a time by /metacelestial config set). The
 * boss's own numbers and the old settings are at the top; under them there is one block for every attack, one for what
 * it leaves, and one for every phase (whether the fight has it, what it does, how often, and with how many of what).
 * <p>
 * Times are in seconds, distances in blocks, speeds in blocks a second, "Pct" values are percent. A "DamagePct" is a
 * percent of the maximum health of the player who is hit: armour doesn't count against it, so the number is what a
 * player in full diamond loses, and what a player in anything else loses too. (Only a Dying Star's sword and a moth's
 * bite are ordinary hits that armour takes its share of.)
 * <p>
 * A key that is missing from the file gets its default, at any depth; a key this version doesn't know is dropped when
 * the file is written back. A file that can't be read at all is kept as metacelestial.json.bad and a new one is made.
 * <p>
 * A server sends its settings to everyone who joins, so what a player's game draws (the Orrery's rings, the Veil, how
 * big a skull is) is what the server plays with, whatever is in that player's own file.
 */
public final class MetaConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Gson COMPACT = new Gson();
	/** Goes up when a default changes, so that a file written by an older version takes the new default (see migrate). */
	public static final int VERSION = 2;
	/** What a phase's "moves" list may name. */
	public static final List<String> MOVES = List.of("volley", "latticeWall", "haloSlash", "rotRain", "twinBeams", "cometFall", "cometFallHeavy",
			"waterPillars", "gravityWells", "accretionSpiral", "haloGuillotine", "starfall");

	public int configVersion = VERSION;

	// ---- the boss
	/** Health for one player. */
	public double bossBaseHealth = 7000;
	/** Extra health, as a share of the base, for each player after the first. Worked out again whenever someone comes or goes. */
	public double bossPartyScaling = 0.8;
	/** The boss's armour points (a hit on it goes through the game's own armour sum first). */
	public double bossArmor = 4;
	/** Nobody this close for bossLeashSeconds: it heals back to the start of the phase and the phase's mechanic starts over. */
	public double bossLeashRadius = 128;
	public int bossLeashSeconds = 10;
	/** Everything the boss does to players is multiplied by this. */
	public double damageScale = 1.0;
	/** The least a hit does, whatever your maximum health (half hearts). */
	public double damageFloor = 4;
	/**
	 * How big it is: 1 is the size it was made (a Wither and a half). Its body, what you can hit of it, and the Mirror's
	 * copies; the rings and shields drawn round it keep their size.
	 */
	public double bossScale = 1.0;
	/** Every hit on it is multiplied by this (0.5: it takes half of everything). */
	public double bossDamageTakenMult = 1.0;
	/** The most one hit can take, as a percent of its whole health. 0: no limit. */
	public double bossHitCapPct = 0;
	/** How high over the sea it floats. */
	public double bossHoverHeight = 9;
	/** It keeps this far from the player it's watching, moves this fast (blocks a second), and never goes higher over the sea than this. */
	public double bossFollowDistance = 16;
	public double bossFollowSpeed = 6;
	public double bossFollowHeightMax = 40;
	/** It turns to another player every so often, between these. */
	public double bossFocusMinSeconds = 8;
	public double bossFocusMaxSeconds = 14;
	/** Stunned, it sags to this high over the sea. */
	public double bossStaggerHeight = 3.5;
	/** Coming down out of the sky at the start: how long it takes, and from how far up the line to the black hole. */
	public double bossEntranceSeconds = 10;
	public double bossEntranceDistance = 118;
	/** How long it takes to die. */
	public double bossDeathSeconds = 8;
	/** The first to arrive lands in the middle of the arena, and the boss comes down this far south of there. */
	public double fightStartDistance = 40;
	/** Whoever comes in later lands this far north of the boss. */
	public double arrivalDistance = 64;

	// ---- where the phases begin (percent of the boss's health)
	/** Phases 2 and 3 both hold the boss here until their mechanic is done. */
	public double phase2HealthPct = 85;
	/** How far down it can be hurt while it's staggered after the Orrery is solved. */
	public double phase2StaggerFloorPct = 75;
	public double phase4HealthPct = 65;
	public double phase5HealthPct = 50;
	public double phase6HealthPct = 35;
	public double phase7HealthPct = 20;
	/** Last Light begins here. */
	public double lastLightHealthPct = 5;

	// ---- bone particles and what they make
	public double boneParticleDropChance = 0.40;
	public int boneParticleLifetimeSeconds = 25;
	/** Blocks per second, upward. */
	public double boneParticleDriftSpeed = 0.4;
	public double nucleoagglomerateRadius = 14;
	public int nucleoagglomerateSeconds = 40;
	public double anomalyRadius = 5;
	public int anomalySeconds = 10;
	/** A drifting bone particle is pulled to a player this near, this fast (blocks a second), and can't be picked up for this long after it appears. */
	public double boneParticlePullRadius = 3;
	public double boneParticlePullSpeed = 2.4;
	public double boneParticlePickupSeconds = 0.4;
	/** A Nucleoagglomerate with no Veil to turn inside out crumbles after this long. */
	public double nucleoagglomerateStarveSeconds = 10;
	/** How soon you can throw another Anomaly. */
	public double anomalyCooldownSeconds = 0.5;
	/** Inside a field, a shot aimed within this many degrees of the boss is bent toward it (0: never), this hard (0 to 1). */
	public double fieldAimAssistDegrees = 25;
	public double fieldAimAssistPull = 0.4;

	// ---- the Horizon Veil (phase 7)
	public double veilRadius = 8;
	/** A hit from further away than this counts as ranged. */
	public double veilRangedDistance = 5;
	/** The Veil implodes when it has swallowed this share of the phase's health. */
	public double veilOverloadPct = 25;
	public double veilBankDecayPerSecond = 0.10;
	/** After it implodes: how long the Veil is down, and how long the boss is stunned. */
	public double veilDownSeconds = 8;
	public double veilOverloadStaggerSeconds = 4;

	// ---- halo geysers
	public int geyserCount = 6;
	public double geyserLaunchHeight = 40;
	public int geyserCooldownSeconds = 8;
	/** How wide one is, and how high over the water its updraft still catches you. */
	public double geyserRadius = 2.5;
	public double geyserColumnHeight = 9;
	/** They stand between this far and this far from the middle of the fight (in phase 5 they ring the Halo's orbit instead). */
	public double geyserDistanceMin = 40;
	public double geyserDistanceMax = 120;

	// ---- the Nova
	/** false: the meter never fills, so there's no Nova (the wheel's Bust still fires its small one). */
	public boolean novaEnabled = true;
	public int novaMeterSeconds = 90;
	public int novaChargeSeconds = 6;
	public double novaRadius = 200;
	/** Damage, as a share of the boss's health, that cancels a charging Nova. */
	public double novaStaggerThresholdPct = 8;
	public double novaDamagePct = 120;
	/** How much of a Nova still reaches someone two blocks under the water. */
	public double novaUnderwaterPct = 10;
	/** How far the boss rises to charge. */
	public double novaRise = 15;
	/** How many it may fire in one phase, and in phase 7. */
	public int novaPerPhase = 1;
	public int novaPerPhase7 = 2;
	/** No Nova this soon after a phase starts, or after another Nova. */
	public double novaPhaseQuietSeconds = 20;
	public double novaRestSeconds = 10;
	/** A big hit on the boss pushes the meter: this many times the share of its health the hit took. */
	public double novaMeterPerDamage = 1.5;
	/** Breaking the charge: how long the boss is stunned, and how much more damage it takes meanwhile. */
	public double novaBrokenStaggerSeconds = 4;
	public double novaBrokenDamageMult = 1.5;
	/** The scorched patches a Nova leaves on the sea: how many near each player, for how long, and what a second in one takes. */
	public int novaScorchPatches = 3;
	public double novaScorchSeconds = 5;
	public double novaScorchDamagePct = 3;
	/** The wheel's Bust. */
	public double miniNovaDamagePct = 60;
	public double miniNovaRadius = 80;
	public double miniNovaChargeSeconds = 3;
	public double miniNovaStaggerThresholdPct = 4;
	public double miniNovaRise = 8;

	// ---- Metastellar Collapse (the debuff) and what brings it
	/** While it lasts, this often, you lose collapseSharePct of your maximum health. (The Wither effect ticks every 2.) */
	public double collapseTickSeconds = 2.5;
	public double collapseSharePct = 5;
	/** Your maximum health never goes under this (half hearts). */
	public double collapseMinHealth = 6;
	/** A mechanic left undone this long: the boss answers with a Collapse wave, and again every time it runs out. */
	public int mechanicPatienceSeconds = 45;
	/** How long the debuff from that wave lasts. */
	public int collapsePunishSeconds = 15;

	// ---- Dying Stars (the wither skeletons)
	public boolean dyingStarsEnabled = true;
	public int dyingStarsEverySeconds = 40;
	/** The first pack comes this long into the fight. */
	public double dyingStarsFirstSeconds = 20;
	/** How many come at once: this, and dyingStarsPerPlayer more for each player. */
	public int dyingStarsBase = 2;
	public int dyingStarsPerPlayer = 1;
	/** Never more than this alive, and dyingStarsCapPerPlayer more for each player. */
	public int dyingStarsCap = 4;
	public int dyingStarsCapPerPlayer = 2;
	/** They appear between this far and this far from the player they're sent at, after this long a warning on the water. */
	public double dyingStarSpawnMinDistance = 13;
	public double dyingStarSpawnMaxDistance = 20;
	public double dyingStarWarnSeconds = 1;
	/** How near one has to be to swing, and how long between its swings. */
	public double dyingStarReach = 2.1;
	public double dyingStarSwingSeconds = 0.9;
	/** One that lost you under the water stays lost this long, between these. */
	public double dyingStarLostMinSeconds = 2.5;
	public double dyingStarLostMaxSeconds = 4.5;
	/** How far it can see. */
	public double dyingStarSightRange = 160;
	/** The experience one leaves. */
	public int dyingStarXp = 2;
	/** Half hearts a hit of theirs does, before your armour: 8 is about one heart through full diamond. */
	public double dyingStarDamage = 8;
	/** However many are on you, you take one hit in this long. */
	public double dyingStarHitSeconds = 1;
	public double dyingStarHealth = 20;
	/** The game's own movement speed number (a zombie is 0.23, a player 0.1). */
	public double dyingStarSpeed = 0.42;

	// ---- phases
	/** Phase 2: blocks a second a node you hold moves along its ring. */
	public double phase2NodeSpeed = 18;
	/** Phase 3: the Eye needs this many hits, and this many more for each player. */
	public int phase3EyeHits = 5;
	public int phase3EyeHitsPerPlayer = 3;
	/** Phase 3: how long the player it looks at has to shoot it. */
	public double phase3EyeSeconds = 6;
	public double phase3EyeSoloSeconds = 8;
	/** Phase 3: how long Metastellar Collapse lasts on someone who let the Eye's time run out. */
	public int phase3EyeCollapseSeconds = 8;
	public double phase5HaloOrbitMin = 80;
	public double phase5HaloOrbitMax = 130;
	/** Blocks per second. */
	public double phase5HaloSpeed = 10;
	public double phase5HaloBurstSpeed = 16;
	public int phase5AnchorSeconds = 8;
	public int phase5AnchorSoloSeconds = 12;
	public int phase6SpinInterval = 25;

	// ---- fallen stars
	public boolean reviveEnabled = true;
	public int reviveWindowSeconds = 20;
	/** What you get up with (percent of your maximum health), and how long nothing hurts you afterwards. */
	public double reviveHealthPct = 40;
	public double reviveShieldSeconds = 2;
	/** How many times each player can be brought back in one phase. */
	public int revivesPerPhase = 1;
	/** Fighting alone: how many times in the whole fight you get up by yourself, and how long that takes. */
	public int revivesSolo = 1;
	public double reviveSoloSeconds = 5;
	/** How near a teammate has to come to a star. */
	public double reviveTouchRange = 1.6;
	/** The wheel's Grace makes stars last this many times as long. */
	public double reviveGraceMult = 2;

	// ---- the ritual and the portals
	/** false: a Wither summoned next to the egg does nothing, so only /metacelestial starts a fight. */
	public boolean ritualEnabled = true;
	/** How far from the Wither the egg can be. */
	public int ritualEggReach = 5;
	/** Nobody goes in for this long: the overworld singularity closes and gives the egg back. */
	public int portalIdleSeconds = 300;
	/** After going through a singularity you can't go through one again for this long. */
	public double portalCooldownSeconds = 5;
	/** The way home closes when the arena has been empty this long. */
	public int exitPortalEmptySeconds = 60;
	/** Everyone dead or gone for this long: the fight is lost. */
	public int wipeSeconds = 30;

	// ---- what it leaves
	public Rewards rewards = new Rewards();

	// ---- the attacks: one block each
	public Skulls skulls = new Skulls();
	public VolleyShape volley = new VolleyShape();
	public LatticeWall latticeWall = new LatticeWall();
	public AccretionSpiral accretionSpiral = new AccretionSpiral();
	public FieldHunter fieldHunter = new FieldHunter();
	public HaloSlash haloSlash = new HaloSlash();
	public HaloGuillotine haloGuillotine = new HaloGuillotine();
	public EventHorizon eventHorizon = new EventHorizon();
	public CollapseWave collapseWave = new CollapseWave();
	public RotRain rotRain = new RotRain();
	public TwinBeams twinBeams = new TwinBeams();
	public GravityWells gravityWells = new GravityWells();
	public WaterPillars waterPillars = new WaterPillars();
	public Comets comets = new Comets();
	public Starfall starfall = new Starfall();

	// ---- what it summons
	public Cherubs cherubs = new Cherubs();
	public Moths moths = new Moths();

	// ---- the phases: what each one does and how often
	public Phase1 phase1 = new Phase1();
	public Phase2 phase2 = new Phase2();
	public Phase3 phase3 = new Phase3();
	public Phase4 phase4 = new Phase4();
	public Phase5 phase5 = new Phase5();
	public Phase6 phase6 = new Phase6();
	public Phase7 phase7 = new Phase7();

	// ------------------------------------------------------------------ the pieces

	/** How many of something: `base`, and `perPlayer` more for each player, never more than `max`. */
	public static final class Count {
		public int base, perPlayer, max;

		public Count() {
		}

		Count(int base, int perPlayer, int max) {
			this.base = base;
			this.perPlayer = perPlayer;
			this.max = max;
		}

		public int of(int players) {
			return Math.max(0, Math.min(max, base + perPlayer * Math.max(0, players)));
		}

		void clamp(int most) {
			base = in(base, 0, most);
			perPlayer = in(perPlayer, 0, most);
			max = in(max, 0, most);
		}
	}

	/** What the boss leaves when it dies, hanging over the bedrock ring round the way home. */
	public static final class Rewards {
		/** The Metacelestial Dragon Egg comes back, so it can be done again. */
		public boolean returnEgg = true;
		/** For each player who fought: this many Metacelestial Hearts, and this much experience. */
		public int heartsPerFighter = 1;
		public int xpPerFighter = 600;
		/** Anything else, as many as you like: {"item": "minecraft:nether_star", "count": 1, "perFighter": true} */
		public List<Drop> items = new ArrayList<>();

		void clamp() {
			heartsPerFighter = in(heartsPerFighter, 0, 16);
			xpPerFighter = in(xpPerFighter, 0, 10_000_000);
			List<Drop> known = new ArrayList<>();
			if (items != null) {
				for (Drop d : items) {
					if (d != null && d.item != null && net.minecraft.resources.ResourceLocation.tryParse(d.item.trim()) != null && !d.item.isBlank()) {
						d.item = d.item.trim();
						d.count = in(d.count, 1, 6400);
						known.add(d);
					} else {
						Metacelestial.LOG.warn("config/metacelestial.json: rewards.items has an entry with no usable \"item\" (it wants an id like minecraft:nether_star), left out");
					}
				}
			}
			items = known;
		}
	}

	/** One more thing the boss leaves. */
	public static final class Drop {
		/** An item's id. */
		public String item = "";
		public int count = 1;
		/** true: that many for each player who fought. false: that many in all. */
		public boolean perFighter = false;

		public Drop() {
		}
	}

	/** How likely the wheel is to start on each of its results: a bigger number, more often. */
	public static final class Chances {
		public double jackpot = 1, bust = 1, grace = 1, rotTide = 1, lowHeaven = 1, mirror = 1;

		public Chances() {
		}

		/** In the wheel's own order. */
		public double[] list() {
			return new double[] {jackpot, bust, grace, rotTide, lowHeaven, mirror};
		}

		void clamp() {
			jackpot = in(jackpot, 0, 1000, 1);
			bust = in(bust, 0, 1000, 1);
			grace = in(grace, 0, 1000, 1);
			rotTide = in(rotTide, 0, 1000, 1);
			lowHeaven = in(lowHeaven, 0, 1000, 1);
			mirror = in(mirror, 0, 1000, 1);
			if (jackpot + bust + grace + rotTide + lowHeaven + mirror <= 0) {
				// a wheel with nothing on it: back to an even one
				jackpot = bust = grace = rotTide = lowHeaven = mirror = 1;
			}
		}
	}

	/** One phase's Seraph Volley: `count` skulls (and up to `countRandom` more), `ossifiedShare` of them the kind you can shoot. */
	public static final class Volley {
		public int count, countRandom;
		public double ossifiedShare;
		/** Blocks a second (an Ossified skull is a little slower: see volley.ossifiedSpeedFactor). */
		public double speed;

		public Volley() {
		}

		Volley(int count, int countRandom, double ossifiedShare, double speed) {
			this.count = count;
			this.countRandom = countRandom;
			this.ossifiedShare = ossifiedShare;
			this.speed = speed;
		}

		void clamp() {
			count = in(count, 3, 200);
			countRandom = in(countRandom, 0, 100);
			ossifiedShare = in(ossifiedShare, 0, 1, 0.4);
			speed = in(speed, 1, 60, 10);
		}
	}

	/**
	 * What the boss does on its own between a phase's mechanics: every `everyMinSeconds` to `everyMaxSeconds` the next
	 * of `moves`, in order, round and round. The numbers under it are for the moves that need one.
	 */
	public static final class Rotation {
		/** The wait before the first one. */
		public double firstSeconds;
		public double everyMinSeconds, everyMaxSeconds;
		/** Any of MOVES, as often as you like. */
		public List<String> moves = new ArrayList<>();
		public Volley volley = new Volley();
		public Count rotRainCircles = new Count();
		public Count comets = new Count();
		/** The Ossified skulls a comet bursts into (and up to two more). */
		public int cometScatter;

		public Rotation() {
		}

		Rotation(double firstSeconds, double everyMinSeconds, double everyMaxSeconds, Volley volley, Count rotRainCircles, Count comets, int cometScatter,
				String... moves) {
			this.firstSeconds = firstSeconds;
			this.everyMinSeconds = everyMinSeconds;
			this.everyMaxSeconds = everyMaxSeconds;
			this.volley = volley;
			this.rotRainCircles = rotRainCircles;
			this.comets = comets;
			this.cometScatter = cometScatter;
			this.moves = new ArrayList<>(List.of(moves));
		}

		void clamp(Rotation fallback) {
			firstSeconds = in(firstSeconds, 0, 600, fallback.firstSeconds);
			everyMinSeconds = in(everyMinSeconds, 0.5, 600, fallback.everyMinSeconds);
			everyMaxSeconds = in(everyMaxSeconds, everyMinSeconds, 600, fallback.everyMaxSeconds);
			if (volley == null) {
				volley = fallback.volley;
			}
			if (rotRainCircles == null) {
				rotRainCircles = fallback.rotRainCircles;
			}
			if (comets == null) {
				comets = fallback.comets;
			}
			volley.clamp();
			rotRainCircles.clamp(32);
			comets.clamp(16);
			cometScatter = in(cometScatter, 0, 32);
			List<String> known = new ArrayList<>();
			if (moves != null) {
				for (String m : moves) {
					if (m != null && MOVES.contains(m)) {
						known.add(m);
					} else {
						Metacelestial.LOG.warn("config/metacelestial.json: \"{}\" isn't a move ({}), left out", m, String.join(", ", MOVES));
					}
				}
			}
			// an empty list is allowed: that phase then has no attacks of its own
			moves = known;
		}
	}

	public static final class Skulls {
		/** What a skull takes: the pale kind you can shoot, and the black kind you can't. */
		public double ossifiedDamagePct = 22;
		public double voidDamagePct = 28;
		/** How big a skull is (to hit, and to be hit by), and a comet. */
		public double size = 0.9;
		public double cometSize = 2.6;
		/** A skull hits you when it's this near you; and your crosshair can be this far off an Ossified one and still hit it. */
		public double hitMargin = 0.15;
		public double aimMargin = 0.35;

		void clamp() {
			ossifiedDamagePct = pct(ossifiedDamagePct, 22);
			voidDamagePct = pct(voidDamagePct, 28);
			size = in(size, 0.3, 4, 0.9);
			cometSize = in(cometSize, 0.5, 12, 2.6);
			hitMargin = in(hitMargin, 0, 3, 0.15);
			aimMargin = in(aimMargin, 0, 3, 0.35);
		}
	}

	/** The shape every Seraph Volley has (how many skulls and how fast is each phase's own). */
	public static final class VolleyShape {
		/** How wide a wave fans out, and how wide when a wave has wideFromPerWave skulls or more. */
		public double spreadDegrees = 52;
		public double wideSpreadDegrees = 76;
		public int wideFromPerWave = 11;
		/** Two waves, or three when the volley has this many skulls. */
		public int thirdWaveFrom = 23;
		public double firstWaveSeconds = 0.4;
		public double waveGapSeconds = 0.5;
		public double skullLifeSeconds = 8.5;
		public double ossifiedSpeedFactor = 0.9;

		void clamp() {
			spreadDegrees = in(spreadDegrees, 1, 360, 52);
			wideSpreadDegrees = in(wideSpreadDegrees, 1, 360, 76);
			wideFromPerWave = in(wideFromPerWave, 1, 1000);
			thirdWaveFrom = in(thirdWaveFrom, 1, 1000);
			firstWaveSeconds = in(firstWaveSeconds, 0.05, 10, 0.4);
			waveGapSeconds = in(waveGapSeconds, 0.05, 10, 0.5);
			skullLifeSeconds = in(skullLifeSeconds, 1, 60, 8.5);
			ossifiedSpeedFactor = in(ossifiedSpeedFactor, 0.1, 3, 0.9);
		}
	}

	public static final class LatticeWall {
		public int columns = 11;
		public int rows = 3;
		/** Blocks between columns, and between rows. */
		public double gap = 2.0;
		public double rowHeight = 1.5;
		public double warnSeconds = 1.5;
		public double speed = 4;
		public double skullLifeSeconds = 14;
		/** It appears this far in front of the player it's sent at: their distance from the boss less 4, kept between these. */
		public double distanceMin = 8;
		public double distanceMax = 24;

		void clamp() {
			columns = in(columns, 1, 41);
			rows = in(rows, 1, 8);
			gap = in(gap, 0.8, 8, 2);
			rowHeight = in(rowHeight, 0.8, 6, 1.5);
			warnSeconds = in(warnSeconds, 0.25, 30, 1.5);
			speed = in(speed, 0.5, 40, 4);
			skullLifeSeconds = in(skullLifeSeconds, 1, 60, 14);
			distanceMin = in(distanceMin, 2, 100, 8);
			distanceMax = in(distanceMax, distanceMin, 100, 24);
		}
	}

	public static final class AccretionSpiral {
		public int arms = 3;
		/** How many times each arm fires, and how long between. */
		public int steps = 14;
		public double stepSeconds = 0.2;
		/** How far the arms turn between one firing and the next. */
		public double turnDegrees = 11.5;
		public double voidSpeed = 10;
		public double ossifiedSpeed = 8;
		public double voidLifeSeconds = 7.5;
		public double ossifiedLifeSeconds = 8.5;

		void clamp() {
			arms = in(arms, 1, 12);
			steps = in(steps, 1, 100);
			stepSeconds = in(stepSeconds, 0.05, 5, 0.2);
			turnDegrees = in(turnDegrees, 0, 180, 11.5);
			voidSpeed = in(voidSpeed, 1, 60, 10);
			ossifiedSpeed = in(ossifiedSpeed, 1, 60, 8);
			voidLifeSeconds = in(voidLifeSeconds, 1, 60, 7.5);
			ossifiedLifeSeconds = in(ossifiedLifeSeconds, 1, 60, 8.5);
		}
	}

	/** Phase 7: a Void barrage at the biggest Inversion Field. */
	public static final class FieldHunter {
		public double everySeconds = 15;
		public double warnSeconds = 1.5;
		public int skulls = 12;
		/** Between one skull and the next. */
		public double gapSeconds = 0.1;
		public double speed = 16;
		public double skullLifeSeconds = 6;

		void clamp() {
			everySeconds = in(everySeconds, 2, 3600, 15);
			warnSeconds = in(warnSeconds, 0.25, 30, 1.5);
			skulls = in(skulls, 0, 200);
			gapSeconds = in(gapSeconds, 0.05, 5, 0.1);
			speed = in(speed, 1, 60, 16);
			skullLifeSeconds = in(skullLifeSeconds, 1, 60, 6);
		}
	}

	public static final class HaloSlash {
		public double damagePct = 28;
		/** The ring sweeps out over the water from this far from the boss to this far. */
		public double startRadius = 3;
		public double endRadius = 44;
		public double warnSeconds = 1.5;
		public double sweepSeconds = 2.9;
		/** It hits you when it's this near (blocks, inward or outward). */
		public double reach = 0.9;

		void clamp() {
			damagePct = pct(damagePct, 28);
			startRadius = in(startRadius, 0, 200, 3);
			endRadius = in(endRadius, startRadius + 1, 400, 44);
			warnSeconds = in(warnSeconds, 0.25, 30, 1.5);
			sweepSeconds = in(sweepSeconds, 0.25, 60, 2.9);
			reach = in(reach, 0.2, 8, 0.9);
		}
	}

	public static final class HaloGuillotine {
		public double damagePct = 30;
		public int blades = 3;
		/** Between one blade and the next. */
		public double gapSeconds = 0.7;
		public double warnSeconds = 1.5;
		public double length = 72;
		/** It hits you this far to either side of its line. */
		public double halfWidth = 2.3;

		void clamp() {
			damagePct = pct(damagePct, 30);
			blades = in(blades, 1, 12);
			gapSeconds = in(gapSeconds, 0.05, 10, 0.7);
			warnSeconds = in(warnSeconds, 0.25, 30, 1.5);
			length = in(length, 8, 400, 72);
			halfWidth = in(halfWidth, 0.5, 20, 2.3);
		}
	}

	/** Phase 7's Event Horizon Collapse: a huge ring that closes in on the boss. */
	public static final class EventHorizon {
		public double damagePct = 35;
		public double firstSeconds = 25;
		public double everySeconds = 55;
		public double startRadius = 150;
		public double endRadius = 14;
		public double closeSeconds = 20;

		void clamp() {
			damagePct = pct(damagePct, 35);
			firstSeconds = in(firstSeconds, 1, 3600, 25);
			everySeconds = in(everySeconds, 5, 3600, 55);
			endRadius = in(endRadius, 1, 300, 14);
			startRadius = in(startRadius, endRadius + 1, 400, 150);
			closeSeconds = in(closeSeconds, 1, 300, 20);
		}
	}

	/** The wall of light that answers a mechanic left undone (how long its debuff lasts is collapsePunishSeconds). */
	public static final class CollapseWave {
		public double damagePct = 20;
		public double startRadius = 4;
		public double endRadius = 110;
		public double warnSeconds = 2.5;
		public double sweepSeconds = 4;

		void clamp() {
			damagePct = pct(damagePct, 20);
			startRadius = in(startRadius, 0, 200, 4);
			endRadius = in(endRadius, startRadius + 1, 400, 110);
			warnSeconds = in(warnSeconds, 0.25, 30, 2.5);
			sweepSeconds = in(sweepSeconds, 0.25, 60, 4);
		}
	}

	public static final class RotRain {
		public double damagePct = 25;
		public double radius = 4;
		public double warnSeconds = 1.5;
		/** Between one circle and the next. */
		public double gapSeconds = 0.2;

		void clamp() {
			damagePct = pct(damagePct, 25);
			radius = in(radius, 1, 32, 4);
			warnSeconds = in(warnSeconds, 0.25, 30, 1.5);
			gapSeconds = in(gapSeconds, 0.05, 10, 0.2);
		}
	}

	public static final class TwinBeams {
		public double damagePct = 30;
		public double length = 64;
		public double warnSeconds = 1.5;
		public double sweepSeconds = 2.8;
		/** How far round the beams turn, and how far short of the player they start. */
		public double arcDegrees = 74.5;
		public double leadDegrees = 28.6;
		/** It hits you this far to either side of the beam. */
		public double halfWidth = 1.6;
		/** A beam that stays on you hits again after this long. */
		public double rehitSeconds = 0.8;

		void clamp() {
			damagePct = pct(damagePct, 30);
			length = in(length, 4, 400, 64);
			warnSeconds = in(warnSeconds, 0.25, 30, 1.5);
			sweepSeconds = in(sweepSeconds, 0.25, 60, 2.8);
			arcDegrees = in(arcDegrees, 0, 360, 74.5);
			leadDegrees = in(leadDegrees, 0, 180, 28.6);
			halfWidth = in(halfWidth, 0.3, 20, 1.6);
			rehitSeconds = in(rehitSeconds, 0.1, 60, 0.8);
		}
	}

	public static final class GravityWells {
		public double damagePct = 25;
		public int wells = 3;
		public double pullRadius = 12;
		public double burstRadius = 6;
		/** How long a well pulls before it bursts. */
		public double seconds = 5;

		void clamp() {
			damagePct = pct(damagePct, 25);
			wells = in(wells, 0, 16);
			pullRadius = in(pullRadius, 1, 64, 12);
			burstRadius = in(burstRadius, 1, 64, 6);
			seconds = in(seconds, 0.5, 60, 5);
		}
	}

	public static final class WaterPillars {
		public double damagePct = 22;
		/** Lines of pillars at once, one a player. */
		public int lines = 3;
		public int pillarsMost = 20;
		public double spacing = 3.5;
		public double radius = 2.2;
		public double warnSeconds = 1;
		/** Between one pillar of a line and the next. */
		public double stepSeconds = 0.15;
		/** How hard a pillar throws you up (1.15 is about 7 blocks). */
		public double launch = 1.15;

		void clamp() {
			damagePct = pct(damagePct, 22);
			lines = in(lines, 0, 16);
			pillarsMost = in(pillarsMost, 1, 60);
			spacing = in(spacing, 1, 16, 3.5);
			radius = in(radius, 0.5, 16, 2.2);
			warnSeconds = in(warnSeconds, 0.25, 30, 1);
			stepSeconds = in(stepSeconds, 0.05, 5, 0.15);
			launch = in(launch, 0, 4, 1.15);
		}
	}

	/** A comet out of the sky's black hole (how many fall, and how many skulls each bursts into, is each phase's own). */
	public static final class Comets {
		public double damagePct = 28;
		public double radius = 5;
		/** From the circle on the water to the hit. */
		public double fallSeconds = 2;
		/** Between one comet and the next. */
		public double gapSeconds = 0.3;
		public double scatterSpeed = 5.6;
		public double scatterLifeSeconds = 6.5;

		void clamp() {
			damagePct = pct(damagePct, 28);
			radius = in(radius, 1, 32, 5);
			fallSeconds = in(fallSeconds, 0.5, 30, 2);
			gapSeconds = in(gapSeconds, 0.05, 10, 0.3);
			scatterSpeed = in(scatterSpeed, 0.5, 40, 5.6);
			scatterLifeSeconds = in(scatterLifeSeconds, 1, 60, 6.5);
		}
	}

	/** Phase 7's Starfall Barrage: a ring of comets with a cross inside it. Each does a comet's damage. */
	public static final class Starfall {
		public int ringComets = 8;
		public double ringRadius = 13;
		public double ringCometRadius = 4;
		public double ringFallSeconds = 2.2;
		/** Every third comet of the ring bursts into this many Ossified skulls. */
		public int ringScatter = 4;
		public int crossComets = 4;
		public double crossRadius = 5;
		public double crossCometRadius = 3.2;
		public double crossFallSeconds = 2.5;

		void clamp() {
			ringComets = in(ringComets, 0, 32);
			ringRadius = in(ringRadius, 2, 64, 13);
			ringCometRadius = in(ringCometRadius, 1, 32, 4);
			ringFallSeconds = in(ringFallSeconds, 0.5, 30, 2.2);
			ringScatter = in(ringScatter, 0, 32);
			crossComets = in(crossComets, 0, 32);
			crossRadius = in(crossRadius, 1, 64, 5);
			crossCometRadius = in(crossCometRadius, 1, 32, 3.2);
			crossFallSeconds = in(crossFallSeconds, 0.5, 30, 2.5);
		}
	}

	/** Fallen Cherubim (phases 4 and 5: how many and how often is in those phases' blocks). */
	public static final class Cherubs {
		public double health = 16;
		public double boltDamagePct = 20;
		public double boltSpeed = 7.6;
		public double boltLifeSeconds = 7;
		/** It fires every so often, between these. */
		public double fireMinSeconds = 2.75;
		public double fireMaxSeconds = 4.2;
		public double fireRange = 40;
		/** It circles the player it's after this far out and this high over them, and comes in this far from the boss. */
		public double orbitRadius = 11;
		public double orbitHeight = 5;
		public double spawnDistance = 10;
		/** The experience one leaves. */
		public int xp = 3;

		void clamp() {
			xp = in(xp, 0, 10000);
			orbitRadius = in(orbitRadius, 2, 64, 11);
			orbitHeight = in(orbitHeight, 1, 40, 5);
			spawnDistance = in(spawnDistance, 2, 64, 10);
			health = in(health, 1, 100_000, 16);
			boltDamagePct = pct(boltDamagePct, 20);
			boltSpeed = in(boltSpeed, 1, 60, 7.6);
			boltLifeSeconds = in(boltLifeSeconds, 1, 60, 7);
			fireMinSeconds = in(fireMinSeconds, 0.25, 600, 2.75);
			fireMaxSeconds = in(fireMaxSeconds, fireMinSeconds, 600, 4.2);
			fireRange = in(fireRange, 4, 128, 40);
		}
	}

	/** The moths of phase 2. */
	public static final class Moths {
		public double health = 8;
		/** Half hearts a bite does, before your armour and before the world's difficulty (Hard makes it half as much again). */
		public double damage = 5;
		public Count count = new Count(2, 1, 16);
		/** This often the ones that were killed come back. */
		public double refillSeconds = 25;
		/** The experience one leaves. */
		public int xp = 1;

		void clamp() {
			xp = in(xp, 0, 10000);
			health = in(health, 1, 100_000, 8);
			damage = in(damage, 0, 1000, 5);
			if (count == null) {
				count = new Count(2, 1, 16);
			}
			count.clamp(32);
			refillSeconds = in(refillSeconds, 2, 3600, 25);
		}
	}

	/** Phase 1, "Halo Descent": the tutorial. */
	public static final class Phase1 {
		/**
		 * false: the fight has no such phase. It goes straight on to the next one that's on, with the health it has, so that
		 * phase lasts longer. (Every phase but the seventh has this switch.)
		 */
		public boolean enabled = true;
		public Rotation attacks = defaults();

		static Rotation defaults() {
			return new Rotation(2, 4, 5.75, new Volley(12, 4, 0.5, 10), new Count(2, 1, 5), new Count(1, 1, 3), 5, "volley", "latticeWall", "haloSlash",
					"volley", "rotRain", "haloSlash");
		}

		void clamp() {
			attacks = rotation(attacks, defaults());
		}
	}

	/** Phase 2, "The Orrery". */
	public static final class Phase2 {
		public boolean enabled = true;
		/** Solving it: how long the boss is staggered, and how much more damage it takes meanwhile. */
		public double solvedStaggerSeconds = 10;
		public double solvedDamageMult = 1.5;
		/** The clock's four rings, from the inside out, and how far over the sea its middle is. */
		public double[] ringRadii = {9, 14, 19, 24};
		public double height = 27;
		/** How many nodes there are to seat: never more than 8 (two a ring), never fewer than one. */
		public Count nodes = new Count(3, 1, 8);
		/** Pointing this near a node (blocks, on the clock's face) takes it; it's let go this far away. */
		public double grabDistance = 3.2;
		public double keepDistance = 5.5;
		/** A node this near a socket (blocks along the ring) sits in it; while you point this near a socket, the node you hold stays in it. */
		public double seatDistance = 1.4;
		public double snapDistance = 2.4;
		/** All of them have to sit at once for this long. */
		public double holdSeconds = 0.4;
		public Rotation attacks = defaults();

		static Rotation defaults() {
			return new Rotation(4, 6.5, 8, new Volley(8, 0, 0.5, 8.4), new Count(2, 1, 5), new Count(1, 1, 3), 5, "volley");
		}

		void clamp() {
			solvedStaggerSeconds = in(solvedStaggerSeconds, 0.5, 600, 10);
			solvedDamageMult = in(solvedDamageMult, 1, 100, 1.5);
			// four rings, each at least two blocks outside the one before
			boolean rings = ringRadii != null && ringRadii.length == 4;
			for (int i = 0; rings && i < 4; i++) {
				rings = !Double.isNaN(ringRadii[i]) && ringRadii[i] >= (i == 0 ? 3 : ringRadii[i - 1] + 2) && ringRadii[i] <= 80;
			}
			if (!rings) {
				if (ringRadii != null) {
					Metacelestial.LOG.warn("config/metacelestial.json: phase2.ringRadii wants four numbers from 3 to 80, each at least 2 more than the one before; using 9, 14, 19, 24");
				}
				ringRadii = new double[] {9, 14, 19, 24};
			}
			// the whole clock stays over the water
			height = in(height, ringRadii[3] + 2, 160, 27);
			if (nodes == null) {
				nodes = new Count(3, 1, 8);
			}
			nodes.clamp(8);
			nodes.max = Math.max(1, nodes.max);
			grabDistance = in(grabDistance, 0.5, 20, 3.2);
			keepDistance = in(keepDistance, grabDistance, 40, 5.5);
			seatDistance = in(seatDistance, 0.2, 10, 1.4);
			snapDistance = in(snapDistance, seatDistance, 20, 2.4);
			holdSeconds = in(holdSeconds, 0.05, 10, 0.4);
			attacks = rotation(attacks, defaults());
		}
	}

	/** Phase 3, "The Watching Eye". */
	public static final class Phase3 {
		public boolean enabled = true;
		/** How far from the boss's middle the Eye floats, and how big it is to hit. */
		public double eyeDistance = 11;
		public double eyeSize = 5;
		/** What its gaze takes from the player who let their time run out, and how long before it lands a chime warns them. */
		public double gazeDamagePct = 25;
		public double gazeWarnSeconds = 2;
		/** After a hit it's shut this long while it moves. */
		public double blinkSeconds = 0.6;
		/** Where it goes: within this wide an arc on the watched player's side of the boss, and this high (degrees up from level), between these. */
		public double spreadDegrees = 150;
		public double riseMinDegrees = 10;
		public double riseMaxDegrees = 55;
		/** While the Eye is open the boss holds this far above its usual height. */
		public double hoverAbove = 3;
		public Rotation whileEyeOpen = open();
		public Rotation afterEye = after();

		static Rotation open() {
			return new Rotation(5, 5.5, 7, new Volley(10, 0, 0.45, 10), new Count(2, 1, 5), new Count(1, 1, 3), 5, "volley", "haloSlash", "twinBeams");
		}

		static Rotation after() {
			return new Rotation(3, 3.5, 5, new Volley(26, 0, 0.45, 11), new Count(2, 1, 5), new Count(1, 1, 3), 5, "volley", "twinBeams", "haloSlash");
		}

		void clamp() {
			eyeDistance = in(eyeDistance, 7, 40, 11);
			eyeSize = in(eyeSize, 0.5, 16, 5);
			gazeDamagePct = pct(gazeDamagePct, 25);
			gazeWarnSeconds = in(gazeWarnSeconds, 0, 60, 2);
			blinkSeconds = in(blinkSeconds, 0.05, 10, 0.6);
			spreadDegrees = in(spreadDegrees, 0, 360, 150);
			riseMinDegrees = in(riseMinDegrees, -30, 89, 10);
			riseMaxDegrees = in(riseMaxDegrees, riseMinDegrees, 89, 55);
			hoverAbove = in(hoverAbove, 0, 40, 3);
			whileEyeOpen = rotation(whileEyeOpen, open());
			afterEye = rotation(afterEye, after());
		}
	}

	/** Phase 4, "Tidefall". */
	public static final class Phase4 {
		public boolean enabled = true;
		/** Fallen Cherubim: the first come this long in, then this often, this many at once, never more alive than cherubCap. */
		public double cherubFirstSeconds = 6;
		public double cherubEverySeconds = 20;
		public int cherubsAtOnce = 2;
		public Count cherubCap = new Count(2, 1, 16);
		public Rotation attacks = defaults();

		static Rotation defaults() {
			return new Rotation(3, 3.75, 5.25, new Volley(26, 9, 0.4, 11), new Count(2, 1, 5), new Count(1, 1, 4), 6, "cometFall", "waterPillars",
					"gravityWells", "volley", "cometFallHeavy");
		}

		void clamp() {
			cherubFirstSeconds = in(cherubFirstSeconds, 0, 3600, 6);
			cherubEverySeconds = in(cherubEverySeconds, 2, 3600, 20);
			cherubsAtOnce = in(cherubsAtOnce, 0, 16);
			if (cherubCap == null) {
				cherubCap = new Count(2, 1, 16);
			}
			cherubCap.clamp(32);
			attacks = rotation(attacks, defaults());
		}
	}

	/** Phase 5, "Sundered Halo". */
	public static final class Phase5 {
		public boolean enabled = true;
		/** The Halo's health, as a percent of bossBaseHealth, for each player. */
		public double haloHealthPct = 25;
		/** You have to be this near the Halo to anchor it. */
		public double tagRange = 16;
		/** How high over the sea it flies, and how far up and down from that it swings. */
		public double haloHeight = 30;
		public double haloHeightSwing = 10;
		/** Anchored, it creeps at this percent of its speed. On its way out to its orbit it does flyOutSpeed (blocks a second). */
		public double anchoredSpeedPct = 4;
		public double flyOutSpeed = 28;
		/** It flares and bursts ahead every so often (between these) for burstSeconds, and for releaseBurstSeconds when an anchor lets go. */
		public double flareMinSeconds = 8;
		public double flareMaxSeconds = 14;
		public double burstSeconds = 1;
		public double releaseBurstSeconds = 2;
		/** It doubles back every so often, between these. */
		public double turnMinSeconds = 7;
		public double turnMaxSeconds = 17;
		/** Alone, the body holds its attacks while you have the Halo anchored. */
		public boolean soloBodyWaits = true;
		/** How much more damage the body takes while the Halo breaking has it stunned. */
		public double brokenDamageMult = 1;
		/** Leave the Halo unhurt this long and the body answers with a Collapse wave. */
		public double haloPatienceSeconds = 90;
		/** The Halo breaking stuns the boss this long. */
		public double brokenStaggerSeconds = 3;
		/** The body only attacks players this near it while the Halo is out. */
		public double bodyRange = 60;
		public double cherubFirstSeconds = 10;
		public double cherubEverySeconds = 18;
		public int cherubsAtOnce = 2;
		public Count cherubCap = new Count(1, 1, 16);
		/** The Rot Tether: it latches onto someone within tetherRange, drains them once a second, and lets go after
		 * tetherSeconds, when its knot has been hit tetherKnotHits times, or when they get tetherBreakDistance away. */
		public double tetherFirstSeconds = 8;
		public double tetherEveryMinSeconds = 12;
		public double tetherEveryMaxSeconds = 16;
		public double tetherSeconds = 8;
		public int tetherKnotHits = 2;
		public double tetherDamagePct = 4;
		public double tetherRange = 40;
		public double tetherBreakDistance = 48;
		/** How big the tether's knot is to hit. */
		public double tetherKnotSize = 1.8;
		public Rotation whileHaloOut = out();
		public Rotation afterHalo = after();

		static Rotation out() {
			return new Rotation(6, 5.5, 7.5, new Volley(16, 0, 0.45, 10), new Count(2, 1, 12), new Count(1, 1, 3), 5, "volley", "rotRain");
		}

		static Rotation after() {
			return new Rotation(4, 3.5, 5, new Volley(28, 0, 0.4, 11), new Count(3, 1, 12), new Count(0, 1, 3), 6, "volley", "cometFall", "twinBeams",
					"rotRain");
		}

		void clamp() {
			haloHealthPct = in(haloHealthPct, 0.1, 1000, 25);
			tagRange = in(tagRange, 3, 400, 16);
			haloHeightSwing = in(haloHeightSwing, 0, 60, 10);
			haloHeight = in(haloHeight, haloHeightSwing + 6, 200, 30);
			anchoredSpeedPct = in(anchoredSpeedPct, 0, 100, 4);
			flyOutSpeed = in(flyOutSpeed, 2, 120, 28);
			flareMinSeconds = in(flareMinSeconds, 2, 3600, 8);
			flareMaxSeconds = in(flareMaxSeconds, flareMinSeconds, 3600, 14);
			burstSeconds = in(burstSeconds, 0, 60, 1);
			releaseBurstSeconds = in(releaseBurstSeconds, 0, 60, 2);
			turnMinSeconds = in(turnMinSeconds, 1, 3600, 7);
			turnMaxSeconds = in(turnMaxSeconds, turnMinSeconds, 3600, 17);
			brokenDamageMult = in(brokenDamageMult, 1, 100, 1);
			tetherKnotSize = in(tetherKnotSize, 0.5, 8, 1.8);
			haloPatienceSeconds = in(haloPatienceSeconds, 10, 3600, 90);
			brokenStaggerSeconds = in(brokenStaggerSeconds, 0.5, 600, 3);
			bodyRange = in(bodyRange, 8, 400, 60);
			cherubFirstSeconds = in(cherubFirstSeconds, 0, 3600, 10);
			cherubEverySeconds = in(cherubEverySeconds, 2, 3600, 18);
			cherubsAtOnce = in(cherubsAtOnce, 0, 16);
			if (cherubCap == null) {
				cherubCap = new Count(1, 1, 16);
			}
			cherubCap.clamp(32);
			tetherFirstSeconds = in(tetherFirstSeconds, 0, 3600, 8);
			tetherEveryMinSeconds = in(tetherEveryMinSeconds, 1, 3600, 12);
			tetherEveryMaxSeconds = in(tetherEveryMaxSeconds, tetherEveryMinSeconds, 3600, 16);
			tetherSeconds = in(tetherSeconds, 1, 600, 8);
			tetherKnotHits = in(tetherKnotHits, 1, 100);
			tetherDamagePct = pct(tetherDamagePct, 4);
			tetherRange = in(tetherRange, 4, 400, 40);
			tetherBreakDistance = in(tetherBreakDistance, tetherRange, 800, 48);
			whileHaloOut = rotation(whileHaloOut, out());
			afterHalo = rotation(afterHalo, after());
		}
	}

	/** Phase 6, "Wheel of Heaven" (how often it spins is phase6SpinInterval). */
	public static final class Phase6 {
		public boolean enabled = true;
		/** What the wheel starts a spin on. A result at 0 is off the wheel: it never starts there and can't be nudged there. */
		public Chances chances = new Chances();
		/** After this many Busts in a row a spin can't start on Bust. 0: no such mercy. */
		public int bustPityAfter = 2;
		/** How far over the boss's middle the pointer hangs, and how big it is to hit. */
		public double pointerHeight = 10.5;
		public double pointerSize = 2.2;
		public double firstSpinSeconds = 5;
		public double spinSeconds = 4;
		/** How long what the wheel lands on lasts (a Bust lasts bustSeconds: it's over when the Mini-Nova is). */
		public double outcomeSeconds = 15;
		public double bustSeconds = 5;
		/** One player can move the pointer once in this long. */
		public double nudgeSeconds = 0.4;
		public double jackpotDamageMult = 2;
		/** Jackpot: an experience orb this often, and a bone particle this often (0: none). */
		public double jackpotXpSeconds = 0.4;
		public double jackpotBoneSeconds = 7;
		/** Rot Tide: what a second in the water takes, and the bubbles where it doesn't reach. */
		public double rotTideDamagePct = 5;
		public Count rotTideBubbles = new Count(4, 1, 24);
		public double rotTideBubbleRadius = 4;
		/** Low Heaven: how much of your weight is left. */
		public double lowHeavenGravityPct = 35;
		/** Grace: the level of Regeneration everyone gets. */
		public int graceRegenLevel = 2;
		/** Mirror: how far from the middle each of them is, how many copies there are, and the ring of Void skulls a copy bursts into when it's hit. */
		public double mirrorDistance = 14;
		public int mirrorCopies = 2;
		public int mirrorPopSkulls = 6;
		public double mirrorPopSpeed = 8;
		public double mirrorPopLifeSeconds = 6;
		public Rotation attacks = defaults();

		static Rotation defaults() {
			return new Rotation(7, 7.5, 10, new Volley(26, 0, 0.35, 11), new Count(2, 1, 12), new Count(1, 1, 3), 5, "volley", "haloSlash", "rotRain");
		}

		void clamp() {
			if (chances == null) {
				chances = new Chances();
			}
			chances.clamp();
			bustPityAfter = in(bustPityAfter, 0, 100);
			pointerHeight = in(pointerHeight, 2, 60, 10.5);
			pointerSize = in(pointerSize, 0.5, 12, 2.2);
			jackpotXpSeconds = in(jackpotXpSeconds, 0, 600, 0.4);
			jackpotBoneSeconds = in(jackpotBoneSeconds, 0, 600, 7);
			mirrorCopies = in(mirrorCopies, 1, 11);
			mirrorPopSkulls = in(mirrorPopSkulls, 0, 64);
			mirrorPopSpeed = in(mirrorPopSpeed, 1, 60, 8);
			mirrorPopLifeSeconds = in(mirrorPopLifeSeconds, 1, 60, 6);
			firstSpinSeconds = in(firstSpinSeconds, 0, 3600, 5);
			spinSeconds = in(spinSeconds, 1, 60, 4);
			outcomeSeconds = in(outcomeSeconds, 1, 600, 15);
			bustSeconds = in(bustSeconds, 1, 600, 5);
			nudgeSeconds = in(nudgeSeconds, 0.05, 10, 0.4);
			jackpotDamageMult = in(jackpotDamageMult, 1, 100, 2);
			rotTideDamagePct = pct(rotTideDamagePct, 5);
			if (rotTideBubbles == null) {
				rotTideBubbles = new Count(4, 1, 24);
			}
			rotTideBubbles.clamp(48);
			rotTideBubbleRadius = in(rotTideBubbleRadius, 1, 32, 4);
			lowHeavenGravityPct = in(lowHeavenGravityPct, 5, 100, 35);
			graceRegenLevel = in(graceRegenLevel, 1, 10);
			mirrorDistance = in(mirrorDistance, 6, 64, 14);
			attacks = rotation(attacks, defaults());
		}
	}

	/** Phase 7, "Singularity" (the Veil's own numbers are the veil... settings above). */
	public static final class Phase7 {
		/** Last Light: how long it can't be hurt, and how much more damage it takes when its guard is down afterwards. */
		public double lastLightSeconds = 15;
		public double guardDownDamageMult = 3;
		/** With its guard down it sinks to this high over the sea. */
		public double guardDownHeight = 4;
		/** Becoming the Singularity: how long it takes, and how far up toward the black hole it flies meanwhile. */
		public double transitionSeconds = 6;
		public double transitionRise = 55;
		public Rotation attacks = defaults();
		/** What it throws during Last Light: every move of the list once, spread over the time. (Its three timing numbers aren't used.) */
		public Rotation lastLight = last();

		static Rotation defaults() {
			return new Rotation(3, 2.5, 3.75, new Volley(42, 11, 0.3, 12), new Count(2, 1, 12), new Count(1, 1, 3), 4, "accretionSpiral", "haloGuillotine",
					"starfall", "volley");
		}

		static Rotation last() {
			return new Rotation(1, 2.2, 2.2, new Volley(20, 0, 0.4, 10), new Count(2, 1, 12), new Count(1, 1, 3), 4, "volley", "haloSlash", "rotRain",
					"cometFall", "twinBeams", "accretionSpiral");
		}

		void clamp() {
			lastLightSeconds = in(lastLightSeconds, 1, 600, 15);
			guardDownDamageMult = in(guardDownDamageMult, 1, 100, 3);
			guardDownHeight = in(guardDownHeight, 1, 60, 4);
			transitionSeconds = in(transitionSeconds, 1, 120, 6);
			transitionRise = in(transitionRise, 0, 150, 55);
			attacks = rotation(attacks, defaults());
			lastLight = rotation(lastLight, last());
		}
	}

	// ------------------------------------------------------------------ reading and writing

	/** Seconds as game ticks, at least one. */
	public static int ticks(double seconds) {
		return Math.max(1, (int) Math.round(seconds * 20));
	}

	public static MetaConfig load(Path path) {
		MetaConfig config = null;
		if (Files.exists(path)) {
			try {
				JsonElement read = JsonParser.parseString(Files.readString(path));
				if (read != null && read.isJsonObject()) {
					config = from(read.getAsJsonObject());
				}
			} catch (Exception e) {
				// don't write a new file over somebody's work because of one slip in it
				Path bad = path.resolveSibling(path.getFileName() + ".bad");
				try {
					Files.copy(path, bad, StandardCopyOption.REPLACE_EXISTING);
					Metacelestial.LOG.warn("config/metacelestial.json could not be read ({}). It was kept as {} and a new one made with the defaults", e.toString(),
							bad.getFileName());
				} catch (IOException io) {
					Metacelestial.LOG.warn("config/metacelestial.json could not be read, using defaults: {}", e.toString());
				}
			}
		}
		if (config == null) {
			config = new MetaConfig();
			config.clamp();
		}
		config.save(path);
		return config;
	}

	/** Settings out of a file's (or a server's) JSON: its values over a whole set of defaults, each kept inside its limits. */
	private static MetaConfig from(JsonObject file) {
		// the file's values go over a whole set of defaults, so a key it doesn't have (at any depth) has its default
		JsonObject all = GSON.toJsonTree(new MetaConfig()).getAsJsonObject();
		migrate(file);
		merge(all, file, "");
		MetaConfig merged = GSON.fromJson(all, MetaConfig.class);
		if (merged == null) {
			merged = new MetaConfig();
		}
		merged.clamp();
		return merged;
	}

	/** All of it as one line of JSON: what a server sends the players who join it. */
	public String json() {
		return COMPACT.toJson(this);
	}

	/** What json() made, read back. Null if it can't be. */
	public static MetaConfig parse(String json) {
		try {
			JsonElement read = JsonParser.parseString(json);
			return read != null && read.isJsonObject() ? from(read.getAsJsonObject()) : null;
		} catch (Exception e) {
			Metacelestial.LOG.warn("The server's settings could not be read: {}", e.toString());
			return null;
		}
	}

	/** The name of every setting, the ones inside a block with dots ("phase6.chances.bust"). */
	public List<String> keys() {
		List<String> out = new ArrayList<>();
		keys(GSON.toJsonTree(this).getAsJsonObject(), "", out);
		return out;
	}

	private static void keys(JsonObject o, String prefix, List<String> out) {
		for (Map.Entry<String, JsonElement> e : o.entrySet()) {
			if (e.getValue().isJsonObject()) {
				keys(e.getValue().getAsJsonObject(), prefix + e.getKey() + ".", out);
			} else if (!e.getKey().equals("configVersion")) {
				out.add(prefix + e.getKey());
			}
		}
	}

	/** One setting (or a whole block) as JSON text; null if there's nothing of that name. */
	public String get(String key) {
		JsonElement at = GSON.toJsonTree(this);
		for (String part : key.split("\\.")) {
			if (at == null || !at.isJsonObject()) {
				return null;
			}
			at = at.getAsJsonObject().get(part);
		}
		return at == null ? null : COMPACT.toJson(at);
	}

	/**
	 * These settings with one of them changed (kept inside its limits, like a value in the file). `value` is JSON: a
	 * number, true or false, or a list in square brackets. Throws IllegalArgumentException, with what to tell the person,
	 * when there's no setting of that name or the value is the wrong kind.
	 */
	public MetaConfig with(String key, String value) {
		JsonObject all = GSON.toJsonTree(this).getAsJsonObject();
		String[] parts = key.split("\\.");
		JsonObject parent = all;
		for (int i = 0; i < parts.length - 1; i++) {
			JsonElement next = parent.get(parts[i]);
			if (next == null || !next.isJsonObject()) {
				throw new IllegalArgumentException("There's no setting called " + key);
			}
			parent = next.getAsJsonObject();
		}
		String last = parts[parts.length - 1];
		JsonElement have = parent.get(last);
		if (have == null || key.equals("configVersion")) {
			throw new IllegalArgumentException("There's no setting called " + key);
		}
		if (have.isJsonObject()) {
			throw new IllegalArgumentException(key + " is a block of settings: set one of them, like " + key + "." + have.getAsJsonObject().keySet().iterator().next());
		}
		JsonElement want;
		try {
			want = JsonParser.parseString(value.trim());
		} catch (Exception e) {
			throw new IllegalArgumentException("That isn't a value I can read: " + value);
		}
		String kind = have.isJsonArray() ? "a list in square brackets, like " + COMPACT.toJson(have)
				: have.getAsJsonPrimitive().isBoolean() ? "true or false" : have.getAsJsonPrimitive().isNumber() ? "a number" : "text in quotes";
		if (have.isJsonArray() != want.isJsonArray() || (have.isJsonPrimitive() && (!want.isJsonPrimitive() || !sameKind(have, want)))) {
			throw new IllegalArgumentException(key + " wants " + kind);
		}
		parent.add(last, want);
		// by the same road as a file: over the defaults, wrong kinds left out, every number inside its limits
		return from(all);
	}

	/**
	 * A file from before a default changed: where it still holds the old default, it takes the new one (a number somebody
	 * chose is left alone).
	 */
	private static void migrate(JsonObject file) {
		int version = number(file.get("configVersion")) ? file.get("configVersion").getAsInt() : 1;
		if (version < 2) {
			// 0.2.5: 7000 health, and a Dying Star's sword is felt through diamond armour
			renew(file, "bossBaseHealth", 5000);
			renew(file, "dyingStarDamage", 2);
		}
		file.addProperty("configVersion", VERSION);
	}

	private static void renew(JsonObject file, String key, double oldDefault) {
		JsonElement e = file.get(key);
		if (number(e) && Math.abs(e.getAsDouble() - oldDefault) < 1e-9) {
			file.remove(key);
		}
	}

	private static boolean number(JsonElement e) {
		return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber();
	}

	/** Put `from`'s values into `into`, for the keys `into` has and where the kind of value is the same. `path` is where we are, for the log. */
	private static void merge(JsonObject into, JsonObject from, String path) {
		for (Map.Entry<String, JsonElement> e : from.entrySet()) {
			JsonElement have = into.get(e.getKey()), want = e.getValue();
			if (have == null || want == null || want.isJsonNull()) {
				continue;
			}
			String name = path + e.getKey();
			if (have.isJsonObject() && want.isJsonObject()) {
				merge(have.getAsJsonObject(), want.getAsJsonObject(), name + ".");
			} else if (have.isJsonArray() && want.isJsonArray()) {
				into.add(e.getKey(), list(have.getAsJsonArray(), want.getAsJsonArray(), name));
			} else if (have.isJsonPrimitive() && want.isJsonPrimitive() && sameKind(have, want)) {
				into.add(e.getKey(), want);
			}
		}
	}

	/** Are these two pieces of JSON text the same value? (9000 and 9000.0 are.) */
	public static boolean same(String a, String b) {
		try {
			return same(JsonParser.parseString(a), JsonParser.parseString(b));
		} catch (Exception e) {
			return false;
		}
	}

	private static boolean same(JsonElement a, JsonElement b) {
		if (a.isJsonArray() && b.isJsonArray()) {
			JsonArray x = a.getAsJsonArray(), y = b.getAsJsonArray();
			if (x.size() != y.size()) {
				return false;
			}
			for (int i = 0; i < x.size(); i++) {
				if (!same(x.get(i), y.get(i))) {
					return false;
				}
			}
			return true;
		}
		if (a.isJsonPrimitive() && b.isJsonPrimitive() && a.getAsJsonPrimitive().isNumber() && b.getAsJsonPrimitive().isNumber()) {
			return Math.abs(a.getAsDouble() - b.getAsDouble()) < 1e-9;
		}
		if (a.isJsonObject() && b.isJsonObject()) {
			JsonObject x = a.getAsJsonObject(), y = b.getAsJsonObject();
			// what was asked may leave keys out: they have their defaults
			for (Map.Entry<String, JsonElement> e : y.entrySet()) {
				if (!x.has(e.getKey()) || !same(x.get(e.getKey()), e.getValue())) {
					return false;
				}
			}
			return true;
		}
		return a.equals(b);
	}

	/** Two plain values of the same kind: both numbers, both true-or-false, or both text. */
	private static boolean sameKind(JsonElement have, JsonElement want) {
		if (!have.isJsonPrimitive() || !want.isJsonPrimitive()) {
			return false;
		}
		JsonPrimitive a = have.getAsJsonPrimitive(), b = want.getAsJsonPrimitive();
		return a.isNumber() == b.isNumber() && a.isBoolean() == b.isBoolean();
	}

	/**
	 * A list out of the file, with whatever doesn't belong in it left out: the entries have to be the kind the default
	 * list's are (rewards.items, which is empty by default, takes blocks, each over a whole default one).
	 */
	private static JsonArray list(JsonArray have, JsonArray want, String name) {
		JsonArray out = new JsonArray();
		JsonElement like = have.isEmpty() ? null : have.get(0);
		for (JsonElement e : want) {
			if (e == null || e.isJsonNull()) {
				continue;
			}
			if (like == null) {
				if (e.isJsonObject()) {
					JsonObject one = GSON.toJsonTree(new Drop()).getAsJsonObject();
					merge(one, e.getAsJsonObject(), name + "[].");
					out.add(one);
					continue;
				}
			} else if (sameKind(like, e)) {
				out.add(e);
				continue;
			}
			Metacelestial.LOG.warn("config/metacelestial.json: {} has an entry of the wrong kind ({}), left out", name, e);
		}
		return out;
	}

	private static double in(double v, double min, double max, double fallback) {
		return Double.isNaN(v) ? fallback : Math.max(min, Math.min(max, v));
	}

	private static int in(int v, int min, int max) {
		return Math.max(min, Math.min(max, v));
	}

	/** A share of someone's maximum health, as a percent. */
	private static double pct(double v, double fallback) {
		return in(v, 0, 1000, fallback);
	}

	private static Rotation rotation(Rotation r, Rotation fallback) {
		if (r == null) {
			r = fallback;
		}
		r.clamp(fallback);
		return r;
	}

	public void clamp() {
		configVersion = VERSION;
		bossBaseHealth = in(bossBaseHealth, 20, 10_000_000, 7000);
		bossPartyScaling = in(bossPartyScaling, 0, 10, 0.8);
		bossArmor = in(bossArmor, 0, 30, 4);
		bossLeashRadius = in(bossLeashRadius, 32, 1000, 128);
		bossLeashSeconds = in(bossLeashSeconds, 2, 600);
		damageScale = in(damageScale, 0, 100, 1);
		damageFloor = in(damageFloor, 0, 1000, 4);
		bossScale = in(bossScale, 0.25, 4, 1);
		bossDamageTakenMult = in(bossDamageTakenMult, 0, 100, 1);
		bossHitCapPct = in(bossHitCapPct, 0, 100, 0);
		bossHoverHeight = in(bossHoverHeight, 3, 60, 9);
		bossFollowDistance = in(bossFollowDistance, 4, 100, 16);
		bossFollowSpeed = in(bossFollowSpeed, 0.5, 60, 6);
		bossFollowHeightMax = in(bossFollowHeightMax, bossHoverHeight, 150, 40);
		bossFocusMinSeconds = in(bossFocusMinSeconds, 1, 3600, 8);
		bossFocusMaxSeconds = in(bossFocusMaxSeconds, bossFocusMinSeconds, 3600, 14);
		bossStaggerHeight = in(bossStaggerHeight, 1, 60, 3.5);
		bossEntranceSeconds = in(bossEntranceSeconds, 1, 120, 10);
		bossEntranceDistance = in(bossEntranceDistance, 10, 300, 118);
		bossDeathSeconds = in(bossDeathSeconds, 3, 120, 8);
		fightStartDistance = in(fightStartDistance, 8, 200, 40);
		arrivalDistance = in(arrivalDistance, 8, 200, 64);
		// each phase begins at or under the one before it
		phase2HealthPct = in(phase2HealthPct, 6, 99, 85);
		phase4HealthPct = in(phase4HealthPct, 5, phase2HealthPct, 65);
		phase5HealthPct = in(phase5HealthPct, 4, phase4HealthPct, 50);
		phase6HealthPct = in(phase6HealthPct, 3, phase5HealthPct, 35);
		phase7HealthPct = in(phase7HealthPct, 2, phase6HealthPct, 20);
		lastLightHealthPct = in(lastLightHealthPct, 0.1, phase7HealthPct, 5);
		phase2StaggerFloorPct = in(phase2StaggerFloorPct, phase4HealthPct, phase2HealthPct, 75);
		boneParticleDropChance = in(boneParticleDropChance, 0, 1, 0.4);
		boneParticleLifetimeSeconds = in(boneParticleLifetimeSeconds, 3, 600);
		boneParticleDriftSpeed = in(boneParticleDriftSpeed, 0, 5, 0.4);
		nucleoagglomerateRadius = in(nucleoagglomerateRadius, 1, 64, 14);
		nucleoagglomerateSeconds = in(nucleoagglomerateSeconds, 1, 600);
		anomalyRadius = in(anomalyRadius, 1, 64, 5);
		anomalySeconds = in(anomalySeconds, 1, 600);
		boneParticlePullRadius = in(boneParticlePullRadius, 0, 32, 3);
		boneParticlePullSpeed = in(boneParticlePullSpeed, 0, 20, 2.4);
		boneParticlePickupSeconds = in(boneParticlePickupSeconds, 0, 30, 0.4);
		nucleoagglomerateStarveSeconds = in(nucleoagglomerateStarveSeconds, 1, 600, 10);
		anomalyCooldownSeconds = in(anomalyCooldownSeconds, 0, 600, 0.5);
		fieldAimAssistDegrees = in(fieldAimAssistDegrees, 0, 180, 25);
		fieldAimAssistPull = in(fieldAimAssistPull, 0, 1, 0.4);
		veilRadius = in(veilRadius, 2, 64, 8);
		veilRangedDistance = in(veilRangedDistance, 0, 64, 5);
		veilOverloadPct = in(veilOverloadPct, 1, 100, 25);
		veilBankDecayPerSecond = in(veilBankDecayPerSecond, 0, 1, 0.1);
		veilDownSeconds = in(veilDownSeconds, 0.5, 600, 8);
		veilOverloadStaggerSeconds = in(veilOverloadStaggerSeconds, 0.5, 600, 4);
		geyserCount = in(geyserCount, 0, 16);
		geyserLaunchHeight = in(geyserLaunchHeight, 5, 120, 40);
		geyserCooldownSeconds = in(geyserCooldownSeconds, 0, 120);
		geyserRadius = in(geyserRadius, 1, 16, 2.5);
		geyserColumnHeight = in(geyserColumnHeight, 2, 64, 9);
		geyserDistanceMin = in(geyserDistanceMin, 4, 400, 40);
		geyserDistanceMax = in(geyserDistanceMax, geyserDistanceMin, 400, 120);
		novaMeterSeconds = in(novaMeterSeconds, 10, 3600);
		novaChargeSeconds = in(novaChargeSeconds, 2, 30);
		novaRadius = in(novaRadius, 16, 1000, 200);
		novaStaggerThresholdPct = in(novaStaggerThresholdPct, 0.1, 100, 8);
		novaDamagePct = pct(novaDamagePct, 120);
		novaUnderwaterPct = in(novaUnderwaterPct, 0, 100, 10);
		novaRise = in(novaRise, 0, 60, 15);
		novaPerPhase = in(novaPerPhase, 0, 20);
		novaPerPhase7 = in(novaPerPhase7, 0, 20);
		novaPhaseQuietSeconds = in(novaPhaseQuietSeconds, 0, 3600, 20);
		novaRestSeconds = in(novaRestSeconds, 0, 3600, 10);
		novaMeterPerDamage = in(novaMeterPerDamage, 0, 100, 1.5);
		novaBrokenStaggerSeconds = in(novaBrokenStaggerSeconds, 0.5, 600, 4);
		novaBrokenDamageMult = in(novaBrokenDamageMult, 1, 100, 1.5);
		novaScorchPatches = in(novaScorchPatches, 0, 16);
		novaScorchSeconds = in(novaScorchSeconds, 1, 120, 5);
		novaScorchDamagePct = pct(novaScorchDamagePct, 3);
		miniNovaDamagePct = pct(miniNovaDamagePct, 60);
		miniNovaRadius = in(miniNovaRadius, 8, 1000, 80);
		miniNovaChargeSeconds = in(miniNovaChargeSeconds, 1, 30, 3);
		miniNovaStaggerThresholdPct = in(miniNovaStaggerThresholdPct, 0.1, 100, 4);
		miniNovaRise = in(miniNovaRise, 0, 60, 8);
		collapseTickSeconds = in(collapseTickSeconds, 0.25, 60, 2.5);
		collapseSharePct = in(collapseSharePct, 0, 50, 5);
		collapseMinHealth = in(collapseMinHealth, 1, 1000, 6);
		mechanicPatienceSeconds = in(mechanicPatienceSeconds, 10, 3600);
		collapsePunishSeconds = in(collapsePunishSeconds, 1, 600);
		dyingStarsEverySeconds = in(dyingStarsEverySeconds, 5, 3600);
		dyingStarsFirstSeconds = in(dyingStarsFirstSeconds, 1, 3600, 20);
		dyingStarsBase = in(dyingStarsBase, 0, 32);
		dyingStarsPerPlayer = in(dyingStarsPerPlayer, 0, 16);
		dyingStarsCap = in(dyingStarsCap, 0, 64);
		dyingStarsCapPerPlayer = in(dyingStarsCapPerPlayer, 0, 32);
		dyingStarSpawnMinDistance = in(dyingStarSpawnMinDistance, 2, 100, 13);
		dyingStarSpawnMaxDistance = in(dyingStarSpawnMaxDistance, dyingStarSpawnMinDistance, 100, 20);
		dyingStarWarnSeconds = in(dyingStarWarnSeconds, 0.05, 30, 1);
		dyingStarReach = in(dyingStarReach, 1, 8, 2.1);
		dyingStarSwingSeconds = in(dyingStarSwingSeconds, 0.1, 30, 0.9);
		dyingStarLostMinSeconds = in(dyingStarLostMinSeconds, 0, 600, 2.5);
		dyingStarLostMaxSeconds = in(dyingStarLostMaxSeconds, dyingStarLostMinSeconds, 600, 4.5);
		dyingStarSightRange = in(dyingStarSightRange, 8, 400, 160);
		dyingStarXp = in(dyingStarXp, 0, 10000);
		dyingStarDamage = in(dyingStarDamage, 0, 1000, 8);
		dyingStarHitSeconds = in(dyingStarHitSeconds, 0.25, 60, 1);
		dyingStarHealth = in(dyingStarHealth, 1, 100_000, 20);
		dyingStarSpeed = in(dyingStarSpeed, 0.05, 2, 0.42);
		phase2NodeSpeed = in(phase2NodeSpeed, 2, 200, 18);
		phase3EyeHits = in(phase3EyeHits, 1, 500);
		phase3EyeHitsPerPlayer = in(phase3EyeHitsPerPlayer, 0, 100);
		phase3EyeSeconds = in(phase3EyeSeconds, 1, 120, 6);
		phase3EyeSoloSeconds = in(phase3EyeSoloSeconds, 1, 120, 8);
		phase3EyeCollapseSeconds = in(phase3EyeCollapseSeconds, 1, 600);
		phase5HaloOrbitMin = in(phase5HaloOrbitMin, 16, 400, 80);
		phase5HaloOrbitMax = in(phase5HaloOrbitMax, phase5HaloOrbitMin, 400, 130);
		phase5HaloSpeed = in(phase5HaloSpeed, 1, 60, 10);
		phase5HaloBurstSpeed = in(phase5HaloBurstSpeed, phase5HaloSpeed, 60, 16);
		phase5AnchorSeconds = in(phase5AnchorSeconds, 1, 120);
		phase5AnchorSoloSeconds = in(phase5AnchorSoloSeconds, 1, 120);
		phase6SpinInterval = in(phase6SpinInterval, 8, 600);
		reviveWindowSeconds = in(reviveWindowSeconds, 3, 600);
		reviveHealthPct = in(reviveHealthPct, 1, 100, 40);
		reviveShieldSeconds = in(reviveShieldSeconds, 0, 60, 2);
		revivesPerPhase = in(revivesPerPhase, 0, 1000);
		revivesSolo = in(revivesSolo, 0, 1000);
		reviveSoloSeconds = in(reviveSoloSeconds, 0.5, 600, 5);
		reviveTouchRange = in(reviveTouchRange, 0.5, 16, 1.6);
		reviveGraceMult = in(reviveGraceMult, 1, 20, 2);
		ritualEggReach = in(ritualEggReach, 1, 16);
		portalIdleSeconds = in(portalIdleSeconds, 10, 36000);
		portalCooldownSeconds = in(portalCooldownSeconds, 1, 600, 5);
		exitPortalEmptySeconds = in(exitPortalEmptySeconds, 5, 36000);
		wipeSeconds = in(wipeSeconds, 5, 3600);
		if (rewards == null) {
			rewards = new Rewards();
		}
		rewards.clamp();

		MetaConfig d = null;
		if (skulls == null || volley == null || latticeWall == null || accretionSpiral == null || fieldHunter == null || haloSlash == null
				|| haloGuillotine == null || eventHorizon == null || collapseWave == null || rotRain == null || twinBeams == null || gravityWells == null
				|| waterPillars == null || comets == null || starfall == null || cherubs == null || moths == null || phase1 == null || phase2 == null
				|| phase3 == null || phase4 == null || phase5 == null || phase6 == null || phase7 == null) {
			d = new MetaConfig();
		}
		skulls = skulls != null ? skulls : d.skulls;
		volley = volley != null ? volley : d.volley;
		latticeWall = latticeWall != null ? latticeWall : d.latticeWall;
		accretionSpiral = accretionSpiral != null ? accretionSpiral : d.accretionSpiral;
		fieldHunter = fieldHunter != null ? fieldHunter : d.fieldHunter;
		haloSlash = haloSlash != null ? haloSlash : d.haloSlash;
		haloGuillotine = haloGuillotine != null ? haloGuillotine : d.haloGuillotine;
		eventHorizon = eventHorizon != null ? eventHorizon : d.eventHorizon;
		collapseWave = collapseWave != null ? collapseWave : d.collapseWave;
		rotRain = rotRain != null ? rotRain : d.rotRain;
		twinBeams = twinBeams != null ? twinBeams : d.twinBeams;
		gravityWells = gravityWells != null ? gravityWells : d.gravityWells;
		waterPillars = waterPillars != null ? waterPillars : d.waterPillars;
		comets = comets != null ? comets : d.comets;
		starfall = starfall != null ? starfall : d.starfall;
		cherubs = cherubs != null ? cherubs : d.cherubs;
		moths = moths != null ? moths : d.moths;
		phase1 = phase1 != null ? phase1 : d.phase1;
		phase2 = phase2 != null ? phase2 : d.phase2;
		phase3 = phase3 != null ? phase3 : d.phase3;
		phase4 = phase4 != null ? phase4 : d.phase4;
		phase5 = phase5 != null ? phase5 : d.phase5;
		phase6 = phase6 != null ? phase6 : d.phase6;
		phase7 = phase7 != null ? phase7 : d.phase7;
		skulls.clamp();
		volley.clamp();
		latticeWall.clamp();
		accretionSpiral.clamp();
		fieldHunter.clamp();
		haloSlash.clamp();
		haloGuillotine.clamp();
		eventHorizon.clamp();
		collapseWave.clamp();
		rotRain.clamp();
		twinBeams.clamp();
		gravityWells.clamp();
		waterPillars.clamp();
		comets.clamp();
		starfall.clamp();
		cherubs.clamp();
		moths.clamp();
		phase1.clamp();
		phase2.clamp();
		phase3.clamp();
		phase4.clamp();
		phase5.clamp();
		phase6.clamp();
		phase7.clamp();
	}

	/** Does the fight have phase `number`? (The seventh always.) */
	public boolean phaseOn(int number) {
		return switch (number) {
			case 1 -> phase1.enabled;
			case 2 -> phase2.enabled;
			case 3 -> phase3.enabled;
			case 4 -> phase4.enabled;
			case 5 -> phase5.enabled;
			case 6 -> phase6.enabled;
			default -> true;
		};
	}

	/** The first phase the fight has, from `number` on. */
	public int phaseFrom(int number) {
		int n = Math.max(1, number);
		while (n < 7 && !phaseOn(n)) {
			n++;
		}
		return Math.min(7, n);
	}

	/** Where phase `number` (1 to 7) begins, as a share of the boss's health. */
	public double phaseStart(int number) {
		return switch (number) {
			case 2, 3 -> phase2HealthPct / 100;
			case 4 -> phase4HealthPct / 100;
			case 5 -> phase5HealthPct / 100;
			case 6 -> phase6HealthPct / 100;
			case 7 -> phase7HealthPct / 100;
			default -> 1.0;
		};
	}

	public void save(Path path) {
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(this));
		} catch (IOException e) {
			Metacelestial.LOG.error("Could not save config/metacelestial.json", e);
		}
	}
}
