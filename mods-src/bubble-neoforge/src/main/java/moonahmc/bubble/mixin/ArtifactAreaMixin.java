package moonahmc.bubble.mixin;

import moonahmc.bubble.ArtifactsOnPlayers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;
import java.util.function.Predicate;

/**
 * Artifacts that hit everything around you leave players out: the Bunny Hoppers' repel, the Fire Gauntlet's splash and
 * sparks, the Golden Hook's pull, the Withered Bracelet's spreading wither and the blindness where a Chorus Totem or
 * Warp Drive teleports. (The Whoopee Cushion is in ArtifactCushionMixin.) See ArtifactsOnPlayers.
 * Optional (bubble-compat.mixins.json).
 */
@Pseudo
@Mixin(targets = {
		"it.hurts.shatterbyte.reliquified_artifacts.items.bracelet.WitheredBraceletItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.charm.ChorusTotemItem",
		"it.hurts.shatterbyte.reliquified_artifacts.items.charm.WarpDriveItem",
		"it.hurts.shatterbyte.reliquified_artifacts.items.feet.BunnyHoppersItem$BunnyHoppersEvent",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.FireGauntletItem$CommonEvents",
		"it.hurts.shatterbyte.reliquified_artifacts.items.hands.GoldenHookItem$CommonEvents"
}, remap = false)
abstract class ArtifactAreaMixin {
	@Redirect(method = {"onLivingDeath", "applyBlindnessAndForget", "onPlayerJumping", "onLivingIncomingDamageDealing"}, remap = false, require = 0,
			at = @At(value = "INVOKE", remap = false,
					target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
	private static <T extends Entity> List<T> bubble$noPlayersAround(Level level, Class<T> type, AABB box, Predicate<? super T> filter) {
		return level.getEntitiesOfClass(type, box, ArtifactsOnPlayers.targets(filter));
	}
}
