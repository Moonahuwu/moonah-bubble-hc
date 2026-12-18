package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the three one-use items (Knockdown, Dispel Magic, Fuck Moonah) come from. They're loot, and since 1.55.0 about
 * as common as Table Chips, a little rarer in every place chips come from (they used to be rare finds):
 * <ul>
 * <li>chests ({@link ChestExtras}), and more often a trial chamber's vaults and what a beaten trial spawner throws out;</li>
 * <li>elites and mini-bosses, and now and then a swarm zombie, when a player kills one;</li>
 * <li>bosses, for each player who helped ({@link Bosses}): any boss, and Bubble's own (the TUFF Witch, Aura Man) a
 * bit more often;</li>
 * <li>one for everyone each time a stage is cleared.</li>
 * </ul>
 * The chances and the mix are in config/bubble-cases.json under "extras" (the numbers here are used when a key isn't
 * there): "chestOneUse", "trialOneUse", "eliteOneUse", "swarmOneUse", "bossOneUse", "bubbleBossOneUse", "stageOneUse"
 * (how many each; a fraction is a chance), and the weights "oneUseKnockdown", "oneUseDispelMagic", "oneUseFuckMoonah".
 * Any boss can have its own chance: "oneUse" in its "mobDrops" entry. 0 turns a source off.
 */
final class OneUseLoot {
	/** About one chest in 8 (chips: 0.15). */
	static final double CHEST = 0.12;
	/** One vault or beaten trial spawner in 4. */
	static final double TRIAL = 0.25;
	/** Elites and mini-bosses (chips: 0.5). */
	static final double ELITE = 0.4;
	/** Swarm zombies and swarmlings (chips: 0.03). */
	static final double SWARM = 0.02;
	/** Any boss: this chance for each player who helped (chips: 8 each, every time). */
	static final double BOSS = 0.6;
	/** Bubble's own bosses (Bosses.OWN): three helpers in four, each time one dies. */
	static final double BUBBLE_BOSS = 0.75;
	/** Everyone, each time a stage is cleared (chips: 2). */
	static final double STAGE = 1;
	/** The mix: Knockdown and Dispel Magic are the usual ones, Fuck Moonah is 1 in 10. */
	private static final double KNOCKDOWN = 45, DISPEL_MAGIC = 45, FUCK_MOONAH = 10;

	private OneUseLoot() {
	}

	/** Elites, mini-bosses and swarm zombies drop one now and then when a player kills them (bosses: see Bosses). */
	static void init() {
		NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
			if (!(e.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)
					|| !(e.getSource().getEntity() instanceof ServerPlayer p)
					|| p instanceof net.neoforged.neoforge.common.util.FakePlayer || Bosses.handles(mob)) {
				return;
			}
			String type = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
			double chance = ApothElites.isElite(mob) || Bosses.MINIBOSSES.contains(type) ? Gamble.extra("eliteOneUse", ELITE)
					: mob instanceof Swarmling || mob instanceof SwarmZombie ? Gamble.extra("swarmOneUse", SWARM) : 0;
			if (chance <= 0 || p.getRandom().nextDouble() >= chance) {
				return;
			}
			ItemStack stack = random(p.getRandom());
			if (stack.isEmpty()) {
				return;
			}
			ItemEntity drop = new ItemEntity(level, mob.getX(), mob.getY() + 0.5, mob.getZ(), stack);
			drop.setDefaultPickUpDelay();
			level.addFreshEntity(drop);
		});
	}

	/** A stage was cleared: everyone playing gets "stageOneUse" of them (1.5 = one, and a second one half the time). */
	static void stageCleared(MinecraftServer s) {
		double each = Gamble.extra("stageOneUse", STAGE);
		if (each <= 0) {
			return;
		}
		for (ServerPlayer p : s.getPlayerList().getPlayers()) {
			if (!BubbleServer.counts(p)) {
				continue;
			}
			int n = (int) Math.floor(each) + (p.getRandom().nextDouble() < each - Math.floor(each) ? 1 : 0);
			List<String> got = new ArrayList<>();
			for (int i = 0; i < Math.min(n, 16); i++) {
				ItemStack stack = random(p.getRandom());
				if (stack.isEmpty()) {
					continue;
				}
				got.add(stack.getHoverName().getString());
				p.getInventory().placeItemBackInInventory(stack);
			}
			if (!got.isEmpty()) {
				p.containerMenu.broadcastChanges();
				p.sendSystemMessage(Component.literal("★ Stage cleared: " + String.join(", ", got)).withStyle(ChatFormatting.GOLD));
			}
		}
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
