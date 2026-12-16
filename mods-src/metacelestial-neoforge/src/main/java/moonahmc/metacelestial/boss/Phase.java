package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Net;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/**
 * One of the seven phases. Each has a floor the boss's health can't go below until its mechanic is done, attacks of its
 * own, and usually something to hit that isn't the boss.
 */
abstract class Phase {
	final Fight f;
	/** Ticks until the next attack. */
	int attackIn = 50;
	int cycle;

	Phase(Fight f) {
		this.f = f;
	}

	static Phase create(Fight f, int number) {
		return switch (number) {
			case 2 -> new P2Orrery(f);
			case 3 -> new P3Eye(f);
			case 4 -> new P4Tidefall(f);
			case 5 -> new P5Sundered(f);
			case 6 -> new P6Wheel(f);
			case 7 -> new P7Singularity(f);
			default -> new P1Descent(f);
		};
	}

	/** Health can't go below this right now. */
	abstract double floor();

	void start() {
	}

	void tick() {
	}

	/** Take away everything this phase put in the world. */
	void end() {
	}

	/** The body can't be hurt at all right now (a shield is drawn, and a bar shows what removes it). */
	boolean shielded() {
		return false;
	}

	/** A hit on the body that isn't shielded: does it land? (The Veil says no to ranged ones.) */
	boolean allowHit(ServerPlayer by, DamageSource source, float amount) {
		return true;
	}

	double damageMult() {
		return 1;
	}

	/** Health reached the floor. */
	void floorReached() {
		f.setPhase(f.phase + 1);
	}

	/** /metacelestial gate solve */
	void solve() {
	}

	void targetHit(MetaTarget target, ServerPlayer by, DamageSource source, float amount) {
	}

	byte gate() {
		return Net.GATE_NONE;
	}

	float gateProgress() {
		return 0;
	}

	int flags() {
		return 0;
	}

	byte wheel() {
		return -1;
	}

	float wheelLeft() {
		return 0;
	}

	/** The entity id of the player the Eye is on, or 0. */
	int watched() {
		return 0;
	}

	/** How much of the time for the mechanic is left, 1 down to 0; under 0 when there's no clock on it. */
	float patience() {
		return -1;
	}

	/** Where the boss should be, or null to follow the player it's watching. */
	Vec3 hover() {
		return null;
	}

	double hoverSpeed() {
		return 0.3;
	}

	/** How far this player is from the fight (for the leash). */
	double distance(ServerPlayer p) {
		return p.distanceTo(f.boss);
	}

	boolean novaAllowed() {
		return true;
	}

	/** How the boss carries itself when it isn't staggered. */
	byte mood() {
		return MetaWither.MOOD_IDLE;
	}

	/** True when it's time for the next attack (and sets the wait for the one after). */
	boolean attackDue(int min, int max) {
		if (!f.canAttack()) {
			return false;
		}
		if (--attackIn > 0) {
			return false;
		}
		attackIn = min + f.random.nextInt(Math.max(1, max - min + 1));
		return true;
	}
}
