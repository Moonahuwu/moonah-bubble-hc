package moonahmc.metacelestial.world;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.boss.AnomalyEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The Unstable Nucleophilic Anomaly: four bone particles in a 2x2, which is what people try first. It does what the
 * Calcified Nucleoagglomerate does, only much weaker: use it and a small flickering anomaly appears where you stand,
 * with an inversion field 5 blocks round it for 10 seconds (the block's is 14 blocks for 40). It can't be turned back
 * into particles or made bigger. Not useless, just a bad trade.
 */
public final class AnomalyItem extends Item {
	public AnomalyItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!level.isClientSide) {
			AnomalyEntity a = new AnomalyEntity(Content.ANOMALY_FIELD.get(), level);
			a.setPos(player.getX(), player.getY() + 1.0, player.getZ());
			level.addFreshEntity(a);
			level.playSound(null, player.blockPosition(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.9f, 1.7f);
			player.awardStat(Stats.ITEM_USED.get(this));
		}
		stack.consume(1, player);
		int wait = (int) Math.round(moonahmc.metacelestial.Metacelestial.cfg(level).anomalyCooldownSeconds * 20);
		if (wait > 0) {
			player.getCooldowns().addCooldown(this, wait);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("item.metacelestial.unstable_nucleophilic_anomaly.tip1").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		tooltip.add(Component.translatable("item.metacelestial.unstable_nucleophilic_anomaly.tip2").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
	}
}
