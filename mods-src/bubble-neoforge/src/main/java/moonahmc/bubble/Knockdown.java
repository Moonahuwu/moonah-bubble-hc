package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Knockdown: a one-use item. Look at a mob (or a player, if PvP is on) and use it: a {@link KnockdownAnvil} appears
 * over their head, and 2 seconds later it drops on them.
 * <ul>
 * <li>On the ground, or less than 10 blocks up: {@link Stunned} for half a second.</li>
 * <li>More than 10 blocks up: knocked out of the air. They're stunned all the way down (flyers are dragged down, a
 * flying player's flight or elytra is cut), and the stun's 2 seconds only start when they hit the ground.</li>
 * </ul>
 * The anvil itself does no damage; the fall does whatever a fall does.
 */
public final class Knockdown {
	/** How far away you can pick a target. */
	static final double RANGE = 48;
	/** Half a second on the ground; 2 seconds after being knocked out of the air. */
	static final int STUN_TICKS = 10;
	static final int AIR_STUN_TICKS = 40;
	/** Higher than this above the ground counts as "in the air". */
	static final double AIR_HEIGHT = 10;
	/** Something that never comes down (it's stuck, or over the void) is let go after this long. */
	private static final int FALL_LIMIT = 20 * 30;

	/** Who is on their way down, and for how many ticks. */
	private static final Map<LivingEntity, Integer> falling = new IdentityHashMap<>();

	private Knockdown() {
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerTickEvent.Post e) -> tick());
		bus.addListener((ServerStoppedEvent e) -> falling.clear());
	}

	/** The item. */
	public static final class KnockdownItem extends Item {
		public KnockdownItem(Properties props) {
			super(props);
		}

		@Override
		public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (level.isClientSide || !(player instanceof ServerPlayer p)) {
				return InteractionResultHolder.success(stack);
			}
			LivingEntity target = lookedAt(p);
			String why = target == null ? "Look at something to drop it on." : refusal(p, target);
			if (why != null) {
				p.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), true);
				return InteractionResultHolder.fail(stack);
			}
			level.addFreshEntity(KnockdownAnvil.over(target));
			level.playSound(null, target.getX(), target.getY() + target.getBbHeight(), target.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.8f, 1.4f);
			p.displayClientMessage(Component.literal("Anvil incoming: ").withStyle(ChatFormatting.GOLD).append(target.getDisplayName()), true);
			p.getCooldowns().addCooldown(this, 10);
			stack.consume(1, p);
			return InteractionResultHolder.consume(stack);
		}
	}

	/** The living thing in the player's crosshair within range, nothing solid in between. */
	private static LivingEntity lookedAt(ServerPlayer p) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getViewVector(1f);
		Vec3 end = eye.add(look.scale(RANGE));
		HitResult block = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		AABB box = p.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(2);
		// a generous margin: far-off flyers are small targets
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, box,
				e -> e instanceof LivingEntity le && le.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand), 0.6f);
		return hit != null && hit.getEntity() instanceof LivingEntity le ? le : null;
	}

	/** Why this can't be dropped on `target`, or null if it can. */
	private static String refusal(ServerPlayer p, LivingEntity target) {
		if (target instanceof Player other) {
			if (Lobby.active() || !p.server.isPvpAllowed()) {
				return "Not on players (PvP is off).";
			}
			if (other.isCreative()) {
				return "Not on someone in creative.";
			}
		}
		AABB near = target.getBoundingBox().inflate(4, 8, 4);
		if (!p.level().getEntitiesOfClass(KnockdownAnvil.class, near, a -> a.isOver(target)).isEmpty() || falling.containsKey(target)) {
			return "There's already one on its way.";
		}
		return null;
	}

	/** The anvil has landed on `target`. */
	static void hit(LivingEntity target) {
		if (!(target.level() instanceof ServerLevel) || !target.isAlive()) {
			return;
		}
		if (heightAboveGround(target) > AIR_HEIGHT) {
			falling.put(target, 0);
			Stunned.stun(target, 20); // topped up all the way down; the 2 seconds start when they land
			if (target instanceof ServerPlayer sp) {
				sp.displayClientMessage(Component.literal("Knocked out of the sky!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
			}
		} else {
			Stunned.stun(target, STUN_TICKS);
		}
	}

	private static void tick() {
		if (falling.isEmpty()) {
			return;
		}
		for (var entry : new ArrayList<>(falling.entrySet())) {
			LivingEntity e = entry.getKey();
			int ticks = entry.getValue() + 1;
			if (e.isRemoved() || !e.isAlive() || !(e.level() instanceof ServerLevel level)) {
				falling.remove(e);
				continue;
			}
			// a tick or two for the fall to start before "on the ground" means anything
			boolean down = ticks > 2 && (e.onGround() || e.isInWater() || e.isInLava());
			if (down || ticks > FALL_LIMIT) {
				falling.remove(e);
				Stunned.stun(e, AIR_STUN_TICKS);
				if (down) {
					level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 0.1, e.getZ(), 14, e.getBbWidth() * 0.5, 0.1, e.getBbWidth() * 0.5, 0.04);
					level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7f, 0.6f);
				}
				continue;
			}
			falling.put(e, ticks);
			if (ticks % 5 == 0) {
				Stunned.stun(e, 20);
			}
			if (e instanceof ServerPlayer p) {
				// a player falls by themselves once nothing is holding them up
				if (p.isFallFlying()) {
					p.stopFallFlying();
				}
				if (p.getAbilities().flying && !p.isCreative()) {
					p.getAbilities().flying = false;
					p.onUpdateAbilities();
				}
				if (p.isPassenger()) {
					p.stopRiding();
				}
			} else {
				// flyers don't fall by themselves: drag them down, faster and faster
				Vec3 v = e.getDeltaMovement();
				e.setDeltaMovement(v.x * 0.5, Mth.clamp(Math.min(v.y, 0) - 0.15, -2.0, 0), v.z * 0.5);
				e.hasImpulse = true;
			}
		}
	}

	/** How far `e`'s feet are above the first thing they could land on (a big number if there's nothing below). */
	private static double heightAboveGround(LivingEntity e) {
		Level level = e.level();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(e.getX()), Mth.floor(e.getY() + 0.01), Mth.floor(e.getZ()));
		for (int i = 0; i < 64 && pos.getY() >= level.getMinBuildHeight(); i++) {
			VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
			if (!shape.isEmpty()) {
				return Math.max(0, e.getY() - (pos.getY() + shape.max(Direction.Axis.Y)));
			}
			if (!level.getFluidState(pos).isEmpty()) {
				return Math.max(0, e.getY() - (pos.getY() + 1));
			}
			pos.move(Direction.DOWN);
		}
		return 1000;
	}
}
