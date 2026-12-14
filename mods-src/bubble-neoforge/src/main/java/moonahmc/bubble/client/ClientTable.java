package moonahmc.bubble.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import moonahmc.bubble.Table;
import moonahmc.bubble.client.net.ClientPlayNetworking;
import net.minecraft.Util;

import java.util.ArrayList;
import java.util.List;

/** What the client knows about the live table (server Table): which game is up, and when at the table, its whole state. */
final class ClientTable {
	static boolean on;
	static String game = "";
	static String name = "";
	static String next = "";
	/** When the table switches games (Util.getMillis()). */
	static long switchAt;
	/** The full state, only while the table screen is open (null before the first one). */
	static JsonObject state;
	static long stateAt;
	static final List<Ball> balls = new ArrayList<>();
	static double jackpot;
	static boolean hot;
	static boolean badBeat;
	/** When someone last won the jackpot (the table's jackpot card flashes). */
	static long jackpotAt;
	/** Your wallet at the table (only while it's open): chips, what one's worth, house money, your biggest bet, what's armed. */
	static int chips;
	static int chipValue = 25;
	static double free;
	static double myMax;
	static final List<String> armed = new ArrayList<>();
	/** Admin > Casino: the settings list (ops only). */
	static JsonObject casino;
	static String said = "";
	static long saidAt;

	/** A Plinko ball someone dropped; it falls on the client from `at`. */
	static final class Ball {
		final String id;
		final String name;
		final String path;
		final int risk;
		final double bet;
		final double mult;
		final long at;
		boolean landed;

		Ball(JsonObject o, long at) {
			id = o.get("id").getAsString();
			name = o.get("n").getAsString();
			path = o.get("path").getAsString();
			risk = o.get("risk").getAsInt();
			bet = o.get("bet").getAsDouble();
			mult = o.get("m").getAsDouble();
			this.at = at;
		}

		int slot() {
			int r = 0;
			for (int i = 0; i < path.length(); i++) {
				r += path.charAt(i) == 'R' ? 1 : 0;
			}
			return r;
		}
	}

	private ClientTable() {
	}

	static void receive(String json) {
		JsonObject o;
		try {
			o = JsonParser.parseString(json).getAsJsonObject();
		} catch (Exception e) {
			return;
		}
		long now = Util.getMillis();
		switch (o.get("t").getAsString()) {
			case "info" -> apply(o, now);
			case "state" -> {
				apply(o, now);
				state = o;
				stateAt = now;
			}
			case "ball" -> balls.add(new Ball(o, now));
			case "jackpot" -> jackpotAt = now;
			case "wallet" -> {
				chips = o.get("chips").getAsInt();
				chipValue = o.get("cv").getAsInt();
				moonahmc.bubble.Casino.shownChipValue = chipValue;
				free = o.get("free").getAsDouble();
				myMax = o.get("max").getAsDouble();
				armed.clear();
				o.getAsJsonArray("armed").forEach(e -> armed.add(e.getAsString()));
			}
			case "scratch" -> net.minecraft.client.Minecraft.getInstance().setScreen(new ScratchScreen(o));
			case "open" -> {
				var mc = net.minecraft.client.Minecraft.getInstance();
				if (mc.screen == null && mc.player != null) {
					mc.setScreen(new TableScreen(null));
				}
			}
			case "casino" -> {
				casino = o;
				if (net.minecraft.client.Minecraft.getInstance().screen instanceof CasinoAdminScreen s) {
					s.refresh();
				}
			}
			case "say" -> {
				said = o.get("m").getAsString();
				saidAt = now;
			}
			default -> {
			}
		}
	}

	private static void apply(JsonObject o, long now) {
		String g = o.get("game").getAsString();
		if (!g.equals(game)) {
			balls.clear();
			state = null;
		}
		on = o.get("on").getAsBoolean();
		game = g;
		name = o.get("name").getAsString();
		next = o.get("next").getAsString();
		switchAt = now + o.get("rotateIn").getAsLong() * 50;
		jackpot = o.has("jackpot") ? o.get("jackpot").getAsDouble() : jackpot;
		hot = o.has("hot") && o.get("hot").getAsBoolean();
		badBeat = o.has("badBeat") && o.get("badBeat").getAsBoolean();
		if (o.has("cv")) {
			chipValue = o.get("cv").getAsInt();
			moonahmc.bubble.Casino.shownChipValue = chipValue;
		}
	}

	/** "3:12" until the switch. */
	static String switchIn() {
		long s = Math.max(0, (switchAt - Util.getMillis() + 999) / 1000);
		return s / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", s % 60);
	}

	static void send(JsonObject o) {
		ClientPlayNetworking.send(new Table.Act(o.toString()));
	}

	static void watch(boolean on) {
		JsonObject o = new JsonObject();
		o.addProperty("a", "watch");
		o.addProperty("on", on);
		send(o);
		if (!on) {
			balls.clear();
		}
	}

	/** Left the server: forget it all. */
	static void reset() {
		on = false;
		game = "";
		state = null;
		balls.clear();
		chips = 0;
		free = 0;
		myMax = 0;
		armed.clear();
		casino = null;
	}
}
