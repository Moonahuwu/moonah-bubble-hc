package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * One of the two false bosses the wheel's Mirror makes. It looks exactly like the real one, but casts no shimmer on
 * the water under it. Hit one and it pops into a ring of Void skulls.
 */
public final class MetaIllusion extends Entity {
	/** How big it is: the real one's bossScale, so that a copy is no different. */
	private static final net.minecraft.network.syncher.EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(MetaIllusion.class,
			net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
	int fightId;

	public MetaIllusion(EntityType<? extends MetaIllusion> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	static MetaIllusion spawn(Fight f, Vec3 at, float yaw) {
		MetaIllusion i = new MetaIllusion(Content.ILLUSION.get(), f.level);
		i.fightId = f.state.fightId;
		i.entityData.set(SIZE, (float) Metacelestial.config.bossScale);
		i.refreshDimensions();
		i.setPos(at.x, at.y, at.z);
		i.setYRot(yaw);
		f.level.addFreshEntity(i);
		return i;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(SIZE, 1f);
	}

	public float size() {
		return entityData.get(SIZE);
	}

	@Override
	public void onSyncedDataUpdated(net.minecraft.network.syncher.EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (SIZE.equals(key)) {
			refreshDimensions();
		}
	}

	@Override
	public net.minecraft.world.entity.EntityDimensions getDimensions(net.minecraft.world.entity.Pose pose) {
		return super.getDimensions(pose).scale(size());
	}

	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel) {
			Fight f = Fight.get();
			if (f == null || f.state.fightId != fightId) {
				discard();
				return;
			}
			// as big as the real one, also when that's changed while it's here
			float size = (float) Metacelestial.config.bossScale;
			if (size() != size) {
				entityData.set(SIZE, size);
				refreshDimensions();
			}
			// it watches whoever the real one watches
			ServerPlayer t = f.target();
			if (t != null) {
				setYRot((float) (Math.toDegrees(Math.atan2(t.getZ() - getZ(), t.getX() - getX())) - 90));
			}
		}
	}

	@Override
	public boolean isPickable() {
		return isAlive();
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!(level() instanceof ServerLevel level) || !isAlive() || !(source.getEntity() instanceof ServerPlayer)) {
			return false;
		}
		Fight f = Fight.get();
		Vec3 c = getBoundingBox().getCenter();
		Net.burst(level, Net.SHATTER, c, 5, Palette.BONE);
		level.playSound(null, blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 5f, 0.8f);
		level.playSound(null, blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 5f, 0.8f);
		if (f != null && Metacelestial.config.phase6.mirrorPopSkulls > 0) {
			moonahmc.metacelestial.MetaConfig.Phase6 p6 = Metacelestial.config.phase6;
			Attacks.skullRing(f, c, p6.mirrorPopSkulls, MetaSkull.VOID, p6.mirrorPopSpeed / 20, moonahmc.metacelestial.MetaConfig.ticks(p6.mirrorPopLifeSeconds));
		}
		discard();
		return true;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 256 * 256;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}
}
