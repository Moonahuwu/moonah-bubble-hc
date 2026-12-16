package moonahmc.saprocelestial.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.Saprocelestial;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * One black hole, drawn the same way wherever it is: the giant one in the arena's sky, the singularity a ritual leaves
 * in the overworld, and the way out after the boss dies.
 * <ul>
 * <li><b>Low</b>: the black body, a thin bright photon ring, and (if it has one) the accretion disk: a flat textured
 * band, hotter on one side, whose far side is drawn again as an arch over the top, the way a real one's light bends.</li>
 * <li><b>Medium</b>: also a halo of smeared stars round it, squeezed toward the edge.</li>
 * <li><b>High</b>: more of everything (finer rings, a second halo turning the other way).</li>
 * </ul>
 * Nothing here reads the screen back, so it works with any graphics setting.
 */
public final class BlackHole {
	static final ResourceLocation ACCRETION = Saprocelestial.id("textures/environment/accretion.png");
	static final ResourceLocation LENS = Saprocelestial.id("textures/environment/lens_stars.png");
	static final ResourceLocation GLOW = Saprocelestial.id("textures/environment/glow.png");
	private static final int BLACK = 0xFF040302;

	private BlackHole() {
	}

	/**
	 * @param c      its middle, in the space Draw is set to
	 * @param radius of the black body
	 * @param eye    where it's seen from, in the same space
	 * @param disk   the accretion disk's axis (a unit vector), or null for no disk
	 * @param depth  true in the world (things in front hide it), false in the sky
	 * @param bright 1 is normal; the sky's hole dims and flares
	 * @param time   in ticks
	 */
	public static void draw(Vec3 c, double radius, Vec3 eye, Vec3 disk, boolean depth, double bright, double time, ClientConfig.Quality quality) {
		draw(c, radius, eye, disk, depth, depth, bright, time, quality);
	}

	/**
	 * The same, saying what the black body is. `solid` = a ball that is really there (it hides what is behind it and
	 * what comes after); not solid = a flat disk that only covers what was drawn before it, which is what a hole in the
	 * sky is, also when a shader pack makes us draw the sky's hole in the world (`depth` true, `solid` false).
	 */
	public static void draw(Vec3 c, double radius, Vec3 eye, Vec3 disk, boolean depth, boolean solid, double bright, double time,
							ClientConfig.Quality quality) {
		Vec3 e = eye.subtract(c);
		double d = e.length();
		if (radius <= 0.01 || d < radius * 1.03) {
			return;
		}
		e = e.scale(1 / d);
		// how big the ball looks at its middle's distance (a ball seen close up shows more than its radius)
		double ra = Math.min(radius * 2.5, radius * d / Math.sqrt(d * d - radius * radius));
		// a frame facing the eye: a1 is "over the top of the disk" on screen, a2 runs along the disk
		Vec3 a1 = disk == null ? new Vec3(0, 1, 0) : disk;
		a1 = a1.subtract(e.scale(a1.dot(e)));
		if (a1.lengthSqr() < 1e-4) {
			a1 = Draw.side(e);
		}
		a1 = a1.normalize();
		Vec3 a2 = a1.cross(e).normalize();
		int seg = quality == ClientConfig.Quality.LOW ? 32 : quality == ClientConfig.Quality.MEDIUM ? 48 : 72;
		double b = Math.max(0, bright);

		// a soft glow behind everything
		BufferBuilder buf = Draw.texQuads();
		Draw.quadTex(buf, c, a2, a1, ra * 3.4, Draw.argb(Palette.mix(Palette.ROYAL_ROT, Palette.WOUND, 0.35f), 0.42 * b));
		Draw.flushTex(buf, GLOW, true, depth);

		// the disk: u and v lie in its plane, v toward the eye, so angles 0..pi are its near half
		Vec3 u = null, v = null;
		double turned = 0, edgeOn = 0;
		if (disk != null) {
			v = e.subtract(disk.scale(e.dot(disk)));
			v = v.lengthSqr() < 1e-4 ? Draw.side(disk) : v.normalize();
			u = v.cross(disk).normalize();
			// the texture and the hot side stay where they are in the world, however the eye moves
			Vec3 u0 = Draw.side(disk), v0 = disk.cross(u0);
			turned = Math.atan2(u.dot(v0), u.dot(u0));
			edgeOn = Math.sqrt(Math.max(0, 1 - Math.abs(e.dot(disk))));
			halfDisk(c, u, v, radius, seg, Math.PI, Math.PI * 2, turned, b, time, depth);
		}

		if (quality != ClientConfig.Quality.LOW) {
			halo(c, a2, a1, ra, seg, b, time, 1, depth);
			if (quality == ClientConfig.Quality.HIGH) {
				halo(c, a2, a1, ra * 1.25, seg, b * 0.6, time, -0.6, depth);
			}
		}

		if (disk != null && edgeOn > 0.05) {
			// the far side of the disk, bent over the top (and, fainter, under the bottom)
			final double shift = time * 0.0016, k = b * edgeOn;
			buf = Draw.texQuads();
			Draw.annulusTex(buf, c, a2, a1, ra * 1.03, ra * 1.5, seg, Math.PI * 0.04, Math.PI * 0.96, 2, shift, 0, 1,
					(angle, outer) -> archTint(angle, outer, k));
			Draw.annulusTex(buf, c, a2, a1, ra * 1.02, ra * 1.24, seg, Math.PI * 1.06, Math.PI * 1.94, 2, -shift, 0, 1,
					(angle, outer) -> archTint(angle, outer, k * 0.55));
			Draw.flushTex(buf, ACCRETION, true, depth);
		}

		// the body
		buf = Draw.quads();
		if (solid) {
			Draw.sphere(buf, c, radius, 24, 14, (x, y, z) -> BLACK);
			Draw.flush(buf, false, true, true);
		} else if (depth) {
			// the sky's hole drawn in the world (a shader pack is on): it writes its depth, or the pack's haze, which goes
			// by depth, fills it in like open sky. A touch behind its own rim, so the two don't fight over the same depth.
			double back = radius * 0.06;
			Draw.annulus(buf, c.subtract(e.scale(back)), a2, a1, 0, ra * (d + back) / d, seg, BLACK, BLACK);
			Draw.flush(buf, false, true, true);
		} else {
			Draw.annulus(buf, c, a2, a1, 0, ra, seg, BLACK, BLACK);
			Draw.flush(buf, false, false, false);
		}

		// the photon ring: the last light that gets away
		buf = Draw.glowQuads();
		double flick = 0.9 + 0.1 * Math.sin(time * 0.21);
		Draw.annulus(buf, c, a2, a1, ra * 0.985, ra * 1.03, seg, Draw.argb(Palette.BONE, 0.95 * b * flick), Draw.argb(Palette.BONE, 0.85 * b));
		Draw.annulus(buf, c, a2, a1, ra * 1.03, ra * 1.16, seg, Draw.argb(Palette.GOLD, 0.6 * b), Draw.argb(Palette.GOLD, 0));
		Draw.flush(buf, true, depth, false);

		if (disk != null) {
			halfDisk(c, u, v, radius, seg, 0, Math.PI, turned, b, time, depth);
		}
	}

	private static int archTint(double angle, boolean outer, double k) {
		double s = Math.pow(Math.max(0, Math.abs(Math.sin(angle))), 0.6);
		int rgb = Palette.mix(Palette.WOUND, Palette.BONE, outer ? 0.15f : 0.55f);
		return Draw.argb(rgb, (outer ? 0.0 : 0.85) * s * k);
	}

	private static void halfDisk(Vec3 c, Vec3 u, Vec3 v, double radius, int seg, double from, double to, double turned, double b, double time,
								 boolean depth) {
		final double hot = 0.6; // which way round the disk the bright side is
		BufferBuilder buf = Draw.texQuads();
		double inner = radius * 1.3, mid = radius * 1.7, outer = radius * 2.5;
		double shift = turned / (Math.PI * 2) * 3 + time * 0.0022;
		Draw.Tint in = (angle, far) -> diskTint(angle + turned - hot, far ? 1.0 : 0.75, far ? 0.25 : 0.7, b);
		Draw.Tint out = (angle, far) -> diskTint(angle + turned - hot, far ? 0.0 : 1.0, far ? 0.0 : 0.25, b);
		Draw.annulusTex(buf, c, u, v, inner, mid, seg, from, to, 3, shift, 0, 0.35, in);
		Draw.annulusTex(buf, c, u, v, mid, outer, seg, from, to, 3, shift, 0.35, 1, out);
		Draw.flushTex(buf, ACCRETION, true, depth);
	}

	/** Doppler: the side turning toward you is white hot magenta, the other a dim purple. */
	private static int diskTint(double angle, double alpha, double white, double b) {
		double doppler = 0.5 + 0.5 * Math.cos(angle);
		int rgb = Palette.mix(Palette.ROYAL_ROT, Palette.WOUND, (float) doppler);
		rgb = Palette.mix(rgb, Palette.BONE, (float) (white * doppler));
		return Draw.argb(rgb, alpha * (0.3 + 0.7 * doppler) * b);
	}

	/** Smeared stars round the edge: the nearer the hole, the more they're squeezed. */
	private static void halo(Vec3 c, Vec3 a2, Vec3 a1, double ra, int seg, double b, double time, double spin, boolean depth) {
		BufferBuilder buf = Draw.texQuads();
		double shift = time * 0.0007 * spin;
		int tint = Palette.mix(Palette.BONE, Palette.BLUSH, 0.35f);
		Draw.annulusTex(buf, c, a2, a1, ra * 1.02, ra * 1.3, seg, 0, Math.PI * 2, 2, shift, 0, 0.62,
				(angle, outer) -> Draw.argb(tint, (outer ? 0.75 : 0.95) * b));
		Draw.annulusTex(buf, c, a2, a1, ra * 1.3, ra * 2.3, seg, 0, Math.PI * 2, 2, shift, 0.62, 1,
				(angle, outer) -> Draw.argb(tint, (outer ? 0.0 : 0.75) * b));
		Draw.flushTex(buf, LENS, true, depth);
	}
}
