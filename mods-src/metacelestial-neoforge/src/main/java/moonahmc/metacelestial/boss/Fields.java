package moonahmc.metacelestial.boss;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The Inversion Fields that are up right now. A placed Calcified Nucleoagglomerate and a thrown Unstable Anomaly each
 * say "I'm still here" every tick (touch); a field that stops saying so is gone a moment later. In phase 7, ranged
 * damage from a player standing inside one goes through the Horizon Veil.
 */
public final class Fields {
	public static final class Field {
		public final ResourceKey<Level> level;
		public final Vec3 center;
		public double radius;
		/** True for the block's full field, false for the Anomaly's small one. */
		public boolean full;
		long seen;

		Field(ResourceKey<Level> level, Vec3 center) {
			this.level = level;
			this.center = center;
		}
	}

	private static final List<Field> FIELDS = new ArrayList<>();

	private Fields() {
	}

	public static void init() {
		NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
			if (!FIELDS.isEmpty()) {
				long now = e.getServer().getTickCount();
				FIELDS.removeIf(f -> now - f.seen > 5);
			}
		});
		NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> FIELDS.clear());
		// inside a field, the Veil bends your shots toward the boss: a little aim assist for standing in the dangerous place
		NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
			if (FIELDS.isEmpty() || !(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof Projectile shot)
					|| !(shot.getOwner() instanceof ServerPlayer by) || !Fight.veilUp(level) || !inside(level, by.position())) {
				return;
			}
			Fight f = Fight.get();
			Vec3 v = shot.getDeltaMovement();
			double speed = v.length();
			double cone = moonahmc.metacelestial.Metacelestial.config.fieldAimAssistDegrees, pull = moonahmc.metacelestial.Metacelestial.config.fieldAimAssistPull;
			if (f == null || f.boss == null || speed < 0.05 || cone <= 0 || pull <= 0) {
				return;
			}
			Vec3 to = f.boss.center().subtract(shot.position()).normalize();
			Vec3 dir = v.scale(1 / speed);
			if (dir.dot(to) > Math.cos(Math.toRadians(cone))) {
				shot.setDeltaMovement(dir.lerp(to, pull).normalize().scale(speed));
			}
		});
	}

	/** Called every tick by whatever makes the field. */
	public static void touch(ServerLevel level, Vec3 center, double radius, boolean full) {
		long now = level.getServer().getTickCount();
		for (Field f : FIELDS) {
			if (f.level == level.dimension() && f.center.distanceToSqr(center) < 0.01) {
				f.seen = now;
				f.radius = radius;
				f.full = full;
				return;
			}
		}
		Field f = new Field(level.dimension(), center);
		f.radius = radius;
		f.full = full;
		f.seen = now;
		FIELDS.add(f);
	}

	/** The field this point is inside, or null. */
	public static Field at(Level level, Vec3 point) {
		for (Field f : FIELDS) {
			if (f.level == level.dimension() && f.center.distanceToSqr(point) <= f.radius * f.radius) {
				return f;
			}
		}
		return null;
	}

	public static boolean inside(Level level, Vec3 point) {
		return at(level, point) != null;
	}

	/** The biggest field in that world (the boss hunts it), or null. */
	public static Field largest(Level level) {
		Field best = null;
		for (Field f : FIELDS) {
			if (f.level == level.dimension() && (best == null || f.radius > best.radius)) {
				best = f;
			}
		}
		return best;
	}
}
