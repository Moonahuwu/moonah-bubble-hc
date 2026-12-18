package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/**
 * Phase 4, "Tidefall" (65% to 50%): a breather that's all movement and damage. The ocean wakes up: Gravity Wells pull
 * and burst, Water Pillars erupt in lines and throw you up, and Void comets fall out of the sky's black hole and burst
 * into rings of Ossified skulls (the best bone-particle farming in the fight). Fallen Cherubim fly in to be shot.
 * At 50% the boss screams and splits.
 */
final class P4Tidefall extends Phase {
	private int cherubIn;

	P4Tidefall(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return cfg().phaseStart(5);
	}

	@Override
	void start() {
		f.placeGeysers(false);
		attackIn = ticks(cfg().phase4.attacks.firstSeconds);
		cherubIn = ticks(cfg().phase4.cherubFirstSeconds);
	}

	@Override
	void tick() {
		if (--cherubIn <= 0) {
			cherubIn = ticks(cfg().phase4.cherubEverySeconds);
			cherubs(f, cfg().phase4.cherubsAtOnce, cfg().phase4.cherubCap.of(f.n));
		}
		// by default: comet fall, water pillars, gravity wells, volley, a heavier comet fall (phase4.attacks in the config)
		rotate(cfg().phase4.attacks, f.n);
	}

	/** Bring in up to `count` Fallen Cherubim, never more than `cap` at once. */
	static void cherubs(Fight f, int count, int cap) {
		int have = f.level.getEntities(Content.CHERUB.get(), e -> e.isAlive()).size();
		for (int i = 0; i < count && have + i < cap; i++) {
			FallenCherub c = new FallenCherub(Content.CHERUB.get(), f.level);
			Fight.attribute(c, net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, cfg().cherubs.health);
			c.setHealth(c.getMaxHealth());
			c.xp(cfg().cherubs.xp);
			double a = f.random.nextDouble() * Math.PI * 2, out = cfg().cherubs.spawnDistance;
			Vec3 at = f.boss.center().add(Math.cos(a) * out, 6 + f.random.nextDouble() * 4, Math.sin(a) * out);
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
