package moonahmc.bubble;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.Optional;

/**
 * The TUFF Witch's giant potion: a splash potion drawn several times the usual size, with twice the reach. Every player
 * within 8 blocks of where it breaks is Cursed for 8 seconds (the same for everyone in reach, however close they are).
 */
public final class GiantPotion extends ThrowableItemProjectile {
	/** How far the splash reaches (a normal splash potion reaches 4). */
	static final double RADIUS = 8;
	/** How long the curse lasts: 8 seconds. */
	static final int CURSE_TICKS = 160;
	/** How many times the size of a normal thrown potion it's drawn. */
	public static final float SCALE = 4f;
	/** Same as a thrown potion. */
	static final double GRAVITY = 0.05;
	private static final int ARGB = 0xFF000000 | Cursed.COLOR;

	public GiantPotion(EntityType<? extends GiantPotion> type, Level level) {
		super(type, level);
	}

	GiantPotion(Level level, LivingEntity thrower) {
		super(ModContent.GIANT_POTION.get(), thrower, level);
		setItem(bottle());
	}

	/** A splash potion in the curse's colour (it's what the renderer draws). */
	private static ItemStack bottle() {
		ItemStack stack = new ItemStack(Items.SPLASH_POTION);
		stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(Cursed.COLOR),
				List.of(new MobEffectInstance(ModContent.CURSED, CURSE_TICKS))));
		return stack;
	}

	@Override
	protected Item getDefaultItem() {
		return Items.SPLASH_POTION;
	}

	@Override
	protected double getDefaultGravity() {
		return GRAVITY;
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide) {
			// a purple trail, so you can see it coming
			for (int i = 0; i < 2; i++) {
				level().addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB), true,
						getX() + (random.nextDouble() - 0.5) * 0.8, getY() + 0.4 + (random.nextDouble() - 0.5) * 0.8,
						getZ() + (random.nextDouble() - 0.5) * 0.8, 0, 0, 0);
			}
		}
	}

	@Override
	protected void onHit(HitResult result) {
		super.onHit(result);
		if (level() instanceof ServerLevel level) {
			splash(level);
			discard();
		}
	}

	private void splash(ServerLevel level) {
		Entity thrower = getOwner();
		AABB box = getBoundingBox().inflate(RADIUS, RADIUS / 2, RADIUS);
		for (Player p : level.getEntitiesOfClass(Player.class, box, x -> x.isAlive() && !x.isSpectator())) {
			if (p.distanceToSqr(this) > RADIUS * RADIUS) {
				continue;
			}
			if (p.addEffect(new MobEffectInstance(ModContent.CURSED, CURSE_TICKS), thrower != null ? thrower : this)) {
				p.displayClientMessage(Cursed.notice(p), true);
			}
		}
		// the usual smash, then a cloud and a ring that show how far it reached
		level.levelEvent(2002, blockPosition(), Cursed.COLOR);
		level.sendParticles(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB), getX(), getY() + 0.5, getZ(), 300,
				RADIUS * 0.45, 0.7, RADIUS * 0.45, 1);
		for (int i = 0; i < 40; i++) {
			double a = Math.PI * 2 * i / 40;
			level.sendParticles(ParticleTypes.WITCH, getX() + Math.cos(a) * RADIUS, getY() + 0.3, getZ() + Math.sin(a) * RADIUS, 2,
					0.1, 0.2, 0.1, 0);
		}
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 2f, 0.5f);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.HOSTILE, 1.5f, 0.6f);
	}
}
