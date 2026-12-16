package moonahmc.saprocelestial.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import moonahmc.saprocelestial.Net;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.world.Arena;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Random;

/**
 * The arena's sky. No sun, no moon, no texture: a blood-dusk horizon fading to a near-black purple overhead, pink
 * stars, and the giant black hole in the south. During the Orrery three bright stars round the hole show where each
 * ring's notch has to point.
 * <p>
 * The clouds are the game's own cloud map, drawn here as one flat sheet behind the hole and parted round it, so they
 * never drift across it. In the last phase they turn round the hole. (Client setting `clouds`: VANILLA puts the game's
 * real clouds back, tinted by ClientLevelMixin; they pass in front of the hole.)
 */
public final class DrownedSky extends DimensionSpecialEffects {
	/** How far away the sky is drawn (it only has to be inside the far plane). */
	private static final double FAR = 100;
	private static final double HOLE_DISTANCE = 80;
	/** Half the angle the black body takes up in the sky. */
	public static final double HOLE_ANGLE = Math.toRadians(10);
	/** How far from the hole's middle the Orrery's three stars sit: the inner ring's nearest. */
	private static final double[] STAR_ANGLE = {Math.toRadians(27), Math.toRadians(32), Math.toRadians(37)};
	private static final int ZENITH = 0x0A0411, BELOW = 0x0C0512;

	private static final ResourceLocation CLOUDS = ResourceLocation.withDefaultNamespace("textures/environment/clouds.png");
	/** The cloud sheet: how high over the eye it's drawn, and how many blocks of real sky one unit of it stands for. */
	private static final double CLOUD_HEIGHT = 12, CLOUD_BLOCKS = 9.5;
	/** One copy of the cloud map, in blocks (256 cells of 12, as the game's clouds). */
	private static final double CLOUD_TILE = 12 * 256;
	/** The sheet is a fan of rings round the point overhead, each this many degrees up from the horizon. */
	private static final double[] CLOUD_RING = {90, 82, 74, 67, 60, 54, 48, 43, 38, 33.5, 29, 25, 21.5, 18, 15, 12.5, 10.5, 8.5, 7};
	private static final int CLOUD_SEGMENTS = 72;
	private static double cloudDrift, cloudTurn, cloudTime = -1;

	private static final int STARS = 2200;
	private static final float[] star = new float[STARS * 6]; // x y z, size, brightness, twinkle phase
	private static final int[] starColor = new int[STARS];

	// a frame round the hole as you see it looking south: RIGHT is west, UP is up the sky
	private static final Vec3 HOLE = Arena.HOLE_DIR.normalize();
	private static final Vec3 RIGHT = new Vec3(-1, 0, 0);
	private static final Vec3 UP = RIGHT.cross(HOLE).normalize();

	static {
		Random r = new Random(0x5A9120CE1E571A1L);
		for (int i = 0; i < STARS; i++) {
			double x, y, z, len;
			do {
				x = r.nextDouble() * 2 - 1;
				y = r.nextDouble() * 2 - 1;
				z = r.nextDouble() * 2 - 1;
				len = x * x + y * y + z * z;
			} while (len > 1 || len < 0.01 || y / Math.sqrt(len) < -0.12);
			len = Math.sqrt(len);
			star[i * 6] = (float) (x / len);
			star[i * 6 + 1] = (float) (y / len);
			star[i * 6 + 2] = (float) (z / len);
			double big = r.nextDouble();
			star[i * 6 + 3] = (float) (0.09 + 0.25 * big * big * big);
			star[i * 6 + 4] = (float) (0.55 + 0.45 * r.nextDouble());
			star[i * 6 + 5] = (float) (r.nextDouble() * Math.PI * 2);
			starColor[i] = Palette.mix(Palette.BONE, r.nextInt(5) == 0 ? Palette.MINT : Palette.BLUSH, (float) (r.nextDouble() * 0.55));
		}
	}

	public DrownedSky() {
		super(Float.NaN, true, SkyType.NONE, false, false);
	}

	@Override
	public float getCloudHeight() {
		return ClientConfig.config.clouds == ClientConfig.Clouds.VANILLA ? 176f : Float.NaN;
	}

	@Override
	public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY, double camZ,
								Matrix4f modelViewMatrix, Matrix4f projectionMatrix) {
		// true = "done": the game draws none of its own
		return ClientConfig.config.clouds != ClientConfig.Clouds.VANILLA;
	}

	@Override
	public Vec3 getBrightnessDependentFogColor(Vec3 fogColor, float brightness) {
		int c = Palette.mix(Palette.BLOOD_DUSK, Palette.DEEP_ABYSS, 0.45f);
		double k = 0.85 * (1 - 0.5 * ClientFight.skyDim);
		return new Vec3(Palette.r(c) * k, Palette.g(c) * k, Palette.b(c) * k);
	}

	@Override
	public boolean isFoggyAt(int x, int z) {
		return false;
	}

	@Override
	public float[] getSunriseColor(float timeOfDay, float partialTicks) {
		return null;
	}

	@Override
	public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f modelViewMatrix, Camera camera, Matrix4f projectionMatrix,
							 boolean isFoggy, Runnable setupFog) {
		FogType fluid = camera.getFluidInCamera();
		if (fluid == FogType.LAVA || fluid == FogType.POWDER_SNOW) {
			return true;
		}
		// from under the sea the sky is only a glimmer
		double wet = fluid == FogType.WATER ? 0.35 : 1;
		double time = ClientFight.time(partialTick);
		double dim = ClientFight.skyDim, nova = ClientFight.novaGlow, flash = ClientFight.skyFlash;
		Draw.space(modelViewMatrix, 0, 0, 0);

		// the dome
		BufferBuilder buf = Draw.quads();
		final double dark = (1 - 0.55 * dim) * wet;
		final int flashColor = ClientFight.skyFlashColor;
		Draw.sphere(buf, Vec3.ZERO, FAR, 32, 20, (x, y, z) -> {
			int rgb;
			if (y >= 0) {
				rgb = Palette.mix(Palette.BLOOD_DUSK, ZENITH, (float) Math.pow(y, 0.55));
			} else {
				rgb = Palette.mix(Palette.BLOOD_DUSK, BELOW, (float) Math.min(1, -y * 4));
			}
			// the hole lights the sky round it
			double near = Math.max(0, x * HOLE.x + y * HOLE.y + z * HOLE.z);
			rgb = Palette.mix(rgb, Palette.ROYAL_ROT, (float) (Math.pow(near, 5) * 0.42 * (1 - dim)));
			if (nova > 0.01) {
				rgb = Palette.mix(rgb, Palette.WOUND, (float) (nova * 0.22 * (1 - Math.abs(y))));
			}
			rgb = Draw.lit(rgb, dark);
			if (flash > 0.01) {
				rgb = Palette.mix(rgb, flashColor, (float) (flash * (0.25 + 0.5 * Math.pow(near, 3))));
			}
			return 0xFF000000 | rgb;
		});
		Draw.flush(buf, false, false, false);

		// the stars
		buf = Draw.glowQuads();
		double starlight = (1 - 0.7 * dim) * wet;
		for (int i = 0; i < STARS; i++) {
			int o = i * 6;
			double twinkle = 0.72 + 0.28 * Math.sin(time * 0.09 + star[o + 5]);
			skyQuad(buf, star[o], star[o + 1], star[o + 2], star[o + 3], Draw.argb(starColor[i], star[o + 4] * twinkle * starlight));
		}
		Draw.flush(buf, true, false, false);

		if (ClientConfig.config.clouds == ClientConfig.Clouds.SKY && fluid != FogType.WATER) {
			clouds(camera.getPosition(), time, dim, flash);
		}

		// a shader pack paints the sky its own way (the hole came out as a faint ring of the pack's sky colour), so with
		// one on, the hole and the Orrery's stars are drawn in the world instead: see inWorld
		if (!ClientConfig.shaderPack()) {
			holeAndStars(Vec3.ZERO, HOLE_DISTANCE, false, time, wet);
		}
		return true;
	}

	/**
	 * The sky's black hole, the Orrery's stars round it and the flash, `distance` out from `origin` toward the hole.
	 * `depth` = things in the world in front of it hide it (the sky pass needs none: the sky is behind everything).
	 */
	private static void holeAndStars(Vec3 origin, double distance, boolean depth, double time, double wet) {
		double dim = ClientFight.skyDim, nova = ClientFight.novaGlow, flash = ClientFight.skyFlash;
		Net.FightState s = ClientFight.state;
		if (s.active() && (s.orrery() >> 21 & 1) != 0) {
			constellation(origin, distance * FAR / HOLE_DISTANCE, depth, s.orrery(), time, wet);
		}

		Vec3 c = origin.add(HOLE.scale(distance));
		double roll = Math.toRadians(14), tilt = Math.toRadians(15);
		Vec3 over = UP.scale(Math.cos(roll)).add(RIGHT.scale(Math.sin(roll)));
		Vec3 axis = over.scale(Math.cos(tilt)).subtract(HOLE.scale(Math.sin(tilt))).normalize();
		double bright = ((1 - 0.8 * dim) * (1 + 0.7 * nova) + flash * 1.5) * wet;
		BlackHole.draw(c, distance * Math.tan(HOLE_ANGLE), origin, axis, depth, false, bright, time, ClientConfig.quality());

		if (flash > 0.01) {
			BufferBuilder buf = Draw.texQuads();
			Draw.quadTex(buf, c, RIGHT, UP, 75 * distance / HOLE_DISTANCE, Draw.argb(ClientFight.skyFlashColor, flash * 0.8 * wet));
			Draw.flushTex(buf, BlackHole.GLOW, true, depth);
		}
	}

	/**
	 * With a shader pack on: the hole and the Orrery's stars as things in the world, far off in the hole's direction
	 * and moving with the camera, so they look like the sky's. Called from the world's effects, where Draw's space is
	 * the world. The pack still paints the rest of the sky.
	 */
	static void inWorld(Minecraft mc, Vec3 cam, double time) {
		FogType fluid = mc.gameRenderer.getMainCamera().getFluidInCamera();
		if (fluid == FogType.LAVA || fluid == FogType.POWDER_SNOW) {
			return;
		}
		// well inside what the game draws (its far plane is four times the render distance)
		// and no farther than it must be: packs lay their haze on by distance, and far enough out it swallows the hole
		double distance = Mth.clamp(mc.options.getEffectiveRenderDistance() * 16 * 2.5, 80, 160);
		holeAndStars(cam, distance, true, time, fluid == FogType.WATER ? 0.35 : 1);
	}

	/**
	 * The clouds: one flat sheet over your head, the game's cloud map on it, clear round the hole and fading out toward
	 * the horizon. It slides as you move and drifts west like the game's own. When the sky dims (the last phase) the
	 * whole sheet turns round the point under the hole, the nearer the faster.
	 */
	private static void clouds(Vec3 cam, double time, double dim, double flash) {
		double dt = cloudTime < 0 ? 0 : Mth.clamp(time - cloudTime, 0, 5);
		cloudTime = time;
		cloudDrift += dt * 0.03;
		cloudTurn += dt * 0.0045 * dim;
		double twist = 1.5 * dim;
		// where the hole's direction meets the sheet
		double px = HOLE.x / HOLE.y * CLOUD_HEIGHT, pz = HOLE.z / HOLE.y * CLOUD_HEIGHT;
		double u0 = (cam.x + cloudDrift) / CLOUD_TILE, v0 = cam.z / CLOUD_TILE + 0.33;
		u0 -= Math.floor(u0);
		v0 -= Math.floor(v0);
		int rgb = Draw.lit(Palette.mix(Palette.BLUSH, ClientFight.skyFlashColor, (float) (flash * 0.5)), 0.4 * (1 - 0.5 * dim) + 0.4 * flash);
		double clear = HOLE_ANGLE * 2.5, full = HOLE_ANGLE * 4.0;

		int rings = CLOUD_RING.length;
		double[] x = new double[rings * (CLOUD_SEGMENTS + 1)], z = new double[x.length], u = new double[x.length], v = new double[x.length];
		int[] color = new int[x.length];
		for (int j = 0; j < rings; j++) {
			double up = Math.toRadians(CLOUD_RING[j]);
			double d = j == 0 ? 0 : CLOUD_HEIGHT / Math.tan(up);
			for (int i = 0; i <= CLOUD_SEGMENTS; i++) {
				int k = j * (CLOUD_SEGMENTS + 1) + i;
				double a = Math.PI * 2 * i / CLOUD_SEGMENTS;
				x[k] = Math.cos(a) * d;
				z[k] = Math.sin(a) * d;
				// which bit of the map shows here: this place, turned round the point under the hole
				double rx = x[k] - px, rz = z[k] - pz;
				double turn = cloudTurn + twist / (1 + Math.sqrt(rx * rx + rz * rz) / 9);
				double cos = Math.cos(turn), sin = Math.sin(turn);
				u[k] = u0 + (px + rx * cos - rz * sin) * CLOUD_BLOCKS / CLOUD_TILE;
				v[k] = v0 + (pz + rx * sin + rz * cos) * CLOUD_BLOCKS / CLOUD_TILE;
				double len = Math.sqrt(d * d + CLOUD_HEIGHT * CLOUD_HEIGHT);
				double fromHole = Math.acos(Mth.clamp((x[k] * HOLE.x + CLOUD_HEIGHT * HOLE.y + z[k] * HOLE.z) / len, -1, 1));
				double alpha = 0.82 * Mth.clamp((fromHole - clear) / (full - clear), 0, 1) * Mth.clamp((CLOUD_RING[j] - 7) / 7, 0, 1);
				color[k] = Draw.argb(rgb, alpha);
			}
		}
		BufferBuilder buf = Draw.texQuads();
		for (int j = 0; j < rings - 1; j++) {
			for (int i = 0; i < CLOUD_SEGMENTS; i++) {
				int a = j * (CLOUD_SEGMENTS + 1) + i, b = a + 1, c = b + CLOUD_SEGMENTS + 1, e = a + CLOUD_SEGMENTS + 1;
				if ((color[a] | color[b] | color[c] | color[e]) >>> 24 == 0) {
					continue;
				}
				Draw.vtPaint(buf, x[a], CLOUD_HEIGHT, z[a], u[a], v[a], color[a]);
				Draw.vtPaint(buf, x[b], CLOUD_HEIGHT, z[b], u[b], v[b], color[b]);
				Draw.vtPaint(buf, x[c], CLOUD_HEIGHT, z[c], u[c], v[c], color[c]);
				Draw.vtPaint(buf, x[e], CLOUD_HEIGHT, z[e], u[e], v[e], color[e]);
			}
		}
		Draw.flushTex(buf, CLOUDS, false, false);
	}

	/** A little square on the sky in direction (x, y, z), `half` wide at the sky's distance. */
	private static void skyQuad(BufferBuilder buf, double x, double y, double z, double half, int argb) {
		skyQuad(buf, Vec3.ZERO, FAR, x, y, z, half, argb);
	}

	/** The same on a sky `far` away round `origin`; `half` is still its size on a sky FAR away. */
	private static void skyQuad(BufferBuilder buf, Vec3 origin, double far, double x, double y, double z, double half, int argb) {
		half *= far / FAR;
		// two directions across the sky there
		double ax, ay, az;
		if (Math.abs(y) > 0.95) {
			ax = 1;
			ay = 0;
			az = 0;
		} else {
			double h = Math.sqrt(x * x + z * z);
			ax = -z / h;
			ay = 0;
			az = x / h;
		}
		double bx = y * az - z * ay, by = z * ax - x * az, bz = x * ay - y * ax;
		double cx = origin.x + x * far, cy = origin.y + y * far, cz = origin.z + z * far;
		ax *= half;
		ay *= half;
		az *= half;
		bx *= half;
		by *= half;
		bz *= half;
		Draw.v(buf, cx - ax - bx, cy - ay - by, cz - az - bz, argb);
		Draw.v(buf, cx + ax - bx, cy + ay - by, cz + az - bz, argb);
		Draw.v(buf, cx + ax + bx, cy + ay + by, cz + az + bz, argb);
		Draw.v(buf, cx - ax + bx, cy - ay + by, cz - az + bz, argb);
	}

	/** The direction in the sky that is `angle` from the hole's middle, at clock angle `a` (0 = up, clockwise). */
	static Vec3 aroundHole(double angle, double a) {
		Vec3 out = RIGHT.scale(Math.sin(a)).add(UP.scale(Math.cos(a)));
		return HOLE.scale(Math.cos(angle)).add(out.scale(Math.sin(angle)));
	}

	/**
	 * The Orrery's answer: one star per ring, each on its own faint circle with eight marks (the ring's eight
	 * positions). A star goes mint when its ring is locked.
	 */
	private static void constellation(Vec3 origin, double far, boolean depth, int packed, double time, double wet) {
		// every size below is what it is on a sky FAR away
		final double k = far / FAR;
		BufferBuilder buf = Draw.glowQuads();
		for (int ring = 0; ring < 3; ring++) {
			double angle = STAR_ANGLE[ring];
			Vec3 middle = origin.add(HOLE.scale(Math.cos(angle) * far * 0.98));
			double r = Math.sin(angle) * far * 0.98;
			Draw.annulus(buf, middle, RIGHT, UP, r - 0.07 * k, r + 0.07 * k, 96, Draw.argb(Palette.GOLD, 0.16 * wet), Draw.argb(Palette.GOLD, 0.16 * wet));
			for (int step = 0; step < 8; step++) {
				Vec3 d = aroundHole(angle, step * Math.PI / 4);
				skyQuad(buf, origin, far, d.x, d.y, d.z, 0.22, Draw.argb(Palette.GOLD, 0.5 * wet));
			}
		}
		Draw.flush(buf, true, depth, false);

		BufferBuilder glow = Draw.texQuads();
		buf = Draw.glowQuads();
		for (int ring = 0; ring < 3; ring++) {
			int goal = packed >> (9 + ring * 3) & 7;
			boolean locked = (packed >> (18 + ring) & 1) != 0;
			int rgb = locked ? Palette.MINT : Palette.GOLD;
			Vec3 d = aroundHole(STAR_ANGLE[ring], goal * Math.PI / 4);
			Vec3 at = origin.add(d.scale(far * 0.97));
			double pulse = 1 + 0.12 * Math.sin(time * 0.18 + ring * 2.1);
			Vec3 across = HOLE.cross(d).normalize(), along = d.cross(across).normalize();
			Draw.quadTex(glow, at, across, along, 5.2 * pulse * k, Draw.argb(rgb, 0.95 * wet));
			// a four-pointed sparkle
			double longer = 3.6 * pulse * k, thin = 0.16 * k;
			Draw.quad(buf, at.subtract(across.scale(longer)), at.subtract(along.scale(thin)), at.add(across.scale(longer)), at.add(along.scale(thin)),
					Draw.argb(Palette.BONE, 0.9 * wet));
			Draw.quad(buf, at.subtract(along.scale(longer)), at.subtract(across.scale(thin)), at.add(along.scale(longer)), at.add(across.scale(thin)),
					Draw.argb(Palette.BONE, 0.9 * wet));
			skyQuad(buf, origin, far, d.x, d.y, d.z, 0.7, Draw.argb(Palette.BONE, wet));
		}
		Draw.flushTex(glow, BlackHole.GLOW, true, depth);
		Draw.flush(buf, true, depth, false);
	}
}
