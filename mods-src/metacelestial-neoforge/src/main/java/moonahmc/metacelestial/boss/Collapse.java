package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.Palette;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FastColor;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Metastellar Collapse: the fight's own debuff. It works like the Wither effect, but it takes your MAXIMUM health
 * instead of your health: every collapseTickSeconds (2.5; Wither ticks every 2) you lose collapseSharePct (5%) of the
 * maximum you had, never going under collapseMinHealth. Each attack that gives it chooses how long it lasts.
 * <p>
 * What it took comes back the moment the effect ends (it runs out, milk, death, leaving the arena): your maximum is
 * whole again, your health is not. The loss is one attribute modifier, and a check once a second takes that modifier off
 * anyone who has it without the effect, so nothing can leave it behind.
 */
public final class Collapse extends MobEffect {
	private static final ResourceLocation LOSS = Metacelestial.id("metastellar_collapse");

	public Collapse() {
		super(MobEffectCategory.HARMFUL, Palette.BONE);
	}

	/**
	 * Its swirls are faint. You carry this for a long time in a fight where you have to see what's coming, and an
	 * effect's own particles are drawn right in front of your eyes.
	 */
	@Override
	public ParticleOptions createParticleOptions(MobEffectInstance effect) {
		return ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, FastColor.ARGB32.color(48, Palette.BONE));
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
		int every = Math.max(5, (int) Math.round(Metacelestial.config.collapseTickSeconds * 20) >> Math.min(4, Math.max(0, amplifier)));
		return duration % every == 0;
	}

	@Override
	public boolean applyEffectTick(LivingEntity entity, int amplifier) {
		if (!entity.level().isClientSide) {
			shrink(entity);
		}
		return true;
	}

	/** One tick of it: a little more of the maximum goes. */
	private static void shrink(LivingEntity e) {
		AttributeInstance max = e.getAttribute(Attributes.MAX_HEALTH);
		if (max == null) {
			return;
		}
		// the loss is a share of everything else: "x 0.85" after all other mods' changes
		AttributeModifier old = max.getModifier(LOSS);
		double lost = old == null ? 0 : Math.min(0.99, -old.amount());
		double whole = max.getValue() / (1 - lost);
		double most = Math.max(0, 1 - Metacelestial.config.collapseMinHealth / Math.max(1, whole));
		double next = Math.min(most, lost + Metacelestial.config.collapseSharePct / 100.0);
		if (next <= lost + 1e-6) {
			return;
		}
		max.removeModifier(LOSS);
		max.addPermanentModifier(new AttributeModifier(LOSS, -next, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		if (e.getHealth() > e.getMaxHealth()) {
			e.setHealth(e.getMaxHealth());
		}
	}

	private static void restore(LivingEntity e) {
		AttributeInstance max = e.getAttribute(Attributes.MAX_HEALTH);
		if (max != null && max.getModifier(LOSS) != null) {
			max.removeModifier(LOSS);
		}
	}

	/** Give this player the debuff for so many seconds (or make the one they have last that long). */
	static void give(ServerPlayer p, int seconds) {
		if (seconds <= 0 || !p.isAlive() || p.isSpectator() || p.isCreative()) {
			return;
		}
		p.addEffect(new MobEffectInstance(Content.COLLAPSE, seconds * 20, 0, false, true, true));
	}

	/** Take it off, and give back what it took. */
	static void clear(ServerPlayer p) {
		p.removeEffect(Content.COLLAPSE);
		restore(p);
	}

	public static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((MobEffectEvent.Remove e) -> {
			if (e.getEffect().value() instanceof Collapse) {
				restore(e.getEntity());
			}
		});
		bus.addListener((MobEffectEvent.Expired e) -> {
			if (e.getEffectInstance() != null && e.getEffectInstance().getEffect().value() instanceof Collapse) {
				restore(e.getEntity());
			}
		});
		// the safety net: the loss without the effect is taken off
		bus.addListener((PlayerTickEvent.Post e) -> {
			if (e.getEntity() instanceof ServerPlayer p && p.tickCount % 20 == 0 && !p.hasEffect(Content.COLLAPSE)) {
				restore(p);
			}
		});
	}
}
