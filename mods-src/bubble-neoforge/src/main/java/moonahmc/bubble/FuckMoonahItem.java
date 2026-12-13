package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Fuck Moonah: a one-use item. Every one of Bubble's own bosses that's about (the TUFF Witch, Aura Man: see
 * {@link Bosses#OWN}) drops dead on the spot, for real (Aura Man doesn't get to come back), with the kill going to
 * whoever used it, so the usual boss rewards are paid. And the player called creeperkiller704, if they're on, is flung
 * about 5 blocks in a random direction as a ragdoll (just thrown, without Sable Ragdolls).
 */
public final class FuckMoonahItem extends Item {
	/** Who gets flung. */
	static final String TARGET = "creeperkiller704";
	/** About how far, in blocks. */
	static final double FLING = 5;

	public FuckMoonahItem(Properties props) {
		super(props);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level.isClientSide || !(player instanceof ServerPlayer p)) {
			return InteractionResultHolder.success(stack);
		}
		// found first, killed after: a death can add or remove entities while the world is being gone through
		List<LivingEntity> bosses = new ArrayList<>();
		for (ServerLevel world : p.server.getAllLevels()) {
			for (Entity e : world.getAllEntities()) {
				if (e instanceof LivingEntity le && le.isAlive() && Bosses.OWN.contains(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString())) {
					bosses.add(le);
				}
			}
		}
		ServerPlayer moonah = p.server.getPlayerList().getPlayerByName(TARGET);
		boolean flung = moonah != null && moonah.isAlive() && !moonah.isSpectator() && fling(moonah);
		if (bosses.isEmpty() && !flung) {
			p.displayClientMessage(Component.literal("No bosses about, and no " + TARGET + " to throw.").withStyle(ChatFormatting.GRAY), true);
			return InteractionResultHolder.fail(stack);
		}
		for (LivingEntity boss : bosses) {
			if (boss.level() instanceof ServerLevel world) {
				world.sendParticles(ParticleTypes.EXPLOSION, boss.getX(), boss.getY() + 1, boss.getZ(), 3, 0.3, 0.5, 0.3, 0);
				world.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1f, 1.3f);
			}
			// a kill nothing shrugs off (Resistance, Aura Man's first death), credited to whoever used it
			boss.hurt(new DamageSource(boss.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.GENERIC_KILL), p),
					Float.MAX_VALUE);
		}
		var msg = Component.literal("💢 ").withStyle(ChatFormatting.RED).append(p.getDisplayName())
				.append(Component.literal(" said it: Fuck Moonah.").withStyle(ChatFormatting.RED));
		if (!bosses.isEmpty()) {
			msg.append(Component.literal(" " + bosses.size() + (bosses.size() == 1 ? " boss" : " bosses") + " dropped dead.").withStyle(ChatFormatting.GRAY));
		}
		if (flung) {
			msg.append(Component.literal(" " + moonah.getGameProfile().getName() + " went flying.").withStyle(ChatFormatting.GRAY));
		}
		p.server.getPlayerList().broadcastSystemMessage(msg, false);
		p.getCooldowns().addCooldown(this, 20);
		stack.consume(1, p);
		return InteractionResultHolder.consume(stack);
	}

	/** Thrown about 5 blocks, a random way: as a ragdoll when Sable Ragdolls is there, just launched otherwise. */
	private static boolean fling(ServerPlayer who) {
		double a = who.getRandom().nextDouble() * Math.PI * 2;
		if (!Ragdolls.fling(who, a, FLING)) {
			if (who.isPassenger()) {
				who.stopRiding();
			}
			// blocks per tick: about 5 blocks out by the time they land
			who.setDeltaMovement(new Vec3(Math.cos(a) * 0.75, 0.5, Math.sin(a) * 0.75));
			who.hurtMarked = true;
		}
		who.serverLevel().playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1f, 0.7f);
		return true;
	}
}
