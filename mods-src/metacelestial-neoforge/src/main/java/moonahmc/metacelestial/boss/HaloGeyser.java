package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A Halo Geyser: a mint ring on the water with a faint updraft over it. Stand in it or fly through it and it throws you
 * about 40 blocks straight up, with a moment of slow falling at the top: enough to open an elytra and glide, so one
 * firework is all anyone needs. It dims for a few seconds after someone uses it. It never hurts anyone and the boss
 * leaves it alone.
 */
public final class HaloGeyser extends Entity {
	/** How wide it is (geyserRadius). */
	public static double radius(Level level) {
		return Metacelestial.cfg(level).geyserRadius;
	}

	/** How high the updraft catches you (geyserColumnHeight). */
	public static double column(Level level) {
		return Metacelestial.cfg(level).geyserColumnHeight;
	}
	private static final EntityDataAccessor<Boolean> READY = SynchedEntityData.defineId(HaloGeyser.class, EntityDataSerializers.BOOLEAN);

	private int cooldown;
	int fightId;

	public HaloGeyser(EntityType<? extends HaloGeyser> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	static HaloGeyser spawn(Fight fight, double x, double z) {
		HaloGeyser g = new HaloGeyser(Content.GEYSER.get(), fight.level);
		g.fightId = fight.state.fightId;
		g.setPos(x, Arena.SURFACE, z);
		fight.level.addFreshEntity(g);
		return g;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(READY, true);
	}

	public boolean ready() {
		return entityData.get(READY);
	}

	/** The upward speed that carries a player about `height` blocks (gravity 0.08 a tick, drag 0.98). */
	public static double launchSpeed(double height) {
		for (double v0 = 0.4; v0 < 8; v0 += 0.05) {
			double v = v0, h = 0;
			while (v > 0) {
				h += v;
				v = (v - 0.08) * 0.98;
			}
			if (h >= height) {
				return v0;
			}
		}
		return 8;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) {
			if (ready() && tickCount % 2 == 0) {
				double a = random.nextDouble() * Math.PI * 2, r = random.nextDouble() * radius(level());
				level().addParticle(ParticleTypes.END_ROD, getX() + Math.cos(a) * r, getY() + 0.1, getZ() + Math.sin(a) * r, 0, 0.25 + random.nextDouble() * 0.2, 0);
			}
			return;
		}
		Fight f = Fight.get();
		if (f == null || f.state.fightId != fightId) {
			discard();
			return;
		}
		if (cooldown > 0) {
			if (--cooldown == 0) {
				entityData.set(READY, true);
				level.playSound(null, blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 0.6f, 1.6f);
			}
			return;
		}
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !p.isAlive()) {
				continue;
			}
			double dx = p.getX() - getX(), dz = p.getZ() - getZ();
			double radius = radius(level);
			if (dx * dx + dz * dz <= radius * radius && p.getY() >= getY() - 1.2 && p.getY() <= getY() + column(level)) {
				launch(level, p);
				return;
			}
		}
	}

	private void launch(ServerLevel level, ServerPlayer p) {
		double v = launchSpeed(Metacelestial.config.geyserLaunchHeight);
		Net.to(p, new Net.Push(0, (float) v, 0));
		p.resetFallDistance();
		// slow falling only matters once you start to drop: the ride up, then a second and a half at the top
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, (int) (v / 0.08 * 0.75) + 30, 0, false, false, true));
		cooldown = Math.max(1, Metacelestial.config.geyserCooldownSeconds * 20);
		entityData.set(READY, false);
		Vec3 at = position();
		level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1, at.z, 40, 1.0, 2.0, 1.0, 0.3);
		level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.2, at.z, 60, 1.4, 0.2, 1.4, 0.4);
		level.playSound(null, blockPosition(), SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.NEUTRAL, 1.4f, 1.2f);
		Net.near(level, at, 128, new Net.Burst(Net.RIPPLE, at.x, at.y, at.z, (float) radius(level) * 2, 0xCCF5AC));
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(Math.max(0, radius(level()) - 2.5), 0, Math.max(0, radius(level()) - 2.5)).expandTowards(0, column(level()) + 30, 0);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 320 * 320;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}
}
