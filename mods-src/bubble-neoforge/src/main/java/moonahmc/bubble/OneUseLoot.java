package moonahmc.bubble;

import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Where the three one-use items (Knockdown, Dispel Magic, Fuck Moonah) come from. They're loot, and rare:
 * <ul>
 * <li>now and then in any chest ({@link ChestExtras});</li>
 * <li>more often from a trial chamber: its vaults, and what a trial spawner throws out when it's beaten;</li>
 * <li>from Bubble's own bosses (the TUFF Witch, Aura Man), for each player who helped ({@link Bosses}). No other boss
 * gives them: not Cataclysm's, not the mini-bosses.</li>
 * </ul>
 * The chances and the mix are in config/bubble-cases.json under "extras" (the numbers here are used when a key isn't
 * there): "chestOneUse", "trialOneUse", "bubbleBossOneUse", and the weights "oneUseKnockdown", "oneUseDispelMagic",
 * "oneUseFuckMoonah". Either of Bubble's bosses can have its own chance: "oneUse" in its "mobDrops" entry.
 */
final class OneUseLoot {
	/** One chest in about 33. */
	static final double CHEST = 0.03;
	/** One vault or beaten trial spawner in about 12. */
	static final double TRIAL = 0.08;
	/** Bubble's own bosses (Bosses.OWN): about one helper in seven, each time one dies. */
	static final double BUBBLE_BOSS = 0.15;
	/** The mix: Knockdown and Dispel Magic are the usual ones, Fuck Moonah is 1 in 10. */
	private static final double KNOCKDOWN = 45, DISPEL_MAGIC = 45, FUCK_MOONAH = 10;

	private OneUseLoot() {
	}

	/**
	 * Is this loot table a trial chamber's reward: a vault (ominous ones too), or the key / the consumables a trial
	 * spawner throws out when it's beaten? Not the things an ominous spawner drops on you during the fight, and not the
	 * chamber's ordinary chests and barrels (those count as chests).
	 */
	static boolean trialReward(String path) {
		return path.startsWith("chests/trial_chambers/reward")
				|| path.startsWith("spawners/") && path.contains("trial_chamber") && (path.endsWith("/key") || path.endsWith("/consumables"));
	}

	/** One of the three, by the weights. Empty only if every weight has been set to 0. */
	static ItemStack random(RandomSource r) {
		double k = Math.max(0, Gamble.extra("oneUseKnockdown", KNOCKDOWN));
		double d = Math.max(0, Gamble.extra("oneUseDispelMagic", DISPEL_MAGIC));
		double f = Math.max(0, Gamble.extra("oneUseFuckMoonah", FUCK_MOONAH));
		double total = k + d + f;
		if (total <= 0) {
			return ItemStack.EMPTY;
		}
		double roll = r.nextDouble() * total;
		if (roll < k) {
			return new ItemStack(ModContent.KNOCKDOWN.get());
		}
		return new ItemStack(roll < k + d ? ModContent.DISPEL_MAGIC.get() : ModContent.FUCK_MOONAH.get());
	}

	static void addTo(List<ItemStack> loot, RandomSource r) {
		ItemStack stack = random(r);
		if (!stack.isEmpty()) {
			loot.add(stack);
		}
	}
}
