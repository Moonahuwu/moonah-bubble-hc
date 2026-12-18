package moonahmc.metacelestial.boss;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.level.Level;

/** A meta-moth: a weak, pale thing that flits at you while you're busy with the orrery. A Vex in all but looks. */
public final class MetaMoth extends Vex {
	public MetaMoth(EntityType<? extends MetaMoth> type, Level level) {
		super(type, level);
		xpReward = 1;
	}

	/** The experience it leaves (moths.xp). */
	void xp(int points) {
		xpReward = points;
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
