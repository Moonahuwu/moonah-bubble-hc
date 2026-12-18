package moonahmc.bubble.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import moonahmc.bubble.Bubble;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Files;
import java.nio.file.Path;

/** Your own Bubble settings (only affect what you see), saved in config/bubble-client.json. */
final class ClientSettings {
	static final int MIN_WALL = 4;
	static final int MAX_WALL = 64;
	/** Wall distance value meaning "always visible". */
	static final int ALWAYS = 65;
	static final int DEFAULT_WALL = 26;

	/** The forcefield starts to show when you're this close to the edge (blocks). */
	static int wallDistance = DEFAULT_WALL;
	/** Shop: items you starred (by item id), the sort, how many to buy, and the last tab you had open. */
	static final java.util.Set<String> favourites = new java.util.LinkedHashSet<>();
	static int shopSort;
	static int shopAmount;
	static String shopTab = "";
	static boolean shopGamble;
	/** Revive down cam (DownCam): 0 = off, 1 = when you go down, 2 = when anyone goes down. */
	static int downCam = 1;
	static final String[] DOWN_CAM = {"Off", "Just mine", "Everyone's"};
	/** Opening a case: true = the reel rolls on your HUD, false = quiet (no reel, the prize just arrives). */
	static boolean caseReel = true;
	static final String[] CASE_REEL = {"Quiet", "On screen"};
	/** Where the reel rolls: false = at the top (under any boss bars, the default), true = across the middle of the screen. */
	static boolean reelMiddle;
	static final String[] REEL_POSITION = {"Top", "Middle"};

	private ClientSettings() {
	}

	private static Path file() {
		return FMLPaths.CONFIGDIR.get().resolve("bubble-client.json");
	}

	static boolean wallAlways() {
		return wallDistance >= ALWAYS;
	}

	static void load() {
		boolean write = true;
		try {
			if (Files.exists(file())) {
				JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
				// a file from before a setting existed gets it written in (with its default), so it can be found and edited
				write = !o.has("caseReelPosition");
				if (o.has("wallDistance")) {
					wallDistance = Math.max(MIN_WALL, Math.min(ALWAYS, o.get("wallDistance").getAsInt()));
				}
				if (o.has("favourites")) {
					o.getAsJsonArray("favourites").forEach(x -> favourites.add(x.getAsString()));
				}
				shopSort = o.has("shopSort") ? Math.max(0, Math.min(3, o.get("shopSort").getAsInt())) : 0;
				shopAmount = o.has("shopAmount") ? Math.max(0, Math.min(3, o.get("shopAmount").getAsInt())) : 0;
				shopTab = o.has("shopTab") ? o.get("shopTab").getAsString() : "";
				shopGamble = o.has("shopGamble") && o.get("shopGamble").getAsBoolean();
				caseReel = !o.has("caseReel") || o.get("caseReel").getAsBoolean();
				reelMiddle = o.has("caseReelPosition") && "middle".equalsIgnoreCase(o.get("caseReelPosition").getAsString().trim());
				if (o.has("downCamMode")) {
					downCam = Math.max(0, Math.min(2, o.get("downCamMode").getAsInt()));
				} else {
					downCam = !o.has("downCam") || o.get("downCam").getAsBoolean() ? 1 : 0;
				}
			}
		} catch (Exception e) {
			Bubble.LOG.warn("Could not read config/bubble-client.json, using defaults", e);
			write = false; // keep the broken file as it is, so nothing in it is lost
		}
		if (write) {
			save();
		}
	}

	static void save() {
		try {
			JsonObject o = new JsonObject();
			o.addProperty("wallDistance", wallDistance);
			com.google.gson.JsonArray fav = new com.google.gson.JsonArray();
			favourites.forEach(fav::add);
			o.add("favourites", fav);
			o.addProperty("shopSort", shopSort);
			o.addProperty("shopAmount", shopAmount);
			o.addProperty("shopTab", shopTab);
			o.addProperty("shopGamble", shopGamble);
			o.addProperty("downCamMode", downCam);
			o.addProperty("caseReel", caseReel);
			o.addProperty("caseReelPosition", reelMiddle ? "middle" : "top");
			Files.createDirectories(file().getParent());
			Files.writeString(file(), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o));
		} catch (Exception e) {
			Bubble.LOG.warn("Could not save config/bubble-client.json", e);
		}
	}
}
