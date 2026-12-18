package moonahmc.metacelestial.world;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * How the fight is summoned.
 * <ol>
 * <li><b>The egg:</b> right-click a placed dragon egg holding a Nether Star. The star is used up (not in creative) and
 * the egg becomes a Metacelestial Dragon Egg, with a flash and a chime. This runs before the dragon egg's own
 * right-click, so it doesn't teleport away.</li>
 * <li><b>The ritual:</b> summon a Wither within 5 blocks of that egg. While the new Wither is still charging up (its
 * invulnerable start), the egg lifts off, dives into its middle head, a force field closes round it, it rises and
 * collapses into a singularity. The vanilla Wither never fights: no boss bar, no explosion, no drops.</li>
 * </ol>
 */
public final class Ritual {
	/** How far from the Wither the egg can be (ritualEggReach). */
	private static int reach() {
		return moonahmc.metacelestial.Metacelestial.config.ritualEggReach;
	}

	private static final List<WitherBoss> watching = new ArrayList<>();

	private Ritual() {
	}

	public static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> {
			Player p = e.getEntity();
			if (!e.getItemStack().is(Items.NETHER_STAR) || !e.getLevel().getBlockState(e.getPos()).is(Blocks.DRAGON_EGG) || p.isSpectator()) {
				return;
			}
			e.setCanceled(true);
			e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
			if (e.getLevel() instanceof ServerLevel level) {
				turn(level, e.getPos(), p);
				if (!p.getAbilities().instabuild) {
					e.getItemStack().shrink(1);
				}
			}
		});
		bus.addListener((EntityJoinLevelEvent e) -> {
			if (!e.getLevel().isClientSide && e.getEntity() instanceof WitherBoss w && w.getInvulnerableTicks() > 0 && !watching.contains(w)) {
				watching.add(w);
			}
		});
		bus.addListener((ServerStoppedEvent e) -> watching.clear());
		bus.addListener((ServerTickEvent.Post e) -> {
			if (watching.isEmpty() || e.getServer().getTickCount() % 10 != 0) {
				return;
			}
			if (!moonahmc.metacelestial.Metacelestial.config.ritualEnabled) {
				watching.clear(); // switched off: a Wither by the egg is only a Wither
				return;
			}
			for (Iterator<WitherBoss> it = watching.iterator(); it.hasNext(); ) {
				WitherBoss w = it.next();
				if (w.isRemoved() || !w.isAlive() || w.getInvulnerableTicks() <= 0) {
					it.remove();
					continue;
				}
				BlockPos egg = findEgg(w);
				if (egg != null && w.level() instanceof ServerLevel level) {
					it.remove();
					EggRitualEntity.begin(level, egg, w);
				}
			}
		});
	}

	/** The dragon egg at `pos` becomes the Metacelestial Dragon Egg. */
	static void turn(ServerLevel level, BlockPos pos, Player by) {
		level.setBlock(pos, Content.EGG.get().defaultBlockState(), 3);
		if (level.getBlockEntity(pos) instanceof MetaEggBlockEntity egg) {
			egg.turnedNow();
		}
		Vec3 c = Vec3.atCenterOf(pos);
		level.sendParticles(ParticleTypes.FLASH, c.x, c.y, c.z, 1, 0, 0, 0, 0);
		level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 30, 0.3, 0.4, 0.3, 0.08);
		level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2.0f, 0.8f);
		level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8f, 1.6f);
		Net.near(level, c, 48, new Net.Burst(Net.FLASH, c.x, c.y, c.z, 3f, Palette.BONE));
	}

	private static BlockPos findEgg(WitherBoss w) {
		BlockPos c = w.blockPosition().above();
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		int reach = reach();
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-reach, -reach, -reach), c.offset(reach, reach, reach))) {
			if (w.level().getBlockState(p).is(Content.EGG.get())) {
				double d = p.distSqr(c);
				if (d <= reach * reach + 0.5 && d < bestD) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}
}
