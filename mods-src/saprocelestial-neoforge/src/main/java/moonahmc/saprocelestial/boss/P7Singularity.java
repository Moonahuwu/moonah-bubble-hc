package moonahmc.saprocelestial.boss;

import moonahmc.saprocelestial.Net;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.Saprocelestial;
import moonahmc.saprocelestial.world.Arena;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/**
 * Phase 7, "Singularity" (20% to nothing): no puzzle, no gate; everything goes.
 * <p>
 * The boss flies up at the sky's black hole and eats it (the sky dims), and comes back inside a black hole of its own.
 * <p>
 * <b>The Horizon Veil</b> wraps it: ranged damage is devoured. "Ranged" is a projectile, or any hit from more than 5
 * blocks away (that catches guns without knowing about guns). Melee works but is never needed, because:
 * <ul>
 * <li>from inside an <b>Inversion Field</b> (a placed Calcified Nucleoagglomerate, or the small one an Unstable Anomaly
 * makes) ranged damage ignores the Veil;</li>
 * <li><b>Overload</b>: the Veil banks what it devours (the bank leaks 10% a second). At 25% of this phase's health the
 * Veil implodes: the bank is dealt to the boss, it's stunned, and the Veil is down for 8 seconds. Slow and hard, but a
 * team with no bone particles can still win.</li>
 * </ul>
 * Attacks overlap: Accretion Spiral, Halo Guillotine, Starfall Barrage, a Field Hunter barrage at the biggest field
 * every 15 seconds, the Event Horizon Collapse, and up to two Novas.
 * <p>
 * <b>Last Light</b>, at 5%: 15 seconds where it can't be hurt and throws a little of everything; then its guard is
 * down for good: no attacks, no Veil, triple damage.
 */
final class P7Singularity extends Phase {
	static final int TRANSITION = 120, LAST_LIGHT = 300;
	private int transition = TRANSITION;
	private boolean veil;
	private int veilDown;
	/** What the Veil has devoured, as a share of the boss's health. */
	private double bank;
	private int lastLight;
	private boolean guardDown;
	private int hunterIn = 300, collapseIn = 500;
	private Vec3 hold;

	P7Singularity(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return guardDown ? 0 : 0.05;
	}

	@Override
	boolean shielded() {
		return transition > 0 || lastLight > 0;
	}

	@Override
	double damageMult() {
		return guardDown ? 3 : 1;
	}

	boolean veilUp() {
		return veil && veilDown <= 0 && transition <= 0 && lastLight <= 0 && !guardDown;
	}

	/** The devoured damage that makes the Veil implode. */
	private double threshold() {
		return Saprocelestial.config.veilOverloadPct / 100.0 * Fight.CEILING[6];
	}

	@Override
	void start() {
		hold = new Vec3(f.anchor.x, Arena.SURFACE + Fight.HOVER, f.anchor.z);
		f.placeGeysers(false);
		f.boss.anim("phase", "transform");
		f.sound(SoundEvents.END_PORTAL_SPAWN, 0.5f);
		Net.banner(f.level, "saprocelestial.banner.singularity", Palette.WOUND, 160);
		attackIn = TRANSITION + 60;
	}

	@Override
	Vec3 hover() {
		if (transition > 0) {
			// up at the hole for the first two thirds, then back down
			return transition > TRANSITION / 3 ? hold.add(Arena.HOLE_DIR.scale(70)) : hold;
		}
		return guardDown ? new Vec3(f.boss.getX(), Arena.SURFACE + 4, f.boss.getZ()) : null;
	}

	@Override
	double hoverSpeed() {
		return transition > 0 ? 1.6 : 0.3;
	}

	@Override
	void tick() {
		if (transition > 0) {
			transition--;
			f.skyDim = Math.min(1f, 1f - transition / (float) TRANSITION);
			if (transition == 0) {
				veil = true;
				f.skyDim = 1;
				f.roar();
				Net.burst(f.level, Net.IMPLODE, f.boss.center(), 12, Palette.VOID_INK);
				Net.banner(f.level, "saprocelestial.banner.veil", Palette.WOUND, 160);
			}
			return;
		}
		if (guardDown) {
			return;
		}
		if (lastLight > 0) {
			tickLastLight();
			return;
		}
		if (veilDown > 0 && --veilDown == 0) {
			f.sound(SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 0.5f);
		}
		if (f.phaseTicks % 20 == 0) {
			bank *= 1 - Saprocelestial.config.veilBankDecayPerSecond;
		}
		if (f.canAttack()) {
			if (--hunterIn <= 0) {
				hunterIn = 300;
				Fields.Field field = Fields.largest(f.level);
				if (field != null) {
					Attacks.fieldHunter(f, field); // it notices fields
				}
			}
			if (--collapseIn <= 0) {
				collapseIn = 1100;
				Attacks.collapse(f);
			}
		}
		if (attackDue(50, 75)) {
			switch (cycle++ % 4) {
				case 0 -> Attacks.spiral(f);
				case 1 -> Attacks.guillotine(f);
				case 2 -> Attacks.starfall(f);
				default -> Attacks.volley(f, 42 + f.random.nextInt(12), 0.3, 0.6);
			}
		}
	}

	@Override
	boolean allowHit(ServerPlayer by, DamageSource source, float amount) {
		if (!veilUp()) {
			return true;
		}
		double reach = Saprocelestial.config.veilRangedDistance;
		boolean ranged = source.is(DamageTypeTags.IS_PROJECTILE) || (source.getDirectEntity() != null && source.getDirectEntity() != by)
				|| f.boss.getBoundingBox().distanceToSqr(by.getEyePosition()) > reach * reach;
		if (!ranged || Fields.inside(f.level, by.position())) {
			return true;
		}
		// devoured: it goes into the bank, and still counts toward breaking a Nova's charge
		double share = amount / f.maxHp;
		bank += share;
		f.nova.bossDamaged(share);
		if (f.boss.tickCount % 3 == 0) {
			Vec3 c = f.boss.center();
			Vec3 from = by.getEyePosition().subtract(c);
			Vec3 at = c.add(from.normalize().scale(Saprocelestial.config.veilRadius));
			Net.near(f.level, c, 160, new Net.Burst(Net.IMPLODE, at.x, at.y, at.z, 1.6f, Palette.WOUND));
			f.sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.5f);
		}
		if (bank >= threshold()) {
			implode();
		}
		return false;
	}

	/** Overload: everything the Veil swallowed comes out at once, into the boss. */
	private void implode() {
		double dealt = bank;
		bank = 0;
		veilDown = 160;
		Net.burst(f.level, Net.IMPLODE, f.boss.center(), Saprocelestial.config.veilRadius * 1.5, Palette.WOUND);
		Net.burst(f.level, Net.SHATTER, f.boss.center(), Saprocelestial.config.veilRadius, Palette.VOID_INK);
		Net.banner(f.level, "saprocelestial.banner.overload", Palette.MINT, 100);
		f.sound(SoundEvents.WARDEN_SONIC_BOOM, 0.7f);
		f.sound(SoundEvents.GLASS_BREAK, 0.5f);
		f.stagger(80, 1.0);
		f.drain(dealt);
	}

	// ---- the end

	@Override
	void floorReached() {
		if (guardDown) {
			f.startDeath();
		} else if (lastLight == 0) {
			lastLight = LAST_LIGHT;
			veil = false;
			f.boss.mood(SaproWither.MOOD_LAST_LIGHT);
			f.sound(SoundEvents.WITHER_SPAWN, 1.6f);
			Net.burst(f.level, Net.FLASH, f.boss.center(), 14, Palette.BONE);
			Net.banner(f.level, "saprocelestial.banner.last_light", Palette.BONE, 120);
		}
	}

	/** Fifteen seconds of a little of everything. */
	private void tickLastLight() {
		int t = LAST_LIGHT - lastLight;
		if (!f.targets().isEmpty()) {
			switch (t) {
				case 20 -> Attacks.volley(f, 20, 0.4, 0.5);
				case 70 -> Attacks.haloSlash(f);
				case 110 -> Attacks.rotRain(f, 2 + f.n);
				case 150 -> Attacks.cometFall(f, Math.min(3, f.n + 1), 4);
				case 195 -> Attacks.twinBeams(f);
				case 240 -> Attacks.spiral(f);
				default -> {
				}
			}
		}
		if (--lastLight == 0) {
			guardDown = true;
			f.boss.mood(SaproWither.MOOD_STAGGER);
			f.sound(SoundEvents.BEACON_DEACTIVATE, 0.5f);
			f.sound(SoundEvents.WITHER_HURT, 0.5f);
			Net.burst(f.level, Net.SHATTER, f.boss.center(), 10, Palette.BONE);
			Net.banner(f.level, "saprocelestial.banner.guard_down", Palette.MINT, 160);
			Fight.sweepSkulls(f.level);
			f.sync();
		}
	}

	@Override
	void solve() {
		if (transition > 0) {
			return;
		}
		if (veilUp()) {
			bank = Math.max(bank, 0.01);
			implode();
		}
	}

	/** /saprocelestial veil on|off */
	void setVeil(boolean on) {
		veil = on;
		veilDown = 0;
		f.sync();
	}

	@Override
	void end() {
		f.skyDim = 0;
	}

	@Override
	int flags() {
		int flags = 0;
		if (veilUp()) {
			flags |= Net.VEIL;
		} else if (veilDown > 0) {
			flags |= Net.VEIL_DOWN;
		}
		if (lastLight > 0) {
			flags |= Net.LAST_LIGHT;
		}
		if (guardDown) {
			flags |= Net.GUARD_DOWN;
		}
		return flags;
	}

	@Override
	byte gate() {
		return lastLight > 0 ? Net.GATE_LAST_LIGHT : veilUp() ? Net.GATE_VEIL : Net.GATE_NONE;
	}

	@Override
	float gateProgress() {
		return lastLight > 0 ? 1f - lastLight / (float) LAST_LIGHT : (float) Math.min(1, bank / threshold());
	}

	@Override
	boolean novaAllowed() {
		return transition <= 0 && lastLight <= 0 && !guardDown;
	}

	@Override
	byte mood() {
		return guardDown ? SaproWither.MOOD_STAGGER : lastLight > 0 ? SaproWither.MOOD_LAST_LIGHT : SaproWither.MOOD_IDLE;
	}
}
