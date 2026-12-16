package moonahmc.saprocelestial.boss;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

/** The mint star left floating where a player fell. A teammate who touches it (flying through counts) brings them back. */
public final class FallenStarEntity extends Entity {
	private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(FallenStarEntity.class, EntityDataSerializers.OPTIONAL_UUID);
	private static final EntityDataAccessor<String> NAME = SynchedEntityData.defineId(FallenStarEntity.class, EntityDataSerializers.STRING);
	/** Ticks left, and how many there were to begin with. */
	private static final EntityDataAccessor<Integer> LEFT = SynchedEntityData.defineId(FallenStarEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> TOTAL = SynchedEntityData.defineId(FallenStarEntity.class, EntityDataSerializers.INT);
	/** True for the star of someone fighting alone: it brings them back by itself. */
	private static final EntityDataAccessor<Boolean> SELF = SynchedEntityData.defineId(FallenStarEntity.class, EntityDataSerializers.BOOLEAN);

	public FallenStarEntity(EntityType<? extends FallenStarEntity> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(OWNER, Optional.empty());
		builder.define(NAME, "");
		builder.define(LEFT, 0);
		builder.define(TOTAL, 1);
		builder.define(SELF, false);
	}

	void set(UUID owner, String name, int total, boolean self) {
		entityData.set(OWNER, Optional.of(owner));
		entityData.set(NAME, name);
		entityData.set(TOTAL, Math.max(1, total));
		entityData.set(LEFT, total);
		entityData.set(SELF, self);
	}

	void left(int ticks) {
		if (ticks % 5 == 0 || ticks < 5) {
			entityData.set(LEFT, ticks);
		}
	}

	public UUID owner() {
		return entityData.get(OWNER).orElse(null);
	}

	public String ownerName() {
		return entityData.get(NAME);
	}

	public int left() {
		return entityData.get(LEFT);
	}

	public int total() {
		return entityData.get(TOTAL);
	}

	public boolean self() {
		return entityData.get(SELF);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide) {
			// not for the one whose star it is: their eyes are inside it, and a particle that close fills the view
			Player mine = owner() == null ? null : level().getPlayerByUUID(owner());
			if (tickCount % 3 == 0 && (mine == null || !mine.isLocalPlayer())) {
				level().addParticle(ParticleTypes.END_ROD, getX() + (random.nextDouble() - 0.5) * 1.2, getY() + 0.8 + (random.nextDouble() - 0.5) * 1.2,
						getZ() + (random.nextDouble() - 0.5) * 1.2, 0, 0.02, 0);
			}
		} else if (tickCount > 5 && !FallenStars.owns(this)) {
			discard();
		}
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 512 * 512;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}
}
