package moonahmc.bubble.client;

import moonahmc.bubble.ModContent;
import moonahmc.bubble.Payloads;
import net.bettercombat.api.client.BetterCombatClientEvents;
import net.bettercombat.client.BetterCombatClientMod;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Better Combat, when it's installed (only loaded then).
 * <ul>
 * <li>VR: while Vivecraft is in VR, Better Combat is switched off on this client, so VR players fight by swinging
 * their arms the way Vivecraft does it; it comes back on as soon as they leave VR. (The same idea as the VR Combat
 * mod, which is Fabric only.)</li>
 * <li>The Prism Blade: Better Combat doesn't tell the server about swings, so every swing that starts with it tells
 * the server here, which fires the beam.</li>
 * </ul>
 */
final class CombatCompat {
	private static boolean vivecraft;
	/** Whether we turned Better Combat off for VR (so we only ever turn back on what we turned off). */
	private static boolean offForVr;
	private static java.lang.reflect.Method vrApi, vrActive;

	private CombatCompat() {
	}

	static void init() {
		vivecraft = ModList.get().isLoaded("vivecraft");
		BetterCombatClientEvents.ATTACK_START.register((player, hand) -> {
			// vanilla's jump-crit rules, checked now (the hit itself lands after the wind-up, usually once you've landed)
			boolean crit = player.fallDistance > 0 && !player.onGround() && !player.onClimbable() && !player.isInWater()
					&& !player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) && !player.isPassenger() && !player.isSprinting();
			moonahmc.bubble.client.net.ClientPlayNetworking.send(new Payloads.SwingStart(crit));
			if (player.getMainHandItem().is(ModContent.PRISM_BLADE.get())) {
				moonahmc.bubble.client.net.ClientPlayNetworking.send(new Payloads.PrismSwing());
			}
		});
		if (vivecraft) {
			NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tickVr());
		}
	}

	/** Vivecraft's own API (org.vivecraft.api_beta.client.VivecraftClientAPI), read by reflection: is VR on right now? */
	private static boolean inVr() {
		try {
			if (vrApi == null) {
				Class<?> api = Class.forName("org.vivecraft.api_beta.client.VivecraftClientAPI");
				vrApi = api.getMethod("getInstance");
				vrActive = api.getMethod("isVrActive");
			}
			Object inst = vrApi.invoke(null);
			return inst != null && (boolean) vrActive.invoke(inst);
		} catch (Throwable t) {
			vivecraft = false; // a Vivecraft without that API: leave Better Combat alone
			moonahmc.bubble.Bubble.LOG.warn("Couldn't ask Vivecraft whether VR is on; Better Combat stays as it is in VR", t);
			return false;
		}
	}

	private static void tickVr() {
		if (!vivecraft || Minecraft.getInstance().player == null) {
			return;
		}
		boolean vr = inVr();
		if (vr && !offForVr && BetterCombatClientMod.ENABLED) {
			BetterCombatClientMod.ENABLED = false;
			offForVr = true;
			moonahmc.bubble.Bubble.LOG.info("VR on: Better Combat off (fight with Vivecraft's arm swings)");
		} else if (!vr && offForVr) {
			BetterCombatClientMod.ENABLED = true;
			offForVr = false;
			moonahmc.bubble.Bubble.LOG.info("VR off: Better Combat back on");
		}
	}
}
