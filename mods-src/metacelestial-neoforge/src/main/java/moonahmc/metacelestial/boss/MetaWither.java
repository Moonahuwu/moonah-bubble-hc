package moonahmc.metacelestial.boss;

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

/**
 * The boss's body: the Wither itself, one and a half times the size and gone white (the client makes its skin from
 * whatever Wither texture is loaded; see client.Remix), with ornament rings round it. It's a Monster, not a WitherBoss,
 * so none of the vanilla Wither's AI or immunities come along. It has no will of its own: the Fight tells it where to
 * float, what to look at and which gesture to make, and decides what a hit on it does.
 * <p>
 * <b>Gestures.</b> The Wither's model has no animation files, so what it does with its heads and ribs when it attacks
 * is worked out by the renderer from two numbers kept here: which gesture, and when it began. The server starts one
 * with an entity event.
 * <p>
 * Its health bar is a mirror. A hit goes through Minecraft's whole damage pipeline (so armour, enchantments and every
 * other mod's damage changes apply), and what would have come off its health is handed to the Fight instead, which
 * keeps the real number.
 */
public final class MetaWither extends Monster {
	public static final byte MOOD_IDLE = 0, MOOD_STAGGER = 1, MOOD_LAST_LIGHT = 2;
	private static final EntityDataAccessor<Byte> MOOD = SynchedEntityData.defineId(MetaWither.class, EntityDataSerializers.BYTE);
	/** Gestures (also the entity event that starts each one, counted from GESTURE_EVENT). */
	public static final byte NONE = 0, VOLLEY = 1, SLASH = 2, BEAM = 3, COMET = 4, ROAR = 5, SPLIT = 6, TRANSFORM = 7, DEATH = 8, NOVA_CHARGE = 9,
			NOVA_RELEASE = 10;
	private static final byte GESTURE_EVENT = 100;
	/** How long each gesture takes, in ticks; under 0: it's held until another one starts. */
	private static final int[] GESTURE_TICKS = {0, 22, 26, 86, 40, 44, 40, 90, -1, -1, 30};
	/** Client: the gesture it's making, and the tick (its own tickCount) it began on. */
	public byte gesture;
	public int gestureStart;
	/** True while a hit is going through the vanilla pipeline (see setHealth). */
	private boolean taking;

	public MetaWither(EntityType<? extends MetaWither> type, Level level) {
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

	/** Start a gesture, by the name the attacks know it by. (The first argument says what kind it is; it isn't needed.) */
	void anim(String controller, String name) {
		byte g = switch (name) {
			case "cast_volley" -> VOLLEY;
			case "cast_slash" -> SLASH;
			case "cast_beam" -> BEAM;
			case "cast_comet" -> COMET;
			case "roar" -> ROAR;
			case "split" -> SPLIT;
			case "transform" -> TRANSFORM;
			case "death" -> DEATH;
			case "nova_charge" -> NOVA_CHARGE;
			case "nova_release" -> NOVA_RELEASE;
			default -> NONE;
		};
		level().broadcastEntityEvent(this, (byte) (GESTURE_EVENT + g));
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id >= GESTURE_EVENT && id < GESTURE_EVENT + GESTURE_TICKS.length) {
			gesture = (byte) (id - GESTURE_EVENT);
			gestureStart = tickCount;
		} else {
			super.handleEntityEvent(id);
		}
	}

	/** How far through its gesture it is: 0 to 1 (a held one reaches 1 after a second and stays). 0 with no gesture. */
	public float gestureProgress(float partialTick) {
		if (gesture == NONE) {
			return 0;
		}
		int length = GESTURE_TICKS[gesture];
		float age = tickCount - gestureStart + partialTick;
		if (length < 0) {
			return Math.min(1f, age / 20f);
		}
		return age >= length ? 0 : Math.max(0f, age / length);
	}

	/** Ticks since the gesture began. */
	public float gestureAge(float partialTick) {
		return gesture == NONE ? 0 : tickCount - gestureStart + partialTick;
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
		if (!level().isClientSide) {
			return;
		}
		if (gesture != NONE && GESTURE_TICKS[gesture] >= 0 && tickCount - gestureStart >= GESTURE_TICKS[gesture]) {
			gesture = NONE;
		}
		motes();
	}

	/**
	 * Client: what drifts round it. Letters of the enchanting table's alphabet stream into it (the same ones the sea
	 * floor is written in), white ash falls off it, and now and then a spark. More of everything as a gesture peaks.
	 */
	private void motes() {
		var random = getRandom();
		Vec3 c = center();
		byte mood = mood();
		if (tickCount % 2 == 0) {
			// the ENCHANT particle flies from (position + speed) to the position: start it out on a shell round the body
			double a = random.nextDouble() * Math.PI * 2, up = (random.nextDouble() - 0.3) * 6, r = 5 + random.nextDouble() * 3;
			level().addParticle(net.minecraft.core.particles.ParticleTypes.ENCHANT, c.x, c.y + 0.5, c.z, Math.cos(a) * r, up, Math.sin(a) * r);
		}
		if (tickCount % 3 == 0) {
			level().addParticle(net.minecraft.core.particles.ParticleTypes.WHITE_ASH, getRandomX(1.4), getRandomY(), getRandomZ(1.4), 0, -0.02, 0);
		}
		if (mood == MOOD_STAGGER && tickCount % 2 == 0) {
			level().addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, getRandomX(1.2), getRandomY(), getRandomZ(1.2),
					(random.nextDouble() - 0.5) * 0.3, random.nextDouble() * 0.2, (random.nextDouble() - 0.5) * 0.3);
		}
		if (mood == MOOD_LAST_LIGHT && tickCount % 4 == 0) {
			level().addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD, getRandomX(1.2), getRandomY(), getRandomZ(1.2), 0, 0.05, 0);
		}
		if ((gesture == ROAR || gesture == NOVA_RELEASE || gesture == TRANSFORM) && tickCount % 2 == 0) {
			for (int i = 0; i < 3; i++) {
				double a = random.nextDouble() * Math.PI * 2, s = 0.25 + random.nextDouble() * 0.35;
				level().addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD, c.x, c.y + 1, c.z, Math.cos(a) * s, (random.nextDouble() - 0.4) * 0.3,
						Math.sin(a) * s);
			}
		}
		if (gesture == DEATH && tickCount % 2 == 0) {
			level().addParticle(net.minecraft.core.particles.ParticleTypes.FLASH, getRandomX(1.5), getRandomY(), getRandomZ(1.5), 0, 0, 0);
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

}
