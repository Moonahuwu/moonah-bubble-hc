package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.MetaConfig;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A Fallen Cherub: a rotting white winged skeleton. It circles a player a few blocks up and fires a slow bolt every few
 * seconds (an Ossified one, so it can be shot down, but it drops nothing). Little health; fun to shoot.
 * <p>
 * It flies by its own rules (see travel): no gravity, no gliding, just a pull toward where it wants to be. With nobody
 * it can hurt in reach it circles whoever is there (a player in creative mode too), and with nobody at all, the boss.
 */
public final class FallenCherub extends Monster {
	private double orbit;
	private int fireIn = 50;

	public FallenCherub(EntityType<? extends FallenCherub> type, Level level) {
		super(type, level);
		setNoGravity(true);
		xpReward = 3;
		orbit = random.nextDouble() * Math.PI * 2; // its wings are the renderer's: it wears nothing
	}

	/** The experience it leaves (cherubs.xp). */
	void xp(int points) {
		xpReward = points;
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
		Player target = level.getNearestPlayer(getX(), getY(), getZ(), 128, e -> e instanceof Player p && !p.isCreative() && !p.isSpectator());
		if (target == null) {
			// nobody it can hurt: it still flies, round whoever is here to watch
			target = level.getNearestPlayer(getX(), getY(), getZ(), 128, e -> !e.isSpectator());
		}
		orbit += 0.02;
		if (target == null) {
			setTarget(null);
			Fight f = Fight.get();
			Vec3 c = f != null && f.boss != null ? f.boss.center() : position();
			fly(new Vec3(c.x + Math.cos(orbit) * 14, Math.max(Arena.SURFACE + 4, c.y + 4 + Math.sin(orbit * 2.3) * 2), c.z + Math.sin(orbit) * 14));
			return;
		}
		setTarget(target);
		double out = Metacelestial.config.cherubs.orbitRadius, up = Metacelestial.config.cherubs.orbitHeight;
		fly(new Vec3(target.getX() + Math.cos(orbit) * out, Math.max(Arena.SURFACE + 4, target.getY() + up + Math.sin(orbit * 2.3) * 1.5),
				target.getZ() + Math.sin(orbit) * out));
		getLookControl().setLookAt(target, 30, 30);
		float yaw = (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(target.getZ() - getZ(), target.getX() - getX())) - 90);
		setYRot(yaw);
		yBodyRot = yaw;
		MetaConfig.Cherubs c = Metacelestial.config.cherubs;
		if (--fireIn <= 0 && distanceToSqr(target) < c.fireRange * c.fireRange && hasLineOfSight(target)) {
			int min = MetaConfig.ticks(c.fireMinSeconds), max = MetaConfig.ticks(c.fireMaxSeconds);
			fireIn = min + random.nextInt(Math.max(1, max - min + 1));
			Vec3 from = getEyePosition();
			Vec3 aim = target.getBoundingBox().getCenter().subtract(from).normalize();
			MetaSkull bolt = MetaSkull.shoot(level, MetaSkull.OSSIFIED, from.add(aim.scale(0.8)), aim.scale(c.boltSpeed / 20), MetaConfig.ticks(c.boltLifeSeconds),
					c.boltDamagePct / 100);
			bolt.drops = false;
			swing(net.minecraft.world.InteractionHand.MAIN_HAND);
			level.playSound(null, blockPosition(), SoundEvents.SKELETON_SHOOT, SoundSource.HOSTILE, 0.9f, 0.6f);
		}
	}

	/** A pull toward this point: quick when it's far, easing in when it's near. */
	private void fly(Vec3 want) {
		Vec3 to = want.subtract(position());
		double d = to.length();
		if (d > 0.5) {
			setDeltaMovement(getDeltaMovement().add(to.scale(Math.min(0.06, d * 0.012) / d)));
		}
		if (getTarget() == null && d > 1) {
			float yaw = (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(to.z, to.x)) - 90);
			setYRot(yaw);
			yBodyRot = yaw;
		}
	}

	@Override
	public void travel(Vec3 input) {
		// its own flight: it goes where its speed says and loses a little of it each tick. Nothing here depends on what
		// it stands on, what it wears or what it's in, so it can't hang in the air
		if (isControlledByLocalInstance()) {
			move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
			setDeltaMovement(getDeltaMovement().scale(0.9));
		}
		calculateEntityAnimation(false);
	}

	@Override
	public boolean onClimbable() {
		return false;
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
