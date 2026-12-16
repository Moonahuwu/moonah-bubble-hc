package moonahmc.metacelestial.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import moonahmc.metacelestial.Palette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The drawing kit everything procedural uses: rings, spheres, flat shapes on the water, beams, glows. No models and
 * (mostly) no textures: flat colour, usually added to what's behind it so it glows. Shapes are built fresh every frame
 * and drawn at once; none of them is big.
 * <p>
 * `space` says where the shapes go: a matrix, and a point that is subtracted from every position (the camera, when
 * drawing in the world).
 */
public final class Draw {
	private static Matrix4f matrix = new Matrix4f();
	private static double ox, oy, oz;
	/** The camera's right and up, for things that face it. */
	public static Vec3 right = new Vec3(1, 0, 0), up = new Vec3(0, 1, 0), forward = new Vec3(0, 0, 1);

	private Draw() {
	}

	public static void space(Matrix4f m, double x, double y, double z) {
		matrix = m;
		ox = x;
		oy = y;
		oz = z;
	}

	// ------------------------------------------------------------------ colours

	public static int argb(int rgb, double alpha) {
		int a = (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255);
		return a << 24 | (rgb & 0xFFFFFF);
	}

	/** Brighter or darker. */
	public static int lit(int rgb, double k) {
		k = Math.max(0, k);
		int r = (int) Math.min(255, (rgb >> 16 & 255) * k), g = (int) Math.min(255, (rgb >> 8 & 255) * k), b = (int) Math.min(255, (rgb & 255) * k);
		return r << 16 | g << 8 | b;
	}

	public static int mix(int argb1, int argb2, double t) {
		t = Math.max(0, Math.min(1, t));
		int a = (int) ((argb1 >>> 24) + ((argb2 >>> 24) - (argb1 >>> 24)) * t);
		int r = (int) ((argb1 >> 16 & 255) + ((argb2 >> 16 & 255) - (argb1 >> 16 & 255)) * t);
		int g = (int) ((argb1 >> 8 & 255) + ((argb2 >> 8 & 255) - (argb1 >> 8 & 255)) * t);
		int b = (int) ((argb1 & 255) + ((argb2 & 255) - (argb1 & 255)) * t);
		return a << 24 | r << 16 | g << 8 | b;
	}

	// ------------------------------------------------------------------ buffers

	// Each open builder gets its own memory (the game's shared one can only hold one mesh at a time), handed back when
	// it's drawn.
	private static final ArrayDeque<ByteBufferBuilder> FREE = new ArrayDeque<>();
	private static final Map<BufferBuilder, ByteBufferBuilder> OPEN = new IdentityHashMap<>();

	private static BufferBuilder begin(VertexFormat format) {
		ByteBufferBuilder bytes = FREE.poll();
		if (bytes == null) {
			bytes = new ByteBufferBuilder(1 << 16);
		}
		BufferBuilder buf = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, format);
		OPEN.put(buf, bytes);
		return buf;
	}

	private static MeshData end(BufferBuilder buf) {
		ByteBufferBuilder bytes = OPEN.remove(buf);
		MeshData mesh = buf.build();
		if (bytes != null) {
			FREE.add(bytes);
		}
		return mesh;
	}

	/** Once a frame: take back anything that was begun and never drawn (something threw half way). */
	public static void frame() {
		if (!OPEN.isEmpty()) {
			for (ByteBufferBuilder bytes : OPEN.values()) {
				bytes.discard();
				FREE.add(bytes);
			}
			OPEN.clear();
		}
		AS_TEXTURED.clear();
	}

	/**
	 * With a shader pack on, flat-colour shapes in the world are sent as textured ones with a plain white picture.
	 * Packs shade the game's flat-colour program their own way: BSL gives a whole triangle one corner's colour, which
	 * turned every fade (a beam's edge, a geyser's column, the hole's rim) into saw teeth. Their textured program
	 * blends colours as the game does. Set for the length of the world's effects only: the sky keeps the plain way.
	 */
	private static boolean smooth;
	private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
	/** Builders begun the textured way, and of those the ones that hold light (their colours go in premultiplied). */
	private static final Map<VertexConsumer, Boolean> AS_TEXTURED = new IdentityHashMap<>();

	public static void smooth(boolean on) {
		smooth = on;
	}

	/** Flat-colour quads that are paint: drawn with `flush(buf, false, ...)` or `flushSolid`. */
	public static BufferBuilder quads() {
		return plain(false);
	}

	/** Flat-colour quads that are light: drawn with `flush(buf, true, ...)`. */
	public static BufferBuilder glowQuads() {
		return plain(true);
	}

	private static BufferBuilder plain(boolean light) {
		if (!smooth) {
			return begin(DefaultVertexFormat.POSITION_COLOR);
		}
		BufferBuilder buf = begin(DefaultVertexFormat.POSITION_TEX_COLOR);
		AS_TEXTURED.put(buf, light);
		return buf;
	}

	public static BufferBuilder texQuads() {
		return begin(DefaultVertexFormat.POSITION_TEX_COLOR);
	}

	/** Draw flat-colour quads. `glow` = added to what's behind (light); otherwise ordinary see-through paint. */
	public static void flush(BufferBuilder buf, boolean glow, boolean depthTest, boolean depthWrite) {
		boolean textured = AS_TEXTURED.remove(buf) != null;
		MeshData mesh = end(buf);
		if (mesh == null) {
			return;
		}
		plainShader(textured);
		state(glow, depthTest, depthWrite);
		BufferUploader.drawWithShader(mesh);
		restore();
	}

	private static void plainShader(boolean textured) {
		if (textured) {
			RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
			RenderSystem.setShaderTexture(0, WHITE);
		} else {
			RenderSystem.setShader(GameRenderer::getPositionColorShader);
		}
	}

	/** Draw textured quads: light pictures (`vt`) with `glow`, see-through paint (`vtPaint`) without. */
	public static void flushTex(BufferBuilder buf, ResourceLocation texture, boolean glow, boolean depthTest) {
		MeshData mesh = end(buf);
		if (mesh == null) {
			return;
		}
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, texture);
		state(glow, depthTest, false);
		BufferUploader.drawWithShader(mesh);
		restore();
	}

	/** The same, for a picture that isn't one of the game's named ones (something we painted ourselves this frame). */
	public static void flushTexId(BufferBuilder buf, int textureId, boolean glow, boolean depthTest) {
		MeshData mesh = end(buf);
		if (mesh == null) {
			return;
		}
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, textureId);
		state(glow, depthTest, false);
		BufferUploader.drawWithShader(mesh);
		restore();
	}

	/**
	 * Draw textured quads (`vtPaint`) with a program of our own. What it paints is light plus how much of what's
	 * behind it hides: the light is added, and the rest shows through as far as it isn't hidden.
	 */
	public static void flushShader(BufferBuilder buf, ShaderInstance shader, boolean depthTest) {
		MeshData mesh = end(buf);
		if (mesh == null) {
			return;
		}
		RenderSystem.setShader(() -> shader);
		state(false, depthTest, false);
		RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
		BufferUploader.drawWithShader(mesh);
		restore();
	}

	/** Draw textured quads (`vtPaint`) with a program of our own, exactly as it paints them: nothing behind shows. */
	public static void flushCopy(BufferBuilder buf, ShaderInstance shader) {
		MeshData mesh = end(buf);
		if (mesh == null) {
			return;
		}
		RenderSystem.setShader(() -> shader);
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.disableBlend();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		BufferUploader.drawWithShader(mesh);
		restore();
	}

	/** Draw as plain solid paint: no blending, and only the faces turned toward you. */
	public static void flushSolid(BufferBuilder buf) {
		boolean textured = AS_TEXTURED.remove(buf) != null;
		MeshData mesh = end(buf);
		if (mesh == null) {
			return;
		}
		plainShader(textured);
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.disableBlend();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		RenderSystem.enableCull();
		BufferUploader.drawWithShader(mesh);
	}

	private static final Map<ResourceLocation, Integer> MIPMAPPED = new HashMap<>();

	/**
	 * Give one of our pictures smaller copies of itself for when it's seen small (the game only does that for blocks).
	 * The sea floor's stars run off to the horizon; without this they'd boil into noise out there.
	 */
	public static void mipmapped(ResourceLocation texture) {
		mipmapped(texture, false);
	}

	/** `blocky` = seen close up it keeps its square pixels, as the game's own pictures do. */
	public static void mipmapped(ResourceLocation texture, boolean blocky) {
		AbstractTexture t = Minecraft.getInstance().getTextureManager().getTexture(texture);
		int id = t.getId();
		Integer done = MIPMAPPED.get(texture);
		if (done != null && done == id) {
			return;
		}
		MIPMAPPED.put(texture, id);
		RenderSystem.bindTexture(id);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 8);
		GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LOD, 8);
		GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, blocky ? GL11.GL_NEAREST : GL11.GL_LINEAR);
	}

	/** The game loaded its pictures again: ours have lost their smaller copies. */
	public static void texturesReloaded() {
		MIPMAPPED.clear();
	}

	private static void state(boolean glow, boolean depthTest, boolean depthWrite) {
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.enableBlend();
		if (glow) {
			RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
		} else {
			RenderSystem.defaultBlendFunc();
		}
		if (depthTest) {
			RenderSystem.enableDepthTest();
		} else {
			RenderSystem.disableDepthTest();
		}
		RenderSystem.depthMask(depthWrite);
		RenderSystem.disableCull();
	}

	private static void restore() {
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
	}

	// ------------------------------------------------------------------ vertices

	public static void v(VertexConsumer c, double x, double y, double z, int argb) {
		VertexConsumer vertex = c.addVertex(matrix, (float) (x - ox), (float) (y - oy), (float) (z - oz));
		if (AS_TEXTURED.isEmpty()) {
			vertex.setColor(argb);
			return;
		}
		Boolean light = AS_TEXTURED.get(c);
		if (light == null) {
			vertex.setColor(argb);
			return;
		}
		// the middle of the white picture; and light goes in premultiplied, as in vt, or the textured program would
		// throw away everything under a tenth opaque
		vertex.setUv(0.5f, 0.5f);
		if (light) {
			int a = argb >>> 24;
			vertex.setColor((argb >> 16 & 255) * a / 255, (argb >> 8 & 255) * a / 255, (argb & 255) * a / 255, 255);
		} else {
			vertex.setColor(argb);
		}
	}

	/**
	 * A vertex of a light picture (glow, stars, the accretion disk). Those pictures hold brightness, not transparency,
	 * and are always added to what's behind; the colour's alpha is folded into its red, green and blue here. (The game's
	 * textured shader throws away anything under a tenth opaque, which would cut the soft edge off every glow.)
	 */
	public static void vt(VertexConsumer c, double x, double y, double z, double u, double v, int argb) {
		int a = argb >>> 24;
		c.addVertex(matrix, (float) (x - ox), (float) (y - oy), (float) (z - oz)).setUv((float) u, (float) v)
				.setColor((argb >> 16 & 255) * a / 255, (argb >> 8 & 255) * a / 255, (argb & 255) * a / 255, 255);
	}

	/** A vertex of an ordinary see-through picture (the clouds), colour and alpha as given. */
	public static void vtPaint(VertexConsumer c, double x, double y, double z, double u, double v, int argb) {
		c.addVertex(matrix, (float) (x - ox), (float) (y - oy), (float) (z - oz)).setUv((float) u, (float) v).setColor(argb);
	}

	// ------------------------------------------------------------------ shapes

	/**
	 * A ring (torus) or part of one. It lies in the plane of the two unit directions `u` and `v`, round `c`; `radius`
	 * to the middle of the tube, `tube` the tube's own radius. `from`..`to` in radians (0 is along `u`, turning toward
	 * `v`). The outside of the tube gets `rim`, the inside `core`.
	 */
	public static void torus(VertexConsumer buf, Vec3 c, Vec3 u, Vec3 v, double radius, double tube, int segments, int sides, double from, double to,
							 int core, int rim) {
		Vec3 n = u.cross(v);
		double span = to - from;
		int segs = Math.max(3, (int) Math.ceil(segments * Math.abs(span) / (Math.PI * 2)));
		for (int i = 0; i < segs; i++) {
			double a0 = from + span * i / segs, a1 = from + span * (i + 1) / segs;
			double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
			double d0x = u.x * c0 + v.x * s0, d0y = u.y * c0 + v.y * s0, d0z = u.z * c0 + v.z * s0;
			double d1x = u.x * c1 + v.x * s1, d1y = u.y * c1 + v.y * s1, d1z = u.z * c1 + v.z * s1;
			for (int j = 0; j < sides; j++) {
				double b0 = Math.PI * 2 * j / sides, b1 = Math.PI * 2 * (j + 1) / sides;
				double r0 = radius + Math.cos(b0) * tube, r1 = radius + Math.cos(b1) * tube;
				double h0 = Math.sin(b0) * tube, h1 = Math.sin(b1) * tube;
				int k0 = mix(core, rim, (Math.cos(b0) + 1) / 2), k1 = mix(core, rim, (Math.cos(b1) + 1) / 2);
				v(buf, c.x + d0x * r0 + n.x * h0, c.y + d0y * r0 + n.y * h0, c.z + d0z * r0 + n.z * h0, k0);
				v(buf, c.x + d1x * r0 + n.x * h0, c.y + d1y * r0 + n.y * h0, c.z + d1z * r0 + n.z * h0, k0);
				v(buf, c.x + d1x * r1 + n.x * h1, c.y + d1y * r1 + n.y * h1, c.z + d1z * r1 + n.z * h1, k1);
				v(buf, c.x + d0x * r1 + n.x * h1, c.y + d0y * r1 + n.y * h1, c.z + d0z * r1 + n.z * h1, k1);
			}
		}
	}

	public static void torus(VertexConsumer buf, Vec3 c, Vec3 u, Vec3 v, double radius, double tube, int segments, int sides, int core, int rim) {
		torus(buf, c, u, v, radius, tube, segments, sides, 0, Math.PI * 2, core, rim);
	}

	/** A flat band between two radii in the plane of `u` and `v` (a disc when `inner` is 0), or an arc of one. */
	public static void annulus(VertexConsumer buf, Vec3 c, Vec3 u, Vec3 v, double inner, double outer, int segments, double from, double to, int colorIn,
							   int colorOut) {
		double span = to - from;
		int segs = Math.max(2, (int) Math.ceil(segments * Math.abs(span) / (Math.PI * 2)));
		for (int i = 0; i < segs; i++) {
			double a0 = from + span * i / segs, a1 = from + span * (i + 1) / segs;
			double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
			double d0x = u.x * c0 + v.x * s0, d0y = u.y * c0 + v.y * s0, d0z = u.z * c0 + v.z * s0;
			double d1x = u.x * c1 + v.x * s1, d1y = u.y * c1 + v.y * s1, d1z = u.z * c1 + v.z * s1;
			v(buf, c.x + d0x * inner, c.y + d0y * inner, c.z + d0z * inner, colorIn);
			v(buf, c.x + d1x * inner, c.y + d1y * inner, c.z + d1z * inner, colorIn);
			v(buf, c.x + d1x * outer, c.y + d1y * outer, c.z + d1z * outer, colorOut);
			v(buf, c.x + d0x * outer, c.y + d0y * outer, c.z + d0z * outer, colorOut);
		}
	}

	public static void annulus(VertexConsumer buf, Vec3 c, Vec3 u, Vec3 v, double inner, double outer, int segments, int colorIn, int colorOut) {
		annulus(buf, c, u, v, inner, outer, segments, 0, Math.PI * 2, colorIn, colorOut);
	}

	/** The same band with a texture wrapped round it: u runs round (`wraps` times, starting at `shift`), v from inside to outside. */
	public static void annulusTex(VertexConsumer buf, Vec3 c, Vec3 u, Vec3 v, double inner, double outer, int segments, double from, double to, double wraps,
								  double shift, double v0, double v1, Tint tint) {
		double span = to - from;
		int segs = Math.max(2, (int) Math.ceil(segments * Math.abs(span) / (Math.PI * 2)));
		for (int i = 0; i < segs; i++) {
			double a0 = from + span * i / segs, a1 = from + span * (i + 1) / segs;
			double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
			double d0x = u.x * c0 + v.x * s0, d0y = u.y * c0 + v.y * s0, d0z = u.z * c0 + v.z * s0;
			double d1x = u.x * c1 + v.x * s1, d1y = u.y * c1 + v.y * s1, d1z = u.z * c1 + v.z * s1;
			double u0 = a0 / (Math.PI * 2) * wraps + shift, u1 = a1 / (Math.PI * 2) * wraps + shift;
			vt(buf, c.x + d0x * inner, c.y + d0y * inner, c.z + d0z * inner, u0, v0, tint.at(a0, false));
			vt(buf, c.x + d1x * inner, c.y + d1y * inner, c.z + d1z * inner, u1, v0, tint.at(a1, false));
			vt(buf, c.x + d1x * outer, c.y + d1y * outer, c.z + d1z * outer, u1, v1, tint.at(a1, true));
			vt(buf, c.x + d0x * outer, c.y + d0y * outer, c.z + d0z * outer, u0, v1, tint.at(a0, true));
		}
	}

	/** The colour of a point on a band: `angle` round it, and whether it's on the outer edge. */
	public interface Tint {
		int at(double angle, boolean outer);
	}

	/** The colour of a point on a sphere, from the direction it faces (a unit vector). */
	public interface Shade {
		int at(double nx, double ny, double nz);
	}

	public static void sphere(VertexConsumer buf, Vec3 c, double radius, int around, int updown, Shade shade) {
		for (int j = 0; j < updown; j++) {
			double p0 = Math.PI * j / updown, p1 = Math.PI * (j + 1) / updown;
			double y0 = Math.cos(p0), y1 = Math.cos(p1), r0 = Math.sin(p0), r1 = Math.sin(p1);
			for (int i = 0; i < around; i++) {
				double a0 = Math.PI * 2 * i / around, a1 = Math.PI * 2 * (i + 1) / around;
				double x00 = Math.cos(a0) * r0, z00 = Math.sin(a0) * r0, x10 = Math.cos(a1) * r0, z10 = Math.sin(a1) * r0;
				double x01 = Math.cos(a0) * r1, z01 = Math.sin(a0) * r1, x11 = Math.cos(a1) * r1, z11 = Math.sin(a1) * r1;
				v(buf, c.x + x00 * radius, c.y + y0 * radius, c.z + z00 * radius, shade.at(x00, y0, z00));
				v(buf, c.x + x10 * radius, c.y + y0 * radius, c.z + z10 * radius, shade.at(x10, y0, z10));
				v(buf, c.x + x11 * radius, c.y + y1 * radius, c.z + z11 * radius, shade.at(x11, y1, z11));
				v(buf, c.x + x01 * radius, c.y + y1 * radius, c.z + z01 * radius, shade.at(x01, y1, z01));
			}
		}
	}

	/**
	 * A shade for force fields: bright at the edge you see it by, clear in the middle (a fresnel rim), for a sphere at
	 * `c` seen from `eye`. `flicker` (0..1) puts a moving honeycomb-ish shimmer in it.
	 */
	public static Shade fresnel(Vec3 c, Vec3 eye, int rgbEdge, int rgbMiddle, double edgeAlpha, double middleAlpha, double flicker, double time) {
		Vec3 to = eye.subtract(c);
		double len = to.length();
		Vec3 view = len < 1e-6 ? new Vec3(0, 1, 0) : to.scale(1 / len);
		return (nx, ny, nz) -> {
			double facing = Math.abs(nx * view.x + ny * view.y + nz * view.z);
			double rim = Math.pow(1 - facing, 2.2);
			double shimmer = flicker <= 0 ? 1 : 1 - flicker + flicker * (0.5 + 0.5 * Math.sin(nx * 17 + time * 0.31) * Math.sin(ny * 19 - time * 0.23) * Math.sin(nz * 15 + time * 0.17));
			return mix(argb(rgbMiddle, middleAlpha * shimmer), argb(rgbEdge, edgeAlpha * shimmer), rim);
		};
	}

	public static void quad(VertexConsumer buf, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb) {
		v(buf, a.x, a.y, a.z, argb);
		v(buf, b.x, b.y, b.z, argb);
		v(buf, c.x, c.y, c.z, argb);
		v(buf, d.x, d.y, d.z, argb);
	}

	/**
	 * A cube with its sides along `x`, `y`, `z` (unit directions, right-handed), `half` from the middle to a face.
	 * `inverted` turns every face to look inward: drawn with back faces culled, only its far walls show, which is how
	 * an outline shell is made.
	 */
	public static void cube(VertexConsumer buf, Vec3 c, Vec3 x, Vec3 y, Vec3 z, double half, int argb, boolean inverted) {
		Vec3 px = x.scale(half), py = y.scale(half), pz = z.scale(half);
		face(buf, c.add(px), py, pz, argb, inverted);
		face(buf, c.subtract(px), pz, py, argb, inverted);
		face(buf, c.add(py), pz, px, argb, inverted);
		face(buf, c.subtract(py), px, pz, argb, inverted);
		face(buf, c.add(pz), px, py, argb, inverted);
		face(buf, c.subtract(pz), py, px, argb, inverted);
	}

	public static void cube(VertexConsumer buf, Vec3 c, Vec3 x, Vec3 y, Vec3 z, double half, int argb) {
		cube(buf, c, x, y, z, half, argb, false);
	}

	private static void face(VertexConsumer buf, Vec3 c, Vec3 a, Vec3 b, int argb, boolean inverted) {
		if (inverted) {
			quad(buf, c.subtract(a).subtract(b), c.subtract(a).add(b), c.add(a).add(b), c.add(a).subtract(b), argb);
		} else {
			quad(buf, c.subtract(a).subtract(b), c.add(a).subtract(b), c.add(a).add(b), c.subtract(a).add(b), argb);
		}
	}

	/** A square that faces the camera. */
	public static void billboard(VertexConsumer buf, Vec3 c, double half, int argb) {
		Vec3 r = right.scale(half), u = up.scale(half);
		quad(buf, c.subtract(r).subtract(u), c.add(r).subtract(u), c.add(r).add(u), c.subtract(r).add(u), argb);
	}

	/** The same with the whole texture on it. */
	public static void billboardTex(VertexConsumer buf, Vec3 c, double half, int argb) {
		Vec3 r = right.scale(half), u = up.scale(half);
		vt(buf, c.x - r.x - u.x, c.y - r.y - u.y, c.z - r.z - u.z, 0, 1, argb);
		vt(buf, c.x + r.x - u.x, c.y + r.y - u.y, c.z + r.z - u.z, 1, 1, argb);
		vt(buf, c.x + r.x + u.x, c.y + r.y + u.y, c.z + r.z + u.z, 1, 0, argb);
		vt(buf, c.x - r.x + u.x, c.y - r.y + u.y, c.z - r.z + u.z, 0, 0, argb);
	}

	/** A square with the whole texture on it, in the plane of `u` and `v` (unit directions), `half` from its middle to a side. */
	public static void quadTex(VertexConsumer buf, Vec3 c, Vec3 u, Vec3 v, double half, int argb) {
		Vec3 r = u.scale(half), t = v.scale(half);
		vt(buf, c.x - r.x - t.x, c.y - r.y - t.y, c.z - r.z - t.z, 0, 1, argb);
		vt(buf, c.x + r.x - t.x, c.y + r.y - t.y, c.z + r.z - t.z, 1, 1, argb);
		vt(buf, c.x + r.x + t.x, c.y + r.y + t.y, c.z + r.z + t.z, 1, 0, argb);
		vt(buf, c.x - r.x + t.x, c.y - r.y + t.y, c.z - r.z + t.z, 0, 0, argb);
	}

	/**
	 * A strip of light from a to b, turned to face `eye`: bright down the middle, fading to its edges. Seen from
	 * inside or right beside it, it thins out, so a wide beam never whites out the whole view.
	 */
	public static void beam(VertexConsumer buf, Vec3 a, Vec3 b, Vec3 eye, double width, int rgb, double alpha) {
		Vec3 along = b.subtract(a);
		double length2 = along.lengthSqr();
		double t = length2 < 1e-9 ? 0 : Math.max(0, Math.min(1, eye.subtract(a).dot(along) / length2));
		double away = eye.distanceTo(a.add(along.scale(t)));
		alpha *= Math.max(0.12, Math.min(1, away / (width * 1.6 + 0.01)));
		Vec3 side = along.cross(a.add(b).scale(0.5).subtract(eye));
		double len = side.length();
		if (len < 1e-6) {
			return;
		}
		side = side.scale(width / 2 / len);
		int edge = argb(rgb, 0), mid = argb(rgb, alpha), core = argb(Palette.mix(rgb, Palette.BONE, 0.7f), alpha);
		Vec3 s2 = side.scale(0.3);
		// two soft halves and a hot core
		v(buf, a.x - side.x, a.y - side.y, a.z - side.z, edge);
		v(buf, b.x - side.x, b.y - side.y, b.z - side.z, edge);
		v(buf, b.x, b.y, b.z, mid);
		v(buf, a.x, a.y, a.z, mid);
		v(buf, a.x, a.y, a.z, mid);
		v(buf, b.x, b.y, b.z, mid);
		v(buf, b.x + side.x, b.y + side.y, b.z + side.z, edge);
		v(buf, a.x + side.x, a.y + side.y, a.z + side.z, edge);
		quad(buf, a.subtract(s2), b.subtract(s2), b.add(s2), a.add(s2), core);
	}

	/** A unit vector at right angles to `n`. */
	public static Vec3 side(Vec3 n) {
		Vec3 a = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		return a.cross(n).normalize();
	}
}
