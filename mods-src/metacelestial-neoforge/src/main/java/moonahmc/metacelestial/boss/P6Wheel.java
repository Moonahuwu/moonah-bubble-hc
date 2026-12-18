package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 6, "Wheel of Heaven" (35% to 20%): the boss gambles, and so do you.
 * <p>
 * The rings stack into a wheel of six segments behind the boss. Every 25 seconds it spins for 4 seconds. While it
 * spins, the segment it's going to land on is lit, and a gold pointer sits on top: every hit on the pointer moves the
 * result one segment on (each player can do that once every 0.4 seconds), so a team can steer it, and too many hits
 * overshoot. Going round the wheel: Jackpot, Bust, Grace, Rot Tide, Low Heaven, Mirror.
 * <ul>
 * <li><b>Jackpot</b> (gold): the boss is staggered and takes double damage; experience rains.</li>
 * <li><b>Bust</b> (magenta): a Mini-Nova, at once (3 seconds, 60%, same ways out).</li>
 * <li><b>Grace</b> (mint): everyone regenerates, and Fallen Stars last twice as long.</li>
 * <li><b>Rot Tide</b> (purple): the water hurts. Fly, stand on a block, or stand in one of the mint bubbles.</li>
 * <li><b>Low Heaven</b> (blush): low gravity for everyone.</li>
 * <li><b>Mirror</b> (white): three bosses. Only the real one has a shimmer on the water under it.</li>
 * </ul>
 * Each lasts about 15 seconds. Two Busts in a row and the next spin can't start on Bust.
 */
final class P6Wheel extends Phase {
	static final byte JACKPOT = 0, BUST = 1, GRACE = 2, ROT_TIDE = 3, LOW_HEAVEN = 4, MIRROR = 5;
	static final String[] NAMES = {"jackpot", "bust", "grace", "rot_tide", "low_heaven", "mirror"};
	static final int[] COLORS = {Palette.GOLD, Palette.WOUND, Palette.MINT, Palette.ROYAL_ROT, Palette.BLUSH, Palette.BONE};
	private static final net.minecraft.resources.ResourceLocation LOW_GRAVITY = Metacelestial.id("low_heaven");

	private int spinIn, spinning, spinFull = 80, result, busts;
	private byte active = -1;
	private int activeTicks, activeFull = 300;
	/** Debug: the next spin lands here whatever anyone does. */
	private int forced = -1;
	private MetaTarget pointer;
	private final Map<UUID, Integer> nudged = new HashMap<>();
	private final List<MetaIllusion> illusions = new ArrayList<>();
	private final List<Vec3> bubbles = new ArrayList<>();
	/** How big the bubbles were made (the setting may change while they're there). */
	private double bubbleRadius = 4;
	private Vec3 mirrorSpot;

	P6Wheel(Fight f) {
		super(f);
	}

	@Override
	double floor() {
		return cfg().phaseStart(7);
	}

	@Override
	void start() {
		f.placeGeysers(false);
		spinIn = ticks(cfg().phase6.firstSpinSeconds);
		attackIn = ticks(cfg().phase6.attacks.firstSeconds);
		Net.banner(f.level, "metacelestial.banner.wheel", Palette.GOLD, 160);
	}

	@Override
	Vec3 hover() {
		return active == MIRROR ? mirrorSpot : null;
	}

	@Override
	double hoverSpeed() {
		return active == MIRROR ? 4.0 : 0.3;
	}

	@Override
	void tick() {
		spinIn--;
		if (spinning > 0) {
			if (pointer != null && !pointer.isRemoved()) {
				pointer.center(pointerAt());
			}
			if (spinning % 5 == 0) {
				f.level.playSound(null, f.boss.blockPosition(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.HOSTILE, 4f, 0.8f + (spinFull - spinning) / 100f);
			}
			if (--spinning == 0) {
				land();
			}
		} else if (active >= 0) {
			tickOutcome();
			if (--activeTicks <= 0) {
				endOutcome();
			}
		} else if (spinIn <= 0 && !f.nova.charging() && !f.staggered()) {
			startSpin();
		}
		// its ordinary attacks go on, less often: the wheel is the star
		// (by default: volley, halo slash, rot rain: phase6.attacks in the config)
		if (active != MIRROR) {
			rotate(cfg().phase6.attacks, f.n);
		}
	}

	private Vec3 pointerAt() {
		return f.boss.center().add(0, cfg().phase6.pointerHeight, 0);
	}

	/** What a spin starts on: by the wheel's chances, and never Bust after bustPityAfter of them in a row. */
	private int pick() {
		double[] chance = cfg().phase6.chances.list();
		int pity = cfg().phase6.bustPityAfter;
		if (pity > 0 && busts >= pity) {
			double rest = 0;
			for (int i = 0; i < chance.length; i++) {
				rest += i == BUST ? 0 : chance[i];
			}
			if (rest > 0) {
				chance[BUST] = 0; // pity (unless Bust is all the wheel has)
			}
		}
		double sum = 0;
		for (double c : chance) {
			sum += c;
		}
		double roll = f.random.nextDouble() * sum;
		int last = 0;
		for (int i = 0; i < chance.length; i++) {
			if (chance[i] <= 0) {
				continue;
			}
			last = i;
			roll -= chance[i];
			if (roll < 0) {
				return i;
			}
		}
		return last;
	}

	private void startSpin() {
		spinIn = Metacelestial.config.phase6SpinInterval * 20;
		spinning = spinFull = ticks(cfg().phase6.spinSeconds);
		result = pick();
		nudged.clear();
		pointer = MetaTarget.spawn(f, MetaTarget.POINTER, 0, pointerAt());
		f.sound(SoundEvents.BEACON_POWER_SELECT, 1.0f);
		Net.banner(f.level, "metacelestial.banner.spin", Palette.GOLD, spinFull);
		f.sync();
	}

	@Override
	void targetHit(MetaTarget target, ServerPlayer by, DamageSource source, float amount) {
		if (target != pointer || spinning <= 0) {
			return;
		}
		Integer last = nudged.get(by.getUUID());
		if (last != null && f.phaseTicks - last < ticks(cfg().phase6.nudgeSeconds)) {
			return;
		}
		nudged.put(by.getUUID(), f.phaseTicks);
		// one segment on, past whatever the settings took off the wheel
		double[] chance = cfg().phase6.chances.list();
		for (int i = 0; i < 6; i++) {
			result = (result + 1) % 6;
			if (chance[result] > 0) {
				break;
			}
		}
		f.level.playSound(null, target.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.HOSTILE, 5f, 0.7f + result * 0.12f);
		Net.burst(f.level, Net.RIPPLE, target.center(), 2.5, COLORS[result]);
		f.sync();
	}

	private void land() {
		if (pointer != null) {
			pointer.discard();
			pointer = null;
		}
		if (forced >= 0) {
			result = forced;
			forced = -1;
		}
		active = (byte) result;
		activeTicks = activeFull = ticks(cfg().phase6.outcomeSeconds);
		busts = active == BUST ? busts + 1 : 0;
		Net.banner(f.level, "metacelestial.wheel." + NAMES[active], COLORS[active], 100);
		Net.burst(f.level, Net.FLASH, f.boss.center().add(0, 5, 0), 6, COLORS[active]);
		f.sound(SoundEvents.PLAYER_LEVELUP, active == BUST || active == ROT_TIDE ? 0.5f : 1.2f);
		switch (active) {
			case JACKPOT -> f.stagger(activeFull, cfg().phase6.jackpotDamageMult);
			case BUST -> {
				f.nova.start(true);
				activeTicks = ticks(cfg().phase6.bustSeconds);
			}
			case GRACE -> FallenStars.grace = true;
			case ROT_TIDE -> bubbles();
			case MIRROR -> mirror();
			default -> {
			}
		}
		f.sync();
	}

	private void tickOutcome() {
		switch (active) {
			case JACKPOT -> {
				int gone = activeFull - activeTicks;
				double xp = cfg().phase6.jackpotXpSeconds, bone = cfg().phase6.jackpotBoneSeconds;
				if (xp > 0 && gone % ticks(xp) == 0) {
					Vec3 c = f.boss.center();
					double a = f.random.nextDouble() * Math.PI * 2, r = 3 + f.random.nextDouble() * 9;
					f.level.addFreshEntity(new ExperienceOrb(f.level, c.x + Math.cos(a) * r, c.y + 4, c.z + Math.sin(a) * r, 2 + f.random.nextInt(5)));
				}
				// the first half-way to the second, so a short Jackpot still gives one
				if (bone > 0 && gone % ticks(bone) == ticks(bone) / 2) {
					BoneParticles.drop(f.level, f.boss.center().add(f.random.nextDouble() * 8 - 4, -2, f.random.nextDouble() * 8 - 4));
				}
			}
			case GRACE -> {
				if (activeTicks % 40 == 0) {
					for (ServerPlayer p : f.live()) {
						p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, cfg().phase6.graceRegenLevel - 1, false, false, true));
					}
				}
			}
			case LOW_HEAVEN -> {
				if (activeTicks % 20 == 0) {
					for (ServerPlayer p : f.live()) {
						gravity(p, true);
					}
				}
			}
			case ROT_TIDE -> {
				if (activeTicks % 20 == 0) {
					for (ServerPlayer p : f.live()) {
						if ((Attacks.onSea(p) && p.onGround() || p.isInWater()) && !inBubble(p)) {
							Attacks.hurt(p, cfg().phase6.rotTideDamagePct / 100, Attacks.ROT, null);
						}
					}
				}
			}
			case MIRROR -> illusions.removeIf(i -> i.isRemoved());
			default -> {
			}
		}
	}

	private void endOutcome() {
		switch (active) {
			case GRACE -> FallenStars.grace = false;
			case LOW_HEAVEN -> {
				for (ServerPlayer p : f.level.players()) {
					gravity(p, false);
				}
			}
			case MIRROR -> {
				for (MetaIllusion i : illusions) {
					if (!i.isRemoved()) {
						Net.burst(f.level, Net.FLASH, i.getBoundingBox().getCenter(), 4, Palette.BONE);
						i.discard();
					}
				}
				illusions.clear();
				mirrorSpot = null;
			}
			default -> {
			}
		}
		bubbles.clear();
		active = -1;
		f.sync();
	}

	static void gravity(ServerPlayer p, boolean low) {
		AttributeInstance g = p.getAttribute(Attributes.GRAVITY);
		if (g == null) {
			return;
		}
		if (low && g.getModifier(LOW_GRAVITY) == null) {
			g.addTransientModifier(new AttributeModifier(LOW_GRAVITY, cfg().phase6.lowHeavenGravityPct / 100 - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (!low) {
			g.removeModifier(LOW_GRAVITY);
		}
	}

	/** Mint circles on the water where the tide doesn't reach. */
	private void bubbles() {
		bubbles.clear();
		bubbleRadius = cfg().phase6.rotTideBubbleRadius;
		List<ServerPlayer> live = f.live();
		double size = cfg().phase6.rotTideBubbleRadius;
		for (int i = 0, count = cfg().phase6.rotTideBubbles.of(f.n); i < count; i++) {
			Vec3 near = live.isEmpty() ? f.anchor : live.get(i % live.size()).position();
			double a = f.random.nextDouble() * Math.PI * 2, r = i < live.size() ? 5 + f.random.nextDouble() * 4 : 10 + f.random.nextDouble() * 14;
			Vec3 at = new Vec3(near.x + Math.cos(a) * r, Arena.SURFACE, near.z + Math.sin(a) * r);
			bubbles.add(at);
			Net.telegraph(f.level, Net.RING, at, size, size, 0, activeFull, Palette.MINT);
		}
	}

	private boolean inBubble(ServerPlayer p) {
		for (Vec3 b : bubbles) {
			if (Attacks.flat(p.position(), b) <= bubbleRadius) {
				return true;
			}
		}
		return false;
	}

	/** Three bosses in a triangle (two copies, by default: phase6.mirrorCopies); the real one is at a spot nobody saw it go to. */
	private void mirror() {
		double start = f.random.nextDouble() * Math.PI * 2;
		int all = cfg().phase6.mirrorCopies + 1;
		int real = f.random.nextInt(all);
		Vec3 c = new Vec3(f.boss.getX(), Arena.SURFACE + Fight.hover(), f.boss.getZ());
		for (int i = 0; i < all; i++) {
			double a = start + Math.PI * 2 * i / all;
			Vec3 at = c.add(Math.cos(a) * cfg().phase6.mirrorDistance, 0, Math.sin(a) * cfg().phase6.mirrorDistance);
			Net.burst(f.level, Net.FLASH, at.add(0, 2.6, 0), 7, Palette.BONE);
			if (i == real) {
				mirrorSpot = at;
				f.boss.setPos(at.x, at.y, at.z);
			} else {
				illusions.add(MetaIllusion.spawn(f, at, f.boss.getYRot()));
			}
		}
		f.sound(SoundEvents.ILLUSIONER_PREPARE_MIRROR, 0.7f);
	}

	/** /metacelestial wheel <outcome>: spin now and land there. */
	void force(int outcome) {
		if (active >= 0) {
			endOutcome();
		}
		forced = outcome;
		if (spinning <= 0) {
			startSpin();
		}
		spinning = Math.min(spinning, 30);
		result = outcome;
	}

	@Override
	void end() {
		if (pointer != null) {
			pointer.discard();
		}
		if (active >= 0) {
			endOutcome();
		}
		FallenStars.grace = false;
		for (ServerPlayer p : f.level.players()) {
			gravity(p, false);
		}
	}

	@Override
	int flags() {
		return spinning > 0 ? Net.WHEEL_SPIN : 0;
	}

	@Override
	byte wheel() {
		return spinning > 0 ? (byte) result : active;
	}

	@Override
	float wheelLeft() {
		return spinning > 0 ? spinning / 20f : active >= 0 ? activeTicks / 20f : Math.max(0, spinIn) / 20f;
	}

	@Override
	boolean novaAllowed() {
		return spinning <= 0 && active < 0;
	}
}
