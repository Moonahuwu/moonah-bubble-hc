package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Something a mechanic asks you to hit: the Eye, the pointer of the wheel, a rot tether. It's a real thing in the world
 * that takes damage, so a sword, an arrow and any mod's bullet all count the same; who hit it and from where is passed
 * on to the phase that owns it.
 */
public final class MetaTarget extends Entity {
	public static final byte EYE = 0, POINTER = 1, TETHER = 2;
	private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(MetaTarget.class, EntityDataSerializers.BYTE);
	/** What it looks like right now (the Eye: 0 open, 1 shut for a moment). */
	private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(MetaTarget.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> INDEX = SynchedEntityData.defineId(MetaTarget.class, EntityDataSerializers.INT);
	/** Which way it faces (the Eye: toward who it's watching; a tether: along it). */
	private static final EntityDataAccessor<Vector3f> DIR = SynchedEntityData.defineId(MetaTarget.class, EntityDataSerializers.VECTOR3);

	/** The fight it belongs to (it goes when that fight does). */
	int fightId;

	public MetaTarget(EntityType<? extends MetaTarget> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	static MetaTarget spawn(Fight fight, byte kind, int index, Vec3 center) {
		MetaTarget t = new MetaTarget(Content.TARGET.get(), fight.level);
		t.fightId = fight.state.fightId;
		t.entityData.set(KIND, kind);
		t.entityData.set(INDEX, index);
		t.refreshDimensions();
		t.center(center);
		fight.level.addFreshEntity(t);
		return t;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(KIND, EYE);
		builder.define(STATE, (byte) 0);
		builder.define(INDEX, 0);
		builder.define(DIR, new Vector3f(0, 1, 0));
	}

	public byte kind() {
		return entityData.get(KIND);
	}

	public byte state() {
		return entityData.get(STATE);
	}

	public void state(int s) {
		if (state() != (byte) s) {
			entityData.set(STATE, (byte) s);
		}
	}

	/** A number the owner gives it (the Eye: the entity id of the player it's watching). */
	public int index() {
		return entityData.get(INDEX);
	}

	public void index(int i) {
		if (index() != i) {
			entityData.set(INDEX, i);
		}
	}

	public Vector3f dir() {
		return entityData.get(DIR);
	}

	public void dir(Vec3 d) {
		entityData.set(DIR, d.toVector3f());
	}

	/** Put its middle here. */
	public void center(Vec3 c) {
		setPos(c.x, c.y - getBbHeight() / 2, c.z);
	}

	public Vec3 center() {
		return getBoundingBox().getCenter();
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (KIND.equals(key)) {
			refreshDimensions();
		}
	}

	@Override
	public EntityDimensions getDimensions(Pose pose) {
		// generous, by default: they're meant to be hit (phase3.eyeSize, phase6.pointerSize, phase5.tetherKnotSize)
		moonahmc.metacelestial.MetaConfig c = moonahmc.metacelestial.Metacelestial.cfg(level());
		float size = (float) switch (kind()) {
			case EYE -> c.phase3.eyeSize;
			case POINTER -> c.phase6.pointerSize;
			default -> c.phase5.tetherKnotSize;
		};
		return EntityDimensions.scalable(size, size);
	}

	@Override
	public void tick() {
		super.tick();
		// its size follows the settings, also when they change while it's there
		if (tickCount % 10 == 0 && Math.abs(getDimensions(getPose()).width() - getBbWidth()) > 1e-4f) {
			refreshDimensions();
		}
		if (level() instanceof ServerLevel) {
			Fight f = Fight.get();
			if (f == null || f.state.fightId != fightId) {
				discard();
			}
		}
	}

	@Override
	public boolean isPickable() {
		return isAlive();
	}

	@Override
	public float getPickRadius() {
		return 0.2f;
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (level().isClientSide || !isAlive()) {
			return false;
		}
		Fight f = Fight.get();
		if (f == null || !(source.getEntity() instanceof ServerPlayer by)) {
			return false;
		}
		f.targetHit(this, by, source, amount);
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
