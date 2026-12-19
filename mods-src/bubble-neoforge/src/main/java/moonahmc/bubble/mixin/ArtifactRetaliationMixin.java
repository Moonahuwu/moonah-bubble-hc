package moonahmc.bubble.mixin;

import moonahmc.bubble.ArtifactsOnPlayers;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Artifacts that hit back (Flame, Thorn and Shock Pendant, the Villager Hat's golems) and the Withered Bracelet's
 * wither don't when both sides are players. The resistances in the same handlers (fire, poison, lightning, wither)
 * don't look at the attacker, so the wearer keeps them. See ArtifactsOnPlayers. Optional (bubble-compat.mixins.json).
 */
@Pseudo
@Mixin(targets = {
		"it.hurts.shatterbyte.reliquified_artifacts.items.bracelet.WitheredBraceletItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hat.VillagerHatItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.necklace.FlamePendantItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.necklace.ShockPendantItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.necklace.ThornPendantItem$CommonEvents"
}, remap = false)
abstract class ArtifactRetaliationMixin {
	@Redirect(method = "onLivingIncomingDamage", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
			target = "Lnet/minecraft/world/damagesource/DamageSource;getEntity()Lnet/minecraft/world/entity/Entity;"))
	private static Entity bubble$notAtPlayers(DamageSource source, LivingIncomingDamageEvent event) {
		return ArtifactsOnPlayers.attacker(source, event.getEntity());
	}
}
