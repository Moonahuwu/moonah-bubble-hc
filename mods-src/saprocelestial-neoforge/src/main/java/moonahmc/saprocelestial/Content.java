package moonahmc.saprocelestial;

import moonahmc.saprocelestial.boss.AnomalyEntity;
import moonahmc.saprocelestial.boss.FallenCherub;
import moonahmc.saprocelestial.boss.FallenStarEntity;
import moonahmc.saprocelestial.boss.HaloGeyser;
import moonahmc.saprocelestial.boss.SaproIllusion;
import moonahmc.saprocelestial.boss.SaproMoth;
import moonahmc.saprocelestial.boss.SaproSkull;
import moonahmc.saprocelestial.boss.SaproTarget;
import moonahmc.saprocelestial.boss.SaproWither;
import moonahmc.saprocelestial.boss.SunderedHalo;
import moonahmc.saprocelestial.world.AnomalyItem;
import moonahmc.saprocelestial.world.BoneParticleItem;
import moonahmc.saprocelestial.world.EggRitualEntity;
import moonahmc.saprocelestial.world.NucleoBlock;
import moonahmc.saprocelestial.world.NucleoBlockEntity;
import moonahmc.saprocelestial.world.SaproEggBlock;
import moonahmc.saprocelestial.world.SaproEggBlockEntity;
import moonahmc.saprocelestial.world.SingularityPortal;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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
	private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Saprocelestial.MOD_ID);
	private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Saprocelestial.MOD_ID);
	private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Saprocelestial.MOD_ID);
	private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Saprocelestial.MOD_ID);
	private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Saprocelestial.MOD_ID);

	// ------------------------------------------------------------------ blocks

	/** A dragon egg turned with a Nether Star: white, with angelic rings. A Wither summoned next to it starts the ritual. */
	public static final DeferredHolder<Block, SaproEggBlock> EGG = BLOCKS.register("saprocelestial_egg", () -> new SaproEggBlock(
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

	public static final DeferredHolder<Item, BlockItem> EGG_ITEM = ITEMS.register("saprocelestial_egg",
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
	public static final DeferredHolder<Item, Item> HEART = ITEMS.register("saprocelestial_heart",
			() -> new Item(new Item.Properties().rarity(Rarity.EPIC).stacksTo(1).fireResistant()));

	// ------------------------------------------------------------------ block entities

	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SaproEggBlockEntity>> EGG_BE = BLOCK_ENTITIES.register("saprocelestial_egg",
			() -> BlockEntityType.Builder.of(SaproEggBlockEntity::new, EGG.get()).build(null));
	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NucleoBlockEntity>> NUCLEO_BE = BLOCK_ENTITIES.register("calcified_nucleoagglomerate",
			() -> BlockEntityType.Builder.of(NucleoBlockEntity::new, NUCLEO.get()).build(null));

	// ------------------------------------------------------------------ entities

	private static String key(String path) {
		return Saprocelestial.MOD_ID + ":" + path;
	}

	/** The boss: one and a half times a Wither. */
	public static final DeferredHolder<EntityType<?>, EntityType<SaproWither>> WITHER = ENTITIES.register("saprocelestial_wither",
			() -> EntityType.Builder.of(SaproWither::new, MobCategory.MONSTER).sized(2.4f, 5.25f).eyeHeight(4.2f).fireImmune().clientTrackingRange(32)
					.updateInterval(2).noSave().build(key("saprocelestial_wither")));
	/** Every skull, comet and bolt the fight throws. */
	public static final DeferredHolder<EntityType<?>, EntityType<SaproSkull>> SKULL = ENTITIES.register("seraph_skull",
			() -> EntityType.Builder.<SaproSkull>of(SaproSkull::new, MobCategory.MISC).sized(0.9f, 0.9f).fireImmune().clientTrackingRange(16)
					.updateInterval(10).noSave().build(key("seraph_skull")));
	/** Things a mechanic asks you to hit: rune nodes, facets, the wheel's pointer, a tether. */
	public static final DeferredHolder<EntityType<?>, EntityType<SaproTarget>> TARGET = ENTITIES.register("mechanic_target",
			() -> EntityType.Builder.<SaproTarget>of(SaproTarget::new, MobCategory.MISC).sized(1.6f, 1.6f).fireImmune().clientTrackingRange(20)
					.updateInterval(2).noSave().build(key("mechanic_target")));
	public static final DeferredHolder<EntityType<?>, EntityType<SunderedHalo>> HALO = ENTITIES.register("sundered_halo",
			() -> EntityType.Builder.<SunderedHalo>of(SunderedHalo::new, MobCategory.MISC).sized(5.0f, 5.0f).fireImmune().clientTrackingRange(32)
					.updateInterval(2).noSave().build(key("sundered_halo")));
	public static final DeferredHolder<EntityType<?>, EntityType<SaproMoth>> MOTH = ENTITIES.register("sapro_moth",
			() -> EntityType.Builder.of(SaproMoth::new, MobCategory.MONSTER).sized(0.4f, 0.8f).eyeHeight(0.51875f).fireImmune().clientTrackingRange(10)
					.noSave().build(key("sapro_moth")));
	public static final DeferredHolder<EntityType<?>, EntityType<FallenCherub>> CHERUB = ENTITIES.register("fallen_cherub",
			() -> EntityType.Builder.of(FallenCherub::new, MobCategory.MONSTER).sized(0.6f, 1.99f).eyeHeight(1.74f).fireImmune().clientTrackingRange(12)
					.noSave().build(key("fallen_cherub")));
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
	public static final DeferredHolder<EntityType<?>, EntityType<SaproIllusion>> ILLUSION = ENTITIES.register("mirror_illusion",
			() -> EntityType.Builder.<SaproIllusion>of(SaproIllusion::new, MobCategory.MISC).sized(2.4f, 5.25f).fireImmune().clientTrackingRange(32)
					.updateInterval(2).noSave().build(key("mirror_illusion")));

	static {
		TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.saprocelestial"))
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
		modBus.addListener((EntityAttributeCreationEvent e) -> {
			// the boss keeps its real health itself (SaproWither); this bar is only a mirror of it for other mods
			e.put(WITHER.get(), Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 1024).add(Attributes.ARMOR, 4)
					.add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 256).add(Attributes.FLYING_SPEED, 0.6)
					.add(Attributes.MOVEMENT_SPEED, 0.6).build());
			e.put(MOTH.get(), Vex.createAttributes().add(Attributes.MAX_HEALTH, 8).add(Attributes.ATTACK_DAMAGE, 3).build());
			e.put(CHERUB.get(), AbstractSkeleton.createAttributes().add(Attributes.MAX_HEALTH, 16).add(Attributes.FLYING_SPEED, 0.5)
					.add(Attributes.FOLLOW_RANGE, 96).build());
		});
	}
}
