package moonahmc.saprocelestial.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * The arena's water is vanilla water (so shader packs draw it as water) that you can walk on:
 * <ul>
 * <li>its top block is solid from above for anything alive that isn't sneaking; sneak to sink, swim as usual, and come
 * back up through it from below (the collision is only there from above);</li>
 * <li>you stand a hair above the water line, so you don't count as "in water": no swimming pose, no slow walk;</li>
 * <li>items and projectiles go straight through (bullets splash);</li>
 * <li>a block can be placed on the surface: it takes the place of the top water block;</li>
 * <li>landing on it never hurts, however far you fell.</li>
 * </ul>
 */
public final class WaterRules {
	/** The solid top of the sea: the bottom 0.9 of the block (the water line is at 0.889). */
	private static final VoxelShape SURFACE_SHAPE = Block.box(0, 0, 0, 16, Arena.STAND * 16, 16);

	private WaterRules() {
	}

	/** From LiquidBlockMixin: the collision shape of a water block, for this entity. */
	public static VoxelShape surfaceShape(VoxelShape original, BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (!(context instanceof EntityCollisionContext ecc) || !(ecc.getEntity() instanceof LivingEntity entity) || !Arena.is(entity.level())) {
			return original;
		}
		// a spectator isn't left out: nothing stops a spectator anyway, and this shape is also what keeps a third-person
		// camera from dipping under the sea when its owner looks up
		if ((context.isDescending() && !entity.isSpectator()) || state.getValue(LiquidBlock.LEVEL) != 0 || !state.getFluidState().is(FluidTags.WATER)) {
			return original;
		}
		if (!level.getBlockState(pos.above()).isAir()) {
			return original;
		}
		return context.isAbove(SURFACE_SHAPE, pos, true) ? SURFACE_SHAPE : original;
	}

	/** Is this entity standing on (or just over) the arena's sea? */
	public static boolean onSurface(LivingEntity e) {
		return Arena.is(e.level()) && e.onGround() && Math.abs(e.getY() - Arena.SURFACE) < 0.05;
	}

	public static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((LivingFallEvent e) -> {
			LivingEntity entity = e.getEntity();
			if (Arena.is(entity.level()) && entity.level().getFluidState(BlockPos.containing(entity.getX(), entity.getY() - 0.2, entity.getZ())).is(FluidTags.WATER)) {
				e.setCanceled(true);
			}
		});
		// a block item used with nothing in reach: if you're aiming at the sea, it goes on the sea
		bus.addListener((PlayerInteractEvent.RightClickItem e) -> {
			Player p = e.getEntity();
			ItemStack stack = e.getItemStack();
			if (!Arena.is(e.getLevel()) || !(stack.getItem() instanceof BlockItem item) || p.isSpectator()) {
				return;
			}
			InteractionResult r = placeOnSea(e.getLevel(), p, e.getHand(), stack, item);
			if (r != null && r.consumesAction()) {
				e.setCanceled(true);
				e.setCancellationResult(r);
			}
		});
	}

	private static InteractionResult placeOnSea(Level level, Player p, net.minecraft.world.InteractionHand hand, ItemStack stack, BlockItem item) {
		double reach = p.blockInteractionRange();
		Vec3 from = p.getEyePosition();
		Vec3 to = from.add(p.getLookAngle().scale(reach));
		BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
		if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP) {
			return null;
		}
		BlockPos water = hit.getBlockPos();
		if (water.getY() != Arena.WATER_TOP || !level.getFluidState(water).is(FluidTags.WATER) || !level.getBlockState(water.above()).isAir()) {
			return null;
		}
		// water can be replaced, so placing "on" the water block puts the new block in its place
		return item.place(new BlockPlaceContext(p, hand, stack, hit));
	}
}
