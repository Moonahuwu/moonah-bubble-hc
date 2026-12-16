package moonahmc.saprocelestial.boss;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.level.Level;

/** A sapro-moth: a weak, pale thing that flits at you while you're busy with the orrery. A Vex in all but looks. */
public final class SaproMoth extends Vex {
	public SaproMoth(EntityType<? extends SaproMoth> type, Level level) {
		super(type, level);
		xpReward = 1;
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide && tickCount % 20 == 0 && Fight.get() == null) {
			discard(); // they belong to the fight
		}
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.BAT_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.BAT_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.BAT_DEATH;
	}
}
