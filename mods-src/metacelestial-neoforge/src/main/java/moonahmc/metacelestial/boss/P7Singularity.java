package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.MetaConfig;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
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
	/** How long becoming the Singularity takes (phase7.transitionSeconds), in ticks. */
	private final int transitionFull = ticks(cfg().phase7.transitionSeconds);
	private int transition = transitionFull;
	private boolean veil;
	private int veilDown;
	/** What the Veil has devoured, as a share of the boss's health. */
	private double bank;
	private int lastLight, lastLightFull = 300;
	private boolean guardDown;
	private int hunterIn, collapseIn;
	/** How many of Last Light's moves have been thrown. */
	private int lastLightMove;
	private Vec3 hold;

	P7Singularity(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return guardDown ? 0 : cfg().lastLightHealthPct / 100;
	}

	@Override
	boolean shielded() {
		return transition > 0 || lastLight > 0;
	}

	@Override
	double damageMult() {
		return guardDown ? cfg().phase7.guardDownDamageMult : 1;
	}

	boolean veilUp() {
		return veil && veilDown <= 0 && transition <= 0 && lastLight <= 0 && !guardDown;
	}

	/** The devoured damage that makes the Veil implode. */
	private double threshold() {
		return Metacelestial.config.veilOverloadPct / 100.0 * cfg().phaseStart(7);
	}

	@Override
	void start() {
		hold = new Vec3(f.anchor.x, Arena.SURFACE + Fight.hover(), f.anchor.z);
		f.placeGeysers(false);
		f.boss.anim("phase", "transform");
		f.sound(SoundEvents.END_PORTAL_SPAWN, 0.5f);
		Net.banner(f.level, "metacelestial.banner.singularity", Palette.WOUND, 160);
		attackIn = transitionFull + ticks(cfg().phase7.attacks.firstSeconds);
		hunterIn = ticks(cfg().fieldHunter.everySeconds);
		collapseIn = ticks(cfg().eventHorizon.firstSeconds);
	}

	@Override
	Vec3 hover() {
		if (transition > 0) {
			// up at the hole for the first two thirds, then back down
			return transition > transitionFull / 3 ? hold.add(Arena.HOLE_DIR.scale(cfg().phase7.transitionRise)) : hold;
		}
		return guardDown ? new Vec3(f.boss.getX(), Arena.SURFACE + cfg().phase7.guardDownHeight, f.boss.getZ()) : null;
	}

	@Override
	double hoverSpeed() {
		if (transition <= 0) {
			return 0.3;
		}
		// fast enough to be up there and back in the time it has (1.6 blocks a tick with the default 55 blocks and 6 seconds)
		return Math.max(0.3, cfg().phase7.transitionRise / Math.max(1.0, transitionFull * 2 / 3.0) * 2.33);
	}

	@Override
	void tick() {
		if (transition > 0) {
			transition--;
			f.skyDim = Math.min(1f, 1f - transition / (float) transitionFull);
			if (transition == 0) {
				veil = true;
				f.skyDim = 1;
				f.roar();
				Net.burst(f.level, Net.IMPLODE, f.boss.center(), 12, Palette.VOID_INK);
				Net.banner(f.level, "metacelestial.banner.veil", Palette.WOUND, 160);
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
			bank *= 1 - Metacelestial.config.veilBankDecayPerSecond;
		}
		if (f.canAttack()) {
			if (--hunterIn <= 0) {
				hunterIn = ticks(cfg().fieldHunter.everySeconds);
				Fields.Field field = Fields.largest(f.level);
				if (field != null) {
					Attacks.fieldHunter(f, field); // it notices fields
				}
			}
			if (--collapseIn <= 0) {
				collapseIn = ticks(cfg().eventHorizon.everySeconds);
				Attacks.collapse(f);
			}
		}
		// by default: accretion spiral, halo guillotine, starfall, a big volley (phase7.attacks in the config)
		rotate(cfg().phase7.attacks, f.n);
	}

	@Override
	boolean allowHit(ServerPlayer by, DamageSource source, float amount) {
		if (!veilUp()) {
			return true;
		}
		double reach = Metacelestial.config.veilRangedDistance;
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
			Vec3 at = c.add(from.normalize().scale(Metacelestial.config.veilRadius));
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
		veilDown = ticks(cfg().veilDownSeconds);
		Net.burst(f.level, Net.IMPLODE, f.boss.center(), Metacelestial.config.veilRadius * 1.5, Palette.WOUND);
		Net.burst(f.level, Net.SHATTER, f.boss.center(), Metacelestial.config.veilRadius, Palette.VOID_INK);
		Net.banner(f.level, "metacelestial.banner.overload", Palette.MINT, 100);
		f.sound(SoundEvents.WARDEN_SONIC_BOOM, 0.7f);
		f.sound(SoundEvents.GLASS_BREAK, 0.5f);
		f.stagger(ticks(cfg().veilOverloadStaggerSeconds), 1.0);
		f.drain(dealt);
	}

	// ---- the end

	@Override
	void floorReached() {
		if (guardDown) {
			f.startDeath();
		} else if (lastLight == 0) {
			lastLight = lastLightFull = ticks(cfg().phase7.lastLightSeconds);
			lastLightMove = 0;
			veil = false;
			f.boss.mood(MetaWither.MOOD_LAST_LIGHT);
			f.sound(SoundEvents.WITHER_SPAWN, 1.6f);
			Net.burst(f.level, Net.FLASH, f.boss.center(), 14, Palette.BONE);
			Net.banner(f.level, "metacelestial.banner.last_light", Palette.BONE, 120);
		}
	}

	/** Fifteen seconds of a little of everything. */
	private void tickLastLight() {
		// every move of phase7.lastLight once, the first after a second and the last three seconds before the end
		// (by default: volley, halo slash, rot rain, comet fall, twin beams, accretion spiral)
		MetaConfig.Rotation r = cfg().phase7.lastLight;
		int t = lastLightFull - lastLight, moves = r.moves.size();
		int gap = moves > 1 ? Math.max(1, (lastLightFull - 80) / (moves - 1)) : 0;
		if (lastLightMove < moves && t >= 20 + lastLightMove * gap) {
			String move = r.moves.get(lastLightMove++);
			if (!f.targets().isEmpty()) {
				Attacks.play(f, r, move, f.n);
			}
		}
		if (--lastLight == 0) {
			guardDown = true;
			f.boss.mood(MetaWither.MOOD_STAGGER);
			f.sound(SoundEvents.BEACON_DEACTIVATE, 0.5f);
			f.sound(SoundEvents.WITHER_HURT, 0.5f);
			Net.burst(f.level, Net.SHATTER, f.boss.center(), 10, Palette.BONE);
			Net.banner(f.level, "metacelestial.banner.guard_down", Palette.MINT, 160);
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

	/** /metacelestial veil on|off */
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
		return lastLight > 0 ? 1f - lastLight / (float) lastLightFull : (float) Math.min(1, bank / threshold());
	}

	@Override
	boolean novaAllowed() {
		return transition <= 0 && lastLight <= 0 && !guardDown;
	}

	@Override
	byte mood() {
		return guardDown ? MetaWither.MOOD_STAGGER : lastLight > 0 ? MetaWither.MOOD_LAST_LIGHT : MetaWither.MOOD_IDLE;
	}
}
