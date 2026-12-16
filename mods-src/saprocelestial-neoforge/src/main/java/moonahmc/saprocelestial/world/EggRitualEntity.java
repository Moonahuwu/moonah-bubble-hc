package moonahmc.saprocelestial.world;

import moonahmc.saprocelestial.Content;
import moonahmc.saprocelestial.Net;
import moonahmc.saprocelestial.Palette;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * The egg's part in the ritual, once a Wither has been summoned next to it. The block is gone and this stands in for
 * it:
 * <ol>
 * <li>RISE (2 s): up 3 blocks, spinning faster and faster, rings widening;</li>
 * <li>DIVE (1.5 s): an arc into the Wither's middle head, then a white flash and a low boom;</li>
 * <li>FIELD (0.5 s): a force field 4 blocks round the Wither;</li>
 * <li>ASCEND (3 s): Wither and field rise 12 blocks;</li>
 * <li>COLLAPSE (1 s): the field shrinks to a point, the Wither is simply removed, and a singularity is left there.</li>
 * </ol>
 * The Wither is held still and kept in its harmless charging state the whole time. If it's lost on the way, the egg
 * drops back as an item.
 */
public final class EggRitualEntity extends Entity implements GeoEntity {
	public static final byte RISE = 0, DIVE = 1, FIELD = 2, ASCEND = 3, COLLAPSE = 4;
	public static final int RISE_TICKS = 40, DIVE_TICKS = 30, FIELD_TICKS = 10, ASCEND_TICKS = 60, COLLAPSE_TICKS = 20;
	public static final float FIELD_RADIUS = 4f;
	private static final EntityDataAccessor<Byte> STAGE = SynchedEntityData.defineId(EggRitualEntity.class, EntityDataSerializers.BYTE);
	private static final RawAnimation SPIN = RawAnimation.begin().thenLoop("spin");
	private static final RawAnimation SPIN_FAST = RawAnimation.begin().thenLoop("spin_fast");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** Ticks in the current stage (counted on both sides). */
	public int stageTicks;
	private WitherBoss wither;
	private Vec3 start = Vec3.ZERO;
	private Vec3 diveFrom = Vec3.ZERO;
	private double witherBaseY;

	public EggRitualEntity(EntityType<? extends EggRitualEntity> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	/** The egg block at `pos` lifts off towards `wither`. */
	static void begin(ServerLevel level, BlockPos pos, WitherBoss wither) {
		level.removeBlock(pos, false);
		EggRitualEntity e = new EggRitualEntity(Content.EGG_RITUAL.get(), level);
		e.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
		e.start = e.position();
		e.wither = wither;
		e.witherBaseY = wither.getY();
		level.addFreshEntity(e);
		level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.5f, 0.6f);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(STAGE, RISE);
	}

	public byte stage() {
		return entityData.get(STAGE);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (STAGE.equals(key) && level().isClientSide) {
			stageTicks = 0;
		}
	}

	private void stage(byte s) {
		entityData.set(STAGE, s);
		stageTicks = 0;
	}

	/** The force field's radius right now (0 = no field), for the renderer. */
	public float fieldRadius(float partial) {
		float t = stageTicks + partial;
		return switch (stage()) {
			case FIELD -> FIELD_RADIUS * Mth.clamp(t / FIELD_TICKS, 0, 1);
			case ASCEND -> FIELD_RADIUS;
			case COLLAPSE -> FIELD_RADIUS * Mth.clamp(1 - t / COLLAPSE_TICKS, 0, 1);
			default -> 0;
		};
	}

	/** Whether the egg itself is still to be seen (it's inside the Wither's head after the dive). */
	public boolean eggVisible() {
		return stage() == RISE || stage() == DIVE;
	}

	@Override
	public void tick() {
		super.tick();
		stageTicks++;
		if (!(level() instanceof ServerLevel level)) {
			clientParticles();
			return;
		}
		if (wither == null || wither.isRemoved()) {
			abort(level);
			return;
		}
		// the Wither stays in its charging state: it can't be hurt, doesn't attack and never explodes
		wither.setNoAi(true);
		wither.setInvulnerableTicks(Math.max(wither.getInvulnerableTicks(), 100));
		wither.setDeltaMovement(Vec3.ZERO);
		if (tickCount % 10 == 1) {
			for (ServerPlayer p : level.players()) {
				wither.stopSeenByPlayer(p); // no vanilla boss bar
			}
		}
		Vec3 head = new Vec3(wither.getX(), wither.getY() + 2.6, wither.getZ());
		switch (stage()) {
			case RISE -> {
				float t = (float) stageTicks / RISE_TICKS;
				setPos(start.x, start.y + 3.0 * t * t, start.z);
				if (stageTicks >= RISE_TICKS) {
					diveFrom = position();
					stage(DIVE);
					level.playSound(null, blockPosition(), SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.HOSTILE, 1.2f, 0.7f);
				}
			}
			case DIVE -> {
				float t = (float) stageTicks / DIVE_TICKS;
				float s = t * t * (3 - 2 * t);
				// an arc: straight line plus a hump in the middle
				Vec3 p = diveFrom.lerp(head, s).add(0, Math.sin(s * Math.PI) * 2.0, 0);
				setPos(p.x, p.y, p.z);
				if (stageTicks >= DIVE_TICKS) {
					Vec3 c = center();
					setPos(c.x, c.y, c.z);
					stage(FIELD);
					Net.near(level, c, 64, new Net.Burst(Net.FLASH, c.x, c.y, c.z, 6f, Palette.BONE));
					level.playSound(null, blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1.6f, 0.5f);
					level.playSound(null, blockPosition(), SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.HOSTILE, 1.4f, 0.5f);
				}
			}
			case FIELD -> {
				if (stageTicks >= FIELD_TICKS) {
					stage(ASCEND);
					level.playSound(null, blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 2.0f, 0.5f);
				}
			}
			case ASCEND -> {
				float t = Mth.clamp((float) stageTicks / ASCEND_TICKS, 0, 1);
				float s = t * t * (3 - 2 * t);
				wither.setPos(wither.getX(), witherBaseY + 12.0 * s, wither.getZ());
				Vec3 c = center();
				setPos(c.x, c.y, c.z);
				if (stageTicks >= ASCEND_TICKS) {
					stage(COLLAPSE);
					level.playSound(null, blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2.0f, 0.5f);
				}
			}
			case COLLAPSE -> {
				if (stageTicks >= COLLAPSE_TICKS) {
					Vec3 c = position();
					wither.discard(); // no drops, no explosion
					SingularityPortal.open(level, c);
					Net.near(level, c, 96, new Net.Burst(Net.IMPLODE, c.x, c.y, c.z, 6f, Palette.ROYAL_ROT));
					level.playSound(null, blockPosition(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 0.6f, 0.6f);
					discard();
				}
			}
			default -> discard();
		}
	}

	private Vec3 center() {
		return new Vec3(wither.getX(), wither.getY() + 1.75, wither.getZ());
	}

	private void abort(ServerLevel level) {
		ItemEntity item = new ItemEntity(level, getX(), getY() + 0.5, getZ(), new ItemStack(Content.EGG_ITEM.get()));
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
		discard();
	}

	private void clientParticles() {
		float r = fieldRadius(0);
		if (r > 0.5f) {
			// drawn in towards the field
			for (int i = 0; i < 3; i++) {
				double a = random.nextDouble() * Math.PI * 2;
				double b = (random.nextDouble() - 0.5) * Math.PI;
				double d = r + 3 + random.nextDouble() * 5;
				double x = Math.cos(a) * Math.cos(b) * d, y = Math.sin(b) * d, z = Math.sin(a) * Math.cos(b) * d;
				level().addParticle(ParticleTypes.PORTAL, getX() + x, getY() + y, getZ() + z, -x * 0.9, -y * 0.9, -z * 0.9);
			}
		} else if (eggVisible() && tickCount % 2 == 0) {
			level().addParticle(ParticleTypes.END_ROD, getX() + (random.nextDouble() - 0.5) * 0.8, getY() + 0.5, getZ() + (random.nextDouble() - 0.5) * 0.8,
					0, -0.03, 0);
		}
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

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "spin", 4, state -> state.setAndContinue(stage() == RISE ? SPIN : SPIN_FAST)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}
}
