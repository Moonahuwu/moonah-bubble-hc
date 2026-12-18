package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A Dying Star: a wither skeleton as the game paints it, very fast, with its stone sword (the sword is only drawn: see
 * the client's renderer, which uses whatever stone sword texture is loaded). They come in packs, run straight at a
 * player across the sea and hit for a little (a flat dyingStarDamage, no debuff of any kind). However many crowd one
 * player, that player takes one hit a second from the lot of them: a pack is a nuisance, not an execution. They're
 * there to be in the way and to cost ammunition, and for one thing more: <b>they can't follow you under the water</b>.
 * Dive and the ones chasing you lose you and mill about until someone is on the surface again.
 * <p>
 * No pathfinding: the sea is flat and open, so it just runs at its target.
 */
public final class DyingStar extends Monster {
	/** When each player was last hit by one (the level's game time). */
	private static final Map<UUID, Long> LAST_HIT = new HashMap<>();
	private ServerPlayer prey;
	private int lost, hitIn, wanderIn;
	private Vec3 wander;

	public DyingStar(EntityType<? extends DyingStar> type, Level level) {
		super(type, level);
		xpReward = 2;
	}

	/** Bring one in at this spot on the sea, with a flash. */
	static DyingStar spawn(Fight f, Vec3 at) {
		DyingStar s = new DyingStar(Content.DYING_STAR.get(), f.level);
		Fight.attribute(s, net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, Metacelestial.config.dyingStarHealth);
		Fight.attribute(s, net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED, Metacelestial.config.dyingStarSpeed);
		s.setHealth(s.getMaxHealth());
		s.xpReward = Metacelestial.config.dyingStarXp;
		s.setPos(at.x, Arena.SURFACE, at.z);
		s.setYRot(f.random.nextFloat() * 360);
		f.level.addFreshEntity(s);
		Net.burst(f.level, Net.FLASH, at.add(0, 1.2, 0), 2.5, Palette.BONE);
		f.level.playSound(null, BlockPos.containing(at), SoundEvents.WITHER_SKELETON_AMBIENT, SoundSource.HOSTILE, 2f, 1.7f);
		return s;
	}

	@Override
	protected void registerGoals() {
	}

	@Override
	protected void customServerAiStep() {
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		Fight f = Fight.get();
		if (f == null || f.level != level) {
			if (tickCount % 20 == 0) {
				discard();
			}
			return;
		}
		if (isInWater()) {
			// knocked under: it comes back up, through the surface (which is only solid from above)
			Vec3 v = getDeltaMovement();
			setDeltaMovement(v.x * 0.8, Math.min(0.5, v.y + 0.12), v.z * 0.8);
		}
		if (hitIn > 0) {
			hitIn--;
		}
		if (prey != null && !chasable(prey)) {
			// they dived (or died, or left): it has no idea where they went
			if (prey.isAlive() && Attacks.dived(prey, 1.0)) {
				int min = moonahmc.metacelestial.MetaConfig.ticks(Metacelestial.config.dyingStarLostMinSeconds);
				int max = moonahmc.metacelestial.MetaConfig.ticks(Metacelestial.config.dyingStarLostMaxSeconds);
				lost = min + random.nextInt(Math.max(1, max - min + 1));
			}
			prey = null;
		}
		if (lost > 0) {
			lost--;
		}
		if (prey == null && lost <= 0 && tickCount % 5 == 0) {
			prey = pick(f);
		}
		setTarget(prey);
		setAggressive(prey != null); // the client raises its sword arm by this
		if (prey == null) {
			mill();
			return;
		}
		double dx = prey.getX() - getX(), dz = prey.getZ() - getZ();
		double flat = Math.sqrt(dx * dx + dz * dz), dy = prey.getY() - getY();
		getLookControl().setLookAt(prey, 30, 30);
		if (flat > 1.3) {
			getMoveControl().setWantedPosition(prey.getX(), Arena.SURFACE, prey.getZ(), 1.0);
		}
		if (flat < Metacelestial.config.dyingStarReach && dy > -2.5 && dy < 3.2 && hitIn <= 0) {
			hitIn = moonahmc.metacelestial.MetaConfig.ticks(Metacelestial.config.dyingStarSwingSeconds);
			swing(InteractionHand.MAIN_HAND);
			long now = level.getGameTime();
			Long last = LAST_HIT.get(prey.getUUID());
			// a player is hit once in dyingStarHitSeconds, whichever star it is
			if (last == null || now - last >= moonahmc.metacelestial.MetaConfig.ticks(Metacelestial.config.dyingStarHitSeconds) || now < last) {
				// a flat little hit, and nothing else: no Wither, and its own damage type so that it is the same on Hard
				// as on Easy (a mob's ordinary attack is half as much again on Hard, which a hardcore world always is)
				if (prey.hurt(damageSources().source(Attacks.STAR, this), (float) Metacelestial.config.dyingStarDamage)) {
					LAST_HIT.put(prey.getUUID(), now);
				}
				level.playSound(null, blockPosition(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.HOSTILE, 1f, 1.4f);
			}
		}
	}

	private boolean chasable(ServerPlayer p) {
		double far = Metacelestial.config.dyingStarSightRange;
		return p.isAlive() && !p.isSpectator() && p.level() == level() && !Attacks.dived(p, 1.0) && p.distanceToSqr(this) < far * far;
	}

	/** The nearest player it could chase; one who can be hurt before one who can't. */
	private ServerPlayer pick(Fight f) {
		ServerPlayer best = null;
		double bestD = Double.MAX_VALUE;
		for (ServerPlayer p : f.live()) {
			if (!chasable(p)) {
				continue;
			}
			double d = p.distanceToSqr(this) + (p.isCreative() ? 1e6 : 0);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	/** Nobody to chase: it wanders a few steps at a time. */
	private void mill() {
		if (--wanderIn <= 0 || wander == null) {
			wanderIn = 25 + random.nextInt(30);
			double a = random.nextDouble() * Math.PI * 2, r = 2 + random.nextDouble() * 5;
			wander = new Vec3(getX() + Math.cos(a) * r, Arena.SURFACE, getZ() + Math.sin(a) * r);
		}
		if (wander.distanceToSqr(getX(), Arena.SURFACE, getZ()) > 1) {
			getMoveControl().setWantedPosition(wander.x, wander.y, wander.z, 0.45);
		}
	}

	@Override
	public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public void checkDespawn() {
	}

	@Override
	protected boolean shouldDespawnInPeaceful() {
		return false;
	}

	@Override
	public boolean canUsePortal(boolean allowPassengers) {
		return false;
	}

	@Override
	protected boolean shouldDropLoot() {
		return false;
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel level) {
			Vec3 c = getBoundingBox().getCenter();
			Net.near(level, c, 96, new Net.Burst(Net.SHATTER, c.x, c.y, c.z, 1.6f, Palette.BONE));
		}
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.WITHER_SKELETON_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.WITHER_SKELETON_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.WITHER_SKELETON_DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		playSound(SoundEvents.WITHER_SKELETON_STEP, 0.15f, 1.6f);
	}

	@Override
	public float getVoicePitch() {
		return 1.6f + random.nextFloat() * 0.2f;
	}
}
