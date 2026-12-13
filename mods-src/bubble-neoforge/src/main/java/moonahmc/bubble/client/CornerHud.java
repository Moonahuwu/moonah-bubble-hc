package moonahmc.bubble.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Small things next to the hotbar. On the right, two timers: how long the shop window has left ("🛒 1:23") and your
 * own revive cooldown ("⌛ 4:12", you can't go down again until it's over). On the left, a totem for every Extra Life
 * the group has banked: the more there are, the further the row goes.
 */
final class CornerHud {
	/** When your revive cooldown ends (System.currentTimeMillis), 0 = none. */
	static long reviveCooldownUntil;
	/** Past this many, the row stops growing and a number says how many there are. */
	private static final int MAX_TOTEMS = 6;
	private static ItemStack totem;

	private CornerHud() {
	}

	private static String clock(long ms) {
		long secs = (ms + 999) / 1000;
		return secs / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", secs % 60);
	}

	static void render(GuiGraphics ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui || mc.player.isSpectator()) {
			return;
		}
		Font font = mc.font;
		int x = ctx.guiWidth() / 2 + 91 + 8;
		int y = ctx.guiHeight() - 19;
		int shop = ShopScreen.windowLeft();
		if (shop > 0) {
			long ms = shop * 50L;
			String s = "🛒 " + clock(ms);
			ctx.drawString(font, s, x, y, ms <= 10_000 ? Rarity.pulse(0xFFE06C5A, 0xFFFFC0B0, 2f) : 0xFF6CC5E0, true);
			y -= 11;
		}
		long cd = reviveCooldownUntil - System.currentTimeMillis();
		if (cd > 0) {
			ctx.drawString(font, "⌛ " + clock(cd), x, y, 0xFFB0B6C0, true);
		}
		lives(ctx, mc, font);
	}

	/** Extra Lives: totems in a row going left from the hotbar (past the off-hand slot when that's showing). */
	private static void lives(GuiGraphics ctx, Minecraft mc, Font font) {
		int lives = ClientState.extraLives;
		if (lives <= 0) {
			return;
		}
		if (totem == null) {
			totem = new ItemStack(Items.TOTEM_OF_UNDYING);
		}
		int x = ctx.guiWidth() / 2 - 91 - 8 - 16;
		if (!mc.player.getOffhandItem().isEmpty() && mc.player.getMainArm() == HumanoidArm.RIGHT) {
			x -= 29; // the off-hand slot is in the way
		}
		int y = ctx.guiHeight() - 19;
		int shown = Math.min(lives, MAX_TOTEMS);
		// the one you just won pops in big
		float pop = 1 - Math.min(1f, (Util.getMillis() - ClientState.extraLifeAt) / 450f);
		for (int i = 0; i < shown; i++) {
			int tx = x - i * 15;
			if (i == shown - 1 && pop > 0) {
				float s = 1 + 1.4f * pop * pop;
				ctx.pose().pushPose();
				ctx.pose().translate(tx + 8, y + 8, 0);
				ctx.pose().scale(s, s, 1);
				ctx.renderItem(totem, -8, -8);
				ctx.pose().popPose();
			} else {
				ctx.renderItem(totem, tx, y);
			}
		}
		if (lives > shown) {
			String more = "×" + lives;
			ctx.drawString(font, more, x - (shown - 1) * 15 - font.width(more) - 3, y + 4, 0xFFF2E27A, true);
		}
	}
}
