package moonahmc.metacelestial;

import moonahmc.metacelestial.boss.AnomalyEntity;
import moonahmc.metacelestial.boss.Collapse;
import moonahmc.metacelestial.boss.DyingStar;
import moonahmc.metacelestial.boss.FallenCherub;
import moonahmc.metacelestial.boss.FallenStarEntity;
import moonahmc.metacelestial.boss.HaloGeyser;
import moonahmc.metacelestial.boss.MetaIllusion;
import moonahmc.metacelestial.boss.MetaMoth;
import moonahmc.metacelestial.boss.MetaSkull;
import moonahmc.metacelestial.boss.MetaTarget;
import moonahmc.metacelestial.boss.MetaWither;
import moonahmc.metacelestial.boss.SunderedHalo;
import moonahmc.metacelestial.world.AnomalyItem;
import moonahmc.metacelestial.world.BoneParticleItem;
import moonahmc.metacelestial.world.EggRitualEntity;
import moonahmc.metacelestial.world.NucleoBlock;
import moonahmc.metacelestial.world.NucleoBlockEntity;
import moonahmc.metacelestial.world.MetaEggBlock;
import moonahmc.metacelestial.world.MetaEggBlockEntity;
import moonahmc.metacelestial.world.SingularityPortal;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Everything the mod adds to the game's registries: blocks, items, block entities, entities and the creative tab. */
public final class Content {
	private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Metacelestial.MOD_ID);
	private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Metacelestial.MOD_ID);
	private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Metacelestial.MOD_ID);
	private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Metacelestial.MOD_ID);
	private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Metacelestial.MOD_ID);
	private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Metacelestial.MOD_ID);

	/** The fight's own debuff: like Wither, but it takes your maximum health. See Collapse. */
	public static final DeferredHolder<MobEffect, Collapse> COLLAPSE = EFFECTS.register("metastellar_collapse", Collapse::new);

	// ------------------------------------------------------------------ blocks

	/** A dragon egg turned with a Nether Star: white, with angelic rings. A Wither summoned next to it starts the ritual. */
	public static final DeferredHolder<Block, MetaEggBlock> EGG = BLOCKS.register("metacelestial_egg", () -> new MetaEggBlock(
			BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(3.0f, 9.0f).lightLevel(s -> 9).noOcclusion()
					.pushReaction(PushReaction.DESTROY).sound(SoundType.AMETHYST)));
	/** The arena's sea bed: can't be broken, glows, and the starry floor is drawn just above it. */
	public static final DeferredHolder<Block, Block> ABYSS_FLOOR = BLOCKS.register("abyss_floor", () -> new Block(
			BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(-1.0f, 3600000.0f).lightLevel(s -> 15).noLootTable()
					.pushReaction(PushReaction.BLOCK).isValidSpawn((s, l, p, t) -> false)));
	/** Nine bone particles: placed, it turns the Horizon Veil inside out for whoever stands near it. */
	public static final DeferredHolder<Block, NucleoBlock> NUCLEO = BLOCKS.register("calcified_nucleoagglomerate", () -> new NucleoBlock(
			BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(0.6f, 1200.0f).lightLevel(s -> 12).noOcclusion().noLootTable()
					.pushReaction(PushReaction.BLOCK).sound(SoundType.BONE_BLOCK)));

	// ------------------------------------------------------------------ items

	public static final DeferredHolder<Item, BlockItem> EGG_ITEM = ITEMS.register("metacelestial_egg",
			() -> new BlockItem(EGG.get(), new Item.Properties().rarity(Rarity.EPIC).fireResistant()));
	public static final DeferredHolder<Item, BlockItem> NUCLEO_ITEM = ITEMS.register("calcified_nucleoagglomerate",
			() -> new NucleoBlock.NucleoItem(NUCLEO.get(), new Item.Properties().rarity(Rarity.RARE)));
	/** Dropped by Ossified Skulls a player breaks. Only one part of its whole. */
	public static final DeferredHolder<Item, BoneParticleItem> BONE_PARTICLE = ITEMS.register("nucleophilic_bone_particle",
			() -> new BoneParticleItem(new Item.Properties().rarity(Rarity.UNCOMMON)));
	/** Four bone particles in a square: a small, short inversion field. The trap recipe. */
	public static final DeferredHolder<Item, AnomalyItem> ANOMALY = ITEMS.register("unstable_nucleophilic_anomaly",
			() -> new AnomalyItem(new Item.Properties().rarity(Rarity.UNCOMMON).stacksTo(16)));
	/** What the boss leaves behind (a placeholder trophy for now). */
	public static final DeferredHolder<Item, Item> HEART = ITEMS.register("metacelestial_heart",
			() -> new Item(new Item.Properties().rarity(Rarity.EPIC).stacksTo(1).fireResistant()));

	// ------------------------------------------------------------------ block entities

	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MetaEggBlockEntity>> EGG_BE = BLOCK_ENTITIES.register("metacelestial_egg",
			() -> BlockEntityType.Builder.of(MetaEggBlockEntity::new, EGG.get()).build(null));
	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NucleoBlockEntity>> NUCLEO_BE = BLOCK_ENTITIES.register("calcified_nucleoagglomerate",
			() -> BlockEntityType.Builder.of(NucleoBlockEntity::new, NUCLEO.get()).build(null));

	// ------------------------------------------------------------------ entities

	private static String key(String path) {
		return Metacelestial.MOD_ID + ":" + path;
	}

	/** The boss: a Wither one and a half times the size. */
	public static final DeferredHolder<EntityType<?>, EntityType<MetaWither>> WITHER = ENTITIES.register("metacelestial_wither",
			() -> EntityType.Builder.of(MetaWither::new, MobCategory.MONSTER).sized(2.4f, 5.25f).eyeHeight(4.2f).fireImmune().clientTrackingRange(32)
					.updateInterval(2).noSave().build(key("metacelestial_wither")));
	/** Every skull, comet and bolt the fight throws. */
	public static final DeferredHolder<EntityType<?>, EntityType<MetaSkull>> SKULL = ENTITIES.register("seraph_skull",
			() -> EntityType.Builder.<MetaSkull>of(MetaSkull::new, MobCategory.MISC).sized(0.9f, 0.9f).fireImmune().clientTrackingRange(16)
					.updateInterval(10).noSave().build(key("seraph_skull")));
	/** Things a mechanic asks you to hit: the Eye, the wheel's pointer, a tether. */
	public static final DeferredHolder<EntityType<?>, EntityType<MetaTarget>> TARGET = ENTITIES.register("mechanic_target",
			() -> EntityType.Builder.<MetaTarget>of(MetaTarget::new, MobCategory.MISC).sized(1.6f, 1.6f).fireImmune().clientTrackingRange(20)
					.updateInterval(2).noSave().build(key("mechanic_target")));
	public static final DeferredHolder<EntityType<?>, EntityType<SunderedHalo>> HALO = ENTITIES.register("sundered_halo",
			() -> EntityType.Builder.<SunderedHalo>of(SunderedHalo::new, MobCategory.MISC).sized(5.0f, 5.0f).fireImmune().clientTrackingRange(32)
					.updateInterval(2).noSave().build(key("sundered_halo")));
	public static final DeferredHolder<EntityType<?>, EntityType<MetaMoth>> MOTH = ENTITIES.register("meta_moth",
			() -> EntityType.Builder.of(MetaMoth::new, MobCategory.MONSTER).sized(0.4f, 0.8f).eyeHeight(0.51875f).fireImmune().clientTrackingRange(10)
					.noSave().build(key("meta_moth")));
	public static final DeferredHolder<EntityType<?>, EntityType<FallenCherub>> CHERUB = ENTITIES.register("fallen_cherub",
			() -> EntityType.Builder.of(FallenCherub::new, MobCategory.MONSTER).sized(0.6f, 1.99f).eyeHeight(1.74f).fireImmune().clientTrackingRange(12)
					.noSave().build(key("fallen_cherub")));
	/** A white wither skeleton, very fast, that only gets in the way. */
	public static final DeferredHolder<EntityType<?>, EntityType<DyingStar>> DYING_STAR = ENTITIES.register("dying_star",
			() -> EntityType.Builder.of(DyingStar::new, MobCategory.MONSTER).sized(0.7f, 2.4f).eyeHeight(2.1f).fireImmune().clientTrackingRange(10)
					.noSave().build(key("dying_star")));
	public static final DeferredHolder<EntityType<?>, EntityType<HaloGeyser>> GEYSER = ENTITIES.register("halo_geyser",
			() -> EntityType.Builder.<HaloGeyser>of(HaloGeyser::new, MobCategory.MISC).sized(5.0f, 0.4f).fireImmune().clientTrackingRange(20)
					.updateInterval(20).noSave().build(key("halo_geyser")));
	/** The black sphere: the way into the arena (overworld) and the way out (after the boss dies). */
	public static final DeferredHolder<EntityType<?>, EntityType<SingularityPortal>> SINGULARITY = ENTITIES.register("singularity",
			() -> EntityType.Builder.<SingularityPortal>of(SingularityPortal::new, MobCategory.MISC).sized(5.0f, 5.0f).fireImmune().clientTrackingRange(16)
					.updateInterval(10).build(key("singularity")));
	public static final DeferredHolder<EntityType<?>, EntityType<EggRitualEntity>> EGG_RITUAL = ENTITIES.register("egg_ritual",
			() -> EntityType.Builder.<EggRitualEntity>of(EggRitualEntity::new, MobCategory.MISC).sized(0.9f, 1.0f).fireImmune().clientTrackingRange(12)
					.updateInterval(1).noSave().build(key("egg_ritual")));
	public static final DeferredHolder<EntityType<?>, EntityType<FallenStarEntity>> FALLEN_STAR = ENTITIES.register("fallen_star",
			() -> EntityType.Builder.<FallenStarEntity>of(FallenStarEntity::new, MobCategory.MISC).sized(1.6f, 1.6f).fireImmune().clientTrackingRange(32)
					.updateInterval(10).noSave().build(key("fallen_star")));
	public static final DeferredHolder<EntityType<?>, EntityType<AnomalyEntity>> ANOMALY_FIELD = ENTITIES.register("inversion_anomaly",
			() -> EntityType.Builder.<AnomalyEntity>of(AnomalyEntity::new, MobCategory.MISC).sized(0.5f, 0.5f).fireImmune().clientTrackingRange(10)
					.updateInterval(20).noSave().build(key("inversion_anomaly")));
	public static final DeferredHolder<EntityType<?>, EntityType<MetaIllusion>> ILLUSION = ENTITIES.register("mirror_illusion",
			() -> EntityType.Builder.<MetaIllusion>of(MetaIllusion::new, MobCategory.MISC).sized(2.4f, 5.25f).fireImmune().clientTrackingRange(32)
					.updateInterval(2).noSave().build(key("mirror_illusion")));

	static {
		TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.metacelestial"))
				.icon(() -> new ItemStack(EGG_ITEM.get())).displayItems((params, out) -> {
					out.accept(EGG_ITEM.get());
					out.accept(BONE_PARTICLE.get());
					out.accept(ANOMALY.get());
					out.accept(NUCLEO_ITEM.get());
					out.accept(HEART.get());
				}).build());
	}

	private Content() {
	}

	static void register(IEventBus modBus) {
		BLOCKS.register(modBus);
		ITEMS.register(modBus);
		BLOCK_ENTITIES.register(modBus);
		ENTITIES.register(modBus);
		TABS.register(modBus);
		EFFECTS.register(modBus);
		modBus.addListener((EntityAttributeCreationEvent e) -> {
			// the boss keeps its real health itself (MetaWither); this bar is only a mirror of it for other mods
			e.put(WITHER.get(), Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 1024).add(Attributes.ARMOR, 4)
					.add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 256).add(Attributes.FLYING_SPEED, 0.6)
					.add(Attributes.MOVEMENT_SPEED, 0.6).build());
			e.put(MOTH.get(), Vex.createAttributes().add(Attributes.MAX_HEALTH, 8).add(Attributes.ATTACK_DAMAGE, 3).build());
			e.put(CHERUB.get(), AbstractSkeleton.createAttributes().add(Attributes.MAX_HEALTH, 16).add(Attributes.FLYING_SPEED, 0.5)
					.add(Attributes.FOLLOW_RANGE, 96).build());
			e.put(DYING_STAR.get(), Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.42)
					.add(Attributes.ATTACK_DAMAGE, 3).add(Attributes.FOLLOW_RANGE, 96).build());
		});
	}
}
