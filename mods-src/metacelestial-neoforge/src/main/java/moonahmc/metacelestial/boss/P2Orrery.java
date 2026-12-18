package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 2, "The Orrery" (a puzzle; the boss is shielded at 85% until it's solved).
 * <p>
 * Four rings open round the boss as one upright clock face: its plane runs east-west, so you read it from the north,
 * where you came in, with the sky's black hole behind it. Every ring carries a node (a second one on some rings when
 * there are more players) and has as many empty sockets.
 * <p>
 * <b>You move a node by looking at it.</b> Point at a node and it's yours: it slides round its ring after your
 * crosshair. Nothing is clicked and nothing is shot. The last player to point at a node has it, so anyone can take one
 * from anyone: to get it back you have to look away and come back.
 * <p>
 * A node at a socket sits in it (mint), but nothing locks: drag it out again whenever you like, or by accident. The
 * puzzle is done at the moment every node sits in a socket at once. Then the shield shatters and the boss is staggered
 * for 10 seconds, taking half again as much damage.
 * <p>
 * Meanwhile skulls keep coming (slower) and moths harass. Take too long (mechanicPatienceSeconds) and the boss answers
 * with a Metastellar Collapse (see Attacks.stellarCollapse), again and again until it's solved.
 */
final class P2Orrery extends Phase {
	// The clock's numbers are the "phase2" settings: its four rings (ringRadii), how far over the sea its middle is
	// (height), how near a node your crosshair takes it and loses it (grabDistance, keepDistance), how near a socket a
	// node sits in it (seatDistance) and stays in it while you point there (snapDistance: the click you feel when it's
	// home), and how long all of them have to sit (holdSeconds: a beat, so a node flying through a socket doesn't count).

	/** The radius of ring `ring` (0 to 3). */
	private static double radius(int ring) {
		return cfg().phase2.ringRadii[ring];
	}

	private int count;
	private int[] ring, slotRing, seat;
	private double[] angle, slotAngle;
	private ServerPlayer[] holder;
	/** The node each player is pointing at right now (or was, until they look away). */
	private final Map<UUID, Integer> over = new HashMap<>();
	private boolean solved;
	private int allSeated, patience;
	private Vec3 center;

	P2Orrery(Fight f) {
		super(f);
	}

	/** Where on ring `ring` clock angle `a` is (0 = up, growing clockwise as seen from the north), from the middle. */
	static Vec3 at(int ring, double a) {
		return new Vec3(-Math.sin(a) * radius(ring), Math.cos(a) * radius(ring), 0);
	}

	/** The shortest way round from angle `a` to angle `b`, -pi..pi. */
	static double turn(double a, double b) {
		double d = (b - a) % (Math.PI * 2);
		if (d > Math.PI) {
			d -= Math.PI * 2;
		} else if (d < -Math.PI) {
			d += Math.PI * 2;
		}
		return d;
	}

	@Override
	double floor() {
		return (solved ? cfg().phase2StaggerFloorPct : cfg().phase2HealthPct) / 100;
	}

	@Override
	boolean shielded() {
		return !solved;
	}

	@Override
	void start() {
		center = new Vec3(f.anchor.x, Arena.SURFACE + cfg().phase2.height, f.anchor.z);
		// by default one node a ring, and for every extra player one more (outer rings first: they have the room), up to
		// two a ring (phase2.nodes)
		count = Math.max(1, Math.min(8, cfg().phase2.nodes.of(f.n)));
		ring = new int[count];
		slotRing = new int[count];
		seat = new int[count];
		angle = new double[count];
		slotAngle = new double[count];
		holder = new ServerPlayer[count];
		for (int i = 0; i < count; i++) {
			ring[i] = slotRing[i] = i < 4 ? i : 7 - i;
			seat[i] = -1;
		}
		for (int i = 0; i < count; i++) {
			// sockets on one ring are well apart
			for (int tries = 0; tries < 40; tries++) {
				slotAngle[i] = f.random.nextDouble() * Math.PI * 2;
				if (clear(slotAngle[i], ring[i], slotAngle, slotRing, i, 1.4)) {
					break;
				}
			}
		}
		for (int i = 0; i < count; i++) {
			// a node starts away from every socket of its ring, and from the ring's other node
			for (int tries = 0; tries < 60; tries++) {
				angle[i] = f.random.nextDouble() * Math.PI * 2;
				if (clear(angle[i], ring[i], slotAngle, slotRing, count, 0.9) && clear(angle[i], ring[i], angle, ring, i, 0.9)) {
					break;
				}
			}
		}
		patience = Metacelestial.config.mechanicPatienceSeconds * 20;
		f.placeGeysers(false);
		moths(cfg().moths.count.of(f.n));
		attackIn = ticks(cfg().phase2.attacks.firstSeconds);
		Net.banner(f.level, "metacelestial.banner.orrery", Palette.GOLD, 200);
	}

	/** Is angle `a` on ring `r` at least `gap` radians from the first `n` of these? */
	private static boolean clear(double a, int r, double[] angles, int[] rings, int n, double gap) {
		for (int i = 0; i < n; i++) {
			if (rings[i] == r && Math.abs(turn(a, angles[i])) < gap) {
				return false;
			}
		}
		return true;
	}

	private void moths(int count) {
		for (int i = 0; i < count; i++) {
			MetaMoth m = new MetaMoth(Content.MOTH.get(), f.level);
			Fight.attribute(m, net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, cfg().moths.health);
			Fight.attribute(m, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE, cfg().moths.damage);
			m.setHealth(m.getMaxHealth());
			m.xp(cfg().moths.xp);
			Vec3 c = f.boss.center();
			m.setPos(c.x + (f.random.nextDouble() - 0.5) * 8, c.y - 4 + f.random.nextDouble() * 4, c.z + (f.random.nextDouble() - 0.5) * 8);
			f.level.addFreshEntity(m);
		}
	}

	/** The middle of the clock: the boss's own middle. */
	private Vec3 middle() {
		return f.boss.center();
	}

	@Override
	Vec3 hover() {
		// the boss's middle is the middle of the clock
		return new Vec3(center.x, center.y - (f.boss.center().y - f.boss.getY()), center.z);
	}

	@Override
	double hoverSpeed() {
		return 0.5;
	}

	@Override
	void tick() {
		if (solved) {
			if (!f.staggered()) {
				f.advance();
			}
			return;
		}
		List<ServerPlayer> live = f.live();
		Vec3 c = middle();
		int[] who = new int[live.size()];
		float[] px = new float[live.size()], py = new float[live.size()];
		int cursors = 0;
		over.keySet().removeIf(id -> live.stream().noneMatch(p -> p.getUUID().equals(id)));
		for (int i = 0; i < count; i++) {
			if (holder[i] != null && !live.contains(holder[i])) {
				holder[i] = null;
			}
		}
		for (ServerPlayer p : live) {
			double[] aim = aim(p, c);
			Integer on = over.get(p.getUUID());
			if (aim == null) {
				// looking away from the clock: whatever they held is let go
				if (on != null) {
					release(on, p);
					over.remove(p.getUUID());
				}
				continue;
			}
			who[cursors] = p.getId();
			px[cursors] = (float) aim[0];
			py[cursors++] = (float) aim[1];
			// the node they're pointing nearest to, if any is near enough to take
			int best = -1;
			double bestD = cfg().phase2.grabDistance;
			for (int i = 0; i < count; i++) {
				double d = distance(i, aim);
				if (d < bestD) {
					bestD = d;
					best = i;
				}
			}
			if (on != null) {
				// Let go when the crosshair is well away from it, or is now nearer a node on another ring: rings are
				// closer together than a node's hold reaches, and without this you couldn't get from one to the next.
				// (Not for a node on the same ring: you drag yours straight past it.)
				double held = distance(on, aim);
				if (held > cfg().phase2.keepDistance || (best >= 0 && best != on && ring[best] != ring[on] && bestD < held)) {
					release(on, p);
					over.remove(p.getUUID());
					on = null;
				}
			}
			if (on == null) {
				if (best >= 0) {
					// pointing at a node takes it, from whoever had it
					over.put(p.getUUID(), best);
					if (holder[best] != null && holder[best] != p) {
						f.level.playSound(null, p.blockPosition(), SoundEvents.CHAIN_HIT, net.minecraft.sounds.SoundSource.HOSTILE, 0.8f, 1.5f);
					}
					holder[best] = p;
					Net.to(p, new Net.Burst(Net.RIPPLE, c.x + at(ring[best], angle[best]).x, c.y + at(ring[best], angle[best]).y, c.z, 2.5f, Palette.GOLD));
					p.playNotifySound(SoundEvents.CHAIN_PLACE, net.minecraft.sounds.SoundSource.HOSTILE, 0.7f, 1.3f);
				}
			} else if (holder[on] == p) {
				drag(on, aim);
			}
		}
		seats();
		boolean all = true;
		for (int i = 0; i < count; i++) {
			if (seat[i] < 0) {
				all = false;
			} else if (holder[i] == null) {
				// let go at a socket: it settles into it
				angle[i] += turn(angle[i], slotAngle[seat[i]]) * 0.35;
			}
		}
		allSeated = all ? allSeated + 1 : 0;
		send(c, who, px, py, cursors);
		if (allSeated >= ticks(cfg().phase2.holdSeconds)) {
			solved();
			return;
		}
		if (--patience <= 0) {
			patience = Metacelestial.config.mechanicPatienceSeconds * 20;
			Attacks.stellarCollapse(f, Metacelestial.config.collapsePunishSeconds);
		}
		int refill = ticks(cfg().moths.refillSeconds), want = cfg().moths.count.of(f.n);
		if (f.phaseTicks % refill == refill - 1) {
			int have = f.level.getEntities(Content.MOTH.get(), e -> e.isAlive()).size();
			if (have < want) {
				moths(want - have);
			}
		}
		// by default: a small, slow volley (phase2.attacks in the config)
		rotate(cfg().phase2.attacks, f.n);
	}

	/**
	 * Where this player is pointing on the clock's face: east and up from the middle, in blocks. Null when they look
	 * away from it (or along it).
	 */
	private static double[] aim(ServerPlayer p, Vec3 c) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		if (Math.abs(look.z) < 1e-3) {
			return null;
		}
		double t = (c.z - eye.z) / look.z;
		if (t <= 0 || t > 400) {
			return null;
		}
		double x = eye.x + look.x * t - c.x, y = eye.y + look.y * t - c.y;
		double most = radius(3) * 2.5; // well outside the outer ring: that's looking somewhere else
		return x * x + y * y > most * most ? null : new double[] {x, y};
	}

	private double distance(int node, double[] aim) {
		Vec3 at = at(ring[node], angle[node]);
		return Math.hypot(aim[0] - at.x, aim[1] - at.y);
	}

	private void release(int node, ServerPlayer p) {
		if (holder[node] == p) {
			holder[node] = null;
		}
	}

	/** The node goes round its ring after the crosshair, no faster than phase2NodeSpeed. */
	private void drag(int node, double[] aim) {
		double r = radius(ring[node]);
		double want = Math.atan2(-aim[0], aim[1]);
		// the click: while you point near a free socket the node stays in it
		for (int s = 0; s < count; s++) {
			if (slotRing[s] == ring[node] && Math.abs(turn(want, slotAngle[s])) * r < cfg().phase2.snapDistance && free(s, node)) {
				want = slotAngle[s];
				break;
			}
		}
		double step = Metacelestial.config.phase2NodeSpeed / 20.0 / r;
		double d = turn(angle[node], want);
		angle[node] += Math.max(-step, Math.min(step, d));
	}

	private boolean free(int slot, int forNode) {
		for (int i = 0; i < count; i++) {
			if (i != forNode && seat[i] == slot) {
				return false;
			}
		}
		return true;
	}

	/** Which node sits in which socket. A node keeps the socket it had; the rest take what's free. */
	private void seats() {
		int[] was = seat.clone();
		for (int i = 0; i < count; i++) {
			seat[i] = was[i] >= 0 && near(i, was[i]) ? was[i] : -1;
		}
		for (int i = 0; i < count; i++) {
			if (seat[i] >= 0) {
				continue;
			}
			for (int s = 0; s < count; s++) {
				if (slotRing[s] == ring[i] && near(i, s) && free(s, i)) {
					seat[i] = s;
					Vec3 at = middle().add(at(ring[i], slotAngle[s]));
					Net.burst(f.level, Net.RIPPLE, at, 3, Palette.MINT);
					f.level.playSound(null, f.boss.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.sounds.SoundSource.HOSTILE, 5f,
							0.8f + ring[i] * 0.2f);
					break;
				}
			}
		}
	}

	private boolean near(int node, int slot) {
		return Math.abs(turn(angle[node], slotAngle[slot])) * radius(ring[node]) <= cfg().phase2.seatDistance;
	}

	private void send(Vec3 c, int[] who, float[] px, float[] py, int cursors) {
		byte[] r = new byte[count], sr = new byte[count];
		float[] a = new float[count], sa = new float[count];
		int[] h = new int[count];
		boolean[] sat = new boolean[count];
		for (int i = 0; i < count; i++) {
			r[i] = (byte) ring[i];
			a[i] = (float) angle[i];
			h[i] = holder[i] == null ? 0 : holder[i].getId();
			sat[i] = seat[i] >= 0;
			sr[i] = (byte) slotRing[i];
			sa[i] = (float) slotAngle[i];
		}
		Net.toLevel(f.level, new Net.Orrery(c.x, c.y, c.z, r, a, h, sat, sr, sa, java.util.Arrays.copyOf(who, cursors), java.util.Arrays.copyOf(px, cursors),
				java.util.Arrays.copyOf(py, cursors)));
	}

	private void solved() {
		solved = true;
		Net.toLevel(f.level, Net.Orrery.NONE);
		Net.burst(f.level, Net.SHATTER, middle(), 24, Palette.ROYAL_ROT);
		f.sound(SoundEvents.GLASS_BREAK, 0.5f);
		f.sound(SoundEvents.BEACON_POWER_SELECT, 1.6f);
		Net.banner(f.level, "metacelestial.banner.staggered", Palette.MINT, 100);
		f.stagger(ticks(cfg().phase2.solvedStaggerSeconds), cfg().phase2.solvedDamageMult);
		f.sync();
	}

	@Override
	void floorReached() {
		// phase 3 starts when the stagger is over, not before
	}

	@Override
	void solve() {
		if (!solved) {
			solved();
		}
	}

	@Override
	void end() {
		Net.toLevel(f.level, Net.Orrery.NONE);
		f.level.getEntities(Content.MOTH.get(), e -> true).forEach(Entity::discard);
	}

	@Override
	byte gate() {
		return solved ? Net.GATE_NONE : Net.GATE_ORRERY;
	}

	@Override
	float gateProgress() {
		if (count == 0) {
			return 0;
		}
		int done = 0;
		for (int s : seat) {
			if (s >= 0) {
				done++;
			}
		}
		return done / (float) count;
	}

	@Override
	float patience() {
		return solved ? -1 : Math.max(0f, patience / (float) (Metacelestial.config.mechanicPatienceSeconds * 20));
	}

	@Override
	boolean novaAllowed() {
		return false;
	}
}
