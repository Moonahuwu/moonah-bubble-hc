package moonahmc.saprocelestial;

import moonahmc.saprocelestial.boss.BoneParticles;
import moonahmc.saprocelestial.boss.FallenStars;
import moonahmc.saprocelestial.boss.Fields;
import moonahmc.saprocelestial.world.Arena;
import moonahmc.saprocelestial.world.Ritual;
import moonahmc.saprocelestial.world.WaterRules;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Saprocelestial Wither: a dragon egg turned with a Nether Star, a Wither summoned next to it, a singularity to a
 * drowned heaven, and a seven-phase boss there. Everything is in this mod; it only needs GeckoLib.
 */
@Mod(Saprocelestial.MOD_ID)
public final class Saprocelestial {
	public static final String MOD_ID = "saprocelestial";
	public static final Logger LOG = LoggerFactory.getLogger("Saprocelestial");
	/** Server settings (config/saprocelestial.json). Read on both sides; the client only uses a few sizes for drawing. */
	public static SaproConfig config = new SaproConfig();

	public Saprocelestial(IEventBus modBus) {
		config = SaproConfig.load(FMLPaths.CONFIGDIR.get().resolve("saprocelestial.json"));
		Content.register(modBus);
		modBus.addListener(Net::register);
		Arena.init(); // the arena dimension: its border, who is in it, the fight's saved state
		WaterRules.init(); // placing blocks on the arena's water, no fall damage on it
		Ritual.init(); // dragon egg + Nether Star, and a Wither summoned next to the egg
		BoneParticles.init(); // bone particles drift up and are pulled to players
		Fields.init(); // inversion fields (the Nucleoagglomerate and the Anomaly)
		FallenStars.init(); // dying in the arena: a star teammates can touch
		NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> SaproCommand.register(e.getDispatcher()));
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
