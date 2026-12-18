package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.MetaConfig;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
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

import java.util.UUID;

/**
 * Phase 5's Halo: the boss's three rings fused into one blazing gold wheel that flies off and circles the arena, 80 to
 * 130 blocks out and 20 to 40 up, weaving, at about 10 blocks a second (16 for a second at a time, after a gold flare).
 * <p>
 * Hit it from within 16 blocks and it's <b>Anchored</b>: it all but stops for 8 seconds, a mint chain ties it to the
 * body and a beam of light marks it. While it's anchored anyone can damage it from any range. When the anchor ends it
 * flees away from whoever tagged it. Its health is a quarter of the boss's base health per player; when it breaks, the
 * body can be hurt again.
 */
public final class SunderedHalo extends Entity implements GeoEntity {
	private static final EntityDataAccessor<Boolean> ANCHORED = SynchedEntityData.defineId(SunderedHalo.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Float> HEALTH = SynchedEntityData.defineId(SunderedHalo.class, EntityDataSerializers.FLOAT);
	private static final RawAnimation SPIN = RawAnimation.begin().thenLoop("spin");
	private static final RawAnimation STRAIN = RawAnimation.begin().thenLoop("anchored");
	private static final RawAnimation FLARE = RawAnimation.begin().thenPlay("flare");
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	int fightId;
	private Vec3 middle = Vec3.ZERO;
	private double maxHp = 1, hp = 1;
	private double angle, turn = 1, weave, bob;
	private int anchorTicks, burstTicks, flareIn = 120, flipIn = 200;
	private boolean out;
	private UUID tagger;
	private int hintTick;

	public SunderedHalo(EntityType<? extends SunderedHalo> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	static SunderedHalo spawn(Fight f, Vec3 at) {
		SunderedHalo h = new SunderedHalo(Content.HALO.get(), f.level);
		h.fightId = f.state.fightId;
		h.middle = f.anchor;
		h.maxHp = h.hp = Metacelestial.config.bossBaseHealth * Metacelestial.config.phase5.haloHealthPct / 100 * f.n;
		h.angle = f.random.nextDouble() * Math.PI * 2;
		h.turn = f.random.nextBoolean() ? 1 : -1;
		h.weave = f.random.nextDouble() * 6;
		h.setPos(at.x, at.y - h.getBbHeight() / 2, at.z);
		f.level.addFreshEntity(h);
		return h;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(ANCHORED, false);
		builder.define(HEALTH, 1f);
	}

	public boolean anchored() {
		return entityData.get(ANCHORED);
	}

	/** 0..1 */
	public float health() {
		return entityData.get(HEALTH);
	}

	public Vec3 center() {
		return getBoundingBox().getCenter();
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		Fight f = Fight.get();
		if (f == null || f.state.fightId != fightId) {
			discard();
			return;
		}
		f.keepLoaded(position(), 2);
		MetaConfig c = Metacelestial.config;
		MetaConfig.Phase5 p5 = c.phase5;
		double speed = c.phase5HaloSpeed / 20.0;
		if (anchored()) {
			speed *= p5.anchoredSpeedPct / 100; // near-stop
			if (--anchorTicks <= 0) {
				release(level);
			}
		} else if (!out) {
			speed = p5.flyOutSpeed / 20; // flying out to its orbit
		} else {
			if (burstTicks > 0) {
				burstTicks--;
				speed = c.phase5HaloBurstSpeed / 20.0;
			}
			if (--flareIn == 20) {
				// a gold flare a second before it speeds up
				triggerAnim("flare", "flare");
				level.playSound(null, blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 6f, 1.6f);
				Vec3 at = center();
				Net.near(level, at, 256, new Net.Burst(Net.FLASH, at.x, at.y, at.z, 6f, Palette.GOLD));
			} else if (flareIn <= 0) {
				flareIn = between(p5.flareMinSeconds, p5.flareMaxSeconds);
				burstTicks = MetaConfig.ticks(p5.burstSeconds);
			}
			if (--flipIn <= 0) {
				flipIn = between(p5.turnMinSeconds, p5.turnMaxSeconds);
				turn = -turn; // it doubles back
			}
		}
		weave += 0.013;
		bob += 0.021;
		double mid = (c.phase5HaloOrbitMin + c.phase5HaloOrbitMax) / 2, amp = (c.phase5HaloOrbitMax - c.phase5HaloOrbitMin) / 2;
		double r = mid + amp * Math.sin(weave);
		if (out) {
			angle += turn * speed / r;
		}
		Vec3 want = new Vec3(middle.x + Math.cos(angle) * r, Arena.SURFACE + p5.haloHeight + p5.haloHeightSwing * Math.sin(bob) - getBbHeight() / 2,
				middle.z + Math.sin(angle) * r);
		Vec3 to = want.subtract(position());
		double d = to.length();
		if (!out && d < 3) {
			out = true;
		}
		double step = out && !anchored() ? Math.max(speed, Math.min(d, speed * 1.6)) : speed;
		Vec3 v = d < 0.01 ? Vec3.ZERO : to.scale(Math.min(d, step) / d);
		setDeltaMovement(v);
		setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
		if (tickCount % 30 == 0) {
			level.playSound(null, blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 4f, anchored() ? 0.6f : 1.7f);
		}
	}

	/** A wait of somewhere between these, in ticks. */
	private int between(double minSeconds, double maxSeconds) {
		int min = MetaConfig.ticks(minSeconds), max = MetaConfig.ticks(maxSeconds);
		return min + random.nextInt(Math.max(1, max - min + 1));
	}

	private void anchor(ServerLevel level, Fight f, ServerPlayer by) {
		anchorTicks = (f.solo() ? Metacelestial.config.phase5AnchorSoloSeconds : Metacelestial.config.phase5AnchorSeconds) * 20;
		tagger = by.getUUID();
		entityData.set(ANCHORED, true);
		Vec3 at = center();
		level.playSound(null, blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 8f, 0.5f);
		level.playSound(null, blockPosition(), SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.HOSTILE, 8f, 1.2f);
		Net.burst(level, Net.RIPPLE, at, 8, Palette.MINT);
		Net.banner(level, "metacelestial.banner.anchored", Palette.MINT, 80);
	}

	private void release(ServerLevel level) {
		entityData.set(ANCHORED, false);
		// away from whoever tagged it
		ServerPlayer by = tagger == null ? null : level.getServer().getPlayerList().getPlayer(tagger);
		if (by != null && by.level() == level) {
			Vec3 tangent = new Vec3(-Math.sin(angle), 0, Math.cos(angle));
			Vec3 away = position().subtract(by.position());
			turn = tangent.dot(away) >= 0 ? 1 : -1;
		}
		burstTicks = MetaConfig.ticks(Metacelestial.config.phase5.releaseBurstSeconds);
		flareIn = 200;
		flipIn = 200;
		level.playSound(null, blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 8f, 0.6f);
	}

	@Override
	public boolean isPickable() {
		return isAlive();
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!(level() instanceof ServerLevel level) || !isAlive()) {
			return false;
		}
		Fight f = Fight.get();
		if (f == null || !(source.getEntity() instanceof ServerPlayer by) || amount <= 0) {
			return false;
		}
		Vec3 at = center();
		if (!anchored()) {
			if (by.position().distanceTo(at) > Metacelestial.config.phase5.tagRange) {
				// too far to tag: it has to be caught first
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 6, 1, 1, 1, 0.1);
				if (tickCount - hintTick > 60) {
					hintTick = tickCount;
					Net.to(by, new Net.Banner("metacelestial.banner.halo_far", Palette.GOLD, 50));
				}
				return false;
			}
			anchor(level, f, by);
		}
		hp -= amount;
		entityData.set(HEALTH, (float) Math.max(0, hp / maxHp));
		level.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 5f, 0.7f);
		if (hp <= 0 && f.logic instanceof P5Sundered p5) {
			p5.haloBroken();
		}
		return true;
	}

	/** Debug (/metacelestial gate solve). */
	void shatter() {
		Vec3 at = center();
		if (level() instanceof ServerLevel level) {
			Net.burst(level, Net.SHATTER, at, 10, Palette.GOLD);
			level.playSound(null, blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 8f, 0.5f);
		}
		discard();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "spin", 6, state -> state.setAndContinue(anchored() ? STRAIN : SPIN)));
		controllers.add(new AnimationController<>(this, "flare", 0, state -> PlayState.STOP).triggerableAnim("flare", FLARE));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(12);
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
