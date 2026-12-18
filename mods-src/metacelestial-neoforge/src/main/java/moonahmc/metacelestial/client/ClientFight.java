package moonahmc.metacelestial.client;

import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What the client knows about the fight: the latest state from the server, and the warnings, beams and bursts that are
 * showing right now. The drawing code (WorldFx, DrownedSky, Hud) reads all of it from here.
 */
public final class ClientFight {
	public record Tele(Net.Telegraph t, int born) {
	}

	public record BeamFx(Net.Beam b, int born) {
	}

	public record BurstFx(Net.Burst b, int born, long seed) {
	}

	public static Net.FightState state = Net.FightState.NONE;
	/** Client ticks since the game started: the clock every animation here runs on. */
	public static int ticks;
	private static int stateAge;
	public static final List<Tele> telegraphs = new ArrayList<>();
	public static final List<BeamFx> beams = new ArrayList<>();
	public static final List<BurstFx> bursts = new ArrayList<>();

	public static String bannerKey;
	public static int bannerColor, bannerTicks, bannerTotal;

	/** The bar's shown value runs after the real one, so it slides. */
	public static float hpShown = 1, gateShown;
	/** 1 just after a phase change, fading: the floor and the rings flare. */
	public static float pulse;
	/** 1 at a flash of the sky's black hole, fading. */
	public static float skyFlash;
	public static int skyFlashColor = 0xFFFFFF;
	/** The sky's darkness and the Nova's glow, eased. */
	public static float skyDim, novaGlow;
	/** 1 while the fight turns a corner (the entrance, a new phase, the death), fading after: the clouds race backward. */
	public static float rush;
	/** How big the sky's black hole is: 1 as a rule, smaller as the last phase eats it, almost nothing once the boss is dead. */
	private static float holeSize = 1, holeSizeO = 1;
	private static boolean holeGone;
	/** The Orrery as the server last sent it, and the time before (the nodes glide between the two). Empty when it's not up. */
	public static Net.Orrery orrery = Net.Orrery.NONE, orreryBefore = Net.Orrery.NONE;
	private static int orreryAt;
	private static double bx, by, bz, pbx, pby, pbz;
	private static boolean bossKnown;
	private static long seeds = 1;

	private ClientFight() {
	}

	public static double time(float partial) {
		return ticks + partial;
	}

	public static boolean active() {
		return state.active();
	}

	/** The fight's bar is on the screen (there is a fight, and you are in its arena). */
	public static boolean barShowing() {
		Minecraft mc = Minecraft.getInstance();
		return state.active() && mc.level != null && Arena.is(mc.level);
	}

	/** Where the boss's feet are, smoothed (also when it's too far away to be sent as an entity). */
	public static Vec3 boss(float partial) {
		return new Vec3(Mth.lerp(partial, pbx, bx), Mth.lerp(partial, pby, by), Mth.lerp(partial, pbz, bz));
	}

	public static float holeSize(float partial) {
		return Mth.lerp(partial, holeSizeO, holeSize);
	}

	/** The middle of its body. */
	public static Vec3 bossCenter(float partial) {
		return boss(partial).add(0, 5.25 * 0.55, 0);
	}

	static int burstLife(byte kind) {
		return switch (kind) {
			case Net.FLASH -> 10;
			case Net.SHATTER -> 26;
			case Net.IMPLODE -> 20;
			case Net.NOVA -> 34;
			case Net.RIPPLE -> 26;
			case Net.PILLAR -> 26;
			default -> 30;
		};
	}

	static void handle(CustomPacketPayload payload) {
		Minecraft mc = Minecraft.getInstance();
		if (payload instanceof Net.FightState s) {
			if (s.active() && state.active() && s.phase() != state.phase()) {
				pulse = 1;
				rush = 1;
			}
			if (s.active()) {
				holeGone = s.has(Net.DYING);
			}
			if (s.active() && !bossKnown) {
				bx = pbx = s.x();
				by = pby = s.y();
				bz = pbz = s.z();
				bossKnown = true;
				hpShown = s.hp();
			}
			if (!s.active()) {
				bossKnown = false;
			}
			state = s;
			stateAge = 0;
		} else if (payload instanceof Net.Telegraph t) {
			if (telegraphs.size() < 400) {
				telegraphs.add(new Tele(t, ticks));
			}
		} else if (payload instanceof Net.Beam b) {
			if (beams.size() < 200) {
				beams.add(new BeamFx(b, ticks));
			}
		} else if (payload instanceof Net.Burst b) {
			if (b.kind() == Net.SKY_FLASH) {
				skyFlash = 1;
				skyFlashColor = b.color();
			} else if (bursts.size() < 300) {
				bursts.add(new BurstFx(b, ticks, seeds++ * 0x9E3779B97F4A7C15L));
			}
		} else if (payload instanceof Net.Orrery o) {
			boolean up = o.ring().length > 0;
			orreryBefore = up && orrery.ring().length == o.ring().length ? orrery : o;
			orrery = o;
			orreryAt = ticks;
		} else if (payload instanceof Net.Quality q) {
			ClientConfig.Quality[] all = ClientConfig.Quality.values();
			ClientConfig.set(all[Mth.clamp(q.tier(), 0, all.length - 1)]);
		} else if (payload instanceof Net.Push push) {
			LocalPlayer p = mc.player;
			if (p != null) {
				Vec3 v = p.getDeltaMovement();
				p.setDeltaMovement(v.x + push.x(), push.y() > 0 ? Math.max(v.y, push.y()) : v.y + push.y(), v.z + push.z());
			}
		} else if (payload instanceof Net.Banner b) {
			bannerKey = b.key();
			bannerColor = b.color();
			bannerTicks = bannerTotal = Math.max(20, b.ticks());
		} else if (payload instanceof Net.Settings s) {
			// what the server plays with: from now on that's what is drawn, whatever this computer's own file says
			moonahmc.metacelestial.Metacelestial.synced = moonahmc.metacelestial.MetaConfig.parse(s.json());
			moonahmc.metacelestial.Metacelestial.LOG.info("The server's settings for the Metacelestial Wither arrived ({} characters)", s.json().length());
		}
	}

	static void clear() {
		state = Net.FightState.NONE;
		telegraphs.clear();
		beams.clear();
		bursts.clear();
		bannerKey = null;
		bannerTicks = 0;
		bossKnown = false;
		pulse = skyFlash = skyDim = novaGlow = rush = 0;
		holeSize = holeSizeO = 1;
		holeGone = false;
		orrery = orreryBefore = Net.Orrery.NONE;
	}

	static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			ticks++;
			if (state.active() || !telegraphs.isEmpty() || !bursts.isEmpty() || !beams.isEmpty()) {
				clear();
			}
			return;
		}
		if (mc.isPaused()) {
			// The world stands still (the pause menu, or a singleplayer window that lost focus), so the clock does too.
			// If it ran on, every warning on the water would age out while the attack it warns of is still to come.
			return;
		}
		ticks++;
		if (ticks % 20 == 0) {
			ClientConfig.checkShaders();
		}
		// the server sends the state four times a second while you're in the arena; silence means there is no fight here
		if (state.active() && (++stateAge > 60 || !Arena.is(mc.level))) {
			state = Net.FightState.NONE;
			bossKnown = false;
		}
		pbx = bx;
		pby = by;
		pbz = bz;
		if (state.active()) {
			bx += (state.x() - bx) * 0.35;
			by += (state.y() - by) * 0.35;
			bz += (state.z() - bz) * 0.35;
			hpShown += (state.hp() - hpShown) * 0.2f;
			gateShown += (state.gateProgress() - gateShown) * 0.25f;
		}
		if (orrery.ring().length > 0 && (ticks - orreryAt > 20 || !Arena.is(mc.level))) {
			orrery = orreryBefore = Net.Orrery.NONE; // it comes every tick while it's up
		}
		boolean turning = state.active() && (state.has(Net.ENTERING) || state.has(Net.DYING));
		rush = turning ? 1 : Math.max(0, rush - 1 / 90f);
		// the hole: eaten in the last phase, all but gone at the death, and it stays that way until you leave
		if (!Arena.is(mc.level)) {
			holeGone = false;
		}
		float size = holeGone ? 0.1f : state.active() ? 1 - 0.5f * state.skyDim() : 1;
		holeSizeO = holeSize;
		holeSize += (size - holeSize) * (holeGone ? 0.035f : 0.05f);
		pulse = Math.max(0, pulse - 1 / 40f);
		skyFlash = Math.max(0, skyFlash - 1 / 30f);
		skyDim += ((state.active() ? state.skyDim() : 0) - skyDim) * 0.05f;
		novaGlow += ((state.active() && state.nova() > 0 ? 1 : 0) - novaGlow) * 0.08f;
		if (bannerTicks > 0) {
			bannerTicks--;
		}
		telegraphs.removeIf(t -> ticks - t.born > t.t.ticks() + 8);
		beams.removeIf(b -> ticks - b.born > b.b.ticks() + 4);
		bursts.removeIf(b -> ticks - b.born > burstLife(b.b.kind()));
		pull(mc.player);
	}

	/** Gravity wells tug you toward their middle: gently, so a sprint or a wing beat gets you out. */
	private static void pull(LocalPlayer p) {
		if (p.isSpectator() || p.getAbilities().flying || p.getY() > Arena.SURFACE + 8) {
			return;
		}
		double ax = 0, az = 0;
		for (Tele tele : telegraphs) {
			Net.Telegraph t = tele.t;
			if (t.shape() != Net.VORTEX || ticks - tele.born >= t.ticks()) {
				continue;
			}
			double dx = t.x() - p.getX(), dz = t.z() - p.getZ();
			double d = Math.sqrt(dx * dx + dz * dz);
			if (d > t.a() || d < 0.3) {
				continue;
			}
			double k = (0.012 + 0.04 * (1 - d / t.a())) / d;
			ax += dx * k;
			az += dz * k;
		}
		double len = Math.sqrt(ax * ax + az * az);
		if (len > 1e-5) {
			double cap = Math.min(1, 0.055 / len);
			p.setDeltaMovement(p.getDeltaMovement().add(ax * cap, 0, az * cap));
		}
	}
}
