package moonahmc.bubble.client;

import moonahmc.bubble.Gamble;
import moonahmc.bubble.client.net.ClientPlayNetworking;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import static moonahmc.bubble.client.BubbleScreen.MUTED;
import static moonahmc.bubble.client.BubbleScreen.TEXT;
import static moonahmc.bubble.client.BubbleScreen.roundRect;

/**
 * Case opening, on the HUD: a see-through strip at the top of the screen (under any boss bars), so you keep walking,
 * fighting and looking around while it rolls (it is not a screen: nothing is paused and the mouse stays yours). It
 * is up there by default because the middle is for aiming and the bottom belongs to chat and the hotbar; each player
 * can move it to the middle instead (Reel position, saved in config/bubble-client.json as caseReelPosition). One case
 * is one reel, up to five are small reels side by side that stop one after another. The server already decided what
 * you won; this only shows it.
 *
 * Two keys (Options > Controls > Bubble): "Open a case" opens one you carry (hold sneak for up to 5), and pressing it
 * again while the reel rolls stops it right away; "Open a case quietly" opens one with no reel at all. The reel can
 * also be turned off for good (Bubble settings, or the Gamble tab), and then every case opens quietly: the prize just
 * arrives, with the usual chat line.
 */
final class CaseOverlay {
	/** Stopping early: whatever was left of the spin plays out in this long. */
	private static final long FAST_MS = 450;
	private static final long IN_MS = 180;
	/** How long the prize stays up after the last reel stops, and how long it takes to fade. */
	private static final long HOLD_MS = 3200;
	private static final long OUT_MS = 450;
	/** A second press this soon after opening is a double tap, not "stop the reel". */
	private static final long SKIP_AFTER_MS = 350;
	/** The quiet key marks the next roll as quiet; if no roll comes (no cases, cursed...) the mark runs out. */
	private static final long QUIET_MS = 2000;

	static KeyMapping openKey;
	static KeyMapping quietKey;

	private static Gamble.Roll roll;
	private static int n;
	private static long startMs;
	private static long spinMs;
	private static long fastAt = -1;
	private static long doneAt = -1;
	private static double[] fastFrom;
	/** Where in the winning card each reel stops, -0.5..0.5 of a card (so it isn't always dead centre). */
	private static float[] landing;
	private static int[] lastCard;
	private static boolean[] done;
	private static long quietUntil;
	/** Where the boss bars drawn this frame end (they stack down from the top): the reel goes under them. */
	private static int barsBottom;
	private static boolean openDown;
	private static boolean quietDown;
	/** 0 = centred, 1 = moved (and narrowed if it must be) to stay left of the goals list; eased so it glides. Below 0: not set yet. */
	private static float squeeze = -1;
	private static long squeezeAt;

	private CaseOverlay() {
	}

	/** The server rolled: show it, or (quiet) ask for the prize right away and show nothing. */
	static void start(Gamble.Roll r) {
		Minecraft mc = Minecraft.getInstance();
		boolean quiet = !ClientSettings.caseReel || Util.getMillis() < quietUntil;
		quietUntil = 0;
		if (quiet || r.reels().isEmpty()) {
			roll = null;
			ClientPlayNetworking.send(new Gamble.Skip());
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_PICKUP, 1.3f, 0.35f));
			return;
		}
		roll = r;
		n = r.reels().size();
		squeeze = -1;
		startMs = Util.getMillis();
		spinMs = Gamble.SPIN_TICKS * 50L - 500;
		fastAt = -1;
		doneAt = -1;
		fastFrom = null;
		landing = new float[n];
		lastCard = new int[n];
		done = new boolean[n];
		for (int i = 0; i < n; i++) {
			landing[i] = (float) ((Math.random() - 0.5) * 0.7);
			lastCard[i] = -1;
		}
	}

	static void stop() {
		roll = null;
		quietUntil = 0;
	}

	/** A reel is still rolling (the prize hasn't been shown yet). */
	static boolean spinning() {
		return roll != null && doneAt < 0;
	}

	/** Once a client tick: the two keys, the ticking and "you won" sounds, and when it is over. */
	static void tick(Minecraft mc) {
		boolean open = openKey != null && openKey.isDown();
		boolean quiet = quietKey != null && quietKey.isDown();
		if (mc.player != null && mc.screen == null && ClientState.available) {
			// a held key repeats: only the press itself counts
			if (open && !openDown) {
				pressed(false);
			}
			if (quiet && !quietDown) {
				pressed(true);
			}
		}
		openDown = open;
		quietDown = quiet;
		if (roll == null) {
			return;
		}
		if (mc.player == null) {
			roll = null;
			return;
		}
		long now = Util.getMillis();
		boolean all = true;
		int first = firstSpinning();
		for (int r = 0; r < n; r++) {
			double t = progress(r);
			int under = (int) Math.floor(scroll(r, t));
			if (under != lastCard[r] && t < 1 && r == first) {
				mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.9f, 0.12f));
			}
			lastCard[r] = under;
			if (t >= 1 && !done[r]) {
				done[r] = true;
				Gamble.Reel reel = roll.reels().get(r);
				int tier = reel.tiers().get(reel.winner());
				mc.getSoundManager().play(SimpleSoundInstance.forUI(tier >= 3 ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.PLAYER_LEVELUP,
						1.0f + r * 0.05f, tier >= 3 ? 0.7f : 0.35f));
			}
			all &= done[r];
		}
		if (all && doneAt < 0) {
			doneAt = now;
			// shown: the prize can be handed over now (the server would otherwise wait out its own timer)
			ClientPlayNetworking.send(new Gamble.Skip());
		}
		if (doneAt >= 0 && now - doneAt > HOLD_MS + OUT_MS) {
			roll = null;
		}
	}

	private static void pressed(boolean quiet) {
		long now = Util.getMillis();
		if (spinning()) {
			if (now - startMs >= SKIP_AFTER_MS) {
				speedUp();
			}
			return;
		}
		if (quiet) {
			quietUntil = now + QUIET_MS;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.getConnection() == null) {
			return;
		}
		if (!mc.getConnection().hasChannel(Gamble.OpenHeld.ID)) {
			// a server whose Bubble is older than 1.55.0 doesn't know the key
			quietUntil = 0;
			mc.player.displayClientMessage(Component.literal("This server's Bubble is older: right-click a case to open it."), true);
			return;
		}
		// sneaking opens up to five, as it does when you right-click a case
		ClientPlayNetworking.send(new Gamble.OpenHeld(mc.player.isShiftKeyDown()));
	}

	private static void speedUp() {
		if (fastAt >= 0 || !spinning()) {
			return;
		}
		fastFrom = new double[n];
		for (int i = 0; i < n; i++) {
			fastFrom[i] = progress(i);
		}
		fastAt = Util.getMillis();
		ClientPlayNetworking.send(new Gamble.Skip());
	}

	/** 0..1 for reel i; once stopped early, whatever was left plays out in under half a second. */
	private static double progress(int i) {
		long reelMs = spinMs + i * Gamble.STAGGER_TICKS * 50L;
		double normal = Mth.clamp((Util.getMillis() - startMs) / (double) reelMs, 0, 1);
		if (fastAt < 0) {
			return normal;
		}
		double f = Mth.clamp((Util.getMillis() - fastAt) / (double) FAST_MS, 0, 1);
		return fastFrom[i] + (1 - fastFrom[i]) * f;
	}

	/** How far reel i has scrolled, in cards. */
	private static double scroll(int i, double t) {
		double end = roll.reels().get(i).winner() + 0.5 + landing[i];
		return end * (1 - Math.pow(1 - t, 4));
	}

	private static int firstSpinning() {
		for (int r = 0; r < n; r++) {
			if (!done[r]) {
				return r;
			}
		}
		return -1;
	}

	private static int fade(int argb, float alpha) {
		int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
		return (a << 24) | (argb & 0xFFFFFF);
	}

	/** Text colours: the font draws anything nearly see-through as solid, so that is skipped instead. */
	private static boolean textShows(float alpha) {
		return alpha > 0.08f;
	}

	/** A boss bar was just drawn down to here (called for each one, every frame, before render). */
	static void bossBar(int bottom) {
		barsBottom = Math.max(barsBottom, bottom);
	}

	static void render(GuiGraphics ctx) {
		int bars = barsBottom;
		barsBottom = 0;
		if (roll == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui || mc.player == null) {
			return;
		}
		Font font = mc.font;
		long now = Util.getMillis();
		float alpha = Mth.clamp((now - startMs) / (float) IN_MS, 0f, 1f);
		if (doneAt >= 0) {
			alpha *= Mth.clamp(1f - (now - doneAt - HOLD_MS) / (float) OUT_MS, 0f, 1f);
		}
		if (alpha <= 0.02f) {
			return;
		}
		int sw = ctx.guiWidth();
		int sh = ctx.guiHeight();
		boolean one = n == 1;
		int cardH = one ? 36 : 24;
		int pitch = cardH + 2;
		float itemScale = one ? 1.5f : 1f;
		int gap = 6;
		int totalW = one ? Math.min(238, sw - 40) : Math.min(sw - 24, 78 * n + gap * (n - 1));
		int x0 = (sw - totalW) / 2;
		int headH = 12;
		int reelsH = cardH + 6;
		// Middle: the reels across the middle of the screen (the crosshair sits on the marker), still under any boss bars
		boolean middle = ClientSettings.reelMiddle;
		int midTop = Math.max(bars + 8, sh / 2 - cardH / 2 - 3 - headH);
		// The goals list (top right) pops up when a goal moves, often mid-roll: glide clear of it instead of drawing under
		// it (in the middle only when the list reaches down that far)
		int hud = middle && midTop - 5 >= GoalsHud.bottom() ? sw : GoalsHud.left(sw);
		float target = x0 + totalW + 8 > hud ? 1f : 0f;
		squeeze = squeeze < 0 ? target : squeeze + (target - squeeze) * Math.min(1f, (now - squeezeAt) / 120f);
		squeezeAt = now;
		if (squeeze > 0.001f) {
			int room = hud - 24; // between x 10 and 14 short of the list
			int fitW = Math.max(one ? 110 : 44 * n + gap * (n - 1), Math.min(totalW, room));
			int fitX = 10 + Math.max(0, (room - fitW) / 2);
			x0 = Math.round(Mth.lerp(squeeze, x0, fitX));
			totalW = Math.round(Mth.lerp(squeeze, totalW, fitW));
		}
		int reelW = one ? totalW : (totalW - gap * (n - 1)) / n;
		totalW = one ? totalW : reelW * n + gap * (n - 1);
		boolean finished = doneAt >= 0;
		// Several cases: the prizes as one wrapped line of names (three rows at most, when there's little room)
		java.util.List<net.minecraft.util.FormattedCharSequence> wonLines = java.util.List.of();
		if (!one && finished) {
			Component line = Component.empty();
			for (int r = 0; r < n; r++) {
				Gamble.Reel reel = roll.reels().get(r);
				int tier = reel.tiers().get(reel.winner());
				ItemStack won = reel.items().get(reel.winner());
				if (r > 0) {
					line = line.copy().append(Component.literal(", ").withStyle(s -> s.withColor(MUTED & 0xFFFFFF)));
				}
				line = line.copy().append(Rarity.tierName(won.getHoverName().getString(), tier));
			}
			wonLines = font.split(line, Math.max(totalW, 120));
			wonLines = wonLines.subList(0, Math.min(3, wonLines.size()));
		}
		int footH = one ? 24 : 2 + 10 * Math.max(1, wonLines.size());
		// Top centre, under whatever boss bars are showing (or the middle); never so low that it would run off the screen
		int top = Math.max(12, Math.min(middle ? midTop : bars + 8, sh - 60 - headH - reelsH - footH));

		int panelH = headH + reelsH + (finished ? footH : 0) + 8;
		roundRect(ctx, x0 - 6, top - 5, totalW + 12, panelH, 6, fade(0x700B0D10, alpha));

		if (textShows(alpha)) {
			String title = n > 1 ? roll.caseName() + " ×" + n : roll.caseName();
			String hint = "";
			if (!finished && fastAt < 0 && openKey != null && !openKey.isUnbound()) {
				hint = "[" + openKey.getTranslatedKeyMessage().getString() + "] stop";
			} else if (finished && roll.luck() > 0.01f) {
				hint = String.format("Luck +%.1f", roll.luck());
			}
			int room = totalW - (hint.isEmpty() ? 0 : font.width(hint) + 8);
			ctx.drawString(font, font.plainSubstrByWidth(title, Math.max(20, room)), x0, top, fade(TEXT, alpha), true);
			if (!hint.isEmpty() && font.width(hint) + 30 < totalW) {
				ctx.drawString(font, hint, x0 + totalW - font.width(hint), top, fade(MUTED, alpha), true);
			}
		}

		int y = top + headH + 3;
		for (int r = 0; r < n; r++) {
			Gamble.Reel reel = roll.reels().get(r);
			int rx = x0 + r * (reelW + gap);
			int center = rx + reelW / 2;
			double pos = scroll(r, progress(r)) * pitch;
			ctx.enableScissor(rx, y - 3, rx + reelW, y + cardH + 3);
			roundRect(ctx, rx, y - 3, reelW, cardH + 6, 5, fade(0x660E1014, alpha));
			for (int i = 0; i < reel.items().size(); i++) {
				int x = (int) Math.round(center + i * pitch - pos);
				if (x + pitch < rx || x > rx + reelW) {
					continue;
				}
				int tier = reel.tiers().get(i);
				// Epic and Legendary cards breathe a little brighter
				int color = tier >= 3 ? Rarity.pulse(Gamble.TIER_COLORS[tier], 0xFFFFFFFF, tier >= 4 ? 1.2f : 1.8f) : Gamble.TIER_COLORS[tier];
				boolean win = done[r] && i == reel.winner();
				boolean dim = done[r] && !win;
				roundRect(ctx, x, y, cardH, cardH, 4, fade(win ? 0xCC2A3038 : 0x991A1E25, alpha));
				ctx.fillGradient(x + 2, y + cardH - cardH / 3, x + cardH - 2, y + cardH - 2, color & 0x00FFFFFF,
						fade((color & 0x00FFFFFF) | 0x66000000, alpha));
				ctx.fill(x + 2, y + cardH - 2, x + cardH - 2, y + cardH, fade(0xFF000000 | (color & 0xFFFFFF), alpha * (dim ? 0.5f : 1f)));
				if (alpha > 0.4f) {
					ItemStack stack = reel.items().get(i);
					ctx.pose().pushPose();
					ctx.pose().translate(x + cardH / 2f - 8 * itemScale, y + cardH / 2f - 8 * itemScale - 1, 0);
					ctx.pose().scale(itemScale, itemScale, 1f);
					ctx.renderItem(stack, 0, 0);
					ctx.renderItemDecorations(font, stack, 0, 0);
					ctx.pose().popPose();
				}
				if (dim) {
					// the ones you didn't win step back (drawn over the item, which can't fade by itself)
					ctx.pose().pushPose();
					ctx.pose().translate(0, 0, 250);
					roundRect(ctx, x, y, cardH, cardH, 4, fade(0x99101216, alpha));
					ctx.pose().popPose();
				}
				if (win) {
					int pulse = (int) (150 + 100 * Math.sin(now / 120.0));
					ctx.renderOutline(x, y, cardH, cardH, fade((pulse << 24) | (color & 0xFFFFFF), alpha));
				}
			}
			ctx.disableScissor();
			if (!done[r]) {
				ctx.fill(center - 1, y - 4, center + 1, y + cardH + 4, fade(0xE6F2C14E, alpha));
			}
		}

		// What you won
		if (finished && textShows(alpha)) {
			int fy = y + cardH + 7;
			int mid = x0 + totalW / 2;
			if (one) {
				Gamble.Reel reel = roll.reels().get(0);
				ItemStack won = reel.items().get(reel.winner());
				int tier = reel.tiers().get(reel.winner());
				Component line = Component.empty().append(Rarity.tierName(won.getHoverName().getString(), tier))
						.append(won.getCount() > 1 ? "  ×" + won.getCount() : "");
				ctx.drawString(font, line, mid - font.width(line) / 2, fy, fade(TEXT, alpha), true);
				String tierText = Gamble.TIERS[tier];
				ctx.drawString(font, Rarity.tierName(tierText, tier), mid - font.width(tierText) / 2, fy + 11,
						fade(0xFF000000 | Gamble.TIER_COLORS[tier], alpha), true);
			} else {
				for (int i = 0; i < wonLines.size(); i++) {
					ctx.drawString(font, wonLines.get(i), mid - font.width(wonLines.get(i)) / 2, fy + i * 10, fade(TEXT, alpha), true);
				}
			}
		}
	}
}
