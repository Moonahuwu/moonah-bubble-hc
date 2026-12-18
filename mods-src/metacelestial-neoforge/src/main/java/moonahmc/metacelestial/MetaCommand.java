package moonahmc.metacelestial;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import moonahmc.metacelestial.boss.Fight;
import moonahmc.metacelestial.boss.FightDebug;
import moonahmc.metacelestial.world.Arena;
import moonahmc.metacelestial.world.ArenaState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * /metacelestial: commands for testing and tuning the fight (operators only).
 * <pre>
 * spawn                  the boss appears where you stand (in the arena)
 * phase 1-7              jump to a phase
 * nova                   force the Nova
 * gate solve             complete the current phase's mechanic
 * wheel OUTCOME          force a phase 6 outcome
 * boneparticles COUNT    give Nucleophilic Bone Particles
 * veil on|off            the Horizon Veil (phase 7)
 * stars                  a pack of Dying Stars, now
 * punish                 the Metastellar Collapse attack, now
 * collapse SECONDS       give yourself the Metastellar Collapse debuff
 * freeze                 the boss stops where it is and does nothing; again to go on
 * hp 0-100               set the boss's health in percent (it stops at the phase's floor, as damage does)
 * tp                     go to the arena (without starting anything); from the arena, go home
 * reset                  end the fight and forget it
 * quality low|med|high   your own client's render tier
 * status                 what the fight is doing
 * reload                 read config/metacelestial.json again (a fight that's going uses the new numbers from then on)
 * config get NAME        what a setting is now ("bossBaseHealth", "phase6.chances.bust"; a block's name shows the block)
 * config set NAME VALUE  change one setting and write the file: a number, true or false, or a list in square brackets
 * </pre>
 */
public final class MetaCommand {
	private static final List<String> OUTCOMES = List.of("jackpot", "bust", "grace", "rot_tide", "low_heaven", "mirror");

	private MetaCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("metacelestial").requires(s -> s.hasPermission(2))
				.then(Commands.literal("spawn").executes(MetaCommand::spawn))
				.then(Commands.literal("phase").then(Commands.argument("phase", IntegerArgumentType.integer(1, 7)).executes(c -> {
					Fight f = fight(c);
					int phase = IntegerArgumentType.getInteger(c, "phase");
					FightDebug.phase(f, phase);
					return ok(c, "Phase " + phase);
				})))
				.then(Commands.literal("freeze").executes(c -> ok(c, FightDebug.freeze(fight(c)) ? "Frozen. /metacelestial freeze again to go on" : "Going on")))
				.then(Commands.literal("hp").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
					Fight f = fight(c);
					FightDebug.hp(f, IntegerArgumentType.getInteger(c, "percent") / 100.0);
					return ok(c, FightDebug.status(f));
				})))
				.then(Commands.literal("nova").executes(c -> {
					FightDebug.nova(fight(c));
					return ok(c, "Nova");
				}))
				.then(Commands.literal("gate").then(Commands.literal("solve").executes(c -> {
					FightDebug.solve(fight(c));
					return ok(c, "Solved the phase's mechanic");
				})))
				.then(Commands.literal("wheel").then(Commands.argument("outcome", StringArgumentType.word())
						.suggests((c, b) -> SharedSuggestionProvider.suggest(OUTCOMES, b)).executes(c -> {
							int outcome = OUTCOMES.indexOf(StringArgumentType.getString(c, "outcome"));
							if (outcome < 0) {
								return fail(c, "Outcomes: " + String.join(", ", OUTCOMES));
							}
							return FightDebug.wheel(fight(c), outcome) ? ok(c, "The wheel will land on " + OUTCOMES.get(outcome)) : fail(c, "That's for phase 6");
						})))
				.then(Commands.literal("boneparticles").then(Commands.argument("count", IntegerArgumentType.integer(1, 640)).executes(c -> {
					ServerPlayer p = c.getSource().getPlayerOrException();
					int count = IntegerArgumentType.getInteger(c, "count");
					for (int left = count; left > 0; left -= 64) {
						ItemStack stack = new ItemStack(Content.BONE_PARTICLE.get(), Math.min(64, left));
						if (!p.getInventory().add(stack)) {
							p.drop(stack, false);
						}
					}
					return ok(c, "Gave " + count + " bone particles");
				})))
				.then(Commands.literal("veil").then(Commands.literal("on").executes(c -> veil(c, true))).then(Commands.literal("off").executes(c -> veil(c, false))))
				.then(Commands.literal("stars").executes(c -> ok(c, FightDebug.stars(fight(c)) + " Dying Stars are coming")))
				.then(Commands.literal("punish").executes(c -> {
					FightDebug.punish(fight(c));
					return ok(c, "Metastellar Collapse");
				}))
				.then(Commands.literal("collapse").then(Commands.argument("seconds", IntegerArgumentType.integer(1, 600)).executes(c -> {
					FightDebug.collapse(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "seconds"));
					return ok(c, "You have Metastellar Collapse");
				})))
				.then(Commands.literal("tp").executes(c -> {
					ServerPlayer p = c.getSource().getPlayerOrException();
					if (Arena.is(p.level())) {
						Arena.leave(p);
						return ok(c, "Left the arena");
					}
					if (Arena.level(p.getServer()) == null) {
						return fail(c, "The arena dimension is missing from this world");
					}
					Arena.enter(p, false);
					return ok(c, "In the arena. /metacelestial spawn starts the fight here");
				}))
				.then(Commands.literal("reset").executes(c -> {
					ServerLevel arena = Arena.level(c.getSource().getServer());
					if (arena == null) {
						return fail(c, "The arena dimension is missing from this world");
					}
					Fight.reset(arena);
					return ok(c, "The fight is cleared");
				}))
				.then(Commands.literal("quality").then(Commands.literal("low").executes(c -> quality(c, 0))).then(Commands.literal("med").executes(c -> quality(c, 1)))
						.then(Commands.literal("high").executes(c -> quality(c, 2))))
				.then(Commands.literal("reload").executes(c -> {
					Metacelestial.loadConfig();
					published(c);
					return ok(c, "config/metacelestial.json was read again: " + (long) Metacelestial.config.bossBaseHealth + " health for one player");
				}))
				.then(Commands.literal("config")
						.then(Commands.literal("get").then(Commands.argument("setting", StringArgumentType.word())
								.suggests((c, b) -> SharedSuggestionProvider.suggest(Metacelestial.config.keys(), b)).executes(c -> {
									String key = StringArgumentType.getString(c, "setting");
									String value = Metacelestial.config.get(key);
									return value == null ? fail(c, "There's no setting called " + key) : ok(c, key + " = " + value);
								})))
						.then(Commands.literal("set").then(Commands.argument("setting", StringArgumentType.word())
								.suggests((c, b) -> SharedSuggestionProvider.suggest(Metacelestial.config.keys(), b))
								.then(Commands.argument("value", StringArgumentType.greedyString()).executes(c -> {
									String key = StringArgumentType.getString(c, "setting"), value = StringArgumentType.getString(c, "value");
									MetaConfig next;
									try {
										next = Metacelestial.config.with(key, value);
									} catch (IllegalArgumentException e) {
										return fail(c, e.getMessage());
									}
									Metacelestial.setConfig(next);
									published(c);
									// what it is now: a number outside its limits was brought inside them, and what doesn't belong in a
									// list was left out of it
									String now = next.get(key);
									return ok(c, key + " = " + now + (MetaConfig.same(now, value) ? "" : ", which isn't what you typed: it was outside the limits, or"
											+ " part of it couldn't be used (the log says what)") + " (written to config/metacelestial.json)");
								})))))
				.then(Commands.literal("status").executes(c -> {
					ServerLevel arena = Arena.level(c.getSource().getServer());
					if (arena == null) {
						return fail(c, "The arena dimension is missing from this world");
					}
					Fight f = Fight.get();
					ArenaState s = ArenaState.get(arena);
					return ok(c, f == null ? "No fight (saved: active=" + s.active + ", fight " + s.fightId + ")" : FightDebug.status(f));
				})));
	}

	/** The settings changed: everyone's game is told, and a fight that's going takes what it only reads at its start. */
	private static void published(CommandContext<CommandSourceStack> c) {
		Net.settings(c.getSource().getServer());
		Fight.configChanged();
	}

	private static Fight fight(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		Fight f = Fight.get();
		if (f == null) {
			throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(Component.literal("There's no fight. /metacelestial tp, then /metacelestial spawn"))
					.create();
		}
		return f;
	}

	private static int spawn(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		if (!Arena.is(p.level())) {
			return fail(c, "Only in the arena: /metacelestial tp first");
		}
		ServerLevel arena = p.serverLevel();
		Fight.reset(arena);
		// a little in front of you, so you can see it
		Vec3 look = p.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z);
		flat = flat.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : flat.normalize();
		Fight.begin(arena, p.position().add(flat.scale(18)), false);
		return ok(c, "The Metacelestial Wither is here");
	}

	private static int veil(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
		return FightDebug.veil(fight(c), on) ? ok(c, "Horizon Veil " + (on ? "on" : "off")) : fail(c, "That's for phase 7");
	}

	private static int quality(CommandContext<CommandSourceStack> c, int tier) throws CommandSyntaxException {
		Net.to(c.getSource().getPlayerOrException(), new Net.Quality((byte) tier));
		return ok(c, "Render tier: " + (tier == 0 ? "low" : tier == 1 ? "medium" : "high"));
	}

	private static int ok(CommandContext<CommandSourceStack> c, String message) {
		c.getSource().sendSuccess(() -> Component.literal(message), true);
		return 1;
	}

	private static int fail(CommandContext<CommandSourceStack> c, String message) {
		c.getSource().sendFailure(Component.literal(message));
		return 0;
	}
}
