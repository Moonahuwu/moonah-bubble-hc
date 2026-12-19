package moonahmc.bubble;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/**
 * Artifacts (Reliquified Artifacts) leave other players alone: no pushing, pulling, stunning, poison, fire, blindness,
 * sparks, item stealing or bonus damage on a teammate. They work as usual on mobs, and whatever they do for the
 * player wearing them stays. The Artifact*Mixin classes ask here; "artifactsHitPlayers" in config/bubble.json turns
 * the mod's own behaviour back on. Other Relics items aren't touched.
 */
public final class ArtifactsOnPlayers {
	private ArtifactsOnPlayers() {
	}

	/** Should an artifact's effect skip this target? Only for targets that aren't the wearer. */
	public static boolean skip(Entity target) {
		return target instanceof Player && (BubbleServer.config == null || !BubbleServer.config.artifactsHitPlayers);
	}

	/**
	 * Who did the damage, as an artifact should see it: nobody when a player hit another player. Every handler this is
	 * used in leaves the attacker (or the victim) alone when there's no attacker, and keeps the wearer's protection.
	 */
	public static Entity attacker(DamageSource source, LivingEntity victim) {
		Entity attacker = source.getEntity();
		return attacker instanceof Player && attacker != victim && skip(victim) ? null : attacker;
	}

	/** The targets of an area effect, without the players. */
	public static <T extends Entity> Predicate<? super T> targets(Predicate<? super T> filter) {
		return e -> !skip(e) && filter.test(e);
	}

	/** Is this one of the Artifacts mod's items (and not some other relic)? */
	public static boolean isArtifact(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("artifacts");
	}
}
