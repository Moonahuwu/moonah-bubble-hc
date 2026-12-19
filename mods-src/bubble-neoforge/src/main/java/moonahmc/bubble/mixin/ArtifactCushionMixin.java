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
 * The Whoopee Cushion (push and paralysis) and the toxic cloud it leaves (poison and nausea) leave players out. Same as
 * ArtifactAreaMixin, for methods that aren't static. Optional (bubble-compat.mixins.json).
 */
@Pseudo
@Mixin(targets = {
		"it.hurts.shatterbyte.reliquified_artifacts.items.hat.WhoopeeCushionItem",
		"it.hurts.shatterbyte.reliquified_artifacts.entities.WhoopeeCloudEntity"
}, remap = false)
abstract class ArtifactCushionMixin {
	@Redirect(method = {"activateAbility", "applyEffects"}, remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
			target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
	private <T extends Entity> List<T> bubble$noPlayersAround(Level level, Class<T> type, AABB box, Predicate<? super T> filter) {
		return level.getEntitiesOfClass(type, box, ArtifactsOnPlayers.targets(filter));
	}
}
