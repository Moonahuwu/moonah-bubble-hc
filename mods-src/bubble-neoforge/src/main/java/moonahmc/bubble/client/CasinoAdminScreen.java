package moonahmc.bubble.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static moonahmc.bubble.client.BubbleScreen.CARD;
import static moonahmc.bubble.client.BubbleScreen.MUTED;
import static moonahmc.bubble.client.BubbleScreen.TEXT;

/**
 * Ops (Bubble menu > Admin > Casino): everything around the live table, from server Casino's settings list (each one a
 * toggle or a choice of values), a tab per section, plus buttons to set things off now. Changes are sent straight away.
 */
final class CasinoAdminScreen extends ScaledScreen {
	private static final int W = 500;
	private static final int H = 350;
	private static final int ROW = 28;
	private static final int GOLD = 0xFFF2C14E;
	private static int tab;

	private final Screen parent;
	private int left;
	private int top;

	CasinoAdminScreen(Screen parent) {
		super(Component.literal("Casino"));
		this.parent = parent;
		JsonObject o = new JsonObject();
		o.addProperty("a", "casino");
		ClientTable.send(o);
	}

	@Override
	protected int panelWidth() {
		return W;
	}

	@Override
	protected int panelHeight() {
		return H;
	}

	void refresh() {
		rebuildWidgets();
	}

	/** section -> its settings, in order. */
	private static Map<String, List<JsonObject>> sections() {
		Map<String, List<JsonObject>> out = new LinkedHashMap<>();
		if (ClientTable.casino != null) {
			for (JsonElement e : ClientTable.casino.getAsJsonArray("settings")) {
				JsonObject s = e.getAsJsonObject();
				out.computeIfAbsent(s.get("s").getAsString(), k -> new ArrayList<>()).add(s);
			}
		}
		out.put("Run now", List.of());
		return out;
	}

	private int rowY(int i) {
		return top + 66 + i * ROW;
	}

	private static void set(JsonObject s, double v) {
		s.addProperty("now", v);
		JsonObject o = new JsonObject();
		o.addProperty("a", "casinoSet");
		o.addProperty("k", s.get("k").getAsString());
		o.addProperty("v", v);
		ClientTable.send(o);
	}

	private static void run(String what) {
		JsonObject o = new JsonObject();
		o.addProperty("a", "casinoDo");
		o.addProperty("what", what);
		ClientTable.send(o);
	}

	private static final String[][] ACTIONS = {
			{"house", "House Round", "The run pauses; everyone gets a free bet"},
			{"dealer", "The Dealer", "Walks up to you: high card for a stake"},
			{"roulette", "Roulette Roulette", "Red: horde, black: supply drop, green: jackpot"},
			{"ante", "Mandatory Ante", "Everyone puts in, one spin, winners split it"},
			{"stage", "Stage rewards", "Hands out the chips, Lucky Seat and cashback now"},
			{"chips", "Give me 10 chips", "For testing the table"},
			{"scratch", "Give me a scratch card", "For testing"}};

	@Override
	protected void init() {
		fit();
		left = (width - W) / 2;
		top = (height - H) / 2;
		addRenderableWidget(new BubbleScreen.FlatButton(left + W - 14 - 64, top + 12, 64, 18, Component.literal("Back"), this::onClose)).ghost = true;
		Map<String, List<JsonObject>> secs = sections();
		List<String> names = new ArrayList<>(secs.keySet());
		tab = Math.max(0, Math.min(tab, names.size() - 1));
		int tx = left + 16;
		for (int i = 0; i < names.size(); i++) {
			int index = i;
			int w = font.width(names.get(i)) + 16;
			BubbleScreen.FlatButton b = addRenderableWidget(new BubbleScreen.FlatButton(tx, top + 40, w, 16, Component.literal(names.get(i)), () -> {
				tab = index;
				rebuildWidgets();
			}));
			b.ghost = tab != i;
			b.selected = tab == i;
			b.color = GOLD;
			tx += w + 4;
		}
		String name = names.get(tab);
		if (name.equals("Run now")) {
			for (int i = 0; i < ACTIONS.length; i++) {
				String what = ACTIONS[i][0];
				BubbleScreen.FlatButton b = addRenderableWidget(new BubbleScreen.FlatButton(left + W - 22 - 90, rowY(i) + 5, 90, 16,
						Component.literal("Go"), () -> run(what)));
				b.color = GOLD;
			}
			return;
		}
		List<JsonObject> rows = secs.get(name);
		for (int i = 0; i < rows.size(); i++) {
			JsonObject s = rows.get(i);
			JsonArray vs = s.getAsJsonArray("v");
			double[] values = new double[vs.size()];
			for (int k = 0; k < values.length; k++) {
				values[k] = vs.get(k).getAsDouble();
			}
			if (s.get("b").getAsBoolean()) {
				addRenderableWidget(new BubbleScreen.Toggle(left + W - 22 - 34, rowY(i) + 5, () -> s.get("now").getAsDouble() != 0, v -> set(s, v ? 1 : 0), GOLD));
			} else {
				JsonArray ns = s.getAsJsonArray("n");
				String[] opts = new String[ns.size()];
				for (int k = 0; k < opts.length; k++) {
					opts[k] = ns.get(k).getAsString();
				}
				addRenderableWidget(new BubbleScreen.Choice(left + W - 22 - 96, rowY(i) + 5, 96, 16, opts, () -> {
					double now = s.get("now").getAsDouble();
					int best = 0;
					for (int k = 1; k < values.length; k++) {
						if (Math.abs(values[k] - now) < Math.abs(values[best] - now)) {
							best = k;
						}
					}
					return best;
				}, v -> set(s, values[v])));
			}
		}
	}

	/** Drawn here, not in renderScaled: Screen.render blurs the world after renderBackground, so anything drawn before it gets blurred too. */
	@Override
	public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
		super.renderBackground(ctx, mouseX, mouseY, delta);
		BubbleScreen.panel(ctx, left, top, W, H);
		BubbleScreen.bigText(ctx, font, "Casino", left + 16, top + 14);
		String status = ClientTable.casino != null && ClientTable.casino.has("status") ? ClientTable.casino.get("status").getAsString() : "Loading...";
		ctx.drawString(font, font.plainSubstrByWidth(status, W - 200), left + 100, top + 18, MUTED, false);
		Map<String, List<JsonObject>> secs = sections();
		List<String> names = new ArrayList<>(secs.keySet());
		if (tab < names.size()) {
			String name = names.get(tab);
			if (name.equals("Run now")) {
				for (int i = 0; i < ACTIONS.length; i++) {
					int y = rowY(i);
					BubbleScreen.roundRect(ctx, left + 14, y, W - 28, ROW - 3, 5, CARD);
					ctx.drawString(font, ACTIONS[i][1], left + 24, y + 4, TEXT, false);
					ctx.drawString(font, ACTIONS[i][2], left + 24, y + 14, MUTED, false);
				}
			} else {
				List<JsonObject> rows = secs.get(name);
				for (int i = 0; i < rows.size(); i++) {
					JsonObject s = rows.get(i);
					int y = rowY(i);
					BubbleScreen.roundRect(ctx, left + 14, y, W - 28, ROW - 3, 5, CARD);
					ctx.drawString(font, s.get("l").getAsString(), left + 24, y + 4, TEXT, false);
					ctx.drawString(font, font.plainSubstrByWidth(s.get("d").getAsString(), W - 160), left + 24, y + 14, MUTED, false);
				}
			}
		}
		ctx.drawString(font, "Prices: the shop's Gamble tab (Table). Event and slice weights: Events & director, Wheels.", left + 16, top + H - 16, 0xFF5E6672, false);
	}

	@Override
	public void onClose() {
		if (minecraft != null) {
			minecraft.setScreen(parent);
		}
	}
}
