package moonahmc.metacelestial.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.world.Arena;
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
 * stars, and the black hole in the south, far too close: its dark middle alone is over seventy degrees across, and
 * its lowest third is under the horizon (the world is drawn over the sky, so the sea cuts it off). It's the picture
 * HoleShader works out (BlackHole's flat drawing if that can't be used), and the light round it is bent (Bend). In the
 * last phase it shrinks, and when the boss dies it all but goes out.
 * <p>
 * The clouds are the game's own cloud map, drawn here as one flat sheet behind the hole and parted round its dark
 * middle. The hole bends their light: near it they are drawn out into arcs round it, and what shows just outside it is
 * the cloud that is really behind it (see clouds). They drift west like the game's own; whenever the fight turns a
 * corner (the entrance, a new phase, the death) they race back the other way for a few seconds. In the last phase they
 * turn round the hole. (Client setting `clouds`: VANILLA puts the game's real clouds back, tinted by ClientLevelMixin;
 * they pass in front of the hole, so their light is not bent.)
 */
public final class DrownedSky extends DimensionSpecialEffects {
	/** How far away the sky is drawn (it only has to be inside the far plane). */
	private static final double FAR = 100;
	/**
	 * How far off the hole's picture is drawn in the sky pass: near enough that its corners (three and a half times as
	 * far) stay inside the far plane at the shortest render distance.
	 */
	private static final double HOLE_DISTANCE = 26;
	/** Half the angle the black body takes up in the sky. */
	public static final double HOLE_ANGLE = Math.toRadians(36);
	/** How fast the clouds race backward when the fight turns a corner, in blocks of cloud map a tick (they drift at 0.03). */
	private static final double CLOUD_RUSH = 1.6;
	private static final int ZENITH = 0x0A0411, BELOW = 0x0C0512;

	private static final ResourceLocation CLOUDS = ResourceLocation.withDefaultNamespace("textures/environment/clouds.png");
	/** The cloud sheet: how high over the eye it's drawn, and how many blocks of real sky one unit of it stands for. */
	private static final double CLOUD_HEIGHT = 12, CLOUD_BLOCKS = 9.5;
	/** One copy of the cloud map, in blocks (256 cells of 12, as the game's clouds). */
	private static final double CLOUD_TILE = 12 * 256;
	/**
	 * The sheet is drawn as a web round the hole: rings this many degrees out from its dark middle's rim (close
	 * together near the hole, where the light is bent hardest), each of CLOUD_SEGMENTS pieces.
	 */
	private static final double[] CLOUD_RING;
	private static final int CLOUD_SEGMENTS = 96;
	/** Round the hole's middle, one step for each piece of a ring: the cosine and sine of how far round. */
	private static final double[] ROUND_COS = new double[CLOUD_SEGMENTS + 1], ROUND_SIN = new double[CLOUD_SEGMENTS + 1];
	/** The web's corners, worked out anew every frame into the same lists: place, where on the cloud map, colour. */
	private static double[] webX, webY, webZ, webU, webV;
	private static int[] webColor;
	/** Where the web's corners are put: on a flat sheet this high over the eye (only the direction matters; this keeps them inside FAR). */
	private static final double CLOUD_SHEET = 6;
	/** No cloud is drawn under this many degrees over the horizon, and all of it from CLOUD_FADE degrees higher. */
	private static final double CLOUD_LOW = 7, CLOUD_FADE = 7;
	private static final double SIN_LOW = Math.sin(Math.toRadians(CLOUD_LOW)), SIN_FULL = Math.sin(Math.toRadians(CLOUD_LOW + CLOUD_FADE));
	/**
	 * How the hole bends the clouds' light. A cloud seen `a` from the hole's middle is really CLOUD_PULL squared times
	 * the rim's angle squared, over `a`, nearer to it (the rule for light passing a heavy thing: twice as far out, half
	 * as much). From CLOUD_BENT_FROM rim angles out the bending lets go, and from CLOUD_BENT_TO there is none.
	 */
	private static final double CLOUD_PULL = 0.9, CLOUD_BENT_FROM = 1.6, CLOUD_BENT_TO = 3.4;
	private static double cloudDrift, cloudTurn, cloudTime = -1;

	private static final int STARS = 2200;
	private static final float[] star = new float[STARS * 6]; // x y z, size, brightness, twinkle phase
	private static final int[] starColor = new int[STARS];

	// a frame round the hole as you see it looking south: RIGHT is west, UP is up the sky
	private static final Vec3 HOLE = Arena.HOLE_DIR.normalize();
	private static final Vec3 RIGHT = new Vec3(-1, 0, 0);
	private static final Vec3 UP = RIGHT.cross(HOLE).normalize();

	static {
		double[] ring = new double[80];
		int rings = 0;
		for (double out = 0; out < 180; out += out < 12 ? 1 : out < 36 ? 2 : 3) {
			ring[rings++] = out;
		}
		CLOUD_RING = java.util.Arrays.copyOf(ring, rings);
		for (int i = 0; i <= CLOUD_SEGMENTS; i++) {
			ROUND_COS[i] = Math.cos(Math.PI * 2 * i / CLOUD_SEGMENTS);
			ROUND_SIN[i] = Math.sin(Math.PI * 2 * i / CLOUD_SEGMENTS);
		}
		int corners = rings * (CLOUD_SEGMENTS + 1);
		webX = new double[corners];
		webY = new double[corners];
		webZ = new double[corners];
		webU = new double[corners];
		webV = new double[corners];
		webColor = new int[corners];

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
		// one on, the hole is drawn in the world instead: see inWorld
		if (!ClientConfig.shaderPack()) {
			hole(Vec3.ZERO, HOLE_DISTANCE, false, time, wet, partialTick);
		}
		return true;
	}

	/** From under the sea the sky is only a glimmer. */
	private static double wet(Minecraft mc) {
		return mc.gameRenderer.getMainCamera().getFluidInCamera() == FogType.WATER ? 0.35 : 1;
	}

	/** How bright the hole's light is right now: it dims with the sky, swells with the Nova and flares at a flash. */
	static double holeBright(Minecraft mc) {
		return holeBright(wet(mc));
	}

	private static double holeBright(double wet) {
		double dim = ClientFight.skyDim, nova = ClientFight.novaGlow, flash = ClientFight.skyFlash;
		return ((1 - 0.8 * dim) * (1 + 0.7 * nova) + flash * 1.5) * wet;
	}

	/**
	 * The sky's black hole and its flash, `distance` out from `origin` toward the hole. `depth` = things in the world
	 * in front of it hide it (the sky pass needs none: the sky is behind everything).
	 */
	private static void hole(Vec3 origin, double distance, boolean depth, double time, double wet, float partial) {
		double flash = ClientFight.skyFlash, size = ClientFight.holeSize(partial);
		Vec3 c = origin.add(HOLE.scale(distance));
		// the picture is HoleShader.EXTENT hole radii from its middle to a side, and its dark middle SHADOW of them
		double body = distance * Math.tan(HOLE_ANGLE), half = body * HoleShader.EXTENT / HoleShader.SHADOW;
		if (HoleShader.usable() && !depth) {
			HoleShader.draw(c, RIGHT, UP, half, false, holeBright(wet), size, time);
		} else if (HoleShader.usable() && HoleShader.painted()) {
			HoleShader.drawPainted(c, RIGHT, UP, HOLE, distance, half, size);
		} else {
			double roll = Math.toRadians(14), tilt = Math.toRadians(15);
			Vec3 over = UP.scale(Math.cos(roll)).add(RIGHT.scale(Math.sin(roll)));
			Vec3 axis = over.scale(Math.cos(tilt)).subtract(HOLE.scale(Math.sin(tilt))).normalize();
			// (a ball this close shows more than its radius: this is the radius that looks HOLE_ANGLE wide)
			BlackHole.draw(c, distance * Math.sin(HOLE_ANGLE) * size, origin, axis, depth, false, holeBright(wet), time, ClientConfig.quality());
		}

		if (flash > 0.01) {
			BufferBuilder buf = Draw.texQuads();
			Draw.quadTex(buf, c, RIGHT, UP, distance * 1.4, Draw.argb(ClientFight.skyFlashColor, flash * 0.8 * wet));
			Draw.flushTex(buf, BlackHole.GLOW, true, depth);
		}
	}

	/**
	 * With a shader pack on: the hole as a thing in the world, off in the hole's direction and moving with the camera,
	 * so it looks like the sky's. Called from the world's effects, where Draw's space is the world. The pack still
	 * paints the rest of the sky.
	 */
	static void inWorld(Minecraft mc, Vec3 cam, double time, float partial) {
		FogType fluid = mc.gameRenderer.getMainCamera().getFluidInCamera();
		if (fluid == FogType.LAVA || fluid == FogType.POWDER_SNOW) {
			return;
		}
		// The picture is nearly five times as wide as it is far, and all of it has to stay inside what the game draws (its
		// far plane is four times the render distance; the picture's corners are 3.4 times as far as its middle). And no
		// farther than it must be: packs lay their haze on by distance, and far enough out it swallows the hole.
		double distance = Mth.clamp(mc.options.getEffectiveRenderDistance() * 16 * 1.1, 35, 150);
		hole(cam, distance, true, time, wet(mc), partial);
	}

	/**
	 * The hole bends the light round it: the stars, the clouds and the hole's own disk are drawn crowded in toward its
	 * rim. Only the sky: the sea, the arena and who stands in it are in front of the hole and stay as they are.
	 * <p>
	 * The bending comes in over the first quarter of the lens, not all at once at the rim: the band of the disk that
	 * lies across the front of the hole crosses the rim, and its streaks would show a kink there.
	 */
	static void bendLight(Minecraft mc, float partial) {
		FogType fluid = mc.gameRenderer.getMainCamera().getFluidInCamera();
		double size = ClientFight.holeSize(partial);
		if (fluid != FogType.NONE || size < 0.05) {
			return;
		}
		double rim = Math.tan(HOLE_ANGLE) * size;
		Bend.sky(HOLE, Math.atan(rim), Math.atan(rim * 1.9), Bend.ONLY_SKY, 1, 0.9, 0, 0.25);
	}

	/**
	 * The clouds: one flat sheet over your head, the game's cloud map on it, clear round the hole and fading out toward
	 * the horizon. It slides as you move and drifts west like the game's own. When the sky dims (the last phase) the
	 * whole sheet turns round the point under the hole, the nearer the faster.
	 * <p>
	 * The hole bends the sheet's light (unless the client's lightBending is off). Every corner of the web is a direction
	 * you look in; what it shows is the cloud in another direction, nearer the hole's middle, where that light really
	 * came from before the hole turned it. So close to the hole the clouds are crowded toward its rim and drawn out
	 * round it, and the cloud behind the hole shows as arcs just outside it. This is done here, in the sheet's own
	 * drawing, and not by Bend: Bend can only move what is already in the frame, and the cloud behind the hole isn't.
	 */
	private static void clouds(Vec3 cam, double time, double dim, double flash) {
		double dt = cloudTime < 0 ? 0 : Mth.clamp(time - cloudTime, 0, 5);
		cloudTime = time;
		// (squared, so the race eases back into the drift instead of stopping dead)
		cloudDrift += dt * (0.03 - CLOUD_RUSH * ClientFight.rush * ClientFight.rush);
		cloudTurn += dt * 0.0045 * dim;
		double twist = 1.5 * dim;
		// where the hole's direction meets the sheet
		double px = HOLE.x / HOLE.y * CLOUD_HEIGHT, pz = HOLE.z / HOLE.y * CLOUD_HEIGHT;
		double u0 = (cam.x + cloudDrift) / CLOUD_TILE, v0 = cam.z / CLOUD_TILE + 0.33;
		u0 -= Math.floor(u0);
		v0 -= Math.floor(v0);
		int rgb = Draw.lit(Palette.mix(Palette.BLUSH, ClientFight.skyFlashColor, (float) (flash * 0.5)), 0.4 * (1 - 0.5 * dim) + 0.4 * flash);
		double size = ClientFight.holeSize((float) (time - Math.floor(time)));
		// the dark middle's rim, as an angle from the hole's middle
		double rim = Math.atan(Math.tan(HOLE_ANGLE) * size);
		double clear = rim * 1.02, full = clear + Math.toRadians(10);
		double pull = ClientConfig.config.lightBending ? CLOUD_PULL * CLOUD_PULL * rim * rim : 0;
		double lowSin = Math.sin(Math.toRadians(CLOUD_LOW - 3)), lowCos = Math.cos(Math.toRadians(CLOUD_LOW - 3));

		int rings = 0;
		while (rings < CLOUD_RING.length && rim + Math.toRadians(CLOUD_RING[rings]) < Math.PI - 0.02) {
			rings++;
		}
		int across = CLOUD_SEGMENTS + 1;
		double[] x = webX, y = webY, z = webZ, u = webU, v = webV;
		int[] color = webColor;
		// (the whole sheet turns as one until the last phase; only then does each corner need a turn of its own)
		double tc = Math.cos(cloudTurn), ts = Math.sin(cloudTurn);
		for (int j = 0; j < rings; j++) {
			// this ring is seen `a` from the hole's middle, and shows the cloud that is `from` from it
			double a = Math.max(1e-4, rim + Math.toRadians(CLOUD_RING[j]));
			double t = Mth.clamp((a - rim * CLOUD_BENT_FROM) / Math.max(1e-4, rim * (CLOUD_BENT_TO - CLOUD_BENT_FROM)), 0, 1);
			double from = a - pull / a * (1 - t * t * (3 - 2 * t));
			double cosA = Math.cos(a), sinA = Math.sin(a), cosF = Math.cos(from), sinF = Math.sin(from);
			double nearHole = Mth.clamp((a - clear) / (full - clear), 0, 1);
			for (int i = 0; i <= CLOUD_SEGMENTS; i++) {
				int k = j * across + i;
				double cos = ROUND_COS[i], sin = ROUND_SIN[i];
				// (out from the hole's middle, across the sky)
				double ox = UP.x * cos + RIGHT.x * sin, oy = UP.y * cos + RIGHT.y * sin, oz = UP.z * cos + RIGHT.z * sin;
				// the direction this corner is seen in...
				double dx = HOLE.x * cosA + ox * sinA, dy = HOLE.y * cosA + oy * sinA, dz = HOLE.z * cosA + oz * sinA;
				// ...and the direction its cloud is in
				double sx = HOLE.x * cosF + ox * sinF, sy = HOLE.y * cosF + oy * sinF, sz = HOLE.z * cosF + oz * sinF;
				// (the lower of the two decides how much of the cloud is there: none near the horizon)
				color[k] = Draw.argb(rgb, 0.82 * nearHole * overHorizon(Math.min(dy, sy)));
				// The corner's place on the sheet. A direction too near the horizon (or under it) has none, so it is lifted
				// to just under where the clouds end: it only ever closes a piece whose other corners are drawn.
				if (dy < lowSin) {
					double flat = Math.sqrt(dx * dx + dz * dz);
					if (flat < 1e-6) {
						dx = 1;
						flat = 1;
					}
					dx = dx / flat * lowCos;
					dz = dz / flat * lowCos;
					dy = lowSin;
				}
				x[k] = dx / dy * CLOUD_SHEET;
				y[k] = CLOUD_SHEET;
				z[k] = dz / dy * CLOUD_SHEET;
				// which bit of the map shows here: where the cloud's direction meets the sheet, turned round the point under the hole
				sy = Math.max(sy, 0.035);
				double rx = sx / sy * CLOUD_HEIGHT - px, rz = sz / sy * CLOUD_HEIGHT - pz;
				if (twist != 0) {
					double turn = cloudTurn + twist / (1 + Math.sqrt(rx * rx + rz * rz) / 9);
					tc = Math.cos(turn);
					ts = Math.sin(turn);
				}
				u[k] = u0 + (px + rx * tc - rz * ts) * CLOUD_BLOCKS / CLOUD_TILE;
				v[k] = v0 + (pz + rx * ts + rz * tc) * CLOUD_BLOCKS / CLOUD_TILE;
			}
		}
		BufferBuilder buf = Draw.texQuads();
		for (int j = 0; j < rings - 1; j++) {
			for (int i = 0; i < CLOUD_SEGMENTS; i++) {
				int a = j * across + i, b = a + 1, c = b + across, e = a + across;
				if ((color[a] | color[b] | color[c] | color[e]) >>> 24 == 0) {
					continue;
				}
				Draw.vtPaint(buf, x[a], y[a], z[a], u[a], v[a], color[a]);
				Draw.vtPaint(buf, x[b], y[b], z[b], u[b], v[b], color[b]);
				Draw.vtPaint(buf, x[c], y[c], z[c], u[c], v[c], color[c]);
				Draw.vtPaint(buf, x[e], y[e], z[e], u[e], v[e], color[e]);
			}
		}
		Draw.flushTex(buf, CLOUDS, false, false);
	}

	/** How much of a cloud is there in a direction this far up (the sine of its angle over the horizon): 0 near the horizon, 1 from CLOUD_LOW + CLOUD_FADE degrees. */
	private static double overHorizon(double up) {
		if (up <= SIN_LOW) {
			return 0;
		}
		if (up >= SIN_FULL) {
			return 1;
		}
		return (Math.toDegrees(Math.asin(up)) - CLOUD_LOW) / CLOUD_FADE;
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
}
