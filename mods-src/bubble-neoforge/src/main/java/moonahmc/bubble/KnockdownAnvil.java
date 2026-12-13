package moonahmc.bubble;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * The Knockdown item's anvil. It isn't a block and can't be picked up, pushed or hit: it hangs over its target's head
 * for 2 seconds (following them), drops onto them, and is gone a moment later. What the hit does is in {@link Knockdown}.
 * <p>
 * Both sides work out where it is from the target and how long it has been there, so it stays glued to the target
 * without the server having to keep sending its position.
 */
public final class KnockdownAnvil extends Entity {
	/** How long it hangs there: 2 seconds. */
	public static final int WAIT_TICKS = 40;
	/** How long the drop takes, and how long it sits on their head afterwards. */
	static final int DROP_TICKS = 5;
	static final int REST_TICKS = 14;
	/** How far above the head it hangs. */
	static final double GAP = 2.2;

	private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(KnockdownAnvil.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(KnockdownAnvil.class, EntityDataSerializers.LONG);
	private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(KnockdownAnvil.class, EntityDataSerializers.FLOAT);
	private boolean landed;

	public KnockdownAnvil(EntityType<? extends KnockdownAnvil> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	/** One over `target`'s head, sized to them. */
	static KnockdownAnvil over(LivingEntity target) {
		KnockdownAnvil anvil = new KnockdownAnvil(ModContent.KNOCKDOWN_ANVIL.get(), target.level());
		anvil.entityData.set(TARGET, target.getId());
		anvil.entityData.set(START, target.level().getGameTime());
		anvil.entityData.set(SIZE, Mth.clamp(target.getBbWidth() * 1.25f, 0.9f, 3f));
		anvil.setPos(target.getX(), target.getY() + target.getBbHeight() + GAP, target.getZ());
		return anvil;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(TARGET, 0);
		builder.define(START, 0L);
		builder.define(SIZE, 1f);
	}

	/** How many times a block's size it's drawn. */
	public float size() {
		return entityData.get(SIZE);
	}

	/** Ticks since it appeared (the same on both sides). */
	public float age(float partialTick) {
		return level().getGameTime() - entityData.get(START) + partialTick;
	}

	/** Still hanging there, about to drop (it shakes). */
	public boolean waiting(float partialTick) {
		return age(partialTick) < WAIT_TICKS;
	}

	boolean isOver(Entity e) {
		return entityData.get(TARGET) == e.getId();
	}

	@Override
	public void tick() {
		super.tick();
		LivingEntity target = level().getEntity(entityData.get(TARGET)) instanceof LivingEntity le ? le : null;
		if (target == null || !target.isAlive()) {
			if (level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.4, getZ(), 8, 0.3, 0.3, 0.3, 0.02);
				discard();
			}
			return;
		}
		float age = age(0);
		// hanging, then falling faster and faster, then resting on their head
		double fallen = age < WAIT_TICKS ? 0 : Math.min(1, (age - WAIT_TICKS) / DROP_TICKS);
		setPos(target.getX(), target.getY() + target.getBbHeight() + GAP * (1 - fallen * fallen), target.getZ());
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		if (!landed && age >= WAIT_TICKS + DROP_TICKS) {
			landed = true;
			level.playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1f, 0.9f);
			level.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 20, 0.4, 0.2, 0.4, 0.3);
			Knockdown.hit(target);
		}
		if (age >= WAIT_TICKS + DROP_TICKS + REST_TICKS) {
			level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.4, getZ(), 8, 0.3, 0.3, 0.3, 0.02);
			discard();
		}
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	/** It's only ever there for a few seconds: it isn't saved with the world. */
	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}
}
