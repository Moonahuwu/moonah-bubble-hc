package moonahmc.bubble;

import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.EntityKillByGunEvent;
import com.tacz.guns.api.item.IGun;
import dev.shadowsoffire.apotheosis.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.affix.AffixInstance;
import dev.shadowsoffire.apotheosis.event.GetItemSocketsEvent;
import dev.shadowsoffire.apotheosis.socket.SocketHelper;
import dev.shadowsoffire.apothic_attributes.api.ALObjects;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Apotheosis gems (and affixes) on TACZ guns. Only loaded when both mods are installed (see {@link Guns#init()}).
 * <p>
 * Guns count as weapons for Apotheosis (a data map entry in this mod's resources puts the gun item in its melee weapon
 * category), so a gem's "Weapons" bonus is the one a gun gets, and every gun has at least one socket to put a gem in.
 * Apotheosis then adds the gem's attributes to whoever holds the gun, and some of those already count for bullets
 * (critical hits, armour and protection piercing and shredding). The rest it only ever does for a melee hit, so this
 * does them when a bullet lands:
 * <ul>
 * <li>fire damage and cold damage (with the burning and the slowness they bring),</li>
 * <li>life steal,</li>
 * <li>damage from the target's current health (added to the bullet),</li>
 * <li>whatever the gun's gems and affixes do "on hit" (potion effects and the like).</li>
 * </ul>
 * Each of those lands at most twice a second on one target, the pace of a sword: an automatic would otherwise multiply
 * them by its rate of fire. They're 25% stronger from an Apothic gun and 50% from a Factory New one (see
 * {@link Guns#gemScale}). Attack damage, attack speed and knockback gems still only help the gun's melee bash.
 */
final class GunGems {
	/** Ticks between two of the same extra on one target (or two heals for one shooter). */
	private static final int PROC_EVERY = 10;
	private static final int FIRE = 0, COLD = 1, HEALTH = 2, ON_HIT = 3, STEAL = 4;
	/** When each entity last took (or, for life steal, got) each extra, by game time. */
	private static final Map<Entity, long[]> procs = new WeakHashMap<>();

	private GunGems() {
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		// every gun has room for a gem; better ones have more
		bus.addListener((GetItemSocketsEvent e) -> {
			ItemStack stack = e.getStack();
			if (IGun.getIGunOrNull(stack) != null) {
				int least = Guns.sockets(stack);
				if (e.getSockets() < least) {
					e.setSockets(least);
				}
			}
		});
		bus.addListener((EntityHurtByGunEvent.Pre e) -> {
			if (e.getLogicalSide() != LogicalSide.SERVER) {
				return;
			}
			LivingEntity attacker = e.getAttacker();
			LivingEntity target = living(e.getHurtEntity());
			ItemStack gun = firedFrom(attacker, e.getGunId());
			if (target == null || target == attacker || gun.isEmpty()) {
				return;
			}
			double share = value(attacker, ALObjects.Attributes.CURRENT_HP_DAMAGE) * Guns.gemScale(gun);
			if (share > 0 && ready(target, HEALTH)) {
				e.setBaseAmount(e.getBaseAmount() + (float) share * target.getHealth());
			}
		});
		bus.addListener((EntityHurtByGunEvent.Post e) -> {
			if (e.getLogicalSide() == LogicalSide.SERVER) {
				landed(e.getAttacker(), living(e.getHurtEntity()), e.getGunId(), e.getBaseAmount());
			}
		});
		// a killing shot gets no "Post": life steal still counts for it
		bus.addListener((EntityKillByGunEvent e) -> {
			if (e.getLogicalSide() == LogicalSide.SERVER) {
				landed(e.getAttacker(), e.getKilledEntity(), e.getGunId(), e.getBaseDamage());
			}
		});
	}

	/** A bullet has hit `target` for `damage` (before armour). */
	private static void landed(LivingEntity attacker, LivingEntity target, ResourceLocation gunId, float damage) {
		ItemStack gun = firedFrom(attacker, gunId);
		if (target == null || target == attacker || gun.isEmpty()) {
			return;
		}
		float scale = Guns.gemScale(gun);
		double steal = value(attacker, ALObjects.Attributes.LIFE_STEAL) * scale;
		if (steal > 0.001 && attacker.isAlive() && ready(attacker, STEAL)) {
			attacker.heal((float) (Math.min(damage, target.getMaxHealth()) * steal));
		}
		if (!target.isAlive()) {
			return;
		}
		float fire = (float) value(attacker, ALObjects.Attributes.FIRE_DAMAGE) * scale;
		if (fire > 0 && ready(target, FIRE) && hurt(attacker, target, ALObjects.DamageTypes.FIRE_DAMAGE, fire)) {
			target.setRemainingFireTicks(target.getRemainingFireTicks() + (int) (10 * fire));
		}
		float cold = (float) value(attacker, ALObjects.Attributes.COLD_DAMAGE) * scale;
		if (cold > 0 && target.isAlive() && ready(target, COLD) && hurt(attacker, target, ALObjects.DamageTypes.COLD_DAMAGE, cold)) {
			// the same chill a cold sword gives
			target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, (int) Math.min(150, 15 * cold), Math.max(0, Mth.log2(Math.round(cold / 5)))));
		}
		if (target.isAlive() && ready(target, ON_HIT)) {
			// like Apotheosis does after a melee hit: each one gets to land even though the bullet just did
			int old = target.invulnerableTime;
			SocketHelper.getGems(gun).doPostAttack(attacker, target);
			for (AffixInstance affix : AffixHelper.getAffixes(gun).values()) {
				target.invulnerableTime = 0;
				affix.doPostAttack(attacker, target);
			}
			target.invulnerableTime = old;
		}
	}

	/** Extra damage of one of Apothic Attributes' own kinds, landing even though the bullet has only just hit. */
	private static boolean hurt(LivingEntity attacker, LivingEntity target, ResourceKey<DamageType> type, float amount) {
		int old = target.invulnerableTime;
		target.invulnerableTime = 0;
		boolean hit = target.hurt(attacker.level().damageSources().source(type, attacker), amount);
		target.invulnerableTime = old;
		return hit;
	}

	/** The gun this bullet came from: what the shooter is holding, if it's still that gun (the way TACZ itself checks). */
	private static ItemStack firedFrom(LivingEntity attacker, ResourceLocation gunId) {
		if (attacker == null || gunId == null) {
			return ItemStack.EMPTY;
		}
		ItemStack held = attacker.getMainHandItem();
		IGun gun = IGun.getIGunOrNull(held);
		return gun != null && gunId.equals(gun.getGunId(held)) ? held : ItemStack.EMPTY;
	}

	/** What was hit, as a living thing (a part of a many-part mob counts as the mob). */
	private static LivingEntity living(Entity hit) {
		if (hit instanceof LivingEntity le) {
			return le;
		}
		return hit instanceof PartEntity<?> part && part.getParent() instanceof LivingEntity parent ? parent : null;
	}

	private static double value(LivingEntity e, Holder<Attribute> attribute) {
		var instance = e.getAttribute(attribute);
		return instance == null ? 0 : instance.getValue();
	}

	/** True (and the clock starts again) if `e` hasn't had this extra in the last half second. */
	private static boolean ready(Entity e, int what) {
		long now = e.level().getGameTime();
		long[] last = procs.computeIfAbsent(e, k -> new long[] {Long.MIN_VALUE / 2, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2});
		if (now - last[what] < PROC_EVERY) {
			return false;
		}
		last[what] = now;
		return true;
	}
}
