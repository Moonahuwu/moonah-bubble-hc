package moonahmc.bubble;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Stunned (the Knockdown anvil): you can't move or jump while it lasts, and a mob does nothing at all: no walking, no
 * flying, no attacking. Gravity still works, so a stunned flyer drops. Sparks circle the head so you can tell.
 * <p>
 * It works by making the entity "immobile", the same switch a dying mob has (see LivingEntityMixin). Milk and Dispel
 * Magic take it off.
 */
public final class Stunned {
	public static final int COLOR = 0xF2C14E;

	private Stunned() {
	}

	static final class Effect extends MobEffect {
		Effect() {
			super(MobEffectCategory.HARMFUL, COLOR);
		}

		@Override
		public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
			return duration % 4 == 0;
		}

		@Override
		public boolean applyEffectTick(LivingEntity e, int amplifier) {
			if (e.level() instanceof ServerLevel level) {
				if (e instanceof Mob mob) {
					mob.getNavigation().stop();
				}
				level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + e.getBbHeight() + 0.25, e.getZ(), 2,
						e.getBbWidth() * 0.4, 0.08, e.getBbWidth() * 0.4, 0.02);
			}
			return true;
		}
	}

	/** Both sides (the effect is synced to the player who has it; mobs are only ever moved by the server). */
	public static boolean is(LivingEntity e) {
		return e.hasEffect(ModContent.STUNNED);
	}

	/** Stunned for `ticks` from now (a longer one already on stays). */
	static void stun(LivingEntity e, int ticks) {
		e.addEffect(new MobEffectInstance(ModContent.STUNNED, ticks, 0, false, false, true));
		if (e instanceof Mob mob) {
			mob.getNavigation().stop();
		}
	}
}
