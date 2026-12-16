package moonahmc.saprocelestial.boss;

import moonahmc.saprocelestial.Content;
import moonahmc.saprocelestial.Net;
import moonahmc.saprocelestial.Palette;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * One of the two false bosses the wheel's Mirror makes. It looks exactly like the real one, but casts no shimmer on
 * the water under it. Hit one and it pops into a ring of Void skulls.
 */
public final class SaproIllusion extends Entity implements GeoEntity {
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	int fightId;

	public SaproIllusion(EntityType<? extends SaproIllusion> type, Level level) {
		super(type, level);
		noPhysics = true;
		setNoGravity(true);
	}

	static SaproIllusion spawn(Fight f, Vec3 at, float yaw) {
		SaproIllusion i = new SaproIllusion(Content.ILLUSION.get(), f.level);
		i.fightId = f.state.fightId;
		i.setPos(at.x, at.y, at.z);
		i.setYRot(yaw);
		f.level.addFreshEntity(i);
		return i;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public void tick() {
		super.tick();
		if (level() instanceof ServerLevel) {
			Fight f = Fight.get();
			if (f == null || f.state.fightId != fightId) {
				discard();
				return;
			}
			// it watches whoever the real one watches
			ServerPlayer t = f.target();
			if (t != null) {
				setYRot((float) (Math.toDegrees(Math.atan2(t.getZ() - getZ(), t.getX() - getX())) - 90));
			}
		}
	}

	@Override
	public boolean isPickable() {
		return isAlive();
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!(level() instanceof ServerLevel level) || !isAlive() || !(source.getEntity() instanceof ServerPlayer)) {
			return false;
		}
		Fight f = Fight.get();
		Vec3 c = getBoundingBox().getCenter();
		Net.burst(level, Net.SHATTER, c, 5, Palette.BONE);
		level.playSound(null, blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 5f, 0.8f);
		level.playSound(null, blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 5f, 0.8f);
		if (f != null) {
			Attacks.skullRing(f, c, 6, SaproSkull.VOID, 0.4, 120);
		}
		discard();
		return true;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "movement", 8, state -> state.setAndContinue(IDLE)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 256 * 256;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}
}
