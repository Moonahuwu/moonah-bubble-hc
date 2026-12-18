package moonahmc.bubble.client;

import com.mojang.math.Axis;
import moonahmc.bubble.Payloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * Fortress / Stronghold pointer (1.53.0), in the top-left corner (the goals and minimaps have the top right, boss bars
 * the top middle). Shows what it points at, how far (flat distance: structures sit at all heights), who found it, and
 * an arrow that turns as you do. It stays until you're there, you leave that dimension, or 15 minutes pass.
 */
final class LocatorHud {
	private static final long SHOW_MS = 15 * 60_000, NONE_MS = 3_000, SLIDE_MS = 250;
	private static final double ARRIVED = 28;
	private static int kind = -1, tx, tz;
	private static boolean none;
	private static String who = "";
	private static long since;

	private LocatorHud() {
	}

	static void ping(Payloads.LocatorPing p) {
		if (!p.found() && kind >= 0 && !none) {
			return; // keep a pointer you already have
		}
		kind = p.kind();
		none = !p.found();
		tx = p.x();
		tz = p.z();
		who = p.who();
		since = System.currentTimeMillis();
	}

	private static int accent(long now, int alpha) {
		double t = (Math.sin(now / 2000.0 * Math.PI * 2) + 1) / 2;
		int r, g, b;
		if (kind == 0) { // nether brick red to blaze orange
			r = (int) (200 + t * 55); g = (int) (40 + t * 110); b = (int) (30 + t * 10);
		} else { // ender teal to eye green
			r = (int) (40 + t * 60); g = (int) (200 + t * 40); b = (int) (170 - t * 60);
		}
		return alpha << 24 | r << 16 | g << 8 | b;
	}

	static void render(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		if (kind < 0 || mc.player == null || mc.level == null || mc.options.hideGui) {
			return;
		}
		long now = System.currentTimeMillis();
		long age = now - since;
		long life = none ? NONE_MS : SHOW_MS;
		ResourceKey<Level> dim = kind == 0 ? Level.NETHER : Level.OVERWORLD;
		double dx = tx + 0.5 - mc.player.getX(), dz = tz + 0.5 - mc.player.getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		if (age > life || (!none && (mc.level.dimension() != dim || flat < ARRIVED))) {
			kind = -1;
			return;
		}
		float in = Mth.clamp(age / (float) SLIDE_MS, 0f, 1f);
		float out = Mth.clamp((life - age) / 400f, 0f, 1f);
		float ease = 1 - (1 - in) * (1 - in) * (1 - in);
		int alpha = (int) (255 * Math.min(in, out));
		if (alpha < 8) {
			return;
		}
		var font = mc.font;
		int w = 138, h = 30;
		int x = (int) (-w + (w + 6) * ease), y = 6;
		int ac = accent(now, alpha);
		g.fill(x, y, x + w, y + h, (int) (alpha * 0.78f) << 24 | (kind == 0 ? 0x160806 : 0x061412));
		g.fill(x, y + h - 2, x + w, y + h, ac);
		g.fill(x, y, x + 2, y + h, ac);
		g.renderItem(new ItemStack(kind == 0 ? Items.NETHER_BRICKS : Items.ENDER_EYE), x + 6, y + 7);
		String name = kind == 0 ? "Nether Fortress" : "Stronghold";
		if (none) {
			g.drawString(font, "No " + name + " in range", x + 26, y + 11, (alpha << 24) | 0xC8B8B0, true);
			return;
		}
		g.drawString(font, name, x + 26, y + 5, ac, true);
		String info = Math.round(flat) + "m" + (who.isEmpty() ? "" : "  \u00B7 " + who);
		g.drawString(font, font.plainSubstrByWidth(info, w - 50), x + 26, y + 17, (alpha << 24) | 0xE8DDD6, true);
		float toward = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
		float turn = Mth.wrapDegrees(toward - mc.player.getYRot());
		g.pose().pushPose();
		g.pose().translate(x + w - 14, y + h / 2f - 1, 0);
		g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
		float pulse = 1.6f + 0.15f * Mth.sin(now / 160f);
		g.pose().scale(pulse, pulse, 1);
		g.drawString(font, "\u25B2", -font.width("\u25B2") / 2, -4, ac, false);
		g.pose().popPose();
	}
}
