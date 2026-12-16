package moonahmc.metacelestial.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.client.Camera;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The floor of the arena's sea. Not a block effect (the arena is 50,000 blocks wide): flat sheets that follow the
 * camera. Layers of light, each as if it lay deeper than the last, slide against each other as you move: it reads as
 * depth, like an End portal. It pulses when the boss changes phase, glows under the boss and under every warning on
 * the water, and races in the last phase.
 * <p>
 * The layers are pictures Remix makes out of the game's own: its sparkle particles, words in the enchanting table's
 * alphabet, the enchantment glint as a haze, and the End portal's stars at the bottom, in a sea's worth of colours
 * (the colours are in the pictures; the tints here only say how bright a layer is and lean it a little).
 * <p>
 * It's drawn in two goes. Before the water: a dark sheet just over the real floor. After the water: the lights, on the
 * water's own surface but placed exactly where you'd see them through it. The game's water is too murky to show
 * anything that glows under it, and this way the stars keep their full brightness. From under the water (and with a
 * shader pack, whose water is clear) the lights are simply drawn on the floor.
 */
public final class AbyssFloor {
	private static final double Y = Arena.FLOOR + 0.05;
	/** The top of the sea as it's drawn (a full block of water is eight ninths of a block high), and a hair more. */
	private static final double WATER = Arena.WATER_TOP + 8 / 9.0 + 0.004;
	private static final double CORE = 180, EDGE = 250;
	private static final int SEGMENTS = 32;

	/**
	 * One layer of light.
	 *
	 * @param depth  how far under the floor it seems to lie
	 * @param scale  how many blocks one copy of the picture covers
	 * @param du     its drift a tick, in copies of the picture, and `dv` the same the other way
	 * @param blocky seen close up it keeps the game's square pixels (the haze doesn't)
	 * @param alpha  dimmer than any warning drawn on the water: the floor is scenery
	 */
	private record Layer(ResourceLocation picture, double depth, double scale, double du, double dv, boolean blocky, int tint, double alpha) {
	}

	// from the deepest up, so the nearer ones are laid over the farther
	private static final Layer[] LAYERS = {
			new Layer(Remix.SEA_DEEP, 70, 110, -0.0012, -0.0009, true, Palette.BONE, 0.55),
			new Layer(Remix.SEA_HAZE, 34, 170, -0.0006, 0.0009, false, Palette.BONE, 0.42),
			new Layer(Remix.SEA_SPARKS, 22, 76, 0.0016, -0.0028, true, Palette.mix(Palette.BONE, Palette.AZURE, 0.3f), 0.6),
			new Layer(Remix.SEA_GLYPHS, 10, 52, -0.0022, 0.0031, true, Palette.BONE, 0.7),
			new Layer(Remix.SEA_HAZE, 6, 84, 0.0013, -0.0007, false, Palette.mix(Palette.BONE, Palette.BLUSH, 0.4f), 0.36),
			new Layer(Remix.SEA_SPARKS, 2, 34, 0.0036, 0.002, true, Palette.BONE, 0.75),
	};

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
		BufferBuilder buf;
		for (Layer layer : LAYERS) {
			Draw.mipmapped(layer.picture, layer.blocky);
			buf = Draw.texQuads();
			sheet(buf, cam, sheetY, true, (cam.y - Y + layer.depth) / over, layer.scale, layer.du * clock, layer.dv * clock, layer.tint,
					Math.min(1, layer.alpha * boost));
			Draw.flushTex(buf, layer.picture, true, true);
		}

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
			if (t.shape() == Net.LINE || t.shape() == Net.CLOSING_RING || t.shape() == Net.WALL || t.a() > 40) {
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
