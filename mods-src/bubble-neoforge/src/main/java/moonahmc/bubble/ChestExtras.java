package moonahmc.bubble;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

/**
 * Extra loot in every chest loot table (vanilla, structure mods, and Lootr chests, which roll the same tables): now and
 * then a Wheel Spin, sometimes an ender pearl or two (1.39.0, 10%), very rarely a gun with ammo, and now and then one
 * of the one-use items (1.41.0, {@link OneUseLoot}), which a trial chamber's vaults and trial spawners give more often.
 * The chances are in config/bubble-cases.json under "extras". Chests in Bubble's own structures also get cases, spins
 * and one-use items by that structure's settings (BubbleStructures).
 */
public final class ChestExtras extends LootModifier {
	public static final MapCodec<ChestExtras> CODEC = RecordCodecBuilder.mapCodec(inst -> codecStart(inst).apply(inst, ChestExtras::new));

	public ChestExtras(LootItemCondition[] conditions) {
		super(conditions);
	}

	@Override
	protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext ctx) {
		var id = ctx.getQueriedLootTableId();
		if (id == null) {
			return loot;
		}
		var r = ctx.getRandom();
		boolean trial = OneUseLoot.trialReward(id.getPath());
		if (trial && r.nextDouble() < Gamble.extra("trialOneUse", OneUseLoot.TRIAL)) {
			OneUseLoot.addTo(loot, r);
		}
		if (!id.getPath().startsWith("chests/")) {
			return loot;
		}
		if (id.getNamespace().equals(Bubble.MOD_ID) && !id.getPath().equals(BubbleStructures.COMMON_LOOT)) {
			BubbleStructures.chestLoot(loot, r, id.getPath().substring("chests/".length())); // a Bubble structure's chest
		}
		if (!trial && r.nextDouble() < Gamble.extra("chestOneUse", OneUseLoot.CHEST)) {
			OneUseLoot.addTo(loot, r);
		}
		if (r.nextDouble() < Gamble.extra("chestWheelSpin", 0.03)) {
			loot.add(new ItemStack(ModContent.WHEEL_SPIN.get()));
		}
		Casino.chestLoot(loot, r);
		if (r.nextDouble() < Gamble.extra("chestPearls", 0.10)) {
			loot.add(new ItemStack(net.minecraft.world.item.Items.ENDER_PEARL, 1 + r.nextInt(2)));
		}
		if (Guns.available() && r.nextDouble() < Gamble.extra("chestGun", 0.006)) {
			Guns.Gun g = Guns.random(r);
			loot.add(Guns.gun(g));
			loot.add(Guns.ammo(g));
		}
		return loot;
	}

	@Override
	public MapCodec<? extends IGlobalLootModifier> codec() {
		return CODEC;
	}
}
