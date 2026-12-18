package moonahmc.bubble.client;

import com.mojang.blaze3d.vertex.PoseStack;
import moonahmc.bubble.ModContent;
import moonahmc.bubble.Tuffium;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/**
 * The molten cracks, visor and core on TUFFium armour, drawn again on top at full brightness (the "eyes" render type,
 * like a spider's eyes: glows in the dark, and shader packs treat it as emissive). Some armour: a dim steady glow.
 * The whole set (Molten Core): bright, pulsing from orange to deep red, the pulse running a little ahead on the
 * upper pieces.
 */
final class TuffiumGlowLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
	private static final ResourceLocation GLOW_1 = ResourceLocation.fromNamespaceAndPath(moonahmc.bubble.Bubble.MOD_ID,
			"textures/models/armor/tuffium_layer_1_glow.png");
	private static final ResourceLocation GLOW_2 = ResourceLocation.fromNamespaceAndPath(moonahmc.bubble.Bubble.MOD_ID,
			"textures/models/armor/tuffium_layer_2_glow.png");
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private final HumanoidModel<T> inner, outer;

	TuffiumGlowLayer(RenderLayerParent<T, M> parent, HumanoidModel<T> inner, HumanoidModel<T> outer) {
		super(parent);
		this.inner = inner;
		this.outer = outer;
	}

	private static boolean tuffium(ItemStack s) {
		return s.getItem() instanceof ArmorItem a && a.getMaterial().is(ModContent.TUFFIUM_ARMOR.getKey());
	}

	@Override
	public void render(PoseStack pose, MultiBufferSource buffers, int light, T e, float limbSwing, float limbAmount, float partialTick,
			float age, float headYaw, float headPitch) {
		if (e.isInvisible()) {
			return;
		}
		boolean any = false;
		for (EquipmentSlot slot : SLOTS) {
			any |= tuffium(e.getItemBySlot(slot));
		}
		if (!any) {
			return;
		}
		boolean full = Tuffium.pieces(e) == 4;
		float time = (e.tickCount + partialTick) / 20f;
		for (int i = 0; i < SLOTS.length; i++) {
			EquipmentSlot slot = SLOTS[i];
			if (!tuffium(e.getItemBySlot(slot))) {
				continue;
			}
			HumanoidModel<T> model = slot == EquipmentSlot.LEGS ? inner : outer;
			getParentModel().copyPropertiesTo(model);
			model.setAllVisible(false);
			switch (slot) {
				case HEAD -> {
					model.head.visible = true;
					model.hat.visible = true;
				}
				case CHEST -> {
					model.body.visible = true;
					model.rightArm.visible = true;
					model.leftArm.visible = true;
				}
				case LEGS -> {
					model.body.visible = true;
					model.rightLeg.visible = true;
					model.leftLeg.visible = true;
				}
				default -> {
					model.rightLeg.visible = true;
					model.leftLeg.visible = true;
				}
			}
			int color;
			if (full) {
				// pulse, running down the body from the helmet
				double t = (Math.sin((time - i * 0.12) * Math.PI * 2 / 2.4) + 1) / 2;
				float bright = 0.75f + 0.25f * (float) Math.sin((time - i * 0.12) * 5.0);
				int r = (int) ((255 - t * 70) * bright), g = (int) ((150 - t * 125) * bright), b = (int) ((50 - t * 30) * bright);
				color = 0xFF000000 | Mth.clamp(r, 0, 255) << 16 | Mth.clamp(g, 0, 255) << 8 | Mth.clamp(b, 0, 255);
			} else {
				color = 0xFF6A2A0C; // a dim ember
			}
			var buffer = buffers.getBuffer(RenderType.eyes(slot == EquipmentSlot.LEGS ? GLOW_2 : GLOW_1));
			model.renderToBuffer(pose, buffer, 0xF000F0, OverlayTexture.NO_OVERLAY, color);
		}
	}
}
