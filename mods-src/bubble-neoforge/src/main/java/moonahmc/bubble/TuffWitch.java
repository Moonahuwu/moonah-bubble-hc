package moonahmc.bubble;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * The TUFF Witch: a witch you can tell apart by the dark red Harming swirls around her, with a witch's health and
 * Resistance I for good.
 * <ul>
 * <li><b>Her potions</b> go round in a cycle: Harming, Nausea, Poison, Wither, and round again, one every 1.5 seconds
 * (a witch takes 3). Most are one potion at you; now and then it's a shotgun of five, or a ring of eight thrown out all
 * round her. Her own brews don't work on her.</li>
 * <li><b>The giant potion:</b> every 4 seconds she also lobs a {@link GiantPotion} at her target: a huge, slow splash
 * potion with twice the reach, which leaves everyone it catches Cursed for 8 seconds (no attacking, no using items).</li>
 * <li>When she's hurt she drinks Regeneration, not Healing.</li>
 * </ul>
 */
public final class TuffWitch extends Witch {
	/** Ticks between giant potions: 4 seconds. */
	static final int CURSE_EVERY = 80;
	/** The first one comes this long after she spawns (or as soon as she then has someone to throw it at). */
	static final int FIRST_CURSE = 40;
	/** How far she can lob it. */
	static final double CURSE_RANGE = 16;
	/** Ticks between her ordinary potions: 1.5 seconds (a witch's is 60). */
	static final int THROW_EVERY = 30;
	/** How often a throw is a ring / a shotgun, not just the one potion. */
	static final float RING_CHANCE = 0.15f;
	static final float SHOTGUN_CHANCE = 0.2f;
	static final int SHOTGUN_POTIONS = 5;
	/** Degrees between one shotgun potion and the next. */
	static final float SHOTGUN_SPREAD = 11f;
	static final int RING_POTIONS = 8;
	/** How long her Nausea, Poison and Wither last at the middle of the splash (less further out). */
	static final int NAUSEA_TICKS = 240;
	static final int POISON_TICKS = 300;
	static final int WITHER_TICKS = 160;
	/** The colour of Instant Damage (Harming) potions. */
	private static final int HARMING = 0xFFA9656A;
	/** The slow-down vanilla gives a witch while she drinks. */
	private static final ResourceLocation DRINKING = ResourceLocation.withDefaultNamespace("drinking");

	private int curseIn = FIRST_CURSE;
	/** Where she is in Harming, Nausea, Poison, Wither. */
	private int brew;

	public TuffWitch(EntityType<? extends Witch> type, Level level) {
		super(type, level);
		xpReward = 20;
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		// the same throwing goal a witch has, twice as often
		goalSelector.removeAllGoals(g -> g instanceof RangedAttackGoal);
		goalSelector.addGoal(2, new RangedAttackGoal(this, 1.0, THROW_EVERY, 10f));
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (level().isClientSide) {
			if (isAlive()) {
				mark();
			}
			return;
		}
		if (!isAlive()) {
			return;
		}
		if (tickCount % 20 == 1 && !hasEffect(MobEffects.DAMAGE_RESISTANCE)) {
			// Resistance I that never runs out (no swirls of its own: the Harming ones are her mark)
			addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, false, false));
		}
		regenerationNotHealing();
		if (curseIn > 0) {
			curseIn--;
			return;
		}
		LivingEntity target = getTarget();
		if (target == null || !target.isAlive() || target instanceof Raider || isDrinkingPotion()
				|| distanceToSqr(target) > CURSE_RANGE * CURSE_RANGE || !hasLineOfSight(target)) {
			return; // it stays ready
		}
		lobCurse(target);
		curseIn = CURSE_EVERY - 1; // this tick counts as the first of the wait
	}

	/** A witch reaches for Healing when she's hurt: this one drinks Regeneration (and not while she still has some). */
	private void regenerationNotHealing() {
		if (!isDrinkingPotion()) {
			return;
		}
		ItemStack held = getMainHandItem();
		PotionContents contents = held.get(DataComponents.POTION_CONTENTS);
		if (!held.is(Items.POTION) || contents == null || !contents.is(Potions.HEALING)) {
			return;
		}
		if (hasEffect(MobEffects.REGENERATION)) {
			setUsingItem(false);
			setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			var speed = getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.removeModifier(DRINKING);
			}
			return;
		}
		setItemSlot(EquipmentSlot.MAINHAND, PotionContents.createItemStack(Items.POTION, Potions.REGENERATION));
	}

	/** Her own Nausea, Poison and Wither don't work on her (the ring lands all round her). */
	@Override
	public boolean canBeAffected(MobEffectInstance effect) {
		return !effect.is(MobEffects.CONFUSION) && !effect.is(MobEffects.POISON) && !effect.is(MobEffects.WITHER) && super.canBeAffected(effect);
	}

	/** Dark red Harming swirls, shown even on the lowest particle setting (they're how you know it's her). */
	private void mark() {
		for (int i = 0; i < 2; i++) {
			level().addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, HARMING), true,
					getRandomX(0.7), getRandomY(), getRandomZ(0.7), 0, 0, 0);
		}
	}

	// ------------------------------------------------------------------ her ordinary potions

	/** The splash potion for this place in the cycle. */
	private static ItemStack bottle(int brew) {
		return switch (Math.floorMod(brew, 4)) {
			case 0 -> PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HARMING);
			case 1 -> custom(new MobEffectInstance(MobEffects.CONFUSION, NAUSEA_TICKS));
			case 2 -> custom(new MobEffectInstance(MobEffects.POISON, POISON_TICKS));
			default -> custom(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS));
		};
	}

	/** A splash potion of one effect (there's no ordinary potion of Nausea or Wither); it takes the effect's own colour. */
	private static ItemStack custom(MobEffectInstance effect) {
		ItemStack stack = new ItemStack(Items.SPLASH_POTION);
		stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.empty(), List.of(effect)));
		return stack;
	}

	@Override
	public void performRangedAttack(LivingEntity target, float power) {
		if (target instanceof Raider) {
			super.performRangedAttack(target, power); // in a raid she still heals the raiders, like any witch
			return;
		}
		if (isDrinkingPotion()) {
			return;
		}
		ItemStack bottle = bottle(brew++);
		float roll = random.nextFloat();
		if (roll < RING_CHANCE) {
			// a ring: thrown out all round her, coming down about 4 blocks away
			double turn = random.nextDouble() * Math.PI * 2;
			for (int i = 0; i < RING_POTIONS; i++) {
				double a = turn + Math.PI * 2 * i / RING_POTIONS;
				toss(bottle, Math.cos(a), 0.9, Math.sin(a), 0.4f, 0f);
			}
			playThrow(1.5f, 0.6f);
			return;
		}
		// where a witch aims: at where the target will be, a little above the feet
		Vec3 move = target.getDeltaMovement();
		double dx = target.getX() + move.x - getX();
		double dy = target.getEyeY() - 1.1 - getY();
		double dz = target.getZ() + move.z - getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		if (roll < RING_CHANCE + SHOTGUN_CHANCE) {
			// a shotgun: a fan of them, all at once
			for (int i = 0; i < SHOTGUN_POTIONS; i++) {
				double a = Math.toRadians((i - (SHOTGUN_POTIONS - 1) / 2.0) * SHOTGUN_SPREAD);
				double cos = Math.cos(a), sin = Math.sin(a);
				toss(bottle, dx * cos - dz * sin, dy + flat * 0.2, dx * sin + dz * cos, 0.75f + random.nextFloat() * 0.15f, 3f);
			}
			playThrow(1.4f, 0.7f);
			return;
		}
		toss(bottle, dx, dy + flat * 0.2, dz, 0.75f, 8f);
		playThrow(1f, 0.8f + random.nextFloat() * 0.4f);
	}

	private void toss(ItemStack bottle, double x, double y, double z, float speed, float spread) {
		ThrownPotion potion = new ThrownPotion(level(), this);
		potion.setItem(bottle.copy());
		potion.setXRot(potion.getXRot() + 20f);
		potion.shoot(x, y, z, speed, spread);
		level().addFreshEntity(potion);
	}

	private void playThrow(float volume, float pitch) {
		if (!isSilent()) {
			level().playSound(null, getX(), getY(), getZ(), SoundEvents.WITCH_THROW, getSoundSource(), volume, pitch);
		}
	}

	// ------------------------------------------------------------------ the giant potion

	/**
	 * A slow, high lob that comes down on the target's feet. A thrown potion moves by its speed each tick, then loses 1%
	 * of that speed and gains gravity, so for a flight of n ticks the starting speed works out as below.
	 */
	private void lobCurse(LivingEntity target) {
		GiantPotion potion = new GiantPotion(level(), this);
		double dx = target.getX() - potion.getX();
		double dy = target.getY() - potion.getY();
		double dz = target.getZ() - potion.getZ();
		int ticks = Mth.clamp((int) Math.round(12 + Math.sqrt(dx * dx + dz * dz) * 1.25), 16, 32);
		double reach = (1 - Math.pow(0.99, ticks)) / 0.01;
		double pull = GiantPotion.GRAVITY / 0.01;
		Vec3 v = new Vec3(dx / reach, (dy + pull * ticks) / reach - pull, dz / reach);
		potion.shoot(v.x, v.y, v.z, (float) v.length(), 1.5f);
		getLookControl().setLookAt(target, 30f, 30f);
		if (!isSilent()) {
			playSound(SoundEvents.WITCH_THROW, 1.6f, 0.5f);
			playSound(SoundEvents.WITCH_CELEBRATE, 1.4f, 0.7f);
		}
		level().addFreshEntity(potion);
	}

	/** A witch's drops. */
	@Override
	protected ResourceKey<LootTable> getDefaultLootTable() {
		return EntityType.WITCH.getDefaultLootTable();
	}
}
