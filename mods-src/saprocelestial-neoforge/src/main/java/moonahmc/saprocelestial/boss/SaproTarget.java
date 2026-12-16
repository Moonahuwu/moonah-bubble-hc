package moonahmc.saprocelestial.boss;

import moonahmc.saprocelestial.Content;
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
 * Something a mechanic asks you to hit: a rune node on an orrery ring, a facet of the crystal shield, the pointer of
 * the wheel, a rot tether. It's a real thing in the world that takes damage, so a sword, an arrow and any mod's bullet
 * all count the same; who hit it and from where is passed on to the phase that owns it.
 */
public final class SaproTarget extends Entity {
	public static final byte NODE = 0, FACET = 1, POINTER = 2, TETHER = 3;
	private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(SaproTarget.class, EntityDataSerializers.BYTE);
	/** What it looks like right now (a facet: 0 dull, 1 charged; a node: 0 open, 1 locked). */
	private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(SaproTarget.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> INDEX = SynchedEntityData.defineId(SaproTarget.class, EntityDataSerializers.INT);
	/** Which way it faces (a facet's outward direction, a node's clockwise direction, the far end of a tether). */
	private static final EntityDataAccessor<Vector3f> DIR = SynchedEntityData.defineId(SaproTarget.class, EntityDataSerializers.VECTOR3);

	/** The fight it belongs to (it goes when that fight does). */
	int fightId;

	public SaproTarget(EntityType<? extends SaproTarget> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	static SaproTarget spawn(Fight fight, byte kind, int index, Vec3 center) {
		SaproTarget t = new SaproTarget(Content.TARGET.get(), fight.level);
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
		builder.define(KIND, NODE);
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

	public int index() {
		return entityData.get(INDEX);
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
		return switch (kind()) {
			case NODE -> EntityDimensions.scalable(2.4f, 2.4f);
			case FACET -> EntityDimensions.scalable(1.9f, 1.9f);
			case POINTER -> EntityDimensions.scalable(2.2f, 2.2f);
			default -> EntityDimensions.scalable(1.8f, 1.8f);
		};
	}

	@Override
	public void tick() {
		super.tick();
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
