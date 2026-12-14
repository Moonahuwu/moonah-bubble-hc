package moonahmc.bubble;

import dev.leo.sableplayerragdoll.mob.api.MobRagdollStartEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Sable Ragdolls turns mobs into physics ragdolls when they're hit hard, blown up or fall (with Ragdoll Reactions).
 * Swarmlings (the swarm zombie's minis) come in dozens, so they never do: that many ragdolls at once lags the server.
 * Only loaded when Sable Ragdolls is installed.
 */
final class MobRagdollFilter {
	private static boolean told;

	private MobRagdollFilter() {
	}

	static void init() {
		NeoForge.EVENT_BUS.addListener((MobRagdollStartEvent e) -> {
			if (e.entity() instanceof Swarmling) {
				e.setCanceled(true);
				if (!told) {
					told = true;
					Bubble.LOG.info("Ragdolls: stopped a swarmling ragdoll (they never ragdoll, too many at once)");
				}
			}
		});
	}
}
