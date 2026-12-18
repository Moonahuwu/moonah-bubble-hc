package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.MetaConfig;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Phase 5, "Sundered Halo" (teamwork: a runner and anchors; the body is immune at 50% until the Halo breaks, then open
 * to 35%).
 * <p>
 * The boss splits. The <b>Halo</b> flies off and circles far out (see SunderedHalo); the <b>body</b> stays in the
 * middle, can't be hurt, and works on whoever stayed: a Rot Tether latches onto someone near it and drains them until
 * a teammate shoots the tether's knot (or they get far away), and Fallen Cherubim come in. The geysers move to a ring
 * under the Halo's orbit, so an elytra and one firework is enough to reach it.
 * <p>
 * Alone: the body doesn't attack while the Halo is anchored, and the anchor lasts 12 seconds.
 * <p>
 * The Halo has a clock too (phase5.haloPatienceSeconds, and hurting the Halo winds it back up): leave it alone that
 * long and the body answers with a Metastellar Collapse.
 */
final class P5Sundered extends Phase {
	private SunderedHalo halo;
	private boolean broken;
	private Vec3 hold;
	private int cherubIn;
	private int patience, patienceFull;
	private float haloSeen = 1;
	// the tether
	private int tetherIn, tetherTicks, tetherHits;
	private ServerPlayer tethered;
	private MetaTarget knot;

	P5Sundered(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return cfg().phaseStart(6);
	}

	@Override
	boolean shielded() {
		return !broken;
	}

	@Override
	void start() {
		hold = new Vec3(f.anchor.x, Arena.SURFACE + Fight.hover(), f.anchor.z);
		f.boss.anim("phase", "split");
		patience = patienceFull = ticks(cfg().phase5.haloPatienceSeconds);
		cherubIn = ticks(cfg().phase5.cherubFirstSeconds);
		tetherIn = ticks(cfg().phase5.tetherFirstSeconds);
		halo = SunderedHalo.spawn(f, f.boss.center().add(0, 3, 0));
		f.placeGeysers(true);
		attackIn = ticks(cfg().phase5.whileHaloOut.firstSeconds);
		Net.banner(f.level, "metacelestial.banner.halo", Palette.GOLD, 160);
		f.sound(SoundEvents.TOTEM_USE, 0.5f);
		Net.burst(f.level, Net.FLASH, f.boss.center(), 8, Palette.GOLD);
	}

	@Override
	Vec3 hover() {
		return broken ? null : hold;
	}

	@Override
	double distance(ServerPlayer p) {
		double d = p.distanceTo(f.boss);
		return halo != null && !halo.isRemoved() ? Math.min(d, p.position().distanceTo(halo.center())) : d;
	}

	@Override
	void tick() {
		if (broken) {
			// by default: volley, comet fall, twin beams, rot rain (phase5.afterHalo in the config)
			rotate(cfg().phase5.afterHalo, f.n);
			return;
		}
		if (halo == null || halo.isRemoved()) {
			halo = SunderedHalo.spawn(f, f.boss.center().add(0, 3, 0)); // its chunk went away under it
		}
		tickTether();
		// the Halo's clock: any damage to it winds it back up
		float health = halo.health();
		if (health < haloSeen - 0.001f) {
			haloSeen = health;
			patience = patienceFull;
		} else if (--patience <= 0) {
			patience = patienceFull;
			Attacks.stellarCollapse(f, Metacelestial.config.collapsePunishSeconds);
		}
		// alone, the body waits while you have the Halo anchored (phase5.soloBodyWaits)
		if (f.solo() && halo.anchored() && cfg().phase5.soloBodyWaits) {
			return;
		}
		if (--cherubIn <= 0) {
			cherubIn = ticks(cfg().phase5.cherubEverySeconds);
			P4Tidefall.cherubs(f, cfg().phase5.cherubsAtOnce, cfg().phase5.cherubCap.of(f.n));
		}
		if (tethered == null && f.canAttack() && --tetherIn <= 0) {
			int min = ticks(cfg().phase5.tetherEveryMinSeconds), max = ticks(cfg().phase5.tetherEveryMaxSeconds);
			tetherIn = min + f.random.nextInt(Math.max(1, max - min));
			startTether();
		}
		// by default: a volley, then rot rain (phase5.whileHaloOut in the config)
		MetaConfig.Rotation r = cfg().phase5.whileHaloOut;
		if (due(r)) {
			// only at players who stayed near the body
			List<ServerPlayer> near = nearBody(cfg().phase5.bodyRange);
			if (!near.isEmpty()) {
				f.focus = near.get(f.random.nextInt(near.size()));
				Attacks.play(f, r, next(r), near.size());
			}
		}
	}

	private List<ServerPlayer> nearBody(double range) {
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : f.targets()) {
			if (p.distanceTo(f.boss) <= range) {
				out.add(p);
			}
		}
		return out;
	}

	// ---- Rot Tether

	private void startTether() {
		List<ServerPlayer> near = nearBody(cfg().phase5.tetherRange);
		if (near.isEmpty()) {
			return;
		}
		tethered = near.get(f.random.nextInt(near.size()));
		tetherTicks = ticks(cfg().phase5.tetherSeconds);
		tetherHits = cfg().phase5.tetherKnotHits;
		knot = MetaTarget.spawn(f, MetaTarget.TETHER, 0, knotAt());
		f.sound(SoundEvents.GUARDIAN_ATTACK, 0.5f);
		Net.to(tethered, new Net.Banner("metacelestial.banner.tethered", Palette.WOUND, 80));
	}

	private Vec3 knotAt() {
		return f.boss.center().lerp(tethered.getBoundingBox().getCenter(), 0.5);
	}

	private void tickTether() {
		if (tethered == null) {
			return;
		}
		boolean gone = !tethered.isAlive() || tethered.isSpectator() || tethered.level() != f.level
				|| tethered.distanceTo(f.boss) > cfg().phase5.tetherBreakDistance;
		if (gone || --tetherTicks <= 0 || knot == null || knot.isRemoved()) {
			endTether(false);
			return;
		}
		Vec3 a = f.boss.center(), b = tethered.getBoundingBox().getCenter();
		knot.center(knotAt());
		knot.dir(b.subtract(a));
		if (tetherTicks % 4 == 0) {
			Net.beam(f.level, a, b, 0.5, 6, Palette.WOUND);
		}
		if (tetherTicks % 20 == 0) {
			Attacks.hurt(tethered, cfg().phase5.tetherDamagePct / 100, Attacks.ROT, null);
		}
	}

	private void endTether(boolean shot) {
		if (knot != null) {
			if (shot) {
				Net.burst(f.level, Net.SHATTER, knot.center(), 2, Palette.WOUND);
				f.level.playSound(null, knot.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 4f, 1.2f);
			}
			knot.discard();
		}
		knot = null;
		tethered = null;
	}

	@Override
	void targetHit(MetaTarget target, ServerPlayer by, DamageSource source, float amount) {
		if (target == knot && tethered != null) {
			f.level.playSound(null, target.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.HOSTILE, 3f, 1.0f);
			if (--tetherHits <= 0) {
				endTether(true);
			}
		}
	}

	// ---- the Halo

	/** The Halo's health ran out: the chain yanks the rings back and the body can be hurt. */
	void haloBroken() {
		if (broken) {
			return;
		}
		broken = true;
		endTether(false);
		if (halo != null) {
			Net.beam(f.level, halo.center(), f.boss.center(), 1.2, 16, Palette.MINT);
			halo.shatter();
			halo = null;
		}
		Net.burst(f.level, Net.SHATTER, f.boss.center(), 8, Palette.GOLD);
		Net.banner(f.level, "metacelestial.banner.halo_broken", Palette.MINT, 100);
		f.sound(SoundEvents.WITHER_HURT, 0.6f);
		f.boss.anim("phase", "roar");
		f.stagger(ticks(cfg().phase5.brokenStaggerSeconds), cfg().phase5.brokenDamageMult);
		attackIn = ticks(cfg().phase5.afterHalo.firstSeconds);
		f.placeGeysers(false);
		f.sync();
	}

	@Override
	void solve() {
		haloBroken();
	}

	@Override
	void end() {
		endTether(false);
		if (halo != null) {
			halo.discard();
			halo = null;
		}
	}

	@Override
	int flags() {
		return broken ? 0 : Net.BODY_IMMUNE | Net.HALO_OUT;
	}

	@Override
	byte gate() {
		return broken ? Net.GATE_NONE : Net.GATE_HALO;
	}

	@Override
	float gateProgress() {
		return halo == null || halo.isRemoved() ? 0 : 1f - halo.health();
	}

	@Override
	float patience() {
		return broken || patienceFull <= 0 ? -1 : Math.max(0f, patience / (float) patienceFull);
	}

	@Override
	boolean novaAllowed() {
		return broken;
	}
}
