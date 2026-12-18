package moonahmc.metacelestial.boss;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Palette;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Fallen Stars: dying in the fight isn't the end straight away (config: reviveEnabled).
 * <p>
 * A hit that would kill you in the arena, while the fight is on, turns you into a Fallen Star instead: you float where
 * you fell as a spectator, and a mint star marks the spot for 20 seconds. A teammate who touches the star, on foot or
 * flying through it, brings you back with 40% health and 2 seconds in which nothing hurts you. If nobody does, you die
 * the ordinary way (and whatever the server does about deaths happens then); you can come back in through the portal
 * while the fight is still going.
 * <p>
 * Each player can be brought back once per phase. Fighting alone you get one for the whole fight, and it happens by
 * itself after 5 seconds. A Fallen Star still counts as a player for the boss's health.
 */
public final class FallenStars {
	/** The wheel's Grace: stars last twice as long while it's on. */
	public static boolean grace;

	private static final class Star {
		UUID player;
		FallenStarEntity entity;
		GameType mode;
		int left;
		/** How much of a tick of its clock has gone by (Grace makes the clock slow). */
		double spent;
		boolean self;
		ServerLevel level;
	}

	private static final Map<UUID, Star> STARS = new HashMap<>();
	/** How many times each player has been brought back this phase, and has got up alone this fight. */
	private static final Map<UUID, Integer> USED_THIS_PHASE = new HashMap<>();
	private static final Map<UUID, Integer> USED_SELF = new HashMap<>();
	/** Nothing hurts these players until this server tick. */
	private static final Map<UUID, Integer> SHIELD = new HashMap<>();

	private FallenStars() {
	}

	public static void init() {
		var bus = NeoForge.EVENT_BUS;
		// last, so the damage is what every other mod left of it
		bus.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre e) -> {
			if (!(e.getEntity() instanceof ServerPlayer p) || !Arena.is(p.level()) || !Metacelestial.config.reviveEnabled) {
				return;
			}
			Fight f = Fight.get();
			if (f == null || f.dying > 0 || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY) || p.isCreative() || p.isSpectator()) {
				return;
			}
			if (e.getNewDamage() < p.getHealth() + p.getAbsorptionAmount()) {
				return;
			}
			if (fall(f, p)) {
				e.setNewDamage(0);
			}
		});
		bus.addListener(EventPriority.HIGHEST, (LivingIncomingDamageEvent e) -> {
			if (e.getEntity() instanceof ServerPlayer p && !SHIELD.isEmpty()) {
				Integer until = SHIELD.get(p.getUUID());
				if (until != null && p.getServer().getTickCount() < until && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
					e.setCanceled(true);
				}
			}
		});
		bus.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
		bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
			// a star who leaves the game comes back to it alive, where they fell
			if (e.getEntity() instanceof ServerPlayer p) {
				Star s = STARS.remove(p.getUUID());
				if (s != null) {
					p.setGameMode(s.mode);
					p.setHealth(Math.max(1f, p.getMaxHealth() * (float) (Metacelestial.config.reviveHealthPct / 100)));
					if (s.entity != null) {
						s.entity.discard();
					}
				}
			}
		});
		bus.addListener((ServerStoppedEvent e) -> {
			STARS.clear();
			USED_THIS_PHASE.clear();
			USED_SELF.clear();
			SHIELD.clear();
			grace = false;
		});
	}

	static boolean owns(FallenStarEntity entity) {
		for (Star s : STARS.values()) {
			if (s.entity == entity) {
				return true;
			}
		}
		return false;
	}

	public static boolean isFallen(ServerPlayer p) {
		return STARS.containsKey(p.getUUID());
	}

	/** How many players are Fallen Stars in that world. */
	static int count(ServerLevel level) {
		int n = 0;
		for (Star s : STARS.values()) {
			if (s.level == level) {
				n++;
			}
		}
		return n;
	}

	static void newPhase() {
		USED_THIS_PHASE.clear();
	}

	private static boolean fall(Fight f, ServerPlayer p) {
		UUID id = p.getUUID();
		if (STARS.containsKey(id)) {
			return true;
		}
		boolean alone = f.live().size() <= 1;
		if (alone ? USED_SELF.getOrDefault(id, 0) >= Metacelestial.config.revivesSolo
				: USED_THIS_PHASE.getOrDefault(id, 0) >= Metacelestial.config.revivesPerPhase) {
			return false; // already brought back (as often as the settings allow): this one is real
		}
		ServerLevel level = p.serverLevel();
		Star s = new Star();
		s.player = id;
		s.level = level;
		s.mode = p.gameMode.getGameModeForPlayer();
		s.self = alone;
		s.left = alone ? moonahmc.metacelestial.MetaConfig.ticks(Metacelestial.config.reviveSoloSeconds) : Metacelestial.config.reviveWindowSeconds * 20;
		FallenStarEntity star = new FallenStarEntity(Content.FALLEN_STAR.get(), level);
		star.setPos(p.getX(), Math.max(p.getY(), Arena.FLOOR + 0.5) + 0.2, p.getZ());
		star.set(id, p.getGameProfile().getName(), s.left, alone);
		level.addFreshEntity(star);
		s.entity = star;
		STARS.put(id, s);
		p.setHealth(1f);
		p.clearFire();
		p.setGameMode(GameType.SPECTATOR);
		Vec3 at = star.position();
		Net.burst(level, Net.RIPPLE, at, 6, Palette.MINT);
		level.playSound(null, star.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 2f, 0.5f);
		for (ServerPlayer other : level.players()) {
			other.sendSystemMessage(Component.translatable(alone ? "metacelestial.chat.fallen_self" : "metacelestial.chat.fallen", p.getDisplayName()));
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (!SHIELD.isEmpty() && now % 20 == 0) {
			SHIELD.values().removeIf(until -> now >= until);
		}
		if (STARS.isEmpty()) {
			return;
		}
		Fight f = Fight.get();
		// someone about to get up by themselves can still reach the others
		boolean hope = false;
		for (Star s : STARS.values()) {
			hope |= s.self;
		}
		for (Star s : new ArrayList<>(STARS.values())) {
			ServerPlayer p = server.getPlayerList().getPlayer(s.player);
			if (p == null) {
				continue; // the logout handler deals with it
			}
			if (p.level() != s.level || s.entity == null || s.entity.isRemoved()) {
				revive(s, p, false);
				continue;
			}
			// the fallen stays by their star
			if (p.distanceToSqr(s.entity) > 12 * 12) {
				p.teleportTo(s.entity.getX(), s.entity.getY(), s.entity.getZ());
			}
			if (s.self) {
				if (--s.left <= 0) {
					USED_SELF.merge(s.player, 1, Integer::sum);
					revive(s, p, true);
				} else {
					s.entity.left(s.left);
				}
				continue;
			}
			List<ServerPlayer> live = f == null ? List.of() : f.live();
			boolean touched = false;
			for (ServerPlayer mate : live) {
				if (mate != p && mate.getBoundingBox().inflate(Metacelestial.config.reviveTouchRange).intersects(s.entity.getBoundingBox())) {
					touched = true;
					break;
				}
			}
			if (touched) {
				USED_THIS_PHASE.merge(s.player, 1, Integer::sum);
				revive(s, p, true);
				continue;
			}
			// the wheel's Grace: the star's clock runs slow (half as fast, by default)
			s.spent += grace ? 1 / Metacelestial.config.reviveGraceMult : 1;
			while (s.spent >= 1) {
				s.spent--;
				s.left--;
			}
			// nobody left standing to touch it
			if (s.left <= 0 || (live.isEmpty() && !hope)) {
				die(s, p);
			} else {
				s.entity.left(s.left);
			}
		}
	}

	private static void restore(Star s, ServerPlayer p) {
		STARS.remove(s.player);
		Vec3 at = s.entity != null ? s.entity.position() : p.position();
		if (s.entity != null) {
			s.entity.discard();
		}
		p.setGameMode(s.mode);
		if (p.level() == s.level) {
			p.teleportTo(at.x, at.y, at.z);
		}
		p.resetFallDistance();
	}

	private static void revive(Star s, ServerPlayer p, boolean fanfare) {
		restore(s, p);
		Collapse.clear(p); // you get up with your whole maximum health
		p.setHealth(Math.max(1f, p.getMaxHealth() * (float) (Metacelestial.config.reviveHealthPct / 100)));
		SHIELD.put(s.player, p.getServer().getTickCount() + (int) Math.round(Metacelestial.config.reviveShieldSeconds * 20));
		if (fanfare) {
			ServerLevel level = p.serverLevel();
			Net.burst(level, Net.FLASH, p.position().add(0, 1, 0), 4, Palette.MINT);
			level.playSound(null, p.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 2f, 1.4f);
			level.playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2f, 1.6f);
		}
	}

	/** Nobody came: the ordinary death they were owed. */
	private static void die(Star s, ServerPlayer p) {
		restore(s, p);
		p.hurt(p.damageSources().genericKill(), Float.MAX_VALUE);
	}

	/** The fight ended: the fallen get up if it was won, and die if it was lost. */
	static void fightOver(ServerLevel level, boolean won) {
		for (Star s : new ArrayList<>(STARS.values())) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.player);
			if (p == null) {
				continue;
			}
			if (won) {
				revive(s, p, true);
			} else {
				die(s, p);
			}
		}
		USED_THIS_PHASE.clear();
		USED_SELF.clear();
		grace = false;
	}
}
