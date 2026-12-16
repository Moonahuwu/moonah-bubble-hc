package moonahmc.saprocelestial.boss;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * The boss's body: a Wither one and a half times the size, bone white with gold rot, three halo rings. It's a Monster,
 * not a WitherBoss, so none of the vanilla Wither's AI or immunities come along. It has no will of its own: the Fight
 * tells it where to float, what to look at and which animation to play, and decides what a hit on it does.
 * <p>
 * Its health bar is a mirror. A hit goes through Minecraft's whole damage pipeline (so armour, enchantments and every
 * other mod's damage changes apply), and what would have come off its health is handed to the Fight instead, which
 * keeps the real number.
 */
public final class SaproWither extends Monster implements GeoEntity {
	public static final byte MOOD_IDLE = 0, MOOD_STAGGER = 1, MOOD_LAST_LIGHT = 2;
	private static final EntityDataAccessor<Byte> MOOD = SynchedEntityData.defineId(SaproWither.class, EntityDataSerializers.BYTE);
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	private static final RawAnimation STAGGER = RawAnimation.begin().thenLoop("stagger");
	private static final RawAnimation LAST_LIGHT = RawAnimation.begin().thenLoop("last_light");
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** True while a hit is going through the vanilla pipeline (see setHealth). */
	private boolean taking;

	public SaproWither(EntityType<? extends SaproWither> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
		setPersistenceRequired();
		xpReward = 0;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(MOOD, MOOD_IDLE);
	}

	@Override
	protected void registerGoals() {
	}

	public byte mood() {
		return entityData.get(MOOD);
	}

	void mood(byte mood) {
		if (mood() != mood) {
			entityData.set(MOOD, mood);
		}
	}

	/** The middle of the body. */
	public Vec3 center() {
		return new Vec3(getX(), getY() + getBbHeight() * 0.55, getZ());
	}

	/** Where its skulls come out: the middle head. */
	public Vec3 muzzle() {
		return new Vec3(getX(), getY() + getBbHeight() * 0.85, getZ());
	}

	// ---- being moved by the fight

	/** Float toward this point, slowing as it gets there. */
	void steer(Vec3 want, double maxSpeed) {
		Vec3 to = want.subtract(position());
		double d = to.length();
		setDeltaMovement(d < 0.02 ? Vec3.ZERO : to.scale(Math.min(maxSpeed, d * 0.15) / d));
	}

	void look(Vec3 at) {
		getLookControl().setLookAt(at.x, at.y, at.z, 12f, 40f);
		double dx = at.x - getX(), dz = at.z - getZ();
		if (dx * dx + dz * dz > 1) {
			float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
			setYRot(net.minecraft.util.Mth.rotLerp(0.2f, getYRot(), yaw));
			yBodyRot = getYRot();
		}
	}

	void anim(String controller, String name) {
		triggerAnim(controller, name);
	}

	@Override
	public void travel(Vec3 input) {
		// no friction, no gravity: it goes exactly where the fight steers it
		if (isControlledByLocalInstance()) {
			Vec3 v = getDeltaMovement();
			setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (level().isClientSide && tickCount % 4 == 0 && mood() == MOOD_LAST_LIGHT) {
			level().addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD, getRandomX(1.2), getRandomY(), getRandomZ(1.2), 0, 0.05, 0);
		}
	}

	// ---- being hit

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!(level() instanceof ServerLevel level)) {
			return false;
		}
		Fight f = Fight.get();
		boolean mine = f != null && f.boss == this;
		if (Fight.isKill(source)) {
			// /kill: the fight is over, nobody won
			if (mine) {
				Fight.reset(level);
			} else {
				discard();
			}
			return true;
		}
		if (!mine) {
			if (tickCount > 40) {
				discard(); // a boss with no fight (summoned by hand, or left over)
			}
			return false;
		}
		// only players hurt it: not its own adds, not fire, not the water
		if (!(source.getEntity() instanceof ServerPlayer by) || !f.allowHit(by, source, amount)) {
			return false;
		}
		invulnerableTime = 0; // every hit counts, however fast they come
		taking = true;
		try {
			return super.hurt(source, amount);
		} finally {
			taking = false;
		}
	}

	@Override
	public void setHealth(float health) {
		if (taking && !level().isClientSide) {
			Fight f = Fight.get();
			float lost = getHealth() - health;
			if (f != null && lost > 0) {
				f.damaged(lost);
				mirror(f.hp);
				return;
			}
		}
		super.setHealth(health);
	}

	/** Show this share of full health on the vanilla bar (never zero: the Fight decides when it dies). */
	void mirror(double share) {
		super.setHealth((float) Math.max(1.0, share * getMaxHealth()));
	}

	@Override
	public void heal(float amount) {
	}

	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return false;
	}

	@Override
	public void knockback(double strength, double x, double z) {
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	public void push(Entity entity) {
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	@Override
	public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean canUsePortal(boolean allowPassengers) {
		return false;
	}

	// ---- staying in the world

	@Override
	public void checkDespawn() {
	}

	@Override
	protected boolean shouldDespawnInPeaceful() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.WITHER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.WITHER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.WITHER_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 3f;
	}

	@Override
	public float getVoicePitch() {
		return 0.6f;
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(30); // its rings and shields reach far past its body
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 512 * 512;
	}

	// ---- animation

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "movement", 10, state -> state.setAndContinue(switch (mood()) {
			case MOOD_STAGGER -> STAGGER;
			case MOOD_LAST_LIGHT -> LAST_LIGHT;
			default -> IDLE;
		})));
		controllers.add(new AnimationController<>(this, "attack", 3, state -> PlayState.STOP)
				.triggerableAnim("cast_volley", RawAnimation.begin().thenPlay("cast_volley"))
				.triggerableAnim("cast_slash", RawAnimation.begin().thenPlay("cast_slash"))
				.triggerableAnim("cast_beam", RawAnimation.begin().thenPlay("cast_beam"))
				.triggerableAnim("cast_comet", RawAnimation.begin().thenPlay("cast_comet")));
		controllers.add(new AnimationController<>(this, "phase", 4, state -> PlayState.STOP)
				.triggerableAnim("roar", RawAnimation.begin().thenPlay("roar"))
				.triggerableAnim("split", RawAnimation.begin().thenPlay("split"))
				.triggerableAnim("transform", RawAnimation.begin().thenPlay("transform"))
				.triggerableAnim("death", RawAnimation.begin().thenPlayAndHold("death")));
		controllers.add(new AnimationController<>(this, "nova", 4, state -> PlayState.STOP)
				.triggerableAnim("nova_charge", RawAnimation.begin().thenPlayAndHold("nova_charge"))
				.triggerableAnim("nova_release", RawAnimation.begin().thenPlay("nova_release")));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}
}
