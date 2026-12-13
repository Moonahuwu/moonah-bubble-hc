package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.EffectCures;

import java.util.ArrayList;
import java.util.List;

/**
 * Dispel Magic: a one-use item that cleans you up. It takes off
 * <ul>
 * <li>every bad potion effect milk would cure (your good ones stay, which milk wouldn't leave you);</li>
 * <li>the TUFF Witch's curse. It's the one item that works while you're Cursed (see {@link Cursed});</li>
 * <li>everything the wheel has put on you: its potion effects (good or bad), upside down, ice ground, and every timed
 * status that's running (meteor rain, butterfingers, tiny or giant...) for as long as that one lasts. The others keep
 * theirs. The two that only pay out (Double Strange Matter, Midas touch) are left alone, and so is Fragile mode, which
 * is one switch for the whole server.</li>
 * </ul>
 * It doesn't touch run rules (Glass cannon, UHC mode...): those are the run, not an effect on you.
 */
public final class DispelMagicItem extends Item {
	public DispelMagicItem(Properties props) {
		super(props);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level.isClientSide || !(player instanceof ServerPlayer p)) {
			return InteractionResultHolder.success(stack);
		}
		List<String> gone = new ArrayList<>();
		int cured = 0;
		boolean curse = false;
		for (MobEffectInstance e : new ArrayList<>(p.getActiveEffects())) {
			boolean theCurse = e.getEffect().value() == ModContent.CURSED.get();
			boolean bad = e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL && e.getCures().contains(EffectCures.MILK);
			if ((theCurse || bad) && p.removeEffect(e.getEffect())) {
				if (theCurse) {
					curse = true;
				} else {
					cured++;
				}
			}
		}
		if (curse) {
			gone.add("the curse");
		}
		if (cured > 0) {
			gone.add(cured == 1 ? "1 bad effect" : cured + " bad effects");
		}
		gone.addAll(Wheel.dispel(p));
		if (gone.isEmpty()) {
			p.displayClientMessage(Component.literal("There's nothing on you to dispel.").withStyle(ChatFormatting.GRAY), true);
			return InteractionResultHolder.fail(stack);
		}
		p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 40, 0.4, 0.8, 0.4, 0.08);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, SoundSource.PLAYERS, 0.8f, 1.6f);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1f, 1.4f);
		p.sendSystemMessage(Component.literal("✦ Dispelled: ").withStyle(ChatFormatting.AQUA)
				.append(Component.literal(String.join(", ", gone)).withStyle(ChatFormatting.WHITE)));
		p.getCooldowns().addCooldown(this, 20);
		stack.consume(1, p);
		return InteractionResultHolder.consume(stack);
	}
}
