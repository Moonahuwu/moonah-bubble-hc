package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.Metacelestial;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.function.Consumer;

/**
 * Everything the fight throws. There are two kinds, and you can always tell which is which:
 * <ul>
 * <li><b>Ossified</b>: the game's pale blue wither skull in a gold outline, shedding bone dust. One hit of anything
 * breaks it, and a broken one can drop a bone particle. It hurts less.</li>
 * <li><b>Void</b>: the game's black wither skull in a magenta outline. It can't be hit: shots go straight through it (a
 * magenta ripple shows that). It hurts more; it's the one you dodge.</li>
 * </ul>
 * A <b>comet</b> is a big Void one that falls on a marked spot. Skulls fly in a straight line, don't care about water,
 * and break on a block.
 */
public final class MetaSkull extends Entity {
	public static final byte OSSIFIED = 0, VOID = 1, COMET = 2;
	private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(MetaSkull.class, EntityDataSerializers.BYTE);
	private static final DustParticleOptions BONE_DUST = new DustParticleOptions(new Vector3f(0.98f, 0.97f, 0.94f), 0.7f);
	private static final DustParticleOptions RIPPLE = new DustParticleOptions(new Vector3f(0.82f, 0.25f, 0.5f), 1.2f);

	/** Share of the victim's maximum health. */
	public double damage = 0.12;
	public int life = 160;
	/** Can a broken Ossified one drop a bone particle? (Not the ones adds fire.) */
	public boolean drops = true;
	/** Comets: called when it lands. */
	public Consumer<MetaSkull> onImpact;
	/** Comets: where it lands. */
	public Vec3 target;

	public MetaSkull(EntityType<? extends MetaSkull> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	public static MetaSkull shoot(ServerLevel level, byte kind, Vec3 from, Vec3 velocity, int life, double damage) {
		MetaSkull s = new MetaSkull(Content.SKULL.get(), level);
		s.entityData.set(KIND, kind);
		s.refreshDimensions();
		s.setPos(from.x, from.y - s.getBbHeight() / 2, from.z);
		s.setDeltaMovement(velocity);
		s.life = life;
		s.damage = damage;
		s.face(velocity);
		level.addFreshEntity(s);
		return s;
	}

	private void face(Vec3 v) {
		double h = Math.sqrt(v.x * v.x + v.z * v.z);
		setYRot((float) (Math.toDegrees(Math.atan2(v.x, v.z))));
		setXRot((float) (Math.toDegrees(Math.atan2(v.y, h))));
		yRotO = getYRot();
		xRotO = getXRot();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(KIND, OSSIFIED);
	}

	public byte kind() {
		return entityData.get(KIND);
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
		moonahmc.metacelestial.MetaConfig.Skulls c = Metacelestial.cfg(level()).skulls;
		float size = (float) (kind() == COMET ? c.cometSize : c.size);
		return EntityDimensions.scalable(size, size);
	}

	@Override
	public void recreateFromPacket(ClientboundAddEntityPacket packet) {
		super.recreateFromPacket(packet);
		// keep flying on the client between the server's position updates
		setDeltaMovement(packet.getXa(), packet.getYa(), packet.getZa());
		face(getDeltaMovement());
	}

	@Override
	public void tick() {
		super.tick();
		Vec3 v = getDeltaMovement();
		setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
		byte kind = kind();
		if (!(level() instanceof ServerLevel level)) {
			if (kind == OSSIFIED && tickCount % 3 == 0) {
				level().addParticle(BONE_DUST, getX(), getY() + 0.45, getZ(), 0, -0.02, 0);
			} else if (kind == COMET) {
				level().addParticle(ParticleTypes.REVERSE_PORTAL, getX() + (random.nextDouble() - 0.5) * 2, getY() + 1.3 + (random.nextDouble() - 0.5) * 2,
						getZ() + (random.nextDouble() - 0.5) * 2, -v.x * 0.2, -v.y * 0.2, -v.z * 0.2);
			}
			return;
		}
		if (kind == COMET) {
			if (target != null && (getY() <= target.y || tickCount >= life)) {
				if (onImpact != null) {
					onImpact.accept(this);
				}
				discard();
			} else if (tickCount >= life + 40) {
				discard();
			}
			return;
		}
		if (tickCount >= life) {
			fizzle(level);
			return;
		}
		Vec3 c = getBoundingBox().getCenter();
		BlockState in = level.getBlockState(BlockPos.containing(c));
		if (in.blocksMotion() && !in.is(Blocks.BEDROCK)) {
			fizzle(level);
			return;
		}
		AABB box = getBoundingBox().inflate(Metacelestial.config.skulls.hitMargin);
		for (ServerPlayer p : level.players()) {
			if (p.isAlive() && !p.isSpectator() && p.getBoundingBox().intersects(box)) {
				if (Attacks.hurt(p, damage, Attacks.SERAPH, this)) {
					level.playSound(null, p.blockPosition(), SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 0.5f, kind == VOID ? 0.6f : 1.4f);
				}
				fizzle(level);
				return;
			}
		}
		if (kind == VOID && tickCount % 2 == 0) {
			// a shot that passes through shows it did nothing
			for (Entity e : level.getEntities(this, box.inflate(0.4), x -> x instanceof Projectile)) {
				level.sendParticles(RIPPLE, e.getX(), e.getY(), e.getZ(), 6, 0.25, 0.25, 0.25, 0.0);
				level.playSound(null, e.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 0.5f, 0.5f);
				break;
			}
		}
	}

	private void fizzle(ServerLevel level) {
		Vec3 c = getBoundingBox().getCenter();
		if (kind() == OSSIFIED) {
			level.sendParticles(BONE_DUST, c.x, c.y, c.z, 6, 0.2, 0.2, 0.2, 0.0);
		} else {
			level.sendParticles(RIPPLE, c.x, c.y, c.z, 4, 0.2, 0.2, 0.2, 0.0);
		}
		discard();
	}

	// ---- being shot

	@Override
	public boolean isPickable() {
		return kind() == OSSIFIED && isAlive();
	}

	@Override
	public float getPickRadius() {
		return (float) Metacelestial.cfg(level()).skulls.aimMargin; // a generous hitbox, by default
	}

	@Override
	public boolean isAttackable() {
		return kind() == OSSIFIED;
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!(level() instanceof ServerLevel level) || kind() != OSSIFIED || !isAlive()) {
			return false;
		}
		if (!(source.getEntity() instanceof ServerPlayer)) {
			return false;
		}
		Vec3 c = getBoundingBox().getCenter();
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), c.x, c.y, c.z, 14, 0.25, 0.25, 0.25, 0.1);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.SKELETON_HURT, SoundSource.HOSTILE, 1.0f, 0.6f);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.HOSTILE, 1.2f, 1.3f);
		Net.near(level, c, 64, new Net.Burst(Net.SHATTER, c.x, c.y, c.z, 0.8f, Palette.GOLD));
		if (drops && random.nextDouble() < Metacelestial.config.boneParticleDropChance) {
			BoneParticles.drop(level, c);
			Fight f = Fight.get();
			if (f != null) {
				f.boneDropped();
			}
		}
		discard();
		return true;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 160 * 160;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}
}
