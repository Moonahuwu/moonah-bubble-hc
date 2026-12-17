package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** The casino's items (see {@link Casino}): Table Chips, scratch cards, and the four table items you arm with a right-click. */
public final class CasinoItem extends Item {
	private final String kind;

	public CasinoItem(String kind, Properties props) {
		super(props);
		this.kind = kind;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (kind.equals("chip")) {
			return InteractionResultHolder.pass(stack);
		}
		if (!level.isClientSide && player instanceof ServerPlayer p) {
			boolean used = kind.equals("scratch") ? Casino.scratch(p) : Casino.arm(p, kind);
			if (used) {
				stack.consume(1, player);
			}
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
		switch (kind) {
			case "chip" -> {
				lines.add(Component.literal("Worth " + Casino.shownChipValue + " Strange Matter at the live table").withStyle(ChatFormatting.GOLD));
				lines.add(Component.literal("Spent before your Strange Matter when you bet").withStyle(ChatFormatting.GRAY));
				lines.add(Component.literal("Also pays for a slot machine pull. Can't be sold.").withStyle(ChatFormatting.DARK_GRAY));
			}
			case "scratch" -> lines.add(Component.literal("Right-click to scratch: three of a kind wins").withStyle(ChatFormatting.GRAY));
			case "loaded_dice" -> lines.add(Component.literal("Right-click to arm: your next roulette bet pays double if it wins").withStyle(ChatFormatting.GRAY));
			case "crash_shield" -> lines.add(Component.literal("Right-click to arm: your next Crash bet comes back if it crashes on you").withStyle(ChatFormatting.GRAY));
			case "plinko_magnet" -> lines.add(Component.literal("Right-click to arm: your next Plinko ball leans to the edges").withStyle(ChatFormatting.GRAY));
			case "second_chance" -> lines.add(Component.literal("Right-click to arm: takes back your next blackjack bust").withStyle(ChatFormatting.GRAY));
			default -> {
			}
		}
		if (!kind.equals("chip") && !kind.equals("scratch")) {
			lines.add(Component.literal("Live table: Shop › Gamble").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
