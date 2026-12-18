package moonahmc.bubble;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;

/**
 * Jump crits with Better Combat (1.53.0). Better Combat's hit lands a few ticks after the click (the swing's wind-up),
 * by which time you've usually landed, so the vanilla "falling" check fails and crits all but vanished. The client
 * now says at the start of each Better Combat swing whether it was a crit by vanilla's rules (falling, not on a ladder,
 * not in water, not blind, not riding, not sprinting); the hits of that swing then crit for 1.5x, or your Apothic
 * Crit Damage if that's higher, with the usual crit sound and particles.
 */
public final class Crits {
	/** How long a swing's crit lasts (the wind-up of the slowest attacks is under a second). */
	private static final int WINDOW = 24;
	private static final Map<UUID, Long> critSwing = new HashMap<>();
	private static final ResourceLocation APOTH_CRIT_DAMAGE = ResourceLocation.fromNamespaceAndPath("apothic_attributes", "crit_damage");

	private Crits() {
	}

	public static void init() {
		moonahmc.bubble.net.ServerPlayNetworking.registerGlobalReceiver(Payloads.SwingStart.ID, (payload, context) ->
				context.server().execute(() -> {
					Player p = context.player();
					if (payload.crit()) {
						critSwing.put(p.getUUID(), p.level().getGameTime());
					} else {
						critSwing.remove(p.getUUID());
					}
				}));
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (CriticalHitEvent e) -> {
			Player p = e.getEntity();
			Long at = critSwing.get(p.getUUID());
			if (e.isVanillaCritical() || at == null || p.level().getGameTime() - at > WINDOW) {
				return;
			}
			float mult = 1.5f;
			var crit = BuiltInRegistries.ATTRIBUTE.getHolder(APOTH_CRIT_DAMAGE);
			if (crit.isPresent() && p.getAttributes().hasAttribute(crit.get())) {
				mult = Math.max(mult, (float) p.getAttributeValue(crit.get()));
			}
			e.setCriticalHit(true);
			e.setDamageMultiplier(Math.max(e.getDamageMultiplier(), mult));
		});
	}
}
