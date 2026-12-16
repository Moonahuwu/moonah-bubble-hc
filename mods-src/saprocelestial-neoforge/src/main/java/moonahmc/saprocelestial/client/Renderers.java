package moonahmc.saprocelestial.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import moonahmc.saprocelestial.Content;
import moonahmc.saprocelestial.Saprocelestial;
import moonahmc.saprocelestial.boss.FallenCherub;
import moonahmc.saprocelestial.boss.SaproIllusion;
import moonahmc.saprocelestial.boss.SaproSkull;
import moonahmc.saprocelestial.boss.SaproWither;
import moonahmc.saprocelestial.boss.SunderedHalo;
import moonahmc.saprocelestial.world.EggRitualEntity;
import moonahmc.saprocelestial.world.NucleoBlockEntity;
import moonahmc.saprocelestial.world.SaproEggBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SkullModel;
import net.minecraft.client.model.VexModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * The models. The boss, its Mirror illusions, the Sundered Halo and the ritual's egg are GeckoLib models (their rings
 * and fields are WorldFx's); skulls, moths and cherubs borrow vanilla's models with our textures; the egg and the
 * Nucleoagglomerate, as blocks and as items, are drawn by WorldFx's code.
 */
final class Renderers {
	private static final int BRIGHT = 15;

	private Renderers() {
	}

	/** Flat colour for the items' rings and cubes, which don't go through WorldFx's own frame. */
	abstract static class Types extends RenderType {
		private Types() {
			super("saprocelestial", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 256, false, false, () -> {
			}, () -> {
			});
		}

		static final RenderType GLOW = create("saprocelestial_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, true,
				CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(LIGHTNING_TRANSPARENCY).setCullState(NO_CULL)
						.setWriteMaskState(COLOR_WRITE).createCompositeState(false));
		static final RenderType SOLID = create("saprocelestial_solid", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
				CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).createCompositeState(false));
	}

	static final class Wither extends GeoEntityRenderer<SaproWither> {
		Wither(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<>(Saprocelestial.id("saprocelestial_wither")));
			addRenderLayer(new AutoGlowingGeoLayer<>(this));
			shadowRadius = 1.6f;
		}

		@Override
		protected float getDeathMaxRotation(SaproWither entity) {
			return 0; // it doesn't keel over: the fight plays its death
		}

		@Override
		protected int getBlockLightLevel(SaproWither entity, BlockPos pos) {
			return BRIGHT;
		}
	}

	static final class Illusion extends GeoEntityRenderer<SaproIllusion> {
		Illusion(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<>(Saprocelestial.id("saprocelestial_wither")));
			addRenderLayer(new AutoGlowingGeoLayer<>(this));
			shadowRadius = 1.6f;
		}

		@Override
		protected void applyRotations(SaproIllusion entity, PoseStack pose, float ageInTicks, float rotationYaw, float partialTick, float nativeScale) {
			// it isn't a living thing, so GeckoLib doesn't turn it by itself
			super.applyRotations(entity, pose, ageInTicks, Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot()), partialTick, nativeScale);
		}

		@Override
		protected int getBlockLightLevel(SaproIllusion entity, BlockPos pos) {
			return BRIGHT;
		}
	}

	static final class Halo extends GeoEntityRenderer<SunderedHalo> {
		Halo(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<>(Saprocelestial.id("sundered_halo")));
			addRenderLayer(new AutoGlowingGeoLayer<>(this));
		}

		@Override
		protected int getBlockLightLevel(SunderedHalo entity, BlockPos pos) {
			return BRIGHT;
		}
	}

	static final class Ritual extends GeoEntityRenderer<EggRitualEntity> {
		Ritual(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<>(Saprocelestial.id("egg_ritual")));
		}

		@Override
		public void render(EggRitualEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
			if (entity.eggVisible()) { // after the dive it's inside the Wither's head
				super.render(entity, yaw, partialTick, pose, buffers, light);
			}
		}

		@Override
		protected int getBlockLightLevel(EggRitualEntity entity, BlockPos pos) {
			return BRIGHT;
		}
	}

	/** Every skull the fight throws: vanilla's skull, bigger, in bone-and-gold or in black. A comet is a huge black one. */
	static final class Skull extends EntityRenderer<SaproSkull> {
		private static final ResourceLocation OSSIFIED = Saprocelestial.id("textures/entity/seraph_skull_ossified.png");
		private static final ResourceLocation VOID = Saprocelestial.id("textures/entity/seraph_skull_void.png");
		private final SkullModel model;

		Skull(EntityRendererProvider.Context context) {
			super(context);
			model = new SkullModel(context.bakeLayer(ModelLayers.WITHER_SKULL));
		}

		@Override
		protected int getBlockLightLevel(SaproSkull entity, BlockPos pos) {
			return BRIGHT;
		}

		@Override
		public void render(SaproSkull entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
			float scale = entity.kind() == SaproSkull.COMET ? 4.2f : 1.5f;
			pose.pushPose();
			// the model is half a block tall and stands on the ground: put its middle on the entity's middle
			pose.translate(0, entity.getBbHeight() / 2 - 0.25f * scale, 0);
			pose.scale(-scale, -scale, scale);
			// the entity looks along its flight; vanilla's skull model counts its angles the other way round
			float y = Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot()) + 180f;
			float x = -Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
			if (entity.kind() == SaproSkull.OSSIFIED) {
				// slightly wobbly, like something that might fall apart
				y += Mth.sin((entity.tickCount + partialTick) * 0.7f + entity.getId()) * 6f;
			}
			model.setupAnim(0, y, x);
			VertexConsumer buffer = buffers.getBuffer(model.renderType(getTextureLocation(entity)));
			model.renderToBuffer(pose, buffer, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
			super.render(entity, yaw, partialTick, pose, buffers, light);
		}

		@Override
		public ResourceLocation getTextureLocation(SaproSkull entity) {
			return entity.kind() == SaproSkull.OSSIFIED ? OSSIFIED : VOID;
		}
	}

	/** A sapro-moth is a Vex in another skin. */
	static final class Moth extends MobRenderer<Vex, VexModel> {
		private static final ResourceLocation TEXTURE = Saprocelestial.id("textures/entity/sapro_moth.png");

		Moth(EntityRendererProvider.Context context) {
			super(context, new VexModel(context.bakeLayer(ModelLayers.VEX)), 0.3f);
		}

		@Override
		protected int getBlockLightLevel(Vex entity, BlockPos pos) {
			return BRIGHT;
		}

		@Override
		public ResourceLocation getTextureLocation(Vex entity) {
			return TEXTURE;
		}
	}

	/** A Fallen Cherub is a skeleton's shape, rotted white, with wings (the elytra it wears). */
	static final class Cherub extends HumanoidMobRenderer<FallenCherub, HumanoidModel<FallenCherub>> {
		private static final ResourceLocation TEXTURE = Saprocelestial.id("textures/entity/fallen_cherub.png");

		Cherub(EntityRendererProvider.Context context) {
			super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.SKELETON)), 0.4f);
		}

		@Override
		protected int getBlockLightLevel(FallenCherub entity, BlockPos pos) {
			return BRIGHT;
		}

		@Override
		public ResourceLocation getTextureLocation(FallenCherub entity) {
			return TEXTURE;
		}
	}

	/** The egg block is an ordinary model; this only tells WorldFx where one is, so it can draw the rings. */
	static final class Egg implements BlockEntityRenderer<SaproEggBlockEntity> {
		Egg(BlockEntityRendererProvider.Context context) {
		}

		@Override
		public void render(SaproEggBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
			if (be.getLevel() == Minecraft.getInstance().level && WorldFx.eggs.size() < 256) {
				WorldFx.eggs.add(be);
			}
		}

		@Override
		public AABB getRenderBoundingBox(SaproEggBlockEntity be) {
			return be.renderBox();
		}
	}

	static final class Nucleo implements BlockEntityRenderer<NucleoBlockEntity> {
		Nucleo(BlockEntityRendererProvider.Context context) {
		}

		@Override
		public void render(NucleoBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
			if (be.getLevel() == Minecraft.getInstance().level && WorldFx.nucleos.size() < 256) {
				WorldFx.nucleos.add(be);
			}
		}

		@Override
		public AABB getRenderBoundingBox(NucleoBlockEntity be) {
			return be.renderBox();
		}

		@Override
		public int getViewDistance() {
			return 160;
		}
	}

	/** The egg, the Nucleoagglomerate and the Anomaly in your hand and in a slot. */
	static final class Items extends BlockEntityWithoutLevelRenderer {
		Items() {
			super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
		}

		@Override
		public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
			Minecraft mc = Minecraft.getInstance();
			Item item = stack.getItem();
			double t = ClientFight.ticks + mc.getTimer().getGameTimeDeltaPartialTick(false);
			Vec3 middle = new Vec3(0.5, 0.5, 0.5);
			if (item == Content.EGG_ITEM.get()) {
				mc.getBlockRenderer().renderSingleBlock(Content.EGG.get().defaultBlockState(), pose, buffers, light, overlay);
				Draw.space(pose.last().pose(), 0, 0, 0);
				WorldFx.eggRings(buffers.getBuffer(Types.GLOW), middle, t, 1, 1, 0.62);
			} else {
				Draw.space(pose.last().pose(), 0, 0, 0);
				boolean anomaly = item == Content.ANOMALY.get();
				WorldFx.inversion(buffers.getBuffer(Types.SOLID), middle, anomaly ? 1.1 : 1.7, t, anomaly);
			}
		}
	}
}
