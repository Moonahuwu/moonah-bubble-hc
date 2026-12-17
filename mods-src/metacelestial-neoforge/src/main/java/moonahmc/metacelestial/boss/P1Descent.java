package moonahmc.metacelestial.boss;

/**
 * Phase 1, "Halo Descent" (100% to 85%): the tutorial. It shows the boss's vocabulary one piece at a time: a Seraph
 * Volley (both kinds of skull, and the first bone particles), one slow Lattice Wall to learn shooting your own gap, a
 * Halo Slash to jump, Rot Rain to step out of. There's no gate: at 85% it screams and moves on.
 */
final class P1Descent extends Phase {
	P1Descent(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return cfg().phaseStart(2);
	}

	@Override
	void start() {
		f.placeGeysers(false);
		attackIn = ticks(cfg().phase1.attacks.firstSeconds);
	}

	@Override
	void tick() {
		// by default: volley, lattice wall, halo slash, volley, rot rain, halo slash (phase1.attacks in the config)
		rotate(cfg().phase1.attacks, f.n);
	}
}
