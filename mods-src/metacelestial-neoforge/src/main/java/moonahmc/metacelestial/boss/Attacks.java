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
 * Every attack pattern. Each one's numbers (damage, sizes, speeds, timing) are its block in the config: see MetaConfig.
 * The rules they all follow: anything that takes a big piece of your health is shown on the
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

	private Attacks() {
	}

	private static MetaConfig cfg() {
		return Metacelestial.config;
	}

	private static int ticks(double seconds) {
		return MetaConfig.ticks(seconds);
	}

	/** The share of your maximum health a skull of this kind takes. */
	static double skull(byte kind) {
		return (kind == MetaSkull.OSSIFIED ? cfg().skulls.ossifiedDamagePct : cfg().skulls.voidDamagePct) / 100;
	}

	/** One move of a phase's rotation, by the name it has in the config. `players` is who the "a player" counts are for. */
	static void play(Fight f, MetaConfig.Rotation r, String move, int players) {
		switch (move) {
			case "volley" -> volley(f, r.volley);
			case "latticeWall" -> lattice(f);
			case "haloSlash" -> haloSlash(f);
			case "rotRain" -> rotRain(f, r.rotRainCircles.of(players));
			case "twinBeams" -> twinBeams(f);
			case "cometFall" -> cometFall(f, r.comets.of(players), r.cometScatter);
			// one comet more, each bursting into one skull more
			case "cometFallHeavy" -> cometFall(f, Math.min(r.comets.max + 1, r.comets.base + 1 + r.comets.perPlayer * players), r.cometScatter + 1);
			case "waterPillars" -> waterPillars(f);
			case "gravityWells" -> gravityWells(f);
			case "accretionSpiral" -> spiral(f);
			case "haloGuillotine" -> guillotine(f);
			case "starfall" -> starfall(f);
			default -> {
			}
		}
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
	static void volley(Fight f, MetaConfig.Volley v) {
		ServerPlayer first = f.target();
		if (first == null) {
			return;
		}
		MetaConfig.VolleyShape shape = cfg().volley;
		int count = v.count + (v.countRandom > 0 ? f.random.nextInt(v.countRandom + 1) : 0);
		double ossified = v.ossifiedShare, speed = v.speed / 20;
		f.boss.anim("attack", "cast_volley");
		f.sound(SoundEvents.WITHER_SHOOT, 0.7f);
		int waves = count >= shape.thirdWaveFrom ? 3 : 2;
		int per = Math.max(3, count / waves);
		double spread = Math.toRadians(per >= shape.wideFromPerWave ? shape.wideSpreadDegrees : shape.spreadDegrees);
		int life = ticks(shape.skullLifeSeconds);
		for (int w = 0; w < waves; w++) {
			final int wave = w;
			f.later(ticks(shape.firstWaveSeconds) + w * ticks(shape.waveGapSeconds), () -> {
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
					byte kind = bone ? MetaSkull.OSSIFIED : MetaSkull.VOID;
					MetaSkull.shoot(f.level, kind, from.add(d.scale(1.5)), d.scale(bone ? speed * shape.ossifiedSpeedFactor : speed), life, skull(kind));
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
		MetaConfig.LatticeWall wall = cfg().latticeWall;
		Vec3 start = sea(t.position()).subtract(d.scale(Math.min(wall.distanceMax, Math.max(wall.distanceMin, dist - 4))));
		int cols = wall.columns, rows = wall.rows, warn = ticks(wall.warnSeconds), life = ticks(wall.skullLifeSeconds);
		double gap = wall.gap, rowHeight = wall.rowHeight, speed = wall.speed / 20;
		Vec3 edge = start.subtract(side.scale(cols / 2 * gap));
		Net.telegraph(f.level, Net.LINE, edge, Math.max(1, (cols - 1) * gap), 1.2, (float) Math.atan2(side.z, side.x), warn, Palette.WOUND);
		f.level.playSound(null, BlockPos.containing(start), SoundEvents.SKELETON_AMBIENT, SoundSource.HOSTILE, 4f, 0.5f);
		f.boss.anim("attack", "cast_slash");
		f.later(warn, () -> {
			for (int c = 0; c < cols; c++) {
				for (int r = 0; r < rows; r++) {
					Vec3 at = edge.add(side.scale(c * gap)).add(0, 0.6 + r * rowHeight, 0);
					byte kind = c % 2 == 1 ? MetaSkull.OSSIFIED : MetaSkull.VOID;
					MetaSkull.shoot(f.level, kind, at, d.scale(speed), life, skull(kind));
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
			MetaSkull.shoot(f.level, kind, center.add(d.scale(1.2)), d.scale(speed), life, skull(kind));
		}
	}

	/** Phase 7's Accretion Spiral: rotating arms of Void skulls with Ossified ones scattered between them. */
	static void spiral(Fight f) {
		f.boss.anim("attack", "cast_volley");
		f.sound(SoundEvents.WITHER_SHOOT, 0.5f);
		MetaConfig.AccretionSpiral spiral = cfg().accretionSpiral;
		int arms = spiral.arms, steps = spiral.steps, every = ticks(spiral.stepSeconds);
		int voidLife = ticks(spiral.voidLifeSeconds), boneLife = ticks(spiral.ossifiedLifeSeconds);
		double voidSpeed = spiral.voidSpeed / 20, boneSpeed = spiral.ossifiedSpeed / 20;
		double base = f.random.nextDouble() * Math.PI * 2;
		double turn = Math.toRadians(spiral.turnDegrees) * (f.random.nextBoolean() ? 1 : -1);
		Net.burst(f.level, Net.RIPPLE, sea(f.boss.position()), 8, Palette.WOUND);
		f.during(12, steps * every, i -> {
			if (i % every != 0) {
				return;
			}
			int k = i / every;
			Vec3 o = sea(f.boss.position()).add(0, 1.2, 0);
			for (int arm = 0; arm < arms; arm++) {
				double a = base + k * turn + arm * Math.PI * 2 / arms;
				Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
				MetaSkull.shoot(f.level, MetaSkull.VOID, o.add(d.scale(2)), d.scale(voidSpeed), voidLife, skull(MetaSkull.VOID));
			}
			double a = base + k * turn + Math.PI / arms + (k % arms) * Math.PI * 2 / arms;
			Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
			MetaSkull.shoot(f.level, MetaSkull.OSSIFIED, o.add(d.scale(2)), d.scale(boneSpeed), boneLife, skull(MetaSkull.OSSIFIED));
			if (k % 3 == 0) {
				f.level.playSound(null, f.boss.blockPosition(), SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 2.5f, 0.6f);
			}
		});
	}

	/** Phase 7's Field Hunter: a dense Void barrage at an Inversion Field. Whoever is in it dodges while they shoot. */
	static void fieldHunter(Fight f, Fields.Field field) {
		Vec3 c = sea(field.center);
		MetaConfig.FieldHunter hunter = cfg().fieldHunter;
		int warn = ticks(hunter.warnSeconds), gap = ticks(hunter.gapSeconds), life = ticks(hunter.skullLifeSeconds);
		double speed = hunter.speed / 20;
		Net.telegraph(f.level, Net.RING, c, field.radius, 1.0, 0, warn, Palette.WOUND);
		f.boss.anim("attack", "cast_volley");
		f.sound(SoundEvents.WITHER_AMBIENT, 0.5f);
		f.during(warn, hunter.skulls * gap, i -> {
			if (i % gap != 0) {
				return;
			}
			Vec3 from = f.boss.muzzle();
			double a = f.random.nextDouble() * Math.PI * 2, r = Math.sqrt(f.random.nextDouble()) * field.radius * 0.85;
			Vec3 aim = c.add(Math.cos(a) * r, 0.9, Math.sin(a) * r).subtract(from).normalize();
			MetaSkull.shoot(f.level, MetaSkull.VOID, from.add(aim.scale(1.5)), aim.scale(speed), life, skull(MetaSkull.VOID));
		});
	}

	// ------------------------------------------------------------------ the rings

	/**
	 * A Halo Slash: one ring drops to the water and sweeps outward across it. A ring on the water warns 1.5 seconds
	 * ahead; jump over it, fly over it or be under it.
	 */
	static void haloSlash(Fight f) {
		Vec3 c = sea(f.boss.position());
		MetaConfig.HaloSlash slash = cfg().haloSlash;
		double from = slash.startRadius, to = slash.endRadius, reach = slash.reach, damage = slash.damagePct / 100;
		int warn = ticks(slash.warnSeconds), sweep = ticks(slash.sweepSeconds);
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
				if (Math.abs(d - r) < reach && p.getY() < Arena.SURFACE + 0.6 && !dived(p, 1.0) && hit.add(p.getUUID())) {
					hurt(p, damage, SERAPH, null);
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
		MetaConfig.HaloGuillotine blade = cfg().haloGuillotine;
		int blades = blade.blades, warn = ticks(blade.warnSeconds);
		double length = blade.length, half = blade.halfWidth, damage = blade.damagePct / 100;
		// what's drawn is a little narrower than what hits, as it always was
		double shown = Math.max(1, half * 1.74);
		double base = f.random.nextDouble() * Math.PI;
		for (int j = 0; j < blades; j++) {
			final int n = j;
			f.later(1 + j * ticks(blade.gapSeconds), () -> {
				ServerPlayer t = targets.get(n % targets.size());
				if (!t.isAlive() || t.level() != f.level) {
					return;
				}
				double a = base + n * Math.PI / blades;
				Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a));
				Vec3 start = sea(t.position()).subtract(d.scale(length / 2)), end = start.add(d.scale(length));
				Net.telegraph(f.level, Net.LINE, start, length, shown, (float) a, warn, Palette.WOUND);
				f.level.playSound(null, t.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2f, 0.5f);
				f.later(warn, () -> {
					Net.beam(f.level, start.add(0, 0.6, 0), end.add(0, 0.6, 0), shown, 8, Palette.BONE);
					f.level.playSound(null, BlockPos.containing(start.add(d.scale(length / 2))), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 3f, 0.5f);
					for (ServerPlayer p : f.live()) {
						if (toSegment(p.position(), start, end) < half && p.getY() < Arena.SURFACE + 40 && !dived(p, 1.5)) {
							hurt(p, damage, SERAPH, null);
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
		MetaConfig.EventHorizon horizon = cfg().eventHorizon;
		double from = horizon.startRadius, to = horizon.endRadius, damage = horizon.damagePct / 100;
		int time = ticks(horizon.closeSeconds);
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
					hurt(p, damage, SERAPH, null);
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
		MetaConfig.CollapseWave wave = cfg().collapseWave;
		double from = wave.startRadius, to = wave.endRadius, damage = wave.damagePct / 100;
		int warn = ticks(wave.warnSeconds), sweep = ticks(wave.sweepSeconds);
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
					hurt(p, damage, SERAPH, null);
					Collapse.give(p, seconds);
					Net.to(p, new Net.Burst(Net.FLASH, p.getX(), p.getY() + 1, p.getZ(), 3f, Palette.BONE));
				}
			}
		});
		// whoever was standing right under it when it began
		f.later(warn, () -> {
			for (ServerPlayer p : f.live()) {
				if (flat(p.position(), c) <= from && !dived(p, 1.0) && hit.add(p.getUUID())) {
					hurt(p, damage, SERAPH, null);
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
		MetaConfig.RotRain rain = cfg().rotRain;
		int warn = ticks(rain.warnSeconds), gap = ticks(rain.gapSeconds);
		double damage = rain.damagePct / 100;
		for (int i = 0; i < circles; i++) {
			ServerPlayer t = targets.get(i % targets.size());
			double a = f.random.nextDouble() * Math.PI * 2, r = i < targets.size() ? f.random.nextDouble() * 2 : 4 + f.random.nextDouble() * 6;
			Vec3 at = sea(t.position()).add(Math.cos(a) * r, 0, Math.sin(a) * r);
			double radius = rain.radius;
			f.later(1 + i * gap, () -> {
				Net.telegraph(f.level, Net.CIRCLE, at, radius, 0, 0, warn, Palette.WOUND);
				f.level.playSound(null, BlockPos.containing(at), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.5f, 1.4f);
				f.later(warn, () -> {
					Net.burst(f.level, Net.PILLAR, at, radius, Palette.WOUND);
					f.level.sendParticles(ParticleTypes.DRAGON_BREATH, at.x, at.y + 3, at.z, 50, radius * 0.5, 3, radius * 0.5, 0.01);
					f.level.playSound(null, BlockPos.containing(at), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 1.5f, 0.6f);
					for (ServerPlayer p : f.live()) {
						if (flat(p.position(), at) <= radius && p.getY() < Arena.SURFACE + 14 && !dived(p, 1.5)) {
							hurt(p, damage, ROT, null);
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
		MetaConfig.TwinBeams beams = cfg().twinBeams;
		double a0 = toPlayer - sign * Math.toRadians(beams.leadDegrees), arc = sign * Math.toRadians(beams.arcDegrees);
		double length = beams.length, half = beams.halfWidth, damage = beams.damagePct / 100;
		int warn = ticks(beams.warnSeconds), sweep = ticks(beams.sweepSeconds), rehit = ticks(beams.rehitSeconds);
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
				Net.beam(f.level, c, e1, half, 4, Palette.WOUND);
				Net.beam(f.level, c, e2, half, 4, Palette.WOUND);
				Net.beam(f.level, f.boss.center(), c, 1.0, 4, Palette.BLUSH);
			}
			if (i % 10 == 0) {
				f.level.playSound(null, f.boss.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 3f, 0.6f);
			}
			for (ServerPlayer p : f.live()) {
				if (toSegment(p.position(), e2, e1) < half && p.getY() < Arena.SURFACE + 5 && !dived(p, 1.0)) {
					Integer was = last.get(p.getUUID());
					if (was == null || i - was > rehit) {
						last.put(p.getUUID(), i);
						hurt(p, damage, SERAPH, null);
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
		MetaConfig.GravityWells wells = cfg().gravityWells;
		double pull = wells.pullRadius, burst = wells.burstRadius, damage = wells.damagePct / 100;
		int time = ticks(wells.seconds);
		for (int i = 0; i < wells.wells; i++) {
			ServerPlayer t = targets.get(i % targets.size());
			double a = f.random.nextDouble() * Math.PI * 2, r = 7 + f.random.nextDouble() * 6;
			Vec3 at = sea(t.position()).add(Math.cos(a) * r, 0, Math.sin(a) * r);
			// the pull itself is done by each player's own client from this telegraph, so it's smooth
			Net.telegraph(f.level, Net.VORTEX, at, pull, burst, 0, time, Palette.BLUSH);
			f.later(time, () -> {
				Net.burst(f.level, Net.FLASH, at.add(0, 1, 0), burst, Palette.BLUSH);
				f.level.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2f, 1.4f);
				for (ServerPlayer p : f.live()) {
					if (flat(p.position(), at) <= burst && p.getY() < Arena.SURFACE + 8) {
						hurt(p, damage, SERAPH, null);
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
		MetaConfig.WaterPillars pillars = cfg().waterPillars;
		int warn = ticks(pillars.warnSeconds), every = ticks(pillars.stepSeconds);
		for (int k = 0; k < Math.min(pillars.lines, targets.size()); k++) {
			ServerPlayer t = targets.get(k);
			Vec3 to = sea(t.position()).subtract(from);
			double dist = to.length();
			if (dist < 1) {
				continue;
			}
			Vec3 d = to.scale(1 / dist);
			int steps = (int) Math.min(pillars.pillarsMost, (dist + 10) / pillars.spacing);
			for (int s = 0; s < steps; s++) {
				Vec3 at = from.add(d.scale(6 + s * pillars.spacing));
				f.later(1 + s * every, () -> {
					Net.telegraph(f.level, Net.CIRCLE, at, pillars.radius, 0, 0, warn, Palette.BLUSH);
					f.later(warn, () -> pillar(f, at));
				});
			}
		}
	}

	private static void pillar(Fight f, Vec3 at) {
		MetaConfig.WaterPillars pillars = cfg().waterPillars;
		Net.burst(f.level, Net.PILLAR, at, pillars.radius, 0xBFD9FF);
		f.level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.3, at.z, 30, 0.8, 0.3, 0.8, 0.5);
		f.level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 2.5, at.z, 6, 0.5, 2, 0.5, 0.02);
		f.level.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 1.2f, 0.7f);
		for (ServerPlayer p : f.live()) {
			if (flat(p.position(), at) <= pillars.radius + 0.2 && p.getY() > Arena.SURFACE - 1.3 && p.getY() < Arena.SURFACE + 5) {
				hurt(p, pillars.damagePct / 100, SERAPH, null);
				if (pillars.launch > 0) {
					Net.to(p, new Net.Push(0, (float) pillars.launch, 0)); // 1.15 is about 7 blocks up
				}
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
			f.later(1 + i * ticks(cfg().comets.gapSeconds), () -> comet(f, at, ticks(cfg().comets.fallSeconds), cfg().comets.radius,
					scatter + (scatter > 0 ? f.random.nextInt(3) : 0)));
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
		MetaConfig.Starfall star = cfg().starfall;
		int ring = star.ringComets, cross = star.crossComets;
		for (int i = 0; i < ring; i++) {
			double a = turn + Math.PI * 2 * i / ring;
			comet(f, c.add(Math.cos(a) * star.ringRadius, 0, Math.sin(a) * star.ringRadius), ticks(star.ringFallSeconds), star.ringCometRadius,
					i % 3 == 0 ? star.ringScatter : 0);
		}
		for (int i = 0; i < cross; i++) {
			double a = turn + Math.PI / Math.max(1, ring) + Math.PI * 2 * i / cross;
			comet(f, c.add(Math.cos(a) * star.crossRadius, 0, Math.sin(a) * star.crossRadius), ticks(star.crossFallSeconds), star.crossCometRadius, 0);
		}
	}

	static void comet(Fight f, Vec3 target, int delay, double radius, int scatter) {
		ServerLevel level = f.level;
		Net.telegraph(level, Net.CIRCLE, target, radius, 0, 0, delay, Palette.WOUND);
		Vec3 from = target.add(Arena.HOLE_DIR.scale(55)).add(0, 8, 0);
		MetaSkull c = MetaSkull.shoot(level, MetaSkull.COMET, from, target.subtract(from).scale(1.0 / delay), delay + 4, cfg().comets.damagePct / 100);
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
				skullRing(f, target.add(0, 1.2, 0), scatter, MetaSkull.OSSIFIED, cfg().comets.scatterSpeed / 20, ticks(cfg().comets.scatterLifeSeconds));
			}
		};
	}
}
