package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.MetaConfig;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import moonahmc.metacelestial.world.ArenaState;
import moonahmc.metacelestial.world.SingularityPortal;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The fight itself. There's one at a time, in the arena, and this object runs it from the server tick: who is in it,
 * the boss's health, which of the seven phases it's in, the Nova, and winning or losing.
 * <p>
 * <b>Health.</b> The boss's real health is `hp` (1 = full, 0 = dead) of `maxHp`, which is
 * bossBaseHealth x (1 + bossPartyScaling x (players - 1)) and is worked out again whenever someone comes or goes; because `hp` is a share,
 * the bar never jumps. The entity's own health is only a mirror of it.
 * <p>
 * <b>Gates.</b> Each phase has a floor that `hp` can't go below until the phase's mechanic is done, so a build that
 * does absurd damage finishes phases fast but can't skip them.
 * <p>
 * <b>Not saved.</b> The boss and everything round it are made again from ArenaState (phase, health, place) after a
 * restart; the phase starts over.
 */
public final class Fight {
	private static Fight current;
	private static int idleTicks;
	/** Keeps the chunks round the boss (and the Halo) ticking when every player is far away. */
	private static final TicketType<ChunkPos> TICKET = TicketType.create("metacelestial_fight", Comparator.comparingLong(ChunkPos::toLong), 60);
	private static final String PLAYER_TAG = "metacelestial_fight";

	public final ServerLevel level;
	public final ArenaState state;
	public final RandomSource random;
	public MetaWither boss;
	public int phase = 1;
	Phase logic;
	/** 0..1 */
	public double hp = 1;
	public double maxHp;
	/** Players the fight is scaled for: everyone alive in the arena plus the Fallen Stars. */
	public int n = 1;
	/** The middle of the fight, on the sea: geysers and the Halo's orbit are measured from here. */
	public Vec3 anchor;
	public int ticks, phaseTicks;
	int entering;
	/** How long the entrance and the death take, in ticks: read from the settings when each begins. */
	private int entranceFull = 200, deathFull = 160;
	/** A debug switch: nothing moves on. */
	boolean frozen;
	int dying;
	int staggerTicks;
	double staggerMult = 1;
	private int leashTicks, emptyTicks;
	public final Nova nova = new Nova(this);
	private final List<Task> tasks = new ArrayList<>();
	final List<HaloGeyser> geysers = new ArrayList<>();
	final Set<UUID> participants = new HashSet<>();
	/** Who the boss is looking at. */
	ServerPlayer focus;
	private int focusTicks;
	/** 0..1: how much of the sky's black hole the boss has eaten (phase 7). */
	float skyDim;
	private boolean boneSeen, starsSeen;
	/** Ticks until the next pack of Dying Stars. */
	private int starsIn = MetaConfig.ticks(Metacelestial.config.dyingStarsFirstSeconds);
	private Vec3 entranceFrom;

	private record Task(int at, Runnable run) {
	}

	private Fight(ServerLevel level, ArenaState state) {
		this.level = level;
		this.state = state;
		this.random = level.random;
	}

	public static Fight get() {
		return current;
	}

	/** How far over the sea the boss likes to float (bossHoverHeight). */
	public static double hover() {
		return Metacelestial.config.bossHoverHeight;
	}

	/**
	 * The health phase `number` starts at, as a share (the phase...HealthPct settings). A phase that comes after ones
	 * that are switched off starts where the first of those would have: it has their share of the health too.
	 */
	static double ceiling(int number) {
		MetaConfig c = Metacelestial.config;
		int from = Math.max(1, Math.min(7, number));
		while (from > 1 && !c.phaseOn(from - 1)) {
			from--;
		}
		return c.phaseStart(from);
	}

	/** The settings were read again or changed: what a fight that's going took from them when it began is taken again. */
	public static void configChanged() {
		Fight f = current;
		if (f == null || f.boss == null) {
			return;
		}
		attribute(f.boss, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, Metacelestial.config.bossArmor);
		attribute(f.boss, net.minecraft.world.entity.ai.attributes.Attributes.SCALE, Metacelestial.config.bossScale);
		f.maxHp = f.maxFor(f.n); // the health is a share, so the bar stays where it is
	}

	/** Give something this fight summons the number the config has for one of its attributes. */
	static void attribute(net.minecraft.world.entity.LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> which,
			double value) {
		net.minecraft.world.entity.ai.attributes.AttributeInstance a = e.getAttribute(which);
		if (a != null) {
			a.setBaseValue(value);
		}
	}

	// ------------------------------------------------------------------ starting and stopping

	/** Every server tick, for the arena. */
	public static void tick(ServerLevel arena) {
		if (current == null) {
			ArenaState s = ArenaState.get(arena);
			if (!s.active) {
				return;
			}
			if (arena.players().isEmpty()) {
				// a fight was going when the server stopped, and nobody has come back to it
				if (++idleTicks >= Metacelestial.config.wipeSeconds * 20) {
					idleTicks = 0;
					s.active = false;
					s.results.put(s.fightId, ArenaState.LOST);
					s.setDirty();
				}
				return;
			}
			idleTicks = 0;
			current = restore(arena, s);
		}
		if (current.level != arena) {
			current = null;
			return;
		}
		try {
			current.tickFight();
		} catch (RuntimeException e) {
			Metacelestial.LOG.error("The fight broke and was ended", e);
			Fight f = current;
			if (f != null) {
				f.finish(ArenaState.LOST);
			}
		}
	}

	public static void serverStopped() {
		current = null;
		idleTicks = 0;
	}

	/** A new fight round this point on the sea. `entrance` = the boss comes down out of the sky first. */
	public static Fight begin(ServerLevel arena, Vec3 anchor, boolean entrance) {
		ArenaState s = ArenaState.get(arena);
		s.fightId++;
		s.active = true;
		s.phase = 1;
		s.hp = 1;
		s.seconds = 0;
		s.anchorX = anchor.x;
		s.anchorY = Arena.SURFACE;
		s.anchorZ = anchor.z;
		s.results.remove(s.fightId);
		s.setDirty();
		Fight f = new Fight(arena, s);
		f.anchor = new Vec3(anchor.x, Arena.SURFACE, anchor.z);
		f.n = Math.max(1, arena.players().size());
		f.maxHp = f.maxFor(f.n);
		MetaConfig c = Metacelestial.config;
		// the first phase the fight has (any but the seventh can be switched off)
		f.phase = s.phase = c.phaseFrom(1);
		Vec3 rest = f.anchor.add(0, hover(), 0);
		if (entrance) {
			f.entering = f.entranceFull = MetaConfig.ticks(c.bossEntranceSeconds);
			f.entranceFrom = rest.add(Arena.HOLE_DIR.scale(c.bossEntranceDistance));
			f.spawnBoss(f.entranceFrom);
			Net.beam(arena, f.entranceFrom, rest.add(0, -hover(), 0), 5, f.entranceFull + 10, Palette.BONE);
			arena.playSound(null, BlockPos.containing(rest), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 6f, 0.6f);
			Net.banner(arena, "metacelestial.banner.entrance", Palette.BONE, 120);
		} else {
			f.spawnBoss(rest);
		}
		current = f;
		f.logic = Phase.create(f, f.phase);
		if (!entrance) {
			f.startPhase();
		}
		return f;
	}

	private static Fight restore(ServerLevel arena, ArenaState s) {
		Fight f = new Fight(arena, s);
		f.anchor = new Vec3(s.anchorX, Arena.SURFACE, s.anchorZ);
		f.phase = s.phase;
		f.hp = Math.max(0.01, Math.min(ceiling(f.phase), s.hp));
		f.n = Math.max(1, arena.players().size());
		f.maxHp = f.maxFor(f.n);
		f.spawnBoss(new Vec3(s.bossX, Math.max(Arena.SURFACE + 4, s.bossY), s.bossZ));
		current = f;
		f.logic = Phase.create(f, f.phase);
		f.startPhase();
		return f;
	}

	/** Debug and errors: stop whatever is going and forget it. Overworld portals to it close and give the egg back. */
	public static void reset(ServerLevel arena) {
		if (current != null) {
			current.finish(ArenaState.LOST);
		} else {
			ArenaState s = ArenaState.get(arena);
			if (s.active) {
				s.active = false;
				s.results.put(s.fightId, ArenaState.LOST);
				s.setDirty();
			}
			sweep(arena);
		}
	}

	private void spawnBoss(Vec3 at) {
		boss = new MetaWither(Content.WITHER.get(), level);
		attribute(boss, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, Metacelestial.config.bossArmor);
		attribute(boss, net.minecraft.world.entity.ai.attributes.Attributes.SCALE, Metacelestial.config.bossScale);
		boss.setPos(at.x, at.y, at.z);
		keepLoaded(at, 4);
		level.addFreshEntity(boss);
		boss.mirror(hp);
	}

	private double maxFor(int players) {
		return Metacelestial.config.bossBaseHealth * (1 + Metacelestial.config.bossPartyScaling * (players - 1));
	}

	void keepLoaded(Vec3 at, int distance) {
		ChunkPos c = new ChunkPos(BlockPos.containing(at));
		level.getChunkSource().addRegionTicket(TICKET, c, distance, c);
	}

	// ------------------------------------------------------------------ players

	/** Where someone coming into the arena lands. */
	public static Vec3 arrival(ServerLevel arena, ServerPlayer p) {
		Fight f = current;
		if (f != null && f.boss != null && f.entering <= 0) {
			// north of it (arrivalDistance), facing it and the hole
			return new Vec3(f.boss.getX(), Arena.SURFACE, f.boss.getZ() - Metacelestial.config.arrivalDistance);
		}
		return new Vec3(0.5, Arena.SURFACE, 0.5);
	}

	/** Someone came in through a singularity: the fight starts if there isn't one. */
	public static void arrived(ServerLevel arena, ServerPlayer p) {
		if (current == null && !ArenaState.get(arena).active) {
			begin(arena, new Vec3(0.5, Arena.SURFACE, 0.5 + Metacelestial.config.fightStartDistance), true);
		}
	}

	/** Everyone in the arena who can fight (alive, not a spectator; a Fallen Star is a spectator). */
	public List<ServerPlayer> live() {
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			if (p.isAlive() && !p.isSpectator()) {
				out.add(p);
			}
		}
		return out;
	}

	/** Players attacks may pick: the living who aren't in creative mode, or everyone living if that's nobody. */
	public List<ServerPlayer> targets() {
		List<ServerPlayer> all = live(), out = new ArrayList<>();
		for (ServerPlayer p : all) {
			if (!p.isCreative()) {
				out.add(p);
			}
		}
		return out.isEmpty() ? all : out;
	}

	public ServerPlayer randomTarget() {
		List<ServerPlayer> t = targets();
		return t.isEmpty() ? null : t.get(random.nextInt(t.size()));
	}

	public ServerPlayer target() {
		return focus != null && focus.isAlive() && !focus.isSpectator() && focus.level() == level ? focus : randomTarget();
	}

	public boolean solo() {
		return n <= 1;
	}

	/** If this player logs in inside the arena after their fight ended, they're sent home. */
	public static boolean staleParticipant(ServerPlayer p) {
		int tag = p.getPersistentData().getInt(PLAYER_TAG);
		if (tag == 0) {
			return false;
		}
		ArenaState s = ArenaState.get(p.serverLevel());
		if (s.active && s.fightId == tag) {
			return false;
		}
		p.getPersistentData().remove(PLAYER_TAG);
		return true;
	}

	// ------------------------------------------------------------------ the tick

	private void tickFight() {
		ticks++;
		phaseTicks++;
		List<ServerPlayer> live = live();
		for (ServerPlayer p : live) {
			if (participants.add(p.getUUID())) {
				p.getPersistentData().putInt(PLAYER_TAG, state.fightId);
			}
		}
		int stars = FallenStars.count(level);
		int count = live.size() + stars;
		for (ServerPlayer p : live) {
			if (FallenStars.isFallen(p)) {
				count--; // a star whose game mode something else changed is still one player, not two
			}
		}
		count = Math.max(1, count);
		if (count != n) {
			n = count;
			maxHp = maxFor(n); // hp is a share, so the bar stays where it is
		}
		if (boss == null || boss.isRemoved()) {
			Vec3 at = boss != null ? boss.position() : anchor.add(0, hover(), 0);
			spawnBoss(at);
		}
		keepLoaded(boss.position(), 4);
		if (dying > 0) {
			tickDeath();
			return;
		}
		if (live.isEmpty() && stars == 0) {
			if (++emptyTicks >= Metacelestial.config.wipeSeconds * 20) {
				lose();
				return;
			}
		} else {
			emptyTicks = 0;
		}
		if (entering > 0) {
			tickEntrance();
			sync();
			return;
		}
		if (frozen) {
			// /metacelestial freeze: it hangs where it is and does nothing, so it can be looked at. Its clock stops too,
			// so nothing that was due piles up
			ticks--;
			phaseTicks--;
			boss.setDeltaMovement(Vec3.ZERO);
			if (level.getGameTime() % 5 == 0) {
				sync();
			}
			return;
		}
		tickLeash(live);
		runTasks();
		if (staggerTicks > 0 && --staggerTicks == 0) {
			staggerMult = 1;
		}
		pickFocus(live);
		logic.tick();
		if (current != this || dying > 0) {
			return;
		}
		tickStars();
		boss.mood(staggerTicks > 0 ? MetaWither.MOOD_STAGGER : logic.mood());
		nova.tick();
		moveBoss();
		if (ticks % 20 == 0) {
			state.seconds++;
			persist();
		}
		if (ticks % 5 == 0) {
			sync();
		}
	}

	private void tickEntrance() {
		entering--;
		double t = 1 - entering / (double) Math.max(1, entranceFull);
		double ease = 1 - Math.pow(1 - t, 2.2);
		Vec3 rest = anchor.add(0, hover(), 0);
		Vec3 at = entranceFrom.lerp(rest, ease);
		boss.setPos(at.x, at.y, at.z);
		boss.setDeltaMovement(Vec3.ZERO);
		boss.look(new Vec3(0.5, Arena.SURFACE + 1.6, 0.5));
		if (entering % 40 == 0) {
			level.playSound(null, BlockPos.containing(rest), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 4f, 0.5f);
		}
		if (entering == 0) {
			startPhase();
			roar();
		}
	}

	private void tickLeash(List<ServerPlayer> live) {
		if (live.isEmpty()) {
			leashTicks = 0;
			return;
		}
		double r = Metacelestial.config.bossLeashRadius;
		boolean near = false;
		for (ServerPlayer p : live) {
			if (logic.distance(p) <= r) {
				near = true;
				break;
			}
		}
		if (near) {
			leashTicks = 0;
			return;
		}
		if (++leashTicks >= Metacelestial.config.bossLeashSeconds * 20) {
			// nobody came back: it heals to where the phase began and the phase's mechanic starts over
			leashTicks = 0;
			hp = ceiling(phase);
			logic.end();
			logic = Phase.create(this, phase);
			phaseTicks = 0;
			logic.start();
			boss.mirror(hp);
			Net.banner(level, "metacelestial.banner.leash", Palette.BLUSH, 80);
			level.playSound(null, boss.blockPosition(), SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 5f, 0.5f);
		}
	}

	private void pickFocus(List<ServerPlayer> live) {
		if (focus != null && (!focus.isAlive() || focus.isSpectator() || focus.level() != level)) {
			focus = null;
		}
		if (focus == null || --focusTicks <= 0) {
			focus = randomTarget();
			int min = MetaConfig.ticks(Metacelestial.config.bossFocusMinSeconds), max = MetaConfig.ticks(Metacelestial.config.bossFocusMaxSeconds);
			focusTicks = min + random.nextInt(Math.max(1, max - min + 1));
		}
	}

	private void moveBoss() {
		Vec3 want = nova.hold();
		double speed = 0.5;
		if (want == null && staggerTicks > 0) {
			want = new Vec3(boss.getX(), Arena.SURFACE + Metacelestial.config.bossStaggerHeight, boss.getZ()); // it sags toward the water
			speed = 0.12;
		}
		if (want == null) {
			want = logic.hover();
			speed = logic.hoverSpeed();
		}
		if (want == null) {
			want = follow(Metacelestial.config.bossFollowDistance);
			speed = Metacelestial.config.bossFollowSpeed / 20;
		}
		boss.steer(want, speed);
		ServerPlayer t = target();
		if (t != null) {
			boss.look(t.getEyePosition());
		}
	}

	/** A place this far from the player it's watching, floating over the sea. */
	Vec3 follow(double distance) {
		ServerPlayer t = target();
		if (t == null) {
			return boss.position();
		}
		Vec3 away = new Vec3(boss.getX() - t.getX(), 0, boss.getZ() - t.getZ());
		away = away.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : away.normalize();
		double y = Math.max(Arena.SURFACE + hover(), Math.min(t.getY() + 4, Arena.SURFACE + Metacelestial.config.bossFollowHeightMax))
				+ Math.sin(ticks * 0.05) * 1.2;
		return new Vec3(t.getX() + away.x * distance, y, t.getZ() + away.z * distance);
	}

	/** Run this in `delay` ticks (a telegraph, then the hit). */
	public void later(int delay, Runnable run) {
		tasks.add(new Task(ticks + Math.max(1, delay), run));
	}

	/** Run `step` every tick for `ticks` ticks, starting `delay` ticks from now; it's given 0, 1, 2... */
	public void during(int delay, int ticks, java.util.function.IntConsumer step) {
		for (int i = 0; i < ticks; i++) {
			final int n = i;
			later(delay + i, () -> step.accept(n));
		}
	}

	private void runTasks() {
		if (tasks.isEmpty()) {
			return;
		}
		List<Task> due = new ArrayList<>();
		tasks.removeIf(t -> {
			if (t.at <= ticks) {
				due.add(t);
				return true;
			}
			return false;
		});
		for (Task t : due) {
			if (current == this && dying == 0) {
				t.run.run();
			}
		}
	}

	// ------------------------------------------------------------------ phases

	private void startPhase() {
		phaseTicks = 0;
		anchor = new Vec3(boss.getX(), Arena.SURFACE, boss.getZ());
		state.anchorX = anchor.x;
		state.anchorZ = anchor.z;
		FallenStars.newPhase();
		nova.phaseStarted();
		logic.start();
		Net.banner(level, "metacelestial.phase." + phase, Palette.BONE, 100);
		persist();
		sync();
	}

	/** This phase's health is spent: on to the next phase the fight has. */
	void advance() {
		toPhase(Metacelestial.config.phaseFrom(phase + 1), false);
	}

	/** Jump to a phase (the command; also to one that's switched off). */
	public void setPhase(int next) {
		next = Math.max(1, Math.min(7, next));
		toPhase(next, next != phase + 1);
	}

	private void toPhase(int next, boolean jump) {
		logic.end();
		phase = next;
		if (jump || hp > ceiling(phase)) {
			hp = ceiling(phase);
		}
		staggerTicks = 0;
		staggerMult = 1;
		skyDim = 0;
		boss.mood(MetaWither.MOOD_IDLE);
		boss.mirror(hp);
		logic = Phase.create(this, phase);
		startPhase();
		roar();
	}

	void roar() {
		boss.anim("phase", "roar");
		level.playSound(null, boss.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 5f, 1.3f);
		level.playSound(null, boss.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5f, 0.6f);
		Net.burst(level, Net.RIPPLE, new Vec3(boss.getX(), Arena.SURFACE, boss.getZ()), 30, Palette.BLUSH);
	}

	/** The boss can't attack and takes more damage for a while. */
	public void stagger(int forTicks, double mult) {
		staggerTicks = Math.max(staggerTicks, forTicks);
		staggerMult = Math.max(staggerMult, mult);
		boss.mood(MetaWither.MOOD_STAGGER);
		level.playSound(null, boss.blockPosition(), SoundEvents.WITHER_HURT, SoundSource.HOSTILE, 5f, 0.6f);
	}

	public boolean staggered() {
		return staggerTicks > 0;
	}

	/** May the boss start an attack right now? */
	public boolean canAttack() {
		return entering <= 0 && dying == 0 && staggerTicks <= 0 && !nova.charging() && !targets().isEmpty();
	}

	void placeGeysers(boolean ring) {
		for (HaloGeyser g : geysers) {
			g.discard();
		}
		geysers.clear();
		int count = Metacelestial.config.geyserCount;
		double start = random.nextDouble() * Math.PI * 2;
		double mid = (Metacelestial.config.phase5HaloOrbitMin + Metacelestial.config.phase5HaloOrbitMax) / 2;
		for (int i = 0; i < count; i++) {
			double a = start + Math.PI * 2 * i / count + (ring ? 0 : (random.nextDouble() - 0.5) * 0.6);
			// spread from geyserDistanceMin to geyserDistanceMax; under the Halo's orbit in phase 5
			double near = Metacelestial.config.geyserDistanceMin, far = Metacelestial.config.geyserDistanceMax;
			double r = ring ? mid : near + (far - near) * ((i * 5) % count) / (double) Math.max(1, count - 1);
			geysers.add(HaloGeyser.spawn(this, anchor.x + Math.cos(a) * r, anchor.z + Math.sin(a) * r));
		}
	}

	public void targetHit(MetaTarget target, ServerPlayer by, DamageSource source, float amount) {
		if (dying == 0 && entering <= 0) {
			logic.targetHit(target, by, source, amount);
		}
	}

	// ------------------------------------------------------------------ Dying Stars

	/** Every dyingStarsEverySeconds a pack of Dying Stars arrives near someone (never during a Nova or a stagger). */
	private void tickStars() {
		int every = Metacelestial.config.dyingStarsEverySeconds * 20;
		if (every <= 0 || !Metacelestial.config.dyingStarsEnabled || nova.charging() || staggerTicks > 0 || --starsIn > 0) {
			return;
		}
		starsIn = every;
		stars();
	}

	/**
	 * Bring a pack in now: dyingStarsBase + dyingStarsPerPlayer a player, never more than dyingStarsCap +
	 * dyingStarsCapPerPlayer a player at once.
	 */
	public int stars() {
		List<ServerPlayer> targets = targets();
		if (targets.isEmpty()) {
			return 0;
		}
		MetaConfig c = Metacelestial.config;
		int have = level.getEntities(Content.DYING_STAR.get(), Entity::isAlive).size();
		int count = Math.min(c.dyingStarsBase + c.dyingStarsPerPlayer * n, c.dyingStarsCap + c.dyingStarsCapPerPlayer * n - have);
		if (count <= 0) {
			return 0;
		}
		if (!starsSeen) {
			starsSeen = true;
			Net.banner(level, "metacelestial.banner.dying_stars", Palette.BONE, 140);
		}
		sound(SoundEvents.WITHER_SKELETON_AMBIENT, 0.5f);
		for (int i = 0; i < count; i++) {
			ServerPlayer t = targets.get(i % targets.size());
			double a = random.nextDouble() * Math.PI * 2;
			double r = c.dyingStarSpawnMinDistance + random.nextDouble() * (c.dyingStarSpawnMaxDistance - c.dyingStarSpawnMinDistance);
			Vec3 at = new Vec3(t.getX() + Math.cos(a) * r, Arena.SURFACE, t.getZ() + Math.sin(a) * r);
			// a warning on the water (a second, by default), then it's there
			int warn = MetaConfig.ticks(c.dyingStarWarnSeconds);
			later(1 + i * 5, () -> {
				Net.telegraph(level, Net.CIRCLE, at, 1.4, 0, 0, warn, Palette.BONE);
				later(warn, () -> DyingStar.spawn(this, at));
			});
		}
		return count;
	}

	void boneDropped() {
		if (!boneSeen) {
			boneSeen = true;
			Net.banner(level, "metacelestial.banner.bone", Palette.GOLD, 140);
		}
	}

	// ------------------------------------------------------------------ the boss being hit

	/** Before anything else: can this hit land at all? (A shield, the Veil, the entrance.) */
	boolean allowHit(ServerPlayer by, DamageSource source, float amount) {
		if (entering > 0 || dying > 0) {
			return false;
		}
		if (logic.shielded()) {
			if (boss.tickCount % 4 == 0) {
				Vec3 c = boss.center();
				level.playSound(null, boss.blockPosition(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 2f, 0.6f);
				Net.near(level, c, 128, new Net.Burst(Net.RIPPLE, c.x, c.y, c.z, 5f, Palette.ROYAL_ROT));
			}
			return false;
		}
		return logic.allowHit(by, source, amount);
	}

	/** A hit that got through armour and every other mod's say: `amount` comes off the real health. */
	void damaged(float amount) {
		if (dying > 0 || amount <= 0) {
			return;
		}
		MetaConfig c = Metacelestial.config;
		double mult = (staggerTicks > 0 ? staggerMult : 1) * logic.damageMult() * c.bossDamageTakenMult;
		double share = amount * mult / maxHp;
		if (c.bossHitCapPct > 0) {
			share = Math.min(share, c.bossHitCapPct / 100); // no hit takes more than this much of its whole health
		}
		nova.bossDamaged(share);
		double floor = logic.floor();
		hp = Math.max(floor, hp - share);
		if (hp <= floor + 1e-9) {
			logic.floorReached();
		}
	}

	/** Damage that isn't a hit (the Veil imploding): straight off the health, down to the floor. */
	void drain(double share) {
		double floor = logic.floor();
		hp = Math.max(floor, hp - share);
		boss.mirror(hp);
		if (hp <= floor + 1e-9) {
			logic.floorReached();
		}
	}

	static boolean isKill(DamageSource source) {
		return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}

	// ------------------------------------------------------------------ the end

	/** Health reached nothing with the guard down: bossDeathSeconds (8, by default) of dying. */
	void startDeath() {
		if (dying > 0) {
			return;
		}
		dying = 1;
		deathFull = MetaConfig.ticks(Metacelestial.config.bossDeathSeconds);
		hp = 0;
		tasks.clear();
		logic.end();
		nova.cancel();
		sweepAdds(level);
		boss.setDeltaMovement(Vec3.ZERO);
		boss.mood(MetaWither.MOOD_IDLE);
		boss.anim("phase", "death");
		level.playSound(null, boss.blockPosition(), SoundEvents.WITHER_DEATH, SoundSource.HOSTILE, 8f, 0.7f);
		sync();
	}

	private void tickDeath() {
		dying++;
		boss.setDeltaMovement(Vec3.ZERO);
		Vec3 c = boss.center();
		// its three rings go at three, six and nine sixteenths of the way through
		int ring = Math.max(1, deathFull * 3 / 16);
		if (dying == ring || dying == ring * 2 || dying == ring * 3) {
			// the rings go, one after another, into gold shards
			Net.burst(level, Net.SHATTER, c.add(0, 2.5, 0), 6, Palette.GOLD);
			level.playSound(null, boss.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 6f, 0.5f);
			level.playSound(null, boss.blockPosition(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 6f, 0.7f);
		}
		if (dying > ring * 3 && dying % 6 == 0) {
			Net.burst(level, Net.FLASH, c.add((random.nextDouble() - 0.5) * 3, (random.nextDouble() - 0.5) * 4, (random.nextDouble() - 0.5) * 3), 2.5, Palette.BONE);
		}
		if (dying == deathFull - 20) {
			Net.burst(level, Net.IMPLODE, c, 14, Palette.BONE);
			level.playSound(null, boss.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 8f, 0.5f);
		}
		if (dying % 5 == 0) {
			sync();
		}
		if (dying >= deathFull) {
			win();
		}
	}

	private void win() {
		Vec3 at = new Vec3(Math.floor(boss.getX()) + 0.5, Arena.SURFACE, Math.floor(boss.getZ()) + 0.5);
		Net.burst(level, Net.SKY_FLASH, at, 1, Palette.BONE);
		Net.burst(level, Net.FLASH, boss.center(), 30, Palette.BONE);
		level.playSound(null, BlockPos.containing(at), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 4f, 1.0f);
		// the monument: a ring of bedrock in the water, like the End's fountain, with the way home in the middle
		BlockPos center = BlockPos.containing(at.x, Arena.WATER_TOP, at.z);
		for (int dx = -6; dx <= 6; dx++) {
			for (int dz = -6; dz <= 6; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (Math.abs(d - 5) < 0.55) {
					level.setBlock(center.offset(dx, 0, dz), Blocks.BEDROCK.defaultBlockState(), 3);
				}
			}
		}
		state.exitRings.add(center);
		while (state.exitRings.size() > 64) {
			state.exitRings.remove(0);
		}
		SingularityPortal.openExit(level, at);
		List<ServerPlayer> here = new ArrayList<>(level.players());
		int minutes = state.seconds / 60, seconds = state.seconds % 60;
		Component line = Component.translatable("metacelestial.chat.defeated", here.size(), String.format("%d:%02d", minutes, seconds));
		level.getServer().getPlayerList().broadcastSystemMessage(line, false);
		AdvancementHolder adv = level.getServer().getAdvancements().get(Metacelestial.id("event_horizon"));
		int hearts = 0;
		for (ServerPlayer p : here) {
			if (!participants.contains(p.getUUID())) {
				continue;
			}
			p.getPersistentData().remove(PLAYER_TAG);
			if (adv != null) {
				p.getAdvancements().award(adv, "defeated");
			}
			hearts++;
		}
		// what it leaves (the "rewards" settings: by default a placeholder trophy for each fighter, and the egg, so it can
		// be done again): hanging just over the bedrock ring, where you can walk up and take it. Not nearer the middle: the
		// way home would take you first. The egg is at the north of the ring (the side everyone arrives from), the rest to
		// both sides of it.
		MetaConfig.Rewards rewards = Metacelestial.config.rewards;
		int fighters = Math.max(1, hearts);
		List<ItemStack> drops = new ArrayList<>();
		for (int i = 0; i < fighters * rewards.heartsPerFighter; i++) {
			drops.add(new ItemStack(Content.HEART.get()));
		}
		for (MetaConfig.Drop d : rewards.items) {
			net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(d.item);
			net.minecraft.world.item.Item item = id == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id).orElse(null);
			if (item == null) {
				Metacelestial.LOG.warn("config/metacelestial.json: rewards.items names \"{}\", and there's no such item", d.item);
				continue;
			}
			int most = Math.max(1, new ItemStack(item).getMaxStackSize());
			for (int left = d.count * (d.perFighter ? fighters : 1); left > 0 && drops.size() < 200; left -= most) {
				drops.add(new ItemStack(item, Math.min(most, left)));
			}
		}
		if (rewards.returnEgg) {
			loot(new ItemStack(Content.EGG_ITEM.get()), ringSpot(at, 0));
		}
		// side by side round the ring; closer together when there are a lot of them, so they never come round to the egg
		double step = Math.min(0.42, (Math.PI - 0.15) / ((drops.size() + 1) / 2 + 1));
		for (int i = 0; i < drops.size(); i++) {
			loot(drops.get(i), ringSpot(at, (i % 2 == 0 ? 1 : -1) * (i / 2 + 1) * step));
		}
		if (rewards.xpPerFighter > 0) {
			ExperienceOrb.award(level, at.add(0, 6, 0), rewards.xpPerFighter * fighters);
		}
		finish(ArenaState.WON);
	}

	/** A spot over the bedrock ring round `at`, `turn` radians round from its north point. */
	private static Vec3 ringSpot(Vec3 at, double turn) {
		double a = -Math.PI / 2 + turn;
		return new Vec3(at.x + Math.cos(a) * 5, Arena.WATER_TOP + 1.9, at.z + Math.sin(a) * 5);
	}

	private void loot(ItemStack stack, Vec3 at) {
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack, 0, 0, 0);
		item.setGlowingTag(true);
		item.setUnlimitedLifetime();
		item.setNoGravity(true); // it hangs there until someone takes it
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	private void lose() {
		Net.banner(level, "metacelestial.banner.lost", Palette.WOUND, 100);
		finish(ArenaState.LOST);
	}

	private void finish(byte result) {
		state.active = false;
		state.results.put(state.fightId, result);
		state.setDirty();
		tasks.clear();
		try {
			if (logic != null && dying == 0) {
				logic.end();
			}
		} catch (RuntimeException e) {
			Metacelestial.LOG.error("Ending the phase failed", e);
		}
		nova.cancel();
		if (boss != null) {
			boss.discard();
		}
		for (HaloGeyser g : geysers) {
			g.discard();
		}
		geysers.clear();
		current = null;
		sweep(level);
		FallenStars.fightOver(level, result == ArenaState.WON);
		for (ServerPlayer p : level.players()) {
			Collapse.clear(p); // the fight is over: everyone's maximum health is whole again
		}
		Net.toLevel(level, Net.FightState.NONE);
		Net.toLevel(level, Net.Orrery.NONE);
	}

	/** Everything the fight made that's still in the world goes. */
	private static void sweep(ServerLevel arena) {
		List<Entity> gone = new ArrayList<>();
		for (Entity e : arena.getAllEntities()) {
			if (e instanceof MetaWither || e instanceof MetaSkull || e instanceof MetaTarget || e instanceof HaloGeyser || e instanceof MetaMoth
					|| e instanceof FallenCherub || e instanceof SunderedHalo || e instanceof MetaIllusion || e instanceof DyingStar) {
				gone.add(e);
			}
		}
		gone.forEach(Entity::discard);
	}

	static void sweepSkulls(ServerLevel arena) {
		List<Entity> gone = new ArrayList<>();
		for (Entity e : arena.getAllEntities()) {
			if (e instanceof MetaSkull) {
				gone.add(e);
			}
		}
		gone.forEach(Entity::discard);
	}

	/** Someone left the arena: nothing the fight did to them goes with them. */
	public static void leftArena(ServerPlayer p) {
		P6Wheel.gravity(p, false);
		Collapse.clear(p);
	}

	static void sweepAdds(ServerLevel arena) {
		List<Entity> gone = new ArrayList<>();
		for (Entity e : arena.getAllEntities()) {
			if (e instanceof MetaSkull || e instanceof MetaTarget || e instanceof MetaMoth || e instanceof FallenCherub || e instanceof SunderedHalo
					|| e instanceof MetaIllusion || e instanceof DyingStar) {
				gone.add(e);
			}
		}
		gone.forEach(Entity::discard);
	}

	// ------------------------------------------------------------------ what's saved and what's sent

	private void persist() {
		state.phase = phase;
		state.hp = (float) hp;
		state.bossX = boss.getX();
		state.bossY = boss.getY();
		state.bossZ = boss.getZ();
		state.setDirty();
	}

	void sync() {
		int flags = logic.flags() | nova.flags();
		if (logic.shielded()) {
			flags |= Net.SHIELD;
		}
		if (staggerTicks > 0) {
			flags |= Net.STAGGER;
		}
		if (entering > 0) {
			flags |= Net.ENTERING;
		}
		if (dying > 0) {
			flags |= Net.DYING;
		}
		if (leashTicks > 40) {
			flags |= Net.LEASH;
		}
		float gate = dying > 0 ? dying / (float) Math.max(1, deathFull) : logic.gateProgress();
		Net.toLevel(level, new Net.FightState(true, boss.getId(), boss.getX(), boss.getY(), boss.getZ(), (byte) phase, (float) hp, (float) logic.floor(), flags,
				logic.gate(), gate, nova.charge(), nova.staggerShare(), (float) nova.radius(), nova.meter(), n, logic.wheel(), logic.wheelLeft(),
				logic.watched(), logic.patience(), skyDim));
	}

	/** A sound from the boss, loud enough for the whole fight. */
	void sound(SoundEvent sound, float pitch) {
		level.playSound(null, boss.blockPosition(), sound, SoundSource.HOSTILE, 5f, pitch);
	}

	/** Is the Horizon Veil up right now? (A Nucleoagglomerate placed with no Veil to invert starves.) */
	public static boolean veilUp(ServerLevel level) {
		Fight f = current;
		return f != null && f.level == level && f.logic instanceof P7Singularity p7 && p7.veilUp();
	}
}
