package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.MetaConfig;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The Metacelestial Nova, the boss's ultimate. A meter fills with time (and jumps when the boss takes a big hit); when
 * it's full and the boss isn't behind a shield, the boss rises 15 blocks, holds still and charges for 6 seconds, then
 * a blast 200 blocks across takes 120% of everyone's health. Any one of these saves you:
 * <ol>
 * <li><b>Dive.</b> Two blocks under water it does a tenth. This always works; it's why the water can be walked on.</li>
 * <li><b>Break the charge.</b> Damage done while it charges counts against a threshold (8% of the boss's health): each
 * quarter of it takes a quarter off the blast's reach, and all of it cancels the Nova, stuns the boss for 4 seconds and
 * makes it take half again as much damage.</li>
 * <li><b>Be somewhere else.</b> The blast is a sphere: above it or beyond it is fine.</li>
 * </ol>
 * At most once a phase (twice in phase 7), never within 20 seconds of a phase starting. Afterwards patches of the
 * surface stay scorched for 5 seconds. The wheel's Bust is a smaller one: 3 seconds, 60%, 80 blocks.
 */
public final class Nova {
	private final Fight f;
	private double meter;
	private int charging, total;
	private boolean mini;
	private double done, threshold, fullRadius, radius, damage;
	private int fired, quiet;
	private Vec3 hold;

	Nova(Fight f) {
		this.f = f;
	}

	void phaseStarted() {
		fired = 0;
		quiet = Math.max(quiet, MetaConfig.ticks(Metacelestial.config.novaPhaseQuietSeconds));
	}

	public boolean charging() {
		return charging > 0;
	}

	/** Where the boss holds itself while it charges, or null. */
	Vec3 hold() {
		return charging > 0 ? hold : null;
	}

	void tick() {
		if (quiet > 0) {
			quiet--;
		}
		if (charging > 0) {
			tickCharge();
			return;
		}
		if (!Metacelestial.config.novaEnabled) {
			meter = 0; // switched off: only the wheel's Bust (or the command) starts one
			return;
		}
		if (f.staggered() || f.targets().isEmpty()) {
			return;
		}
		meter = Math.min(1, meter + 1.0 / (Metacelestial.config.novaMeterSeconds * 20.0));
		int most = f.phase == 7 ? Metacelestial.config.novaPerPhase7 : Metacelestial.config.novaPerPhase;
		if (meter >= 1 && quiet <= 0 && fired < most && !f.logic.shielded() && f.logic.novaAllowed()) {
			start(false);
		}
	}

	/** Begin charging (from the meter, the wheel's Bust, or /metacelestial nova). */
	public void start(boolean small) {
		if (charging > 0 || f.dying > 0 || f.entering > 0) {
			return;
		}
		MetaConfig c = Metacelestial.config;
		mini = small;
		total = charging = small ? MetaConfig.ticks(c.miniNovaChargeSeconds) : c.novaChargeSeconds * 20;
		fullRadius = radius = small ? c.miniNovaRadius : c.novaRadius;
		damage = (small ? c.miniNovaDamagePct : c.novaDamagePct) / 100;
		threshold = (small ? c.miniNovaStaggerThresholdPct : c.novaStaggerThresholdPct) / 100.0;
		done = 0;
		hold = f.boss.position().add(0, small ? c.miniNovaRise : c.novaRise, 0);
		f.boss.anim("nova", "nova_charge");
		f.sound(SoundEvents.BEACON_ACTIVATE, 0.5f);
		f.sound(SoundEvents.WITHER_SPAWN, 0.5f);
		Net.banner(f.level, small ? "metacelestial.banner.mini_nova" : "metacelestial.banner.nova", Palette.WOUND, total);
		f.sync();
	}

	private void tickCharge() {
		charging--;
		int gone = total - charging;
		if (gone % 10 == 0) {
			// a rising tone counts it down
			float pitch = 0.5f + 1.5f * gone / total;
			f.level.playSound(null, f.boss.blockPosition(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.HOSTILE, 6f, pitch);
			f.level.playSound(null, f.boss.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 6f, pitch);
		}
		if (charging == 0) {
			detonate();
		}
	}

	/** Damage the boss took (as a share of its health): it breaks a charge, or pushes the meter. */
	void bossDamaged(double share) {
		if (charging > 0) {
			done += share;
			double part = Math.min(1, done / threshold);
			radius = fullRadius * (1 - 0.25 * Math.floor(part * 4));
			if (part >= 1) {
				broken();
			}
		} else if (share >= 0.004) {
			meter = Math.min(1, meter + share * Metacelestial.config.novaMeterPerDamage); // a big burst wakes it up
		}
	}

	private void broken() {
		charging = 0;
		meter = 0;
		quiet = MetaConfig.ticks(Metacelestial.config.novaRestSeconds);
		if (!mini) {
			fired++;
		}
		Vec3 c = f.boss.center();
		Net.burst(f.level, Net.SHATTER, c, 10, Palette.MINT);
		Net.banner(f.level, "metacelestial.banner.nova_broken", Palette.MINT, 80);
		f.sound(SoundEvents.GLASS_BREAK, 0.5f);
		f.sound(SoundEvents.TOTEM_USE, 1.4f);
		f.boss.anim("nova", "nova_release");
		f.stagger(MetaConfig.ticks(Metacelestial.config.novaBrokenStaggerSeconds), Metacelestial.config.novaBrokenDamageMult);
	}

	private void detonate() {
		Vec3 c = f.boss.center();
		Net.burst(f.level, Net.NOVA, c, radius, Palette.WOUND);
		Net.burst(f.level, Net.SKY_FLASH, c, 1, Palette.WOUND);
		f.sound(SoundEvents.GENERIC_EXPLODE.value(), 0.5f);
		f.sound(SoundEvents.WARDEN_SONIC_BOOM, 0.5f);
		f.boss.anim("nova", "nova_release");
		List<ServerPlayer> live = f.live();
		for (ServerPlayer p : live) {
			if (p.position().distanceTo(c) <= radius) {
				boolean under = Attacks.dived(p, 2.0);
				p.level().playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2f, under ? 0.4f : 0.8f);
				Attacks.hurt(p, damage * (under ? Metacelestial.config.novaUnderwaterPct / 100 : 1), Attacks.NOVA, null);
			}
		}
		scorch(live);
		meter = 0;
		quiet = MetaConfig.ticks(Metacelestial.config.novaRestSeconds);
		if (!mini) {
			fired++;
		}
		charging = 0;
	}

	/** Pink patches on the surface near the players for 5 seconds: come up somewhere clear. */
	private void scorch(List<ServerPlayer> live) {
		List<Vec3> spots = new ArrayList<>();
		List<Double> sizes = new ArrayList<>();
		int time = MetaConfig.ticks(Metacelestial.config.novaScorchSeconds);
		double share = Metacelestial.config.novaScorchDamagePct / 100;
		for (ServerPlayer p : live) {
			for (int i = 0, patches = Metacelestial.config.novaScorchPatches; i < patches; i++) {
				double a = f.random.nextDouble() * Math.PI * 2, r = i == 0 ? f.random.nextDouble() * 3 : 6 + f.random.nextDouble() * 16;
				Vec3 at = new Vec3(p.getX() + Math.cos(a) * r, Arena.SURFACE, p.getZ() + Math.sin(a) * r);
				double size = 5 + f.random.nextDouble() * 3;
				spots.add(at);
				sizes.add(size);
				Net.telegraph(f.level, Net.SCORCH, at, size, 0, 0, time, Palette.BLUSH);
			}
		}
		f.during(10, time, i -> {
			if (i % 20 != 0) {
				return;
			}
			for (ServerPlayer p : f.live()) {
				if (!Attacks.onSea(p)) {
					continue;
				}
				for (int k = 0; k < spots.size(); k++) {
					if (Attacks.flat(p.position(), spots.get(k)) <= sizes.get(k)) {
						Attacks.hurt(p, share, Attacks.ROT, null);
						p.level().playSound(null, BlockPos.containing(p.position()), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.4f, 1.4f);
						break;
					}
				}
			}
		});
	}

	void cancel() {
		charging = 0;
	}

	// ---- for the bar

	int flags() {
		return charging > 0 && mini ? Net.NOVA_MINI : 0;
	}

	/** 0 when it isn't charging, else how far through the charge it is (up to 1). */
	float charge() {
		return charging > 0 ? Math.max(0.001f, 1f - charging / (float) total) : 0f;
	}

	float staggerShare() {
		return charging > 0 ? (float) Math.min(1, done / threshold) : 0f;
	}

	double radius() {
		return charging > 0 ? radius : 0;
	}

	float meter() {
		return (float) meter;
	}

	/** Debug: fill it. */
	public void fill() {
		meter = 1;
		quiet = 0;
	}
}
