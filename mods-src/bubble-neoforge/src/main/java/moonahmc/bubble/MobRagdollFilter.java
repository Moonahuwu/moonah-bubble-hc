package moonahmc.bubble;

import dev.leo.sableplayerragdoll.api.RagdollAPI;
import dev.leo.sableplayerragdoll.mob.MobRagdollAssemblyData;
import dev.leo.sableplayerragdoll.mob.api.MobRagdollStartEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Sable Ragdolls turns mobs into physics ragdolls when they're hit hard, blown up or fall (with Ragdoll Reactions), and
 * leaves dead ones lying around for a while. Every ragdoll is physics the server works out each tick, so:
 * <ul>
 * <li>swarmlings (the swarm zombie's minis) come in dozens, so they never ragdoll;</li>
 * <li>the whole server keeps at most BubbleConfig.maxRagdolls mob ragdolls (15) across every dimension. Over that, the
 * oldest goes first: a dead mob's ragdoll is removed (with a puff of smoke), a live mob gets back up. Players' ragdolls
 * (going down, bodies) are never counted or touched.</li>
 * </ul>
 * Only loaded when Sable Ragdolls is installed.
 */
final class MobRagdollFilter {
	private static boolean told;
	/** A mob just started to ragdoll: count them next tick (the new one exists by then). */
	private static boolean check;

	private record Found(ServerLevel level, MobRagdollAssemblyData.Entry entry) {
	}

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
				return;
			}
			check = true;
		});
		NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
			if (check || e.getServer().getTickCount() % 20 == 0) {
				check = false;
				limit(e.getServer());
			}
		});
	}

	/** Over the limit: the oldest mob ragdolls go (dead ones removed, live ones get up). Returns how many went. */
	static int limit(MinecraftServer server) {
		int max = BubbleServer.config == null ? 15 : BubbleServer.config.maxRagdolls;
		if (max <= 0) {
			return 0;
		}
		List<Found> all = new ArrayList<>();
		for (ServerLevel level : server.getAllLevels()) {
			for (MobRagdollAssemblyData.Entry entry : MobRagdollAssemblyData.loaded(level).values()) {
				all.add(new Found(level, entry));
			}
		}
		if (all.size() <= max) {
			return 0;
		}
		all.sort(Comparator.comparingLong(f -> f.entry().spawnedAtTick()));
		int over = all.size() - max;
		for (int i = 0; i < over; i++) {
			Found f = all.get(i);
			MobRagdollAssemblyData.Entry entry = f.entry();
			Entity source = entry.mobless() || entry.sourceId() == null ? null : f.level().getEntity(entry.sourceId());
			if (source instanceof LivingEntity mob && mob.isAlive()) {
				RagdollAPI.releaseMob(mob); // it gets back up
			} else {
				RagdollAPI.removeMobRagdoll(f.level(), entry.sessionId(), true);
			}
		}
		Bubble.LOG.debug("Ragdolls: {} mob ragdolls, over the limit of {}: the {} oldest went", all.size(), max, over);
		return over;
	}
}
