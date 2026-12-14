package moonahmc.bubble.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import moonahmc.bubble.Matter;
import moonahmc.bubble.Table;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static moonahmc.bubble.client.BubbleScreen.CARD;
import static moonahmc.bubble.client.BubbleScreen.MUTED;
import static moonahmc.bubble.client.BubbleScreen.TEXT;
import static moonahmc.bubble.client.BubbleScreen.lerpColor;
import static moonahmc.bubble.client.BubbleScreen.roundRect;

/**
 * The live table (Shop > Gamble > the banner at the top): whichever game is up right now, shared with everyone who has it
 * open. All results come from the server (Table); this only draws them and sends bets.
 */
final class TableScreen extends ScaledScreen {
	private static final int W = 460;
	private static final int H = 304;
	private static final int GOLD = 0xFFF2C14E;
	private static final int RED = 0xFFD9483B;
	private static final int GREEN = 0xFF3DBE7A;
	private static final int BLACK = 0xFF30353D;
	private static final int WIN = 0xFF6CDB9A;
	private static final int LOSE = 0xFFEF7D7D;
	private static final String[] RISKS = {"Low risk", "Medium risk", "High risk"};
	private static final double[] AUTOS = {0, 1.5, 2, 3, 5, 10};
	private static final String[] AUTO_NAMES = {"Auto cash-out: off", "Auto at 1.5×", "Auto at 2×", "Auto at 3×", "Auto at 5×", "Auto at 10×"};
	private static final int[] MINUTES = {1, 2, 3, 5, 10, 15, 30};
	private static final int[] MAX_BETS = {100, 250, 500, 1000, 2500, 5000, 10000, 50000};
	private static final String[] SUITS = {"♠", "♥", "♦", "♣"};
	private static final String[] RANKS = {"", "A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};

	/** Remembered between openings. */
	static double bet = 25;
	static int risk = 1;
	static int auto;

	private final Screen parent;
	private int left;
	private int top;
	private boolean admin;
	private String builtFor = "";
	private boolean builtAdmin;
	private boolean builtOn;

	/** Buttons whose label and visibility follow the state, updated every frame. */
	private record Dyn(BubbleScreen.FlatButton b, BooleanSupplier shown, BooleanSupplier usable, Supplier<String> label) {
	}

	private final List<Dyn> dyn = new ArrayList<>();

	// roulette strip
	private float stripPos;
	private float spinFrom;
	private float spinTo;
	private long spinStart = -1;
	private int lastTile;

	// plinko
	private final long[] slotFlash = new long[13];

	private record Popup(float x, float y, String text, int color, long at) {
	}

	private final List<Popup> popups = new ArrayList<>();

	private int lastPhase = -1;

	/** When things were first drawn (keyed "w:id", "r:id:colour", "c:id"...), for pop-in and slide-in animations. */
	private final java.util.Map<String, Long> born = new java.util.HashMap<>();
	/** Cards on the blackjack table: key -> {arrive start, flip start, value}. */
	private final java.util.Map<String, long[]> cardAnim = new java.util.HashMap<>();
	private int dealtThisFrame;
	private final java.util.Map<String, java.util.UUID> uuids = new java.util.HashMap<>();
	private final double[] lastTotals = new double[3];
	private final long[] totalBump = new long[3];

	TableScreen(Screen parent) {
		super(Component.literal("Live Table"));
		this.parent = parent;
	}

	@Override
	protected int panelWidth() {
		return W;
	}

	@Override
	protected int panelHeight() {
		return H;
	}

	// ------------------------------------------------------------------ layout

	private int gx() {
		return left + 14;
	}

	private int gy() {
		return top + 54;
	}

	private static final int GW = 320;
	private static final int GH = 186;

	private int sx() {
		return left + 342;
	}

	private int sw() {
		return W - 14 - 342;
	}

	private int by() {
		return top + 248;
	}

	// ------------------------------------------------------------------ state helpers

	private static JsonObject st() {
		return ClientTable.state;
	}

	private static long now() {
		return Util.getMillis();
	}

	private static int phase() {
		return st() == null ? 0 : st().get("phase").getAsInt();
	}

	/** Ticks since this phase started (smooth between server updates). */
	private static float age() {
		return st() == null ? 0 : st().get("phaseAge").getAsFloat() + (now() - ClientTable.stateAt) / 50f;
	}

	/** Ticks until this phase ends. */
	private static float phaseLeft() {
		return st() == null ? 0 : Math.max(0, st().get("phaseLeft").getAsFloat() - (now() - ClientTable.stateAt) / 50f);
	}

	private static String me() {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		return p == null ? "" : p.getUUID().toString();
	}

	private static List<JsonObject> bets() {
		List<JsonObject> out = new ArrayList<>();
		if (st() != null && st().has("bets")) {
			for (JsonElement e : st().getAsJsonArray("bets")) {
				out.add(e.getAsJsonObject());
			}
		}
		return out;
	}

	private static JsonObject mine() {
		String me = me();
		for (JsonObject b : bets()) {
			if (b.get("id").getAsString().equals(me)) {
				return b;
			}
		}
		return null;
	}

	private static double num(JsonObject o, String k) {
		return o != null && o.has(k) ? o.get(k).getAsDouble() : 0;
	}

	private static int minBet() {
		return st() == null ? 1 : st().get("min").getAsInt();
	}

	private static int maxBet() {
		return st() == null ? 1000 : st().get("max").getAsInt();
	}

	private static String x(double m) {
		String s = m == Math.floor(m) ? String.valueOf((long) m) : String.format(java.util.Locale.ROOT, "%.2f", m);
		if (s.contains(".")) {
			s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
		}
		return s + "×";
	}

	private static String secs(float ticks) {
		return (int) Math.ceil(ticks / 20f) + "s";
	}

	private long born(String key) {
		return born.computeIfAbsent(key, k -> now());
	}

	private static float clamp01(float t) {
		return Math.max(0, Math.min(1, t));
	}

	private static float easeOut(float t) {
		t = clamp01(t);
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	/** Overshoots a little and settles (pops). */
	private static float easeBack(float t) {
		t = clamp01(t);
		float c1 = 1.70158f;
		float c3 = c1 + 1;
		return 1 + c3 * (t - 1) * (t - 1) * (t - 1) + c1 * (t - 1) * (t - 1);
	}

	private java.util.UUID uuid(String id) {
		return uuids.computeIfAbsent(id, k -> {
			try {
				return java.util.UUID.fromString(k);
			} catch (Exception e) {
				return new java.util.UUID(0, 0);
			}
		});
	}

	private String nameOf(String id) {
		var conn = minecraft.getConnection();
		var info = conn == null ? null : conn.getPlayerInfo(uuid(id));
		return info == null ? "?" : info.getProfile().getName();
	}

	/** Someone's face (their skin's head), `size` pixels, with a ring round it. */
	private void face(GuiGraphics ctx, String id, float cx, float cy, int size, float scale, int ring) {
		if (scale <= 0.01f) {
			return;
		}
		var conn = minecraft.getConnection();
		var info = conn == null ? null : conn.getPlayerInfo(uuid(id));
		net.minecraft.client.resources.PlayerSkin skin = info != null ? info.getSkin() : net.minecraft.client.resources.DefaultPlayerSkin.get(uuid(id));
		ctx.pose().pushPose();
		ctx.pose().translate(cx, cy, 0);
		ctx.pose().scale(scale, scale, 1);
		if (ring != 0) {
			roundRect(ctx, -size / 2 - 1, -size / 2 - 1, size + 2, size + 2, 2, ring);
		}
		net.minecraft.client.gui.components.PlayerFaceRenderer.draw(ctx, skin, -size / 2, -size / 2, size);
		ctx.pose().popPose();
	}

	/** A face that pops in the first time it's drawn under `key`. */
	private void popFace(GuiGraphics ctx, String key, String id, float cx, float cy, int size, int ring) {
		face(ctx, id, cx, cy, size, easeBack((now() - born(key)) / 320f), ring);
	}

	private void sound(SoundEvent s, float pitch, float vol) {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, vol));
	}

	// ------------------------------------------------------------------ sending

	private static void act(String a, Object... kv) {
		JsonObject o = new JsonObject();
		o.addProperty("a", a);
		o.addProperty("g", ClientTable.game);
		for (int i = 0; i + 1 < kv.length; i += 2) {
			if (kv[i + 1] instanceof Number n) {
				o.addProperty((String) kv[i], n);
			} else {
				o.addProperty((String) kv[i], String.valueOf(kv[i + 1]));
			}
		}
		ClientTable.send(o);
	}

	private static void adminOp(String op, int v) {
		JsonObject o = new JsonObject();
		o.addProperty("a", "admin");
		o.addProperty("op", op);
		o.addProperty("v", v);
		ClientTable.send(o);
	}

	private static double clampBet(double b) {
		return Math.max(minBet(), Math.min(myMax(), Math.floor(b)));
	}

	/** The most you can bet (lower early in the run, more with High Roller). */
	private static double myMax() {
		return ClientTable.myMax > 0 ? ClientTable.myMax : maxBet();
	}

	/** Strange Matter, house money and chips together. */
	private static double spendable() {
		return ClientState.balance + ClientTable.free + (double) ClientTable.chips * ClientTable.chipValue;
	}

	// ------------------------------------------------------------------ widgets

	@Override
	protected void init() {
		fit();
		left = (width - W) / 2;
		top = (height - H) / 2;
		dyn.clear();
		builtFor = ClientTable.game;
		builtAdmin = admin;
		builtOn = ClientTable.on;
		ClientTable.watch(true);
		BubbleScreen.FlatButton back = addRenderableWidget(new BubbleScreen.FlatButton(left + W - 14 - 46, top + 36, 46, 14, Component.literal("Back"), this::onClose));
		back.ghost = true;
		if (ClientState.canEdit) {
			BubbleScreen.FlatButton a = addRenderableWidget(new BubbleScreen.FlatButton(left + W - 14 - 46 - 50, top + 36, 46, 14, Component.literal("Admin"), () -> {
				admin = !admin;
				rebuildWidgets();
			}));
			a.ghost = true;
			a.selected = admin;
			a.color = GOLD;
		}
		// bet chips
		String[] chips = {"½", "10", "50", "100", "500", "Max", "×2"};
		for (int i = 0; i < chips.length; i++) {
			String c = chips[i];
			BubbleScreen.FlatButton b = addRenderableWidget(new BubbleScreen.FlatButton(left + 104 + i * 32, by() + 5, 30, 16, Component.literal(c), () -> {
				switch (c) {
					case "½" -> bet = clampBet(bet / 2);
					case "×2" -> bet = clampBet(bet * 2);
					case "Max" -> bet = clampBet(Math.min(myMax(), spendable()));
					default -> bet = clampBet(Integer.parseInt(c));
				}
				sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.6f, 0.2f);
			}));
			b.ghost = true;
		}
		if (admin && ClientState.canEdit) {
			adminWidgets();
			return;
		}
		int rx = left + 336;
		int rw = W - 14 - 336;
		int r1 = by() + 5;
		int r2 = by() + 25;
		switch (ClientTable.game) {
			case "plinko" -> {
				addRenderableWidget(new BubbleScreen.Choice(rx, r1, rw, 16, RISKS, () -> risk, v -> risk = v));
				button(rx, r2, rw, GOLD, () -> true, () -> phaseOk(), () -> "Drop a ball", () -> act("drop", "bet", bet, "risk", risk));
			}
			case "roulette" -> {
				BooleanSupplier can = () -> phase() == Table.IDLE || phase() == Table.BETTING;
				button(rx, r1, rw / 2 - 1, RED, () -> true, can, () -> "Red 2×", () -> act("bet", "on", "red", "bet", bet));
				button(rx + rw / 2 + 1, r1, rw / 2 - 1, 0xFF8A93A0, () -> true, can, () -> "Black 2×", () -> act("bet", "on", "black", "bet", bet));
				button(rx, r2, rw, GREEN, () -> true, can, () -> "Green 14×", () -> act("bet", "on", "green", "bet", bet));
			}
			case "crash" -> {
				addRenderableWidget(new BubbleScreen.Choice(rx, r1, rw, 16, AUTO_NAMES, () -> auto, v -> auto = v));
				button(rx, r2, rw, GOLD, () -> true, () -> {
					JsonObject m = mine();
					int ph = phase();
					if (m == null) {
						return ph == Table.IDLE || ph == Table.BETTING;
					}
					return ph == Table.RUN && num(m, "cash") <= 0;
				}, () -> {
					JsonObject m = mine();
					int ph = phase();
					if (m == null) {
						return ph == Table.RUN || ph == Table.DONE ? "Next round..." : "Bet " + Matter.format(bet);
					}
					if (num(m, "cash") > 0) {
						return "Cashed at " + x(num(m, "cash"));
					}
					if (ph == Table.RUN) {
						return "Cash out " + Matter.format(Math.floor(num(m, "b") * crashNow()));
					}
					return ph == Table.DONE ? "Crashed" : "You're in";
				}, () -> {
					if (mine() == null) {
						act("bet", "bet", bet, "auto", AUTOS[auto]);
					} else {
						act("cash");
					}
				});
			}
			case "blackjack" -> {
				BooleanSupplier betting = () -> mine() == null || phase() == Table.IDLE || phase() == Table.BETTING || phase() == Table.DONE;
				BooleanSupplier playing = () -> !betting.getAsBoolean();
				button(rx, r1, rw, GOLD, betting, () -> mine() == null && (phase() == Table.IDLE || phase() == Table.BETTING), () -> {
					if (mine() != null && phase() != Table.DONE) {
						return "Dealt in: " + Matter.format(num(mine(), "b"));
					}
					return phase() == Table.IDLE || phase() == Table.BETTING ? "Deal me in (" + Matter.format(bet) + ")" : "Next hand...";
				}, () -> act("bet", "bet", bet));
				BooleanSupplier myTurn = () -> phase() == Table.RUN && mine() != null && !mine().get("done").getAsBoolean();
				button(rx, r1, rw / 2 - 1, 0xFF7CC4A4, playing, myTurn, () -> "Hit", () -> act("hit"));
				button(rx + rw / 2 + 1, r1, rw / 2 - 1, 0xFFE0A050, playing, myTurn, () -> "Stand", () -> act("stand"));
				button(rx, r2, rw, 0xFF9C7CF2, playing, () -> myTurn.getAsBoolean() && mine().getAsJsonArray("cards").size() == 2,
						() -> "Double (+" + Matter.format(num(mine(), "b")) + ")", () -> act("double"));
			}
			default -> {
			}
		}
	}

	private boolean phaseOk() {
		return ClientTable.on && st() != null && !st().get("switching").getAsBoolean();
	}

	private void button(int x, int y, int w, int color, BooleanSupplier shown, BooleanSupplier usable, Supplier<String> label, Runnable action) {
		BubbleScreen.FlatButton b = addRenderableWidget(new BubbleScreen.FlatButton(x, y, w, 16, Component.literal(label.get()), action));
		b.color = color;
		dyn.add(new Dyn(b, shown, usable, label));
	}

	private void adminWidgets() {
		int x = gx() + 12;
		int y = gy() + 30;
		int right = gx() + GW - 12;
		addRenderableWidget(new BubbleScreen.Toggle(right - 34, y, () -> ClientTable.on, v -> adminOp("on", v ? 1 : 0)));
		addRenderableWidget(new BubbleScreen.Choice(right - 96, y + 26, 96, 16, names(MINUTES, " min"), () -> nearest(MINUTES, st() == null ? 5 : st().get("minutes").getAsInt()),
				v -> adminOp("minutes", MINUTES[v])));
		addRenderableWidget(new BubbleScreen.Choice(right - 96, y + 50, 96, 16, names(MAX_BETS, ""), () -> nearest(MAX_BETS, maxBet()),
				v -> adminOp("maxbet", MAX_BETS[v])));
		for (int i = 0; i < Table.GAMES.length; i++) {
			int g = i;
			int bx = x + i * 74;
			BubbleScreen.FlatButton t = addRenderableWidget(new BubbleScreen.FlatButton(bx, y + 92, 70, 16, Component.literal(Table.NAMES[i]), () -> adminOp("game", g)));
			t.ghost = true;
			t.color = GOLD;
			dyn.add(new Dyn(t, () -> true, () -> true, () -> {
				t.selected = st() != null && st().getAsJsonArray("rotation").get(g).getAsBoolean();
				return Table.NAMES[g];
			}));
			BubbleScreen.FlatButton now = addRenderableWidget(new BubbleScreen.FlatButton(bx, y + 132, 70, 16, Component.literal(Table.NAMES[i]), () -> adminOp("next", g)));
			now.ghost = true;
		}
		BubbleScreen.FlatButton skip = addRenderableWidget(new BubbleScreen.FlatButton(x, y + 152, 144, 16, Component.literal("Next game now"), () -> adminOp("next", -1)));
		skip.color = GOLD;
	}

	private static String[] names(int[] v, String unit) {
		String[] out = new String[v.length];
		for (int i = 0; i < v.length; i++) {
			out[i] = Matter.format(v[i]) + unit;
		}
		return out;
	}

	private static int nearest(int[] values, int v) {
		int best = 0;
		for (int i = 1; i < values.length; i++) {
			if (Math.abs(values[i] - v) < Math.abs(values[best] - v)) {
				best = i;
			}
		}
		return best;
	}

	@Override
	public void tick() {
		if (!builtFor.equals(ClientTable.game) || builtAdmin != admin || builtOn != ClientTable.on) {
			rebuildWidgets();
		}
		int ph = phase();
		if (ph != lastPhase && (ph == Table.IDLE || ph == Table.BETTING && lastPhase != Table.IDLE)) {
			born.keySet().removeIf(k -> !k.startsWith("w:"));
			cardAnim.clear();
		}
		if (ph != lastPhase && lastPhase != -1 && st() != null) {
			switch (ClientTable.game) {
				case "crash" -> {
					if (ph == Table.DONE) {
						sound(SoundEvents.GENERIC_EXPLODE.value(), 1.4f, 0.25f);
					} else if (ph == Table.RUN) {
						sound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 1f, 0.4f);
					}
				}
				case "blackjack", "roulette" -> {
					if (ph == Table.RUN || ph == Table.DEALER) {
						sound(SoundEvents.BOOK_PAGE_TURN, 1.2f, 0.6f);
					}
				}
				default -> {
				}
			}
		}
		lastPhase = ph;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE && !admin) {
			for (Dyn d : dyn) {
				if (d.b.visible && d.b.active && d.b.color == GOLD) {
					d.b.onClick(0, 0);
					return true;
				}
			}
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public void removed() {
		ClientTable.watch(false);
		super.removed();
	}

	@Override
	public void onClose() {
		if (minecraft != null) {
			minecraft.setScreen(parent);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	protected void renderScaled(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
		for (Dyn d : dyn) {
			d.b.visible = d.shown.getAsBoolean();
			d.b.active = (admin || ClientTable.on) && d.usable.getAsBoolean();
			d.b.setMessage(Component.literal(d.label.get()));
		}
		super.renderScaled(ctx, mouseX, mouseY, delta);
	}

	@Override
	public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
		super.renderBackground(ctx, mouseX, mouseY, delta);
		ctx.fill(0, 0, width, height, 0x55000000);
		BubbleScreen.panel(ctx, left, top, W, H);
		BubbleScreen.bigText(ctx, font, "Live Table", left + 22, top + 14);
		int nx = left + 22 + Math.round(font.width("Live Table") * 1.6f) + 10;
		if (!ClientTable.name.isEmpty()) {
			roundRect(ctx, nx, top + 14, font.width(ClientTable.name) + 14, 15, 7, 0x33F2C14E);
			ctx.drawString(font, ClientTable.name, nx + 7, top + 18, GOLD, false);
			int px = nx + font.width(ClientTable.name) + 14 + 5;
			float pulse = 0.5f + 0.5f * (float) Math.sin(now() / 200.0);
			if (ClientTable.hot) {
				String t = "HOT \u00D71.5";
				int w = font.width(t) + 12;
				roundRect(ctx, px, top + 14, w, 15, 7, lerpColor(0x55FF7043, 0x99FF7043, pulse));
				ctx.drawString(font, t, px + 6, top + 18, 0xFFFFD0B8, false);
				px += w + 4;
			}
			if (ClientTable.badBeat) {
				String t = "BAD BEAT";
				int w = font.width(t) + 12;
				roundRect(ctx, px, top + 14, w, 15, 7, lerpColor(0x558E3B9E, 0x998E3B9E, pulse));
				ctx.drawString(font, t, px + 6, top + 18, 0xFFE8C8F0, false);
			}
		}
		BubbleScreen.matterAmount(ctx, font, left + W - 22, top + 18, Matter.format(ClientState.balance), 0xFFB98CFF);
		{
			List<String> extra = new ArrayList<>();
			if (ClientTable.chips > 0) {
				extra.add(ClientTable.chips + (ClientTable.chips == 1 ? " chip" : " chips"));
			}
			if (ClientTable.free > 0) {
				extra.add(Matter.format(ClientTable.free) + " house money");
			}
			if (!extra.isEmpty()) {
				String t = "+ " + String.join("  ·  ", extra);
				ctx.drawString(font, t, left + W - 22 - font.width(t), top + 30, GOLD, false);
			}
		}
		String sub;
		if (!ClientTable.on) {
			sub = "The table is closed right now.";
		} else if (st() != null && st().get("switching").getAsBoolean()) {
			sub = "Switching to " + ClientTable.next + " after this round";
		} else {
			sub = "Next: " + ClientTable.next + " in " + ClientTable.switchIn();
		}
		ctx.drawString(font, sub, left + 22, top + 39, MUTED, false);
		if (st() != null && st().has("watchers")) {
			int hx = left + 22 + font.width(sub) + 14;
			int i = 0;
			String hover = null;
			for (JsonElement e : st().getAsJsonArray("watchers")) {
				if (i >= 12) {
					break;
				}
				String id = e.getAsString();
				float x = hx + i * 11 + 4.5f;
				popFace(ctx, "w:" + id, id, x, top + 42.5f, 9, id.equals(me()) ? GOLD : 0xFF2A2F37);
				if (mouseX >= x - 5 && mouseX < x + 5 && mouseY >= top + 37 && mouseY < top + 48) {
					hover = nameOf(id);
				}
				i++;
			}
			if (hover != null) {
				ctx.renderTooltip(font, Component.literal(hover), mouseX, mouseY);
			}
		}

		roundRect(ctx, gx(), gy(), GW, GH, 6, CARD);
		roundRect(ctx, sx(), gy(), sw(), GH - 32, 6, CARD);
		drawJackpot(ctx);
		roundRect(ctx, left + 14, by(), W - 28, 44, 6, CARD);
		// bet
		ctx.drawString(font, "YOUR BET", left + 24, by() + 6, MUTED, false);
		bet = clampBet(bet);
		BubbleScreen.matterIcon(ctx, left + 24, by() + 19, 12);
		ctx.pose().pushPose();
		ctx.pose().translate(left + 40, by() + 20, 0);
		ctx.pose().scale(1.3f, 1.3f, 1);
		ctx.drawString(font, Matter.format(bet), 0, 0, bet > spendable() ? LOSE : TEXT, false);
		ctx.pose().popPose();
		String limits = "Bets " + Matter.format(minBet()) + " to " + Matter.format(myMax()) + (myMax() < maxBet() ? " (more each stage)" : "") + "   ·   space bar plays";
		ctx.drawString(font, limits, left + 104, by() + 29, 0xFF5E6672, false);
		if (!ClientTable.armed.isEmpty()) {
			String t = "Armed: " + String.join(", ", ClientTable.armed);
			ctx.drawString(font, t, left + W - 22 - font.width(t), by() + 29, GOLD, false);
		}

		if (st() == null) {
			ctx.drawString(font, ClientTable.on ? "Pulling up a chair..." : "The table is closed.", gx() + 12, gy() + 12, MUTED, false);
			return;
		}
		if (admin && ClientState.canEdit) {
			drawAdmin(ctx);
		} else {
			switch (ClientTable.game) {
				case "plinko" -> drawPlinko(ctx);
				case "roulette" -> drawRoulette(ctx);
				case "crash" -> drawCrash(ctx);
				case "blackjack" -> drawBlackjack(ctx);
				default -> {
				}
			}
		}
		drawSide(ctx);
		// popups
		long n = now();
		for (Iterator<Popup> it = popups.iterator(); it.hasNext(); ) {
			Popup p = it.next();
			float t = (n - p.at) / 1200f;
			if (t >= 1) {
				it.remove();
				continue;
			}
			int a = (int) (255 * Math.min(1, (1 - t) * 2));
			ctx.drawString(font, p.text, Math.round(p.x - font.width(p.text) / 2f), Math.round(p.y - t * 16), (a << 24) | (p.color & 0xFFFFFF), true);
		}
		if (!ClientTable.said.isEmpty() && n - ClientTable.saidAt < 2500) {
			int w = font.width(ClientTable.said) + 16;
			roundRect(ctx, gx() + (GW - w) / 2, gy() + GH - 22, w, 16, 6, 0xEE3A2224);
			ctx.drawString(font, ClientTable.said, gx() + (GW - w) / 2 + 8, gy() + GH - 18, LOSE, false);
		}
	}

	/** The line at the top of the game area: what's happening and a bar for the countdown. */
	private void phaseLine(GuiGraphics ctx, String text, int color, float fraction) {
		ctx.drawString(font, text, gx() + 10, gy() + 8, color, false);
		if (fraction >= 0) {
			int w = 90;
			int bx = gx() + GW - 10 - w;
			roundRect(ctx, bx, gy() + 10, w, 4, 2, 0xFF2A2F37);
			roundRect(ctx, bx, gy() + 10, Math.max(4, Math.round(w * fraction)), 4, 2, color);
		}
	}

	private float countdown() {
		float len = st().get("phaseLen").getAsFloat();
		return len <= 0 ? 0 : phaseLeft() / len;
	}

	private void drawAdmin(GuiGraphics ctx) {
		int x = gx() + 12;
		int y = gy() + 30;
		ctx.drawString(font, "Table admin (applies straight away)", gx() + 10, gy() + 8, GOLD, false);
		ctx.drawString(font, "Table open", x, y + 5, TEXT, false);
		ctx.drawString(font, "Switch games every", x, y + 30, TEXT, false);
		ctx.drawString(font, "Biggest bet", x, y + 54, TEXT, false);
		ctx.drawString(font, "In the rotation (click to add or take out)", x, y + 80, MUTED, false);
		ctx.drawString(font, "Switch to now (a round in play finishes first)", x, y + 120, MUTED, false);
	}

	private int sideBottom() {
		return gy() + GH - 32;
	}

	/** The jackpot card under the side panel: what's in the pot, flashing gold when someone wins it. */
	private void drawJackpot(GuiGraphics ctx) {
		int x = sx();
		int y = gy() + GH - 28;
		long n = now();
		float flash = Math.max(0, 1 - (n - ClientTable.jackpotAt) / 2500f);
		float pulse = 0.5f + 0.5f * (float) Math.sin(n / 300.0);
		int bg = lerpColor(0xFF2C2719, 0xFF5A4720, Math.max(flash, pulse * 0.25f));
		roundRect(ctx, x, y, sw(), 28, 6, bg);
		roundRect(ctx, x, y + 6, 3, 16, 1, GOLD);
		ctx.drawString(font, "JACKPOT", x + 9, y + 4, lerpColor(0xFFC9A040, 0xFFFFFFFF, flash), false);
		String pot = Matter.format(ClientTable.jackpot);
		BubbleScreen.matterIcon(ctx, x + 9, y + 14, 9);
		ctx.drawString(font, pot, x + 21, y + 15, GOLD, false);
	}

	private void drawSide(GuiGraphics ctx) {
		int x = sx() + 8;
		int y = gy() + 8;
		int w = sw() - 16;
		switch (ClientTable.game) {
			case "plinko" -> {
				ctx.drawString(font, "Recent drops", x, y, MUTED, false);
				y += 14;
				for (JsonElement e : st().getAsJsonArray("feed")) {
					JsonObject f = e.getAsJsonObject();
					double m = f.get("m").getAsDouble();
					if (f.has("id")) {
						face(ctx, f.get("id").getAsString(), x + 4, y + 3.5f, 8, 1, 0);
					}
					ctx.drawString(font, font.plainSubstrByWidth(f.get("n").getAsString(), w - 46), x + 11, y, TEXT, false);
					String xs = x(m);
					ctx.drawString(font, xs, x + w - font.width(xs), y, m >= 1 ? WIN : LOSE, false);
					y += 11;
					if (y > sideBottom() - 12) {
						break;
					}
				}
			}
			case "roulette" -> {
				ctx.drawString(font, "Last spins", x, y, MUTED, false);
				y += 14;
				int i = 0;
				for (JsonElement e : st().getAsJsonArray("history")) {
					int n = e.getAsInt();
					int cx = x + (i % 5) * 18;
					int cy = y + (i / 5) * 18;
					roundRect(ctx, cx, cy, 16, 16, 4, colorOf(n));
					String s = String.valueOf(n);
					ctx.drawString(font, s, cx + 8 - font.width(s) / 2, cy + 4, TEXT, false);
					i++;
				}
				y += 44;
				ctx.drawString(font, "Red 1-7 pays 2×", x, y, RED, false);
				ctx.drawString(font, "Black 8-14 pays 2×", x, y + 11, 0xFFAEB6C2, false);
				ctx.drawString(font, "Green 0 pays 14×", x, y + 22, GREEN, false);
			}
			case "crash" -> {
				ctx.drawString(font, "This round", x, y, MUTED, false);
				y += 14;
				boolean crashed = phase() == Table.DONE;
				for (JsonObject b : bets()) {
					double cash = num(b, "cash");
					boolean me = b.get("id").getAsString().equals(me());
					popFace(ctx, "l:" + b.get("id").getAsString(), b.get("id").getAsString(), x + 4, y + 3.5f, 8, 0);
					ctx.drawString(font, font.plainSubstrByWidth(b.get("n").getAsString(), w - 52), x + 11, y, me ? GOLD : TEXT, false);
					String r = cash > 0 ? x(cash) : crashed ? "lost" : Matter.format(num(b, "b"));
					ctx.drawString(font, r, x + w - font.width(r), y, cash > 0 ? WIN : crashed ? LOSE : MUTED, false);
					y += 11;
					if (y > sideBottom() - 56) {
						break;
					}
				}
				int hy = sideBottom() - 42;
				ctx.drawString(font, "Last crashes", x, hy, MUTED, false);
				int i = 0;
				for (JsonElement e : st().getAsJsonArray("history")) {
					double c = e.getAsDouble();
					String s = x(c);
					int cx = x + (i % 2) * (w / 2);
					int cy = hy + 12 + (i / 2) * 10;
					if (cy > sideBottom() - 10) {
						break;
					}
					ctx.drawString(font, s, cx, cy, c >= 2 ? WIN : c >= 1.2 ? 0xFFE0C060 : LOSE, false);
					i++;
				}
			}
			case "blackjack" -> {
				ctx.drawString(font, "House rules", x, y, MUTED, false);
				String[] rules = {"Dealer stands on 17", "Blackjack pays 3:2", "Win pays 2×", "Double on 2 cards", "Everyone plays at once"};
				for (int i = 0; i < rules.length; i++) {
					ctx.drawString(font, font.plainSubstrByWidth(rules[i], w), x, y + 14 + i * 11, TEXT, false);
				}
				int hy = y + 14 + rules.length * 11 + 8;
				ctx.drawString(font, "Dealer's last hands", x, hy, MUTED, false);
				int i = 0;
				for (JsonElement e : st().getAsJsonArray("history")) {
					int t = (int) e.getAsDouble();
					String s = t == 0 ? "bust" : String.valueOf(t);
					ctx.drawString(font, s, x + (i % 4) * (w / 4), hy + 12 + (i / 4) * 10, t == 0 ? WIN : TEXT, false);
					i++;
				}
			}
			default -> {
			}
		}
	}

	// ------------------------------------------------------------------ plinko

	private void drawPlinko(GuiGraphics ctx) {
		phaseLine(ctx, phaseOk() ? "Drop as many balls as you like (up to 6 at once)" : "Switching games...", MUTED, -1);
		int cx = gx() + GW / 2;
		int sp = 18;
		int rowH = 11;
		int y0 = gy() + 26;
		for (int r = 0; r < Table.PLINKO_ROWS; r++) {
			for (int j = 0; j < r + 3; j++) {
				int px = Math.round(cx + (j - (r + 2) / 2f) * sp);
				roundRect(ctx, px - 1, y0 + r * rowH - 1, 3, 3, 1, 0xFFB8C0CC);
			}
		}
		int slotY = y0 + Table.PLINKO_ROWS * rowH + 2;
		long n = now();
		double[] m = Table.PLINKO[risk];
		for (int s = 0; s <= Table.PLINKO_ROWS; s++) {
			int x = cx + (s - 6) * sp - sp / 2 + 1;
			float d = Math.abs(s - 6) / 6f;
			int color = lerpColor(GOLD, RED, d);
			float flash = Math.max(0, 1 - (n - slotFlash[s]) / 400f);
			int lift = Math.round(flash * 2);
			roundRect(ctx, x, slotY + lift, sp - 2, 14, 3, lerpColor(color, 0xFFFFFFFF, flash * 0.6f));
			String label = x(m[s]).replace("×", "");
			ctx.pose().pushPose();
			ctx.pose().translate(x + (sp - 2) / 2f, slotY + lift + 5, 0);
			ctx.pose().scale(0.62f, 0.62f, 1);
			ctx.drawString(font, label, -font.width(label) / 2, 0, 0xFF1D1410, false);
			ctx.pose().popPose();
		}
		for (int s : new int[] {0, Table.PLINKO_ROWS}) {
			int x = cx + (s - 6) * sp;
			ctx.pose().pushPose();
			ctx.pose().translate(x, slotY + 17, 0);
			ctx.pose().scale(0.6f, 0.6f, 1);
			ctx.drawString(font, "JACKPOT", -font.width("JACKPOT") / 2, 0, GOLD, false);
			ctx.pose().popPose();
		}
		String me = me();
		int total = Table.PLINKO_ROWS * Table.PLINKO_ROW_TICKS + 4;
		for (Iterator<ClientTable.Ball> it = ClientTable.balls.iterator(); it.hasNext(); ) {
			ClientTable.Ball b = it.next();
			float t = (n - b.at) / 50f;
			if (t > total + 14) {
				it.remove();
				continue;
			}
			float bx;
			float bY;
			if (t < 4) { // falling onto the first peg
				float f = t / 4f;
				bx = cx;
				bY = (y0 - 18) + 15 * f * f;
			} else {
				float k = (t - 4) / Table.PLINKO_ROW_TICKS;
				int seg = (int) Math.floor(k);
				float f = k - seg;
				if (seg >= Table.PLINKO_ROWS) {
					seg = Table.PLINKO_ROWS;
					f = 0;
				}
				float[] a = waypoint(b.path, seg, cx, sp, y0, rowH, slotY);
				float[] c = waypoint(b.path, Math.min(Table.PLINKO_ROWS, seg + 1), cx, sp, y0, rowH, slotY);
				bx = a[0] + (c[0] - a[0]) * f;
				bY = a[1] + (c[1] - a[1]) * f * f - (float) Math.sin(Math.PI * f) * 3;
			}
			if (!b.landed && t >= total - 4) {
				b.landed = true;
				int s = b.slot();
				slotFlash[s] = n;
				boolean mineBall = b.id.equals(me);
				int x = cx + (s - 6) * sp;
				popups.add(new Popup(x, slotY - 10, mineBall ? (b.mult >= 1 ? "+" : "") + Matter.format(Math.floor(b.bet * b.mult)) : x(b.mult),
						b.mult >= 1 ? WIN : LOSE, n));
				if (mineBall) {
					sound(b.mult >= 1 ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_HAT.value(), b.mult >= 3 ? 1.6f : 1.1f, 0.35f);
				}
			}
			int ring = b.id.equals(me) ? GOLD : 0xFF000000 | (b.name.hashCode() & 0x7F7F7F) | 0x404040;
			face(ctx, b.id, bx, bY - 1, 8, 1, ring);
		}
	}

	/** Where a ball is when it hits the peg row `k` (k = 12: in its slot). */
	private static float[] waypoint(String path, int k, int cx, int sp, int y0, int rowH, int slotY) {
		int right = 0;
		for (int i = 0; i < k; i++) {
			right += path.charAt(i) == 'R' ? 1 : 0;
		}
		float x = cx + (right - k / 2f) * sp;
		float y = k >= Table.PLINKO_ROWS ? slotY + 4 : y0 + k * rowH - 3;
		return new float[] {x, y};
	}

	// ------------------------------------------------------------------ roulette

	private static int colorOf(int n) {
		return switch (Table.rouletteColor(n)) {
			case 0 -> GREEN;
			case 1 -> RED;
			default -> BLACK;
		};
	}

	private void drawRoulette(GuiGraphics ctx) {
		int ph = phase();
		int result = st().has("result") ? st().get("result").getAsInt() : -1;
		switch (ph) {
			case Table.IDLE -> phaseLine(ctx, "Bet on a colour to start the spin", MUTED, -1);
			case Table.BETTING -> phaseLine(ctx, "Spinning in " + secs(phaseLeft()) + " (bets still open)", GOLD, countdown());
			case Table.RUN -> phaseLine(ctx, "Spinning...", TEXT, -1);
			default -> phaseLine(ctx, result >= 0 ? "Landed on " + result + " (" + new String[] {"green", "red", "black"}[Table.rouletteColor(result)] + ")"
					: "", result >= 0 ? colorOf(result) == BLACK ? TEXT : colorOf(result) : TEXT, -1);
		}
		long n = now();
		// the strip
		if ((ph == Table.RUN || ph == Table.DONE) && result >= 0) {
			if (spinStart < 0) {
				spinFrom = stripPos;
				int idx = 0;
				for (int i = 0; i < Table.ROULETTE_ORDER.length; i++) {
					if (Table.ROULETTE_ORDER[i] == result) {
						idx = i;
					}
				}
				float jitter = (float) (Math.random() - 0.5) * 0.7f;
				spinTo = (float) Math.floor(spinFrom / 15f) * 15 + 15 * 5 + idx + jitter;
				spinStart = ph == Table.RUN ? ClientTable.stateAt - (long) (st().get("phaseAge").getAsFloat() * 50) : n - Table.ROULETTE_SPIN * 50L;
			}
			float t = Math.min(1, Math.max(0, (n - spinStart) / (Table.ROULETTE_SPIN * 50f - 600f)));
			float e = 1 - (float) Math.pow(1 - t, 4);
			stripPos = spinFrom + (spinTo - spinFrom) * e;
		} else {
			spinStart = -1;
		}
		int tile = 30;
		int sy = gy() + 26;
		int sh = 34;
		int cx = gx() + GW / 2;
		int tileNow = Math.round(stripPos);
		if (tileNow != lastTile && ph == Table.RUN) {
			sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.9f, 0.08f);
		}
		lastTile = tileNow;
		ctx.enableScissor(Math.round((gx() + 6) * uiScale), Math.round(sy * uiScale), Math.round((gx() + GW - 6) * uiScale), Math.round((sy + sh) * uiScale));
		int first = (int) Math.floor(stripPos - GW / 2f / tile) - 1;
		int last = (int) Math.ceil(stripPos + GW / 2f / tile) + 1;
		for (int i = first; i <= last; i++) {
			int num = Table.ROULETTE_ORDER[Math.floorMod(i, 15)];
			int x = Math.round(cx + (i - stripPos) * tile - tile / 2f);
			boolean won = ph == Table.DONE && num == result;
			roundRect(ctx, x + 1, sy, tile - 2, sh, 4, won ? lerpColor(colorOf(num), 0xFFFFFFFF, 0.25f) : colorOf(num));
			String s = String.valueOf(num);
			ctx.drawString(font, s, x + tile / 2 - font.width(s) / 2, sy + sh / 2 - 4, TEXT, false);
		}
		ctx.disableScissor();
		ctx.fill(cx - 1, sy - 4, cx + 1, sy + sh + 4, GOLD);
		// who bet on what
		String[] colors = {"red", "green", "black"};
		String[] heads = {"RED  2×", "GREEN  14×", "BLACK  2×"};
		int[] cols = {RED, GREEN, 0xFF8A93A0};
		int colW = (GW - 20 - 8) / 3;
		int ty = sy + sh + 12;
		String me = me();
		for (int c = 0; c < 3; c++) {
			int x = gx() + 10 + c * (colW + 4);
			double sum = 0;
			List<JsonObject> on = new ArrayList<>();
			for (JsonObject b : bets()) {
				if (b.get("on").getAsString().equals(colors[c])) {
					on.add(b);
					sum += num(b, "b");
				}
			}
			boolean lost = ph == Table.DONE && result >= 0 && Table.rouletteColor(result) != List.of(1, 0, 2).get(c);
			roundRect(ctx, x, ty, colW, 16, 4, lost ? 0xFF2A2F37 : (cols[c] & 0x00FFFFFF) | 0x55000000);
			ctx.drawString(font, heads[c], x + 6, ty + 4, lost ? MUTED : cols[c], false);
			if (sum != lastTotals[c]) {
				if (sum > lastTotals[c]) {
					totalBump[c] = n;
				}
				lastTotals[c] = sum;
			}
			String total = Matter.format(sum);
			float bump = 1 + 0.3f * (1 - clamp01((n - totalBump[c]) / 300f));
			ctx.pose().pushPose();
			ctx.pose().translate(x + colW - 6 - font.width(total) * bump, ty + 4 - (bump - 1) * 4, 0);
			ctx.pose().scale(bump, bump, 1);
			ctx.drawString(font, total, 0, 0, lost ? MUTED : TEXT, false);
			ctx.pose().popPose();
			int ly = ty + 20;
			for (int i = 0; i < on.size(); i++) {
				JsonObject b = on.get(i);
				if (ly > gy() + GH - 12) {
					ctx.drawString(font, "+" + (on.size() - i) + " more", x + 2, ly, MUTED, false);
					break;
				}
				boolean mine = b.get("id").getAsString().equals(me);
				String key = "r:" + b.get("id").getAsString() + ":" + colors[c];
				int slide = Math.round((1 - easeOut((n - born(key)) / 260f)) * -14);
				double paid = num(b, "paid");
				if (paid > 0) {
					float glow = 0.5f + 0.5f * (float) Math.sin(n / 180.0);
					roundRect(ctx, x, ly - 2, colW, 12, 3, lerpColor(0x2236C27A, 0x5536C27A, glow));
				}
				popFace(ctx, key, b.get("id").getAsString(), x + 6 + slide, ly + 3.5f, 8, mine ? GOLD : 0);
				ctx.drawString(font, font.plainSubstrByWidth(b.get("n").getAsString(), colW - 56), x + 13 + slide, ly, lost ? MUTED : mine ? GOLD : TEXT, false);
				String amt = paid > 0 ? "+" + Matter.format(paid) : Matter.format(num(b, "b"));
				ctx.drawString(font, amt, x + colW - 2 - font.width(amt), ly, paid > 0 ? WIN : lost ? LOSE : MUTED, false);
				ly += 12;
			}
		}
	}

	// ------------------------------------------------------------------ crash

	private static double crashNow() {
		if (st() == null) {
			return 1;
		}
		return phase() == Table.RUN ? Table.crashMult(Math.round(age())) : phase() == Table.DONE ? st().get("crash").getAsDouble() : 1;
	}

	private void drawCrash(GuiGraphics ctx) {
		int ph = phase();
		switch (ph) {
			case Table.IDLE -> phaseLine(ctx, "Bet to start the next round", MUTED, -1);
			case Table.BETTING -> phaseLine(ctx, "Taking off in " + secs(phaseLeft()) + " (bets still open)", GOLD, countdown());
			case Table.RUN -> phaseLine(ctx, "Cash out before it crashes!", TEXT, -1);
			default -> phaseLine(ctx, "Crashed", LOSE, -1);
		}
		int x0 = gx() + 30;
		int y0 = gy() + 26;
		int w = GW - 40;
		int h = GH - 40;
		int bottom = y0 + h;
		double m;
		float t;
		if (ph == Table.RUN) {
			t = age();
			m = Table.crashMult(Math.round(t));
		} else if (ph == Table.DONE) {
			m = st().get("crash").getAsDouble();
			t = (float) (Math.log(m) / Table.CRASH_K);
		} else {
			m = 1;
			t = 0;
		}
		float xMax = Math.max(200, t * 1.15f);
		double yMax = Math.max(2, m * 1.15);
		// grid
		for (double g : new double[] {1, 1.5, 2, 3, 5, 10, 20, 50, 100}) {
			if (g > yMax) {
				break;
			}
			int gy = (int) Math.round(bottom - (g - 1) / (yMax - 1) * h);
			ctx.fill(x0, gy, x0 + w, gy + 1, 0x18FFFFFF);
			ctx.drawString(font, x(g), x0 - 4 - font.width(x(g)), gy - 4, 0xFF5E6672, false);
		}
		if (yMax >= Table.CRASH_JACKPOT) {
			int jy = (int) Math.round(bottom - (Table.CRASH_JACKPOT - 1) / (yMax - 1) * h);
			for (int dx = 0; dx < w; dx += 6) {
				ctx.fill(x0 + dx, jy, x0 + Math.min(w, dx + 3), jy + 1, 0xCCF2C14E);
			}
			ctx.drawString(font, "JACKPOT", x0 + w - font.width("JACKPOT"), jy - 9, GOLD, false);
		}
		boolean crashed = ph == Table.DONE;
		int lineColor = crashed ? LOSE : WIN;
		if (ph == Table.RUN || ph == Table.DONE) {
			for (int px = 0; px <= w; px++) {
				float tick = px / (float) w * xMax;
				if (tick > t) {
					break;
				}
				double mm = Math.exp(Table.CRASH_K * tick);
				int py = (int) Math.round(bottom - (mm - 1) / (yMax - 1) * h);
				ctx.fill(x0 + px, py - 1, x0 + px + 1, bottom, (lineColor & 0x00FFFFFF) | 0x22000000);
				ctx.fill(x0 + px, py - 1, x0 + px + 2, py + 1, lineColor);
			}
		}
		// faces: still in = riding the tip; cashed out = popped off where they left; crashed = falling
		if (ph == Table.RUN || ph == Table.DONE) {
			float tipX = x0 + Math.min(1, t / xMax) * w;
			float tipY = (float) (bottom - (m - 1) / (yMax - 1) * h);
			long nowMs = now();
			ctx.enableScissor(Math.round(gx() * uiScale), Math.round(gy() * uiScale), Math.round((gx() + GW) * uiScale), Math.round((gy() + GH) * uiScale));
			int rider = 0;
			for (JsonObject b : bets()) {
				String id = b.get("id").getAsString();
				double c = num(b, "cash");
				if (c > 0) {
					float cx = (float) (x0 + Math.min(1, Math.log(c) / Table.CRASH_K / xMax) * w);
					float cy = (float) (bottom - (c - 1) / (yMax - 1) * h);
					float pt = (nowMs - born("c:" + id)) / 600f;
					float rise = easeOut(pt) * 12;
					face(ctx, id, cx, cy - 6 - rise, 9, easeBack(pt), WIN);
					ctx.pose().pushPose();
					ctx.pose().translate(cx + 7, cy - 9 - rise, 0);
					ctx.pose().scale(0.7f, 0.7f, 1);
					ctx.drawString(font, x(c), 0, 0, WIN, true);
					ctx.pose().popPose();
				} else {
					float rx = Math.max(x0 + 6, tipX - 8 - rider * 11);
					float ry = tipY - 10;
					if (crashed) {
						float fall = age() / 20f;
						ry += fall * fall * 160 + fall * 20;
						rx -= fall * 30 * (rider % 2 == 0 ? 1 : -0.5f);
					} else {
						ry += (float) Math.sin(nowMs / 140.0 + rider) * 1.2f;
					}
					face(ctx, id, rx, ry, 9, 1, crashed ? LOSE : id.equals(me()) ? GOLD : 0xFF2A2F37);
					rider++;
				}
			}
			ctx.disableScissor();
		}
		// my cash-out line
		JsonObject mine = mine();
		if (mine != null && num(mine, "cash") > 0) {
			double c = num(mine, "cash");
			int cy = (int) Math.round(bottom - (c - 1) / (yMax - 1) * h);
			ctx.fill(x0, cy, x0 + w, cy + 1, 0x88F2C14E);
		}
		String big = ph == Table.BETTING ? secs(phaseLeft()) : x(Math.floor(m * 100) / 100);
		int color = crashed ? LOSE : ph == Table.RUN ? TEXT : MUTED;
		ctx.pose().pushPose();
		ctx.pose().translate(gx() + GW / 2f, gy() + 70, 0);
		ctx.pose().scale(3f, 3f, 1);
		ctx.drawString(font, big, -font.width(big) / 2, 0, color, true);
		ctx.pose().popPose();
		if (mine != null) {
			double c = num(mine, "cash");
			String s = c > 0 ? "You cashed out at " + x(c) + ": +" + Matter.format(num(mine, "paid"))
					: crashed ? "You lost " + Matter.format(num(mine, "b"))
					: num(mine, "auto") > 0 ? "In for " + Matter.format(num(mine, "b")) + ", auto at " + x(num(mine, "auto")) : "In for " + Matter.format(num(mine, "b"));
			ctx.drawString(font, s, gx() + GW / 2 - font.width(s) / 2, gy() + 104, c > 0 ? WIN : crashed ? LOSE : GOLD, false);
		}
	}

	// ------------------------------------------------------------------ blackjack

	private void drawBlackjack(GuiGraphics ctx) {
		int ph = phase();
		JsonObject mine = mine();
		switch (ph) {
			case Table.IDLE -> phaseLine(ctx, "Deal yourself in to start a hand", MUTED, -1);
			case Table.BETTING -> phaseLine(ctx, "Dealing in " + secs(phaseLeft()) + " (others can still join)", GOLD, countdown());
			case Table.RUN -> phaseLine(ctx, mine != null && !mine.get("done").getAsBoolean() ? "Your move: hit, stand or double (" + secs(phaseLeft()) + ")"
					: "Waiting for the others (" + secs(phaseLeft()) + ")", TEXT, countdown());
			case Table.DEALER -> phaseLine(ctx, "Dealer's turn", TEXT, -1);
			default -> phaseLine(ctx, "Hand over", MUTED, -1);
		}
		// dealer
		JsonArray d = st().has("dealer") ? st().getAsJsonArray("dealer") : new JsonArray();
		int shown = d.size();
		if (ph == Table.DEALER) {
			shown = Math.min(d.size(), 2 + (int) (age() / Table.DEALER_CARD_TICKS));
		}
		int cw = 20;
		int step = 14;
		int dx = gx() + GW / 2 - (Math.max(1, shown) * step + (cw - step)) / 2;
		int dy = gy() + 24;
		dealtThisFrame = 0;
		// the shoe, top right
		roundRect(ctx, gx() + GW - 34, gy() + 22, 22, 30, 3, 0x66000000);
		card(ctx, gx() + GW - 33, gy() + 22, 0);
		List<Integer> visible = new ArrayList<>();
		for (int i = 0; i < shown; i++) {
			int c = d.get(i).getAsInt();
			animCard(ctx, "d:" + i, c, dx + i * step, dy);
			if (c > 0) {
				visible.add(c);
			}
		}
		if (shown > 0) {
			String label = "Dealer" + (visible.size() > 0 ? ": " + Table.total(visible) : "");
			ctx.drawString(font, label, gx() + GW / 2 - font.width(label) / 2, dy + 32, MUTED, false);
		}
		// seats
		List<JsonObject> hands = bets();
		if (hands.isEmpty()) {
			String s = "Empty table. Pick a bet and deal yourself in.";
			ctx.drawString(font, s, gx() + GW / 2 - font.width(s) / 2, gy() + 120, MUTED, false);
			return;
		}
		int seats = hands.size();
		int seatW = Math.min(100, (GW - 12) / seats);
		int sx0 = gx() + GW / 2 - seatW * seats / 2;
		int sy = gy() + 82;
		String me = me();
		for (int i = 0; i < seats; i++) {
			JsonObject b = hands.get(i);
			int x = sx0 + i * seatW;
			boolean isMe = b.get("id").getAsString().equals(me);
			if (isMe) {
				roundRect(ctx, x + 2, sy - 4, seatW - 4, GH - (sy - gy()) - 2, 5, 0xFF222A26);
			}
			String res0 = b.get("res").getAsString();
			if (!res0.isEmpty() && num(b, "paid") > num(b, "b")) {
				float glow = 0.5f + 0.5f * (float) Math.sin(now() / 180.0);
				roundRect(ctx, x + 2, sy - 4, seatW - 4, GH - (sy - gy()) - 2, 5, lerpColor(0x2236C27A, 0x6636C27A, glow));
			}
			String nm = font.plainSubstrByWidth(b.get("n").getAsString(), seatW - 20);
			int nw = font.width(nm) + 12;
			popFace(ctx, "s:" + b.get("id").getAsString(), b.get("id").getAsString(), x + seatW / 2 - nw / 2 + 4.5f, sy + 3.5f, 9, isMe ? GOLD : 0);
			ctx.drawString(font, nm, x + seatW / 2 - nw / 2 + 12, sy, isMe ? GOLD : TEXT, false);
			JsonArray cards = b.getAsJsonArray("cards");
			int n = cards.size();
			int cs = Math.min(step, n <= 1 ? step : (seatW - 10 - cw) / (n - 1));
			int cx = x + seatW / 2 - ((n - 1) * cs + cw) / 2;
			for (int k = 0; k < n; k++) {
				animCard(ctx, "h:" + b.get("id").getAsString() + ":" + k, cards.get(k).getAsInt(), cx + k * cs, sy + 12);
			}
			int total = b.get("total").getAsInt();
			String res = b.get("res").getAsString();
			String line = n == 0 ? Matter.format(num(b, "b")) : total > 21 ? "Bust (" + total + ")" : String.valueOf(total);
			int lc = total > 21 ? LOSE : MUTED;
			if (!res.isEmpty()) {
				line = res;
				lc = num(b, "paid") > num(b, "b") ? WIN : num(b, "paid") > 0 ? TEXT : LOSE;
			} else if (n > 0 && b.get("done").getAsBoolean() && total <= 21 && ph == Table.RUN) {
				line = total + (b.get("dbl").getAsBoolean() ? " (doubled)" : " stood");
			}
			ctx.drawString(font, font.plainSubstrByWidth(line, seatW - 6), x + seatW / 2 - Math.min(seatW - 6, font.width(line)) / 2, sy + 46, lc, false);
			String amt = num(b, "paid") > 0 ? "+" + Matter.format(num(b, "paid")) : Matter.format(num(b, "b"));
			ctx.drawString(font, amt, x + seatW / 2 - font.width(amt) / 2, sy + 58, num(b, "paid") > 0 ? WIN : MUTED, false);
		}
	}

	/** A card that slides out of the shoe face down, then turns over (and turns over again if its value changes: the hole card). */
	private void animCard(GuiGraphics ctx, String key, int value, int tx, int ty) {
		long n = now();
		long[] c = cardAnim.get(key);
		if (c == null) {
			long start = n + dealtThisFrame++ * 110L;
			c = new long[] {start, start + 230, value};
			cardAnim.put(key, c);
		} else if (c[2] != value) {
			c[1] = n;
			c[2] = value;
		}
		float t = (n - c[0]) / 230f;
		if (t < 0) {
			return;
		}
		float e = easeOut(t);
		float sx0 = gx() + GW - 33;
		float sy0 = gy() + 22;
		float x = sx0 + (tx - sx0) * e;
		float y = sy0 + (ty - sy0) * e - (float) Math.sin(Math.PI * clamp01(t)) * 6;
		float ft = (n - c[1]) / 170f;
		int shown = value;
		float scaleX = 1;
		if (ft < 0) {
			shown = 0;
		} else if (ft < 1) {
			scaleX = Math.max(0.05f, Math.abs(1 - 2 * ft));
			if (ft < 0.5f) {
				shown = 0;
			}
		}
		ctx.pose().pushPose();
		ctx.pose().translate(x + 10, y + 14, 0);
		ctx.pose().scale(scaleX, 1, 1);
		ctx.pose().translate(-10, -14, 0);
		card(ctx, 0, 0, shown);
		ctx.pose().popPose();
	}

	/** A playing card (0 = face down). */
	private void card(GuiGraphics ctx, int x, int y, int c) {
		roundRect(ctx, x - 1, y - 1, 22, 30, 3, 0x66000000);
		if (c <= 0) {
			roundRect(ctx, x, y, 20, 28, 3, 0xFF3B4F8C);
			roundRect(ctx, x + 3, y + 3, 14, 22, 2, 0xFF2D3D6E);
			return;
		}
		roundRect(ctx, x, y, 20, 28, 3, 0xFFF4F1EA);
		int suit = c % 4;
		int rank = c / 4;
		int color = suit == 1 || suit == 2 ? 0xFFC8342B : 0xFF1E2228;
		ctx.drawString(font, RANKS[rank], x + 2, y + 2, color, false);
		ctx.drawString(font, SUITS[suit], x + 10 - font.width(SUITS[suit]) / 2 + 2, y + 15, color, false);
	}
}
