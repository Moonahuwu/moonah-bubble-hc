package moonahmc.metacelestial.client;

import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.boss.FallenStarEntity;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * The fight on your screen: the boss's own bar (white, with a pip at each phase's edge and a gold mark where it can't
 * go lower yet), a second bar for whatever the phase asks of you, the Nova's countdown, the line of text the fight
 * sends, and your own countdown if you're a Fallen Star.
 */
public final class Hud {
	private static final int WIDTH = 240;
	private static final float[] PIPS = {0.85f, 0.65f, 0.50f, 0.35f, 0.20f};
	private static final String[] WHEEL = {"jackpot", "bust", "grace", "rot_tide", "low_heaven", "mirror"};
	private static final int[] WHEEL_COLORS = {Palette.GOLD, Palette.WOUND, Palette.MINT, Palette.ROYAL_ROT, Palette.BLUSH, Palette.BONE};

	private Hud() {
	}

	private static int argb(int rgb, double alpha) {
		return Draw.argb(rgb, alpha);
	}

	static void render(GuiGraphics gui, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.options.hideGui) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		Font font = mc.font;
		int w = gui.guiWidth(), h = gui.guiHeight();
		Net.FightState s = ClientFight.state;
		double time = ClientFight.time(partial);

		// the Nova's blast: the screen whites out for a moment if it reached you
		for (ClientFight.BurstFx b : ClientFight.bursts) {
			if (b.b().kind() == Net.NOVA) {
				double k = (ClientFight.ticks - b.born() + partial) / ClientFight.burstLife(Net.NOVA);
				double dx = mc.player.getX() - b.b().x(), dy = mc.player.getY() - b.b().y(), dz = mc.player.getZ() - b.b().z();
				if (k >= 0 && k < 1 && dx * dx + dy * dy + dz * dz < (double) b.b().size() * b.b().size() * 1.3) {
					gui.fill(0, 0, w, h, argb(Palette.mix(Palette.BONE, b.b().color(), (float) k), 0.75 * (1 - k) * (1 - k)));
				}
			}
		}

		if (s.active() && Arena.is(mc.level)) {
			bars(gui, font, s, w, time);
		}
		banner(gui, font, w, h, partial);
		fallen(gui, font, mc, w, h);
	}

	private static void bars(GuiGraphics gui, Font font, Net.FightState s, int w, double time) {
		int x = (w - WIDTH) / 2, y = 20;
		boolean stagger = s.has(Net.STAGGER), shield = s.has(Net.SHIELD) || s.has(Net.BODY_IMMUNE) || s.has(Net.LAST_LIGHT);

		Component name = Component.translatable("entity.metacelestial.metacelestial_wither");
		Component phase = Component.translatable("metacelestial.phase." + Mth.clamp(s.phase(), 1, 7));
		gui.drawString(font, name, x, y - 11, 0xFF000000 | Palette.BONE, true);
		gui.drawString(font, phase, x + WIDTH - font.width(phase), y - 11, 0xFF000000 | Palette.GOLD, true);

		// the bar
		int frame = stagger ? Palette.GOLD : shield ? Palette.ROYAL_ROT : Palette.BLOOD_DUSK;
		gui.fill(x - 2, y - 2, x + WIDTH + 2, y + 9, argb(frame, 0.95));
		gui.fill(x - 1, y - 1, x + WIDTH + 1, y + 8, 0xFF0A0508);
		float hp = Mth.clamp(ClientFight.hpShown, 0, 1), real = Mth.clamp(s.hp(), 0, 1);
		int fill = stagger ? Palette.mix(Palette.BONE, Palette.GOLD, (float) (0.5 + 0.5 * Math.sin(time * 0.6)))
				: shield ? Palette.mix(Palette.BONE, Palette.ROYAL_ROT, 0.55f) : Palette.BONE;
		// what it has just lost shows for a moment in magenta
		if (hp > real) {
			gui.fill(x + Math.round(WIDTH * real), y, x + Math.round(WIDTH * hp), y + 7, 0xFF000000 | Palette.WOUND);
		}
		gui.fill(x, y, x + Math.round(WIDTH * Math.min(hp, real)), y + 7, 0xFF000000 | fill);
		gui.fill(x, y, x + Math.round(WIDTH * Math.min(hp, real)), y + 2, argb(0xFFFFFF, 0.35));
		for (float pip : PIPS) {
			int px = x + Math.round(WIDTH * pip);
			gui.fill(px, y - 1, px + 1, y + 8, pip < real ? 0xFF3A0A1E : argb(Palette.BONE, 0.45));
		}
		// where it can't go below until the phase's task is done
		if (s.floor() > 0.001f) {
			int fx = x + Math.round(WIDTH * s.floor());
			gui.fill(fx - 1, y - 3, fx + 2, y + 10, 0xFF000000 | Palette.GOLD);
		}
		String pct = Math.max(real > 0 ? 1 : 0, Math.round(real * 100)) + "%";
		gui.drawString(font, pct, x + WIDTH + 6, y, 0xFF000000 | Palette.BONE, true);
		if (s.players() > 1) {
			String n = "x" + s.players();
			gui.drawString(font, n, x - 6 - font.width(n), y, argb(Palette.BONE, 0.8), true);
		}

		// the Nova's meter: a thin line that fills, under the bar
		int my = y + 11;
		gui.fill(x, my, x + WIDTH, my + 2, 0xAA0A0508);
		float meter = Mth.clamp(s.novaMeter(), 0, 1);
		gui.fill(x, my, x + Math.round(WIDTH * meter), my + 2, argb(Palette.WOUND, meter > 0.85f ? 0.7 + 0.3 * Math.sin(time * 0.8) : 0.75));

		int line = my + 6;
		if (s.nova() > 0) {
			// charging: the big bar drains to the blast; the mint line is how close you are to breaking it
			boolean mini = s.has(Net.NOVA_MINI);
			Component label = Component.translatable(mini ? "metacelestial.hud.mini_nova" : "metacelestial.hud.nova");
			float left = 1 - Mth.clamp(s.nova(), 0, 1);
			int pulse = Palette.mix(Palette.WOUND, Palette.BONE, (float) (0.5 + 0.5 * Math.sin(time * (0.4 + s.nova() * 1.2))));
			gui.drawCenteredString(font, label, w / 2, line, 0xFF000000 | pulse);
			line += 11;
			gui.fill(x - 1, line - 1, x + WIDTH + 1, line + 7, 0xFF000000 | Palette.WOUND);
			gui.fill(x, line, x + WIDTH, line + 6, 0xFF0A0508);
			gui.fill(x, line, x + Math.round(WIDTH * left), line + 6, 0xFF000000 | pulse);
			line += 9;
			gui.fill(x, line, x + WIDTH, line + 3, 0xAA0A0508);
			gui.fill(x, line, x + Math.round(WIDTH * Mth.clamp(s.novaStagger(), 0, 1)), line + 3, 0xFF000000 | Palette.MINT);
			line += 6;
			gui.drawCenteredString(font, Component.translatable("metacelestial.hud.nova_hint"), w / 2, line, argb(Palette.BONE, 0.9));
			line += 12;
		}
		if (s.has(Net.DYING)) {
			return;
		}
		String gate = switch (s.gate()) {
			case Net.GATE_ORRERY -> "orrery";
			case Net.GATE_EYE -> "eye";
			case Net.GATE_HALO -> "halo";
			case Net.GATE_VEIL -> "veil";
			case Net.GATE_LAST_LIGHT -> "last_light";
			default -> null;
		};
		if (gate != null) {
			int rgb = s.gate() == Net.GATE_VEIL ? Palette.WOUND : s.gate() == Net.GATE_LAST_LIGHT ? Palette.BONE : Palette.MINT;
			int gw = 160, gx = (w - gw) / 2;
			gui.drawCenteredString(font, Component.translatable("metacelestial.gate." + gate), w / 2, line, 0xFF000000 | rgb);
			line += 10;
			gui.fill(gx - 1, line - 1, gx + gw + 1, line + 5, argb(rgb, 0.8));
			gui.fill(gx, line, gx + gw, line + 4, 0xFF0A0508);
			gui.fill(gx, line, gx + Math.round(gw * Mth.clamp(ClientFight.gateShown, 0, 1)), line + 4, 0xFF000000 | rgb);
			line += 6;
			if (s.patience() >= 0) {
				// the mechanic's clock: a thin line that runs down, red and blinking near the end
				float left = Mth.clamp(s.patience(), 0, 1);
				int clock = left < 0.25f ? Palette.mix(Palette.WOUND, Palette.BONE, (float) (0.5 + 0.5 * Math.sin(time * 0.9))) : Palette.BONE;
				gui.fill(gx, line, gx + gw, line + 2, 0xAA0A0508);
				gui.fill(gx, line, gx + Math.round(gw * left), line + 2, argb(clock, 0.9));
				line += 3;
			}
			line += 3;
			Minecraft mc = Minecraft.getInstance();
			if (s.gate() == Net.GATE_EYE && s.watched() != 0 && mc.level != null && mc.player != null) {
				// whose turn it is
				if (s.watched() == mc.player.getId()) {
					int flash = Palette.mix(Palette.GOLD, Palette.BONE, (float) (0.5 + 0.5 * Math.sin(time * 0.7)));
					gui.drawCenteredString(font, Component.translatable("metacelestial.hud.eye_you"), w / 2, line, 0xFF000000 | flash);
				} else {
					Entity watched = mc.level.getEntity(s.watched());
					Component who = watched == null ? Component.literal("...") : watched.getDisplayName();
					gui.drawCenteredString(font, Component.translatable("metacelestial.hud.eye_other", who), w / 2, line, argb(Palette.BONE, 0.8));
				}
				line += 11;
			} else if (s.gate() == Net.GATE_ORRERY) {
				gui.drawCenteredString(font, Component.translatable("metacelestial.hud.orrery"), w / 2, line, argb(Palette.BONE, 0.8));
				line += 11;
			}
		}
		if (s.phase() == 6) {
			// the wheel: what's on (or about to be), and for how long
			boolean spinning = s.has(Net.WHEEL_SPIN);
			int secs = (int) Math.ceil(s.wheelLeft());
			Component text;
			int rgb = Palette.GOLD;
			if (s.wheel() >= 0 && s.wheel() < 6) {
				rgb = WHEEL_COLORS[s.wheel()];
				Component outcome = Component.translatable("metacelestial.wheel." + WHEEL[s.wheel()]);
				text = Component.translatable(spinning ? "metacelestial.hud.wheel_spinning" : "metacelestial.hud.wheel_active", outcome, secs);
			} else {
				text = Component.translatable("metacelestial.hud.wheel_next", secs);
			}
			gui.drawCenteredString(font, text, w / 2, line, 0xFF000000 | readable(rgb));
			line += 11;
		}
		if (s.has(Net.LEASH)) {
			gui.drawCenteredString(font, Component.translatable("metacelestial.hud.leash"), w / 2, line,
					argb(Palette.BLUSH, 0.7 + 0.3 * Math.sin(time * 0.5)));
		}
	}

	private static void banner(GuiGraphics gui, Font font, int w, int h, float partial) {
		if (ClientFight.bannerKey == null || ClientFight.bannerTicks <= 0) {
			return;
		}
		double left = ClientFight.bannerTicks - partial, age = ClientFight.bannerTotal - left;
		double a = Math.min(1, age / 6) * Math.min(1, left / 12);
		if (a < 0.04) {
			return;
		}
		Component text = Component.translatable(ClientFight.bannerKey);
		int tw = font.width(text), x = (w - tw) / 2, y = h - 84;
		gui.fill(x - 8, y - 4, x + tw + 8, y + 12, argb(0x0A0508, 0.55 * a));
		gui.fill(x - 8, y + 12, x + tw + 8, y + 13, argb(ClientFight.bannerColor, 0.9 * a));
		gui.drawString(font, text, x, y, argb(readable(ClientFight.bannerColor), Math.max(0.05, a)), true);
	}

	/** A palette colour as text: the dark ones (the rot purple most of all) are lifted, or they sink into the sky. */
	private static int readable(int rgb) {
		float light = 0.3f * Palette.r(rgb) + 0.59f * Palette.g(rgb) + 0.11f * Palette.b(rgb);
		return light >= 0.55f ? rgb : Palette.mix(rgb, Palette.BONE, Math.min(0.6f, (0.55f - light) * 1.6f));
	}

	/** While you're a Fallen Star: how long a teammate has to reach you. */
	private static void fallen(GuiGraphics gui, Font font, Minecraft mc, int w, int h) {
		if (!mc.player.isSpectator() || !Arena.is(mc.level)) {
			return;
		}
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof FallenStarEntity star && mc.player.getUUID().equals(star.owner())) {
				int secs = (int) Math.ceil(star.left() / 20.0);
				Component title = Component.translatable(star.self() ? "metacelestial.hud.fallen_self" : "metacelestial.hud.fallen");
				gui.drawCenteredString(font, title, w / 2, h / 2 - 30, 0xFF000000 | Palette.MINT);
				gui.pose().pushPose();
				gui.pose().translate(w / 2f, h / 2f - 14, 0);
				gui.pose().scale(3, 3, 1);
				String n = Integer.toString(secs);
				gui.drawString(font, n, -font.width(n) / 2, 0, 0xFF000000 | Palette.BONE, true);
				gui.pose().popPose();
				return;
			}
		}
	}
}
