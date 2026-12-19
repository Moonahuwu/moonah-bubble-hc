package moonahmc.bubble.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import moonahmc.bubble.Payloads;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * The Doom Beam's warning (ChunkSnap.beam on the server): the doomed chunk fills with a column of light from the bottom
 * of the world to the top, with a steady stream of waves of light rising up it, faster and redder as time runs out, and
 * one bright flash when it goes. Drawn with a few hundred quads, so it costs nothing next to the particles it replaces.
 */
final class DoomBeams {
	/** How long the last flash lasts (ms). */
	private static final long FLASH_MS = 700;
	/** One wave every this many blocks up the column. */
	private static final float SPACING = 12f;
	/** How fast the waves rise (blocks a second), when the beam starts and when it goes. */
	private static final float SPEED_START = 8f;
	private static final float SPEED_END = 24f;
	/** A wave's glow below its bright top edge, and above it (blocks). */
	private static final float TAIL = 5f;
	private static final float EDGE = 0.8f;
	/** Walls sit this far inside the chunk, so they don't flicker against blocks on the chunk's edge. */
	private static final double INSET = 0.02;

	private static final class Beam {
		final int cx;
		final int cz;
		long endMs;
		long totalMs = 15_000;
		long flashAt = -1;
		long lastMs = -1;
		/** How far the waves have risen (blocks); grows faster as time runs out. */
		double rise;

		Beam(int cx, int cz) {
			this.cx = cx;
			this.cz = cz;
		}
	}

	private static final Map<Long, Beam> beams = new HashMap<>();
	private static ClientLevel level;

	private DoomBeams() {
	}

	static void update(Payloads.DoomBeam p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != level) {
			beams.clear();
			level = mc.level;
		}
		long now = Util.getMillis();
		Beam b = beams.computeIfAbsent(ChunkPos.asLong(p.chunkX(), p.chunkZ()), k -> new Beam(p.chunkX(), p.chunkZ()));
		if (p.ticksLeft() <= 0) {
			b.flashAt = now;
			return;
		}
		b.endMs = now + p.ticksLeft() * 50L;
		b.totalMs = Math.max(1, p.total()) * 50L;
		b.flashAt = -1;
	}

	static void render(PoseStack pose, Camera camera) {
		Minecraft mc = Minecraft.getInstance();
		if (beams.isEmpty()) {
			return;
		}
		if (mc.level == null || mc.level != level) {
			beams.clear();
			return;
		}
		long now = Util.getMillis();
		// gone after its flash, or (the last packet never came) a few seconds after it was due
		beams.values().removeIf(b -> b.flashAt >= 0 ? now - b.flashAt > FLASH_MS : now > b.endMs + 3000);
		if (beams.isEmpty()) {
			return;
		}
		Vec3 cam = camera.getPosition();
		Matrix4f m = pose.last().pose();
		float bottom = mc.level.getMinBuildHeight();
		float top = mc.level.getMaxBuildHeight();
		BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (Beam b : beams.values()) {
			double x0 = (b.cx << 4) + INSET, z0 = (b.cz << 4) + INSET;
			double x1 = (b.cx << 4) + 16 - INSET, z1 = (b.cz << 4) + 16 - INSET;
			double ddx = cam.x - (x0 + 8), ddz = cam.z - (z0 + 8);
			if (ddx * ddx + ddz * ddz > 600 * 600) {
				continue;
			}
			boolean inside = cam.x >= x0 && cam.x <= x1 && cam.z >= z0 && cam.z <= z1;
			// 0 when it starts, 1 when it goes
			float p = (float) Mth.clamp(1 - (double) (b.endMs - now) / b.totalMs, 0, 1);
			float red = Mth.clamp((p - 0.55f) / 0.45f, 0, 1);
			float r = 1f, g = Mth.lerp(red, 0.93f, 0.22f), bl = Mth.lerp(red, 0.70f, 0.16f);
			// your own chunk: the walls twice as bright (you see one at a time, close up, and it's where to run to), the
			// sheets across it dimmer, so you can still see the ground
			float wallBoost = inside ? 2f : 1f;
			float sheetDim = inside ? 0.5f : 1f;
			// the waves rise quicker as time runs out
			if (b.lastMs >= 0) {
				b.rise += (now - b.lastMs) / 1000.0 * Mth.lerp(p, SPEED_START, SPEED_END);
			}
			b.lastMs = now;
			if (b.flashAt >= 0) {
				float f = 1 - (now - b.flashAt) / (float) FLASH_MS;
				wall(buf, m, cam, x0, z0, x1, z1, bottom, top, 1f, 0.95f, 0.9f, f, f * 0.6f);
				continue;
			}
			float pulse = 0.85f + 0.15f * Mth.sin(now / (float) Mth.lerp(p, 260f, 90f));
			// the column: faint (so the waves show against it), brighter at the bottom, thinning out towards the top
			wall(buf, m, cam, x0, z0, x1, z1, bottom, top, r, g, bl, (0.10f + 0.12f * p) * pulse * wallBoost, 0.02f * wallBoost);
			// the waves: one every SPACING blocks from the bottom of the world up, fading out towards the top
			float height = top - bottom;
			for (float y = bottom + (float) (b.rise % SPACING); y < top; y += SPACING) {
				float f = (y - bottom) / height;
				float a = (0.35f + 0.30f * p) * (1 - f * f);
				// the glow below the edge, the bright edge, and a thin fade above it
				wall(buf, m, cam, x0, z0, x1, z1, y - TAIL, y, r, g, bl, 0, a);
				wall(buf, m, cam, x0, z0, x1, z1, y, y + EDGE, r, g, bl, a, 0);
				// a sheet of light across the chunk at the edge
				sheet(buf, m, cam, x0, z0, x1, z1, y, r, g, bl, a * 0.22f * sheetDim);
			}
		}
		MeshData mesh = buf.build(); // null when nothing was close enough to draw
		if (mesh == null) {
			return;
		}
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE); // light adds up
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		BufferUploader.drawWithShader(mesh);
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
	}

	/** The four sides of the chunk from y0 to y1, alpha a0 at the bottom and a1 at the top. */
	private static void wall(BufferBuilder buf, Matrix4f m, Vec3 cam, double x0, double z0, double x1, double z1, float y0, float y1,
			float r, float g, float b, float a0, float a1) {
		if (a0 <= 0.002f && a1 <= 0.002f) {
			return;
		}
		side(buf, m, cam, x0, z0, x1, z0, y0, y1, r, g, b, a0, a1);
		side(buf, m, cam, x1, z0, x1, z1, y0, y1, r, g, b, a0, a1);
		side(buf, m, cam, x1, z1, x0, z1, y0, y1, r, g, b, a0, a1);
		side(buf, m, cam, x0, z1, x0, z0, y0, y1, r, g, b, a0, a1);
	}

	private static void side(BufferBuilder buf, Matrix4f m, Vec3 cam, double ax, double az, double bx, double bz, float y0, float y1,
			float r, float g, float b, float a0, float a1) {
		float lo = (float) (y0 - cam.y), hi = (float) (y1 - cam.y);
		float axf = (float) (ax - cam.x), azf = (float) (az - cam.z), bxf = (float) (bx - cam.x), bzf = (float) (bz - cam.z);
		buf.addVertex(m, axf, lo, azf).setColor(r, g, b, a0);
		buf.addVertex(m, bxf, lo, bzf).setColor(r, g, b, a0);
		buf.addVertex(m, bxf, hi, bzf).setColor(r, g, b, a1);
		buf.addVertex(m, axf, hi, azf).setColor(r, g, b, a1);
	}

	private static void sheet(BufferBuilder buf, Matrix4f m, Vec3 cam, double x0, double z0, double x1, double z1, float y,
			float r, float g, float b, float a) {
		if (a <= 0.002f) {
			return;
		}
		float yy = (float) (y - cam.y);
		buf.addVertex(m, (float) (x0 - cam.x), yy, (float) (z0 - cam.z)).setColor(r, g, b, a);
		buf.addVertex(m, (float) (x1 - cam.x), yy, (float) (z0 - cam.z)).setColor(r, g, b, a);
		buf.addVertex(m, (float) (x1 - cam.x), yy, (float) (z1 - cam.z)).setColor(r, g, b, a);
		buf.addVertex(m, (float) (x0 - cam.x), yy, (float) (z1 - cam.z)).setColor(r, g, b, a);
	}
}
