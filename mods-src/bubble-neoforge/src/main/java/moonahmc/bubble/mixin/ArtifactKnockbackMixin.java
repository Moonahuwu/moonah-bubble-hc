package moonahmc.bubble.mixin;

import moonahmc.bubble.ArtifactsOnPlayers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every artifact that pushes something away (Whoopee Cushion, Bunny Hoppers, Pocket Piston, blocking with the Umbrella)
 * does it through this one method, always on somebody else: players don't get pushed. See ArtifactsOnPlayers.
 * Optional (bubble-compat.mixins.json).
 */
@Pseudo
@Mixin(targets = "it.hurts.shatterbyte.reliquified_artifacts.handlers.KnockbackHelper", remap = false)
abstract class ArtifactKnockbackMixin {
	@Inject(method = "apply", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void bubble$dontPushPlayers(LivingEntity target, double strength, Vec3 direction, CallbackInfo ci) {
		if (ArtifactsOnPlayers.skip(target)) {
			ci.cancel();
		}
	}
}
