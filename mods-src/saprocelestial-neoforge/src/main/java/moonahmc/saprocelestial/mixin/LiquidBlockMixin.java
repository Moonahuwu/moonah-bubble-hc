package moonahmc.saprocelestial.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import moonahmc.saprocelestial.world.WaterRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The arena's water is real water you can walk on: its top block is solid from above for living things that aren't
 * sneaking (the same hook vanilla uses to let striders walk on lava). See {@link WaterRules#surfaceShape}.
 */
@Mixin(LiquidBlock.class)
abstract class LiquidBlockMixin {
	@ModifyReturnValue(method = "getCollisionShape", at = @At("RETURN"))
	private VoxelShape saprocelestial$walkable(VoxelShape original, BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return WaterRules.surfaceShape(original, state, level, pos, context);
	}
}
