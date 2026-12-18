package moonahmc.bubble;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Bubble's own mobs (creepers, the gatling skeleton, watchers, the TUFF Witch, Aura Man...), their spawn eggs, items and the Cursed effect. */
public final class ModContent {
	private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Bubble.MOD_ID);
	private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Bubble.MOD_ID);
	private static final DeferredRegister<net.minecraft.world.level.block.Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Bubble.MOD_ID);
	// ---- the casino (Casino): chips, scratch cards, the four table items, the slot machine
	public static final DeferredHolder<Item, CasinoItem> TABLE_CHIP = ITEMS.register("table_chip",
			() -> new CasinoItem("chip", new Item.Properties().stacksTo(64).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
	public static final DeferredHolder<Item, CasinoItem> SCRATCH_CARD = ITEMS.register("scratch_card",
			() -> new CasinoItem("scratch", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
	public static final DeferredHolder<Item, CasinoItem> LOADED_DICE = ITEMS.register("loaded_dice",
			() -> new CasinoItem("loaded_dice", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));
	public static final DeferredHolder<Item, CasinoItem> CRASH_SHIELD = ITEMS.register("crash_shield",
			() -> new CasinoItem("crash_shield", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));
	public static final DeferredHolder<Item, CasinoItem> PLINKO_MAGNET = ITEMS.register("plinko_magnet",
			() -> new CasinoItem("plinko_magnet", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));
	public static final DeferredHolder<Item, CasinoItem> SECOND_CHANCE = ITEMS.register("second_chance",
			() -> new CasinoItem("second_chance", new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));
	public static final DeferredHolder<net.minecraft.world.level.block.Block, SlotMachineBlock> SLOT_MACHINE = BLOCKS.register("slot_machine",
			() -> new SlotMachineBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
					.mapColor(net.minecraft.world.level.material.MapColor.GOLD).strength(2.5f, 6f)
					.sound(net.minecraft.world.level.block.SoundType.METAL)));
	public static final DeferredHolder<Item, net.minecraft.world.item.BlockItem> SLOT_MACHINE_ITEM = ITEMS.register("slot_machine",
			() -> new net.minecraft.world.item.BlockItem(SLOT_MACHINE.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
	/** A case to open (quest rewards, /bubble givecase). Which case is in its custom data. */
	public static final DeferredHolder<Item, CaseItem> CASE = ITEMS.register("case",
			() -> new CaseItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));
	/** Spins the mid-run wheel (found in cases and chests). */
	public static final DeferredHolder<Item, WheelSpinItem> WHEEL_SPIN = ITEMS.register("wheel_spin",
			() -> new WheelSpinItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
	/** Opens the shop for whoever uses it, for a while (cases and bosses). */
	public static final DeferredHolder<Item, ShopKeyItem> SHOP_KEY = ITEMS.register("shop_key",
			() -> new ShopKeyItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)));
	/** The gatling skeleton's bow: hold right-click to spray arrows (dropped by gatling skeletons now and then). */
	public static final DeferredHolder<Item, GatlingBowItem> GATLING_BOW = ITEMS.register("gatling_bow",
			() -> new GatlingBowItem(new Item.Properties().durability(384).rarity(net.minecraft.world.item.Rarity.EPIC)));
	/** One-use items (plain paper for now; found as loot, see OneUseLoot): an anvil on something's head, a cleanse, and a grudge. */
	public static final DeferredHolder<Item, Knockdown.KnockdownItem> KNOCKDOWN = ITEMS.register("knockdown",
			() -> new Knockdown.KnockdownItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
	public static final DeferredHolder<Item, DispelMagicItem> DISPEL_MAGIC = ITEMS.register("dispel_magic",
			() -> new DispelMagicItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
	public static final DeferredHolder<Item, FuckMoonahItem> FUCK_MOONAH = ITEMS.register("fuck_moonah",
			() -> new FuckMoonahItem(new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
	/** Dev items (DevItems): ops and creative only. */
	public static final DeferredHolder<Item, DevItems.PrismBladeItem> PRISM_BLADE = ITEMS.register("prism_blade",
			() -> new DevItems.PrismBladeItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()));
	public static final DeferredHolder<Item, DevItems.ChunkEaterItem> CHUNK_EATER = ITEMS.register("chunk_eater",
			() -> new DevItems.ChunkEaterItem(new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()));
	// ---- TUFFium (Tuffium): the ore, its raw form and ingot, tools and armour
	private static final DeferredRegister<net.minecraft.world.item.ArmorMaterial> ARMOR_MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, Bubble.MOD_ID);
	public static final DeferredHolder<net.minecraft.world.item.ArmorMaterial, net.minecraft.world.item.ArmorMaterial> TUFFIUM_ARMOR =
			ARMOR_MATERIALS.register("tuffium", Tuffium::material);
	public static final DeferredHolder<net.minecraft.world.level.block.Block, Tuffium.OreBlock> TUFFIUM_ORE = BLOCKS.register("tuffium_ore",
			() -> new Tuffium.OreBlock(Tuffium.oreProps()));
	public static final DeferredHolder<Item, net.minecraft.world.item.BlockItem> TUFFIUM_ORE_ITEM = ITEMS.register("tuffium_ore",
			() -> new net.minecraft.world.item.BlockItem(TUFFIUM_ORE.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()));
	public static final DeferredHolder<Item, Item> RAW_TUFFIUM = ITEMS.register("raw_tuffium",
			() -> new Item(new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE).fireResistant()));
	public static final DeferredHolder<Item, Item> TUFFIUM_INGOT = ITEMS.register("tuffium_ingot",
			() -> new Item(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()));
	public static final DeferredHolder<Item, Tuffium.Sword> TUFFIUM_SWORD = ITEMS.register("tuffium_sword",
			() -> new Tuffium.Sword(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
	public static final DeferredHolder<Item, Tuffium.Axe> TUFFIUM_AXE = ITEMS.register("tuffium_axe",
			() -> new Tuffium.Axe(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
	public static final DeferredHolder<Item, Tuffium.Pickaxe> TUFFIUM_PICKAXE = ITEMS.register("tuffium_pickaxe",
			() -> new Tuffium.Pickaxe(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
	public static final DeferredHolder<Item, Tuffium.Armor> TUFFIUM_HELMET = ITEMS.register("tuffium_helmet",
			() -> new Tuffium.Armor(TUFFIUM_ARMOR, net.minecraft.world.item.ArmorItem.Type.HELMET, new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
	public static final DeferredHolder<Item, Tuffium.Armor> TUFFIUM_CHESTPLATE = ITEMS.register("tuffium_chestplate",
			() -> new Tuffium.Armor(TUFFIUM_ARMOR, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE, new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
	public static final DeferredHolder<Item, Tuffium.Armor> TUFFIUM_LEGGINGS = ITEMS.register("tuffium_leggings",
			() -> new Tuffium.Armor(TUFFIUM_ARMOR, net.minecraft.world.item.ArmorItem.Type.LEGGINGS, new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
	public static final DeferredHolder<Item, Tuffium.Armor> TUFFIUM_BOOTS = ITEMS.register("tuffium_boots",
			() -> new Tuffium.Armor(TUFFIUM_ARMOR, net.minecraft.world.item.ArmorItem.Type.BOOTS, new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
	public static final DeferredHolder<Item, Pacing.Locator> FORTRESS_LOCATOR = ITEMS.register("fortress_locator",
			() -> new Pacing.Locator(Pacing.FORTRESS, new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
	public static final DeferredHolder<Item, Pacing.Locator> STRONGHOLD_LOCATOR = ITEMS.register("stronghold_locator",
			() -> new Pacing.Locator(Pacing.STRONGHOLD, new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
	/** Everything TUFFium that's drawn as a tinted vanilla iron texture (client/BubbleClient pulses the tint). */
	public static java.util.List<DeferredHolder<Item, ? extends Item>> tuffiumTinted() {
		return java.util.List.of(RAW_TUFFIUM, TUFFIUM_INGOT, TUFFIUM_SWORD, TUFFIUM_AXE, TUFFIUM_PICKAXE,
				TUFFIUM_HELMET, TUFFIUM_CHESTPLATE, TUFFIUM_LEGGINGS, TUFFIUM_BOOTS);
	}
	private static final DeferredRegister<com.mojang.serialization.MapCodec<? extends net.neoforged.neoforge.common.loot.IGlobalLootModifier>> LOOT_MODIFIERS =
			DeferredRegister.create(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Bubble.MOD_ID);
	static {
		LOOT_MODIFIERS.register("chest_extras", () -> ChestExtras.CODEC);
	}

	public static final DeferredHolder<EntityType<?>, EntityType<RainbowCreeper>> RAINBOW_CREEPER = ENTITIES.register("rainbow_creeper",
			() -> EntityType.Builder.of(RainbowCreeper::new, MobCategory.MONSTER).sized(0.6f, 1.7f).clientTrackingRange(8).build("bubble:rainbow_creeper"));
	public static final DeferredHolder<EntityType<?>, EntityType<NukeCreeper>> NUKE_CREEPER = ENTITIES.register("nuke_creeper",
			() -> EntityType.Builder.of(NukeCreeper::new, MobCategory.MONSTER).sized(0.84f, 2.38f).clientTrackingRange(10).build("bubble:nuke_creeper"));

	public static final DeferredHolder<EntityType<?>, EntityType<GatlingSkeleton>> GATLING_SKELETON = ENTITIES.register("gatling_skeleton",
			() -> EntityType.Builder.of(GatlingSkeleton::new, MobCategory.MONSTER).sized(0.6f, 1.99f).eyeHeight(1.74f).clientTrackingRange(8).build("bubble:gatling_skeleton"));
	public static final DeferredHolder<EntityType<?>, EntityType<GatlingArrow>> GATLING_ARROW = ENTITIES.register("gatling_arrow",
			() -> EntityType.Builder.<GatlingArrow>of(GatlingArrow::new, MobCategory.MISC).sized(0.5f, 0.5f).clientTrackingRange(4).updateInterval(20)
					.build("bubble:gatling_arrow"));

	public static final DeferredHolder<EntityType<?>, EntityType<PrismBeam>> PRISM_BEAM = ENTITIES.register("prism_beam",
			() -> EntityType.Builder.<PrismBeam>of(PrismBeam::new, MobCategory.MISC).sized(0.5f, 0.5f).clientTrackingRange(8).updateInterval(10)
					.noSave().build("bubble:prism_beam"));

	public static final DeferredHolder<EntityType<?>, EntityType<Watcher>> WATCHER = ENTITIES.register("watcher",
			() -> EntityType.Builder.of(Watcher::new, MobCategory.MONSTER).sized(0.6f, 2.9f).eyeHeight(2.55f).clientTrackingRange(8).build("bubble:watcher"));
	public static final DeferredHolder<EntityType<?>, EntityType<EvilWatcher>> EVIL_WATCHER = ENTITIES.register("evil_watcher",
			() -> EntityType.Builder.of(EvilWatcher::new, MobCategory.MONSTER).sized(0.6f, 2.9f).eyeHeight(2.55f).clientTrackingRange(10).build("bubble:evil_watcher"));

	public static final DeferredHolder<EntityType<?>, EntityType<JockeyJockey>> JOCKEY_JOCKEY = ENTITIES.register("jockey_jockey",
			() -> EntityType.Builder.of(JockeyJockey::new, MobCategory.MONSTER).sized(1.4f, 0.9f).clientTrackingRange(8).build("bubble:jockey_jockey"));
	public static final DeferredHolder<EntityType<?>, EntityType<SwarmZombie>> SWARM_ZOMBIE = ENTITIES.register("swarm_zombie",
			() -> EntityType.Builder.of(SwarmZombie::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(8).build("bubble:swarm_zombie"));
	public static final DeferredHolder<EntityType<?>, EntityType<Swarmling>> SWARMLING = ENTITIES.register("swarmling",
			() -> EntityType.Builder.of(Swarmling::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(6).build("bubble:swarmling"));

	private static final DeferredRegister<net.minecraft.world.effect.MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Bubble.MOD_ID);
	/** Cursed: no attacking and no using items while it lasts (the TUFF Witch's giant potion). */
	public static final DeferredHolder<net.minecraft.world.effect.MobEffect, Cursed.Effect> CURSED = EFFECTS.register("cursed", Cursed.Effect::new);

	/** Stunned: can't move, and a mob does nothing at all (the Knockdown anvil). */
	public static final DeferredHolder<net.minecraft.world.effect.MobEffect, Stunned.Effect> STUNNED = EFFECTS.register("stunned", Stunned.Effect::new);
	/** The Knockdown item's anvil: worked out from its target on both sides, so the server never needs to send where it is. */
	public static final DeferredHolder<EntityType<?>, EntityType<KnockdownAnvil>> KNOCKDOWN_ANVIL = ENTITIES.register("knockdown_anvil",
			() -> EntityType.Builder.<KnockdownAnvil>of(KnockdownAnvil::new, MobCategory.MISC).sized(0.9f, 0.9f).clientTrackingRange(8)
					.updateInterval(Integer.MAX_VALUE).noSave().build("bubble:knockdown_anvil"));

	public static final DeferredHolder<EntityType<?>, EntityType<TuffWitch>> TUFF_WITCH = ENTITIES.register("tuff_witch",
			() -> EntityType.Builder.of(TuffWitch::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.62f).clientTrackingRange(8).build("bubble:tuff_witch"));
	public static final DeferredHolder<EntityType<?>, EntityType<GiantPotion>> GIANT_POTION = ENTITIES.register("giant_potion",
			() -> EntityType.Builder.<GiantPotion>of(GiantPotion::new, MobCategory.MISC).sized(0.75f, 0.75f).clientTrackingRange(6).updateInterval(10)
					.build("bubble:giant_potion"));
	public static final DeferredHolder<EntityType<?>, EntityType<AuraMan>> AURA_MAN = ENTITIES.register("aura_man",
			() -> EntityType.Builder.of(AuraMan::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(8).build("bubble:aura_man"));

	static {
		ITEMS.register("tuff_witch_spawn_egg", () -> new DeferredSpawnEggItem(TUFF_WITCH, 0x340000, 0xA9656A, new Item.Properties()));
		ITEMS.register("aura_man_spawn_egg", () -> new DeferredSpawnEggItem(AURA_MAN, 0x00AFAF, 0x39FF6A, new Item.Properties()));
		ITEMS.register("jockey_jockey_spawn_egg", () -> new DeferredSpawnEggItem(JOCKEY_JOCKEY, 0x342D27, 0x0C424E, new Item.Properties()));
		ITEMS.register("swarm_zombie_spawn_egg", () -> new DeferredSpawnEggItem(SWARM_ZOMBIE, 0x00AFAF, 0x799C65, new Item.Properties()));
		ITEMS.register("watcher_spawn_egg", () -> new DeferredSpawnEggItem(WATCHER, 0x161616, 0xFF2020, new Item.Properties()));
		ITEMS.register("evil_watcher_spawn_egg", () -> new DeferredSpawnEggItem(EVIL_WATCHER, 0x161616, 0xFF4FD8, new Item.Properties()));
		ITEMS.register("gatling_skeleton_spawn_egg", () -> new DeferredSpawnEggItem(GATLING_SKELETON, 0xC1C1C1, 0x8A1C1C, new Item.Properties()));
		ITEMS.register("rainbow_creeper_spawn_egg", () -> new DeferredSpawnEggItem(RAINBOW_CREEPER, 0xFF4FD8, 0x52E8FF, new Item.Properties()));
		ITEMS.register("nuke_creeper_spawn_egg", () -> new DeferredSpawnEggItem(NUKE_CREEPER, 0x2F3B1F, 0xF5D90A, new Item.Properties()));
	}

	private ModContent() {
	}

	static void register(IEventBus modBus) {
		ENTITIES.register(modBus);
		ARMOR_MATERIALS.register(modBus);
		BLOCKS.register(modBus);
		ITEMS.register(modBus);
		EFFECTS.register(modBus);
		LOOT_MODIFIERS.register(modBus);
		modBus.addListener((EntityAttributeCreationEvent e) -> {
			// a witch's and a zombie's own health: Resistance I is what makes them tough
			e.put(TUFF_WITCH.get(), net.minecraft.world.entity.monster.Witch.createAttributes().build());
			e.put(AURA_MAN.get(), net.minecraft.world.entity.monster.Zombie.createAttributes().add(Attributes.MOVEMENT_SPEED, AuraMan.SPEED)
					.add(Attributes.FOLLOW_RANGE, AuraMan.FOLLOW_RANGE).build());
			e.put(GATLING_SKELETON.get(), net.minecraft.world.entity.monster.AbstractSkeleton.createAttributes().build());
			e.put(WATCHER.get(), net.minecraft.world.entity.monster.EnderMan.createAttributes().build());
			e.put(EVIL_WATCHER.get(), net.minecraft.world.entity.monster.EnderMan.createAttributes().add(Attributes.MAX_HEALTH, 60).build());
			e.put(JOCKEY_JOCKEY.get(), net.minecraft.world.entity.monster.Spider.createAttributes().add(Attributes.MAX_HEALTH, 24).build());
			e.put(SWARM_ZOMBIE.get(), net.minecraft.world.entity.monster.Zombie.createAttributes().build());
			e.put(SWARMLING.get(), net.minecraft.world.entity.monster.Zombie.createAttributes().add(Attributes.MAX_HEALTH, 1)
					.add(Attributes.SCALE, 0.33).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ATTACK_DAMAGE, 1).build());
			e.put(RAINBOW_CREEPER.get(), Creeper.createAttributes().add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.FOLLOW_RANGE, 128).build());
			e.put(NUKE_CREEPER.get(), Creeper.createAttributes().add(Attributes.MOVEMENT_SPEED, 0.25 * NukeCreeper.SPEED)
					.add(Attributes.MAX_HEALTH, 60).add(Attributes.KNOCKBACK_RESISTANCE, 0.9).build());
		});
		modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
			if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
				e.accept(WHEEL_SPIN.get());
				e.accept(SHOP_KEY.get());
				e.accept(KNOCKDOWN.get());
				e.accept(DISPEL_MAGIC.get());
				e.accept(FUCK_MOONAH.get());
				e.accept(TABLE_CHIP.get());
				e.accept(SCRATCH_CARD.get());
				e.accept(LOADED_DICE.get());
				e.accept(CRASH_SHIELD.get());
				e.accept(PLINKO_MAGNET.get());
				e.accept(SECOND_CHANCE.get());
				e.accept(SLOT_MACHINE_ITEM.get());
			}
			if (e.getTabKey() == CreativeModeTabs.COMBAT) {
				e.accept(GATLING_BOW.get());
				e.accept(PRISM_BLADE.get());
				e.accept(CHUNK_EATER.get());
				e.accept(TUFFIUM_SWORD.get());
				e.accept(TUFFIUM_AXE.get());
				e.accept(TUFFIUM_HELMET.get());
				e.accept(TUFFIUM_CHESTPLATE.get());
				e.accept(TUFFIUM_LEGGINGS.get());
				e.accept(TUFFIUM_BOOTS.get());
			}
			if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
				e.accept(TUFFIUM_PICKAXE.get());
				e.accept(FORTRESS_LOCATOR.get());
				e.accept(STRONGHOLD_LOCATOR.get());
			}
			if (e.getTabKey() == CreativeModeTabs.INGREDIENTS) {
				e.accept(RAW_TUFFIUM.get());
				e.accept(TUFFIUM_INGOT.get());
			}
			if (e.getTabKey() == CreativeModeTabs.NATURAL_BLOCKS) {
				e.accept(TUFFIUM_ORE_ITEM.get());
			}
			if (e.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
				ITEMS.getEntries().stream().filter(i -> i.get() instanceof DeferredSpawnEggItem).forEach(i -> e.accept(i.get()));
			}
		});
	}
}
