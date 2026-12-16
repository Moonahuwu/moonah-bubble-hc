package moonahmc.saprocelestial.boss;

import moonahmc.saprocelestial.Content;
import moonahmc.saprocelestial.Net;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.Saprocelestial;
import moonahmc.saprocelestial.world.Arena;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Phase 2, "The Orrery" (a puzzle; the boss is shielded at 85% until it's solved).
 * <p>
 * The three halo rings grow to 12, 18 and 24 blocks and lock round the boss as one upright clock face: its plane runs
 * east-west, so you read it from the north, where you came in, with the sky's black hole behind it. Each ring has one
 * notch and four rune nodes, and sits at one of 8 positions (45 degrees apart).
 * <p>
 * Three bright stars appear round the black hole: a small copy of the answer. The star nearest the hole is for the
 * inner ring, the next for the middle ring, the far one for the outer ring; each star is where that ring's notch has
 * to point.
 * <p>
 * Hitting a rune node turns its ring one step. Which way depends on which side of the node you hit: the ring turns
 * toward the side you hit. A ring whose notch reaches its star locks (mint, a chime). All three: the shield shatters
 * and the boss is staggered for 10 seconds, taking half again as much damage.
 * <p>
 * Meanwhile skulls keep coming (slower), moths harass, and every 20 seconds one ring that isn't locked is scrambled.
 */
final class P2Orrery extends Phase {
	static final double[] RADII = {12, 18, 24};
	/** How far over the sea the middle of the clock is. */
	static final double HEIGHT = 27;
	static final int STEPS = 8;
	static final double STEP = Math.PI * 2 / STEPS;

	private final int[] rot = new int[3], goal = new int[3];
	private final boolean[] locked = new boolean[3];
	private final SaproTarget[] nodes = new SaproTarget[12];
	private boolean solved;
	private int scrambleIn;
	private Vec3 center;

	P2Orrery(Fight f) {
		super(f);
	}

	/** Where on ring `ring` clock angle `a` is (0 = up, growing clockwise as seen from the north), from the middle. */
	static Vec3 at(int ring, double a) {
		return new Vec3(-Math.sin(a) * RADII[ring], Math.cos(a) * RADII[ring], 0);
	}

	/** Which way "clockwise" points there. */
	static Vec3 clockwise(double a) {
		return new Vec3(-Math.cos(a), -Math.sin(a), 0);
	}

	@Override
	double floor() {
		return solved ? 0.75 : 0.85;
	}

	@Override
	boolean shielded() {
		return !solved;
	}

	@Override
	void start() {
		center = new Vec3(f.anchor.x, Arena.SURFACE + HEIGHT, f.anchor.z);
		for (int i = 0; i < 3; i++) {
			goal[i] = f.random.nextInt(STEPS);
			rot[i] = (goal[i] + 2 + f.random.nextInt(STEPS - 3)) % STEPS; // at least two steps away
		}
		for (int i = 0; i < 12; i++) {
			nodes[i] = SaproTarget.spawn(f, SaproTarget.NODE, i, center);
		}
		place();
		scrambleIn = Saprocelestial.config.phase2ScrambleSeconds * 20;
		f.placeGeysers(false);
		moths(2 + f.n);
		attackIn = 80;
		Net.banner(f.level, "saprocelestial.banner.orrery", Palette.GOLD, 160);
	}

	private void moths(int count) {
		for (int i = 0; i < count; i++) {
			SaproMoth m = new SaproMoth(Content.MOTH.get(), f.level);
			Vec3 c = f.boss.center();
			m.setPos(c.x + (f.random.nextDouble() - 0.5) * 8, c.y - 4 + f.random.nextDouble() * 4, c.z + (f.random.nextDouble() - 0.5) * 8);
			f.level.addFreshEntity(m);
		}
	}

	private Vec3 middle() {
		return f.boss.center();
	}

	private void place() {
		Vec3 c = middle();
		for (int i = 0; i < 12; i++) {
			SaproTarget t = nodes[i];
			if (t == null || t.isRemoved()) {
				continue;
			}
			int ring = i / 4;
			double a = (rot[ring] + 0.5) * STEP + (i % 4) * Math.PI / 2;
			t.center(c.add(at(ring, a)));
			t.dir(clockwise(a));
			t.state(locked[ring] ? 1 : 0);
		}
	}

	@Override
	Vec3 hover() {
		// the boss's middle is the middle of the clock
		return new Vec3(center.x, center.y - (f.boss.center().y - f.boss.getY()), center.z);
	}

	@Override
	double hoverSpeed() {
		return 0.5;
	}

	@Override
	void tick() {
		if (solved) {
			if (!f.staggered()) {
				f.setPhase(3);
			}
			return;
		}
		place();
		if (--scrambleIn <= 0) {
			scrambleIn = Saprocelestial.config.phase2ScrambleSeconds * 20;
			scramble();
		}
		if (f.phaseTicks % 500 == 499) {
			int have = f.level.getEntities(Content.MOTH.get(), e -> e.isAlive()).size();
			if (have < 2 + f.n) {
				moths(2 + f.n - have);
			}
		}
		if (attackDue(120, 150)) {
			Attacks.volley(f, 8, 0.5, 0.42);
		}
	}

	private void scramble() {
		int open = 0;
		for (boolean l : locked) {
			if (!l) {
				open++;
			}
		}
		if (open == 0) {
			return;
		}
		int pick = f.random.nextInt(open);
		for (int i = 0; i < 3; i++) {
			if (!locked[i] && pick-- == 0) {
				rot[i] = (goal[i] + 1 + f.random.nextInt(STEPS - 1)) % STEPS;
				f.sound(SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 0.6f);
				Net.banner(f.level, "saprocelestial.banner.scramble", Palette.BLUSH, 50);
			}
		}
	}

	@Override
	void targetHit(SaproTarget target, ServerPlayer by, DamageSource source, float amount) {
		if (solved || target.kind() != SaproTarget.NODE) {
			return;
		}
		int ring = target.index() / 4;
		if (locked[ring]) {
			return;
		}
		// the ring turns toward the side of the node that was hit
		Vec3 c = target.center();
		Vec3 eye = by.getEyePosition(), look = by.getLookAngle();
		Vec3 onRay = eye.add(look.scale(Math.max(0, c.subtract(eye).dot(look))));
		Vec3 hit = onRay;
		Entity direct = source.getDirectEntity();
		if (onRay.distanceTo(c) > 1.9 && direct != null && direct != by) {
			hit = direct.position(); // an arrow that wasn't flying where they look
		}
		Vec3 cw = new Vec3(target.dir());
		int turn = hit.subtract(c).dot(cw) >= 0 ? 1 : -1;
		rot[ring] = Math.floorMod(rot[ring] + turn, STEPS);
		f.level.playSound(null, target.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 4f, turn > 0 ? 1.2f : 0.8f);
		if (rot[ring] == goal[ring]) {
			locked[ring] = true;
			f.sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f + ring * 0.25f);
			f.sound(SoundEvents.BEACON_POWER_SELECT, 1.6f);
			Net.burst(f.level, Net.RIPPLE, middle(), RADII[ring], Palette.MINT);
		}
		place();
		if (locked[0] && locked[1] && locked[2]) {
			solved();
		}
		f.sync();
	}

	private void solved() {
		solved = true;
		for (SaproTarget t : nodes) {
			if (t != null) {
				t.discard();
			}
		}
		Net.burst(f.level, Net.SHATTER, middle(), 24, Palette.ROYAL_ROT);
		f.sound(SoundEvents.GLASS_BREAK, 0.5f);
		Net.banner(f.level, "saprocelestial.banner.staggered", Palette.MINT, 100);
		f.stagger(200, 1.5);
	}

	@Override
	void floorReached() {
		// phase 3 starts when the stagger is over, not before
	}

	@Override
	void solve() {
		if (!solved) {
			for (int i = 0; i < 3; i++) {
				rot[i] = goal[i];
				locked[i] = true;
			}
			solved();
		}
	}

	@Override
	void end() {
		for (SaproTarget t : nodes) {
			if (t != null) {
				t.discard();
			}
		}
		f.level.getEntities(Content.MOTH.get(), e -> true).forEach(Entity::discard);
	}

	@Override
	byte gate() {
		return solved ? Net.GATE_NONE : Net.GATE_ORRERY;
	}

	@Override
	float gateProgress() {
		int done = 0;
		for (boolean l : locked) {
			if (l) {
				done++;
			}
		}
		return done / 3f;
	}

	/** rot (3 bits each), goal (3 bits each), locked (1 bit each), and a bit that says the orrery is up. */
	@Override
	int orrery() {
		if (solved) {
			return 0;
		}
		int v = 1 << 21;
		for (int i = 0; i < 3; i++) {
			v |= rot[i] << (i * 3);
			v |= goal[i] << (9 + i * 3);
			if (locked[i]) {
				v |= 1 << (18 + i);
			}
		}
		return v;
	}

	@Override
	boolean novaAllowed() {
		return false;
	}
}
