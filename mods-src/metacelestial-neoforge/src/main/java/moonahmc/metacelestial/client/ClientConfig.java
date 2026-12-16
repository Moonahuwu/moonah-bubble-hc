package moonahmc.metacelestial.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import moonahmc.metacelestial.Metacelestial;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Your own drawing settings, in config/metacelestial-client.json.
 * <ul>
 * <li><b>blackHoleQuality</b>: LOW, MEDIUM or HIGH. The sky's hole is worked out pixel by pixel on MEDIUM and HIGH
 * (HIGH follows each ray of light further: a cleaner edge, more work for the graphics card) and is a flat drawing on
 * LOW. The small holes in the world (the way in, the way out) are always the flat drawing, finer on the higher tiers;
 * with a shader pack on they're drawn as LOW whatever this says.</li>
 * <li><b>abyssFloorMode</b>: PLANE (the moving starry floor under the arena's sea) or TEXTURE (only the block's own
 * animated texture, for packs that drop the floor).</li>
 * <li><b>clouds</b>: SKY (the arena's own flat clouds, drawn behind the black hole so they never cover it), VANILLA
 * (the game's clouds, tinted; they drift in front of the hole) or OFF.</li>
 * <li><b>shaderPackLight</b>: 0 to 15, only with a shader pack on. The fight's creatures carry their own light, and
 * without a pack that is always all of it (15). A pack makes far more of the same number: at 15, BSL burns the
 * Wither's white skin out until nothing on it can be seen. Lower is dimmer; 13 is white under BSL without the burn.</li>
 * <li><b>shaderPackGlow</b>: 0.05 to 1, only with a shader pack on: how brightly the Wither's eyes glow. At 1, BSL's
 * bloom turns them from magenta to white.</li>
 * <li><b>lightBending</b>: true or false. Light bends round the black holes: what is behind them is drawn stretched
 * and crowded round their rims (see Bend). False leaves every pixel where it was drawn.</li>
 * </ul>
 */
public final class ClientConfig {
	public enum Quality {
		LOW, MEDIUM, HIGH
	}

	public enum FloorMode {
		PLANE, TEXTURE
	}

	public enum Clouds {
		SKY, VANILLA, OFF
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Path path;
	public static ClientConfig config = new ClientConfig();

	public Quality blackHoleQuality = Quality.MEDIUM;
	public FloorMode abyssFloorMode = FloorMode.PLANE;
	public Clouds clouds = Clouds.SKY;
	public int shaderPackLight = 13;
	public float shaderPackGlow = 0.4f;
	public boolean lightBending = true;

	private static boolean shaders;
	private static Method irisInstance, irisInUse;
	private static boolean irisLooked;

	static void load(Path file) {
		path = file;
		ClientConfig read = null;
		if (Files.exists(file)) {
			try {
				read = GSON.fromJson(Files.readString(file), ClientConfig.class);
			} catch (Exception e) {
				Metacelestial.LOG.warn("config/metacelestial-client.json could not be read, using defaults: {}", e.toString());
			}
		}
		if (read != null) {
			config = read;
		}
		if (config.blackHoleQuality == null) {
			config.blackHoleQuality = Quality.MEDIUM;
		}
		if (config.abyssFloorMode == null) {
			config.abyssFloorMode = FloorMode.PLANE;
		}
		if (config.clouds == null) {
			config.clouds = Clouds.SKY;
		}
		config.shaderPackLight = Math.max(0, Math.min(15, config.shaderPackLight));
		config.shaderPackGlow = Float.isNaN(config.shaderPackGlow) ? 0.4f : Math.max(0.05f, Math.min(1f, config.shaderPackGlow));
		save();
	}

	static void save() {
		if (path == null) {
			return;
		}
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(config));
		} catch (Exception e) {
			Metacelestial.LOG.error("Could not save config/metacelestial-client.json", e);
		}
	}

	/** /metacelestial quality: change the tier and keep it. */
	static void set(Quality q) {
		config.blackHoleQuality = q;
		save();
	}

	/** The tier the flat drawing (BlackHole) uses right now. The sky's own picture goes by the setting itself: see HoleShader. */
	public static Quality quality() {
		return shaders ? Quality.LOW : config.blackHoleQuality;
	}

	public static boolean shaderPack() {
		return shaders;
	}

	/** The light the fight's creatures carry, 0 to 15: all of it, or shaderPackLight while a shader pack is on. */
	public static int creatureLight() {
		return shaders ? Math.max(0, Math.min(15, config.shaderPackLight)) : 15;
	}

	/** How brightly the Wither's eyes glow, 0 to 1: fully, or shaderPackGlow while a shader pack is on. */
	public static float glow() {
		return shaders ? Math.max(0.05f, Math.min(1f, config.shaderPackGlow)) : 1f;
	}

	/** Ask Iris (if it's there) whether a shader pack is on. Called once a second. */
	static void checkShaders() {
		if (!irisLooked) {
			irisLooked = true;
			try {
				Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				irisInstance = api.getMethod("getInstance");
				irisInUse = api.getMethod("isShaderPackInUse");
			} catch (Throwable none) {
				irisInstance = null;
			}
		}
		if (irisInstance == null) {
			return;
		}
		try {
			shaders = (Boolean) irisInUse.invoke(irisInstance.invoke(null));
		} catch (Throwable t) {
			shaders = false;
		}
	}
}
