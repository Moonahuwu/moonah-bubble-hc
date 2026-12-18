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

import java.util.List;
import java.util.UUID;

/**
 * Phase 3, "The Watching Eye" (your turn, then theirs; the boss is shielded at 85% until the Eye is shut, then open
 * to 65%).
 * <p>
 * A great Eye of light opens beside the boss and looks at one player. Only the player it looks at can hurt it: when
 * they hit it, it blinks, jumps to another place round the boss and turns to the next player. Every hit fills the bar;
 * the bar is phase3EyeHits + phase3EyeHitsPerPlayer for every player, so a bigger group has more to do, a turn each.
 * <p>
 * The Eye doesn't wait. If the player it's watching hasn't hit it after phase3EyeSeconds, its gaze lands on them
 * (a hit, and Metastellar Collapse) and it moves on, with nothing added to the bar. Being under the water when the gaze
 * lands makes it miss, but the Eye still moves on.
 * <p>
 * Skulls, halo slashes and twin beams keep coming meanwhile, so the others have something to do.
 */
final class P3Eye extends Phase {
	private MetaTarget eye;
	private ServerPlayer watched;
	private UUID last;
	private int hits, needed, blink, gaze, gazeFull;
	private boolean done;
	private Vec3 hold, offset, offsetGoal;
	private int hintAt = -100;

	P3Eye(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return cfg().phaseStart(4);
	}

	@Override
	boolean shielded() {
		return !done;
	}

	@Override
	void start() {
		hold = new Vec3(f.anchor.x, Arena.SURFACE + Fight.hover() + cfg().phase3.hoverAbove, f.anchor.z);
		needed = Math.max(1, Metacelestial.config.phase3EyeHits + Metacelestial.config.phase3EyeHitsPerPlayer * f.n);
		next();
		offset = offsetGoal = spot(null);
		eye = MetaTarget.spawn(f, MetaTarget.EYE, 0, f.boss.center().add(offset));
		f.placeGeysers(false);
		attackIn = ticks(cfg().phase3.whileEyeOpen.firstSeconds);
		Net.banner(f.level, "metacelestial.banner.eye", Palette.GOLD, 180);
		f.sound(SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 0.5f);
		f.sound(SoundEvents.ENDER_EYE_DEATH, 0.5f);
	}

	/**
	 * A place round the boss for the Eye: above it and on the side of the player it's about to watch (so the boss is
	 * never between them), away from where it was.
	 */
	private Vec3 spot(Vec3 from) {
		double toward = watched == null ? f.random.nextDouble() * Math.PI * 2
				: Math.atan2(watched.getZ() - f.boss.getZ(), watched.getX() - f.boss.getX());
		Vec3 best = null;
		for (int i = 0; i < 12; i++) {
			MetaConfig.Phase3 c = cfg().phase3;
			double yaw = toward + (f.random.nextDouble() - 0.5) * Math.toRadians(c.spreadDegrees);
			double up = Math.toRadians(c.riseMinDegrees + f.random.nextDouble() * (c.riseMaxDegrees - c.riseMinDegrees));
			Vec3 v = new Vec3(Math.cos(yaw) * Math.cos(up), Math.sin(up), Math.sin(yaw) * Math.cos(up)).scale(cfg().phase3.eyeDistance);
			if (from == null || v.distanceTo(from) > 6) {
				return v;
			}
			best = v;
		}
		return best;
	}

	/** The Eye turns to the next player (in the order they're listed; alone, that's you again). */
	private void next() {
		List<ServerPlayer> all = f.targets();
		if (all.isEmpty()) {
			watched = null;
			return;
		}
		int at = -1;
		for (int i = 0; i < all.size(); i++) {
			if (all.get(i).getUUID().equals(last)) {
				at = i;
			}
		}
		watched = all.get((at + 1) % all.size());
		last = watched.getUUID();
		gazeFull = gaze = (int) Math.round((f.solo() ? Metacelestial.config.phase3EyeSoloSeconds : Metacelestial.config.phase3EyeSeconds) * 20)
				+ ticks(cfg().phase3.blinkSeconds);
		Net.to(watched, new Net.Banner("metacelestial.banner.eye_you", Palette.GOLD, 50));
		watched.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.HOSTILE, 1f, 0.7f);
	}

	@Override
	Vec3 hover() {
		return done ? null : hold;
	}

	@Override
	void tick() {
		if (done) {
			// by default: volley, twin beams, halo slash (phase3.afterEye in the config)
			rotate(cfg().phase3.afterEye, f.n);
			return;
		}
		if (eye == null || eye.isRemoved()) {
			eye = MetaTarget.spawn(f, MetaTarget.EYE, 0, f.boss.center().add(offset));
		}
		if (watched == null || !watched.isAlive() || watched.isSpectator() || watched.level() != f.level) {
			next();
		}
		// it glides to its new place while it blinks
		offset = offset.lerp(offsetGoal, 0.25);
		Vec3 at = f.boss.center().add(offset);
		eye.center(at);
		if (blink > 0) {
			blink--;
		}
		eye.state(blink > 0 ? 1 : 0);
		if (watched != null) {
			eye.index(watched.getId());
			Vec3 to = watched.getEyePosition().subtract(at);
			eye.dir(to.lengthSqr() < 0.01 ? new Vec3(0, 0, -1) : to.normalize());
			if (--gaze <= 0) {
				gazeLands(at);
			} else if (cfg().phase3.gazeWarnSeconds > 0 && gaze == ticks(cfg().phase3.gazeWarnSeconds)) {
				// two seconds left (gazeWarnSeconds): it tells you
				watched.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.HOSTILE, 1f, 0.5f);
			}
		} else {
			eye.index(0);
		}
		// by default: a small volley, halo slash, twin beams (phase3.whileEyeOpen in the config)
		rotate(cfg().phase3.whileEyeOpen, f.n);
	}

	/** Time's up for the player it was watching. */
	private void gazeLands(Vec3 from) {
		ServerPlayer p = watched;
		Vec3 to = p.getBoundingBox().getCenter();
		Net.beam(f.level, from, to, 1.4, 10, Palette.BONE);
		f.level.playSound(null, p.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 3f, 1.6f);
		f.sound(SoundEvents.ENDER_EYE_DEATH, 0.6f);
		if (Attacks.dived(p, 1.0)) {
			Net.burst(f.level, Net.RIPPLE, Attacks.sea(p.position()), 4, Palette.BONE);
		} else {
			Net.to(p, new Net.Burst(Net.FLASH, to.x, to.y, to.z, 3f, Palette.BONE));
			Attacks.hurt(p, cfg().phase3.gazeDamagePct / 100, Attacks.SERAPH, null);
			Collapse.give(p, Metacelestial.config.phase3EyeCollapseSeconds);
		}
		move();
	}

	/** It blinks, goes somewhere else and looks at the next player. */
	private void move() {
		blink = ticks(cfg().phase3.blinkSeconds);
		next();
		offsetGoal = spot(offset);
		f.sync();
	}

	@Override
	void targetHit(MetaTarget target, ServerPlayer by, DamageSource source, float amount) {
		if (done || target != eye || blink > 0) {
			return;
		}
		if (by != watched) {
			// not your turn: it doesn't even notice
			f.level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 2f, 0.5f);
			if (f.ticks - hintAt > 60) {
				hintAt = f.ticks;
				Net.to(by, new Net.Banner("metacelestial.banner.eye_not_you", Palette.BLUSH, 40));
			}
			return;
		}
		hits++;
		Vec3 c = target.center();
		Net.burst(f.level, Net.SHATTER, c, 3, Palette.GOLD);
		Net.burst(f.level, Net.RIPPLE, c, 6, Palette.MINT);
		f.level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 5f, 0.7f + 0.8f * hits / needed);
		f.level.playSound(null, target.blockPosition(), SoundEvents.ENDER_EYE_DEATH, SoundSource.HOSTILE, 4f, 1.3f);
		if (hits >= needed) {
			shut();
			return;
		}
		move();
	}

	private void shut() {
		done = true;
		Vec3 c = eye != null ? eye.center() : f.boss.center();
		if (eye != null) {
			eye.discard();
			eye = null;
		}
		watched = null;
		Net.burst(f.level, Net.SHATTER, c, 8, Palette.GOLD);
		Net.burst(f.level, Net.SHATTER, f.boss.center(), 10, Palette.ROYAL_ROT);
		f.sound(SoundEvents.GLASS_BREAK, 0.5f);
		f.sound(SoundEvents.WITHER_HURT, 0.7f);
		Net.banner(f.level, "metacelestial.banner.shield_broken", Palette.MINT, 80);
		attackIn = ticks(cfg().phase3.afterEye.firstSeconds);
		f.sync();
	}

	@Override
	void solve() {
		if (!done) {
			shut();
		}
	}

	@Override
	void end() {
		if (eye != null) {
			eye.discard();
			eye = null;
		}
	}

	@Override
	byte gate() {
		return done ? Net.GATE_NONE : Net.GATE_EYE;
	}

	@Override
	float gateProgress() {
		return Math.min(1f, hits / (float) needed);
	}

	@Override
	int watched() {
		return done || watched == null ? 0 : watched.getId();
	}

	@Override
	float patience() {
		return done || watched == null || gazeFull <= 0 ? -1 : Math.max(0f, Math.min(1f, gaze / (float) gazeFull));
	}

	@Override
	boolean novaAllowed() {
		return done;
	}
}
