package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dev items for testing, ops (or creative) only; for anyone else they do nothing at all.
 * <ul>
 * <li>Prism Blade: 676767 damage. Every swing, even at the air, fires a {@link PrismBeam} that flies about 80 blocks
 * and goes through every mob on the way. Hits (the blade's and the beam's) can't be shrugged off (armour, Resistance,
 * bosses' damage caps) and the kill is yours, so drops and boss rewards are paid as usual. Never hurts players or
 * anyone's tamed pets.</li>
 * <li>Chunk Eater: breaks anything instantly, and breaking a block clears the whole chunk from that block down to the
 * bottom of the world (or, in the other mode, the whole chunk top to bottom). No drops. Bedrock and other unbreakable
 * blocks stay. Right-click to switch mode, crouch to break just the one block.</li>
 * </ul>
 */
public final class DevItems {
	public static final float DAMAGE = 676767f;
	/** Ticks between beams, however fast you click. */
	private static final int BEAM_COOLDOWN = 5;
	/** Layers of a chunk cleared per tick (16x16 blocks each). */
	private static final int LAYERS_PER_TICK = 16;

	private static final Map<UUID, Integer> lastBeam = new HashMap<>();
	private static final ArrayDeque<Clear> clears = new ArrayDeque<>();

	private DevItems() {
	}

	/** Ops, and anyone in creative. */
	static boolean allowed(Player p) {
		return p.isCreative() || p.hasPermissions(2);
	}

	/** Text in rainbow colours that move along it (worked out each time it's drawn). */
	static MutableComponent rainbow(String text) {
		MutableComponent out = Component.empty();
		double t = (System.currentTimeMillis() % 4000L) / 4000.0;
		for (int i = 0; i < text.length(); i++) {
			float h = (float) ((t * -1 + i * 0.06) % 1.0 + 1.0) % 1.0f;
			int rgb = java.awt.Color.HSBtoRGB(h, 0.6f, 1f) & 0xFFFFFF;
			out.append(Component.literal(String.valueOf(text.charAt(i))).withStyle(s -> s.withColor(TextColor.fromRgb(rgb))));
		}
		return out;
	}

	/** Could the blade or its beam hit this? Mobs only: never players, armour stands, or anyone's tamed pet. */
	static boolean target(Entity e, Entity owner) {
		if (e == owner || !e.isAlive() || e instanceof Player || e instanceof ArmorStand) {
			return false;
		}
		if (e instanceof PartEntity<?> part) {
			return target(part.getParent(), owner);
		}
		if (!(e instanceof LivingEntity)) {
			return false;
		}
		return !(e instanceof OwnableEntity o && o.getOwnerUUID() != null);
	}

	/** One hit nothing shrugs off, credited to `by`. */
	static void strike(Entity e, Player by) {
		Entity body = e instanceof PartEntity<?> part ? part.getParent() : e;
		if (body instanceof LivingEntity le) {
			le.invulnerableTime = 0;
		}
		var type = e.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.GENERIC_KILL);
		e.hurt(new DamageSource(type, by), DAMAGE);
	}

	/** A beam from `p`'s Prism Blade, if they're holding one, may use it, and haven't just fired. */
	static void fire(ServerPlayer p) {
		if (!p.getMainHandItem().is(ModContent.PRISM_BLADE.get()) || !allowed(p) || p.isSpectator()) {
			return;
		}
		Integer last = lastBeam.get(p.getUUID());
		if (last != null && p.tickCount - last < BEAM_COOLDOWN && p.tickCount >= last) {
			return;
		}
		lastBeam.put(p.getUUID(), p.tickCount);
		p.level().addFreshEntity(new PrismBeam(p.level(), p));
		p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1f, 1.4f);
		p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.5f, 1.6f);
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		// a swing (the client tells the server about every one, even at the air) fires a beam
		bus.addListener((PlayerTickEvent.Post e) -> {
			if (e.getEntity() instanceof ServerPlayer p && p.swinging && p.swingTime <= 1) {
				fire(p);
			}
		});
		// with Better Combat the server isn't told about swings, so the client says so (client/CombatCompat)
		moonahmc.bubble.net.ServerPlayNetworking.registerGlobalReceiver(Payloads.PrismSwing.ID,
				(payload, context) -> context.server().execute(() -> fire(context.player())));
		// the blade itself: the same hit as the beam (normal attacks get capped by some bosses); nothing at all for non-ops
		bus.addListener(EventPriority.HIGH, (AttackEntityEvent e) -> {
			Player p = e.getEntity();
			if (!p.getMainHandItem().is(ModContent.PRISM_BLADE.get())) {
				return;
			}
			e.setCanceled(true);
			if (!p.level().isClientSide && allowed(p) && target(e.getTarget(), p)) {
				strike(e.getTarget(), p);
			}
		});
		// anyone else mines with it like with their bare hands
		bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.BreakSpeed e) -> {
			if (e.getEntity().getMainHandItem().is(ModContent.CHUNK_EATER.get()) && !allowed(e.getEntity())) {
				e.setNewSpeed(Math.min(e.getNewSpeed(), 1f));
			}
		});
		bus.addListener((BlockEvent.BreakEvent e) -> {
			if (e.getPlayer() instanceof ServerPlayer p && p.getMainHandItem().is(ModContent.CHUNK_EATER.get()) && !p.isShiftKeyDown()
					&& allowed(p) && e.getLevel() instanceof ServerLevel level) {
				ChunkEaterItem.eat(p, level, e.getPos(), p.getMainHandItem());
			}
		});
		bus.addListener((ServerTickEvent.Post e) -> {
			Clear c = clears.peek();
			if (c != null && c.step()) {
				clears.poll();
			}
		});
	}

	/** Clears a whole chunk, top to bottom (bedrock stays), a few layers a tick. Used by the wheel's Chunk Snap too. */
	static void clearChunk(ServerLevel level, ChunkPos chunk) {
		clears.add(new Clear(level, chunk, level.getMaxBuildHeight() - 1, level.getMinBuildHeight()));
	}

	/** A chunk being cleared, from the top down, a few layers a tick. */
	private static final class Clear {
		final ServerLevel level;
		final ChunkPos chunk;
		final int bottom;
		int y;

		Clear(ServerLevel level, ChunkPos chunk, int top, int bottom) {
			this.level = level;
			this.chunk = chunk;
			this.y = top;
			this.bottom = bottom;
		}

		/** True once done. */
		boolean step() {
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int n = 0; n < LAYERS_PER_TICK && y >= bottom; n++, y--) {
				for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
					for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
						pos.set(x, y, z);
						BlockState s = level.getBlockState(pos);
						if (s.isAir() || s.getDestroySpeed(level, pos) < 0) {
							continue; // nothing there, or bedrock / barriers / portals
						}
						// no neighbour updates: nothing falls in, no water rushes about, nothing drops
						level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}
				}
			}
			return y < bottom;
		}
	}

	/** The Prism Blade. */
	public static final class PrismBladeItem extends Item {
		public PrismBladeItem(Properties props) {
			super(props.attributes(ItemAttributeModifiers.builder()
					.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, DAMAGE - 1, AttributeModifier.Operation.ADD_VALUE),
							EquipmentSlotGroup.MAINHAND)
					.add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, -2.0, AttributeModifier.Operation.ADD_VALUE),
							EquipmentSlotGroup.MAINHAND)
					.build()));
		}

		@Override
		public Component getName(ItemStack stack) {
			return rainbow("Prism Blade");
		}

		@Override
		public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
			return !player.isCreative();
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
			lines.add(Component.literal("Swing to fire a prism beam").withStyle(ChatFormatting.LIGHT_PURPLE));
			lines.add(Component.literal("676767 damage, ignores armour and damage caps").withStyle(ChatFormatting.GRAY));
			lines.add(Component.literal("Never hits players or tamed pets").withStyle(ChatFormatting.GRAY));
			lines.add(Component.literal("Dev item: ops and creative only").withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	/** The Chunk Eater. */
	public static final class ChunkEaterItem extends Item {
		public ChunkEaterItem(Properties props) {
			super(props);
		}

		/** 0: from the block you broke down to the bottom. 1: the whole chunk, top to bottom. */
		static int mode(ItemStack stack) {
			return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt("mode");
		}

		static void eat(ServerPlayer p, ServerLevel level, BlockPos pos, ItemStack stack) {
			ChunkPos chunk = new ChunkPos(pos);
			boolean whole = mode(stack) == 1;
			int top = whole ? level.getMaxBuildHeight() - 1 : pos.getY();
			clears.add(new Clear(level, chunk, top, level.getMinBuildHeight()));
			// standing in it: you'd fall to the bottom of the world
			if (new ChunkPos(p.blockPosition()).equals(chunk) && p.level() == level && !p.getAbilities().flying) {
				p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 15, 0, false, false, true));
			}
			level.playSound(null, pos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.8f, 0.6f);
			p.displayClientMessage(Component.literal("Eating chunk " + chunk.x + ", " + chunk.z + (whole ? " (all of it)" : " (from here down)"))
					.withStyle(ChatFormatting.LIGHT_PURPLE), true);
			Bubble.LOG.info("{} used the Chunk Eater on chunk {}, {} in {} ({})", p.getGameProfile().getName(), chunk.x, chunk.z,
					level.dimension().location(), whole ? "whole" : "from y " + pos.getY() + " down");
		}

		@Override
		public Component getName(ItemStack stack) {
			return rainbow("Chunk Eater");
		}

		@Override
		public float getDestroySpeed(ItemStack stack, BlockState state) {
			return 100_000f;
		}

		@Override
		public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
			return true;
		}

		@Override
		public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (!level.isClientSide) {
				int next = mode(stack) == 1 ? 0 : 1;
				CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("mode", next));
				player.displayClientMessage(Component.literal(next == 1 ? "Chunk Eater: whole chunk, top to bottom" : "Chunk Eater: from the block down")
						.withStyle(ChatFormatting.LIGHT_PURPLE), true);
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
			lines.add(Component.literal(mode(stack) == 1 ? "Mode: whole chunk, top to bottom" : "Mode: from the block you break down")
					.withStyle(ChatFormatting.LIGHT_PURPLE));
			lines.add(Component.literal("Breaks anything instantly. No drops").withStyle(ChatFormatting.GRAY));
			lines.add(Component.literal("Right-click: switch mode. Crouch: just one block").withStyle(ChatFormatting.GRAY));
			lines.add(Component.literal("Dev item: ops and creative only").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
