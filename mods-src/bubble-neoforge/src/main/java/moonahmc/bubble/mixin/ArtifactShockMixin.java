package moonahmc.bubble.mixin;

import moonahmc.bubble.ArtifactsOnPlayers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The Shock Pendant's spark jumps from target to target and asks Relics who it may harm: never another player. Only
 * for Artifacts items, so Relics' own items (the Jellyfish Necklace uses the same spark) work as before. See
 * ArtifactsOnPlayers. Optional (bubble-compat.mixins.json).
 */
@Pseudo
@Mixin(targets = "it.hurts.sskirillss.relics.utils.TargetingUtils", remap = false)
abstract class ArtifactShockMixin {
	@Inject(method = "canHarm(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Ljava/lang/String;)Z",
			at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void bubble$notPlayers(Entity attacker, LivingEntity target, ItemStack relic, String ability, CallbackInfoReturnable<Boolean> cir) {
		if (ArtifactsOnPlayers.skip(target) && ArtifactsOnPlayers.isArtifact(relic)) {
			cir.setReturnValue(false);
		}
	}
}
