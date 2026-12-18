package moonahmc.metacelestial.world;

import java.util.List;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.Metacelestial;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A black sphere with a ring of bent light round it. Two kinds:
 * <ul>
 * <li><b>The way in</b> (overworld, radius 2.5): left where the Wither collapsed. It sinks until its underside is
 * head-high off the ground, so nobody has to fly or jump: walk in under it and it takes you to the arena. It stays while the fight it led to is
 * going. If nobody goes in for 5 minutes it closes and gives the egg back; if the fight is lost it closes and gives
 * the egg back (the Nether Star is the price); if the fight is won it just closes.</li>
 * <li><b>The way out</b> (arena, radius 3, no disk): where the boss died, inside a ring of bedrock. Touching it takes
 * you to your bed or the world spawn. It goes when the arena has been empty for a minute, or a new fight starts.</li>
 * </ul>
 * It hums and pulls particles in. It never pulls players.
 */
public final class SingularityPortal extends Entity {
	public static final byte IN = 0, OUT = 1;
	private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(SingularityPortal.class, EntityDataSerializers.BYTE);
	/** Ticks since it began to close (0 = open). It's gone at CLOSE_TICKS. */
	private static final EntityDataAccessor<Integer> CLOSING = SynchedEntityData.defineId(SingularityPortal.class, EntityDataSerializers.INT);
	public static final int CLOSE_TICKS = 24;
	/** How far off the ground the bottom of the way in comes to rest. */
	private static final double HOVER = 1.6;

	/** The fight this led to (0 = nobody has gone in yet). */
	private int fight;
	private int age;
	private boolean dropEgg;
	private int emptyTicks;

	public SingularityPortal(EntityType<? extends SingularityPortal> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	/** The way in, where the Wither collapsed (`center` is the middle of the sphere). */
	static SingularityPortal open(ServerLevel level, Vec3 center) {
		SingularityPortal p = new SingularityPortal(Content.SINGULARITY.get(), level);
		p.setPos(center.x, center.y - 2.5, center.z);
		level.addFreshEntity(p);
		return p;
	}

	/** The way out, sitting on the sea where the boss died. */
	public static SingularityPortal openExit(ServerLevel arena, Vec3 at) {
		SingularityPortal p = new SingularityPortal(Content.SINGULARITY.get(), arena);
		p.entityData.set(KIND, OUT);
		p.setPos(at.x, Arena.SURFACE + 0.5, at.z);
		arena.addFreshEntity(p);
		return p;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(KIND, IN);
		builder.define(CLOSING, 0);
	}

	public byte kind() {
		return entityData.get(KIND);
	}

	public float radius() {
		return kind() == OUT ? 3f : 2.5f;
	}

	/** 1 = fully open, down to 0 as it closes. */
	public float open(float partial) {
		int c = entityData.get(CLOSING);
		return c <= 0 ? Math.min(1f, (tickCount + partial) / 20f) : Math.max(0f, 1f - (c + partial) / CLOSE_TICKS);
	}

	public Vec3 center() {
		return new Vec3(getX(), getY() + radius(), getZ());
	}

	/** Start closing; `egg` = give the Metacelestial Dragon Egg back as it goes. */
	public void close(boolean egg) {
		if (entityData.get(CLOSING) == 0) {
			dropEgg = egg;
			entityData.set(CLOSING, 1);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) {
			clientTick();
			return;
		}
		int closing = entityData.get(CLOSING);
		if (closing > 0) {
			if (closing >= CLOSE_TICKS) {
				Vec3 c = center();
				Net.near(level, c, 96, new Net.Burst(Net.FLASH, c.x, c.y, c.z, 5f, Palette.BONE));
				level.playSound(null, blockPosition(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.HOSTILE, 1.5f, 0.5f);
				if (dropEgg) {
					ItemEntity item = new ItemEntity(level, c.x, c.y, c.z, new ItemStack(Content.EGG_ITEM.get()));
					item.setDefaultPickUpDelay();
					item.setUnlimitedLifetime();
					level.addFreshEntity(item);
				}
				discard();
			} else {
				entityData.set(CLOSING, closing + 1);
			}
			return;
		}
		age++;
		if (age % 80 == 1) {
			level.playSound(null, blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 1.2f, 0.5f);
		}
		if (kind() == IN) {
			tickIn(level);
		} else {
			tickOut(level);
		}
	}

	private void tickIn(ServerLevel level) {
		// sink until the bottom of the sphere is head-high off the ground: you walk in under it
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(position()).getX(), BlockPos.containing(position()).getZ());
		double target = ground + HOVER;
		if (getY() > target + 0.02) {
			setPos(getX(), Math.max(target, getY() - 0.06), getZ());
		}
		ServerLevel arena = Arena.level(level.getServer());
		if (arena == null) {
			return;
		}
		Vec3 c = center();
		// a copy: taking a player to another world takes them off this world's list while we walk it
		for (ServerPlayer p : List.copyOf(level.players())) {
			if (!p.isSpectator() && p.isAlive() && !p.isOnPortalCooldown() && touches(p, c)) {
				p.setPortalCooldown(moonahmc.metacelestial.MetaConfig.ticks(Metacelestial.config.portalCooldownSeconds));
				level.playSound(null, p.blockPosition(), SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.4f, 0.6f);
				Arena.enter(p);
				fight = ArenaState.get(arena).fightId;
			}
		}
		ArenaState state = ArenaState.get(arena);
		if (fight == 0) {
			// a second ritual while a fight is on leads to that same fight; otherwise it waits for someone
			if (age >= Metacelestial.config.portalIdleSeconds * 20) {
				close(true);
			}
		} else if (age % 20 == 0) {
			byte result = state.result(fight);
			if (result == ArenaState.WON) {
				close(false);
			} else if (result == ArenaState.LOST) {
				close(true);
			}
		}
	}

	/** Any part of the player is in the sphere (with a little grace: it should be easy to walk into). */
	private boolean touches(ServerPlayer p, Vec3 c) {
		AABB box = p.getBoundingBox();
		double x = Mth.clamp(c.x, box.minX, box.maxX), y = Mth.clamp(c.y, box.minY, box.maxY), z = Mth.clamp(c.z, box.minZ, box.maxZ);
		double reach = radius() + 0.4;
		return c.distanceToSqr(x, y, z) <= reach * reach;
	}

	private void tickOut(ServerLevel level) {
		Vec3 c = center();
		// a copy: taking a player to another world takes them off this world's list while we walk it
		for (ServerPlayer p : List.copyOf(level.players())) {
			if (!p.isSpectator() && p.isAlive() && !p.isOnPortalCooldown() && touches(p, c)) {
				p.setPortalCooldown(moonahmc.metacelestial.MetaConfig.ticks(Metacelestial.config.portalCooldownSeconds));
				level.playSound(null, p.blockPosition(), SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.4f, 0.6f);
				Arena.leave(p);
			}
		}
		emptyTicks = level.players().isEmpty() ? emptyTicks + 1 : 0;
		if (emptyTicks > 20 * Metacelestial.config.exitPortalEmptySeconds || (age > 100 && ArenaState.get(level).active)) {
			close(false);
		}
	}

	private void clientTick() {
		// a light pull of particles from up to 8 blocks out
		Vec3 c = center();
		float open = open(0);
		for (int i = 0; i < 2 && open > 0.2f; i++) {
			double a = random.nextDouble() * Math.PI * 2;
			double b = (random.nextDouble() - 0.5) * Math.PI;
			double d = radius() + 1 + random.nextDouble() * 6;
			double x = Math.cos(a) * Math.cos(b) * d, y = Math.sin(b) * d, z = Math.sin(a) * Math.cos(b) * d;
			level().addParticle(i == 0 ? ParticleTypes.PORTAL : ParticleTypes.REVERSE_PORTAL, c.x + x, c.y + y, c.z + z, -x * 0.9, -y * 0.9, -z * 0.9);
		}
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 256 * 256;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		entityData.set(KIND, tag.getByte("kind"));
		fight = tag.getInt("fight");
		age = tag.getInt("age");
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putByte("kind", kind());
		tag.putInt("fight", fight);
		tag.putInt("age", age);
	}
}
