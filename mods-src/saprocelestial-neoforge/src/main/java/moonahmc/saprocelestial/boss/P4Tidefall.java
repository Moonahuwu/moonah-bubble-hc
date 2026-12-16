package moonahmc.saprocelestial.boss;

import moonahmc.saprocelestial.Content;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/**
 * Phase 4, "Tidefall" (65% to 50%): a breather that's all movement and damage. The ocean wakes up: Gravity Wells pull
 * and burst, Water Pillars erupt in lines and throw you up, and Void comets fall out of the sky's black hole and burst
 * into rings of Ossified skulls (the best bone-particle farming in the fight). Fallen Cherubim fly in to be shot.
 * At 50% the boss screams and splits.
 */
final class P4Tidefall extends Phase {
	private int cherubIn = 120;

	P4Tidefall(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return 0.50;
	}

	@Override
	void start() {
		f.placeGeysers(false);
		attackIn = 60;
	}

	@Override
	void tick() {
		if (--cherubIn <= 0) {
			cherubIn = 400;
			cherubs(f, 2, 2 + f.n);
		}
		if (!attackDue(75, 105)) {
			return;
		}
		switch (cycle++ % 5) {
			case 0 -> Attacks.cometFall(f, Math.min(4, 1 + f.n), 6);
			case 1 -> Attacks.waterPillars(f);
			case 2 -> Attacks.gravityWells(f);
			case 3 -> Attacks.volley(f, 26 + f.random.nextInt(10), 0.4, 0.55);
			default -> Attacks.cometFall(f, Math.min(5, 2 + f.n), 7);
		}
	}

	/** Bring in up to `count` Fallen Cherubim, never more than `cap` at once. */
	static void cherubs(Fight f, int count, int cap) {
		int have = f.level.getEntities(Content.CHERUB.get(), e -> e.isAlive()).size();
		for (int i = 0; i < count && have + i < cap; i++) {
			FallenCherub c = new FallenCherub(Content.CHERUB.get(), f.level);
			double a = f.random.nextDouble() * Math.PI * 2;
			Vec3 at = f.boss.center().add(Math.cos(a) * 10, 6 + f.random.nextDouble() * 4, Math.sin(a) * 10);
			c.setPos(at.x, at.y, at.z);
			f.level.addFreshEntity(c);
		}
		f.sound(SoundEvents.STRAY_AMBIENT, 0.6f);
	}

	@Override
	void end() {
		// the cherubim stay for the next phase: it summons them too
	}
}
