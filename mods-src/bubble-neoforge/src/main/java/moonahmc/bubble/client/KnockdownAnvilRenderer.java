package moonahmc.bubble.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import moonahmc.bubble.KnockdownAnvil;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;

/**
 * The Knockdown anvil: the ordinary anvil block's model and texture, drawn as an entity (sized to its target). While it
 * hangs over their head it rocks from side to side, more and more as the drop gets closer.
 */
final class KnockdownAnvilRenderer extends EntityRenderer<KnockdownAnvil> {
	private final BlockRenderDispatcher blocks;

	KnockdownAnvilRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		blocks = ctx.getBlockRenderDispatcher();
		shadowRadius = 0.5f;
	}

	@Override
	public void render(KnockdownAnvil anvil, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
		pose.pushPose();
		float size = anvil.size();
		pose.scale(size, size, size);
		if (anvil.waiting(partialTick)) {
			float age = anvil.age(partialTick);
			float rock = 2f + 7f * Mth.clamp(age / KnockdownAnvil.WAIT_TICKS, 0f, 1f);
			pose.translate(0, 0.5, 0);
			pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(age * 0.9f) * rock));
			pose.translate(0, -0.5, 0);
		}
		// a block's model sits in the corner of its cube: centre it on the entity
		pose.translate(-0.5, 0, -0.5);
		blocks.renderSingleBlock(Blocks.ANVIL.defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
		super.render(anvil, yaw, partialTick, pose, buffers, light);
	}

	@Override
	public ResourceLocation getTextureLocation(KnockdownAnvil anvil) {
		return TextureAtlas.LOCATION_BLOCKS;
	}
}
