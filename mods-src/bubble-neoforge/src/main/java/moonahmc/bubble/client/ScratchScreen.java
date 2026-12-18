package moonahmc.bubble.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import static moonahmc.bubble.client.BubbleScreen.CARD;
import static moonahmc.bubble.client.BubbleScreen.MUTED;

/**
 * A scratch card (server Casino.scratch): three silver panels you rub off with the mouse. Three of a kind wins. The prize
 * is decided already; it's handed over once all three are uncovered (or the screen is closed).
 */
final class ScratchScreen extends ScaledScreen {
	private static final int W = 270;
	private static final int H = 176;
	private static final int CELL = 64;
	private static final int GRID = 8;
	private static final int GOLD = 0xFFF2C14E;

	private final String[] symbols = new String[3];
	private final boolean win;
	private final String prize;
	private final boolean[][] covered = new boolean[3][GRID * GRID];
	private final boolean[] revealed = new boolean[3];
	private final long[] revealedAt = new long[3];
	private boolean sent;
	private long doneAt;
	private double lastX = -1;
	private double lastY = -1;
	private long lastScratchSound;
	private int left;
	private int top;

	ScratchScreen(JsonObject o) {
		super(Component.literal("Scratch card"));
		int i = 0;
		for (JsonElement e : o.getAsJsonArray("s")) {
			if (i < 3) {
				symbols[i++] = e.getAsString();
			}
		}
		for (; i < 3; i++) {
			symbols[i] = "skull";
		}
		win = o.get("win").getAsBoolean();
		prize = o.get("prize").getAsString();
		for (boolean[] c : covered) {
			java.util.Arrays.fill(c, true);
		}
	}

	@Override
	protected int panelWidth() {
		return W;
	}

	@Override
	protected int panelHeight() {
		return H;
	}

	private int cellX(int i) {
		return left + (W - 3 * CELL - 2 * 14) / 2 + i * (CELL + 14);
	}

	private int cellY() {
		return top + 50;
	}

	@Override
	protected void init() {
		fit();
		left = (width - W) / 2;
		top = (height - H) / 2;
		BubbleScreen.FlatButton b = addRenderableWidget(new BubbleScreen.FlatButton(left + W - 14 - 80, top + H - 28, 80, 18,
				Component.literal(done() ? "Done" : "Reveal all"), () -> {
			if (done()) {
				onClose();
			} else {
				for (int i = 0; i < 3; i++) {
					reveal(i);
				}
				rebuildWidgets();
			}
		}));
		b.color = GOLD;
	}

	private boolean done() {
		return revealed[0] && revealed[1] && revealed[2];
	}

	private void reveal(int i) {
		if (revealed[i]) {
			return;
		}
		revealed[i] = true;
		revealedAt[i] = net.minecraft.Util.getMillis();
		java.util.Arrays.fill(covered[i], false);
		if (minecraft != null) {
			minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2f + i * 0.2f, 0.5f));
		}
		if (done()) {
			doneAt = net.minecraft.Util.getMillis();
			send();
			if (minecraft != null) {
				minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
						win ? SoundEvents.PLAYER_LEVELUP : SoundEvents.NOTE_BLOCK_BASS.value(), win ? 1.4f : 0.8f, 0.6f));
			}
			rebuildWidgets();
		}
	}

	private void send() {
		if (!sent) {
			sent = true;
			JsonObject o = new JsonObject();
			o.addProperty("a", "scratched");
			ClientTable.send(o);
		}
	}

	/** Rubs off the cover around (x, y). */
	private void scratchAt(double x, double y) {
		double r = 7;
		for (int i = 0; i < 3; i++) {
			if (revealed[i]) {
				continue;
			}
			int cx = cellX(i);
			int cy = cellY();
			if (x < cx - r || x > cx + CELL + r || y < cy - r || y > cy + CELL + r) {
				continue;
			}
			int sq = CELL / GRID;
			boolean any = false;
			for (int gy = 0; gy < GRID; gy++) {
				for (int gx = 0; gx < GRID; gx++) {
					double mx = cx + gx * sq + sq / 2.0;
					double my = cy + gy * sq + sq / 2.0;
					if (covered[i][gy * GRID + gx] && (mx - x) * (mx - x) + (my - y) * (my - y) <= r * r) {
						covered[i][gy * GRID + gx] = false;
						any = true;
					}
				}
			}
			if (any) {
				long now = net.minecraft.Util.getMillis();
				if (now - lastScratchSound > 70 && minecraft != null) {
					lastScratchSound = now;
					minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.SAND_HIT, 1.6f, 0.25f));
				}
				int left = 0;
				for (boolean c : covered[i]) {
					left += c ? 1 : 0;
				}
				if (left <= GRID * GRID * 0.4) {
					reveal(i);
				}
			}
		}
	}

	/** Drawn here, not in renderScaled: Screen.render blurs the world after renderBackground, so anything drawn before it gets blurred too. */
	@Override
	public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
		super.renderBackground(ctx, mouseX, mouseY, delta);
		BubbleScreen.panel(ctx, left, top, W, H);
		BubbleScreen.bigText(ctx, font, "Scratch card", left + 16, top + 14);
		ctx.drawString(font, "Rub the panels with the mouse. Three of a kind wins.", left + 16, top + 34, MUTED, false);
		boolean down = minecraft != null && GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
		if (down) {
			if (lastX >= 0) {
				double d = Math.hypot(mouseX - lastX, mouseY - lastY);
				int steps = Math.max(1, (int) (d / 3));
				for (int s = 1; s <= steps; s++) {
					scratchAt(lastX + (mouseX - lastX) * s / steps, lastY + (mouseY - lastY) * s / steps);
				}
			} else {
				scratchAt(mouseX, mouseY);
			}
			lastX = mouseX;
			lastY = mouseY;
		} else {
			lastX = -1;
		}
		long now = net.minecraft.Util.getMillis();
		for (int i = 0; i < 3; i++) {
			int x = cellX(i);
			int y = cellY();
			boolean glow = done() && win;
			float pulse = 0.5f + 0.5f * (float) Math.sin(now / 160.0 + i);
			BubbleScreen.roundRect(ctx, x - 2, y - 2, CELL + 4, CELL + 4, 6, glow ? BubbleScreen.lerpColor(0xFF8A6A1E, GOLD, pulse) : 0xFF2A2F37);
			BubbleScreen.roundRect(ctx, x, y, CELL, CELL, 5, CARD);
			// what's underneath (pops when it's uncovered)
			float pop = revealed[i] ? Math.min(1, (now - revealedAt[i]) / 220f) : 1;
			float k = revealed[i] ? 1 + 0.25f * (float) Math.sin(pop * Math.PI) : 1;
			ctx.pose().pushPose();
			ctx.pose().translate(x + CELL / 2f, y + CELL / 2f, 0);
			ctx.pose().scale(k, k, 1);
			drawSymbol(ctx, symbols[i]);
			ctx.pose().popPose();
			// the silver cover, lifted above the item (renderItem draws at z 150+, so a flat fill would sit under it)
			int sq = CELL / GRID;
			ctx.pose().pushPose();
			ctx.pose().translate(0, 0, 400);
			for (int gy = 0; gy < GRID; gy++) {
				for (int gx = 0; gx < GRID; gx++) {
					if (covered[i][gy * GRID + gx]) {
						int shade = ((gx * 7 + gy * 13 + i * 5) % 5) * 6;
						int c = 0xFF000000 | (0xA8 + shade) << 16 | (0xAE + shade) << 8 | (0xB8 + shade);
						ctx.fill(x + gx * sq, y + gy * sq, x + gx * sq + sq, y + gy * sq + sq, c);
					}
				}
			}
			ctx.pose().popPose();
			if (!revealed[i]) {
				int covered = 0;
				for (boolean c : this.covered[i]) {
					covered += c ? 1 : 0;
				}
				if (covered == GRID * GRID) {
					ctx.drawCenteredString(font, "?", x + CELL / 2, y + CELL / 2 - 4, 0xFF6B7380);
				}
			}
		}
		if (done()) {
			float t = Math.min(1, (now - doneAt) / 300f);
			String line = win ? "You won: " + prize : prize;
			ctx.pose().pushPose();
			ctx.pose().translate(left + 16, top + H - 24, 0);
			float k = 0.8f + 0.2f * t;
			ctx.pose().scale(k, k, 1);
			ctx.drawString(font, line, 0, 0, win ? GOLD : MUTED, true);
			ctx.pose().popPose();
		} else {
			ctx.drawString(font, "Not scratched yet", left + 16, top + H - 24, 0xFF5E6672, false);
		}
	}

	/** A symbol, centred on the pose's origin. */
	private void drawSymbol(GuiGraphics ctx, String s) {
		if (s.equals("matter")) {
			BubbleScreen.matterIcon(ctx, -16, -16, 32);
			return;
		}
		String id = switch (s) {
			case "chip" -> "bubble:table_chip";
			case "star" -> "minecraft:nether_star";
			case "case" -> "bubble:case";
			case "wheel" -> "bubble:wheel_spin";
			case "dice" -> "bubble:loaded_dice";
			case "diamond" -> "minecraft:diamond";
			default -> "minecraft:skeleton_skull";
		};
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
		ctx.pose().pushPose();
		ctx.pose().scale(2.4f, 2.4f, 1);
		ctx.renderItem(stack, -8, -8);
		ctx.pose().popPose();
	}

	@Override
	public void onClose() {
		send();
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
