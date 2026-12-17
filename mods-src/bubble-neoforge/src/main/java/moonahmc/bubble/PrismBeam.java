package moonahmc.bubble;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * The Prism Blade's beam: flies straight (no gravity) for about 80 blocks, through every mob in its way (each hit
 * once), and stops at the first solid block. Drawn as a big spinning copy of the blade (client/PrismBeamRenderer)
 * with a rainbow trail.
 */
public class PrismBeam extends Projectile {
	static final double SPEED = 2.0;
	static final int LIFE = 40;
	/** How far either side of its path it hits. */
	static final double WIDTH = 1.0;

	private final Set<Integer> hit = new HashSet<>();

	public PrismBeam(EntityType<? extends PrismBeam> type, Level level) {
		super(type, level);
		setNoGravity(true);
	}

	public PrismBeam(Level level, Player owner) {
		this(ModContent.PRISM_BEAM.get(), level);
		setOwner(owner);
		Vec3 look = owner.getLookAngle();
		setPos(owner.getX() + look.x, owner.getEyeY() - 0.2 + look.y, owner.getZ() + look.z);
		setDeltaMovement(look.scale(SPEED));
		face(look);
	}

	private void face(Vec3 v) {
		setYRot((float) (Mth.atan2(v.x, v.z) * Mth.RAD_TO_DEG));
		setXRot((float) (Mth.atan2(v.y, v.horizontalDistance()) * Mth.RAD_TO_DEG));
		yRotO = getYRot();
		xRotO = getXRot();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double d) {
		return d < 128 * 128;
	}

	@Override
	public void tick() {
		super.tick();
		Vec3 v = getDeltaMovement();
		Vec3 from = position();
		Vec3 to = from.add(v);
		HitResult wall = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (wall.getType() != HitResult.Type.MISS) {
			to = wall.getLocation();
		}
		if (level().isClientSide) {
			trail(from, to);
		} else {
			Entity owner = getOwner();
			if (owner instanceof Player p) {
				AABB box = new AABB(from, to).inflate(WIDTH);
				for (Entity e : level().getEntities(this, box, e -> DevItems.target(e, p) && !hit.contains(e.getId()))) {
					hit.add(e.getId());
					DevItems.strike(e, p);
					if (level() instanceof ServerLevel sl) {
						sl.sendParticles(ParticleTypes.FLASH, e.getX(), e.getY(0.5), e.getZ(), 1, 0, 0, 0, 0);
						sl.sendParticles(ParticleTypes.END_ROD, e.getX(), e.getY(0.5), e.getZ(), 12, 0.3, 0.5, 0.3, 0.15);
					}
				}
			}
			if (wall.getType() != HitResult.Type.MISS || tickCount > LIFE || owner == null) {
				if (level() instanceof ServerLevel sl) {
					sl.sendParticles(ParticleTypes.END_ROD, to.x, to.y, to.z, 20, 0.2, 0.2, 0.2, 0.2);
					sl.playSound(null, to.x, to.y, to.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1f, 1.5f);
				}
				discard();
				return;
			}
		}
		setPos(to.x, to.y, to.z);
		face(v);
	}

	/** Rainbow dust along the path, a different colour each step. */
	private void trail(Vec3 from, Vec3 to) {
		for (int i = 0; i < 6; i++) {
			double f = i / 6.0;
			float h = ((tickCount * 6 + i) % 36) / 36f;
			int rgb = java.awt.Color.HSBtoRGB(h, 0.8f, 1f);
			var dust = new DustParticleOptions(new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f), 1.6f);
			level().addParticle(dust, Mth.lerp(f, from.x, to.x) + (random.nextDouble() - 0.5) * 0.6,
					Mth.lerp(f, from.y, to.y) + (random.nextDouble() - 0.5) * 0.6, Mth.lerp(f, from.z, to.z) + (random.nextDouble() - 0.5) * 0.6, 0, 0, 0);
		}
		if (tickCount % 2 == 0) {
			level().addParticle(ParticleTypes.END_ROD, to.x, to.y, to.z, 0, 0, 0);
		}
	}

	/** Never saved: a beam is gone in two seconds anyway. */
	@Override
	public boolean shouldBeSaved() {
		return false;
	}
}
