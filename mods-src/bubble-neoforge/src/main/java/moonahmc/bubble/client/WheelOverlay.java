package moonahmc.bubble.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import moonahmc.bubble.Wheel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * The start-of-run and mid-run wheels, drawn over the game (you can still move). The wheel sits on the left edge of
 * the screen with only its right half showing, big, and the pointer at 3 o'clock: every name is written along its
 * slice from the hub to the rim, so the one at the pointer reads left to right. Next to the pointer is the slice it's on
 * right now, and the result once it stops.
 * <p>
 * How a spin plays out, all inside the time the server gives it:
 * <ol>
 * <li>the wheel pops up from its centre;</li>
 * <li>it winds back anticlockwise a little, slowing to a stop;</li>
 * <li>it eases into the spin and swells a little, and the pointer appears;</li>
 * <li>it spins down onto the slice the server picked, slowly growing all the while. The pointer is a flapper: each
 * divider that comes past pushes it down, then it springs back, ticking;</li>
 * <li>when it stops the wheel shrinks back, but the slice it landed on stays the size it was, so it stands out. The
 * wheel flashes white, and the slice and its name flash between white and the slice's colour.</li>
 * </ol>
 */
final class WheelOverlay {
	private static final long SHOW_RESULT_MS = 3500;
	/** Popping up, then winding back, before the spin itself (shorter if the server gives a very short spin). */
	private static final long IN_MS = 350;
	private static final long WIND_MS = 450;
	/** How far it winds back, in degrees. */
	private static final double WIND_DEG = 26;
	/** The swell as the spin gets going. */
	private static final long LAUNCH_MS = 500;
	/** Shrinking back once it has stopped, the white flash, and shrinking away at the very end. */
	private static final long STOP_MS = 450;
	private static final long FLASH_MS = 380;
	private static final long OUT_MS = 250;
	/** The wheel's size at each point, as a share of the biggest it gets. */
	private static final float S_REST = 0.86f, S_WIND = 0.83f, S_LAUNCH = 0.9f, S_FULL = 1f, S_AFTER = 0.8f;
	/** How far a divider pushes the pointer down, in degrees. */
	private static final float FLAP_MAX = 30f;
	private static final int RIM = 0xFF0B0D10;
	private static final int WHITE = 0xFFFFFFFF;

	private static Wheel.Spin spin;
	private static long startMs;
	private static long spinMs;
	private static long inMs;
	private static long leadMs;
	private static int lastSlice;
	private static boolean dinged;
	/** The pointer: how far it was pushed when the last divider let go of it, and when that was. */
	private static float flapFrom;
	private static long flapMs;

	private WheelOverlay() {
	}

	static void start(Wheel.Spin s) {
		spin = s;
		startMs = Util.getMillis();
		spinMs = Math.max(600, s.ticks() * 50L - 300);
		leadMs = Math.min(IN_MS + WIND_MS, spinMs / 4);
		inMs = leadMs * IN_MS / (IN_MS + WIND_MS);
		lastSlice = 0;
		dinged = false;
		flapFrom = 0;
		flapMs = 0;
	}

	static void stop() {
		spin = null;
	}

	// ------------------------------------------------------------------ the motion

	/** Wheel angle in degrees (clockwise) `now` ms in: still, wound back, then 6 turns down onto the result. */
	private static double angleAt(long now, double slice) {
		if (now <= inMs) {
			return 0;
		}
		if (now < leadMs) {
			return -WIND_DEG * easeOutCubic((now - inMs) / (float) (leadMs - inMs));
		}
		double end = 360 * 6 + (360 - (spin.result() + 0.5) * slice);
		double t = Mth.clamp((now - leadMs) / (double) (spinMs - leadMs), 0, 1);
		return -WIND_DEG + (end + WIND_DEG) * spinCurve(t);
	}

	/**
	 * 0 to 1 over the spin: it picks up speed over the first 8% of the time, then slows all the way down. The two halves
	 * meet at the same speed, so there's no jolt.
	 */
	private static double spinCurve(double t) {
		final double a = 0.08;
		final double c = 3 / (2 * a + a * a);
		if (t < a) {
			return c * t * t;
		}
		double u = (1 - t) / (1 - a);
		return 1 - (1 - c * a * a) * u * u * u;
	}

	/** The wheel's size `now` ms in, as a share of the biggest it gets. */
	private static float scaleAt(long now) {
		if (now < inMs) {
			return S_REST * easeOutBack(now / (float) Math.max(1, inMs));
		}
		if (now < leadMs) {
			return Mth.lerp(easeOutCubic((now - inMs) / (float) (leadMs - inMs)), S_REST, S_WIND);
		}
		if (now < spinMs) {
			long into = now - leadMs;
			if (into < LAUNCH_MS) {
				return Mth.lerp(easeOutCubic(into / (float) LAUNCH_MS), S_WIND, S_LAUNCH);
			}
			return Mth.lerp(Math.min(1f, (into - LAUNCH_MS) / (float) Math.max(1, spinMs - leadMs - LAUNCH_MS)), S_LAUNCH, S_FULL);
		}
		return Mth.lerp(easeOutBack(Math.min(1f, (now - spinMs) / (float) STOP_MS)), S_FULL, S_AFTER);
	}

	private static float easeOutCubic(float x) {
		float u = 1 - Mth.clamp(x, 0f, 1f);
		return 1 - u * u * u;
	}

	/** Like easeOutCubic, but it goes a little past the end and comes back. */
	private static float easeOutBack(float x) {
		float u = Mth.clamp(x, 0f, 1f) - 1;
		return 1 + 2.70158f * u * u * u + 1.70158f * u * u;
	}

	/** 1 = white, 0 = its own colour: a few quick flashes when it lands, then a slow glow. */
	private static float flashWave(long since) {
		float strobe = Math.max(0f, 1f - since / 1400f);
		float fast = 0.5f + 0.5f * Mth.cos(since / 45f);
		float slow = 0.5f + 0.5f * Mth.sin(since / 220f);
		return Math.max(strobe * fast, 0.22f * slow);
	}

	private static double norm(double deg) {
		return ((deg % 360) + 360) % 360;
	}

	// ------------------------------------------------------------------ drawing

	static void render(GuiGraphics ctx) {
		if (spin == null || spin.names().isEmpty()) {
			return;
		}
		long now = Util.getMillis() - startMs;
		if (now > spinMs + SHOW_RESULT_MS) {
			spin = null;
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int w = ctx.guiWidth();
		int h = ctx.guiHeight();
		// Centre on the left edge: only the right half shows, so it can be big. This is the biggest it gets.
		float full = Math.min(Math.min(h * 0.47f, w * 0.42f), 190);
		float cx = 0;
		float cy = h / 2f;
		int n = spin.names().size();
		double slice = 360.0 / n;
		boolean stopped = now >= spinMs;
		long since = now - spinMs;
		double rot = angleAt(now, slice);
		// right at the end it all shrinks away
		float leave = easeOutCubic((spinMs + SHOW_RESULT_MS - now) / (float) OUT_MS);
		float r = full * scaleAt(now) * leave;
		// the size it was when it stopped: the slice it landed on stays that big while the rest shrinks back
		float keep = full * S_FULL * leave;
		// The pointer is at 0 degrees (3 o'clock); slice i covers rot + i*slice .. + slice
		int under = Math.floorMod((int) Math.floor(norm(-rot) / slice), n);
		boolean passed = under != lastSlice;
		lastSlice = under;
		if (passed && !stopped) {
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.6f, 0.25f));
		}
		if (stopped && !dinged) {
			dinged = true;
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0f, 0.6f));
		}
		float flap = now >= leadMs ? flap(now, rot, slice, passed, n > 1 && !stopped) : 0;

		ctx.flush();
		Matrix4f m = ctx.pose().last().pose();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		// Darken the left side behind the wheel and the readout, fading out to the right
		float shade = Mth.clamp(now / (float) Math.max(1, inMs), 0f, 1f) * leave;
		hGradient(m, 0, 0, Math.min(w, full * 2.6f), h, ((int) (0x99 * shade) << 24), 0x00000000);
		int[] shown = new int[n];
		int winColor = 0;
		if (r > 0.5f) {
			disc(m, cx, cy, r + 5 * r / full, RIM);
			// lit up while it spins: the slice at the pointer. Once it has stopped the others dim a little.
			float dim = stopped ? 0.3f * Math.min(1f, since / (float) STOP_MS) : 0;
			for (int i = 0; i < n; i++) {
				double a0 = rot + i * slice;
				shown[i] = spin.colors().get(i) | 0xFF000000;
				if (!stopped && now >= leadMs && i == under) {
					shown[i] = brighten(shown[i], 35);
				}
				if (dim > 0) {
					shown[i] = mix(shown[i], RIM, dim);
				}
				wedge(m, cx, cy, r, a0, a0 + slice, shown[i]);
			}
			if (n > 1) {
				float line = Math.max(1f, r / 110f);
				for (int i = 0; i < n; i++) {
					spoke(m, cx, cy, r, rot + i * slice, line, 0xAA0B0D10);
				}
			}
			// the impact: the whole wheel flashes white
			if (stopped && since < FLASH_MS) {
				float f = 1 - since / (float) FLASH_MS;
				disc(m, cx, cy, r + 5 * r / full, ((int) (230 * f * f) << 24) | 0xFFFFFF);
			}
		}
		if (stopped && keep > 0.5f) {
			// the slice it landed on, still the size it was, flashing between white and its own colour
			int win = spin.result();
			double a0 = rot + win * slice;
			winColor = mix(brighten(spin.colors().get(win) | 0xFF000000, 40), WHITE, flashWave(since));
			double pad = n > 1 ? Math.min(slice * 0.2, Math.toDegrees(3.0 / keep)) : 0;
			wedge(m, cx, cy, keep + 4, a0 - pad, a0 + slice + pad, RIM);
			wedge(m, cx, cy, keep, a0, a0 + slice, winColor);
		}
		if (r > 0.5f) {
			disc(m, cx, cy, r * 0.16f, RIM);
			disc(m, cx, cy, r * 0.12f, 0xFFF2C14E);
		}
		if (now >= leadMs) {
			// The pointer turns up as the spin starts, and rides the rim as the wheel grows
			float in = stopped ? 1 : easeOutBack((now - leadMs) / 220f);
			pointer(m, cx + (stopped ? Math.max(r, keep) : r), cy, flap, in * leave);
		}
		RenderSystem.disableBlend();

		// Names along their slices (only the half you can see). Laid out for the biggest size, then scaled with the wheel.
		float inner = full * 0.2f;
		float outer = full * 0.94f;
		float textScale = Mth.clamp((float) (full * 0.6f * Math.toRadians(slice)) / 10.5f, 0.55f, 1.15f);
		int maxW = (int) ((outer - inner) / textScale);
		for (int i = 0; i < n; i++) {
			boolean winner = stopped && i == spin.result();
			float size = (winner ? keep : r) / full;
			double mid = rot + (i + 0.5) * slice;
			double at = norm(mid);
			if (size < 0.05f || (at > 95 && at < 265)) {
				continue; // too small to read, or behind the left edge
			}
			// the colour as drawn (the lit slice is brighter, and the winner's name flips as its slice flashes)
			boolean light = luminance(winner ? winColor : shown[i]) > 150;
			String label = font.plainSubstrByWidth(spin.names().get(i), maxW);
			if (!label.equals(spin.names().get(i))) {
				label = font.plainSubstrByWidth(spin.names().get(i), maxW - font.width("..")) + "..";
			}
			ctx.pose().pushPose();
			ctx.pose().translate(cx, cy, 0);
			ctx.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float) mid));
			ctx.pose().scale(textScale * size, textScale * size, 1);
			// right-aligned against the rim, so names line up at the edge where the pointer is
			int x = (int) (outer / textScale) - font.width(label);
			ctx.drawString(font, label, x, -4, light ? 0xFF15181D : WHITE, !light);
			ctx.pose().popPose();
		}

		// Next to the pointer: what it's on now, then the result
		float tx = cx + full + 31;
		int room = (int) (w - tx - 8);
		if (room > 40 && now >= inMs && leave >= 1f) {
			String title = spin.title();
			String current = spin.names().get(stopped ? spin.result() : under) + (stopped ? "!" : "");
			int curColor = readable(spin.colors().get(stopped ? spin.result() : under) | 0xFF000000);
			// the result lands with a pop, and flashes like its slice
			float big = stopped ? 2.2f * (1 + 0.3f * (float) Math.exp(-since / 140.0)) : 1.6f;
			big = Math.min(big, room / (float) Math.max(1, font.width(current)));
			if (stopped) {
				curColor = mix(curColor, WHITE, flashWave(since));
			}
			ctx.drawString(font, Component.literal(font.plainSubstrByWidth(title, room)), (int) tx, (int) (cy - 9 * big / 2 - 14), 0xFFB8C0CC, true);
			ctx.pose().pushPose();
			ctx.pose().translate(tx, cy - 9 * big / 2, 0);
			ctx.pose().scale(big, big, 1);
			ctx.drawString(font, Component.literal(current), 0, 0, curColor, true);
			ctx.pose().popPose();
			if (stopped) {
				ctx.drawString(font, Component.literal("The wheel has spoken"), (int) tx, (int) (cy + 9 * big / 2 + 5), 0xFF8B95A3, true);
			}
		}
	}

	/**
	 * How far down the pointer is pushed, in degrees. A divider coming up to the pointer catches it and carries it down
	 * until it slips off just past; then the pointer springs back. When the wheel is going too fast to see that happen
	 * (a divider goes by between two frames) it's simply knocked all the way down.
	 */
	private static float flap(long now, double rot, double slice, boolean passed, boolean turning) {
		if (turning) {
			// how far the last divider has gone past the pointer
			double gone = ((rot % slice) + slice) % slice;
			double before = Math.min(3.5, slice * 0.22);
			double after = Math.min(4.5, slice * 0.28);
			double push = gone <= after ? (gone + before) / (before + after)
					: slice - gone <= before ? (before - (slice - gone)) / (before + after) : -1;
			if (push >= 0) {
				flapFrom = FLAP_MAX * (float) push;
				flapMs = now;
				return flapFrom;
			}
			if (passed) {
				flapFrom = FLAP_MAX;
				flapMs = now;
			}
		}
		float dt = now - flapMs;
		return flapFrom * (float) Math.exp(-dt / 70.0) * Mth.cos(dt / 22f);
	}

	/** A white arrow with its tip on the rim at 3 o'clock, hinged at its back end and swung down by `flap` degrees. */
	private static void pointer(Matrix4f m, float rim, float cy, float flap, float size) {
		if (size <= 0.01f) {
			return;
		}
		float px = rim + 18;
		// y points down on screen, so a negative turn swings the tip (left of the hinge) downwards
		Matrix4f pm = new Matrix4f(m).translate(px, cy, 0).rotateZ((float) Math.toRadians(-flap)).scale(size, size, 1).translate(-px, -cy, 0);
		BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
		buf.addVertex(pm, rim + 18, cy - 11, 0).setColor(RIM);
		buf.addVertex(pm, rim - 8, cy, 0).setColor(RIM);
		buf.addVertex(pm, rim + 18, cy + 11, 0).setColor(RIM);
		buf.addVertex(pm, rim + 15, cy - 8, 0).setColor(WHITE);
		buf.addVertex(pm, rim - 4, cy, 0).setColor(WHITE);
		buf.addVertex(pm, rim + 15, cy + 8, 0).setColor(WHITE);
		BufferUploader.drawWithShader(buf.buildOrThrow());
	}

	/** Slice colours as text on the dark readout: very dark ones are lifted so they stay readable. */
	private static int readable(int c) {
		return luminance(c) < 90 ? brighten(c, 90) : c;
	}

	private static double luminance(int c) {
		return 0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255);
	}

	private static int brighten(int c, int by) {
		int r = Math.min(255, ((c >> 16) & 255) + by);
		int g = Math.min(255, ((c >> 8) & 255) + by);
		int b = Math.min(255, (c & 255) + by);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	/** Colour `a` moved `t` of the way (0..1) towards `b`. */
	private static int mix(int a, int b, float t) {
		float u = Mth.clamp(t, 0f, 1f);
		int r = (int) Mth.lerp(u, (a >> 16) & 255, (b >> 16) & 255);
		int g = (int) Mth.lerp(u, (a >> 8) & 255, (b >> 8) & 255);
		int bl = (int) Mth.lerp(u, a & 255, b & 255);
		return 0xFF000000 | (r << 16) | (g << 8) | bl;
	}

	private static void disc(Matrix4f m, float cx, float cy, float r, int color) {
		wedge(m, cx, cy, r, 0, 360, color);
	}

	private static void wedge(Matrix4f m, float cx, float cy, float r, double fromDeg, double toDeg, int color) {
		int steps = Math.max(2, (int) Math.ceil((toDeg - fromDeg) / 3));
		BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
		buf.addVertex(m, cx, cy, 0).setColor(color);
		// Fan vertices go anticlockwise on screen (y points down), so walk the angle backwards.
		for (int s = steps; s >= 0; s--) {
			double a = Math.toRadians(fromDeg + (toDeg - fromDeg) * s / steps);
			buf.addVertex(m, cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, 0).setColor(color);
		}
		MeshData mesh = buf.build();
		if (mesh != null) {
			BufferUploader.drawWithShader(mesh);
		}
	}

	/** A thin line from the hub to the rim between two slices. */
	private static void spoke(Matrix4f m, float cx, float cy, float r, double deg, float width, int color) {
		double a = Math.toRadians(deg);
		float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
		float px = -dy * width / 2, py = dx * width / 2;
		BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		buf.addVertex(m, cx + px, cy + py, 0).setColor(color);
		buf.addVertex(m, cx + dx * r + px, cy + dy * r + py, 0).setColor(color);
		buf.addVertex(m, cx + dx * r - px, cy + dy * r - py, 0).setColor(color);
		buf.addVertex(m, cx - px, cy - py, 0).setColor(color);
		MeshData mesh = buf.build();
		if (mesh != null) {
			BufferUploader.drawWithShader(mesh);
		}
	}

	/** A left-to-right colour fade. */
	private static void hGradient(Matrix4f m, float x0, float y0, float x1, float y1, int from, int to) {
		BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		buf.addVertex(m, x0, y0, 0).setColor(from);
		buf.addVertex(m, x0, y1, 0).setColor(from);
		buf.addVertex(m, x1, y1, 0).setColor(to);
		buf.addVertex(m, x1, y0, 0).setColor(to);
		MeshData mesh = buf.build();
		if (mesh != null) {
			BufferUploader.drawWithShader(mesh);
		}
	}
}
