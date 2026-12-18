package moonahmc.bubble;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;

/**
 * Run pacing (1.53.0): finding the Nether Fortress and the Stronghold shouldn't eat half the run. Nothing about the
 * objectives changes (you still go there, fight blazes, throw eyes and fill the portal); this only cuts the searching.
 * <ul>
 * <li>New worlds get a data pack that puts fortresses and strongholds closer (written when a run's world is made, so
 * a world that's already being played never has its structures moved under it).</li>
 * <li>Fortress and Stronghold Locators (shop, one use): a HUD pointer to the nearest one, in the right dimension.</li>
 * <li>Whoever reaches a fortress or stronghold first shares where it is: everyone hears the coordinates, and teammates
 * in that dimension who haven't been to one get the pointer.</li>
 * </ul>
 */
public final class Pacing {
	public static final int FORTRESS = 0, STRONGHOLD = 1;
	private static final String PACK = "bubble_pacing";
	public static final TagKey<Structure> FORTRESSES = TagKey.create(Registries.STRUCTURE,
			ResourceLocation.fromNamespaceAndPath("bubble", "fortresses"));
	private static final ResourceLocation FOUND_FORTRESS = ResourceLocation.withDefaultNamespace("nether/find_fortress");
	private static final ResourceLocation FOUND_STRONGHOLD = ResourceLocation.withDefaultNamespace("story/follow_ender_eye");

	private Pacing() {
	}

	// ------------------------------------------------------------------ worldgen (new worlds only)

	/**
	 * Vanilla: fortresses and bastions share one grid (one per 27x27 chunks, fortress 2 : bastion 3); strongholds' first
	 * ring is 1280-2816 blocks out. This pack: a 19-chunk grid with even odds (about 2.5x the fortresses) and the rings
	 * at half the distance (first ring about 640-1400 blocks).
	 */
	static void writeWorldgen(Path datapacks, boolean on) {
		Path dest = datapacks.resolve(PACK);
		try {
			if (Files.exists(dest)) {
				try (var walk = Files.walk(dest)) {
					for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
						Files.delete(p);
					}
				}
			}
			if (!on) {
				return;
			}
			Path sets = dest.resolve("data/minecraft/worldgen/structure_set");
			Files.createDirectories(sets);
			Files.writeString(dest.resolve("pack.mcmeta"),
					"{\"pack\": {\"pack_format\": 48, \"description\": \"Bubble: closer Nether Fortresses and Strongholds\"}}\n");
			Files.writeString(sets.resolve("nether_complexes.json"), """
					{
					  "placement": {"type": "minecraft:random_spread", "salt": 30084232, "separation": 4, "spacing": 19},
					  "structures": [
					    {"structure": "minecraft:fortress", "weight": 1},
					    {"structure": "minecraft:bastion_remnant", "weight": 1}
					  ]
					}
					""");
			Files.writeString(sets.resolve("strongholds.json"), """
					{
					  "placement": {"type": "minecraft:concentric_rings", "count": 128, "distance": 16,
					    "preferred_biomes": "#minecraft:stronghold_biased_to", "salt": 0, "spread": 3},
					  "structures": [{"structure": "minecraft:stronghold", "weight": 1}]
					}
					""");
			Bubble.LOG.info("Pacing: the new world gets closer Nether Fortresses and Strongholds");
		} catch (Exception e) {
			Bubble.LOG.error("Could not write the pacing data pack", e);
		}
	}

	// ------------------------------------------------------------------ sharing what someone found

	public static void init() {
		NeoForge.EVENT_BUS.addListener((AdvancementEvent.AdvancementEarnEvent e) -> {
			ResourceLocation id = e.getAdvancement().id();
			int kind = id.equals(FOUND_FORTRESS) ? FORTRESS : id.equals(FOUND_STRONGHOLD) ? STRONGHOLD : -1;
			if (kind < 0 || !(e.getEntity() instanceof ServerPlayer finder)) {
				return;
			}
			share(finder, kind, e.getAdvancement());
		});
	}

	private static void share(ServerPlayer finder, int kind, AdvancementHolder adv) {
		BlockPos at = finder.blockPosition();
		String name = finder.getGameProfile().getName();
		String what = kind == FORTRESS ? "a Nether Fortress" : "the Stronghold";
		ChatFormatting color = kind == FORTRESS ? ChatFormatting.RED : ChatFormatting.DARK_AQUA;
		finder.server.getPlayerList().broadcastSystemMessage(Component.literal("\u2691 ").withStyle(color)
				.append(Component.literal(name).withStyle(ChatFormatting.WHITE))
				.append(Component.literal(" found " + what + " at ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal(at.getX() + ", " + at.getY() + ", " + at.getZ()).withStyle(color))
				.append(Component.literal(kind == FORTRESS ? " (Nether)" : "").withStyle(ChatFormatting.GRAY)), false);
		for (ServerPlayer p : finder.server.getPlayerList().getPlayers()) {
			if (p != finder && p.level() == finder.level() && !p.getAdvancements().getOrStartProgress(adv).isDone()) {
				moonahmc.bubble.net.ServerPlayNetworking.send(p, new Payloads.LocatorPing(kind, true, at.getX(), at.getZ(), name));
			}
		}
	}

	// ------------------------------------------------------------------ the locators

	public static final class Locator extends Item {
		private final int kind;

		public Locator(int kind, Properties props) {
			super(props);
			this.kind = kind;
		}

		@Override
		public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
				return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
			}
			ResourceKey<Level> where = kind == FORTRESS ? Level.NETHER : Level.OVERWORLD;
			if (level.dimension() != where) {
				sp.displayClientMessage(Component.literal(kind == FORTRESS ? "This only works in the Nether."
						: "This only works in the Overworld.").withStyle(ChatFormatting.RED), true);
				return InteractionResultHolder.fail(stack);
			}
			BlockPos found = sl.findNearestMapStructure(kind == FORTRESS ? FORTRESSES : StructureTags.EYE_OF_ENDER_LOCATED,
					sp.blockPosition(), 100, false);
			sp.getCooldowns().addCooldown(this, 40);
			if (found == null) {
				// nothing found: keep the locator
				moonahmc.bubble.net.ServerPlayNetworking.send(sp, new Payloads.LocatorPing(kind, false, 0, 0, ""));
				return InteractionResultHolder.fail(stack);
			}
			moonahmc.bubble.net.ServerPlayNetworking.send(sp, new Payloads.LocatorPing(kind, true, found.getX(), found.getZ(), ""));
			level.playSound(null, sp.blockPosition(), kind == FORTRESS ? SoundEvents.FIRECHARGE_USE : SoundEvents.ENDER_EYE_LAUNCH,
					SoundSource.PLAYERS, 0.8f, 1.1f);
			stack.consume(1, sp);
			return InteractionResultHolder.consume(stack);
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
			lines.add(Component.literal(kind == FORTRESS ? "Points to the nearest Nether Fortress" : "Points to the nearest Stronghold")
					.withStyle(ChatFormatting.GRAY));
			lines.add(Component.literal(kind == FORTRESS ? "Use in the Nether. One use." : "Use in the Overworld. One use.")
					.withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
