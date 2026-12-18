package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Nucleophilic Bone Particles as they lie in the world (the item, not Minecraft's particles). One that drops from a
 * broken Ossified Skull glows and drifts slowly up toward the sky's black hole, so on foot you have a few seconds and
 * after that someone has to fly for it. It's pulled lightly to a player within 3 blocks, and it's gone after 25 seconds.
 * Only the ones the fight drops do this: one you throw out of your inventory is an ordinary item.
 */
public final class BoneParticles {
	/** Marks an item entity as a drifting drop. */
	private static final String TAG = "metacelestial_drift";

	private BoneParticles() {
	}

	public static void init() {
		NeoForge.EVENT_BUS.addListener((EntityTickEvent.Post e) -> {
			if (e.getEntity() instanceof ItemEntity item && !item.level().isClientSide && item.getPersistentData().getBoolean(TAG)) {
				drift(item);
			}
		});
	}

	/** A bone particle appears here and starts to drift. */
	public static void drop(ServerLevel level, Vec3 at) {
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Content.BONE_PARTICLE.get()), 0, 0, 0);
		item.setNoGravity(true);
		item.setGlowingTag(true);
		item.setPickUpDelay((int) Math.round(Metacelestial.config.boneParticlePickupSeconds * 20));
		item.lifespan = Metacelestial.config.boneParticleLifetimeSeconds * 20;
		item.getPersistentData().putBoolean(TAG, true);
		level.addFreshEntity(item);
		level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 8, 0.2, 0.2, 0.2, 0.03);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.2f, 1.6f);
	}

	private static void drift(ItemEntity item) {
		double speed = Metacelestial.config.boneParticleDriftSpeed / 20.0;
		// mostly up, a little toward the black hole
		Vec3 v = new Vec3(Arena.HOLE_DIR.x * 0.3, 1, Arena.HOLE_DIR.z * 0.3).normalize().scale(speed);
		Player near = item.level().getNearestPlayer(item, Metacelestial.config.boneParticlePullRadius);
		if (near != null && !near.isSpectator()) {
			Vec3 to = near.getBoundingBox().getCenter().subtract(item.position());
			double d = to.length();
			if (d > 0.05) {
				v = v.add(to.scale(Metacelestial.config.boneParticlePullSpeed / 20 / d));
			}
		}
		item.setDeltaMovement(v);
		item.hasImpulse = true;
		if (item.tickCount % 10 == 0 && item.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.END_ROD, item.getX(), item.getY() + 0.2, item.getZ(), 1, 0.05, 0.05, 0.05, 0.0);
		}
	}
}
