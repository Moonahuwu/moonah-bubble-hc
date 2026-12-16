package moonahmc.metacelestial.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

/**
 * The sky's black hole as a picture worked out pixel by pixel on the graphics card: light followed backward round the
 * hole, so the disk's far side really does bend up over the top of it. The program is
 * assets/metacelestial/shaders/core/black_hole.fsh; how it works is written there.
 * <p>
 * Two ways to show it:
 * <ul>
 * <li><b>No shader pack</b>: straight onto the sky, on one big square.</li>
 * <li><b>A shader pack is on</b>: packs take over the game's own programs and know nothing of ours, so ours can't draw
 * into the world they are building. Instead the picture is painted into a texture of its own at the very start of the
 * frame, before the pack begins, and that texture is then shown in the world the ordinary way (which the pack does
 * understand): the dark middle as a black disc, the picture's light added over it.</li>
 * </ul>
 * If the program can't be built (an old graphics driver), or the client's blackHoleQuality is LOW, the sky falls back
 * to BlackHole's flat drawing.
 */
final class HoleShader {
	/** From the picture's middle to its edge, in hole radii: the program's EXTENT. */
	static final double EXTENT = 8;
	/** The dark middle's radius as it comes out, in hole radii: light aimed nearer than this never gets away. */
	static final double SHADOW = 2.5;
	/** The painted picture's side in pixels: every one is worked out every frame, so no more than its rim needs to look smooth. */
	private static final int PICTURE = 1536;
	private static final int BLACK = 0xFF040302;

	private static ShaderInstance shader;
	private static TextureTarget picture;
	private static boolean painted;

	private HoleShader() {
	}

	static void register(RegisterShadersEvent e) {
		shader = null;
		try {
			e.registerShader(new ShaderInstance(e.getResourceProvider(), Metacelestial.id("black_hole"), DefaultVertexFormat.POSITION_TEX_COLOR),
					made -> shader = made);
		} catch (Exception ex) {
			Metacelestial.LOG.error("The black hole's shader could not be built; the plain one is drawn instead", ex);
		}
	}

	static boolean usable() {
		return shader != null && ClientConfig.config.blackHoleQuality != ClientConfig.Quality.LOW;
	}

	private static void uniforms(double time, double bright, double size, int mode) {
		shader.safeGetUniform("Time").set((float) time);
		shader.safeGetUniform("Bright").set((float) Math.max(0, bright));
		shader.safeGetUniform("Size").set((float) Math.max(0.02, size));
		shader.safeGetUniform("Mode").set((float) mode);
		shader.safeGetUniform("Steps").set(ClientConfig.config.blackHoleQuality == ClientConfig.Quality.HIGH ? 120f : 72f);
	}

	/**
	 * Straight onto what's been drawn so far: a square `half` from its middle `c` to a side, in the plane of `right`
	 * and `up`. Its light is added; its dark middle and the thick of its disk hide what's behind.
	 */
	static void draw(Vec3 c, Vec3 right, Vec3 up, double half, boolean depth, double bright, double size, double time) {
		uniforms(time, bright, size, 0);
		BufferBuilder buf = Draw.texQuads();
		Draw.quadTex(buf, c, right, up, half, 0xFFFFFFFF);
		Draw.flushShader(buf, shader, depth);
	}

	/**
	 * At the start of every frame. With a shader pack on, in the arena: paint this frame's picture (only its light)
	 * into our own texture.
	 */
	static void paint(Minecraft mc, float partial) {
		painted = false;
		if (!usable() || !ClientConfig.shaderPack() || mc.level == null || !Arena.is(mc.level)) {
			return;
		}
		try {
			if (picture == null) {
				picture = new TextureTarget(PICTURE, PICTURE, false, Minecraft.ON_OSX);
				picture.setFilterMode(GL11.GL_LINEAR);
			}
			picture.bindWrite(true);
			RenderSystem.backupProjectionMatrix();
			RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
			Matrix4fStack view = RenderSystem.getModelViewStack();
			view.pushMatrix();
			view.identity();
			RenderSystem.applyModelViewMatrix();
			try {
				uniforms(ClientFight.time(partial), DrownedSky.holeBright(mc), ClientFight.holeSize(partial), 1);
				// the whole texture, its first row the picture's top (which is how quadTex will ask for it)
				Draw.space(new Matrix4f(), 0, 0, 0);
				BufferBuilder buf = Draw.texQuads();
				Draw.vtPaint(buf, -1, -1, 0, 0, 0, 0xFFFFFFFF);
				Draw.vtPaint(buf, 1, -1, 0, 1, 0, 0xFFFFFFFF);
				Draw.vtPaint(buf, 1, 1, 0, 1, 1, 0xFFFFFFFF);
				Draw.vtPaint(buf, -1, 1, 0, 0, 1, 0xFFFFFFFF);
				Draw.flushShader(buf, shader, false);
				painted = true;
			} finally {
				view.popMatrix();
				RenderSystem.applyModelViewMatrix();
				RenderSystem.restoreProjectionMatrix();
				mc.getMainRenderTarget().bindWrite(true);
			}
		} catch (RuntimeException e) {
			Metacelestial.LOG.error("Painting the black hole's picture failed; the plain one is drawn instead", e);
			shader = null;
		}
	}

	/** Is there a picture from `paint` to show this frame? */
	static boolean painted() {
		return painted && picture != null;
	}

	/**
	 * Show the painted picture in the world: the same square as `draw`, `toward` the unit direction from the eye to it.
	 * The dark middle is a real black disc that writes its depth (a pack's haze goes by depth; without it the hole would
	 * be filled in like open sky), a touch behind the light so the two never fight over the same depth.
	 */
	static void drawPainted(Vec3 c, Vec3 right, Vec3 up, Vec3 toward, double distance, double half, double size) {
		double back = distance * 0.02;
		double radius = SHADOW * half / EXTENT * size * 0.98 * (distance + back) / distance;
		BufferBuilder buf = Draw.quads();
		Draw.annulus(buf, c.add(toward.scale(back)), right, up, 0, radius, 72, BLACK, BLACK);
		Draw.flush(buf, false, true, true);

		buf = Draw.texQuads();
		Draw.quadTex(buf, c, right, up, half, 0xFFFFFFFF);
		Draw.flushTexId(buf, picture.getColorTextureId(), true, true);
	}
}
