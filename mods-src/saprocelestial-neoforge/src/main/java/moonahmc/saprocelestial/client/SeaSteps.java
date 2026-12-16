package moonahmc.saprocelestial.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.VertexConsumer;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.world.Arena;
import moonahmc.saprocelestial.world.WaterRules;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Footsteps on the arena's sea. Water has no step sound of its own, so walking on it was silent: here every player in
 * sight gets a soft glassy step (an amethyst step, pitched up, with a drop of water under it), and every third step
 * leaves a ripple on the surface. All of it is on the client; the server doesn't know.
 */
final class SeaSteps {
	/** How far a step is, in blocks, and how long a ripple lasts, in ticks. */
	private static final double STRIDE = 1.9, RIPPLE_TICKS = 22;
	private static final Vec3 X = new Vec3(1, 0, 0), Z = new Vec3(0, 0, 1);
	private static final double Y = Arena.WATER_TOP + 8 / 9.0 + 0.012;

	/** A walker: where they were last tick, how far they've gone since their last step, how many steps. */
	private static final class Walk {
		double x, z, gone;
		int steps, seen;
	}

	private record Ripple(double x, double z, int born) {
	}

	private static final Map<Integer, Walk> walks = new HashMap<>();
	private static final List<Ripple> ripples = new ArrayList<>();

	private SeaSteps() {
	}

	static void tick(Minecraft mc) {
		if (mc.level == null || !Arena.is(mc.level)) {
			walks.clear();
			ripples.clear();
			return;
		}
		int now = ClientFight.ticks;
		for (Player p : mc.level.players()) {
			Walk w = walks.get(p.getId());
			if (w == null) {
				w = new Walk();
				w.x = p.getX();
				w.z = p.getZ();
				walks.put(p.getId(), w);
			}
			double dx = p.getX() - w.x, dz = p.getZ() - w.z;
			double moved = Math.sqrt(dx * dx + dz * dz);
			w.x = p.getX();
			w.z = p.getZ();
			w.seen = now;
			if (p.isSpectator() || !WaterRules.onSurface(p) || moved > 3) {
				// in the air, under water, or teleported: the next step starts from here
				w.gone = STRIDE * 0.6;
				continue;
			}
			w.gone += moved;
			if (w.gone >= STRIDE) {
				w.gone = 0;
				w.steps++;
				float pitch = 1.45f + mc.level.random.nextFloat() * 0.35f;
				mc.level.playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.PLAYERS, 0.28f, pitch, false);
				mc.level.playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.PLAYERS, 0.22f, pitch * 0.8f, false);
				if (w.steps % 3 == 0 && ripples.size() < 96) {
					ripples.add(new Ripple(p.getX(), p.getZ(), now));
				}
			}
		}
		walks.values().removeIf(w -> now - w.seen > 40);
		for (Iterator<Ripple> it = ripples.iterator(); it.hasNext(); ) {
			if (now - it.next().born() > RIPPLE_TICKS) {
				it.remove();
			}
		}
	}

	/** The ripples: thin rings that widen and fade, into the additive buffer. */
	static void draw(VertexConsumer buf, double time) {
		for (Ripple r : ripples) {
			double age = (time - r.born()) / RIPPLE_TICKS;
			if (age < 0 || age >= 1) {
				continue;
			}
			double radius = 0.25 + 1.2 * (1 - (1 - age) * (1 - age)), alpha = 0.4 * (1 - age);
			int in = Draw.argb(Palette.BLUSH, 0), out = Draw.argb(Palette.mix(Palette.BLUSH, Palette.BONE, 0.5f), alpha);
			Vec3 c = new Vec3(r.x(), Y, r.z());
			Draw.annulus(buf, c, X, Z, radius * 0.82, radius, 20, in, out);
			Draw.annulus(buf, c, X, Z, radius, radius + 0.03, 20, out, out);
		}
	}
}
