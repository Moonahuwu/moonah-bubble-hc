package moonahmc.metacelestial;

import moonahmc.metacelestial.boss.BoneParticles;
import moonahmc.metacelestial.boss.Collapse;
import moonahmc.metacelestial.boss.FallenStars;
import moonahmc.metacelestial.boss.Fields;
import moonahmc.metacelestial.world.Arena;
import moonahmc.metacelestial.world.Ritual;
import moonahmc.metacelestial.world.WaterRules;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Metacelestial Wither: a dragon egg turned with a Nether Star, a Wither summoned next to it, a singularity to a
 * drowned heaven, and a seven-phase boss there. Everything is in this mod; it only needs GeckoLib (for the Halo).
 */
@Mod(Metacelestial.MOD_ID)
public final class Metacelestial {
	public static final String MOD_ID = "metacelestial";
	public static final Logger LOG = LoggerFactory.getLogger("Metacelestial");
	/** This computer's settings (config/metacelestial.json): what a fight run here plays by. */
	public static MetaConfig config = new MetaConfig();
	/**
	 * A player's game only: the settings of the server it's on, which sends them when you join and whenever they change.
	 * Null before that, and always on a dedicated server.
	 */
	public static volatile MetaConfig synced;

	public Metacelestial(IEventBus modBus) {
		loadConfig();
		Content.register(modBus);
		modBus.addListener(Net::register);
		Arena.init(); // the arena dimension: its border, who is in it, the fight's saved state
		WaterRules.init(); // placing blocks on the arena's water, no fall damage on it
		Ritual.init(); // dragon egg + Nether Star, and a Wither summoned next to the egg
		BoneParticles.init(); // bone particles drift up and are pulled to players
		Fields.init(); // inversion fields (the Nucleoagglomerate and the Anomaly)
		FallenStars.init(); // dying in the arena: a star teammates can touch
		Collapse.init(); // Metastellar Collapse gives back the maximum health it took when it ends
		NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> MetaCommand.register(e.getDispatcher()));
		// whoever joins is told the settings, so their game draws what this server plays with
		NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
			if (e.getEntity() instanceof ServerPlayer p) {
				Net.to(p, new Net.Settings(config.json()));
			}
		});
	}

	/** Read config/metacelestial.json (again): at start, and for /metacelestial reload. */
	public static void loadConfig() {
		config = MetaConfig.load(FMLPaths.CONFIGDIR.get().resolve("metacelestial.json"));
	}

	/** New settings (from /metacelestial config set): they're the ones in use from now, and the file is written. */
	public static void setConfig(MetaConfig next) {
		config = next;
		next.save(FMLPaths.CONFIGDIR.get().resolve("metacelestial.json"));
	}

	/** The settings to draw with: the server's, or this computer's own until those arrive. */
	public static MetaConfig seen() {
		MetaConfig s = synced;
		return s != null ? s : config;
	}

	/** The settings for code that runs on both sides: in a player's copy of the world, what the server sent. */
	public static MetaConfig cfg(Level level) {
		return level != null && level.isClientSide ? seen() : config;
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
