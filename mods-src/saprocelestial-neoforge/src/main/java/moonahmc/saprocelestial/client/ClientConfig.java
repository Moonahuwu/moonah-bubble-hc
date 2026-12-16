package moonahmc.saprocelestial.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import moonahmc.saprocelestial.Saprocelestial;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Your own drawing settings, in config/saprocelestial-client.json.
 * <ul>
 * <li><b>blackHoleQuality</b>: LOW, MEDIUM or HIGH. With a shader pack on it's LOW whatever this says (packs and extra
 * drawing passes don't get on).</li>
 * <li><b>abyssFloorMode</b>: PLANE (the moving starry floor under the arena's sea) or TEXTURE (only the block's own
 * animated texture, for packs that drop the floor).</li>
 * <li><b>clouds</b>: SKY (the arena's own flat clouds, drawn behind the black hole so they never cover it), VANILLA
 * (the game's clouds, tinted; they drift in front of the hole) or OFF.</li>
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
				Saprocelestial.LOG.warn("config/saprocelestial-client.json could not be read, using defaults: {}", e.toString());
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
			Saprocelestial.LOG.error("Could not save config/saprocelestial-client.json", e);
		}
	}

	/** /saprocelestial quality: change the tier and keep it. */
	static void set(Quality q) {
		config.blackHoleQuality = q;
		save();
	}

	/** The tier to draw with right now. */
	public static Quality quality() {
		return shaders ? Quality.LOW : config.blackHoleQuality;
	}

	public static boolean shaderPack() {
		return shaders;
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
