package moonahmc.saprocelestial.world;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * A Nucleophilic Bone Particle (an item, nothing to do with Minecraft's particle effects): what an Ossified Skull can
 * leave when a player breaks it. It drifts up towards the black hole until someone picks it up (see
 * boss/BoneParticles). Four in a square make the Unstable Anomaly; nine in a crafting table make the Calcified
 * Nucleoagglomerate, the real answer to phase 7.
 */
public final class BoneParticleItem extends Item {
	public BoneParticleItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("item.saprocelestial.nucleophilic_bone_particle.tip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
	}
}
