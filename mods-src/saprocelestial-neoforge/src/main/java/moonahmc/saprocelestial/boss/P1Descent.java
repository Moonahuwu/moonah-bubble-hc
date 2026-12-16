package moonahmc.saprocelestial.boss;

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
		return 0.85;
	}

	@Override
	void start() {
		f.placeGeysers(false);
		attackIn = 40;
	}

	@Override
	void tick() {
		if (!attackDue(80, 115)) {
			return;
		}
		switch (cycle++ % 6) {
			case 0, 3 -> Attacks.volley(f, 12 + f.random.nextInt(5), 0.5, 0.5);
			case 1 -> Attacks.lattice(f);
			case 2 -> Attacks.haloSlash(f);
			case 4 -> Attacks.rotRain(f, 2 + Math.min(3, f.n));
			default -> Attacks.haloSlash(f);
		}
	}
}
