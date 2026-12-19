package moonahmc.bubble.mixin;

import moonahmc.bubble.ArtifactsOnPlayers;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Artifacts that do something to whoever you hit (bonus damage, fire, stun, knockback, pulling a crowd, taking their
 * item, breaking their shield, lifesteal) don't when that's another player. See ArtifactsOnPlayers.
 * NightVisionGoggles and the pendants also have an "onLivingIncomingDamage" for the wearer's own protection: that one
 * isn't in this list on purpose. Optional (bubble-compat.mixins.json).
 */
@Pseudo
@Mixin(targets = {
		"it.hurts.shatterbyte.reliquified_artifacts.items.charm.CloudInBottleItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.charm.HeliumFlamingoItem$CommonEvent",
		"it.hurts.shatterbyte.reliquified_artifacts.items.feet.BunnyHoppersItem$BunnyHoppersEvent",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.FeralClawsItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.FireGauntletItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.GoldenHookItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.PickaxeHeaterItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.PocketPistonItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.PowerGloveItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.VampiricGloveItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hat.NightVisionGogglesItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.necklace.CrossNecklaceItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.necklace.FlamePendantItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.necklace.ScarfOfInvisibilityItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.necklace.ThornPendantItem$CommonEvents"
}, remap = false)
abstract class ArtifactAttackMixin {
	private static final String BUBBLE$GET_ENTITY = "Lnet/minecraft/world/damagesource/DamageSource;getEntity()Lnet/minecraft/world/entity/Entity;";

	@Redirect(method = "onLivingIncomingDamageDealing", remap = false, require = 0, at = @At(value = "INVOKE", remap = false, target = BUBBLE$GET_ENTITY))
	private static Entity bubble$notOnPlayers(DamageSource source, LivingIncomingDamageEvent event) {
		return ArtifactsOnPlayers.attacker(source, event.getEntity());
	}

	@Redirect(method = "onLivingDamagePost", remap = false, require = 0, at = @At(value = "INVOKE", remap = false, target = BUBBLE$GET_ENTITY))
	private static Entity bubble$notAfterHittingPlayers(DamageSource source, LivingDamageEvent.Post event) {
		return ArtifactsOnPlayers.attacker(source, event.getEntity());
	}

	@Redirect(method = "onLivingShieldBlock", remap = false, require = 0, at = @At(value = "INVOKE", remap = false, target = BUBBLE$GET_ENTITY))
	private static Entity bubble$notOnPlayersShields(DamageSource source, LivingShieldBlockEvent event) {
		return ArtifactsOnPlayers.attacker(source, event.getEntity());
	}
}
