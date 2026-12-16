package moonahmc.saprocelestial.boss;

import moonahmc.saprocelestial.Net;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.Saprocelestial;
import moonahmc.saprocelestial.world.Arena;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/**
 * Phase 3, "Binary Stars" (teamwork: crossfire; 85% to 65%).
 * <p>
 * A crystal shield of 12 + 2 x players facets wraps the boss; every facet has one exactly opposite it. Hitting a facet
 * charges it (mint) for 2 seconds. When two opposite facets are charged at the same time, both shatter. About 70% of
 * them gone and the shield breaks; then the boss is open down to 65%.
 * <p>
 * So: be on opposite sides and shoot together. Every 10 seconds the shield turns a quarter (Eclipse Turn); charged
 * facets keep their time but move. Twin Beams sweep out in opposite directions, which is exactly where a team on
 * opposite sides stands, and skulls go to whoever charged a facet last. Alone, a charge lasts 6 seconds: circle fast.
 */
final class P3Binary extends Phase {
	static final double RADIUS = 6.0;
	private Vec3[] dirs;
	private SaproTarget[] facets;
	private int[] chargedUntil;
	private int total, shattered, needed;
	private double spin, spinGoal;
	private boolean broken;
	private ServerPlayer lastCharger;
	private Vec3 hold;
	private int beamIn = 160;

	P3Binary(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return 0.65;
	}

	@Override
	boolean shielded() {
		return !broken;
	}

	@Override
	void start() {
		hold = new Vec3(f.anchor.x, Arena.SURFACE + Fight.HOVER, f.anchor.z);
		total = 12 + 2 * f.n;
		total -= total % 2;
		int half = total / 2;
		dirs = new Vec3[total];
		facets = new SaproTarget[total];
		chargedUntil = new int[total];
		// half of an even spread over the sphere, and the point opposite each one
		double golden = Math.PI * (3 - Math.sqrt(5));
		for (int i = 0; i < half; i++) {
			double y = 1 - (i + 0.5) / half; // 1 down to 0: the upper half
			double r = Math.sqrt(Math.max(0, 1 - y * y));
			double a = golden * i;
			dirs[i] = new Vec3(Math.cos(a) * r, y, Math.sin(a) * r);
			dirs[i + half] = dirs[i].scale(-1);
		}
		needed = (int) Math.ceil(total * 0.7);
		needed += needed % 2; // they go two at a time
		for (int i = 0; i < total; i++) {
			facets[i] = SaproTarget.spawn(f, SaproTarget.FACET, i, f.boss.center());
		}
		place();
		f.placeGeysers(false);
		attackIn = 100;
		Net.banner(f.level, "saprocelestial.banner.facets", Palette.MINT, 160);
		f.sound(SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 0.5f);
	}

	private void place() {
		Vec3 c = f.boss.center();
		double cos = Math.cos(spin), sin = Math.sin(spin);
		for (int i = 0; i < total; i++) {
			SaproTarget t = facets[i];
			if (t == null || t.isRemoved()) {
				continue;
			}
			Vec3 d = dirs[i];
			Vec3 turned = new Vec3(d.x * cos - d.z * sin, d.y, d.x * sin + d.z * cos);
			t.center(c.add(turned.scale(RADIUS)));
			t.dir(turned);
			t.state(chargedUntil[i] > f.phaseTicks ? 1 : 0);
		}
	}

	@Override
	Vec3 hover() {
		return broken ? null : hold;
	}

	@Override
	void tick() {
		if (broken) {
			if (attackDue(70, 100)) {
				switch (cycle++ % 3) {
					case 0 -> Attacks.volley(f, 26, 0.45, 0.55);
					case 1 -> Attacks.twinBeams(f);
					default -> Attacks.haloSlash(f);
				}
			}
			return;
		}
		// Eclipse Turn: a quick quarter turn every 10 seconds
		if (f.phaseTicks % 200 == 199) {
			spinGoal += Math.PI / 2;
			f.sound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.5f);
		}
		if (spin < spinGoal) {
			spin = Math.min(spinGoal, spin + Math.PI / 2 / 12);
		}
		place();
		if (f.canAttack() && --beamIn <= 0) {
			beamIn = 220 + f.random.nextInt(60);
			Attacks.twinBeams(f);
		}
		if (attackDue(90, 120)) {
			if (lastCharger != null && lastCharger.isAlive() && lastCharger.level() == f.level) {
				f.focus = lastCharger; // whoever charged a facet last gets the skulls
			}
			Attacks.volley(f, 10, 0.45, 0.5);
		}
	}

	@Override
	void targetHit(SaproTarget target, ServerPlayer by, DamageSource source, float amount) {
		if (broken || target.kind() != SaproTarget.FACET) {
			return;
		}
		int i = target.index();
		if (i < 0 || i >= total || facets[i] == null || facets[i].isRemoved()) {
			return;
		}
		double window = f.solo() ? Saprocelestial.config.phase3FacetWindowSoloSeconds : Saprocelestial.config.phase3FacetWindowSeconds;
		chargedUntil[i] = f.phaseTicks + (int) Math.round(window * 20);
		lastCharger = by;
		f.level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 3f, 1.4f);
		int other = (i + total / 2) % total;
		if (facets[other] != null && !facets[other].isRemoved() && chargedUntil[other] > f.phaseTicks) {
			shatter(i);
			shatter(other);
			f.sound(SoundEvents.GLASS_BREAK, 1.2f);
			if (shattered >= needed) {
				breakShield();
				return;
			}
		}
		place();
		f.sync();
	}

	private void shatter(int i) {
		Vec3 c = facets[i].center();
		Net.burst(f.level, Net.SHATTER, c, 1.6, Palette.MINT);
		facets[i].discard();
		facets[i] = null;
		shattered++;
	}

	private void breakShield() {
		broken = true;
		for (int i = 0; i < total; i++) {
			if (facets[i] != null) {
				facets[i].discard();
				facets[i] = null;
			}
		}
		Net.burst(f.level, Net.SHATTER, f.boss.center(), RADIUS * 1.6, Palette.ROYAL_ROT);
		f.sound(SoundEvents.GLASS_BREAK, 0.5f);
		f.sound(SoundEvents.WITHER_HURT, 0.7f);
		Net.banner(f.level, "saprocelestial.banner.shield_broken", Palette.MINT, 80);
		attackIn = 60;
		f.sync();
	}

	@Override
	void solve() {
		if (!broken) {
			breakShield();
		}
	}

	@Override
	void end() {
		if (facets != null) {
			for (SaproTarget t : facets) {
				if (t != null) {
					t.discard();
				}
			}
		}
	}

	@Override
	byte gate() {
		return broken ? Net.GATE_NONE : Net.GATE_FACETS;
	}

	@Override
	float gateProgress() {
		return needed <= 0 ? 0 : Math.min(1f, shattered / (float) needed);
	}

	@Override
	boolean novaAllowed() {
		return broken;
	}
}
