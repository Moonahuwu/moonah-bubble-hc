package moonahmc.metacelestial.world;

import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.boss.Fight;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The arena dimension, metacelestial:the_drowned_heaven: a flat ocean four blocks deep over a glowing floor, under a
 * black hole. The dimension itself is data (data/metacelestial/dimension...); this is the code side: its heights, its
 * border, getting players in and out, and running the fight in it.
 */
public final class Arena {
	public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, Metacelestial.id("the_drowned_heaven"));
	/** The top block of water. */
	public static final int WATER_TOP = 62;
	/** How high in that block you stand (just over the water line, so you don't count as swimming). */
	public static final double STAND = 0.9;
	/** Where your feet are when you stand on the sea. */
	public static final double SURFACE = WATER_TOP + STAND;
	/** The top face of the sea bed. */
	public static final double FLOOR = 59;
	public static final double BORDER_SIZE = 50_000;
	/**
	 * Which way the sky's black hole is: south, 12 degrees up, which puts the lowest third of its dark middle under
	 * the horizon. Players arrive facing it and the boss comes out of it.
	 */
	public static final Vec3 HOLE_DIR = new Vec3(0, Math.sin(Math.toRadians(12)), Math.cos(Math.toRadians(12)));

	private Arena() {
	}

	public static boolean is(Level level) {
		return level != null && level.dimension() == KEY;
	}

	public static ServerLevel level(MinecraftServer server) {
		return server == null ? null : server.getLevel(KEY);
	}

	public static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((ServerStartedEvent e) -> {
			ServerLevel arena = level(e.getServer());
			if (arena == null) {
				Metacelestial.LOG.error("The arena dimension {} is missing from this world: the fight can't happen", KEY.location());
				return;
			}
			border(arena);
		});
		bus.addListener((ServerStoppedEvent e) -> Fight.serverStopped());
		bus.addListener((ServerTickEvent.Post e) -> {
			ServerLevel arena = level(e.getServer());
			if (arena != null) {
				Fight.tick(arena);
			}
		});
		// someone who logs in (or is brought) into an arena with no fight in it gets told where they are
		bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
			if (e.getEntity() instanceof ServerPlayer p && is(p.level())) {
				if (Fight.staleParticipant(p)) {
					leave(p); // the fight they were in ended while they were away
				} else if (!ArenaState.get(p.serverLevel()).active) {
					Net.to(p, Net.FightState.NONE);
				}
			}
		});
		bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
			if (e.getEntity() instanceof ServerPlayer p && e.getFrom() == KEY) {
				Net.to(p, Net.FightState.NONE);
				Fight.leftArena(p);
			}
		});
	}

	/** The arena's own border: 50,000 across, centred on 0 0 (every dimension otherwise copies the overworld's). */
	static void border(ServerLevel arena) {
		var b = arena.getWorldBorder();
		if (b.getCenterX() != 0 || b.getCenterZ() != 0) {
			b.setCenter(0, 0);
		}
		if (b.getSize() != BORDER_SIZE) {
			b.setSize(BORDER_SIZE);
		}
	}

	/** Into the arena through a singularity: the fight starts if there isn't one. */
	public static void enter(ServerPlayer p) {
		enter(p, true);
	}

	/** Into the arena. `fight` = start the fight if there isn't one (/metacelestial tp only looks around). */
	public static void enter(ServerPlayer p, boolean fight) {
		ServerLevel arena = level(p.getServer());
		if (arena == null) {
			return;
		}
		border(arena);
		Vec3 at = Fight.arrival(arena, p);
		if (p.isPassenger()) {
			p.stopRiding();
		}
		// facing the black hole (south), looking a little up
		p.teleportTo(arena, at.x, at.y, at.z, 0f, -20f);
		p.resetFallDistance();
		p.setDeltaMovement(Vec3.ZERO);
		if (fight) {
			Fight.arrived(arena, p);
		}
	}

	/** Out of the arena, to where this player respawns (their bed, or the world spawn). */
	public static void leave(ServerPlayer p) {
		if (p.isPassenger()) {
			p.stopRiding();
		}
		DimensionTransition t = p.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
		p.changeDimension(t);
		p.resetFallDistance();
	}
}
