package moonahmc.bubble;

import java.lang.reflect.Method;

import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

/** Server side: is this player in VR (Vivecraft)? Asked through Vivecraft's API by reflection; false without it. */
public final class Vr {
	private static Object api;
	private static Method isVr;
	private static boolean tried;

	private Vr() {
	}

	public static boolean is(Player p) {
		if (!tried) {
			tried = true;
			if (ModList.get().isLoaded("vivecraft")) {
				try {
					Class<?> c = Class.forName("org.vivecraft.api_beta.VivecraftAPI");
					api = c.getMethod("getInstance").invoke(null);
					isVr = c.getMethod("isVRPlayer", Player.class);
				} catch (Throwable t) {
					Bubble.LOG.warn("Vivecraft is installed but its API isn't what Bubble expects; VR players are treated as non-VR", t);
				}
			}
		}
		if (isVr == null || p == null) {
			return false;
		}
		try {
			return (Boolean) isVr.invoke(api, p);
		} catch (Throwable t) {
			return false;
		}
	}
}
