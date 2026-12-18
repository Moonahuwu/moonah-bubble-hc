package moonahmc.bubble.client;

import com.mojang.math.Axis;
import moonahmc.bubble.ModContent;
import moonahmc.bubble.Payloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * After you mine TUFFium: a panel at the top of the screen that points to the nearest other TUFFium ore (sent by the
 * server). It slides in, its arrow turns as you do, it shows how far and how far up or down, and the glow pulses. It
 * goes away after a while, once you're on top of it, or once that ore is gone.
 */
final class TuffiumHud {
	private static final long SHOW_MS = 15_000, NONE_MS = 3_000, SLIDE_MS = 250;
	private static BlockPos target;
	private static boolean none;
	private static long since;
	private static ItemStack icon;

	private TuffiumHud() {
	}

	static void ping(Payloads.TuffiumPing p) {
		none = !p.found();
		target = p.found() ? new BlockPos(p.x(), p.y(), p.z()) : null;
		since = System.currentTimeMillis();
	}

	private static int glow(long now, int alpha) {
		double t = (Math.sin(now / 2400.0 * Math.PI * 2) + 1) / 2;
		int r = (int) (255 - t * 75), g = (int) (138 - t * 118), b = (int) (40 - t * 14);
		return alpha << 24 | r << 16 | g << 8 | b;
	}

	static void render(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || (target == null && !none) || mc.options.hideGui) {
			return;
		}
		long now = System.currentTimeMillis();
		long age = now - since;
		long life = none ? NONE_MS : SHOW_MS;
		if (age > life) {
			target = null;
			none = false;
			return;
		}
		if (target != null) {
			double d = Math.sqrt(mc.player.blockPosition().distSqr(target));
			if (d < 2.5 || (mc.level.isLoaded(target) && !mc.level.getBlockState(target).is(ModContent.TUFFIUM_ORE.get()))) {
				target = null; // got there (or someone else mined it)
				return;
			}
		}
		// slide down from above, fade at the end
		float in = Mth.clamp(age / (float) SLIDE_MS, 0f, 1f);
		float out = Mth.clamp((life - age) / 400f, 0f, 1f);
		float ease = 1 - (1 - in) * (1 - in) * (1 - in);
		int alpha = (int) (255 * Math.min(in, out));
		if (alpha < 8) {
			return;
		}
		var font = mc.font;
		int w = 150, h = 30;
		int x = (g.guiWidth() - w) / 2;
		int y = (int) (-h + (h + 14) * ease);
		int accent = glow(now, alpha);
		g.fill(x, y, x + w, y + h, (int) (alpha * 0.78f) << 24 | 0x140A08);
		g.fill(x, y + h - 2, x + w, y + h, accent);
		g.fill(x, y, x + 2, y + h, accent);
		if (icon == null) {
			icon = new ItemStack(ModContent.TUFFIUM_ORE_ITEM.get());
		}
		g.renderItem(icon, x + 6, y + 7);
		if (none) {
			g.drawString(font, "No more TUFFium nearby", x + 28, y + 11, (alpha << 24) | 0xC8B8B0, true);
			return;
		}
		g.drawString(font, "Next TUFFium", x + 28, y + 5, accent, true);
		var eye = mc.player.getEyePosition();
		double dx = target.getX() + 0.5 - eye.x, dy = target.getY() + 0.5 - eye.y, dz = target.getZ() + 0.5 - eye.z;
		int dist = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
		int up = (int) Math.round(dy);
		String info = dist + "m" + (Math.abs(up) >= 2 ? (up > 0 ? "  \u25B2" : "  \u25BC") + Math.abs(up) : "  level");
		g.drawString(font, info, x + 28, y + 17, (alpha << 24) | 0xE8DDD6, true);
		// the arrow: straight up = straight ahead
		float toward = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
		float turn = Mth.wrapDegrees(toward - mc.player.getYRot());
		int ax = x + w - 18, ay = y + h / 2 - 1;
		g.pose().pushPose();
		g.pose().translate(ax, ay, 0);
		g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
		float pulse = 1.6f + 0.15f * Mth.sin(now / 160f);
		g.pose().scale(pulse, pulse, 1);
		g.drawString(font, "\u25B2", -font.width("\u25B2") / 2, -4, accent, false);
		g.pose().popPose();
	}
}
