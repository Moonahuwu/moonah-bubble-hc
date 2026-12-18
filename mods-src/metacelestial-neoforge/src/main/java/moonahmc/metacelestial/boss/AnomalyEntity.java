package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Metacelestial;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * What an Unstable Nucleophilic Anomaly leaves where it was used: a tiny flickering inside-out cube with a small
 * Inversion Field round it, for a few seconds.
 */
public final class AnomalyEntity extends Entity {
	public AnomalyEntity(EntityType<? extends AnomalyEntity> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	public double radius() {
		return Metacelestial.cfg(level()).anomalyRadius;
	}

	public int life() {
		return Metacelestial.cfg(level()).anomalySeconds * 20;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel level) {
			Fields.touch(level, position(), radius(), false);
			if (tickCount >= life()) {
				level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY(), getZ(), 20, 0.3, 0.3, 0.3, 0.02);
				level.playSound(null, blockPosition(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.5f, 1.9f);
				discard();
			}
		}
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(radius() + 1);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 128 * 128;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}
}
