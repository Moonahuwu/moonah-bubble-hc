package moonahmc.saprocelestial.boss;

import moonahmc.saprocelestial.world.Arena;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A Fallen Cherub: a rotting white winged skeleton. It circles a player a few blocks up and fires a slow bolt every few
 * seconds (an Ossified one, so it can be shot down, but it drops nothing). Little health; fun to shoot.
 */
public final class FallenCherub extends Monster {
	private double orbit;
	private int fireIn = 50;

	public FallenCherub(EntityType<? extends FallenCherub> type, Level level) {
		super(type, level);
		setNoGravity(true);
		xpReward = 3;
		orbit = random.nextDouble() * Math.PI * 2;
		if (!level.isClientSide) {
			setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA)); // its wings
			setDropChance(EquipmentSlot.CHEST, 0f);
		}
	}

	@Override
	protected void registerGoals() {
	}

	@Override
	protected void customServerAiStep() {
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		if (tickCount % 20 == 0 && Fight.get() == null) {
			discard();
			return;
		}
		Player target = level.getNearestPlayer(getX(), getY(), getZ(), 96, e -> e instanceof Player p && !p.isCreative() && !p.isSpectator());
		if (target == null) {
			setDeltaMovement(getDeltaMovement().scale(0.9));
			return;
		}
		setTarget(target);
		orbit += 0.02;
		Vec3 want = new Vec3(target.getX() + Math.cos(orbit) * 11, Math.max(Arena.SURFACE + 4, target.getY() + 5 + Math.sin(orbit * 2.3) * 1.5),
				target.getZ() + Math.sin(orbit) * 11);
		Vec3 to = want.subtract(position());
		double d = to.length();
		if (d > 0.5) {
			setDeltaMovement(getDeltaMovement().add(to.scale(Math.min(0.045, d * 0.01) / d)));
		}
		getLookControl().setLookAt(target, 30, 30);
		float yaw = (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(target.getZ() - getZ(), target.getX() - getX())) - 90);
		setYRot(yaw);
		yBodyRot = yaw;
		if (--fireIn <= 0 && distanceToSqr(target) < 40 * 40 && hasLineOfSight(target)) {
			fireIn = 55 + random.nextInt(30);
			Vec3 from = getEyePosition();
			Vec3 aim = target.getBoundingBox().getCenter().subtract(from).normalize();
			SaproSkull bolt = SaproSkull.shoot(level, SaproSkull.OSSIFIED, from.add(aim.scale(0.8)), aim.scale(0.38), 140, 0.08);
			bolt.drops = false;
			swing(net.minecraft.world.InteractionHand.MAIN_HAND);
			level.playSound(null, blockPosition(), SoundEvents.SKELETON_SHOOT, SoundSource.HOSTILE, 0.9f, 0.6f);
		}
	}

	@Override
	public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void checkFallDamage(double y, boolean onGround, net.minecraft.world.level.block.state.BlockState state, net.minecraft.core.BlockPos pos) {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.STRAY_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.SKELETON_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.SKELETON_DEATH;
	}
}
