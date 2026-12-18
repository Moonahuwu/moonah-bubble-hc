package moonahmc.metacelestial.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.boss.DyingStar;
import moonahmc.metacelestial.boss.FallenCherub;
import moonahmc.metacelestial.boss.MetaIllusion;
import moonahmc.metacelestial.boss.MetaSkull;
import moonahmc.metacelestial.boss.MetaWither;
import moonahmc.metacelestial.boss.SunderedHalo;
import moonahmc.metacelestial.world.EggRitualEntity;
import moonahmc.metacelestial.world.NucleoBlockEntity;
import moonahmc.metacelestial.world.MetaEggBlockEntity;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SkullModel;
import net.minecraft.client.model.VexModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * The models. The boss and its Mirror illusions are the Wither's own model in a whitened copy of its skin (see Remix);
 * the skulls and the Dying Stars are the game's wither skull and wither skeleton as the game paints them; moths and
 * cherubs borrow vanilla's models with our textures; the Sundered Halo and the ritual's egg are GeckoLib models; the
 * egg and the Nucleoagglomerate, as blocks and as items, are drawn by WorldFx's code. Every ring and field round any
 * of them is WorldFx's, and so is the skulls' outline.
 */
final class Renderers {
	/**
	 * The fight's creatures carry their own light, so the dark of the arena doesn't swallow them: all of it (15), or less
	 * under a shader pack, which makes far more of the same number (see ClientConfig).
	 */
	private static int bright() {
		return ClientConfig.creatureLight();
	}

	/** The same as a packed light, for what is drawn by hand. */
	private static int lit() {
		return LightTexture.pack(bright(), 15);
	}

	private Renderers() {
	}

	/** Flat colour for the items' rings and cubes, which don't go through WorldFx's own frame. */
	abstract static class Types extends RenderType {
		private Types() {
			super("metacelestial", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 256, false, false, () -> {
			}, () -> {
			});
		}

		static final RenderType GLOW = create("metacelestial_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, true,
				CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(LIGHTNING_TRANSPARENCY).setCullState(NO_CULL)
						.setWriteMaskState(COLOR_WRITE).createCompositeState(false));
		static final RenderType SOLID = create("metacelestial_solid", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
				CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).createCompositeState(false));
	}

	/**
	 * The Wither's own shape (whatever the game has baked for it, so a resource pack that remodels the Wither remodels
	 * this), posed by us. Its idle sway is the Wither's; on top of that come the boss's mood and its gestures, which are
	 * worked out here from how far through the gesture it is: there are no animation files.
	 */
	static final class WitherModel<T extends Entity> extends HierarchicalModel<T> {
		private final ModelPart root, centerHead, rightHead, leftHead, ribcage, tail;

		WitherModel(ModelPart root) {
			this.root = root;
			ribcage = root.getChild("ribcage");
			tail = root.getChild("tail");
			centerHead = root.getChild("center_head");
			rightHead = root.getChild("right_head");
			leftHead = root.getChild("left_head");
		}

		@Override
		public ModelPart root() {
			return root;
		}

		@Override
		public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch) {
			pose(age, headYaw, headPitch, entity instanceof MetaWither w ? w : null, age - entity.tickCount);
		}

		/** @param boss the boss itself, or null for something that only looks like it (a Mirror illusion) */
		void pose(float age, float headYaw, float headPitch, MetaWither boss, float partial) {
			float sway = Mth.cos(age * 0.1f);
			float ribs = (0.065f + 0.05f * sway) * Mth.PI, tailTurn = (0.265f + 0.1f * sway) * Mth.PI;
			float yaw = headYaw * Mth.DEG_TO_RAD, pitch = headPitch * Mth.DEG_TO_RAD;
			// what the gesture adds: every head's pitch, the side heads' splay, the ribs, a twist and a roll of the whole body
			float nod = 0, splay = 0, flare = 0, twist = 0, roll = 0, shake = 0;
			byte mood = boss == null ? MetaWither.MOOD_IDLE : boss.mood();
			if (mood == MetaWither.MOOD_STAGGER) {
				nod += 0.65f;
				flare += 0.25f;
				roll += Mth.sin(age * 0.15f) * 0.12f;
			} else if (mood == MetaWither.MOOD_LAST_LIGHT) {
				nod -= 0.5f;
				shake += 0.03f;
			}
			if (boss != null && boss.gesture != MetaWither.NONE) {
				float p = boss.gestureProgress(partial), at = boss.gestureAge(partial);
				float bell = Mth.sin(p * Mth.PI), hold = Math.min(1f, p * 6f) * Math.min(1f, (1f - p) * 6f);
				switch (boss.gesture) {
					case MetaWither.VOLLEY -> {
						// rear back, then snap forward as the skulls go
						nod += p < 0.35f ? -0.55f * (p / 0.35f) : p < 0.5f ? Mth.lerp((p - 0.35f) / 0.15f, -0.55f, 0.4f) : 0.4f * (1f - (p - 0.5f) / 0.5f);
						flare -= 0.12f * bell;
					}
					case MetaWither.SLASH -> {
						twist += Mth.sin(p * Mth.TWO_PI) * 0.7f;
						nod += 0.25f * bell;
					}
					case MetaWither.BEAM -> {
						nod += 0.75f * hold;
						flare += 0.2f * hold;
						shake += 0.02f * hold;
					}
					case MetaWither.COMET -> {
						nod -= 0.95f * hold;
						splay += 0.25f * hold;
					}
					case MetaWither.ROAR -> {
						nod -= 0.7f * bell;
						splay += 0.55f * bell;
						flare -= 0.3f * bell;
						shake += 0.07f * bell;
					}
					case MetaWither.SPLIT -> {
						nod -= 0.4f * bell;
						roll += Mth.sin(at * 2.6f) * 0.12f * bell;
						shake += 0.05f * bell;
					}
					case MetaWither.TRANSFORM -> {
						// curls up on itself, then throws itself open
						float curl = p < 0.5f ? Mth.sin(p * Mth.PI) : 0, open = p < 0.5f ? 0 : Mth.sin((p - 0.5f) * Mth.TWO_PI * 0.5f);
						nod += 0.9f * curl - 0.85f * open;
						flare += 0.35f * curl - 0.35f * open;
						splay += 0.6f * open;
						shake += 0.03f + 0.07f * open;
					}
					case MetaWither.DEATH -> {
						float gone = Math.min(1f, at / 120f);
						nod -= 1.0f * gone;
						splay += 0.5f * gone;
						roll += Mth.sin(at * 0.07f) * 0.25f * gone;
						shake += 0.03f + 0.09f * gone;
					}
					case MetaWither.NOVA_CHARGE -> {
						float wound = Math.min(1f, at / 60f);
						nod += 0.7f * p;
						flare += 0.3f * p;
						shake += 0.02f + 0.06f * wound;
					}
					case MetaWither.NOVA_RELEASE -> {
						nod -= 0.95f * bell;
						splay += 0.6f * bell;
						flare -= 0.35f * bell;
						shake += 0.08f * bell;
					}
					default -> {
					}
				}
			}
			float jx = shake == 0 ? 0 : Mth.sin(age * 2.3f) * shake, jy = shake == 0 ? 0 : Mth.cos(age * 2.9f) * shake;
			root.xRot = jx * 0.5f;
			root.yRot = twist;
			root.zRot = roll + jy * 0.5f;
			ribcage.xRot = ribs + flare;
			tail.setPos(-2.0f, 6.9f + Mth.cos(ribcage.xRot) * 10.0f, -0.5f + Mth.sin(ribcage.xRot) * 10.0f);
			tail.xRot = tailTurn + flare * 1.4f;
			centerHead.yRot = yaw + jy;
			centerHead.xRot = pitch + nod + jx;
			// the side heads follow the middle one loosely, each with a will of its own
			rightHead.yRot = yaw * 0.6f - splay + Mth.sin(age * 0.07f + 1.3f) * 0.16f - jy;
			rightHead.xRot = pitch * 0.6f + nod * 0.85f + Mth.cos(age * 0.09f + 0.4f) * 0.09f + jx;
			leftHead.yRot = yaw * 0.6f + splay + Mth.sin(age * 0.06f + 3.1f) * 0.16f + jy;
			leftHead.xRot = pitch * 0.6f + nod * 0.85f + Mth.cos(age * 0.08f + 2.2f) * 0.09f - jx;
		}

		/**
		 * Draw it once more over itself: its cracks at this health, then its eyes, both as bright as they can be. A shader
		 * pack makes what it likes of anything that glows (BSL: white, on a white skin), so under one the cracks are paint,
		 * lit like the skin they're on, and the eyes glow only as much as the setting says.
		 */
		void overlays(PoseStack pose, MultiBufferSource buffers, float hp) {
			ResourceLocation cracks = Remix.cracks(Remix.crackStage(hp));
			if (cracks != null && ClientConfig.shaderPack()) {
				renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(cracks)), lit(), OverlayTexture.NO_OVERLAY);
			} else if (cracks != null) {
				renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(cracks)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
			}
			ResourceLocation eyes = Remix.witherEyes();
			if (eyes != null) {
				float glow = ClientConfig.glow();
				renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(eyes)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
						FastColor.ARGB32.colorFromFloat(1f, glow, glow, glow));
			}
		}
	}

	/** The boss's health as the client knows it (the fight's own number when there is one; the bar's otherwise). */
	private static float bossHealth(MetaWither entity) {
		Net.FightState s = ClientFight.state;
		return s.active() && s.bossId() == entity.getId() ? s.hp() : entity.getHealth() / Math.max(1f, entity.getMaxHealth());
	}

	/** The Wither is drawn at twice its model's size; the boss is one and a half Withers. */
	private static final float WITHER_SCALE = 3.0f;

	static final class Wither extends MobRenderer<MetaWither, WitherModel<MetaWither>> {
		Wither(EntityRendererProvider.Context context) {
			super(context, new WitherModel<>(context.bakeLayer(ModelLayers.WITHER)), 1.6f);
			addLayer(new RenderLayer<>(this) {
				@Override
				public void render(PoseStack pose, MultiBufferSource buffers, int light, MetaWither entity, float limbSwing, float limbSwingAmount,
								   float partialTick, float age, float headYaw, float headPitch) {
					getParentModel().overlays(pose, buffers, bossHealth(entity));
				}
			});
		}

		@Override
		protected void scale(MetaWither entity, PoseStack pose, float partialTick) {
			pose.scale(WITHER_SCALE, WITHER_SCALE, WITHER_SCALE);
		}

		@Override
		protected float getFlipDegrees(MetaWither entity) {
			return 0; // it doesn't keel over: the fight plays its death
		}

		@Override
		protected int getBlockLightLevel(MetaWither entity, BlockPos pos) {
			return bright();
		}

		@Override
		public ResourceLocation getTextureLocation(MetaWither entity) {
			return Remix.wither();
		}
	}

	/** A Mirror illusion: the same model in the same skin, as cracked as the real one. It isn't alive, so it's posed by hand. */
	static final class Illusion extends EntityRenderer<MetaIllusion> {
		private final WitherModel<MetaIllusion> model;

		Illusion(EntityRendererProvider.Context context) {
			super(context);
			model = new WitherModel<>(context.bakeLayer(ModelLayers.WITHER));
			shadowRadius = 1.6f;
		}

		@Override
		public void render(MetaIllusion entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
			pose.pushPose();
			pose.mulPose(Axis.YP.rotationDegrees(180f - Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
			float size = WITHER_SCALE * entity.size(); // as big as the real one (bossScale)
			pose.scale(-size, -size, size);
			pose.translate(0f, -1.501f, 0f);
			model.pose(entity.tickCount + partialTick + entity.getId() * 13, 0, 8, null, partialTick);
			model.renderToBuffer(pose, buffers.getBuffer(model.renderType(Remix.wither())), lit(), OverlayTexture.NO_OVERLAY);
			model.overlays(pose, buffers, ClientFight.state.active() ? ClientFight.state.hp() : 1f);
			pose.popPose();
			super.render(entity, yaw, partialTick, pose, buffers, light);
		}

		@Override
		protected int getBlockLightLevel(MetaIllusion entity, BlockPos pos) {
			return bright();
		}

		@Override
		public ResourceLocation getTextureLocation(MetaIllusion entity) {
			return Remix.wither();
		}
	}

	static final class Halo extends GeoEntityRenderer<SunderedHalo> {
		Halo(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<>(Metacelestial.id("sundered_halo")));
			addRenderLayer(new AutoGlowingGeoLayer<>(this));
		}

		@Override
		protected int getBlockLightLevel(SunderedHalo entity, BlockPos pos) {
			return bright();
		}
	}

	static final class Ritual extends GeoEntityRenderer<EggRitualEntity> {
		Ritual(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<>(Metacelestial.id("egg_ritual")));
		}

		@Override
		public void render(EggRitualEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
			if (entity.eggVisible()) { // after the dive it's inside the Wither's head
				super.render(entity, yaw, partialTick, pose, buffers, light);
			}
		}

		@Override
		protected int getBlockLightLevel(EggRitualEntity entity, BlockPos pos) {
			return bright();
		}
	}

	/**
	 * Every skull the fight throws: the game's own wither skull, bigger, in the two skins the game has for it. The ones
	 * you can break (Ossified) wear the pale one of the game's blue skulls, the ones you can't (Void) the black one, and a
	 * comet is a huge black one. Their outline, which is what tells them apart from far off, is WorldFx's (skullOutline):
	 * it needs to know how big a skull is drawn and which way it is turned, so that is worked out here for both.
	 */
	static final class Skull extends EntityRenderer<MetaSkull> {
		private static final ResourceLocation BLACK = ResourceLocation.withDefaultNamespace("textures/entity/wither/wither.png");
		private static final ResourceLocation PALE = ResourceLocation.withDefaultNamespace("textures/entity/wither/wither_invulnerable.png");
		private final SkullModel model;

		/** How many times the game's skull (half a block) it is drawn: by how big the settings make it to hit (skulls.size, skulls.cometSize). */
		static float scale(MetaSkull entity) {
			return entity.kind() == MetaSkull.COMET ? 4.2f * entity.getBbWidth() / 2.6f : 1.5f * entity.getBbWidth() / 0.9f;
		}

		/** Its turn round the upright, in degrees as the skull model counts them. */
		static float yaw(MetaSkull entity, float partialTick) {
			// the entity looks along its flight; vanilla's skull model counts its angles the other way round
			float y = Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot()) + 180f;
			if (entity.kind() == MetaSkull.OSSIFIED) {
				// slightly wobbly, like something that might fall apart
				y += Mth.sin((entity.tickCount + partialTick) * 0.7f + entity.getId()) * 6f;
			}
			return y;
		}

		/** Its nod, the same way. */
		static float pitch(MetaSkull entity, float partialTick) {
			return -Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
		}

		Skull(EntityRendererProvider.Context context) {
			super(context);
			model = new SkullModel(context.bakeLayer(ModelLayers.WITHER_SKULL));
		}

		@Override
		protected int getBlockLightLevel(MetaSkull entity, BlockPos pos) {
			return bright();
		}

		@Override
		public void render(MetaSkull entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
			float scale = scale(entity);
			pose.pushPose();
			// the model is half a block tall and stands on the ground: put its middle on the entity's middle
			pose.translate(0, entity.getBbHeight() / 2 - 0.25f * scale, 0);
			pose.scale(-scale, -scale, scale);
			model.setupAnim(0, yaw(entity, partialTick), pitch(entity, partialTick));
			VertexConsumer buffer = buffers.getBuffer(model.renderType(getTextureLocation(entity)));
			model.renderToBuffer(pose, buffer, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
			super.render(entity, yaw, partialTick, pose, buffers, light);
		}

		@Override
		public ResourceLocation getTextureLocation(MetaSkull entity) {
			return entity.kind() == MetaSkull.OSSIFIED ? PALE : BLACK;
		}
	}

	/** A meta-moth is a Vex in another skin. */
	static final class Moth extends MobRenderer<Vex, VexModel> {
		private static final ResourceLocation TEXTURE = Metacelestial.id("textures/entity/meta_moth.png");

		Moth(EntityRendererProvider.Context context) {
			super(context, new VexModel(context.bakeLayer(ModelLayers.VEX)), 0.3f);
		}

		@Override
		protected int getBlockLightLevel(Vex entity, BlockPos pos) {
			return bright();
		}

		@Override
		public ResourceLocation getTextureLocation(Vex entity) {
			return TEXTURE;
		}
	}

	/** A Fallen Cherub is a skeleton's shape, rotted white, with wings: the elytra's two halves, whitened, spread and beating. */
	static final class Cherub extends HumanoidMobRenderer<FallenCherub, HumanoidModel<FallenCherub>> {
		private static final ResourceLocation TEXTURE = Metacelestial.id("textures/entity/fallen_cherub.png");

		Cherub(EntityRendererProvider.Context context) {
			super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.SKELETON)), 0.4f);
			ModelPart elytra = context.bakeLayer(ModelLayers.ELYTRA);
			ModelPart left = elytra.getChild("left_wing"), right = elytra.getChild("right_wing");
			addLayer(new RenderLayer<>(this) {
				@Override
				public void render(PoseStack pose, MultiBufferSource buffers, int light, FallenCherub entity, float limbSwing, float limbSwingAmount,
								   float partialTick, float age, float headYaw, float headPitch) {
					// held out to the sides and beating, each cherub in its own time
					float beat = Mth.sin(age * 0.42f + entity.getId() * 1.7f);
					left.xRot = 0.32f + 0.08f * beat;
					left.yRot = 0.12f;
					left.zRot = -(1.2f + 0.42f * beat);
					right.xRot = left.xRot;
					right.yRot = -left.yRot;
					right.zRot = -left.zRot;
					pose.pushPose();
					pose.translate(0f, 0f, 0.125f);
					VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(Remix.wings()));
					left.render(pose, buffer, lit(), OverlayTexture.NO_OVERLAY);
					right.render(pose, buffer, lit(), OverlayTexture.NO_OVERLAY);
					pose.popPose();
				}
			});
		}

		@Override
		protected int getBlockLightLevel(FallenCherub entity, BlockPos pos) {
			return bright();
		}

		@Override
		public ResourceLocation getTextureLocation(FallenCherub entity) {
			return TEXTURE;
		}
	}

	/** A wither skeleton's shape that holds its arms up like one when it's after somebody. */
	static final class StarModel extends HumanoidModel<DyingStar> {
		StarModel(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(DyingStar entity, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch) {
			super.setupAnim(entity, limbSwing, limbSwingAmount, age, headYaw, headPitch);
			if (entity.isAggressive()) {
				AnimationUtils.swingWeaponDown(rightArm, leftArm, entity, attackTime, age);
			}
		}
	}

	/**
	 * A Dying Star: the wither skeleton as the game paints it, as tall as one, with its stone sword. The sword isn't an
	 * item: it's the stone sword's picture drawn as a thin slab where a held item would be.
	 */
	static final class Star extends HumanoidMobRenderer<DyingStar, StarModel> {
		private static final ResourceLocation SKIN = ResourceLocation.withDefaultNamespace("textures/entity/skeleton/wither_skeleton.png");
		private static final ResourceLocation SWORD = ResourceLocation.withDefaultNamespace("textures/item/stone_sword.png");

		Star(EntityRendererProvider.Context context) {
			super(context, new StarModel(context.bakeLayer(ModelLayers.WITHER_SKELETON)), 0.5f);
			addLayer(new RenderLayer<>(this) {
				@Override
				public void render(PoseStack pose, MultiBufferSource buffers, int light, DyingStar entity, float limbSwing, float limbSwingAmount,
								   float partialTick, float age, float headYaw, float headPitch) {
					pose.pushPose();
					// where the game puts something held in the right hand...
					getParentModel().translateToHand(HumanoidArm.RIGHT, pose);
					pose.mulPose(Axis.XP.rotationDegrees(-90f));
					pose.mulPose(Axis.YP.rotationDegrees(180f));
					pose.translate(1 / 16f, 0.125f, -0.625f);
					// ...and how a sword's model says it's held
					pose.translate(0f, 4f / 16f, 0.5f / 16f);
					pose.mulPose(new Quaternionf().rotationXYZ(0f, -90f * Mth.DEG_TO_RAD, 55f * Mth.DEG_TO_RAD));
					pose.scale(0.85f, 0.85f, 0.85f);
					pose.translate(-0.5f, -0.5f, -0.5f);
					VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(SWORD));
					PoseStack.Pose at = pose.last();
					int lit = lit();
					// a sixteenth of a block thick, in slices
					for (int i = 0; i < 5; i++) {
						float z = (7.5f + i * 0.25f) / 16f;
						buffer.addVertex(at, 0, 0, z).setColor(-1).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit).setNormal(at, 0, 0, 1);
						buffer.addVertex(at, 1, 0, z).setColor(-1).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit).setNormal(at, 0, 0, 1);
						buffer.addVertex(at, 1, 1, z).setColor(-1).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit).setNormal(at, 0, 0, 1);
						buffer.addVertex(at, 0, 1, z).setColor(-1).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit).setNormal(at, 0, 0, 1);
					}
					pose.popPose();
				}
			});
		}

		@Override
		protected void scale(DyingStar entity, PoseStack pose, float partialTick) {
			pose.scale(1.2f, 1.2f, 1.2f);
		}

		@Override
		protected int getBlockLightLevel(DyingStar entity, BlockPos pos) {
			return bright();
		}

		@Override
		public ResourceLocation getTextureLocation(DyingStar entity) {
			return SKIN;
		}
	}

	/** The egg block is an ordinary model; this only tells WorldFx where one is, so it can draw the rings. */
	static final class Egg implements BlockEntityRenderer<MetaEggBlockEntity> {
		Egg(BlockEntityRendererProvider.Context context) {
		}

		@Override
		public void render(MetaEggBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
			if (be.getLevel() == Minecraft.getInstance().level && WorldFx.eggs.size() < 256) {
				WorldFx.eggs.add(be);
			}
		}

		@Override
		public AABB getRenderBoundingBox(MetaEggBlockEntity be) {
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
