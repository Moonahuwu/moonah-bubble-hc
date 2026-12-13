package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.ZombieAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Aura Man: a zombie with a zombie's health and Resistance I for good, about 30% faster and a bit keener (it goes only
 * for players, and spots them from further off; it still has to see you, like any zombie). No baby, no gear; it burns in
 * daylight like any zombie.
 * <ul>
 * <li><b>The ring:</b> a green ring 5 blocks around it. Every player inside takes half a heart every 0.7 seconds.</li>
 * <li><b>The zap:</b> every 12 seconds, 3 hearts on the nearest player it can see within 20 blocks, after a second of
 * sparks.</li>
 * <li><b>It comes back, once:</b> the first time it would die it drops instead, and nothing can hurt it. For 8 seconds a
 * 12-block ring builds up round the body (a second ring grows out to meet it), with no green ring and no zaps. Then it
 * gets up at full health, everyone inside the big ring is stunned (Slowness VI for 2 seconds), and the fight carries on
 * as before, only now it loses half a heart every second. The second death is the real one.</li>
 * </ul>
 * The damage is before armour (armour, Protection and Resistance all help), the same on every difficulty, and lands even
 * if you were hit a moment ago. A shield stops the zap but not the ring.
 */
public final class AuraMan extends Zombie {
	/** A zombie's is 0.23; how fast a mob walks goes with the square of this, so it's about 30% faster. */
	static final double SPEED = 0.262;
	static final double FOLLOW_RANGE = 48;

	static final double AURA_RADIUS = 5;
	/** 0.7 seconds. */
	static final int AURA_EVERY = 14;
	/** Half a heart. */
	static final float AURA_DAMAGE = 1f;

	/** 12 seconds from one zap to the next. */
	static final int ZAP_EVERY = 240;
	/** The last second of that is the wind-up: sparks, and it has picked who gets it. */
	static final int ZAP_CHARGE = 20;
	/** 3 hearts. */
	static final float ZAP_DAMAGE = 6f;
	static final double ZAP_RANGE = 20;
	/** The first zap comes this long after it spawns or gets back up. */
	static final int FIRST_ZAP = 100;

	/** 8 seconds on the ground before it gets back up. */
	static final int REVIVE_TICKS = 160;
	static final double REVIVE_RADIUS = 12;
	/** 2 seconds of Slowness VI (90% slower) for everyone in the big ring when it gets up. */
	static final int STUN_TICKS = 40;
	static final int STUN_LEVEL = 5;
	/** Once it's back: half a heart gone every second. */
	static final int DRAIN_EVERY = 20;
	static final float DRAIN = 1f;

	static final ResourceKey<DamageType> AURA = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Bubble.MOD_ID, "aura"));
	static final ResourceKey<DamageType> ZAP = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(Bubble.MOD_ID, "zap"));
	/** The big health bonus vanilla gives the odd "leader" zombie: not for this one. */
	private static final ResourceLocation LEADER_BONUS = ResourceLocation.withDefaultNamespace("leader_zombie_bonus");

	/** First life, lying dead waiting to get back up, or back for the second and last time. */
	static final byte FIRST = 0, DOWN = 1, BACK = 2;
	private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(AuraMan.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Boolean> CHARGING = SynchedEntityData.defineId(AuraMan.class, EntityDataSerializers.BOOLEAN);

	private int auraIn = AURA_EVERY;
	private int zapIn = FIRST_ZAP;
	private int chargeLeft;
	private UUID zapTarget;
	private int downTicks;
	private int drainIn = DRAIN_EVERY;
	/** Client: how long it has been lying there, for the build-up. */
	private int clientDown;

	public AuraMan(EntityType<? extends Zombie> type, Level level) {
		super(type, level);
		xpReward = 20;
		setCanPickUpLoot(false);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PHASE, FIRST);
		builder.define(CHARGING, false);
	}

	byte phase() {
		return entityData.get(PHASE);
	}

	private boolean down() {
		return phase() == DOWN;
	}

	// ------------------------------------------------------------------ a zombie, but keener

	@Override
	protected void addBehaviourGoals() {
		// a zombie's own attack: it gives up on a target it has lost sight of for a while
		goalSelector.addGoal(2, new ZombieAttackGoal(this, 1.0, false));
		goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0));
		targetSelector.addGoal(1, new HurtByTargetGoal(this));
		// true: it has to see you first. Players are all it's after (no villagers, golems or turtles)
		targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason, SpawnGroupData data) {
		// never a baby or a chicken jockey
		SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, new Zombie.ZombieGroupData(false, false));
		var health = getAttribute(Attributes.MAX_HEALTH);
		if (health != null && health.removeModifier(LEADER_BONUS)) {
			setHealth(getMaxHealth());
		}
		setCanPickUpLoot(false);
		setCanBreakDoors(false);
		return out;
	}

	@Override
	protected void populateDefaultEquipmentSlots(RandomSource random, DifficultyInstance difficulty) {
		// no armour or weapons: a zombie's health and Resistance I is all it has
	}

	@Override
	public void setBaby(boolean baby) {
		// always full size
	}

	@Override
	protected boolean convertsInWater() {
		return false;
	}

	/** It burns in daylight like any zombie (not while it's lying dead, waiting to come back). */
	@Override
	protected boolean isSunSensitive() {
		return !down() && super.isSunSensitive();
	}

	@Override
	protected ResourceKey<LootTable> getDefaultLootTable() {
		return EntityType.ZOMBIE.getDefaultLootTable();
	}

	// ------------------------------------------------------------------ dying, once, for a while

	@Override
	public void die(DamageSource source) {
		// The first death isn't one: no drops, no kill, nobody is paid. The void and /kill end it for real.
		if (!level().isClientSide && phase() == FIRST && !isRemoved() && !dead && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			fall();
			return;
		}
		super.die(source);
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (down() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		return super.hurt(source, amount);
	}

	@Override
	protected boolean isImmobile() {
		return down() || super.isImmobile();
	}

	@Override
	public boolean isPushable() {
		return !down() && super.isPushable();
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return down() ? null : super.getAmbientSound();
	}

	private void fall() {
		entityData.set(PHASE, DOWN);
		entityData.set(CHARGING, false);
		downTicks = 0;
		chargeLeft = 0;
		zapTarget = null;
		setHealth(1f);
		clearFire();
		getNavigation().stop();
		if (level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.6, getZ(), 30, 0.4, 0.5, 0.4, 0.02);
		}
		playSound(SoundEvents.BEACON_DEACTIVATE, 2f, 0.6f);
	}

	private void tickDown(ServerLevel level) {
		downTicks++;
		clearFire();
		float progress = Math.min(1f, downTicks / (float) REVIVE_TICKS);
		setHealth(Mth.lerp(progress, 1f, getMaxHealth())); // its health fills back up as the ring builds
		// a heartbeat that gets quicker
		if (downTicks % (downTicks < REVIVE_TICKS / 2 ? 20 : 10) == 0) {
			playSound(SoundEvents.WARDEN_HEARTBEAT, 3f, 0.7f + 0.6f * progress);
		}
		if (downTicks >= REVIVE_TICKS) {
			rise(level);
		}
	}

	private void rise(ServerLevel level) {
		entityData.set(PHASE, BACK);
		setHealth(getMaxHealth());
		auraIn = AURA_EVERY;
		zapIn = FIRST_ZAP;
		drainIn = DRAIN_EVERY;
		for (ServerPlayer p : level.players()) {
			if (p.isAlive() && !p.isSpectator() && p.distanceToSqr(this) <= REVIVE_RADIUS * REVIVE_RADIUS) {
				if (p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, STUN_TICKS, STUN_LEVEL), this)) {
					p.displayClientMessage(Component.literal("Stunned!").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), true);
				}
			}
		}
		level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, getX(), getY() + 1, getZ(), 120, 0.5, 0.8, 0.5, 0.6);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
		playSound(SoundEvents.TOTEM_USE, 2f, 0.6f);
		playSound(SoundEvents.ZOMBIE_VILLAGER_CURE, 2f, 0.6f);
	}

	/** Back from the dead: half a heart gone every second, whatever else happens. */
	private void drain() {
		float left = getHealth() - DRAIN;
		if (left > 0) {
			setHealth(left);
			return;
		}
		// it ran out: the kill goes to whoever hit it last, if anyone did in the last few seconds
		DamageSource source = lastHurtByPlayer != null ? damageSources().playerAttack(lastHurtByPlayer) : damageSources().magic();
		setHealth(0);
		die(source);
	}

	// ------------------------------------------------------------------ every tick

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide) {
			clientTick();
			return;
		}
		if (!(level() instanceof ServerLevel level) || isRemoved() || getHealth() <= 0) {
			return;
		}
		if (tickCount % 20 == 1 && !hasEffect(MobEffects.DAMAGE_RESISTANCE)) {
			addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, false, false));
		}
		if (down()) {
			tickDown(level);
			return;
		}
		if (--auraIn <= 0) {
			auraIn = AURA_EVERY;
			burn(level);
		}
		tickZap(level);
		if (phase() == BACK && --drainIn <= 0) {
			drainIn = DRAIN_EVERY;
			drain();
		}
	}

	/** Players it can hurt: alive, in survival or adventure, and not already down. */
	private static boolean fair(ServerPlayer p) {
		return p.isAlive() && !p.isSpectator() && !p.isCreative() && !Revive.isDown(p);
	}

	private DamageSource source(ResourceKey<DamageType> type) {
		return new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type), this);
	}

	/** The ring: half a heart for everyone inside it. */
	private void burn(ServerLevel level) {
		for (ServerPlayer p : level.players()) {
			if (fair(p) && p.distanceToSqr(this) <= AURA_RADIUS * AURA_RADIUS) {
				p.hurt(source(AURA), AURA_DAMAGE);
			}
		}
	}

	private void tickZap(ServerLevel level) {
		if (chargeLeft > 0) {
			if (--chargeLeft == 0) {
				entityData.set(CHARGING, false);
				ServerPlayer p = zapTarget == null ? null : level.getServer().getPlayerList().getPlayer(zapTarget);
				zapTarget = null;
				// running out of reach during the wind-up saves you; ducking behind a wall that late doesn't
				if (p != null && p.level() == level && fair(p) && p.distanceToSqr(this) <= (ZAP_RANGE + 6) * (ZAP_RANGE + 6)) {
					zap(level, p);
					zapIn = ZAP_EVERY - ZAP_CHARGE;
				} else {
					playSound(SoundEvents.FIRE_EXTINGUISH, 1f, 1.6f);
					zapIn = 40; // it fizzled: try again in a moment
				}
			}
			return;
		}
		if (zapIn > 0 && --zapIn > 0) {
			return;
		}
		ServerPlayer nearest = null;
		double best = ZAP_RANGE * ZAP_RANGE;
		for (ServerPlayer p : level.players()) {
			double d = p.distanceToSqr(this);
			if (d <= best && fair(p) && hasLineOfSight(p)) {
				nearest = p;
				best = d;
			}
		}
		if (nearest != null) {
			zapTarget = nearest.getUUID();
			chargeLeft = ZAP_CHARGE;
			entityData.set(CHARGING, true);
			playSound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 2f, 1.7f);
		}
	}

	private void zap(ServerLevel level, ServerPlayer p) {
		Vec3 from = getEyePosition();
		Vec3 to = p.position().add(0, p.getBbHeight() * 0.5, 0);
		Vec3 step = to.subtract(from);
		int n = Math.max(1, (int) (step.length() / 0.5));
		for (int i = 0; i <= n; i++) {
			Vec3 at = from.add(step.scale(i / (double) n));
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 3, 0.08, 0.08, 0.08, 0.02);
		}
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, 40, 0.3, 0.5, 0.3, 0.4);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, getSoundSource(), 1.2f, 1.5f);
		p.hurt(source(ZAP), ZAP_DAMAGE);
	}

	// ------------------------------------------------------------------ what you see (client)

	private void clientTick() {
		if (down()) {
			deathTime = Math.min(20, deathTime + 1); // lying where it fell, like any dead mob, until it isn't
			clientDown++;
			float progress = Math.min(1f, clientDown / (float) REVIVE_TICKS);
			// the big ring thickens, and a second one grows out from the body: when they meet, it's back
			ring(REVIVE_RADIUS, 3 + (int) (progress * 30), 0.45f, 1f, 0.25f, 1.6f);
			ring(REVIVE_RADIUS * progress, 2 + (int) (progress * 14), 0.9f, 1f, 0.5f, 1.2f);
			if (random.nextFloat() < progress) {
				level().addParticle(ParticleTypes.TOTEM_OF_UNDYING, true, getRandomX(0.5), getY() + 0.2, getRandomZ(0.5), 0, 0.35, 0);
			}
			return;
		}
		clientDown = 0;
		if (getHealth() <= 0) {
			return; // really dying: the usual death, no ring
		}
		deathTime = 0;
		ring(AURA_RADIUS, 10, 0.2f, 1f, 0.3f, 1.3f);
		if (entityData.get(CHARGING)) {
			for (int i = 0; i < 4; i++) {
				level().addParticle(ParticleTypes.ELECTRIC_SPARK, true, getRandomX(0.8), getRandomY(), getRandomZ(0.8),
						(random.nextDouble() - 0.5) * 0.3, random.nextDouble() * 0.3, (random.nextDouble() - 0.5) * 0.3);
			}
		}
		if (phase() == BACK && tickCount % 4 == 0) {
			level().addParticle(ParticleTypes.SOUL, getRandomX(0.4), getRandomY(), getRandomZ(0.4), 0, 0.04, 0); // its life leaking away
		}
	}

	/** Dust on a circle round it, on the ground, shown even on the lowest particle setting (it's the danger line). */
	private void ring(double radius, int count, float r, float g, float b, float size) {
		DustParticleOptions dust = new DustParticleOptions(new Vector3f(r, g, b), size);
		for (int i = 0; i < count; i++) {
			double a = random.nextDouble() * Math.PI * 2;
			double x = getX() + Math.cos(a) * radius;
			double z = getZ() + Math.sin(a) * radius;
			level().addParticle(dust, true, x, groundY(x, z) + 0.15, z, 0, 0, 0);
		}
	}

	/** The top of the ground at that spot, following it up to 3 blocks up or 5 down from its own feet. */
	private double groundY(double x, double z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(getY() + 0.5), Mth.floor(z));
		if (solid(pos)) {
			for (int i = 0; i < 3; i++) {
				pos.move(Direction.UP);
				if (!solid(pos)) {
					return pos.getY();
				}
			}
			return getY();
		}
		for (int i = 0; i < 5; i++) {
			pos.move(Direction.DOWN);
			VoxelShape shape = level().getBlockState(pos).getCollisionShape(level(), pos);
			if (!shape.isEmpty()) {
				return pos.getY() + shape.max(Direction.Axis.Y);
			}
		}
		return getY();
	}

	private boolean solid(BlockPos pos) {
		return !level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty();
	}

	// ------------------------------------------------------------------ saving

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		tag.putByte("BubblePhase", phase());
		tag.putInt("BubbleDownTicks", downTicks);
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		byte phase = tag.getByte("BubblePhase");
		entityData.set(PHASE, phase == DOWN || phase == BACK ? phase : FIRST);
		downTicks = tag.getInt("BubbleDownTicks");
	}
}
