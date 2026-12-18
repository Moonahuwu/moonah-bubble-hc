package moonahmc.bubble.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import moonahmc.bubble.ModContent;
import moonahmc.bubble.PrismBeam;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * The Prism Blade's beam: two big copies of the blade crossed (so it's never seen edge-on), tip first, spinning about
 * its path, at full brightness. The blade's texture is animated, so the beam's rainbow moves too.
 */
final class PrismBeamRenderer extends EntityRenderer<PrismBeam> {
	private static final float SCALE = 2.6f;
	private final ItemRenderer items;
	private ItemStack blade;

	PrismBeamRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		items = ctx.getItemRenderer();
	}

	@Override
	public void render(PrismBeam beam, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
		if (blade == null) {
			blade = new ItemStack(ModContent.PRISM_BLADE.get());
		}
		pose.pushPose();
		// as arrows do: +X along the way it's going
		pose.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTick, beam.yRotO, beam.getYRot()) - 90f));
		pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partialTick, beam.xRotO, beam.getXRot())));
		pose.mulPose(Axis.XP.rotationDegrees((beam.tickCount + partialTick) * 25f));
		for (int i = 0; i < 2; i++) {
			pose.pushPose();
			pose.mulPose(Axis.XP.rotationDegrees(i * 90f)); // the second copy, crossed about the path
			// the texture's blade points up and right: turn the tip forward
			pose.mulPose(Axis.ZP.rotationDegrees(-45f));
			pose.scale(SCALE, SCALE, SCALE);
			items.renderStatic(blade, ItemDisplayContext.NONE, 0xF000F0, OverlayTexture.NO_OVERLAY, pose, buffers, beam.level(), beam.getId());
			pose.popPose();
		}
		pose.popPose();
		super.render(beam, yaw, partialTick, pose, buffers, light);
	}

	@Override
	public ResourceLocation getTextureLocation(PrismBeam beam) {
		return TextureAtlas.LOCATION_BLOCKS;
	}
}
