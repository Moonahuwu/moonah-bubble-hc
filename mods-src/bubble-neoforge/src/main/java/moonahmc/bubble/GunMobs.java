package moonahmc.bubble;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;


/**
 * Gunner mobs (Guns: the rare zombie, skeleton, piglin or illager holding a TACZ gun) fire it, through TACZ's own
 * shooting like a player's gun, but in the players' favour (BubbleConfig.MobGuns):
 * <ul>
 * <li>short bursts with pauses: 3 to 5 shots from an automatic, single shots from the rest, long pauses for snipers;</li>
 * <li>their aim is off by a random few degrees every shot (spread), so they hit now and then up close and hardly ever
 * from far away (with the default 6: about 2 shots in 5 at 5 blocks, 1 in 6 at 10, 1 in 20 at 20); they don't lead a
 * moving target. They aim down the sights while they shoot, so TACZ's own hip-fire spread (5 degrees and more) doesn't
 * come on top: the spread setting alone decides how well they shoot;</li>
 * <li>their bullets do less damage and armour counts in full against them (see Guns);</li>
 * <li>an empty magazine takes them a couple of seconds to reload (with a sound), and they only shoot what they can
 * see, within range.</li>
 * </ul>
 * They never run out of ammo. Only loaded with TACZ installed.
 */
final class GunMobs {
	private GunMobs() {
	}

	/** Gives a gunner its shooting (new or loaded from the world; once). */
	static void arm(Mob mob, Guns.Gun gun) {
		boolean has = mob.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() instanceof Shoot);
		if (!has) {
			mob.goalSelector.addGoal(1, new Shoot(mob, gun));
		}
	}

	/**
	 * Shoots at whatever the mob is after. It claims none of the mob's controls (no goal flags), so the mob's own attack
	 * goal still walks it towards you (it needs both MOVE and LOOK; holding LOOK here used to keep gunners standing still).
	 */
	static final class Shoot extends Goal {
		private final Mob mob;
		private final Guns.Gun gun;
		private ItemStack drawn = ItemStack.EMPTY;
		private int pause;
		private int reload;
		private int shotsLeft;
		/** The first shot at a new target waits this long (you get a moment to react). */
		private int warmup;
		/** Why the last shot didn't go off (logged once each time it changes). */
		private ShootResult last;

		Shoot(Mob mob, Guns.Gun gun) {
			this.mob = mob;
			this.gun = gun;
		}

		private static BubbleConfig.MobGuns cfg() {
			return BubbleServer.config != null && BubbleServer.config.mobGuns != null ? BubbleServer.config.mobGuns : new BubbleConfig.MobGuns();
		}

		private LivingEntity target() {
			LivingEntity t = mob.getTarget();
			if (t == null && mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT)) {
				t = mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
			}
			if (t == null || !t.isAlive() || t instanceof Player p && (p.isCreative() || p.isSpectator())) {
				return null;
			}
			return t;
		}

		private boolean holding() {
			return IGun.getIGunOrNull(mob.getMainHandItem()) != null;
		}

		@Override
		public boolean canUse() {
			BubbleConfig.MobGuns c = cfg();
			LivingEntity t = c.shoot ? target() : null;
			return t != null && holding() && mob.distanceToSqr(t) <= (double) c.range * c.range;
		}

		@Override
		public boolean canContinueToUse() {
			return canUse();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void stop() {
			IGunOperator.fromLivingEntity(mob).aim(false);
		}

		@Override
		public void start() {
			warmup = 15 + mob.getRandom().nextInt(15);
			shotsLeft = 0;
			LivingEntity t = target();
			if (t != null) {
				Bubble.LOG.debug("Gunners: a {} takes aim at {} ({} blocks) with its {}", mob.getType().getDescriptionId(),
						t.getType().getDescriptionId(), Math.round(Math.sqrt(mob.distanceToSqr(t))), gun.id());
			}
		}

		@Override
		public void tick() {
			LivingEntity t = target();
			if (t == null) {
				return;
			}
			mob.getLookControl().setLookAt(t, 30f, 30f);
			IGunOperator op = IGunOperator.fromLivingEntity(mob);
			ItemStack held = mob.getMainHandItem();
			if (held != drawn) {
				op.draw(mob::getMainHandItem);
				drawn = held;
			}
			if (!op.getSynIsAiming()) {
				op.aim(true); // down the sights (during the warmup), so only BubbleConfig.MobGuns.spread decides the aim
			}
			if (reload > 0) {
				if (--reload == 0) {
					IGun g = IGun.getIGunOrNull(held);
					if (g != null) {
						g.setCurrentAmmoCount(held, gun.mag());
						g.setBulletInBarrel(held, true);
					}
					mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.HOSTILE, 0.8f, 1.3f);
				}
				return;
			}
			if (warmup > 0) {
				warmup--;
				return;
			}
			if (pause > 0) {
				pause--;
				return;
			}
			if (!mob.hasLineOfSight(t)) {
				return;
			}
			if (shotsLeft <= 0) {
				shotsLeft = burst();
			}
			// aim at the middle of the target, then off by a random few degrees (more often a little than a lot)
			Vec3 eye = mob.getEyePosition();
			Vec3 to = new Vec3(t.getX(), t.getY(0.55), t.getZ()).subtract(eye);
			double flat = Math.sqrt(to.x * to.x + to.z * to.z);
			double spread = cfg().spread;
			float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90f + (float) (mob.getRandom().nextGaussian() * spread);
			float pitch = (float) -(Mth.atan2(to.y, flat) * Mth.RAD_TO_DEG) + (float) (mob.getRandom().nextGaussian() * spread * 0.7);
			ShootResult result = op.shoot(() -> pitch, () -> yaw);
			if (result != last && result != ShootResult.SUCCESS) {
				Bubble.LOG.debug("Gunners: a {}'s {} didn't fire: {}", mob.getType().getDescriptionId(), gun.id(), result);
			}
			last = result;
			switch (result) {
				case SUCCESS -> {
					Bubble.LOG.debug("Gunners: a {} fired its {} at {} blocks", mob.getType().getDescriptionId(), gun.id(), Math.round(Math.sqrt(mob.distanceToSqr(t))));
					if (--shotsLeft <= 0) {
						pause = pauseTicks();
					}
				}
				case NEED_BOLT -> op.bolt();
				case NO_AMMO -> reload = 45 + mob.getRandom().nextInt(20);
				case NOT_DRAW -> {
					op.draw(mob::getMainHandItem);
					drawn = held;
				}
				default -> {
					// cooling down, drawing, bolting: try again next tick
				}
			}
		}

		/** Shots in a row: a few from an automatic, one from anything else. */
		private int burst() {
			return "AUTO".equals(gun.mode()) ? 3 + mob.getRandom().nextInt(3) : 1;
		}

		/** Ticks between bursts: snipers and big revolvers wait longest. */
		private int pauseTicks() {
			var r = mob.getRandom();
			if ("AUTO".equals(gun.mode())) {
				return 30 + r.nextInt(30);
			}
			return gun.mag() <= 5 ? 50 + r.nextInt(30) : 18 + r.nextInt(16);
		}
	}
}
