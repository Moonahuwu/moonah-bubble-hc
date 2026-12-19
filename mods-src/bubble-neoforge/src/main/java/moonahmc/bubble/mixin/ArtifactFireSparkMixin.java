package moonahmc.bubble.mixin;

import moonahmc.bubble.ArtifactsOnPlayers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Fire Gauntlet's sparks hit whatever is in the way of the mob they're after: they fly through other players now.
 * See ArtifactsOnPlayers. Optional (bubble-compat.mixins.json).
 */
@Pseudo
@Mixin(targets = "it.hurts.shatterbyte.reliquified_artifacts.entities.SparkEntity", remap = false)
abstract class ArtifactFireSparkMixin {
	@Inject(method = "hitEntity", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void bubble$throughPlayers(LivingEntity target, CallbackInfo ci) {
		if (ArtifactsOnPlayers.skip(target) && ((Projectile) (Object) this).getOwner() != target) {
			ci.cancel();
		}
	}
}
