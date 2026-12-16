package moonahmc.saprocelestial.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import moonahmc.saprocelestial.Net;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.Saprocelestial;
import moonahmc.saprocelestial.boss.AnomalyEntity;
import moonahmc.saprocelestial.boss.FallenStarEntity;
import moonahmc.saprocelestial.boss.HaloGeyser;
import moonahmc.saprocelestial.boss.SaproIllusion;
import moonahmc.saprocelestial.boss.SaproSkull;
import moonahmc.saprocelestial.boss.SaproTarget;
import moonahmc.saprocelestial.boss.SaproWither;
import moonahmc.saprocelestial.boss.SunderedHalo;
import moonahmc.saprocelestial.world.Arena;
import moonahmc.saprocelestial.world.EggRitualEntity;
import moonahmc.saprocelestial.world.NucleoBlockEntity;
import moonahmc.saprocelestial.world.SaproEggBlockEntity;
import moonahmc.saprocelestial.world.SingularityPortal;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything in the world that isn't a model: the boss's halo rings in all their shapes (behind its heads, the Orrery,
 * the Wheel, the Nova), shields and the Horizon Veil, black holes, geysers, the things a mechanic asks you to hit,
 * warnings on the water, beams and bursts, the egg's rings, the inside-out cubes and their fields.
 * <p>
 * All of it is flat colour built fresh each frame and drawn in a handful of calls after the water, mostly as light
 * (added to what's behind it), so the order things are drawn in doesn't matter.
 */
public final class WorldFx {
	/** Filled by the block entity renderers as the frame goes, emptied here. */
	static final List<SaproEggBlockEntity> eggs = new ArrayList<>();
	static final List<NucleoBlockEntity> nucleos = new ArrayList<>();

	private static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0), Z = new Vec3(0, 0, 1), WEST = new Vec3(-1, 0, 0);
	private static final double[] ORRERY_RADII = {12, 18, 24};
	private static final double[] WHEEL_RADII = {3.2, 6.4, 9.6};
	private static final int[] WHEEL_COLORS = {Palette.GOLD, Palette.WOUND, Palette.MINT, Palette.ROYAL_ROT, Palette.BLUSH, Palette.BONE};
	private static final double FACET_SHELL = 6;
	private static final int HEAD = 0, ORRERY = 1, WHEEL = 2, NOVA = 3, GONE = 4;

	// the boss's three rings, as they are right now (they ease from one shape to the next)
	private static final Vec3[] ringOff = {Vec3.ZERO, Vec3.ZERO, Vec3.ZERO}, ringU = {X, X, X}, ringV = {Y, Y, Y};
	private static final double[] ringRadius = {1.4, 1, 1}, ringTube = {0.05, 0.05, 0.05}, ringAngle = new double[3], ringAlpha = new double[3];
	private static boolean ringsKnown;
	private static double wheelRot, wheelAlpha, novaSpin, lastTime = -1;

	// this frame
	private static BufferBuilder g, tex, dark;
	private static Vec3 cam = Vec3.ZERO;
	private static double time, dt;
	private static float partial;
	private static boolean fine;
	private static boolean failed;

	private WorldFx() {
	}

	static void render(PoseStack pose, Camera camera, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			eggs.clear();
			nucleos.clear();
			return;
		}
		Draw.frame();
		partial = partialTick;
		time = ClientFight.time(partialTick);
		dt = lastTime < 0 ? 0 : Mth.clamp(time - lastTime, 0, 5);
		lastTime = time;
		cam = camera.getPosition();
		Matrix4f matrix = pose != null ? pose.last().pose() : new Matrix4f();
		Draw.space(matrix, cam.x, cam.y, cam.z);
		Vector3f left = camera.getLeftVector(), up = camera.getUpVector(), look = camera.getLookVector();
		Draw.right = new Vec3(-left.x, -left.y, -left.z);
		Draw.up = new Vec3(up.x, up.y, up.z);
		Draw.forward = new Vec3(look.x, look.y, look.z);
		fine = ClientConfig.quality() != ClientConfig.Quality.LOW;
		Draw.smooth(ClientConfig.shaderPack());
		try {
			draw(level);
		} catch (RuntimeException e) {
			if (!failed) {
				failed = true;
				Saprocelestial.LOG.error("Drawing the fight's effects failed (shown once)", e);
			}
		} finally {
			eggs.clear();
			nucleos.clear();
			Draw.smooth(false);
			Draw.frame();
		}
	}

	private static boolean near(Vec3 at, double range) {
		return at.distanceToSqr(cam) < range * range;
	}

	private static void draw(ClientLevel level) {
		Net.FightState s = ClientFight.state;
		boolean arena = Arena.is(level);
		if (arena && ClientConfig.shaderPack()) {
			// a shader pack owns the sky: the hole and the Orrery's stars are put in the world, behind everything else here
			DrownedSky.inWorld(Minecraft.getInstance(), cam, time);
		}
		List<Entity> mine = new ArrayList<>();
		for (Entity e : level.entitiesForRendering()) {
			if (e instanceof SingularityPortal p) {
				// black holes first: their bodies are solid, everything after is light
				Vec3 c = p.getPosition(partial).add(0, p.radius(), 0);
				float open = p.open(partial);
				if (open > 0.02f && near(c, 400)) {
					BlackHole.draw(c, p.radius() * open, cam, null, true, 0.9 + 0.1 * Math.sin(time * 0.13), time, ClientConfig.quality());
				}
			} else if (e instanceof SaproTarget || e instanceof HaloGeyser || e instanceof FallenStarEntity || e instanceof AnomalyEntity
					|| e instanceof SaproSkull || e instanceof SunderedHalo || e instanceof EggRitualEntity || e instanceof SaproIllusion) {
				mine.add(e);
			}
		}

		// the inside-out cubes are solid
		BufferBuilder solid = Draw.quads();
		for (NucleoBlockEntity be : nucleos) {
			inversion(solid, Vec3.atCenterOf(be.getBlockPos()), 1, time + be.getBlockPos().hashCode() % 40, false);
		}
		for (Entity e : mine) {
			if (e instanceof AnomalyEntity) {
				inversion(solid, e.getPosition(partial).add(0, 0.25, 0), 0.5, time + e.getId() * 7, true);
			}
		}
		Draw.flushSolid(solid);

		dark = Draw.quads();
		g = Draw.glowQuads();
		tex = Draw.texQuads();

		for (SaproEggBlockEntity be : eggs) {
			Vec3 c = Vec3.atBottomCenterOf(be.getBlockPos()).add(0, 0.5, 0);
			double grown = be.turnedAt <= 0 ? 1 : Mth.clamp((level.getGameTime() - be.turnedAt + partial) / 20.0, 0, 1);
			eggRings(g, c, time + be.getBlockPos().hashCode() % 100, 1 - Math.pow(1 - grown, 3), 1, 1);
			glow(c, 1.3, Palette.GOLD, 0.22 + 0.5 * (1 - grown));
		}
		for (NucleoBlockEntity be : nucleos) {
			Vec3 c = Vec3.atCenterOf(be.getBlockPos());
			double age = be.age + partial;
			// it blinks before it starves
			boolean starving = !be.fed && age > NucleoBlockEntity.STARVE_TICKS - 60;
			double a = starving ? 0.5 + 0.5 * Math.sin(age * 0.9) : 1;
			field(c, be.radius(), a * Math.min(1, age / 12));
			glow(c, 0.9, Palette.BONE, 0.5);
		}
		for (Entity e : mine) {
			if (e instanceof SaproTarget t) {
				target(t);
			} else if (e instanceof HaloGeyser gy) {
				geyser(gy);
			} else if (e instanceof FallenStarEntity st) {
				fallenStar(st);
			} else if (e instanceof AnomalyEntity an) {
				Vec3 c = an.getPosition(partial).add(0, 0.25, 0);
				field(c, an.radius(), 0.8 + 0.2 * Math.sin(time * 1.3));
				glow(c, 0.7, Palette.BONE, 0.5 + 0.3 * Math.sin(time * 2.1));
			} else if (e instanceof SaproSkull sk) {
				skull(sk);
			} else if (e instanceof SunderedHalo h) {
				halo(h);
			} else if (e instanceof EggRitualEntity r) {
				ritual(r);
			} else if (e instanceof SaproIllusion il) {
				Vec3 feet = il.getPosition(partial);
				headRings(feet, Mth.lerp(partial, il.yRotO, il.getYRot()), 1);
			}
		}

		if (arena && s.active()) {
			boss(level, s);
		} else {
			ringsKnown = false;
			wheelAlpha = 0;
		}
		if (arena) {
			for (ClientFight.Tele t : ClientFight.telegraphs) {
				telegraph(t);
			}
			SeaSteps.draw(g, time);
		}
		for (ClientFight.BeamFx b : ClientFight.beams) {
			beam(b);
		}
		for (ClientFight.BurstFx b : ClientFight.bursts) {
			burst(b);
		}

		Draw.flush(dark, false, true, false);
		Draw.flush(g, true, true, false);
		Draw.flushTex(tex, BlackHole.GLOW, true, true);
	}

	// ------------------------------------------------------------------ small pieces

	private static void glow(Vec3 c, double half, int rgb, double alpha) {
		Draw.billboardTex(tex, c, half, Draw.argb(rgb, alpha));
	}

	/** A four-pointed star that faces you. */
	private static void sparkle(Vec3 c, double size, int rgb, double alpha) {
		Vec3 r = Draw.right, u = Draw.up;
		double thin = size * 0.07;
		int col = Draw.argb(rgb, alpha);
		Draw.quad(g, c.subtract(r.scale(size)), c.subtract(u.scale(thin)), c.add(r.scale(size)), c.add(u.scale(thin)), col);
		Draw.quad(g, c.subtract(u.scale(size)), c.subtract(r.scale(thin)), c.add(u.scale(size)), c.add(r.scale(thin)), col);
	}

	private static int segments(double radius) {
		int n = (int) Mth.clamp(20 + radius * 5, 24, 128);
		return fine ? n : Math.max(16, n / 2);
	}

	/** A glowing ring: a bone-white tube with a coloured edge, and a wide faint one round it for bloom. */
	private static void ring(Vec3 c, Vec3 u, Vec3 v, double radius, double tube, double from, double to, int rgb, double alpha) {
		int seg = segments(radius);
		Draw.torus(g, c, u, v, radius, tube, seg, fine ? 6 : 4, from, to, Draw.argb(Palette.mix(rgb, Palette.BONE, 0.8f), alpha), Draw.argb(rgb, alpha * 0.8));
		if (fine) {
			Draw.torus(g, c, u, v, radius, tube * 3.2, seg, 4, from, to, Draw.argb(rgb, alpha * 0.16), Draw.argb(rgb, alpha * 0.05));
		}
	}

	private static void ring(Vec3 c, Vec3 u, Vec3 v, double radius, double tube, int rgb, double alpha) {
		ring(c, u, v, radius, tube, 0, Math.PI * 2, rgb, alpha);
	}

	/** A ring lying flat (on the water, usually). */
	private static void flat(VertexConsumer buf, double x, double y, double z, double inner, double outer, int in, int out) {
		Draw.annulus(buf, new Vec3(x, y, z), X, Z, Math.max(0, inner), outer, segments(outer), in, out);
	}

	private static void flatArc(VertexConsumer buf, double x, double y, double z, double inner, double outer, double from, double to, int in, int out) {
		Draw.annulus(buf, new Vec3(x, y, z), X, Z, Math.max(0, inner), outer, segments(outer), from, to, in, out);
	}

	/** A force field: clear in the middle, bright where you see it edge on, with a shimmer running over it. */
	private static void shell(VertexConsumer buf, Vec3 c, double radius, int edge, int middle, double edgeAlpha, double middleAlpha, double flicker) {
		final double ex = cam.x - c.x, ey = cam.y - c.y, ez = cam.z - c.z, t = time;
		int around = fine ? 28 : 16, updown = fine ? 16 : 10;
		Draw.sphere(buf, c, radius, around, updown, (nx, ny, nz) -> {
			double vx = ex - nx * radius, vy = ey - ny * radius, vz = ez - nz * radius;
			double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
			double facing = len < 1e-6 ? 1 : Math.abs(nx * vx + ny * vy + nz * vz) / len;
			double rim = (1 - facing) * (1 - facing);
			double shimmer = flicker <= 0 ? 1
					: 1 - flicker + flicker * (0.5 + 0.5 * Math.sin(nx * 13 + t * 0.31) * Math.sin(ny * 17 - t * 0.23) * Math.sin(nz * 11 + t * 0.17));
			return Draw.mix(Draw.argb(middle, middleAlpha * shimmer), Draw.argb(edge, edgeAlpha * shimmer), rim);
		});
	}

	/** A number from 0 to 1 that is always the same for the same seed and index. */
	private static double rnd(long seed, int i) {
		long z = seed + i * 0x9E3779B97F4A7C15L;
		z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
		z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
		z ^= z >>> 31;
		return (z >>> 11) / (double) (1L << 53);
	}

	private static Vec3 rndDir(long seed, int i) {
		double y = rnd(seed, i * 2) * 2 - 1, a = rnd(seed, i * 2 + 1) * Math.PI * 2, r = Math.sqrt(Math.max(0, 1 - y * y));
		return new Vec3(Math.cos(a) * r, y, Math.sin(a) * r);
	}

	// ------------------------------------------------------------------ the egg and the cubes

	/**
	 * The egg's three angelic rings. `speed` and `wide` grow during the ritual. Takes any vertex consumer, so the item
	 * in your hand uses it too.
	 */
	static void eggRings(VertexConsumer buf, Vec3 c, double t, double grown, double speed, double wide) {
		if (grown <= 0.01) {
			return;
		}
		double bob = Math.sin(t * 0.07) * 0.04;
		double[] radius = {0.62, 0.78, 0.94}, tilt = {0.35, -0.55, 0.9}, turn = {0.045, -0.032, 0.021};
		for (int i = 0; i < 3; i++) {
			double spin = t * turn[i] * speed + i * 2.1;
			Vec3 axis = new Vec3(Math.cos(spin), 0, Math.sin(spin));
			Vec3 across = new Vec3(-Math.sin(spin), 0, Math.cos(spin));
			Vec3 v = across.scale(Math.cos(tilt[i])).add(Y.scale(Math.sin(tilt[i])));
			double r = radius[i] * grown * wide;
			Vec3 at = c.add(0, bob * (i - 1), 0);
			Draw.torus(buf, at, axis, v, r, 0.03, 32, 6, Draw.argb(Palette.BONE, 0.95), Draw.argb(Palette.GOLD, 0.8));
			Draw.torus(buf, at, axis, v, r, 0.09, 32, 4, Draw.argb(Palette.GOLD, 0.16), Draw.argb(Palette.GOLD, 0.04));
		}
	}

	/**
	 * The Calcified Nucleoagglomerate: a white cube and a black one, one growing as the other shrinks. Whichever is
	 * bigger is drawn inside out (only its far walls), so it wraps the smaller like an outline; when they cross they
	 * swap, white core in black shell to black core in white shell and back, for ever.
	 */
	static void inversion(VertexConsumer buf, Vec3 c, double scale, double t, boolean jitter) {
		double period = jitter ? 13 : 40;
		double s = 0.5 - 0.5 * Math.cos(t / period * Math.PI * 2);
		if (jitter) {
			s = Mth.clamp(s + 0.1 * Math.sin(t * 2.3) * Math.sin(t * 0.71), 0, 1);
		}
		double white = Mth.lerp(s, 0.15, 0.45) / 2 * scale, black = Mth.lerp(s, 0.45, 0.15) / 2 * scale;
		double a = t * 0.02;
		Vec3 x = new Vec3(Math.cos(a), 0, Math.sin(a)), z = new Vec3(-Math.sin(a), 0, Math.cos(a));
		boolean whiteOutside = white > black;
		Draw.cube(buf, c, x, Y, z, white, 0xFF000000 | Palette.BONE, whiteOutside);
		Draw.cube(buf, c, x, Y, z, black, 0xFF000000 | Palette.VOID_INK, !whiteOutside);
	}

	/** An Inversion Field: a faint white dome, and a line where it meets the sea. */
	private static void field(Vec3 c, double radius, double alpha) {
		if (!near(c, 300)) {
			return;
		}
		shell(g, c, radius, Palette.BONE, Palette.BONE, 0.42 * alpha, 0.015 * alpha, 0.5);
		double dy = Arena.SURFACE + 0.07 - c.y;
		if (Math.abs(dy) < radius) {
			double r = Math.sqrt(radius * radius - dy * dy);
			int col = Draw.argb(Palette.BONE, 0.7 * alpha);
			flat(g, c.x, c.y + dy, c.z, r - 0.18, r, col, col);
		}
	}

	private static void ritual(EggRitualEntity r) {
		Vec3 at = r.getPosition(partial);
		float t = r.stageTicks + partial;
		if (r.eggVisible()) {
			double hurry = r.stage() == EggRitualEntity.RISE ? 1 + 5 * Math.min(1, t / EggRitualEntity.RISE_TICKS) : 7;
			double wide = r.stage() == EggRitualEntity.RISE ? 1 + 0.5 * Math.min(1, t / EggRitualEntity.RISE_TICKS) : 1.5;
			Vec3 c = at.add(0, 0.5, 0);
			eggRings(g, c, time, 1, hurry, wide);
			glow(c, 1.6 * wide, Palette.BONE, 0.45);
		}
		float field = r.fieldRadius(partial);
		if (field > 0.05f) {
			shell(g, at, field, Palette.BLUSH, Palette.ROYAL_ROT, 0.85, 0.1, 0.6);
			shell(g, at, field * 0.97, Palette.ROYAL_ROT, Palette.ROYAL_ROT, 0.5, 0.0, 0.8);
			if (r.stage() == EggRitualEntity.COLLAPSE) {
				glow(at, 2 + (EggRitualEntity.FIELD_RADIUS - field) * 1.5, Palette.BONE, 0.9);
			}
		}
	}

	// ------------------------------------------------------------------ things in the fight

	private static void geyser(HaloGeyser gy) {
		Vec3 p = gy.getPosition(partial);
		if (!near(p, 320)) {
			return;
		}
		boolean ready = gy.ready();
		double a = ready ? 1 : 0.28;
		double y = p.y + 0.07, r = HaloGeyser.RADIUS;
		int mint = Palette.MINT;
		flat(g, p.x, y, p.z, r - 0.28, r, Draw.argb(mint, 0.9 * a), Draw.argb(mint, 0.9 * a));
		flat(g, p.x, y, p.z, 0, r - 0.28, Draw.argb(mint, 0.05 * a), Draw.argb(mint, 0.22 * a));
		// marks going round, so it can be seen to be alive
		for (int i = 0; i < 4; i++) {
			double from = time * 0.05 + i * Math.PI / 2;
			flatArc(g, p.x, y, p.z, r + 0.15, r + 0.4, from, from + 0.6, Draw.argb(mint, 0.7 * a), Draw.argb(mint, 0.0));
		}
		if (!ready) {
			return;
		}
		// the updraft: rings going up, and a faint column
		for (int i = 0; i < 4; i++) {
			double k = (time * 0.035 + i / 4.0) % 1.0;
			double fade = Math.sin(k * Math.PI);
			double rr = r * (0.9 - 0.25 * k);
			flat(g, p.x, y + k * HaloGeyser.COLUMN, p.z, rr - 0.12, rr, Draw.argb(mint, 0.55 * fade), Draw.argb(mint, 0.55 * fade));
		}
		int seg = 16;
		for (int i = 0; i < seg; i++) {
			double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg, rr = r * 0.85;
			int low = Draw.argb(mint, 0.14), high = Draw.argb(mint, 0);
			Draw.v(g, p.x + Math.cos(a0) * rr, y, p.z + Math.sin(a0) * rr, low);
			Draw.v(g, p.x + Math.cos(a1) * rr, y, p.z + Math.sin(a1) * rr, low);
			Draw.v(g, p.x + Math.cos(a1) * rr * 0.7, y + HaloGeyser.COLUMN, p.z + Math.sin(a1) * rr * 0.7, high);
			Draw.v(g, p.x + Math.cos(a0) * rr * 0.7, y + HaloGeyser.COLUMN, p.z + Math.sin(a0) * rr * 0.7, high);
		}
	}

	private static void fallenStar(FallenStarEntity st) {
		Vec3 c = st.getPosition(partial).add(0, st.getBbHeight() / 2, 0);
		int rgb = st.self() ? Palette.mix(Palette.MINT, Palette.GOLD, 0.5f) : Palette.MINT;
		double left = Mth.clamp(st.left() / (double) Math.max(1, st.total()), 0, 1);
		double beat = 1 + 0.15 * Math.sin(time * 0.35);
		// your own star is where your eyes are: seen from inside it would white out the view, so it thins out up close
		double seen = Mth.clamp((cam.distanceTo(c) - 2.0) / 2.5, 0, 1);
		if (seen > 0) {
			glow(c, 2.4 * beat, rgb, 0.9 * seen);
			sparkle(c, 1.7 * beat, Palette.BONE, 0.95 * seen);
			// a ring that runs down with the time it has left
			Vec3 u = Draw.right, v = Draw.up;
			Draw.annulus(g, c, v, u, 1.25, 1.42, 40, 0, Math.PI * 2 * left, Draw.argb(rgb, 0.95 * seen), Draw.argb(rgb, 0.95 * seen));
			Draw.annulus(g, c, v, u, 1.3, 1.37, 40, Draw.argb(rgb, 0.2 * seen), Draw.argb(rgb, 0.2 * seen));
		}
		// and a thread of light upward, to find it by
		Draw.beam(g, c, c.add(0, 40, 0), cam, 0.5, rgb, 0.5);
	}

	private static void skull(SaproSkull sk) {
		Vec3 c = sk.getPosition(partial).add(0, sk.getBbHeight() / 2, 0);
		if (!near(c, 220)) {
			return;
		}
		switch (sk.kind()) {
			case SaproSkull.OSSIFIED -> glow(c, 1.1, Palette.GOLD, 0.32 + 0.1 * Math.sin(time * 0.9 + sk.getId()));
			case SaproSkull.VOID -> {
				// a hole in the world: only its rim is lit
				int in = Draw.argb(Palette.WOUND, 0.95), out = Draw.argb(Palette.WOUND, 0);
				Draw.annulus(g, c, Draw.right, Draw.up, 0.62, 0.7, 16, in, in);
				Draw.annulus(g, c, Draw.right, Draw.up, 0.7, 1.0, 16, Draw.argb(Palette.WOUND, 0.5), out);
			}
			default -> {
				Vec3 v = sk.getDeltaMovement();
				double speed = v.length();
				int in = Draw.argb(Palette.WOUND, 0.95);
				Draw.annulus(g, c, Draw.right, Draw.up, 1.55, 1.75, 24, in, in);
				Draw.annulus(g, c, Draw.right, Draw.up, 1.75, 2.6, 24, Draw.argb(Palette.WOUND, 0.6), Draw.argb(Palette.WOUND, 0));
				glow(c, 4.5, Palette.WOUND, 0.5);
				if (speed > 0.01) {
					Draw.beam(g, c, c.subtract(v.scale(12 / speed)), cam, 3.0, Palette.WOUND, 0.6);
				}
			}
		}
	}

	private static void target(SaproTarget t) {
		Vec3 c = t.getPosition(partial).add(0, t.getBbHeight() / 2, 0);
		Vector3f d = t.dir();
		Vec3 dir = new Vec3(d.x, d.y, d.z);
		if (dir.lengthSqr() < 1e-6) {
			dir = Y;
		}
		dir = dir.normalize();
		boolean on = t.state() != 0;
		switch (t.kind()) {
			case SaproTarget.NODE -> {
				// a gold socket on its ring; mint once the ring is locked
				int rgb = on ? Palette.MINT : Palette.GOLD;
				ring(c, Y, WEST, 0.85, 0.1, rgb, 1);
				double a = time * 0.05;
				Vec3 x = new Vec3(Math.cos(a), Math.sin(a), 0), y = new Vec3(-Math.sin(a), Math.cos(a), 0);
				Draw.cube(g, c, x, y, Z, 0.26, Draw.argb(Palette.BONE, 0.9));
				glow(c, 1.6, rgb, 0.6);
				if (!on) {
					// which way each side turns the ring
					Vec3 across = Z.cross(dir);
					for (int side = -1; side <= 1; side += 2) {
						Vec3 base = c.add(dir.scale(side * 1.15)), tip = c.add(dir.scale(side * 1.75));
						int col = Draw.argb(Palette.GOLD, 0.85);
						Draw.quad(g, tip, base.add(across.scale(0.32)), base.add(dir.scale(side * 0.18)), base.subtract(across.scale(0.32)), col);
					}
				}
			}
			case SaproTarget.FACET -> {
				// a six-sided pane facing outward; mint while it's charged
				Vec3 u = Draw.side(dir), v = dir.cross(u);
				int rgb = on ? Palette.MINT : Palette.ROYAL_ROT;
				double a = on ? 0.9 : 0.5;
				Draw.annulus(g, c, u, v, 0, 0.92, 6, Draw.argb(rgb, a * 0.35), Draw.argb(rgb, a * 0.6));
				Draw.annulus(g, c, u, v, 0.84, 0.98, 6, Draw.argb(on ? Palette.BONE : Palette.BLUSH, a), Draw.argb(rgb, a));
				if (on) {
					glow(c, 1.5, Palette.MINT, 0.7);
				}
			}
			case SaproTarget.POINTER -> {
				// the wheel's gold arrow, pointing down at the segment that wins
				double bob = Math.sin(time * 0.4) * 0.15;
				Vec3 tip = c.add(0, -1.0 + bob, 0);
				int col = Draw.argb(Palette.GOLD, 0.95);
				Draw.quad(g, tip, c.add(-0.85, 0.75 + bob, 0), c.add(0, 0.45 + bob, 0), c.add(0.85, 0.75 + bob, 0), col);
				Draw.quad(g, tip, c.add(0, 0.75 + bob, -0.85), c.add(0, 0.45 + bob, 0), c.add(0, 0.75 + bob, 0.85), col);
				glow(c, 2.2, Palette.GOLD, 0.7);
				sparkle(c.add(0, bob, 0), 1.5, Palette.BONE, 0.6);
			}
			default -> {
				// the knot of a rot tether
				double beat = 1 + 0.2 * Math.sin(time * 0.6);
				Vec3 u = Draw.side(dir), v = dir.cross(u);
				ring(c, u, v, 0.7 * beat, 0.09, Palette.WOUND, 1);
				Draw.cube(g, c, u, v, dir, 0.3 * beat, Draw.argb(Palette.BONE, 0.85));
				glow(c, 1.8, Palette.WOUND, 0.75);
			}
		}
	}

	private static void halo(SunderedHalo h) {
		Vec3 c = h.getPosition(partial).add(0, h.getBbHeight() / 2, 0);
		boolean anchored = h.anchored();
		int rgb = anchored ? Palette.mix(Palette.GOLD, Palette.MINT, 0.6f) : Palette.GOLD;
		double[] radius = {2.4, 1.85, 1.3}, tilt = {1.35, 1.0, 0.6};
		double speed = anchored ? 0.05 : 0.22;
		for (int i = 0; i < 3; i++) {
			double spin = time * speed * (i % 2 == 0 ? 1 : -1.3) + i * 1.3;
			Vec3 axis = new Vec3(Math.cos(spin), 0, Math.sin(spin));
			Vec3 across = new Vec3(-Math.sin(spin), 0, Math.cos(spin));
			Vec3 v = across.scale(Math.cos(tilt[i])).add(Y.scale(Math.sin(tilt[i])));
			ring(c, axis, v, radius[i], 0.11, rgb, 1);
		}
		glow(c, 6.5, rgb, 0.55 + 0.15 * Math.sin(time * 0.5));
		sparkle(c, 3.4, Palette.BONE, 0.5);
		if (anchored) {
			// a pillar of light, so the gunners can find it
			Draw.beam(g, c.add(0, -80, 0), c.add(0, 140, 0), cam, 3.0, Palette.MINT, 0.55);
		}
	}

	// ------------------------------------------------------------------ the boss

	/** The three rings as they sit behind the heads: also what a Mirror illusion wears. */
	private static void headForm(float yaw, int k, Vec3[] out) {
		double yr = Math.toRadians(yaw);
		Vec3 fwd = new Vec3(-Math.sin(yr), 0, Math.cos(yr)), side = new Vec3(Math.cos(yr), 0, Math.sin(yr));
		Vec3 off = switch (k) {
			case 0 -> new Vec3(0, 1.62, 0).subtract(fwd.scale(0.95));
			case 1 -> side.scale(1.69).add(0, 1.05, 0).subtract(fwd.scale(0.6));
			default -> side.scale(-1.69).add(0, 1.05, 0).subtract(fwd.scale(0.6));
		};
		double lean = Math.toRadians(14);
		out[0] = off;
		out[1] = side;
		out[2] = Y.scale(Math.cos(lean)).subtract(fwd.scale(Math.sin(lean)));
	}

	private static void headRings(Vec3 feet, float yaw, double alpha) {
		Vec3 center = feet.add(0, 5.25 * 0.55, 0);
		Vec3[] f = new Vec3[3];
		for (int k = 0; k < 3; k++) {
			headForm(yaw, k, f);
			double angle = time * 0.035 * (k == 0 ? 1 : -1.25);
			arcs(center.add(f[0]), f[1], f[2], k == 0 ? 1.45 : 1.02, 0.055, angle, 2, 0.35, Palette.GOLD, alpha);
		}
	}

	/** A ring broken by `gaps` gaps of half-width `gap` (radians), the first one centred at `angle`. */
	private static void arcs(Vec3 c, Vec3 u, Vec3 v, double radius, double tube, double angle, int gaps, double gap, int rgb, double alpha) {
		if (gaps <= 0 || gap <= 0.001) {
			ring(c, u, v, radius, tube, rgb, alpha);
			return;
		}
		double step = Math.PI * 2 / gaps;
		for (int i = 0; i < gaps; i++) {
			ring(c, u, v, radius, tube, angle + i * step + gap, angle + (i + 1) * step - gap, rgb, alpha);
		}
	}

	private static double ease(double tau) {
		return 1 - Math.exp(-dt / tau);
	}

	private static double turnToward(double from, double to, double k) {
		double d = (to - from) % (Math.PI * 2);
		if (d > Math.PI) {
			d -= Math.PI * 2;
		} else if (d < -Math.PI) {
			d += Math.PI * 2;
		}
		return from + d * k;
	}

	private static void boss(ClientLevel level, Net.FightState s) {
		Vec3 feet = ClientFight.boss(partial);
		float yaw = 0;
		if (level.getEntity(s.bossId()) instanceof SaproWither w) {
			feet = w.getPosition(partial);
			yaw = Mth.rotLerp(partial, w.yBodyRotO, w.yBodyRot);
		}
		Vec3 c = feet.add(0, 5.25 * 0.55, 0);
		if (!near(c, 600)) {
			return;
		}
		boolean dying = s.has(Net.DYING), spinning = s.has(Net.WHEEL_SPIN);
		boolean orrery = (s.orrery() >> 21 & 1) != 0;
		boolean charging = s.nova() > 0;
		boolean mini = s.has(Net.NOVA_MINI);
		boolean mirror = s.phase() == 6 && s.wheel() == 5 && !spinning;
		boolean wheel = s.phase() == 6 && !mirror;
		int form = s.has(Net.HALO_OUT) || dying ? GONE : charging ? NOVA : orrery ? ORRERY : wheel ? WHEEL : HEAD;
		double charge = s.nova();
		double flare = 1 + 1.5 * ClientFight.pulse;
		boolean stagger = s.has(Net.STAGGER);

		novaSpin += dt * (0.05 + 0.3 * charge);
		Vec3[] f = new Vec3[3];
		for (int k = 0; k < 3; k++) {
			double radius, tube, gap = 0, alpha = 1;
			int gaps = 0, rgb = Palette.GOLD;
			double angle = ringAngle[k];
			boolean snapAngle = false;
			switch (form) {
				case ORRERY -> {
					f[0] = Vec3.ZERO;
					f[1] = Y;
					f[2] = WEST;
					radius = ORRERY_RADII[k];
					tube = 0.17;
					gaps = 1;
					gap = 0.1;
					// the notch: clock angle 0 is straight up, turning clockwise as seen from the north
					angle = turnToward(angle, (s.orrery() >> (k * 3) & 7) * Math.PI / 4, ease(2.5));
					if ((s.orrery() >> (18 + k) & 1) != 0) {
						rgb = Palette.MINT;
					}
				}
				case WHEEL -> {
					f[0] = Vec3.ZERO;
					f[1] = Y;
					f[2] = WEST;
					radius = WHEEL_RADII[k];
					tube = 0.1;
					angle = wheelRot;
				}
				case NOVA -> {
					double a = novaSpin * (0.8 + 0.35 * k) + k * 2.1, b = novaSpin * (0.6 + 0.25 * k) + k * 1.3;
					Vec3 u = new Vec3(Math.cos(a), 0, Math.sin(a));
					f[0] = Vec3.ZERO;
					f[1] = u;
					f[2] = Y.scale(Math.cos(b)).add(u.cross(Y).scale(Math.sin(b)));
					radius = (5 + 2 * k) * (mini ? 0.6 : 1) * (0.6 + 0.4 * Math.min(1, charge * 4));
					tube = 0.12 + 0.12 * charge;
					rgb = Palette.mix(Palette.GOLD, Palette.WOUND, (float) Math.min(1, charge * 1.4));
				}
				default -> {
					headForm(yaw, k, f);
					radius = k == 0 ? 1.45 : 1.02;
					tube = 0.055;
					gaps = 2;
					gap = 0.35;
					angle += dt * 0.035 * (k == 0 ? 1 : -1.25);
					snapAngle = true;
					if (form == GONE) {
						alpha = 0;
					}
				}
			}
			if (stagger && form != ORRERY) {
				alpha *= 0.45 + 0.25 * Math.sin(time * 1.7 + k);
			}
			if (!ringsKnown) {
				ringOff[k] = f[0];
				ringU[k] = f[1];
				ringV[k] = f[2];
				ringRadius[k] = radius;
				ringTube[k] = tube;
				ringAlpha[k] = alpha;
			} else if (form != GONE) {
				double e = ease(5);
				ringOff[k] = ringOff[k].lerp(f[0], e);
				Vec3 u = ringU[k].lerp(f[1], e), v = ringV[k].lerp(f[2], e);
				u = u.lengthSqr() < 1e-6 ? f[1] : u.normalize();
				v = v.subtract(u.scale(v.dot(u)));
				v = v.lengthSqr() < 1e-6 ? f[2] : v.normalize();
				ringU[k] = u;
				ringV[k] = v;
				ringRadius[k] += (radius - ringRadius[k]) * e;
				ringTube[k] += (tube - ringTube[k]) * e;
			}
			ringAlpha[k] += (alpha - ringAlpha[k]) * ease(4);
			ringAngle[k] = angle;
			if (ringAlpha[k] < 0.02) {
				continue;
			}
			Vec3 at = c.add(ringOff[k]);
			arcs(at, ringU[k], ringV[k], ringRadius[k], ringTube[k] * flare, angle, gaps, gap, rgb, ringAlpha[k]);
			if (form == ORRERY) {
				// the two ends of the notch, bright enough to read from the far side of the arena
				for (int side = -1; side <= 1; side += 2) {
					double a = angle + side * gap;
					Vec3 end = at.add(ringU[k].scale(Math.cos(a) * ringRadius[k])).add(ringV[k].scale(Math.sin(a) * ringRadius[k]));
					glow(end, 1.3, rgb, 0.9);
				}
				Vec3 mid = at.add(ringU[k].scale(Math.cos(angle) * ringRadius[k])).add(ringV[k].scale(Math.sin(angle) * ringRadius[k]));
				sparkle(mid, 0.9, rgb, 0.8);
			}
		}
		ringsKnown = true;

		// the wheel's six segments
		wheelAlpha += ((form == WHEEL ? 1 : 0) - wheelAlpha) * ease(6);
		if (spinning) {
			wheelRot += dt * 0.42;
		} else if (s.phase() == 6 && s.wheel() >= 0) {
			wheelRot = turnToward(wheelRot, -s.wheel() * Math.PI / 3, ease(4)); // the winner comes to rest under the pointer
		} else {
			wheelRot += dt * 0.004;
		}
		if (wheelAlpha > 0.02) {
			for (int i = 0; i < 6; i++) {
				double a0 = wheelRot + (i - 0.5) * Math.PI / 3 + 0.025, a1 = wheelRot + (i + 0.5) * Math.PI / 3 - 0.025;
				boolean lit = s.wheel() == i;
				double a = (lit ? 0.7 + 0.25 * Math.sin(time * 0.6) : 0.32) * wheelAlpha;
				int col = WHEEL_COLORS[i];
				Draw.annulus(g, c, Y, WEST, WHEEL_RADII[0] + 0.12, WHEEL_RADII[2] - 0.12, 60, a0, a1, Draw.argb(col, a * 0.55), Draw.argb(col, a));
				if (lit) {
					double mid = wheelRot + i * Math.PI / 3;
					glow(c.add(-Math.sin(mid) * 6.4, Math.cos(mid) * 6.4, 0), 5, col, 0.5 * wheelAlpha);
				}
			}
		}
		if (mirror) {
			// the tell: only the real one stirs the water under it
			double y = Arena.SURFACE + 0.07;
			for (int i = 0; i < 3; i++) {
				double k = (time * 0.02 + i / 3.0) % 1.0, r = 1 + k * 5;
				int col = Draw.argb(Palette.BONE, 0.55 * (1 - k));
				flat(g, c.x, y, c.z, r - 0.14, r, col, col);
			}
			Draw.quadTex(tex, new Vec3(c.x, y, c.z), X, Z, 5.5, Draw.argb(Palette.BONE, 0.35));
		}
		if (s.has(Net.ENTERING)) {
			glow(c, 9, Palette.BONE, 0.6);
		}

		// what guards it
		if (s.has(Net.SHIELD) && !dying) {
			double r = s.gate() == Net.GATE_FACETS ? FACET_SHELL : 4.7;
			shell(g, c, r, Palette.BLUSH, Palette.ROYAL_ROT, s.gate() == Net.GATE_FACETS ? 0.4 : 0.7, 0.05, 0.6);
		} else if (s.has(Net.BODY_IMMUNE) && !dying) {
			shell(g, c, 4.4, Palette.BONE, Palette.BONE, 0.45, 0.03, 0.3);
		}
		if (s.has(Net.VEIL)) {
			// the Horizon Veil: a dark shell that eats what's shot at it, magenta where you see it edge on
			double r = Saprocelestial.config.veilRadius;
			shell(dark, c, r, 0x000000, 0x000000, 0.9, 0.5, 0.25);
			shell(g, c, r * 1.01, Palette.WOUND, Palette.ROYAL_ROT, 0.7, 0.0, 0.7);
			for (int i = 0; i < 3; i++) {
				double spin = time * (0.03 + 0.012 * i) + i * 2.4, tilt = 0.5 + i * 0.7;
				Vec3 axis = new Vec3(Math.cos(spin), 0, Math.sin(spin)), across = new Vec3(-Math.sin(spin), 0, Math.cos(spin));
				Vec3 v = across.scale(Math.cos(tilt)).add(Y.scale(Math.sin(tilt)));
				double from = time * 0.07 * (i + 1);
				ring(c, axis, v, r * 1.03, 0.06, from, from + 2.2, Palette.WOUND, 0.85);
				ring(c, axis, v, r * 1.03, 0.06, from + Math.PI, from + Math.PI + 2.2, Palette.BLUSH, 0.6);
			}
			// its event horizon: a bright ring close round the body
			double lean = 0.35;
			Vec3 v = Z.scale(Math.cos(lean)).add(Y.scale(Math.sin(lean)));
			ring(c, X, v, 3.5, 0.1, Palette.BONE, 0.95);
			ring(c, X, v, 3.8, 0.22, Palette.WOUND, 0.35);
		} else if (s.has(Net.VEIL_DOWN)) {
			for (int i = 0; i < 10; i++) {
				long seed = 0x51EDL + i + (long) Math.floor(time / 6) * 31;
				Vec3 d = rndDir(seed, 0);
				glow(c.add(d.scale(Saprocelestial.config.veilRadius * (0.6 + 0.5 * rnd(seed, 9)))), 0.8, Palette.WOUND, 0.6);
			}
		}

		// the Nova, charging
		if (charging) {
			double r = s.novaRadius();
			double y = Arena.SURFACE + 0.06;
			double beat = 0.75 + 0.25 * Math.sin(time * (0.25 + charge * 0.9));
			// the sea glows as far as the blast will reach, and the edge is marked so you can see if you're out of it
			flat(g, c.x, y, c.z, 0, r - 3, Draw.argb(Palette.WOUND, (0.10 + 0.22 * charge) * beat), Draw.argb(Palette.WOUND, (0.07 + 0.16 * charge) * beat));
			flat(g, c.x, y, c.z, r - 3, r, Draw.argb(Palette.WOUND, 0.25), Draw.argb(Palette.BONE, 0.9));
			glow(c, 5 + 12 * charge, Palette.WOUND, 0.55 + 0.4 * charge);
			glow(c, 2.5 + 5 * charge, Palette.BONE, 0.9);
			// light falling in
			for (int i = 0; i < 28; i++) {
				Vec3 d = rndDir(0xA07AL, i);
				double k = 1 - (time * (0.02 + 0.03 * charge) + rnd(0xA07AL, 100 + i)) % 1.0;
				double far = 6 + 30 * k;
				Draw.beam(g, c.add(d.scale(far)), c.add(d.scale(far + 4 + 6 * k)), cam, 0.35, Palette.mix(Palette.BLUSH, Palette.BONE, 0.4f), 0.7 * (1 - k * 0.6));
			}
		}

		if (s.has(Net.LAST_LIGHT)) {
			double beat = 1 + 0.2 * Math.sin(time * 0.5);
			glow(c, 10 * beat, Palette.BONE, 0.75);
			for (int i = 0; i < 10; i++) {
				double a = time * 0.02 + i * Math.PI / 5, b = Math.sin(i * 1.9) * 0.7;
				Vec3 d = new Vec3(Math.cos(a) * Math.cos(b), Math.sin(b), Math.sin(a) * Math.cos(b));
				Draw.beam(g, c, c.add(d.scale(26)), cam, 0.9, Palette.BONE, 0.45);
			}
		} else if (s.has(Net.GUARD_DOWN)) {
			glow(c, 5, Palette.MINT, 0.3 + 0.2 * Math.sin(time * 0.4));
		}
		if (stagger) {
			for (int i = 0; i < 6; i++) {
				long seed = 0x57A6L + i + (long) Math.floor(time / 5) * 17;
				sparkle(c.add(rndDir(seed, 0).scale(2 + 2.5 * rnd(seed, 7))), 0.8, Palette.GOLD, 0.8);
			}
		}
		if (dying) {
			// it cracks with white light, more and more, until it's gone
			double p = 1 - Mth.clamp(s.gateProgress(), 0, 1);
			glow(c, 3 + 16 * p * p, Palette.BONE, 0.5 + 0.5 * p);
			int rays = 4 + (int) (p * 18);
			for (int i = 0; i < rays; i++) {
				Vec3 d = rndDir(0xDEADL, i);
				Draw.beam(g, c, c.add(d.scale(4 + 22 * p * (0.5 + 0.5 * rnd(0xDEADL, 50 + i)))), cam, 0.5 + p, Palette.BONE, 0.8);
			}
		}
		// the tide that rots
		if (s.phase() == 6 && s.wheel() == 3 && !spinning) {
			double y = Arena.SURFACE + 0.05, beat = 0.75 + 0.25 * Math.sin(time * 0.2);
			flat(g, cam.x, y, cam.z, 0, 90, Draw.argb(Palette.ROYAL_ROT, 0.42 * beat), Draw.argb(Palette.ROYAL_ROT, 0.0));
		}
	}

	// ------------------------------------------------------------------ warnings, beams, bursts

	private static void telegraph(ClientFight.Tele tele) {
		Net.Telegraph t = tele.t();
		double age = ClientFight.ticks - tele.born() + partial;
		double grow = Mth.clamp(age / Math.max(1, t.ticks()), 0, 1);
		double fade = Mth.clamp((t.ticks() + 8 - age) / 8, 0, 1) * Math.min(1, age / 3);
		if (fade <= 0) {
			return;
		}
		// the last moments flash
		double urgent = t.ticks() - age < 6 && t.ticks() - age > 0 ? 1.5 : 1;
		int rgb = t.color();
		double x = t.x(), y = t.y() + 0.07, z = t.z();
		switch (t.shape()) {
			case Net.CIRCLE -> {
				double r = t.a();
				int edge = Draw.argb(rgb, 0.95 * fade);
				flat(g, x, y, z, r - Math.max(0.12, r * 0.04), r, edge, edge);
				flat(g, x, y, z, 0, r, Draw.argb(rgb, 0.10 * fade), Draw.argb(rgb, 0.16 * fade));
				// it fills from the middle: full means now
				flat(g, x, y, z, 0, r * grow, Draw.argb(rgb, 0.3 * fade * urgent), Draw.argb(rgb, 0.5 * fade * urgent));
			}
			case Net.RING -> {
				double outer = t.a(), inner = Math.max(0, outer - t.b());
				double beat = 0.8 + 0.2 * Math.sin(time * 0.3);
				int edge = Draw.argb(rgb, 0.9 * fade);
				flat(g, x, y, z, inner, outer, Draw.argb(rgb, 0.22 * fade * beat), Draw.argb(rgb, 0.34 * fade * beat));
				flat(g, x, y, z, outer - 0.14, outer, edge, edge);
				if (inner > 0.2) {
					flat(g, x, y, z, inner, inner + 0.14, edge, edge);
				}
			}
			case Net.LINE -> {
				double dx = Math.cos(t.yaw()), dz = Math.sin(t.yaw()), nx = -dz * t.b() / 2, nz = dx * t.b() / 2;
				double ex = x + dx * t.a(), ez = z + dz * t.a();
				int fill = Draw.argb(rgb, (0.12 + 0.38 * grow) * fade * urgent), edge = Draw.argb(rgb, 0.9 * fade);
				flatQuad(x - nx, z - nz, ex - nx, ez - nz, ex + nx, ez + nz, x + nx, z + nz, y, fill);
				double w = 0.1;
				for (int side = -1; side <= 1; side += 2) {
					double ox = nx * side, oz = nz * side, ix = ox * (1 - w / Math.max(0.2, t.b() / 2)), iz = oz * (1 - w / Math.max(0.2, t.b() / 2));
					flatQuad(x + ix, z + iz, ex + ix, ez + iz, ex + ox, ez + oz, x + ox, z + oz, y, edge);
				}
			}
			case Net.CLOSING_RING -> {
				double r = Mth.lerp(grow, t.a(), t.b());
				double w = Math.max(0.5, Math.abs(t.a() - t.b()) * 0.012);
				int hot = Draw.argb(rgb, 0.95 * fade), clear = Draw.argb(rgb, 0);
				flat(g, x, y, z, r - w * 0.3, r + w * 0.3, hot, hot);
				flat(g, x, y, z, r + w * 0.3, r + w * 3, Draw.argb(rgb, 0.5 * fade), clear);
				flat(g, x, y, z, r - w * 3, r - w * 0.3, clear, Draw.argb(rgb, 0.5 * fade));
			}
			case Net.SCORCH -> {
				double r = t.a();
				double flick = 0.75 + 0.25 * Math.sin(time * 0.7 + x * 0.3 + z * 0.2);
				flat(g, x, y, z, 0, r, Draw.argb(rgb, 0.5 * fade * flick), Draw.argb(rgb, 0.12 * fade));
			}
			default -> {
				// a gravity well: the faint ring is how far it pulls, the bright middle is where it bursts
				double pull = t.a(), blast = t.b();
				int faint = Draw.argb(rgb, 0.35 * fade);
				flat(g, x, y, z, pull - 0.15, pull, faint, faint);
				flat(g, x, y, z, 0, blast, Draw.argb(rgb, (0.2 + 0.5 * grow) * fade * urgent), Draw.argb(rgb, (0.1 + 0.3 * grow) * fade));
				int edge = Draw.argb(rgb, 0.9 * fade);
				flat(g, x, y, z, blast - 0.15, blast, edge, edge);
				// arms winding in
				for (int arm = 0; arm < 3; arm++) {
					for (int i = 0; i < 10; i++) {
						double k = i / 10.0;
						double r0 = pull * (1 - k), r1 = pull * (1 - k - 0.1);
						double a = time * 0.16 + arm * Math.PI * 2 / 3 + k * 4.5;
						flatArc(g, x, y, z, Math.max(0, r1), r0, a, a + 0.5, Draw.argb(rgb, 0.55 * fade * (0.3 + 0.7 * k)), Draw.argb(rgb, 0));
					}
				}
			}
		}
	}

	private static void flatQuad(double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y, int argb) {
		Draw.v(g, x1, y, z1, argb);
		Draw.v(g, x2, y, z2, argb);
		Draw.v(g, x3, y, z3, argb);
		Draw.v(g, x4, y, z4, argb);
	}

	private static void beam(ClientFight.BeamFx fx) {
		Net.Beam b = fx.b();
		double age = ClientFight.ticks - fx.born() + partial;
		double fade = Math.min(1, age / 2) * Mth.clamp((b.ticks() + 4 - age) / 4, 0, 1);
		if (fade <= 0) {
			return;
		}
		Vec3 from = new Vec3(b.x1(), b.y1(), b.z1()), to = new Vec3(b.x2(), b.y2(), b.z2());
		double beat = 0.85 + 0.15 * Math.sin(time * 0.9);
		Draw.beam(g, from, to, cam, b.width() * beat, b.color(), 0.85 * fade);
		Draw.beam(g, from, to, cam, b.width() * 2.6, b.color(), 0.22 * fade);
	}

	private static void burst(ClientFight.BurstFx fx) {
		Net.Burst b = fx.b();
		double age = ClientFight.ticks - fx.born() + partial;
		double k = Mth.clamp(age / ClientFight.burstLife(b.kind()), 0, 1);
		double out = 1 - (1 - k) * (1 - k); // fast, then slowing
		Vec3 c = new Vec3(b.x(), b.y(), b.z());
		double size = b.size();
		int rgb = b.color();
		long seed = fx.seed();
		switch (b.kind()) {
			case Net.FLASH -> {
				glow(c, size * (0.7 + 1.1 * out), rgb, (1 - k) * (1 - k));
				glow(c, size * 0.5 * (1 + out), Palette.BONE, (1 - k));
			}
			case Net.SHATTER -> {
				int shards = (int) Mth.clamp(8 + size * 3, 10, 48);
				for (int i = 0; i < shards; i++) {
					Vec3 d = rndDir(seed, i);
					double far = size * (0.25 + (0.6 + 0.9 * rnd(seed, 200 + i)) * out);
					Vec3 at = c.add(d.scale(far)).add(0, -k * k * size * 0.35, 0);
					double half = Math.max(0.12, size * 0.05) * (0.6 + rnd(seed, 300 + i));
					double spin = age * (0.2 + 0.4 * rnd(seed, 400 + i));
					Vec3 u = Draw.side(d), v = d.cross(u);
					Vec3 x = u.scale(Math.cos(spin)).add(v.scale(Math.sin(spin))), y = v.scale(Math.cos(spin)).subtract(u.scale(Math.sin(spin)));
					Draw.cube(g, at, x, y, d, half, Draw.argb(i % 3 == 0 ? Palette.BONE : rgb, 0.85 * (1 - k)));
				}
				glow(c, size * (0.6 + out), rgb, 0.6 * (1 - k));
			}
			case Net.IMPLODE -> {
				double r = size * (1 - out);
				if (r > 0.05) {
					shell(g, c, r, rgb == Palette.VOID_INK ? Palette.WOUND : rgb, Palette.BONE, 0.9, 0.15 * k, 0);
				}
				for (int i = 0; i < 18; i++) {
					Vec3 d = rndDir(seed, i);
					double far = size * 1.6 * (1 - out) + 0.3;
					Draw.beam(g, c.add(d.scale(far)), c.add(d.scale(far + size * 0.5 * (1 - k))), cam, 0.3, Palette.BONE, 0.7 * (1 - k));
				}
				glow(c, 1 + size * 0.5 * k, Palette.BONE, k * (1 - k) * 3.5);
			}
			case Net.NOVA -> {
				// the blast wave, on the sea and in the air
				double r = size * out, y = Arena.SURFACE + 0.08;
				double a = 1 - k;
				flat(g, c.x, y, c.z, r - 10, r, Draw.argb(rgb, 0), Draw.argb(Palette.BONE, 0.95 * a));
				flat(g, c.x, y, c.z, r, r + 3, Draw.argb(Palette.BONE, 0.95 * a), Draw.argb(rgb, 0));
				flat(g, c.x, y, c.z, 0, r - 10, Draw.argb(rgb, 0.35 * a), Draw.argb(rgb, 0.2 * a));
				if (r < 150) {
					shell(g, c, r, Palette.BONE, rgb, 0.8 * a, 0.12 * a, 0);
				}
				glow(c, 20 + 40 * out, Palette.BONE, a);
			}
			case Net.RIPPLE -> {
				double r = size * out, w = Math.max(0.12, size * 0.04);
				int col = Draw.argb(rgb, 0.9 * (1 - k));
				Draw.annulus(g, c.add(0, 0.07, 0), X, Z, Math.max(0, r - w), r, segments(r), col, col);
				Draw.annulus(g, c.add(0, 0.07, 0), X, Z, Math.max(0, r * 0.6 - w), r * 0.6, segments(r), Draw.argb(rgb, 0.4 * (1 - k)), Draw.argb(rgb, 0.4 * (1 - k)));
			}
			case Net.PILLAR -> {
				double h = 14 * Math.min(1, k * 4), a = k < 0.25 ? 1 : 1 - (k - 0.25) / 0.75;
				Draw.beam(g, c, c.add(0, h, 0), cam, size * 1.7, rgb, 0.75 * a);
				Draw.beam(g, c, c.add(0, h * 1.1, 0), cam, size * 0.7, Palette.BONE, 0.8 * a);
				int col = Draw.argb(rgb, 0.8 * a);
				double r = size * (1 + out);
				flat(g, c.x, c.y + 0.07, c.z, r - 0.2, r, col, col);
			}
			default -> {
			}
		}
	}
}
