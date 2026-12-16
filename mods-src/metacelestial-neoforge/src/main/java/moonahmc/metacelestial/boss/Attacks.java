package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.MetaConfig;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Every attack pattern. The rules they all follow: anything that takes a big piece of your health is shown on the
 * water at least a second and a half before it lands; damage is a share of YOUR maximum health (with a small flat
 * minimum), so it means the same to every build; nothing slows, blinds or grounds you; being a block or two under water
 * gets you out of most things that sweep the surface.
 */
final class Attacks {
	static final ResourceKey<DamageType> SERAPH = ResourceKey.create(Registries.DAMAGE_TYPE, Metacelestial.id("seraph"));
	static final ResourceKey<DamageType> NOVA = ResourceKey.create(Registries.DAMAGE_TYPE, Metacelestial.id("nova"));
	static final ResourceKey<DamageType> ROT = ResourceKey.create(Registries.DAMAGE_TYPE, Metacelestial.id("rot"));
	/** A Dying Star's sword. Unlike the three above, armour takes its share of it. */
	static final ResourceKey<DamageType> STAR = ResourceKey.create(Registries.DAMAGE_TYPE, Metacelestial.id("dying_star"));
	static final double OSSIFIED = 0.12, VOID = 0.20;

	private Attacks() {
	}

	// ------------------------------------------------------------------ helpers

	/** Take `share` of this player's maximum health (at least the configured minimum). */
	static boolean hurt(ServerPlayer p, double share, ResourceKey<DamageType> type, Entity direct) {
		if (!p.isAlive() || p.isSpectator() || p.isCreative()) {
			return false;
		}
		MetaConfig c = Metacelestial.config;
		float amount = (float) (Math.max(c.damageFloor, share * p.getMaxHealth()) * c.damageScale);
		if (amount <= 0) {
			return false;
		}
		Fight f = Fight.get();
		return p.hurt(p.damageSources().source(type, direct, f != null ? f.boss : null), amount);
	}

	/** Is this player at least `depth` blocks under the water line? */
	static boolean dived(ServerPlayer p, double depth) {
		return Arena.is(p.level()) && p.isInWater() && p.getY() <= Arena.WATER_TOP + 0.889 - depth;
	}

	/** On (or bobbing in) the surface of the sea. */
	static boolean onSea(ServerPlayer p) {
		return p.getY() < Arena.SURFACE + 0.6 && p.getY() > Arena.SURFACE - 1.3;
	}

	static double flat(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	static Vec3 sea(Vec3 v) {
		return new Vec3(v.x, Arena.SURFACE, v.z);
	}

	/** Flat distance from a point to the segment a..b. */
	static double toSegment(Vec3 p, Vec3 a, Vec3 b) {
		double abx = b.x - a.x, abz = b.z - a.z;
		double len2 = abx * abx + abz * abz;
		double t = len2 < 1e-6 ? 0 : Math.max(0, Math.min(1, ((p.x - a.x) * abx + (p.z - a.z) * abz) / len2));
		double dx = p.x - (a.x + abx * t), dz = p.z - (a.z + abz * t);
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static Vec3 dir(double yaw, double pitch) {
		return new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
	}

	// ------------------------------------------------------------------ skulls

	/**
	 * A Seraph Volley: fans of skulls at the player it's watching, a mix of both kinds. The one aimed straight at you is
	 * always Void, so shooting the nearest Ossified one never makes standing still safe.
	 */
	static void volley(Fight f, int count, double ossified, double speed) {
		ServerPlayer first = f.target();
		if (first == null) {
			return;
		}
		f.boss.anim("attack", "cast_volley");
		f.sound(SoundEvents.WITHER_SHOOT, 0.7f);
		int waves = count > 22 ? 3 : 2;
		int per = Math.max(3, count / waves);
		double spread = Math.toRadians(per > 10 ? 76 : 52);
		for (int w = 0; w < waves; w++) {
			final int wave = w;
			f.later(8 + w * 10, () -> {
				ServerPlayer t = first.isAlive() && !first.isSpectator() && first.level() == f.level ? first : f.target();
				if (t == null) {
					return;
				}
				Vec3 from = f.boss.muzzle();
				Vec3 aim = t.getBoundingBox().getCenter().subtract(from);
				double h = Math.sqrt(aim.x * aim.x + aim.z * aim.z);
				double yaw0 = Math.atan2(aim.z, aim.x), pitch = Math.atan2(aim.y, h);
				for (int i = 0; i < per; i++) {
					double u = i / (double) (per - 1) - 0.5;
					double yaw = yaw0 + u * spread + (wave % 2) * spread / per / 2;
					boolean centre = wave % 2 == 0 && i == per / 2;
					boolean bone = !centre && ((i * 0.618 + wave * 0.37) % 1.0) < ossified;
					Vec3 d = dir(yaw, pitch + (f.random.nextDouble() - 0.5) * 0.05);
					MetaSkull.shoot(f.level, bone ? MetaSkull.OSSIFIED : MetaSkull.VOID, from.add(d.scale(1.5)), d.scale(bone ? speed * 0.9 : speed), 170,
							bone ? OSSIFIED : VOID);
				}
				f.level.playSound(null, f.boss.blockPosition(), SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 3f, 1.1f);
			});
		}
	}

	/**
	 * A Lattice Wall: a slow wall of skulls. Every other column is Void (the frame, which you can only dodge); the ones
	 * between are Ossified, so you can shoot your own gap, and get bone particles for it.
	 */
	static void lattice(Fight f) {
		ServerPlayer t = f.target();
		if (t == null) {
			return;
		}
		Vec3 to = new Vec3(t.getX() - f.boss.getX(), 0, t.getZ() - f.boss.getZ());
		double dist = to.length();
		Vec3 d = dist < 0.5 ? new Vec3(0, 0, -1) : to.scale(1 / dist);
		Vec3 side = new Vec3(-d.z, 0, d.x);
		Vec3 start = sea(t.position()).subtract(d.scale(Math.min(24, Math.max(8, dist - 4))));
		int cols = 11, rows = 3;
		double gap = 2.0;
		Vec3 edge = start.subtract(side.scale(cols / 2 * gap));
		Net.telegraph(f.level, Net.LINE, edge, (cols - 1) * gap, 1.2, (float) Math.atan2(side.z, side.x), 30, Palette.WOUND);
		f.level.playSound(null, BlockPos.containing(start), SoundEvents.SKELETON_AMBIENT, SoundSource.HOSTILE, 4f, 0.5f);
		f.boss.anim("attack", "cast_slash");
		f.later(30, () -> {
			for (int c = 0; c < cols; c++) {
				for (int r = 0; r < rows; r++) {
					Vec3 at = edge.add(side.scale(c * gap)).add(0, 0.6 + r * 1.5, 0);
					boolean bone = c % 2 == 1;
					MetaSkull.shoot(f.level, bone ? MetaSkull.OSSIFIED : MetaSkull.VOID, at, d.scale(0.2), 280, bone ? OSSIFIED : VOID);
				}
			}
			f.level.playSound(null, BlockPos.containing(start), SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 4f, 0.5f);
		});
	}

	/** A ring of skulls flying outward from a point (what a comet bursts into, what a popped illusion leaves). */
	static void skullRing(Fight f, Vec3 center, int count, byte kind, double speed, int life) {
		double start = f.random.nextDouble() * Math.PI * 2;
		for (int i = 0; i < count; i++) {
			double a = start + Math.PI * 2 * i / count;
			Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
			MetaSkull.shoot(f.level, kind, center.add(d.scale(1.2)), d.scale(speed), life, kind == MetaSkull.OSSIFIED ? OSSIFIED : VOID);
		}
	}

	/** Phase 7's Accretion Spiral: rotating arms of Void skulls with Ossified ones scattered between them. */
	static void spiral(Fight f) {
		f.boss.anim("attack", "cast_volley");
		f.sound(SoundEvents.WITHER_SHOOT, 0.5f);
		int arms = 3, steps = 14;
		double base = f.random.nextDouble() * Math.PI * 2;
		double turn = f.random.nextBoolean() ? 0.2 : -0.2;
		Net.burst(f.level, Net.RIPPLE, sea(f.boss.position()), 8, Palette.WOUND);
		f.during(12, steps * 4, i -> {
			if (i % 4 != 0) {
				return;
			}
			int k = i / 4;
			Vec3 o = sea(f.boss.position()).add(0, 1.2, 0);
			for (int arm = 0; arm < arms; arm++) {
				double a = base + k * turn + arm * Math.PI * 2 / arms;
				Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
				MetaSkull.shoot(f.level, MetaSkull.VOID, o.add(d.scale(2)), d.scale(0.5), 150, VOID);
			}
			double a = base + k * turn + Math.PI / arms + (k % arms) * Math.PI * 2 / arms;
			Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
			MetaSkull.shoot(f.level, MetaSkull.OSSIFIED, o.add(d.scale(2)), d.scale(0.4), 170, OSSIFIED);
			if (k % 3 == 0) {
				f.level.playSound(null, f.boss.blockPosition(), SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 2.5f, 0.6f);
			}
		});
	}

	/** Phase 7's Field Hunter: a dense Void barrage at an Inversion Field. Whoever is in it dodges while they shoot. */
	static void fieldHunter(Fight f, Fields.Field field) {
		Vec3 c = sea(field.center);
		Net.telegraph(f.level, Net.RING, c, field.radius, 1.0, 0, 30, Palette.WOUND);
		f.boss.anim("attack", "cast_volley");
		f.sound(SoundEvents.WITHER_AMBIENT, 0.5f);
		f.during(30, 24, i -> {
			if (i % 2 != 0) {
				return;
			}
			Vec3 from = f.boss.muzzle();
			double a = f.random.nextDouble() * Math.PI * 2, r = Math.sqrt(f.random.nextDouble()) * field.radius * 0.85;
			Vec3 aim = c.add(Math.cos(a) * r, 0.9, Math.sin(a) * r).subtract(from).normalize();
			MetaSkull.shoot(f.level, MetaSkull.VOID, from.add(aim.scale(1.5)), aim.scale(0.8), 120, VOID);
		});
	}

	// ------------------------------------------------------------------ the rings

	/**
	 * A Halo Slash: one ring drops to the water and sweeps outward across it. A ring on the water warns 1.5 seconds
	 * ahead; jump over it, fly over it or be under it.
	 */
	static void haloSlash(Fight f) {
		Vec3 c = sea(f.boss.position());
		double from = 3, to = 44;
		int warn = 30, sweep = 58;
		Net.telegraph(f.level, Net.RING, c, from, 1.5, 0, warn, Palette.WOUND);
		f.boss.anim("attack", "cast_slash");
		f.sound(SoundEvents.BEACON_POWER_SELECT, 0.6f);
		f.later(warn, () -> {
			Net.telegraph(f.level, Net.CLOSING_RING, c, from, to, 0, sweep, Palette.BONE);
			f.sound(SoundEvents.TRIDENT_RIPTIDE_2.value(), 0.6f);
		});
		Set<UUID> hit = new HashSet<>();
		f.during(warn, sweep, i -> {
			double r = from + (to - from) * i / sweep;
			for (ServerPlayer p : f.live()) {
				double d = flat(p.position(), c);
				if (Math.abs(d - r) < 0.9 && p.getY() < Arena.SURFACE + 0.6 && !dived(p, 1.0) && hit.add(p.getUUID())) {
					hurt(p, 0.22, SERAPH, null);
				}
			}
		});
	}

	/** Phase 7's Halo Guillotine: three rings slam down edge-on, one after another, each along a line shown on the water. */
	static void guillotine(Fight f) {
		f.boss.anim("attack", "cast_slash");
		List<ServerPlayer> targets = f.targets();
		if (targets.isEmpty()) {
			return;
		}
		double base = f.random.nextDouble() * Math.PI;
		for (int j = 0; j < 3; j++) {
			final int n = j;
			f.later(1 + j * 14, () -> {
				ServerPlayer t = targets.get(n % targets.size());
				if (!t.isAlive() || t.level() != f.level) {
					return;
				}
				double a = base + n * Math.PI / 3;
				Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
				Vec3 start = sea(t.position()).subtract(d.scale(36)), end = start.add(d.scale(72));
				Net.telegraph(f.level, Net.LINE, start, 72, 4, (float) a, 30, Palette.WOUND);
				f.level.playSound(null, t.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2f, 0.5f);
				f.later(30, () -> {
					Net.beam(f.level, start.add(0, 0.6, 0), end.add(0, 0.6, 0), 4, 8, Palette.BONE);
					f.level.playSound(null, BlockPos.containing(start.add(d.scale(36))), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 3f, 0.5f);
					for (ServerPlayer p : f.live()) {
						if (toSegment(p.position(), start, end) < 2.3 && p.getY() < Arena.SURFACE + 40 && !dived(p, 1.5)) {
							hurt(p, 0.30, SERAPH, null);
						}
					}
				});
			});
		}
	}

	/**
	 * Phase 7's Event Horizon Collapse: a huge ring closes in on the boss over 20 seconds. Being passed by it hurts a
	 * lot; it doesn't stop anyone moving, it just brings the fight to the middle.
	 */
	static void collapse(Fight f) {
		Vec3 c = sea(f.boss.position());
		double from = 150, to = 14;
		int time = 400;
		Net.telegraph(f.level, Net.CLOSING_RING, c, from, to, 0, time, Palette.WOUND);
		Net.banner(f.level, "metacelestial.banner.collapse", Palette.WOUND, 80);
		f.sound(SoundEvents.END_PORTAL_SPAWN, 0.5f);
		Map<UUID, Boolean> inside = new HashMap<>();
		f.during(1, time, i -> {
			double r = from + (to - from) * i / time;
			for (ServerPlayer p : f.live()) {
				boolean in = flat(p.position(), c) <= r;
				Boolean was = inside.put(p.getUUID(), in);
				if (was != null && was && !in) {
					hurt(p, 0.35, SERAPH, null);
					Net.to(p, new Net.Burst(Net.FLASH, p.getX(), p.getY() + 1, p.getZ(), 3f, Palette.WOUND));
				}
			}
		});
	}

	/**
	 * A Metastellar Collapse: what the boss does when a mechanic is left undone too long. A warning, then a wall of
	 * white light rolls out over the sea from under it. It reaches as high as the sky, so the only way past it is under
	 * it: anyone it passes who isn't a block under the water gets the Metastellar Collapse debuff for `seconds`.
	 */
	static void stellarCollapse(Fight f, int seconds) {
		Vec3 c = sea(f.boss.position());
		double from = 4, to = 110;
		int warn = 50, sweep = 80;
		Net.banner(f.level, "metacelestial.banner.stellar_collapse", Palette.BONE, 90);
		Net.telegraph(f.level, Net.RING, c, from, 2.5, 0, warn, Palette.BONE);
		Net.burst(f.level, Net.IMPLODE, f.boss.center(), 12, Palette.BONE);
		f.boss.anim("phase", "roar");
		f.sound(SoundEvents.BEACON_DEACTIVATE, 0.5f);
		f.sound(SoundEvents.WITHER_AMBIENT, 0.5f);
		f.later(warn, () -> {
			Net.toLevel(f.level, new Net.Telegraph(Net.WALL, c.x, c.y, c.z, (float) from, (float) to, 0, sweep, Palette.BONE));
			Net.burst(f.level, Net.SKY_FLASH, c, 1, Palette.BONE);
			f.sound(SoundEvents.WARDEN_SONIC_BOOM, 0.6f);
		});
		Set<UUID> hit = new HashSet<>();
		f.during(warn, sweep, i -> {
			double r = from + (to - from) * i / sweep, step = (to - from) / sweep;
			for (ServerPlayer p : f.live()) {
				double d = flat(p.position(), c);
				if (d <= r && d > r - step - 1.2 && !dived(p, 1.0) && hit.add(p.getUUID())) {
					hurt(p, 0.08, SERAPH, null);
					Collapse.give(p, seconds);
					Net.to(p, new Net.Burst(Net.FLASH, p.getX(), p.getY() + 1, p.getZ(), 3f, Palette.BONE));
				}
			}
		});
		// whoever was standing right under it when it began
		f.later(warn, () -> {
			for (ServerPlayer p : f.live()) {
				if (flat(p.position(), c) <= from && !dived(p, 1.0) && hit.add(p.getUUID())) {
					hurt(p, 0.08, SERAPH, null);
					Collapse.give(p, seconds);
				}
			}
		});
	}

	// ------------------------------------------------------------------ on the water

	/** Rot Rain: magenta circles under players, then a column of rot comes down in each. */
	static void rotRain(Fight f, int circles) {
		List<ServerPlayer> targets = f.targets();
		if (targets.isEmpty()) {
			return;
		}
		f.boss.anim("attack", "cast_comet");
		for (int i = 0; i < circles; i++) {
			ServerPlayer t = targets.get(i % targets.size());
			double a = f.random.nextDouble() * Math.PI * 2, r = i < targets.size() ? f.random.nextDouble() * 2 : 4 + f.random.nextDouble() * 6;
			Vec3 at = sea(t.position()).add(Math.cos(a) * r, 0, Math.sin(a) * r);
			double radius = 4;
			f.later(1 + i * 4, () -> {
				Net.telegraph(f.level, Net.CIRCLE, at, radius, 0, 0, 30, Palette.WOUND);
				f.level.playSound(null, BlockPos.containing(at), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.5f, 1.4f);
				f.later(30, () -> {
					Net.burst(f.level, Net.PILLAR, at, radius, Palette.WOUND);
					f.level.sendParticles(ParticleTypes.DRAGON_BREATH, at.x, at.y + 3, at.z, 50, radius * 0.5, 3, radius * 0.5, 0.01);
					f.level.playSound(null, BlockPos.containing(at), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 1.5f, 0.6f);
					for (ServerPlayer p : f.live()) {
						if (flat(p.position(), at) <= radius && p.getY() < Arena.SURFACE + 14 && !dived(p, 1.5)) {
							hurt(p, 0.15, ROT, null);
						}
					}
				});
			});
		}
	}

	/**
	 * Twin Beams: two beams across the water from under the boss, in opposite directions, sweeping round. Lines on the
	 * water show where they start 1.5 seconds ahead. Standing on opposite sides of the boss is exactly where they are.
	 */
	static void twinBeams(Fight f) {
		ServerPlayer t = f.target();
		if (t == null) {
			return;
		}
		double sign = f.random.nextBoolean() ? 1 : -1;
		double toPlayer = Math.atan2(t.getZ() - f.boss.getZ(), t.getX() - f.boss.getX());
		double a0 = toPlayer - sign * 0.5, arc = sign * 1.3;
		double length = 64;
		int warn = 30, sweep = 56;
		Vec3 c0 = sea(f.boss.position());
		Net.telegraph(f.level, Net.LINE, c0, length, 3, (float) a0, warn, Palette.WOUND);
		Net.telegraph(f.level, Net.LINE, c0, length, 3, (float) (a0 + Math.PI), warn, Palette.WOUND);
		f.boss.anim("attack", "cast_beam");
		f.sound(SoundEvents.BEACON_ACTIVATE, 0.5f);
		Map<UUID, Integer> last = new HashMap<>();
		f.during(warn, sweep, i -> {
			double a = a0 + arc * i / sweep;
			Vec3 c = sea(f.boss.position()).add(0, 1.0, 0);
			Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
			Vec3 e1 = c.add(d.scale(length)), e2 = c.subtract(d.scale(length));
			if (i % 2 == 0) {
				Net.beam(f.level, c, e1, 1.6, 4, Palette.WOUND);
				Net.beam(f.level, c, e2, 1.6, 4, Palette.WOUND);
				Net.beam(f.level, f.boss.center(), c, 1.0, 4, Palette.BLUSH);
			}
			if (i % 10 == 0) {
				f.level.playSound(null, f.boss.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 3f, 0.6f);
			}
			for (ServerPlayer p : f.live()) {
				if (toSegment(p.position(), e2, e1) < 1.6 && p.getY() < Arena.SURFACE + 5 && !dived(p, 1.0)) {
					Integer was = last.get(p.getUUID());
					if (was == null || i - was > 16) {
						last.put(p.getUUID(), i);
						hurt(p, 0.25, SERAPH, null);
					}
				}
			}
		});
	}

	/** Gravity Wells: three pink swirls that pull nearby players gently (any dash gets out) and burst after 5 seconds. */
	static void gravityWells(Fight f) {
		List<ServerPlayer> targets = f.targets();
		if (targets.isEmpty()) {
			return;
		}
		f.boss.anim("attack", "cast_comet");
		f.sound(SoundEvents.PORTAL_TRIGGER, 1.6f);
		double pull = 12, burst = 6;
		for (int i = 0; i < 3; i++) {
			ServerPlayer t = targets.get(i % targets.size());
			double a = f.random.nextDouble() * Math.PI * 2, r = 7 + f.random.nextDouble() * 6;
			Vec3 at = sea(t.position()).add(Math.cos(a) * r, 0, Math.sin(a) * r);
			// the pull itself is done by each player's own client from this telegraph, so it's smooth
			Net.telegraph(f.level, Net.VORTEX, at, pull, burst, 0, 100, Palette.BLUSH);
			f.later(100, () -> {
				Net.burst(f.level, Net.FLASH, at.add(0, 1, 0), burst, Palette.BLUSH);
				f.level.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2f, 1.4f);
				for (ServerPlayer p : f.live()) {
					if (flat(p.position(), at) <= burst && p.getY() < Arena.SURFACE + 8) {
						hurt(p, 0.18, SERAPH, null);
					}
				}
			});
		}
	}

	/** Water Pillars: columns of water erupt in a line toward each player. The spots light up first; a hit throws you up. */
	static void waterPillars(Fight f) {
		List<ServerPlayer> targets = f.targets();
		if (targets.isEmpty()) {
			return;
		}
		f.boss.anim("attack", "cast_slash");
		f.sound(SoundEvents.TRIDENT_THUNDER.value(), 1.4f);
		Vec3 from = sea(f.boss.position());
		for (int k = 0; k < Math.min(3, targets.size()); k++) {
			ServerPlayer t = targets.get(k);
			Vec3 to = sea(t.position()).subtract(from);
			double dist = to.length();
			if (dist < 1) {
				continue;
			}
			Vec3 d = to.scale(1 / dist);
			int steps = (int) Math.min(20, (dist + 10) / 3.5);
			for (int s = 0; s < steps; s++) {
				Vec3 at = from.add(d.scale(6 + s * 3.5));
				f.later(1 + s * 3, () -> {
					Net.telegraph(f.level, Net.CIRCLE, at, 2.2, 0, 0, 20, Palette.BLUSH);
					f.later(20, () -> pillar(f, at));
				});
			}
		}
	}

	private static void pillar(Fight f, Vec3 at) {
		Net.burst(f.level, Net.PILLAR, at, 2.2, 0xBFD9FF);
		f.level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.3, at.z, 30, 0.8, 0.3, 0.8, 0.5);
		f.level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 2.5, at.z, 6, 0.5, 2, 0.5, 0.02);
		f.level.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 1.2f, 0.7f);
		for (ServerPlayer p : f.live()) {
			if (flat(p.position(), at) <= 2.4 && p.getY() > Arena.SURFACE - 1.3 && p.getY() < Arena.SURFACE + 5) {
				hurt(p, 0.10, SERAPH, null);
				Net.to(p, new Net.Push(0, 1.15f, 0)); // about 7 blocks up
			}
		}
	}

	// ------------------------------------------------------------------ comets

	/**
	 * Comet Fall: Void comets fall out of the sky's black hole onto players (a big circle shows where, 2 seconds ahead).
	 * Each bursts into a ring of Ossified skulls flying outward: dodge the comet, then shoot the scatter for bone particles.
	 */
	static void cometFall(Fight f, int comets, int scatter) {
		List<ServerPlayer> targets = new ArrayList<>(f.targets());
		if (targets.isEmpty()) {
			return;
		}
		Collections.shuffle(targets, new java.util.Random(f.random.nextLong()));
		f.boss.anim("attack", "cast_comet");
		f.sound(SoundEvents.WITHER_AMBIENT, 0.6f);
		for (int i = 0; i < comets; i++) {
			ServerPlayer t = targets.get(i % targets.size());
			double a = f.random.nextDouble() * Math.PI * 2, r = i < targets.size() ? 0 : 6 + f.random.nextDouble() * 8;
			Vec3 at = sea(t.position()).add(Math.cos(a) * r, 0, Math.sin(a) * r);
			f.later(1 + i * 6, () -> comet(f, at, 40, 5, scatter + f.random.nextInt(3)));
		}
	}

	/** Phase 7's Starfall Barrage: a dozen comets at once, in a ring with a cross inside it. The gaps are plain from above. */
	static void starfall(Fight f) {
		List<ServerPlayer> targets = f.targets();
		if (targets.isEmpty()) {
			return;
		}
		double x = 0, z = 0;
		for (ServerPlayer p : targets) {
			x += p.getX();
			z += p.getZ();
		}
		Vec3 c = new Vec3(x / targets.size(), Arena.SURFACE, z / targets.size());
		f.boss.anim("attack", "cast_comet");
		f.sound(SoundEvents.WITHER_AMBIENT, 0.5f);
		double turn = f.random.nextDouble() * Math.PI * 2;
		for (int i = 0; i < 8; i++) {
			double a = turn + Math.PI * 2 * i / 8;
			comet(f, c.add(Math.cos(a) * 13, 0, Math.sin(a) * 13), 44, 4, i % 3 == 0 ? 4 : 0);
		}
		for (int i = 0; i < 4; i++) {
			double a = turn + Math.PI / 8 + Math.PI * 2 * i / 4;
			comet(f, c.add(Math.cos(a) * 5, 0, Math.sin(a) * 5), 50, 3.2, 0);
		}
	}

	static void comet(Fight f, Vec3 target, int delay, double radius, int scatter) {
		ServerLevel level = f.level;
		Net.telegraph(level, Net.CIRCLE, target, radius, 0, 0, delay, Palette.WOUND);
		Vec3 from = target.add(Arena.HOLE_DIR.scale(70)).add(0, 8, 0);
		MetaSkull c = MetaSkull.shoot(level, MetaSkull.COMET, from, target.subtract(from).scale(1.0 / delay), delay + 4, 0.28);
		c.target = target;
		c.onImpact = s -> {
			Net.burst(level, Net.FLASH, target.add(0, 1, 0), radius, Palette.WOUND);
			Net.burst(level, Net.RIPPLE, target, radius * 2, Palette.BLUSH);
			level.sendParticles(ParticleTypes.SPLASH, target.x, target.y + 0.3, target.z, 80, radius * 0.5, 0.4, radius * 0.5, 0.6);
			level.playSound(null, BlockPos.containing(target), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3f, 0.6f);
			for (ServerPlayer p : f.live()) {
				if (flat(p.position(), target) <= radius && Math.abs(p.getY() - Arena.SURFACE) < 7 && !dived(p, 1.5)) {
					hurt(p, s.damage, SERAPH, s);
				}
			}
			if (scatter > 0) {
				skullRing(f, target.add(0, 1.2, 0), scatter, MetaSkull.OSSIFIED, 0.28, 130);
			}
		};
	}
}
