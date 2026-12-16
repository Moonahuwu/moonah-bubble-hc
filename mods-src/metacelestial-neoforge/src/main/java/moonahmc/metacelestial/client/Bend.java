package moonahmc.metacelestial.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import moonahmc.metacelestial.Metacelestial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.Arrays;

/**
 * Bent light: the finished frame, with its pixels moved and stretched as if light had been turned on its way to the
 * eye. The program is assets/metacelestial/shaders/core/bend.fsh; how it works is written there.
 * <p>
 * Whoever draws a thing that should bend light says so every frame it is there, with one of the lenses below (up to
 * eight a frame; more are dropped). A lens is a cone round a direction from the eye. Inside it, what lies behind it is
 * drawn:
 * <ul>
 * <li><b>pull</b> above 0: nearer the lens's middle, the more so the nearer the middle it is. The surroundings crowd
 * in round the middle, as round something heavy. Below 0 (down to -0.9): pushed outward, a magnifying glass.</li>
 * <li><b>twist</b>: turned round the middle, by this many radians at the inner edge and less farther out.</li>
 * <li><b>ripples</b>: pushed in and out in rings.</li>
 * </ul>
 * All of it fades to nothing at the lens's outer edge, so a lens has no visible rim. Where lenses overlap, the nearer
 * one bends what the farther one has already bent.
 * <p>
 * The bending is done once the world is finished: after a shader pack's own last pass, and before the HUD (and, with
 * no pack, before the hand). It needs nothing from a pack and a pack needs nothing from it. Client setting
 * `lightBending: false` turns it off.
 */
public final class Bend {
	/** For a lens's `beyond`: nothing but the sky itself is bent, however far the world is drawn. */
	public static final double ONLY_SKY = 1.0e8;
	private static final int MAX = 8;
	private static final float[][] LENS = new float[MAX][16];
	private static int count;
	private static ShaderInstance shader;
	/** Two pictures the size of the frame: each lens reads the one the lens before it drew and draws the other. */
	private static final TextureTarget[] BENT = new TextureTarget[2];

	/** /metabend: a lens to try things with, hung in the world where the player stood. */
	private static Vec3 tryAt;
	private static double tryPull, tryTwist, tryRipples;

	private Bend() {
	}

	static void register(RegisterShadersEvent e) {
		shader = null;
		try {
			e.registerShader(new ShaderInstance(e.getResourceProvider(), Metacelestial.id("bend"), DefaultVertexFormat.POSITION_TEX_COLOR),
					made -> shader = made);
		} catch (Exception ex) {
			Metacelestial.LOG.error("The light-bending shader could not be built; light stays straight", ex);
		}
	}

	public static boolean on() {
		return shader != null && ClientConfig.config.lightBending;
	}

	/** A new frame's lenses start here. */
	static void begin(Vec3 eye, double time) {
		count = 0;
		if (tryAt != null) {
			if (tryPull != 0 || tryTwist != 0) {
				round(eye, tryAt, 0, 6, tryPull, tryTwist);
			}
			if (tryRipples != 0) {
				ripples(eye, tryAt, 0, 6, eye.distanceTo(tryAt), tryRipples, 3, time * 0.02);
			}
		}
	}

	/** /metabend: hang a lens to try in the world (null takes it away). */
	static void tryLens(Vec3 at, double pull, double twist, double ripples) {
		tryAt = at;
		tryPull = pull;
		tryTwist = twist;
		tryRipples = ripples;
	}

	/**
	 * A lens round a thing in the world: it bends what is behind the thing and leaves alone what is in front of it.
	 *
	 * @param eye    where the world is seen from
	 * @param centre the thing's middle
	 * @param inner  the radius of the thing itself, which is not bent (0 if there is nothing there to keep)
	 * @param outer  the radius where the bending ends
	 */
	public static void round(Vec3 eye, Vec3 centre, double inner, double outer, double pull, double twist) {
		Vec3 to = centre.subtract(eye);
		double far = to.length();
		if (far < Math.max(inner, 0.05)) {
			return; // the eye is inside the thing
		}
		add(to.scale(1 / far), Math.atan(inner / far), Math.atan(outer / far), far, Math.max(0.5, outer * 0.5), pull, twist, 0, 0, 0, 0);
	}

	/**
	 * A lens in the sky: round a direction, not a place.
	 *
	 * @param toward     the direction to its middle
	 * @param innerAngle the half-angle of what sits in its middle and is not bent, in radians
	 * @param outerAngle the half-angle where the bending ends
	 * @param beyond     only what is at least this many blocks away is bent ({@link #ONLY_SKY}: the sky and no more)...
	 * @param feather    ...and fully only this many blocks farther still
	 * @param easeIn     over this part of the lens's width, from its inner edge, the bending comes in (0: all of it at
	 *                   the inner edge). For a middle with something lying across its edge, which would show a kink there
	 */
	public static void sky(Vec3 toward, double innerAngle, double outerAngle, double beyond, double feather, double pull, double twist,
						   double easeIn) {
		add(toward.normalize(), innerAngle, outerAngle, beyond, feather, pull, twist, 0, 0, 0, easeIn);
	}

	/**
	 * Rings of ripples round a place in the world, between two radii: a shock running outward if the radii grow, or
	 * water over a lens if `run` does.
	 *
	 * @param beyond only what is at least this many blocks from the eye ripples (0: everything)
	 * @param size   how far a ripple pushes, as a part of the band's width (0.05 is plenty)
	 * @param rings  how many ripples fit in the band
	 * @param run    where the ripples are in their run: adding 1 moves each ripple to where the next one was
	 */
	public static void ripples(Vec3 eye, Vec3 centre, double inner, double outer, double beyond, double size, double rings, double run) {
		Vec3 to = centre.subtract(eye);
		double far = to.length();
		if (far < 0.05) {
			return;
		}
		add(to.scale(1 / far), Math.atan(inner / far), Math.atan(outer / far), beyond, Math.max(0.5, (outer - inner) * 0.5), 0, 0, size, rings,
				run - Math.floor(run), 0);
	}

	private static void add(Vec3 axis, double inner, double outer, double beyond, double feather, double pull, double twist, double ripple,
							double rings, double run, double easeIn) {
		if (count >= MAX || !on() || outer <= inner || outer <= 0) {
			return;
		}
		float[] l = LENS[count++];
		l[0] = (float) axis.x;
		l[1] = (float) axis.y;
		l[2] = (float) axis.z;
		l[3] = (float) Math.max(0, inner);
		l[4] = (float) Math.min(outer, 3.1);
		l[5] = (float) Math.max(0, beyond);
		l[6] = (float) Math.max(0.01, feather);
		// (past these the picture would fold over itself)
		l[7] = (float) Math.max(-0.9, Math.min(3, pull));
		l[8] = (float) twist;
		l[9] = (float) ripple;
		l[10] = (float) rings;
		l[11] = (float) run;
		l[12] = (float) Math.max(0, Math.min(1, easeIn));
		l[13] = l[14] = l[15] = 0;
	}

	/**
	 * Once the world is drawn: bend it, if anything asked for a lens this frame. `view` turns the world's directions
	 * into the eye's, `projection` puts them on the screen.
	 */
	static void apply(Matrix4f view, Matrix4f projection) {
		int lenses = count;
		count = 0;
		if (lenses == 0 || !on()) {
			return;
		}
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		// the farthest lens first
		Integer[] order = new Integer[lenses];
		for (int i = 0; i < lenses; i++) {
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Float.compare(LENS[b][5], LENS[a][5]));
		int smooth = main.filterMode;
		try {
			for (int i = 0; i < BENT.length; i++) {
				if (BENT[i] == null) {
					BENT[i] = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
					BENT[i].setFilterMode(GL11.GL_LINEAR);
				} else if (BENT[i].width != main.width || BENT[i].height != main.height) {
					BENT[i].resize(main.width, main.height, Minecraft.ON_OSX);
					BENT[i].setFilterMode(GL11.GL_LINEAR);
				}
			}
			Matrix4f toScreen = new Matrix4f(projection).mul(view);
			shader.safeGetUniform("ToScreen").set(toScreen.get(new float[16]));
			shader.safeGetUniform("FromScreen").set(new Matrix4f(toScreen).invert().get(new float[16]));

			main.setFilterMode(GL11.GL_LINEAR);
			RenderSystem.backupProjectionMatrix();
			RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
			Matrix4fStack stack = RenderSystem.getModelViewStack();
			stack.pushMatrix();
			stack.identity();
			RenderSystem.applyModelViewMatrix();
			RenderTarget from = main;
			try {
				// a frame can't be read and drawn onto at once: each lens draws the frame, bent, into the next picture...
				for (int i = 0; i < lenses; i++) {
					TextureTarget to = BENT[i % 2];
					shader.safeGetUniform("Lens").set(LENS[order[i]]);
					to.bindWrite(true);
					RenderSystem.setShaderTexture(0, from.getColorTextureId());
					RenderSystem.setShaderTexture(1, main.getDepthTextureId());
					Draw.space(new Matrix4f(), 0, 0, 0);
					BufferBuilder buf = Draw.texQuads();
					Draw.vtPaint(buf, -1, -1, 0, 0, 0, 0xFFFFFFFF);
					Draw.vtPaint(buf, 1, -1, 0, 1, 0, 0xFFFFFFFF);
					Draw.vtPaint(buf, 1, 1, 0, 1, 1, 0xFFFFFFFF);
					Draw.vtPaint(buf, -1, 1, 0, 0, 1, 0xFFFFFFFF);
					Draw.flushCopy(buf, shader);
					from = to;
				}
			} finally {
				stack.popMatrix();
				RenderSystem.applyModelViewMatrix();
				RenderSystem.restoreProjectionMatrix();
			}
			// ...and the last picture goes back over the frame
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
			GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
		} catch (RuntimeException e) {
			Metacelestial.LOG.error("Bending the light failed; it stays straight from here on", e);
			shader = null;
		} finally {
			main.setFilterMode(smooth);
			main.bindWrite(true);
		}
	}
}
