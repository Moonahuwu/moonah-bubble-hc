package moonahmc.metacelestial.boss;

/** What /metacelestial can do to a fight (the phases themselves aren't public). */
public final class FightDebug {
	private FightDebug() {
	}

	public static void phase(Fight f, int phase) {
		if (f.entering > 0) {
			f.entering = 1; // skip what's left of the entrance
			return;
		}
		if (f.dying == 0) {
			f.setPhase(phase);
		}
	}

	/** Stop or restart everything the boss does (it stays where it is). */
	public static boolean freeze(Fight f) {
		f.frozen = !f.frozen;
		return f.frozen;
	}

	/** Set the boss's health (1 = full). Like damage, it stops at the phase's floor, and reaching the floor counts. */
	public static void hp(Fight f, double share) {
		if (f.dying > 0 || f.entering > 0) {
			return;
		}
		double floor = f.logic.floor();
		f.hp = Math.max(floor, Math.min(1, share));
		f.boss.mirror(f.hp);
		if (f.hp <= floor + 1e-9) {
			f.logic.floorReached();
		}
	}

	public static void nova(Fight f) {
		if (f.dying == 0 && f.entering <= 0) {
			f.nova.start(false);
		}
	}

	public static void solve(Fight f) {
		if (f.dying == 0 && f.entering <= 0) {
			f.logic.solve();
		}
	}

	public static boolean wheel(Fight f, int outcome) {
		if (f.logic instanceof P6Wheel wheel) {
			wheel.force(outcome);
			return true;
		}
		return false;
	}

	public static boolean veil(Fight f, boolean on) {
		if (f.logic instanceof P7Singularity p7) {
			p7.setVeil(on);
			return true;
		}
		return false;
	}

	/** A pack of Dying Stars now. */
	public static int stars(Fight f) {
		return f.dying == 0 && f.entering <= 0 ? f.stars() : 0;
	}

	/** The boss's answer to a mechanic left undone, now. */
	public static void punish(Fight f) {
		if (f.dying == 0 && f.entering <= 0) {
			Attacks.stellarCollapse(f, moonahmc.metacelestial.Metacelestial.config.collapsePunishSeconds);
		}
	}

	/** Give this player Metastellar Collapse (even in creative mode: it's for looking at). */
	public static void collapse(net.minecraft.server.level.ServerPlayer p, int seconds) {
		p.addEffect(new net.minecraft.world.effect.MobEffectInstance(moonahmc.metacelestial.Content.COLLAPSE, seconds * 20, 0, false, true, true));
	}

	public static String status(Fight f) {
		return String.format("Phase %d, health %.1f%% of %.0f (floor %.0f%%), %d player(s), %s%s", f.phase, f.hp * 100, f.maxHp, f.logic.floor() * 100, f.n,
				f.logic.shielded() ? "shielded" : "open", f.nova.charging() ? ", Nova charging" : "");
	}
}
