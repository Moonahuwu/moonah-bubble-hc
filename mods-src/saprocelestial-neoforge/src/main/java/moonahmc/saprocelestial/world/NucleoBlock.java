package moonahmc.saprocelestial.world;

import com.mojang.serialization.MapCodec;
import moonahmc.saprocelestial.Content;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The Calcified Nucleoagglomerate: nine bone particles in a crafting table (so someone has to bring one into the fight;
 * blocks can be placed on the arena's sea). Placed, it makes an Inversion Field 14 blocks round it for 40 seconds and
 * then crumbles. In phase 7 a player standing in the field shoots straight through the Horizon Veil. Placed before
 * phase 7 there's nothing to invert: it starves after 10 seconds, gives whoever is inside a little regeneration and
 * crumbles, wasted. It's a small cube that keeps turning inside out (the block entity's renderer draws all of it).
 */
public final class NucleoBlock extends BaseEntityBlock {
	public static final MapCodec<NucleoBlock> CODEC = simpleCodec(NucleoBlock::new);
	private static final VoxelShape SHAPE = Block.box(4, 4, 4, 12, 12, 12);

	public NucleoBlock(Properties properties) {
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
		return RenderShape.ENTITYBLOCK_ANIMATED;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new NucleoBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? null : createTickerHelper(type, Content.NUCLEO_BE.get(), NucleoBlockEntity::serverTick);
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	/** The block's item, with its line of flavour. */
	public static final class NucleoItem extends BlockItem {
		public NucleoItem(Block block, Item.Properties properties) {
			super(block, properties);
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
			tooltip.add(Component.translatable("block.saprocelestial.calcified_nucleoagglomerate.tip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
	}
}
