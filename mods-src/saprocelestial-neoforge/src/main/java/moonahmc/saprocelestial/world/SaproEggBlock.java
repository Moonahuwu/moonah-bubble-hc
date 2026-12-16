package moonahmc.saprocelestial.world;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Saprocelestial Dragon Egg: a dragon egg right-clicked with a Nether Star (see {@link Ritual}). The dragon egg's
 * shape, bone white with gold veins, and two or three angelic rings turning round it (drawn by its block entity's
 * renderer). It doesn't teleport or fall; mine it to pick it up. A Wither summoned within 5 blocks takes it.
 */
public final class SaproEggBlock extends BaseEntityBlock {
	public static final MapCodec<SaproEggBlock> CODEC = simpleCodec(SaproEggBlock::new);
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 16, 15);

	public SaproEggBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new SaproEggBlockEntity(pos, state);
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		// like the dragon egg: breaks by hand in a moment, and always drops itself
		return Math.max(super.getDestroyProgress(state, player, level, pos), 0.05f);
	}
}
