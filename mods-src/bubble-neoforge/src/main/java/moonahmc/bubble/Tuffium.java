package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.SimpleTier;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * TUFFium: a rare glowing ore deep underground that only a netherite pickaxe (or better) can mine. Its ingots make the
 * strongest gear you can actually get: a sword, an axe, a pickaxe and armour, all molten orange (the gear is the iron
 * look, tinted; tools set what they hit on fire). Wearing all four pieces gives the Molten Core set bonus: no fire or
 * lava damage, 4 extra hearts, no knockback, and anything that hits you in melee is set on fire and burnt back.
 */
public final class Tuffium {
	/** Molten orange, the armour's colour when worn (and the middle of the items' glow). */
	public static final int COLOR = 0xFF5A1E;
	static final int SET_HEARTS = 4;
	static final float BURN_BACK = 4f;
	static final int BURN_SECONDS = 5;

	private static final ResourceLocation SET_HEALTH = ResourceLocation.fromNamespaceAndPath(Bubble.MOD_ID, "tuffium_set_health");
	private static final ResourceLocation SET_KNOCKBACK = ResourceLocation.fromNamespaceAndPath(Bubble.MOD_ID, "tuffium_set_knockback");
	private static final Set<UUID> wearing = new HashSet<>();

	public static final Tier TIER = new SimpleTier(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 4062, 14f, 0f, 18,
			() -> Ingredient.of(ModContent.TUFFIUM_INGOT.get()));

	private Tuffium() {
	}

	/** Worn as dyed iron armour (the vanilla iron texture in molten orange), so there's no armour texture to ship. */
	static ArmorMaterial material() {
		EnumMap<ArmorItem.Type, Integer> defense = new EnumMap<>(ArmorItem.Type.class);
		defense.put(ArmorItem.Type.BOOTS, 6);
		defense.put(ArmorItem.Type.LEGGINGS, 10);
		defense.put(ArmorItem.Type.CHESTPLATE, 12);
		defense.put(ArmorItem.Type.HELMET, 6);
		defense.put(ArmorItem.Type.BODY, 16);
		return new ArmorMaterial(defense, 18, SoundEvents.ARMOR_EQUIP_NETHERITE, () -> Ingredient.of(ModContent.TUFFIUM_INGOT.get()),
				List.of(new ArmorMaterial.Layer(ResourceLocation.withDefaultNamespace("iron"), "", true)), 5f, 0.2f);
	}

	static BlockBehaviour.Properties oreProps() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(35f, 1200f).requiresCorrectToolForDrops()
				.sound(SoundType.DEEPSLATE).lightLevel(s -> 9);
	}

	static int pieces(LivingEntity e) {
		int n = 0;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			if (e.getItemBySlot(slot).getItem() instanceof ArmorItem a && a.getMaterial().is(ModContent.TUFFIUM_ARMOR.getKey())) {
				n++;
			}
		}
		return n;
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((PlayerTickEvent.Post e) -> {
			if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 10 != 0) {
				return;
			}
			boolean full = pieces(p) == 4;
			var health = p.getAttribute(Attributes.MAX_HEALTH);
			var knock = p.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
			if (full) {
				if (health != null && !health.hasModifier(SET_HEALTH)) {
					health.addTransientModifier(new AttributeModifier(SET_HEALTH, SET_HEARTS * 2, AttributeModifier.Operation.ADD_VALUE));
				}
				if (knock != null && !knock.hasModifier(SET_KNOCKBACK)) {
					knock.addTransientModifier(new AttributeModifier(SET_KNOCKBACK, 1, AttributeModifier.Operation.ADD_VALUE));
				}
				if (p.isOnFire()) {
					p.clearFire();
				}
				if (wearing.add(p.getUUID())) {
					p.displayClientMessage(Component.literal("🔥 Molten Core: full TUFFium set").withStyle(s -> s.withColor(COLOR)), true);
					p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BLAZE_SHOOT, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 0.7f);
				}
				if (p.tickCount % 20 == 0 && !p.isSpectator()) {
					p.serverLevel().sendParticles(ParticleTypes.SMALL_FLAME, p.getX(), p.getY() + 0.1, p.getZ(), 2, 0.3, 0.05, 0.3, 0.01);
				}
			} else {
				if (health != null && health.hasModifier(SET_HEALTH)) {
					health.removeModifier(SET_HEALTH);
					if (p.getHealth() > p.getMaxHealth()) {
						p.setHealth(p.getMaxHealth());
					}
				}
				if (knock != null) {
					knock.removeModifier(SET_KNOCKBACK);
				}
				wearing.remove(p.getUUID());
			}
		});
		bus.addListener((LivingIncomingDamageEvent e) -> {
			LivingEntity victim = e.getEntity();
			if (victim.level().isClientSide || pieces(victim) < 4) {
				return;
			}
			if (e.getSource().is(DamageTypeTags.IS_FIRE)) {
				e.setCanceled(true);
				victim.clearFire();
				return;
			}
			// hit in melee (not by an arrow): the attacker burns
			if (e.getSource().getDirectEntity() instanceof LivingEntity attacker && attacker == e.getSource().getEntity() && attacker != victim
					&& !e.getSource().is(DamageTypeTags.IS_PROJECTILE) && !e.getSource().is(DamageTypeTags.IS_EXPLOSION)) {
				attacker.igniteForSeconds(BURN_SECONDS);
				attacker.hurt(victim.damageSources().thorns(victim), BURN_BACK);
			}
		});
	}

	/** Set-bonus lines for every armour piece's tooltip. */
	static void setLines(List<Component> lines) {
		lines.add(Component.literal("Set bonus (all 4): Molten Core").withStyle(s -> s.withColor(COLOR)));
		lines.add(Component.literal(" No fire or lava damage").withStyle(ChatFormatting.GRAY));
		lines.add(Component.literal(" +" + SET_HEARTS + " hearts, no knockback").withStyle(ChatFormatting.GRAY));
		lines.add(Component.literal(" Melee attackers burn and take " + (int) BURN_BACK + " damage").withStyle(ChatFormatting.GRAY));
	}

	/** The ore: drops raw TUFFium, glows, and gives off embers where it's open to the air. */
	public static final class OreBlock extends DropExperienceBlock {
		private static final DustParticleOptions EMBER = new DustParticleOptions(new Vector3f(1f, 0.35f, 0.08f), 0.9f);

		public OreBlock(Properties props) {
			super(UniformInt.of(8, 14), props);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
			if (random.nextInt(3) != 0) {
				return;
			}
			for (Direction d : Direction.values()) {
				BlockPos next = pos.relative(d);
				if (level.getBlockState(next).isSolidRender(level, next)) {
					continue;
				}
				Direction.Axis axis = d.getAxis();
				double x = axis == Direction.Axis.X ? 0.5 + 0.5625 * d.getStepX() : random.nextFloat();
				double y = axis == Direction.Axis.Y ? 0.5 + 0.5625 * d.getStepY() : random.nextFloat();
				double z = axis == Direction.Axis.Z ? 0.5 + 0.5625 * d.getStepZ() : random.nextFloat();
				level.addParticle(EMBER, pos.getX() + x, pos.getY() + y, pos.getZ() + z, 0, 0, 0);
			}
		}
	}

	/** Swords and axes set what they hit on fire. */
	private static void burn(LivingEntity target) {
		target.igniteForSeconds(4);
	}

	public static final class Sword extends SwordItem {
		public Sword(Properties props) {
			super(TIER, props.fireResistant().attributes(SwordItem.createAttributes(TIER, 23, -2.4f)));
		}

		@Override
		public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
			burn(target);
			return super.hurtEnemy(stack, target, attacker);
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
			lines.add(Component.literal("Sets what it hits on fire").withStyle(s -> s.withColor(COLOR)));
		}
	}

	public static final class Axe extends AxeItem {
		public Axe(Properties props) {
			super(TIER, props.fireResistant().attributes(AxeItem.createAttributes(TIER, 27f, -3.0f)));
		}

		@Override
		public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
			burn(target);
			return super.hurtEnemy(stack, target, attacker);
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
			lines.add(Component.literal("Sets what it hits on fire").withStyle(s -> s.withColor(COLOR)));
		}
	}

	public static final class Pickaxe extends PickaxeItem {
		public Pickaxe(Properties props) {
			super(TIER, props.fireResistant().attributes(PickaxeItem.createAttributes(TIER, 13f, -2.8f)));
		}
	}

	public static final class Armor extends ArmorItem {
		public Armor(Holder<ArmorMaterial> material, Type type, Properties props) {
			super(material, type, props.fireResistant().durability(type.getDurability(42))
					.component(DataComponents.DYED_COLOR, new DyedItemColor(COLOR, false)));
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
			setLines(lines);
		}
	}
}
