package moonahmc.saprocelestial.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import moonahmc.saprocelestial.Net;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.Saprocelestial;
import moonahmc.saprocelestial.world.Arena;
import net.minecraft.client.Camera;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The floor of the arena's sea. Not a block effect (the arena is 50,000 blocks wide): flat sheets that follow the
 * camera. Layers of stars and of glowing haze, each as if it lay deeper than the last, slide against each other as you
 * move: it reads as depth, like an End portal. It pulses when the boss changes phase, glows under the boss and under
 * every warning on the water, and races in the last phase.
 * <p>
 * It's drawn in two goes. Before the water: a dark sheet just over the real floor. After the water: the lights, on the
 * water's own surface but placed exactly where you'd see them through it. The game's water is too murky to show
 * anything that glows under it, and this way the stars keep their full brightness. From under the water (and with a
 * shader pack, whose water is clear) the lights are simply drawn on the floor.
 */
public final class AbyssFloor {
	private static final ResourceLocation STARS = Saprocelestial.id("textures/environment/abyss_stars.png");
	private static final ResourceLocation NEBULA = Saprocelestial.id("textures/environment/abyss_nebula.png");
	private static final double Y = Arena.FLOOR + 0.05;
	/** The top of the sea as it's drawn (a full block of water is eight ninths of a block high), and a hair more. */
	private static final double WATER = Arena.WATER_TOP + 8 / 9.0 + 0.004;
	private static final double CORE = 180, EDGE = 250;
	private static final int SEGMENTS = 32;
	// each star layer: how far under the floor it seems to lie, how many blocks one copy of the map covers, its drift
	private static final double[] DEPTH = {2, 9, 24, 56};
	private static final double[] SCALE = {30, 44, 60, 84};
	private static final double[][] DRIFT = {{0.011, 0.006}, {-0.008, 0.012}, {0.005, -0.009}, {-0.004, -0.003}};
	private static final int[] TINT = {Palette.BONE, Palette.BLUSH, Palette.WOUND, Palette.MINT};
	// dimmer than any warning drawn on the water: the floor is scenery
	private static final double[] ALPHA = {0.5, 0.6, 0.5, 0.4};
	// the haze between them
	private static final double[] HAZE_DEPTH = {5, 30};
	private static final double[] HAZE_SCALE = {70, 150};
	private static final double[][] HAZE_DRIFT = {{0.004, -0.002}, {-0.002, 0.003}};
	private static final int[] HAZE_TINT = {Palette.ROYAL_ROT, Palette.WOUND};
	private static final double[] HAZE_ALPHA = {0.5, 0.32};

	private static double clock, lastTime = -1;
	/** This frame, are the lights drawn on the water (true) or on the floor? */
	private static boolean onWater;

	private AbyssFloor() {
	}

	/** Before the water is drawn. */
	static void render(Matrix4f matrix, Camera camera, float partial) {
		onWater = false;
		if (ClientConfig.config.abyssFloorMode != ClientConfig.FloorMode.PLANE) {
			return;
		}
		Vec3 cam = camera.getPosition();
		if (cam.y < Y + 0.1) {
			return;
		}
		Draw.frame();
		double time = ClientFight.time(partial);
		double dt = lastTime < 0 ? 0 : Mth.clamp(time - lastTime, 0, 5);
		lastTime = time;
		clock += dt * (1 + 9 * ClientFight.skyDim + 3 * ClientFight.pulse);
		onWater = cam.y > WATER + 0.05 && !ClientConfig.shaderPack();
		Draw.space(matrix, cam.x, cam.y, cam.z);

		// it sits a hair over the real floor: pull it forward so the two never flicker against each other
		RenderSystem.polygonOffset(-2f, -6f);
		RenderSystem.enablePolygonOffset();
		try {
			BufferBuilder buf = Draw.quads();
			int base = Palette.mix(Palette.DEEP_ABYSS, Palette.ROYAL_ROT, (float) Math.min(0.5, 0.12 * (boost() - 1)));
			sheet(buf, cam, Y, false, 0, 1, 0, 0, base, 0.94);
			Draw.flush(buf, false, true, false);
			if (!onWater) {
				lights(cam, Y, partial);
			}
		} finally {
			RenderSystem.polygonOffset(0f, 0f);
			RenderSystem.disablePolygonOffset();
		}
	}

	/** After the water is drawn. */
	static void renderSurface(Matrix4f matrix, Camera camera, float partial) {
		Vec3 cam = camera.getPosition();
		if (!onWater || cam.y <= WATER + 0.05) {
			return;
		}
		Draw.space(matrix, cam.x, cam.y, cam.z);
		RenderSystem.polygonOffset(-2f, -6f);
		RenderSystem.enablePolygonOffset();
		try {
			lights(cam, WATER, partial);
		} finally {
			RenderSystem.polygonOffset(0f, 0f);
			RenderSystem.disablePolygonOffset();
		}
	}

	private static double boost() {
		return 1 + 0.9 * ClientFight.pulse + 0.5 * ClientFight.novaGlow;
	}

	/**
	 * Everything that glows, on a sheet at height `sheetY`: placed so that from the camera it lies where the floor
	 * (and what's under the floor) is.
	 */
	private static void lights(Vec3 cam, double sheetY, float partial) {
		double over = Math.max(0.05, cam.y - sheetY);
		double boost = boost();
		Draw.mipmapped(NEBULA);
		Draw.mipmapped(STARS);

		BufferBuilder buf = Draw.texQuads();
		for (int i = 0; i < HAZE_DEPTH.length; i++) {
			sheet(buf, cam, sheetY, true, (cam.y - Y + HAZE_DEPTH[i]) / over, HAZE_SCALE[i], HAZE_DRIFT[i][0] * clock, HAZE_DRIFT[i][1] * clock,
					HAZE_TINT[i], Math.min(1, HAZE_ALPHA[i] * boost));
		}
		Draw.flushTex(buf, NEBULA, true, true);

		buf = Draw.texQuads();
		for (int i = 0; i < DEPTH.length; i++) {
			sheet(buf, cam, sheetY, true, (cam.y - Y + DEPTH[i]) / over, SCALE[i], DRIFT[i][0] * clock, DRIFT[i][1] * clock, TINT[i],
					Math.min(1, ALPHA[i] * boost));
		}
		Draw.flushTex(buf, STARS, true, true);

		// light from below: under the boss, and under whatever is about to land on the water
		buf = Draw.texQuads();
		Vec3 x = new Vec3(1, 0, 0), z = new Vec3(0, 0, 1);
		// a spot on the floor shows on the sheet this much nearer the camera, and this much smaller
		double near = over / Math.max(0.05, cam.y - Y);
		Net.FightState s = ClientFight.state;
		if (s.active()) {
			Vec3 boss = ClientFight.boss(partial);
			int rgb = s.phase() >= 7 ? Palette.WOUND : Palette.mix(Palette.ROYAL_ROT, Palette.WOUND, 0.4f);
			Draw.quadTex(buf, onSheet(cam, boss.x, boss.z, sheetY, near), x, z, 34 * near, Draw.argb(rgb, Math.min(1, 0.3 * boost)));
		}
		for (ClientFight.Tele tele : ClientFight.telegraphs) {
			Net.Telegraph t = tele.t();
			if (t.shape() == Net.LINE || t.shape() == Net.CLOSING_RING || t.a() > 40) {
				continue;
			}
			double age = ClientFight.ticks - tele.born() + partial;
			double grow = Mth.clamp(age / Math.max(1, t.ticks()), 0, 1);
			double fade = Mth.clamp((t.ticks() + 8 - age) / 8, 0, 1);
			Draw.quadTex(buf, onSheet(cam, t.x(), t.z(), sheetY, near), x, z, t.a() * 2.2 * near, Draw.argb(t.color(), (0.3 + 0.6 * grow) * fade));
		}
		Draw.flushTex(buf, BlackHole.GLOW, true, true);
	}

	private static Vec3 onSheet(Vec3 cam, double x, double z, double sheetY, double near) {
		return new Vec3(cam.x + (x - cam.x) * near, sheetY, cam.z + (z - cam.z) * near);
	}

	/**
	 * A round sheet under the camera, solid to CORE and fading out to EDGE. For a textured layer, `k` is how much
	 * faster its map slides than the sheet itself, which is what makes it look deeper.
	 */
	private static void sheet(VertexConsumer buf, Vec3 cam, double y, boolean textured, double k, double scale, double du, double dv, int rgb,
							  double alpha) {
		// the camera's own place on the map, kept small so the numbers stay exact far from the world's middle
		double cu = cam.x / scale + du, cv = cam.z / scale + dv;
		cu -= Math.floor(cu);
		cv -= Math.floor(cv);
		int solid = Draw.argb(rgb, alpha), clear = Draw.argb(rgb, 0);
		double[] radius = {0, CORE, EDGE};
		int[] color = {solid, solid, clear};
		for (int band = 0; band < 2; band++) {
			double r0 = radius[band], r1 = radius[band + 1];
			for (int i = 0; i < SEGMENTS; i++) {
				double a0 = Math.PI * 2 * i / SEGMENTS, a1 = Math.PI * 2 * (i + 1) / SEGMENTS;
				point(buf, cam, y, textured, Math.cos(a0) * r0, Math.sin(a0) * r0, k, scale, cu, cv, color[band]);
				point(buf, cam, y, textured, Math.cos(a1) * r0, Math.sin(a1) * r0, k, scale, cu, cv, color[band]);
				point(buf, cam, y, textured, Math.cos(a1) * r1, Math.sin(a1) * r1, k, scale, cu, cv, color[band + 1]);
				point(buf, cam, y, textured, Math.cos(a0) * r1, Math.sin(a0) * r1, k, scale, cu, cv, color[band + 1]);
			}
		}
	}

	private static void point(VertexConsumer buf, Vec3 cam, double y, boolean textured, double x, double z, double k, double scale, double cu,
							  double cv, int argb) {
		if (textured) {
			Draw.vt(buf, cam.x + x, y, cam.z + z, cu + x * k / scale, cv + z * k / scale, argb);
		} else {
			Draw.v(buf, cam.x + x, y, cam.z + z, argb);
		}
	}
}
