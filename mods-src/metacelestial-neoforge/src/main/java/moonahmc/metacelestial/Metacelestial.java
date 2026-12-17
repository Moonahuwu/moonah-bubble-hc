package moonahmc.metacelestial;

import moonahmc.metacelestial.boss.BoneParticles;
import moonahmc.metacelestial.boss.Collapse;
import moonahmc.metacelestial.boss.FallenStars;
import moonahmc.metacelestial.boss.Fields;
import moonahmc.metacelestial.world.Arena;
import moonahmc.metacelestial.world.Ritual;
import moonahmc.metacelestial.world.WaterRules;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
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
	/** Server settings (config/metacelestial.json). Read on both sides; the client only uses a few sizes for drawing. */
	public static MetaConfig config = new MetaConfig();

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
	}

	/** Read config/metacelestial.json (again): at start, and for /metacelestial reload. */
	public static void loadConfig() {
		config = MetaConfig.load(FMLPaths.CONFIGDIR.get().resolve("metacelestial.json"));
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
