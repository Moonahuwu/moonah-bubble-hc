package moonahmc.bubble.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import moonahmc.bubble.Fx;
import moonahmc.bubble.Stunned;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The "Ice ground" wheel slice: while it's on, the local player's ground is as slippery as blue ice.
 * Stunned (the Knockdown anvil): the entity counts as immobile, like a dying one, so it can't walk, jump or use its AI.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
	@ModifyReturnValue(method = "isImmobile", require = 0, at = @At("RETURN"))
	private boolean bubble$stunned(boolean immobile) {
		return immobile || Stunned.is((LivingEntity) (Object) this);
	}

	@ModifyExpressionValue(method = "travel", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/state/BlockState;getFriction(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/Entity;)F"))
	private float bubble$iceGround(float friction) {
		if ((Object) this instanceof Player p && p.level().isClientSide && Fx.iceOn()) {
			return Math.max(friction, Fx.ICE);
		}
		return friction;
	}
}
