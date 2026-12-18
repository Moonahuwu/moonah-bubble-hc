# The Metacelestial Wither (NeoForge 1.21.1)

A raid boss in seven phases, in its own mod (`metacelestial`). You summon it with a dragon egg, a Nether Star and a
Wither, and fight it on a walkable sea under a black hole. It is built for a team with guns, elytra and odd builds, but
one player can finish it.

It needs GeckoLib (already in the pack) and nothing else. **It is a mod of its own and stays one**: its own jar, its
own config, nothing of Bubble's in it and nothing of it in Bubble. It does not need Bubble or the pack's server, so it
can be tried alone in singleplayer, and it runs next to Bubble when both are there (see *What was tested*). Built for
NeoForge 21.1.267.

**Status: 0.2.6, second playable build.** It runs from the summoning to the way out. 0.2.0 reworked phases 2 and 3,
added a debuff and a pack of adds, and changed most of what the fight looks like (see *New in 0.2.0*); 0.2.1 to
0.2.3 change the black hole, 0.2.2 adds bent light, 0.2.3 gives the debuff hearts of its own, 0.2.4 gives the
skulls and the Dying Stars the game's own looks back, 0.2.5 gives the boss more health, makes its weaker hits
harder and puts every number of the attacks in the config, and 0.2.6 puts the rest of the fight there too (which
phases it has, how big the boss is, what it leaves, the numbers of every task). It has been checked by scripted runs in a development client
(see *What was tested*), not yet by people playing it, and its jar is not in `pack/` yet.

## New in 0.2.6

Everything about the fight that isn't only looks or sound can now be set: 118 settings more than 0.2.5 had, about 500
in all. None of the defaults changed, so a fight with an untouched file is the 0.2.5 fight. See *Settings* for each.

- **Phases can be switched off.** `phase1` to `phase6` each have `enabled`. A phase that is off is skipped: the fight
  goes straight to the next one that is on, with the health it has, so that phase lasts longer. Phase 7 is always
  there (the death is in it). The Nova (`novaEnabled`), the Dying Stars (`dyingStarsEnabled`) and the summoning
  (`ritualEnabled`) have switches too.
- **The boss itself.** Its size (`bossScale`), a multiplier on everything it takes (`bossDamageTakenMult`), a limit on
  what one hit can take (`bossHitCapPct`), how high it floats, how far it keeps from you and how fast it follows, how
  often it turns to another player, and how long its entrance and its death take.
- **What it leaves** (`rewards`): whether the egg comes back, how many hearts and how much experience for each
  fighter, and any other items you list.
- **The numbers of every task.** The Orrery's rings, its height, how many nodes and how near counts; the Eye's size,
  its blink and where it goes; the Halo's height, flares, turns and how near you must be to anchor it; how likely each
  result of the wheel is, its mercy rule and how many copies the Mirror makes; how long phase 7's transformation takes;
  how big skulls, comets and the things you shoot are; where the geysers stand; the Dying Stars' reach, sight and
  where they appear; Fallen Stars (health, shield, how many times); the pull on bone particles; the portals.
- **`/metacelestial config get <name>` and `/metacelestial config set <name> <value>`** show and change one setting
  while the game runs, and `set` writes the file. A setting inside a block is named with dots
  (`phase6.chances.bust`); the command suggests the names as you type.
- **A server sends its settings to its players**, when they join and whenever the settings change. What a player's
  game draws from them (the Orrery's rings, the Veil, a geyser, how big a skull is) is now what the server plays with:
  on a server only the server's file counts. Server and players both need 0.2.6 for this.
- **A config file with a mistake in it is not lost.** A file the game can't read (a lost comma, say) used to be
  replaced by the defaults. Now it is kept beside the new one as `metacelestial.json.bad`, and the log says where the
  mistake is.

## New in 0.2.5

- **7000 health for one player** (was 5000). The Halo of phase 5 is a quarter of that for each player, so it grew too.
- **The weaker hits are harder.** A hit takes a share of your own maximum health and armour doesn't count against it,
  so each number below is what a player in full diamond loses: that is the build these are set for, and any other
  armour loses the same. The Halo Guillotine (30%), the Event Horizon Collapse (35%), a comet (28%) and the Nova (120%)
  are as they were.

  | | was | now | with 10 hearts |
  |---|---|---|---|
  | Fallen Cherub's bolt | 8% | 20% | 2 hearts |
  | The wall of light | 8% | 20% | 2 hearts |
  | Water Pillar | 10% | 22% | 2.2 |
  | Ossified skull | 12% | 22% | 2.2 |
  | Rot Rain | 15% | 25% | 2.5 |
  | The Eye's gaze | 15% | 25% | 2.5 |
  | Gravity Well | 18% | 25% | 2.5 |
  | Void skull | 20% | 28% | 2.8 |
  | Halo Slash | 22% | 28% | 2.8 |
  | Twin Beams | 25% | 30% | 3 |

  No hit ever did less than `damageFloor` (2 hearts), so with 10 hearts everything down to the Void skull took the
  same 2 hearts before; the old percentages only showed on players with more health than that.
- **A Dying Star's sword and a moth's bite**, the two hits that armour does take its share of, are set for diamond
  too. A Dying Star hits for 8 before armour (was 2, which full diamond turned into a fifth of a heart): about one
  heart through full diamond, 4 hearts with no armour. A moth bites for 5 (was 3).
- **Every number of the fight is in `config/metacelestial.json`** (see *Settings*): the boss's health, armour and the
  health each phase begins at; for every attack its damage, sizes, speeds, warning and timing; for every phase which
  attacks it throws, in what order, how often, and how many skulls, circles and comets; the Nova and the Mini-Nova;
  the wheel; the tether; the cherubim, the moths and the Dying Stars. `/metacelestial reload` reads the file again
  without a restart, and a fight that is going uses the new numbers from then on.
- **Your old config file is kept.** New settings are added to it with their defaults. `bossBaseHealth` and
  `dyingStarDamage` take their new defaults only if the file still had the old ones (5000 and 2); a number you chose
  is left alone.

## New in 0.2.4

- **The skulls are the game's own wither skulls again**, in the two skins the game has for them, each inside an
  outline. The ones you can break (Ossified) are the pale blue skull in a gold outline; the ones you can't (Void) and
  the comets are the black skull in a magenta outline. The mod's own two skull pictures are gone, so a resource pack
  that repaints the Wither's skulls repaints these.
- **The outline is an inverted hull**: a shell a little bigger than the skull, turned inside out, so that only its far
  walls are drawn and the skull covers all of them but their edges. It turns and tilts with the skull, and it is flat
  colour that the dark of the arena doesn't dim. It takes the place of the magenta ring that used to float round a
  Void skull and a comet.
- **Dying Stars are wither skeletons as the game paints them**, with the stone sword as it is. They were a white remix
  of both. The boss keeps its white remix, and the Fallen Cherubs keep their own skin and their white wings.

## New in 0.2.3

- **The black hole has one outline.** Its light used to end in a shoulder on each side: thin over the top of the
  hole, then a bulge, then the tip. Now the outline is a circle round the dark middle over the top of the hole, and
  from where it leaves that circle, one parabola lying on its side out to the tip of the disk. So the light narrows
  steadily from the hole to each tip, and the streaks in it run along that curve. Nothing is moved: the top of the
  arch and the tips are where they were.
- **The arc under the hole is a thin crescent.** It used to widen toward the band across the front and leave a bright
  streak standing on the horizon at the hole's foot. Now it stays close along the rim and goes out before it reaches
  the band. The thin bright line round the dark middle goes out there with it, so it no longer shows through the
  band as a stroke at the hole's foot.
- **No kink where the band crosses the rim.** The bent light round the hole (0.2.2) began all at once at the rim, so
  the streaks of the band across the front broke there. Now it comes in over the first quarter of its width and
  the band runs on through the rim.
- **The hole bends the clouds.** Near the hole the arena's clouds are drawn out into arcs round it, and what shows
  just outside the hole is the cloud that is really behind it. Farther out they are only shifted a little, and from
  about two thirds of the way round the sky not at all. This is the arena's own clouds (`clouds: SKY`, the default);
  the game's clouds (`VANILLA`) pass in front of the hole, so their light is not bent. `lightBending: false` turns
  it off with the rest of the bent light.
- **Metastellar Collapse has hearts of its own.** While the debuff is on you, your hearts are pure black with a rim
  that runs from orange to white, like the bright side of a black hole's disk. They show whatever else you have
  (Wither, poison); absorption hearts stay gold. The four pictures are in
  `assets/metacelestial/textures/gui/sprites/hud/heart`, and a resource pack can replace them like any heart.

## New in 0.2.2

- **No gap between the black hole and its ring.** Round the hole the disk used to start a little way off the dark
  middle, and dark sky showed between the two. Now it reaches in to the rim everywhere. The band of the disk across
  the front is as it was.
- **Lower again**: 12 degrees up instead of 30, so the lowest third of the dark middle is under the horizon and the
  sea cuts straight through it. The boss comes out of its middle low over the sea, and comets come in flatter.
- **Bent light**, a new effect. Once the world is drawn, the finished picture is moved and stretched as if light had
  been turned on its way to you: pulled in toward a point, pushed away from it, twisted round it, or in ripples. It
  bends only what is behind the thing that bends it: you, your hand and whatever stands in front stay as they are.
  It is used round the sky's black hole (the stars, the clouds and the hole's own disk crowd in to its rim), round
  the way in and the way out, round the Horizon Veil in phase 7, and in the big implosions (the egg's collapse, the
  start of the wall of light, the Veil closing and breaking, the boss's death).
  - `/metabend <pull> [twist] [ripples]` hangs a lens eight blocks in front of you to see what the numbers do, and
    `/metabend off` takes it away. Pull is -0.9 to 3 (below 0 pushes outward, like a magnifying glass), twist is in
    radians, ripples 0 to 0.3. Anyone may use it; only you see it.
  - `lightBending: false` in `config/metacelestial-client.json` turns all of it off.
  - It works with a shader pack: it runs after the pack has finished the frame (see *Shader packs*).
  - For whoever adds to the mod: `client/Bend.java`. Call `Bend.round`, `Bend.sky` or `Bend.ripples` every frame the
    thing is there; up to eight lenses a frame.

## New in 0.2.1

The black hole in the sky, after a look at 0.2.0 in the game:

- **Half as big again**: its dark middle is 72 degrees across.
- **Lower**: 30 degrees up instead of 40, so the horizon cuts off its foot. The boss still comes down out of it, and
  comets still come from it.
- **Its arch lies on its rim.** The far side of the disk used to stand off the dark middle in an arch of its own;
  now it follows the top of the dark middle. The band of the disk across the front is as it was.
- **Sharper under a shader pack**, where it is a painted picture: the picture is half as big again too.

## New in 0.2.0

- **The boss is the game's own Wither**, three times the size of a wither skeleton, in a white remix of whatever
  Wither skin is loaded, with magenta eyes. Its three gold rings are the dragon egg's, and they are ornament: in each
  phase they do something different and point at the thing you actually have to deal with. Cracks spread over it as
  its health goes.
- **Phase 2, the Orrery, is new**: you drag nodes round their rings by looking at them, and the last player to look
  at a node has it.
- **Phase 3 is new: the Watching Eye** replaces the facet shield.
- **Metastellar Collapse**, a new debuff that takes your maximum health instead of your health, and a wall of light
  that deals it when a phase's task is left undone too long.
- **Dying Stars**: packs of fast white wither skeletons that can't follow you under the water.
- **The black hole in the sky** is five times as wide, worked out pixel by pixel, and shrinks as the fight ends.
- **The sea floor** is made of the game's own sparkle particles and enchanting-table letters, in many more colours.
- **Clouds** race backward whenever the fight turns a corner.
- **Fallen Cherubs fly.** They used to hang in the air when the only player was in creative mode.
- The boss has 5000 health for one player (was 3000).
- Everything is named Metacelestial now. The mod id changed with it, so a world made with 0.1.0 keeps none of the old
  mod's things, and the config files are new (`config/metacelestial.json`).

## Try it alone

The pack can't be played without its server, so there is a script that makes a second Prism Launcher instance with a
copy of the pack's mods (without Bubble and AutoModpack) plus this mod:

```
cd mods-src/metacelestial-neoforge
python get-libs.py                  (once: fetches GeckoLib and Jade for the build)
gradlew build                       (the jar goes to build/libs)
python make-test-instance.py        (makes or updates the instance "MetacelestialTest")
```

Then start **MetacelestialTest** in Prism Launcher and make a creative world with cheats on. Run the script again
after every build; it replaces the mods and keeps your worlds and settings.

Which mods go in, and what else the script can do:

| Option | What it does |
|---|---|
| (none) | Every mod of the pack. |
| `--fight` | The mods a fight runs into, 47 jars: Sodium, Iris, Distant Horizons, the culling mods, JEI, Jade, JourneyMap, TACZ, Apotheosis, Simply Swords, Cataclysm, Artifacts, Relics, Mekanism, Immersive Aircraft, the Aether, the ragdoll mods and a few more. The list is `FIGHT` in the script. |
| `--minimal` | Only GeckoLib, Sodium, Iris, JEI, Jade and TACZ. Starts much faster. |
| `--mods a,b,c` | Your own list of mod ids. |
| `--shader BSL` | Turns on the shader pack whose file name starts with that. `--shader off` turns shaders off. |
| `--name <name>` | The instance to make, so you can keep more than one. |

With `--fight`, `--minimal` and `--mods`, each mod comes with the mods it can't run without, the ones packed inside
other jars included.

The short way to the fight:

| Command | What it does |
|---|---|
| `/metacelestial tp` | Go to the arena without starting anything (again: go home). |
| `/metacelestial spawn` | The boss appears in front of you. |
| `/metacelestial phase 1-7` | Jump to a phase. |
| `/metacelestial gate solve` | Finish the current phase's task (the Orrery, the Eye, the Halo). |
| `/metacelestial hp 0-100` | Set the boss's health in percent. It stops at the phase's floor, as damage does. |
| `/metacelestial nova` | Force the Nova. |
| `/metacelestial wheel jackpot\|bust\|grace\|rot_tide\|low_heaven\|mirror` | Force a phase 6 result. |
| `/metacelestial veil on\|off` | The Horizon Veil (phase 7). |
| `/metacelestial stars` | Call a pack of Dying Stars now. |
| `/metacelestial punish` | The wall of light that deals Metastellar Collapse, now. |
| `/metacelestial collapse <seconds>` | Give yourself Metastellar Collapse. |
| `/metacelestial freeze` | The boss stops where it is and does nothing; again to go on. |
| `/metacelestial boneparticles <count>` | Give bone particles. |
| `/metacelestial quality low\|med\|high` | Your own graphics tier. |
| `/metacelestial status` | What the fight is doing. |
| `/metacelestial reload` | Read `config/metacelestial.json` again. |
| `/metacelestial config get <name>` | What a setting is now. A block's name (`phase6`, `rewards`) shows the whole block. |
| `/metacelestial config set <name> <value>` | Change one setting and write the file. The value is a number, `true` or `false`, or a list in square brackets. |
| `/metacelestial reset` | End the fight and forget it. |

All of them need operator rights. `/metabend` (see *New in 0.2.2*) does not: it only changes what you see.

## Summoning

1. **The egg.** Right-click a placed dragon egg while holding a Nether Star. The star is used up and the egg becomes a
   **Metacelestial Dragon Egg**: bone white, gold veins, rings turning round it. It doesn't teleport; mine it to pick
   it up.
2. **The ritual.** Build a Wither within 5 blocks of that egg. While the Wither is still charging up, the egg lifts
   off, dives into its middle head, a force field closes round it, it rises and collapses. The Wither never fights: no
   boss bar, no explosion, no drops.
3. **The singularity.** A black sphere is left where the Wither was. It sinks until its underside is head-high. Walk
   in under it to go to the arena. It stays while the fight goes on. If nobody goes in for 5 minutes, or the fight is
   lost, it closes and gives the egg back (the Nether Star is the price).

## The arena

`metacelestial:the_drowned_heaven`: a flat sea 50,000 blocks across, always night, under a black hole in the southern
sky that is far too close: its dark middle alone is over seventy degrees across, and the lowest third of it is under
the horizon.
It shrinks in the last phase and all but goes out when the boss dies.

- **You walk on the water.** Its top is solid from above for anything alive. **Sneak to sink**, swim as usual, come back
  up through it from below. Items and bullets go through. Landing on it never hurts. Steps on it chime and leave
  ripples.
- **Blocks can be placed on the water** (a crafting table, for one).
- **The floor** under the sea is layers of light that slide against each other as you move: the game's sparkle
  particles, words in the enchanting table's alphabet, the enchantment glint as a haze and the End portal's stars at
  the bottom. It glows under the boss and under attacks that are about to land.
- **The clouds** drift west. At the entrance, at every new phase and at the death they race back east for a few
  seconds. Near the hole its pull bends their light: they are drawn out into arcs round it.
- **Halo Geysers**: mint rings on the water. Step in or fly through one and it throws you about 40 blocks up, with a
  moment of slow falling to open an elytra.
- Leaving: the way out is the portal the boss leaves when it dies. `/metacelestial tp` also takes you home.

## The fight

- **Health** is 7000 for one player, plus 80% of that for each player after the first. It is worked out again when
  someone arrives or leaves; the bar doesn't jump.
- **Gates.** Each phase has a floor the health can't go below until the phase's task is done (the gold mark on the
  bar). A build that does absurd damage finishes phases fast but can't skip them.
- **Damage to you** is a share of your own maximum health, and armour doesn't count against it, so it means the same
  to every build: a skull takes 22% (Ossified) or 28% (Void) whether you wear diamond or nothing. Only a Dying Star's
  sword and a moth's bite are ordinary hits. Anything that takes a big piece is drawn on the water at least a second
  and a half before it lands.
- **Nothing forces melee.** The only thing that stops bullets is the Horizon Veil in the last phase, and there are two
  ways through it without a sword.
- **Leash.** If nobody is within 128 blocks for 10 seconds, the boss heals to the start of the phase and the phase's
  task starts over.
- **Don't stall.** A phase's task has a clock (the thin line under its bar). Leave the task undone for 45 seconds and
  the boss answers with a wall of light and Metastellar Collapse, again every 45 seconds (see below).
- **The rings round the boss are ornament.** Nothing you have to hit or move is ever one of its own three rings. They
  change with the phase to point at what is: flat as the hub of the Orrery, lined up like a gun barrel on the Eye,
  stacked and bobbing in Tidefall, gone while they are the Sundered Halo, the hub of the Wheel, fast and red at the
  end.

| Phase | Health | What to do |
|---|---|---|
| 1 Halo Descent | 100% to 85% | The tutorial: skull volleys, a wall of skulls to shoot a gap in, a ring to jump, rain to step out of. |
| 2 The Orrery | gate at 85% | Four rings open round the boss as an upright clock face, read from the north. Each ring carries a node and has an empty socket (a second node and socket on some rings with more players). **Look at a node and it follows your crosshair round its ring**: no clicking, no shooting. The last player to look at a node has it, so anyone can take one from anyone. A node at a socket sits in it but nothing locks: it can be dragged out again, by you or by somebody else. The moment every node sits in a socket at once, the shield breaks and the boss is staggered for 10 seconds. |
| 3 The Watching Eye | 85% to 65% | The boss is shielded and an Eye opens beside it, drawn like the Halo. It looks at one player (a thread runs from it to them). **Only the player it is looking at can hurt it.** Hit, it blinks, moves and looks at the next player. It takes 5 hits and 3 more for each player. If the watched player lets 6 seconds pass (8 alone), its gaze lands: 15% of their health and 8 seconds of Metastellar Collapse, unless they are a block under water. When its bar is full the Eye closes and the shield breaks. |
| 4 Tidefall | 65% to 50% | All movement: gravity wells, water pillars, comets from the sky that burst into rings of Ossified skulls. |
| 5 Sundered Halo | gate at 50%, then to 35% | The Halo flies off and circles 80 to 130 blocks out. Hit it from within 16 blocks to anchor it for 8 seconds (12 alone); then anyone can shoot it. The body can't be hurt until the Halo breaks. |
| 6 Wheel of Heaven | 35% to 20% | A wheel spins every 25 seconds. Hitting the gold pointer while it spins moves the result one on. Jackpot, Bust (a small Nova), Grace, Rot Tide (the water hurts), Low Heaven (low gravity), Mirror (three bosses; the real one stirs the water under it). |
| 7 Singularity | 20% to 0 | The boss eats the sky's black hole and comes back inside the **Horizon Veil**, which devours ranged damage (a projectile, or any hit from more than 5 blocks). Shoot from inside an Inversion Field, or overload the Veil: it banks what it devours, and at 25% of the phase's health it implodes and is down for 8 seconds. At 5%: **Last Light**, 15 seconds to survive, then its guard is down for good. |

### Metastellar Collapse

A debuff. It works like Wither, except that it takes your **maximum** health: every 2.5 seconds you lose 5% of it,
down to 3 hearts at the least. When it runs out, or milk cures it, all of it comes back at once (the health you lost
with it doesn't). Being brought back as a Fallen Star, leaving the arena and the end of the fight clear it.

While it is on you, your hearts are black with a rim that runs from orange to white (Wither's are dark grey with a
dark red rim), in a hardcore world too.

You get it from the Eye's gaze (phase 3) and from the **wall of light**: when a task is left undone too long, a ring
closes on the boss, and a second later a wall races out from it across the whole sea. Everyone it passes over takes 20%
of their health and 15 seconds of the debuff. **Be a block under water when it passes** and it does nothing.

### Dying Stars

Every 40 seconds a pack of wither skeletons flashes in near a player: two, and one more for each player. They
are very fast, carry a stone sword, and hit for 4 hearts before armour: about one heart through full diamond (the
same on Hard as on Easy), with no Wither and no other debuff. However many crowd one player, that player takes one hit a second from the
lot of them. They are there to be in the way and to cost ammunition, and for one thing more: **they can't follow you
under the water.** Dive, and the ones chasing you lose you and mill about for a few seconds. You still have to breathe
down there.

### Skulls and bone particles

- **Ossified skulls** are the game's pale blue wither skull in a gold outline. One hit of anything breaks them, and a
  broken one can drop a **Nucleophilic Bone Particle** (40%). The particle drifts up toward the black hole and is gone
  after 25 seconds.
- **Void skulls** are the game's black wither skull in a magenta outline. Shots go through them. Dodge them. A comet
  is a huge one.
- **4 particles (2x2)** make an **Unstable Nucleophilic Anomaly**: use it for a small Inversion Field (5 blocks, 10
  seconds). It's the weak version.
- **9 particles (3x3, so bring a crafting table)** make a **Calcified Nucleoagglomerate**: placed, it makes an Inversion
  Field 14 blocks round it for 40 seconds. In phase 7, ranged damage from inside a field ignores the Veil. Placed
  before phase 7 it starves after 10 seconds and is wasted.

### The Nova

A meter under the boss's bar fills with time. When it's full the boss rises, charges for 6 seconds and blasts
everything within 200 blocks for 120% of your health. Any one of these saves you:

1. **Dive.** Two blocks under water it does a tenth.
2. **Break the charge.** Damage worth 8% of the boss's health during the charge cancels it and staggers the boss; each
   quarter of that takes a quarter off the blast's reach.
3. **Be out of it.** The glowing ring on the sea is how far it reaches.

At most once a phase (twice in the last).

### Fallen Stars

A hit that would kill you in the fight turns you into a Fallen Star instead: you watch as a spectator and a mint star
marks the spot for 20 seconds. A teammate who touches it brings you back with 40% health. Once per phase each. Alone
you get one for the whole fight, and it happens by itself after 5 seconds. Off with `reviveEnabled`; each of those
numbers is a `revive...` setting.

### The end

The boss leaves a portal home inside a ring of bedrock, a **Metacelestial Heart** for each fighter (a trophy for now:
it does nothing yet), the egg, experience, and the advancement **Event Horizon** (what it leaves is the `rewards`
block of the settings, and more can be added there). The egg and the hearts hang over the
north side of the ring; take them before you step into the portal. The portal takes you to where you respawn (your
bed, or the world spawn), as the End's does, not back to the place you built the Wither. If everyone is dead or gone
for 30 seconds the fight is lost and the egg comes back at the overworld portal.

## Settings

**Server: `config/metacelestial.json`** (made on first start). Times are in seconds, distances in blocks, speeds in
blocks a second, and a `...DamagePct` is a percent of the maximum health of whoever is hit (armour doesn't count
against it). A setting that is missing from the file gets its default, a number out of range is pulled back into it,
and `/metacelestial reload` reads the file again while the game runs. `/metacelestial config set <name> <value>`
changes one setting without opening the file (a name inside a block has dots: `rewards.xpPerFighter`,
`phase2.enabled`). A fight that is going uses new numbers from then on; a few are only read when the thing they belong
to begins (a phase's task, the entrance, a Mirror).

On a server, this is the server's file. The server sends it to every player who joins, and again when it changes, so
what their games draw from it is what the server plays with.

The file has four parts: the settings in the first table, then `rewards`, then one block for each attack, then one
block for each phase.

| Setting | Default | |
|---|---|---|
| `bossBaseHealth` | 7000 | Health for one player. |
| `bossPartyScaling` | 0.8 | Extra health per further player, as a share of the base. |
| `bossArmor` | 4 | The boss's armour points. |
| `bossLeashRadius`, `bossLeashSeconds` | 128, 10 | The leash. |
| `damageScale` | 1.0 | Multiplies everything the boss does to players. |
| `damageFloor` | 4 | The least a hit does, in half hearts. A `...DamagePct` that comes to less than this does this. |
| `bossScale` | 1.0 | How big it is, 0.25 to 4: its body, what you can hit of it, and the Mirror's copies. The rings and shields drawn round it keep their size. |
| `bossDamageTakenMult`, `bossHitCapPct` | 1.0, 0 | Every hit on it is multiplied by the first. The second is the most one hit can take, in percent of its whole health (0: no limit). |
| `bossHoverHeight`, `bossStaggerHeight` | 9, 3.5 | How high over the sea it floats, and how low it sags when it is stunned. |
| `bossFollowDistance`, `bossFollowSpeed`, `bossFollowHeightMax` | 16, 6, 40 | It keeps this far from the player it watches, at this speed, and never follows anyone higher over the sea than this. |
| `bossFocusMinSeconds`, `bossFocusMaxSeconds` | 8, 14 | How often it turns to another player. |
| `bossEntranceSeconds`, `bossEntranceDistance`, `bossDeathSeconds` | 10, 118, 8 | How long it takes to come down at the start and from how far up, and how long it takes to die. |
| `fightStartDistance`, `arrivalDistance` | 40, 64 | The boss comes down this far south of where the first player arrives; whoever comes later lands this far north of it. |
| `phase2HealthPct`, `phase4HealthPct`, `phase5HealthPct`, `phase6HealthPct`, `phase7HealthPct` | 85, 65, 50, 35, 20 | The health each phase begins at (phases 2 and 3 both hold it at the first). |
| `phase2StaggerFloorPct`, `lastLightHealthPct` | 75, 5 | How far down it can be hurt while staggered after the Orrery, and where Last Light begins. |
| `boneParticleDropChance` | 0.40 | |
| `boneParticleLifetimeSeconds`, `boneParticleDriftSpeed` | 25, 0.4 | |
| `nucleoagglomerateRadius`, `nucleoagglomerateSeconds` | 14, 40 | The big Inversion Field. |
| `anomalyRadius`, `anomalySeconds` | 5, 10 | The small one. |
| `boneParticlePullRadius`, `boneParticlePullSpeed`, `boneParticlePickupSeconds` | 3, 2.4, 0.4 | A drifting bone particle is pulled to a player this near, this fast, and can't be picked up for this long after it appears. |
| `nucleoagglomerateStarveSeconds`, `anomalyCooldownSeconds` | 10, 0.5 | How long a Nucleoagglomerate lasts with no Veil to turn inside out, and how soon you can throw another Anomaly. |
| `fieldAimAssistDegrees`, `fieldAimAssistPull` | 25, 0.4 | Inside a field, a shot aimed within this many degrees of the boss is bent toward it (0: never), this hard (0 to 1). |
| `veilRadius`, `veilRangedDistance` | 8, 5 | The Horizon Veil, and how far away a hit counts as ranged. |
| `veilOverloadPct`, `veilBankDecayPerSecond` | 25, 0.10 | Overload. |
| `veilDownSeconds`, `veilOverloadStaggerSeconds` | 8, 4 | After an Overload: how long the Veil is down and the boss stunned. |
| `geyserCount`, `geyserLaunchHeight`, `geyserCooldownSeconds` | 6, 40, 8 | |
| `geyserRadius`, `geyserColumnHeight`, `geyserDistanceMin`, `geyserDistanceMax` | 2.5, 9, 40, 120 | How wide a geyser is, how high over the water it still catches you, and how far from the middle of the fight they stand. |
| `novaEnabled` | true | `false`: the meter never fills, so no Nova (the wheel's Bust still fires its small one). |
| `novaMeterSeconds`, `novaChargeSeconds`, `novaRadius`, `novaStaggerThresholdPct` | 90, 6, 200, 8 | The Nova. |
| `novaDamagePct`, `novaUnderwaterPct`, `novaRise` | 120, 10, 15 | What it takes, how much of that reaches you two blocks under water, and how far the boss rises to charge. |
| `novaPerPhase`, `novaPerPhase7`, `novaPhaseQuietSeconds`, `novaRestSeconds` | 1, 2, 20, 10 | How many a phase, and how long after a phase starts or after another Nova before one may come. |
| `novaMeterPerDamage` | 1.5 | A big hit on the boss pushes the meter by this many times the share of its health the hit took. |
| `novaBrokenStaggerSeconds`, `novaBrokenDamageMult` | 4, 1.5 | Breaking the charge: how long the boss is stunned, and how much more damage it takes. |
| `novaScorchPatches`, `novaScorchSeconds`, `novaScorchDamagePct` | 3, 5, 3 | The scorched patches it leaves: how many near each player, for how long, and what a second in one takes. |
| `miniNovaDamagePct`, `miniNovaRadius`, `miniNovaChargeSeconds`, `miniNovaStaggerThresholdPct`, `miniNovaRise` | 60, 80, 3, 4, 8 | The wheel's Bust. |
| `collapseTickSeconds`, `collapseSharePct`, `collapseMinHealth` | 2.5, 5, 6 | Metastellar Collapse: how often it bites, how much of your maximum health each time, and the least it leaves (half hearts). |
| `mechanicPatienceSeconds`, `collapsePunishSeconds` | 45, 15 | How long a task may be left undone before the wall of light, and how long its debuff lasts. |
| `dyingStarsEnabled` | true | `false`: no packs of Dying Stars. |
| `dyingStarsEverySeconds`, `dyingStarsFirstSeconds` | 40, 20 | Dying Stars: how often, and when the first pack comes. |
| `dyingStarsBase`, `dyingStarsPerPlayer`, `dyingStarsCap`, `dyingStarsCapPerPlayer` | 2, 1, 4, 2 | How many at once (the first, and the second more for each player), and the most alive (the third, and the fourth more for each player). |
| `dyingStarSpawnMinDistance`, `dyingStarSpawnMaxDistance`, `dyingStarWarnSeconds` | 13, 20, 1 | How far from a player they appear, and how long the warning on the water is. |
| `dyingStarReach`, `dyingStarSwingSeconds`, `dyingStarSightRange` | 2.1, 0.9, 160 | How near one has to be to swing, how long between its swings, and how far it sees. |
| `dyingStarLostMinSeconds`, `dyingStarLostMaxSeconds`, `dyingStarXp` | 2.5, 4.5, 2 | How long one that lost you under the water stays lost, and the experience one leaves. |
| `dyingStarDamage`, `dyingStarHitSeconds` | 8, 1 | A hit in half hearts before armour (8 is about one heart through full diamond), and how often one player can be hit by the lot of them. |
| `dyingStarHealth`, `dyingStarSpeed` | 20, 0.42 | Their health, and the game's own movement speed number (a zombie is 0.23). |
| `phase2NodeSpeed` | 18 | Blocks a second an Orrery node moves along its ring. |
| `phase3EyeHits`, `phase3EyeHitsPerPlayer` | 5, 3 | Hits the Eye takes. |
| `phase3EyeSeconds`, `phase3EyeSoloSeconds`, `phase3EyeCollapseSeconds` | 6, 8, 8 | How long the watched player has, and the debuff if they don't use it. |
| `phase5HaloOrbitMin`, `phase5HaloOrbitMax`, `phase5HaloSpeed`, `phase5HaloBurstSpeed` | 80, 130, 10, 16 | The Halo's flight. |
| `phase5AnchorSeconds`, `phase5AnchorSoloSeconds` | 8, 12 | |
| `phase6SpinInterval` | 25 | |
| `reviveEnabled`, `reviveWindowSeconds` | true, 20 | Fallen Stars. |
| `reviveHealthPct`, `reviveShieldSeconds`, `reviveTouchRange` | 40, 2, 1.6 | What you get up with, how long nothing hurts you afterwards, and how near a teammate has to come to your star. |
| `revivesPerPhase`, `revivesSolo`, `reviveSoloSeconds` | 1, 1, 5 | How often each player can be brought back in a phase; alone, how often in the whole fight you get up by yourself, and how long that takes. |
| `reviveGraceMult` | 2 | The wheel's Grace makes stars last this many times as long. |
| `ritualEnabled`, `ritualEggReach` | true, 5 | `false`: a Wither summoned by the egg does nothing, and only `/metacelestial` starts a fight. And how far from the Wither the egg can be. |
| `portalIdleSeconds` | 300 | The overworld portal closes if nobody enters. |
| `portalCooldownSeconds`, `exitPortalEmptySeconds` | 5, 60 | How soon you can go through a portal again, and how long the arena has to be empty before the way home closes. |
| `wipeSeconds` | 30 | Everyone dead or gone this long: the fight is lost. |

**What it leaves: `rewards`.**

| Setting | Default | |
|---|---|---|
| `returnEgg` | true | The Metacelestial Dragon Egg comes back, so it can be done again. |
| `heartsPerFighter`, `xpPerFighter` | 1, 600 | Metacelestial Hearts and experience for each player who fought. |
| `items` | none | Anything else, as a list: `[{"item": "minecraft:nether_star", "count": 1, "perFighter": true}]`. `perFighter` `true` gives that many for each player who fought, `false` that many in all. An id the game doesn't know is left out, with a line in the log when the boss dies. |

**The attacks.** Each is a block of its own in the file, with these settings.

| Block | Settings (defaults) |
|---|---|
| `skulls` | `ossifiedDamagePct` 22, `voidDamagePct` 28: every skull the boss throws, in every attack. `size` 0.9 and `cometSize` 2.6 (how big they are, to hit and to be hit by, and they are drawn that big), `hitMargin` 0.15 (a skull hits you when it is this near), `aimMargin` 0.35 (how far off an Ossified one your crosshair can be). |
| `volley` | The shape of a Seraph Volley: `spreadDegrees` 52, `wideSpreadDegrees` 76 from `wideFromPerWave` 11 skulls a wave, a third wave from `thirdWaveFrom` 23 skulls, `firstWaveSeconds` 0.4, `waveGapSeconds` 0.5, `skullLifeSeconds` 8.5, `ossifiedSpeedFactor` 0.9. How many skulls and how fast is each phase's own. |
| `latticeWall` | `columns` 11, `rows` 3, `gap` 2, `rowHeight` 1.5, `warnSeconds` 1.5, `speed` 4, `skullLifeSeconds` 14, `distanceMin` 8, `distanceMax` 24 (how far in front of you it appears). |
| `haloSlash` | `damagePct` 28, `startRadius` 3, `endRadius` 44, `warnSeconds` 1.5, `sweepSeconds` 2.9, `reach` 0.9. |
| `rotRain` | `damagePct` 25, `radius` 4, `warnSeconds` 1.5, `gapSeconds` 0.2. |
| `twinBeams` | `damagePct` 30, `length` 64, `warnSeconds` 1.5, `sweepSeconds` 2.8, `arcDegrees` 74.5, `leadDegrees` 28.6, `halfWidth` 1.6, `rehitSeconds` 0.8. |
| `gravityWells` | `damagePct` 25, `wells` 3, `pullRadius` 12, `burstRadius` 6, `seconds` 5. |
| `waterPillars` | `damagePct` 22, `lines` 3, `pillarsMost` 20, `spacing` 3.5, `radius` 2.2, `warnSeconds` 1, `stepSeconds` 0.15, `launch` 1.15 (about 7 blocks up). |
| `comets` | `damagePct` 28, `radius` 5, `fallSeconds` 2, `gapSeconds` 0.3, `scatterSpeed` 5.6, `scatterLifeSeconds` 6.5. |
| `starfall` | `ringComets` 8, `ringRadius` 13, `ringCometRadius` 4, `ringFallSeconds` 2.2, `ringScatter` 4, `crossComets` 4, `crossRadius` 5, `crossCometRadius` 3.2, `crossFallSeconds` 2.5. Each does a comet's damage. |
| `accretionSpiral` | `arms` 3, `steps` 14, `stepSeconds` 0.2, `turnDegrees` 11.5, `voidSpeed` 10, `ossifiedSpeed` 8, `voidLifeSeconds` 7.5, `ossifiedLifeSeconds` 8.5. |
| `haloGuillotine` | `damagePct` 30, `blades` 3, `gapSeconds` 0.7, `warnSeconds` 1.5, `length` 72, `halfWidth` 2.3. |
| `eventHorizon` | `damagePct` 35, `firstSeconds` 25, `everySeconds` 55, `startRadius` 150, `endRadius` 14, `closeSeconds` 20. |
| `fieldHunter` | `everySeconds` 15, `warnSeconds` 1.5, `skulls` 12, `gapSeconds` 0.1, `speed` 16, `skullLifeSeconds` 6. |
| `collapseWave` | The wall of light: `damagePct` 20, `startRadius` 4, `endRadius` 110, `warnSeconds` 2.5, `sweepSeconds` 4. |
| `cherubs` | `health` 16, `boltDamagePct` 20, `boltSpeed` 7.6, `boltLifeSeconds` 7, `fireMinSeconds` 2.75, `fireMaxSeconds` 4.2, `fireRange` 40, `orbitRadius` 11 and `orbitHeight` 5 (where it circles the player it is after), `spawnDistance` 10 (from the boss), `xp` 3. |
| `moths` | `health` 8, `damage` 5 (half hearts before armour; Hard makes it half as much again), `count` 2 and 1 a player, `refillSeconds` 25, `xp` 1. |

**The phases.** `phase1` to `phase7` each hold that phase's own numbers and one or two **rotations**: what the boss
throws by itself while the phase goes on. `phase1` to `phase6` also have `enabled` (default `true`): with `false` the
fight has no such phase and goes straight on to the next one that is on, with the health it has. A rotation is:

| In a rotation | |
|---|---|
| `firstSeconds`, `everyMinSeconds`, `everyMaxSeconds` | The wait before the first attack, and between one attack and the next. |
| `moves` | The attacks, in order, round and round. Any of `volley`, `latticeWall`, `haloSlash`, `rotRain`, `twinBeams`, `cometFall`, `cometFallHeavy` (one comet more), `waterPillars`, `gravityWells`, `accretionSpiral`, `haloGuillotine`, `starfall`, as often as you like; a name it doesn't know is left out (the log says so), and an empty list means no attacks. |
| `volley` | This phase's volley: `count` skulls and up to `countRandom` more, `ossifiedShare` of them breakable (0 to 1), `speed`. |
| `rotRainCircles`, `comets` | How many: `base`, and `perPlayer` more for each player, never more than `max`. |
| `cometScatter` | The Ossified skulls a comet bursts into (and up to two more). |

| Block | Besides its rotation |
|---|---|
| `phase1` | `attacks`: volley, lattice wall, halo slash, volley, rot rain, halo slash, every 4 to 5.75 seconds. |
| `phase2` | `solvedStaggerSeconds` 10, `solvedDamageMult` 1.5. The clock: `ringRadii` 9, 14, 19, 24 (always four, each at least 2 more than the one before), `height` 27 (its middle over the sea), `nodes` 3 and 1 a player, at most 8. `grabDistance` 3.2 and `keepDistance` 5.5 (how near a node your crosshair takes it, and how far away it lets go), `seatDistance` 1.4 and `snapDistance` 2.4 (how near a socket a node sits in it, and stays in it while you point there), `holdSeconds` 0.4 (how long all of them have to sit at once). `attacks`: a volley of 8 every 6.5 to 8 seconds. |
| `phase3` | `eyeDistance` 11, `eyeSize` 5 (how big the Eye is, to hit and as it is drawn), `gazeDamagePct` 25, `gazeWarnSeconds` 2 (the chime before the gaze lands), `blinkSeconds` 0.6, `spreadDegrees` 150 and `riseMinDegrees` 10 to `riseMaxDegrees` 55 (where round the boss the Eye goes), `hoverAbove` 3 (how much higher the boss holds while the Eye is open). `whileEyeOpen` and `afterEye`. |
| `phase4` | Cherubim: `cherubFirstSeconds` 6, `cherubEverySeconds` 20, `cherubsAtOnce` 2, `cherubCap` 2 and 1 a player. `attacks`. |
| `phase5` | `haloHealthPct` 25 (of `bossBaseHealth`, for each player), `haloPatienceSeconds` 90, `brokenStaggerSeconds` 3, `brokenDamageMult` 1, `bodyRange` 60, `soloBodyWaits` true (alone, the body holds its attacks while you have the Halo anchored). The Halo: `tagRange` 16, `haloHeight` 30 and `haloHeightSwing` 10, `anchoredSpeedPct` 4, `flyOutSpeed` 28, a flare every `flareMinSeconds` 8 to `flareMaxSeconds` 14 with a burst of `burstSeconds` 1 (`releaseBurstSeconds` 2 when an anchor lets go), a turn every `turnMinSeconds` 7 to `turnMaxSeconds` 17. The cherubim as in phase 4, and the Rot Tether: `tetherFirstSeconds` 8, `tetherEveryMinSeconds` 12, `tetherEveryMaxSeconds` 16, `tetherSeconds` 8, `tetherKnotHits` 2, `tetherKnotSize` 1.8 (the knot, to hit and as it is drawn), `tetherDamagePct` 4 a second, `tetherRange` 40, `tetherBreakDistance` 48. `whileHaloOut` and `afterHalo`. |
| `phase6` | The wheel: `chances` (`jackpot`, `bust`, `grace`, `rotTide`, `lowHeaven`, `mirror`, each 1: how likely a spin is to start there; at 0 a result is off the wheel and can't be nudged to either), `bustPityAfter` 2 (after that many Busts in a row a spin can't start on Bust; 0: no such mercy), `pointerHeight` 10.5, `pointerSize` 2.2 (the gold pointer, to hit and as it is drawn), `firstSpinSeconds` 5, `spinSeconds` 4, `outcomeSeconds` 15, `bustSeconds` 5, `nudgeSeconds` 0.4, `jackpotDamageMult` 2, `jackpotXpSeconds` 0.4 and `jackpotBoneSeconds` 7 (an experience orb and a bone particle this often; 0: none), `rotTideDamagePct` 5 a second, `rotTideBubbles` 4 and 1 a player, `rotTideBubbleRadius` 4, `lowHeavenGravityPct` 35, `graceRegenLevel` 2, `mirrorDistance` 14, `mirrorCopies` 2, and what a copy bursts into when it is hit: `mirrorPopSkulls` 6, `mirrorPopSpeed` 8, `mirrorPopLifeSeconds` 6. `attacks`. |
| `phase7` | `transitionSeconds` 6 and `transitionRise` 55 (becoming the Singularity: how long, and how far up toward the black hole it flies), `lastLightSeconds` 15, `guardDownDamageMult` 3, `guardDownHeight` 4. `attacks`, and `lastLight`: every move of its list once, spread over Last Light (its three timing numbers aren't used). |

What is not in the config: anything that is only looks or sound (colours, particles, the boss's gestures, the words
on the screen, which a resource pack can change), the arena itself (its sea, its sky and its border are the world's
own files), how big the Halo and the creatures are, and the small numbers of how things glide and ease into place.

**Each player: `config/metacelestial-client.json`.**

| Setting | Default | |
|---|---|---|
| `blackHoleQuality` | `MEDIUM` | `MEDIUM` and `HIGH` work the sky's hole out pixel by pixel (`HIGH` follows each ray of light further: a cleaner edge, more work for the graphics card). `LOW` is a flat drawing, for a weak graphics card. |
| `abyssFloorMode` | `PLANE` | `PLANE` draws the moving floor of lights. `TEXTURE` only uses the floor block's own animated texture, for shader packs that drop the floor. |
| `clouds` | `SKY` | `SKY`: the arena's own flat clouds, behind the black hole, their light bent round it. `VANILLA`: the game's clouds, tinted (they pass in front of the hole, unbent). `OFF`. |
| `shaderPackLight` | 13 | Only with a shader pack on: the light the fight's creatures carry, 0 to 15. Without a pack it is always 15. Lower it if the white Wither burns out under your pack. |
| `shaderPackGlow` | 0.4 | Only with a shader pack on: how brightly the Wither's eyes glow, 0.05 to 1. |
| `lightBending` | `true` | Light bends round the black holes, the portals and the Veil: what is behind them is drawn stretched toward them, and the arena's clouds are drawn out into arcs round the sky's hole. `false` leaves the picture as it is drawn (one pass over the screen less for the graphics card). |

### Shader packs

Built for Iris with BSL 10.1.8, the pack that ships with the modpack. A shader pack paints the sky itself and drops
what a mod draws there, and it replaces the game's drawing programs with its own, which know nothing of this mod's.
So with a pack on, the black hole's picture is painted into a texture of its own at the start of every frame, before
the pack begins, and then shown in the world, far off in the hole's direction, the ordinary way. Attacks, telegraphs
and the floor are drawn as they are without a pack.

A pack also lights everything its own way. The fight's creatures carry their own light, so that the arena's dark
doesn't swallow them, and BSL makes about twice as much of that light as the game does: the white Wither burnt out to
a plain white shape, its cracks and its eyes with it. So with a pack on, the creatures carry `shaderPackLight` (13 of
15), the Wither's cracks are painted on its skin instead of glowing, and its eyes glow at `shaderPackGlow` (0.4) of
their brightness. Both numbers were picked by eye under BSL.

Bent light (0.2.2) needs nothing from a pack. It takes the frame the pack has finished, with all the pack did to it,
and the depth the world was drawn with, and moves the frame's pixels. With a pack the hand is already in that frame;
it is nearer than any lens, so it is left alone like everything else in front of one.

Under another pack: if the Wither is a white blur, lower `shaderPackLight`; if it is dull, raise it. If the floor's
lights are missing, set `abyssFloorMode` to `TEXTURE`. If the hole's picture is wrong, set `blackHoleQuality` to `LOW`.
If the picture tears or smears round the hole or a portal, set `lightBending` to `false`.

### Other mods

- **Jade**: its tooltip sits at the top of the screen, where the fight's bar is, so it is hidden while the bar is up.
  The boss and the fight's other pieces (not the Dying Stars and the other adds, which are ordinary mobs) never get a
  tooltip (the boss's would show the entity's health, not the
  fight's, and a Mirror copy's would give it away).
- **JourneyMap** shows the boss and its adds on the minimap like any mob.
- **Bubble** (the pack's own mod): the two start together and each runs (0.2.5 next to Bubble 1.46.0, see *What was
  tested*). Both add to the game's `bypasses_armor` list of damage kinds, and neither replaces the other's. A fight
  with Bubble installed has not been played, and one thing in it needs a decision before it is: Bubble holds every
  group of two or more players inside its bubble (50 blocks round the middle of the group by default) in whatever
  dimension they are, and that includes the arena. Phase 5 sends a runner 80 to 130 blocks out after the Halo, and the
  geysers are 40 to 120 blocks out, so with two or more players Bubble would pull the runner back. Either Bubble
  leaves the arena alone, or its radius is raised for the fight, or `phase5HaloOrbitMin` and `phase5HaloOrbitMax` are
  set to fit inside it.

## Where it differs from the spec

The spec (`metacelestial_wither.md`) is the first design. Since 0.2.0 these are different on purpose, by its author's
notes after the first playtest:

- **Phase 2** is the drag-by-looking Orrery, not rings turned by hitting rune nodes, and there are no guide stars in
  the sky.
- **Phase 3** is the Watching Eye, not the facet shield.
- **The boss** is the game's Wither model in a white remix, not a model of its own.
- **Metastellar Collapse, the wall of light and the Dying Stars** are new.
- **The skulls** are the game's two wither skulls in outlines (0.2.4), not a bone-white one cracked with gold and a
  black one with a magenta rim. Gold and magenta still mean what the spec says: break it, or dodge it.
- **The black hole** is much bigger than the spec's, and shrinks at the end.
- **7000 health**, not 3000 (0.2.5).
- **The hits** are harder than the spec's first numbers (0.2.5): an Ossified skull takes 22% and a Void one 28%, not
  about 12% and 20%. See *New in 0.2.5*.

One of those notes is not in yet: that failing a task could instead bring a sure bad result of the pack's wheel. The
wheel belongs to the Bubble mod, which this mod doesn't talk to; a failed task brings the wall of light and the debuff.

And these were different before:

- **Clouds.** The spec asks for vanilla clouds. Vanilla clouds are drawn after the sky, so they covered the black hole.
  By default the mod draws the same cloud map itself, flat, behind the hole and parted round its dark middle; in phase
  7 it turns round the hole. `clouds: VANILLA` gives the spec's version.
- **The floor's lights are drawn on the water's surface**, placed where you would see them through it. Vanilla water is
  too murky for anything under it to glow. With a shader pack they are drawn on the floor itself.
- **The black hole's light is bent in two steps.** Its picture follows light round the hole, so the far side of its
  disk arches over the top. Three things in the picture are not as light would have it: that arch is pulled in onto
  the rim of the dark middle, where light alone would leave it standing clear; round the hole the disk is filled in as
  far as the rim, where light alone would leave a dark gap; and the light is squeezed, direction by direction, until
  its outline is a circle over the hole and a parabola out to each tip (0.2.3), where light alone gives an outline
  with a bulge in it. Then the finished frame is bent round the hole (*Bent light*, 0.2.2), which crowds the stars in
  to the rim too. That second step is an effect, not a calculation: it pulls by an amount picked by eye. It bends
  only the sky; the sea, the arena and whoever is in it are in front of the hole.
- **The clouds' light is bent in their own drawing**, not by that second step (0.2.3). The cloud behind the hole is
  not in the frame, so no moving of the frame's pixels could bring it out; the cloud sheet is drawn with each point
  showing the cloud its light came from. The rule is the one for light passing something heavy (twice as far from the
  hole, half as much turned), let go of far from the hole so that the far sky is left alone; how strong it is was
  picked by eye.
- **Sounds** are vanilla sounds, repitched. The "glass-water" footstep is an amethyst step with a water drop under it,
  not a recorded sound.
- **The way in** comes to rest 1.6 blocks off the ground (the spec says about 2), so you walk into it without jumping.
- **The Metacelestial Heart** is a trophy without a use; the spec leaves the reward open.
- **Debug commands** `freeze`, `hp`, `stars`, `punish` and `collapse` are extra.

## What was tested

By scripted runs of the development client (NeoForge 21.1.267): a script types the commands, aims the player's view,
holds keys and takes screenshots; the logs were read and the screenshots looked at one by one. Nobody has played it
yet. Everything below was run with 0.2.0 unless it names a later version, and the game's window was never in focus.

With only this mod and GeckoLib, in singleplayer:

- **Winning, the whole way**: Nether Star on a dragon egg, the Wither ritual, walking into the singularity, the
  entrance, a lethal hit (Fallen Star, back up after 5 seconds), Last Light, the death, the advancement, picking the
  egg up from the ring, the portal home with the egg in the inventory. The phases in between were skipped with
  `/metacelestial phase` and `hp`.
- **Losing**: a Fallen Star, then a second death, respawn in the overworld. 30 seconds later the fight was lost, the
  singularity had closed and the egg lay where it had been.
- **The Orrery** was solved by looking and nothing else: each of the four nodes was led round its ring into its
  socket, the bar went 0, a quarter, a half, full, the shield broke, and phase 3 began by itself when the stagger was
  over.
- **The Eye**: each hit by the player it was looking at added an eighth to its bar, and it moved after each.
- **Metastellar Collapse**: standing in the wall of light gave it. Maximum health went 20, 18, 16 and was 20 again the
  moment the effect was cleared; given by command for 12 seconds it ran out by itself and the maximum came back.
  Diving under the wall: nothing.
- **Dying Stars**: among three of them, in survival with natural regeneration off, the player lost 2 at a time and
  never more than one hit a second. Dived, no hit in four seconds while they wandered above; back up, they came again.
  Swimming up with the jump key held puts you back on your feet on the surface.
- **A pause**: the window lost focus in the middle of an attack's warning and the game paused itself for 151 of the
  next 160 ticks. The fight's clock and the warning stood still with it, and both went on from where they were.
- **Looked at**: every phase, the white Wither from close up with its cracks at 65, 50, 35, 20 and 5% health, the
  rings in each phase, a Dying Star and its white sword, a Fallen Cherub flying with its wings, the sea floor from
  above and from under water, the black hole at the start, shrunk in phase 7 and nearly gone after the death. Two
  pictures three ticks apart show the clouds standing still in the calm and jumping east just after a phase turns.

Two players, on a dedicated server (the development server on this machine and two development clients joined to
it, so every packet is really sent; the second player's script waits for words the first one says in chat):

- The counts that go by player: 9000 health, four Dying Stars to a pack, five Orrery nodes, eleven hits for the Eye.
- **The last to point has the node.** Player 2 pointed at a node: it was theirs. Player 1 pointed at the same node
  afterwards, with player 2 still pointing: it was player 1's, who led it into its socket. Player 2 looked away,
  came back and dragged it out of the socket again while player 1 was still pointing at it. Then they solved it
  together, three nodes and two.
- **The Eye took turns.** A hit by the player it was not looking at added nothing. Hits by the watched player added
  an eleventh each, and its gaze went from one to the other and back. When nobody hit it for eight seconds it moved
  on by itself with nothing added.
- **A teammate's revive**: a lethal hit made player 1 a Fallen Star (still two players for the boss's health),
  player 2 touched the star, and player 1 stood up with 8 of 20 health.
- The end: "2 fought", and both got the advancement.
- With one player on the server, the whole way again: the ritual in the overworld, the singularity, all seven phases,
  the menu opening by itself when the window loses focus while nothing pauses, a Fallen Star and its return, a Nova,
  Last Light, the death, the loot, the portal home.
- The server logged no error and kicked nobody.

With other mods next to it (singleplayer, one tour: the Orrery by looking, the Eye, the wall and Collapse, Dying
Stars, diving and coming back up, a cherub, the later phases, the end):

- **Sodium 0.8.13 and Iris 1.8.14, no shader pack**: everything as above, and it looks the same.
- **The fight set with BSL 10.1.8 on** (what `make-test-instance.py --fight --shader BSL` picks, without the Aether,
  whose bundled Accessories mod can't start in a development client: 45 mods, among them Distant Horizons, the culling
  mods, JourneyMap, TACZ, Apotheosis, Cataclysm, Mekanism and the ragdoll mods): everything as above. The black hole
  is the painted one (see *Shader packs*); its dark middle takes the tint of the pack's night sky instead of being
  pure black. The Wither is white, its eyes magenta, and its cracks show at 50, 35, 20 and 5% health. No error comes
  from this mod.
- **Sodium, Iris and BSL alone**, the Wither from close up at 100, 65, 50, 35, 20 and 5% health: whole at first, then
  more cracked at every step, as without a pack.

The built jar, outside the development client: a Prism Launcher profile made by `make-test-instance.py --fight
--shader BSL` (the 0.2.0 jar next to 47 mods of the pack, the Aether among them, BSL on). Its game was started with
the launcher's own libraries and arguments, offline, into a copy of the test world:

- The game found the jar and every mod of the profile, was in the world after 28 seconds, ran for 30 seconds in the
  arena with the black hole drawn under BSL, and closed when asked. No crash report, and no error from this mod.
- It was started from a script, not from the launcher's own window: the launcher was in use. 0.1.0 was started from
  the launcher itself, and the profile is made the same way.

0.2.1 is that build with the black hole changed (see *New in 0.2.1*). With 0.2.1 only these were run again:

- **The whole way in singleplayer**, with only this mod: the ritual, the boss coming down out of the hole (which is
  lower now), the fight, the death, the portal home. No error in the log.
- **The hole looked at from nine places** (as you arrive, looking up at it, level with the sea, from the water line,
  its top, to each side, from under water, and shrunk in phase 7), with only this mod and with Sodium, Iris and BSL:
  the sea cuts off its foot, the arch lies along the top of the dark middle, and under BSL it is the painted one.
  From under water it is a dim outline through the surface without a pack, and can't be seen at all under BSL.

The runs above were not repeated with it, and the built jar was not started again outside the development client.

0.2.2 is 0.2.1 with the black hole filled in and lowered, and with bent light (see *New in 0.2.2*). With 0.2.2 these
were run, each once with only this mod and once with Sodium, Iris and BSL 10.1.8:

- **The lens of `/metabend`** in front of a brick wall in the overworld, with a gold pillar standing between the
  player and the lens: pull, push, twist and ripples each bend the wall; the pillar, the hand, the hotbar and the
  chat are not bent; from the side the lens stays where it was hung; `/metabend off` leaves the picture as it was.
- **The sky's hole** with the bending off and on, from the places of the 0.2.1 run: the disk meets the rim all the
  way round, the horizon cuts through the dark middle, and with the bending on the picture has no streaks at the
  screen's edge and no kink in the horizon. The boss, its cherubs and the player in front of the hole are not bent.
- **Phase 7** with the bending off and on: without a pack the horizon behind the Veil rises toward it, also where
  the Veil stands in front of the sky's hole and two lenses overlap. Under BSL the sea is too dark to see that;
  nothing in the picture is torn.
- **The whole way in singleplayer**: the ritual and the way in (bent), the boss coming out of the lowered hole, the
  fight, the death, the way out (bent), home. No error in the log.

- **The built jar** in the Prism profile of the 0.2.0 run, next to 47 other mods with Iris and BSL on, started
  straight from Java as before: into a world, 25 seconds, closed. The game lists it as 0.2.2 and no error in the log
  names it. That world is the overworld, so this run shows the jar loads, not the bending.

Not run with 0.2.2: two players on a server, and the fight next to the pack's other mods. Not looked at: the bending
while the picture moves (these were still pictures), what it costs in frames, and any pack other than BSL. The big
implosions were not caught in a picture; they use the same lens as `/metabend`.

0.2.3 is 0.2.2 with the hole's outline redrawn, its clouds bent, and hearts for Metastellar Collapse (see *New in
0.2.3*). With 0.2.3 these were run, each once with only this mod and once with Sodium, Iris and BSL 10.1.8:

- **The sky's hole** from ten places (as you arrive, looking up at it, its top, straight overhead, to each side, up
  and to each side, level with the sea, with your back to it), then with the boss in front of it and shrunk in
  phase 7: the light narrows from the hole to each tip in one sweep with no shoulder in it, and the band across the
  front runs through the rim and down to the sea with no bright line and no kink. What is left there is the edge of
  the dark middle, showing faintly through the dim outer part of the band.
- **The clouds**: near the hole they are drawn out into arcs along its arch, farther out they are the usual squares,
  and with your back to the hole they are as they were. With `lightBending` off (two of the places again) they are
  straight everywhere. Under BSL they are dim, and bent the same.
- **The hearts**, in survival, standing on the sea: red before; black with the orange-to-white rim while the debuff
  is on, a half heart among them; paler for the blink after a hit; still the debuff's hearts with Wither on as well;
  absorption hearts gold; red again the moment the effects are cleared.
- **The whole way in singleplayer**: the ritual, the way in, the fight, the death, the way out, home. No error in the
  log.

With only this mod, the development dedicated server was started and listed 0.2.3: the hearts are added to a part of
the game a server doesn't have, and it has to start without it.

The built jar was started once in the Prism profile of the 0.2.0 run, next to 47 other mods with Iris and BSL on,
straight from Java as before: into a world, 25 seconds, closed. The game lists it as 0.2.3 and no error in the log
names it. That world is the overworld, so this run shows the jar loads, not the arena.

Not run with 0.2.3: two players on a server, the fight next to the pack's other mods, a hardcore world (the debuff's
hearts are the same four pictures there), and any pack other than BSL. Not looked at: the hole and the clouds while
the picture moves (these were still pictures), and what the clouds' web costs in frames.

0.2.4 is 0.2.3 with the game's own looks back on the skulls and the Dying Stars, and the skulls' outline (see *New in
0.2.4*). With 0.2.4 these were run, each once with only this mod and once with Sodium, Iris and BSL 10.1.8:

- **Skulls hung still in the air**, two of each kind, two of them turned and tilted, and a comet: seen from 5 blocks,
  from the side, from 19 and from 39 blocks, against the dark half of the sky and in front of the black hole. The pale
  ones have a gold outline and the black ones a magenta one, the same width all the way round and turned with the
  skull; at 39 blocks the outline is a pixel wide and still tells the two apart. Under BSL the outlines glow and the
  pale skull is greyer.
- **The boss's own skulls**: a volley in phase 1, the wall of skulls coming and passing the player, the comets'
  scatter in phase 4. One that reaches the camera shows no outline: it is left out when a skull is within about its
  own width of the eye, where the shell would fill the screen with its colour.
- **Dying Stars**, called by command: black wither skeletons with grey stone swords, from above, from beside one, and
  crowding the player in third person.

With only this mod, the whole way in singleplayer was run again (no error in the log), and the development dedicated
server was started and listed 0.2.4. The built jar was started once in the Prism profile of the 0.2.0 run, next to 47
other mods with Iris and BSL on, straight from Java as before: into the overworld, 25 seconds, closed; the game lists
it as 0.2.4 and no error in the log names it.

Not run with 0.2.4: two players on a server, the fight next to the pack's other mods, any pack other than BSL, and a
resource pack that repaints the Wither's skulls. Not looked at: the outlines while the skulls fly (these were still
pictures).

0.2.5 is 0.2.4 with more health, harder weak hits and all the fight's numbers in the config (see *New in 0.2.5*). The
attack code was rewritten to read its numbers from the config, so these were run, all with only this mod unless said:

- **Startup.** The development dedicated server started and listed 0.2.5, and so did the development client.
- **The config file.** A 0.2.4 file was there at the first start: it came back with the new settings added, 7000
  health and 8 for a Dying Star's hit in place of the old defaults. Then the file was spoilt on purpose (a health of
  6000, one setting deleted from inside a block, a whole block deleted, a word where a number belongs, a move name
  that doesn't exist, a setting nobody knows): the 6000 was kept, everything missing or wrong came back as its
  default, the unknown move was left out with a line in the log, and the unknown setting was dropped.
- **The whole way in singleplayer** once more, from the ritual to the way out: no error in the log.
- **Every attack once**: a fight held in each phase for 25 to 40 seconds, in survival with Resistance V so that the
  hits land and nothing dies, with the Dying Stars, the wall of light, the Eye open and shut, the Halo out and
  broken, all six results of the wheel, a Nova, `/metacelestial reload` in the middle of phase 7, Last Light and the
  death. 5 minutes 37 of fight, no error in the log, and the fight never stopped itself.
- **Next to Bubble.** The built jar was started once in the Prism profile of the 0.2.0 run with Bubble 1.46.0 (the
  pack's jar) added, next to 47 other mods with Iris and BSL on, straight from Java as before: into the overworld
  after 39 seconds, 25 seconds there, closed. The game lists both mods, Bubble logs that it is ready, there is no
  crash report, and no error in the log names either mod.

Not run with 0.2.5: a fight with Bubble installed (see *Other mods*), two players on a server, and any shader pack
in a fight. Not judged at all: whether the new numbers are right. Nobody has taken a hit from them in a real fight;
they are in the config to be changed.

0.2.6 is 0.2.5 with the rest of the fight's numbers in the config, a command to change them, and a server that sends
them to its players (see *New in 0.2.6*). Nearly every file of the fight was changed to read its numbers from the
config, so these were run, all with only this mod unless said:

- **Startup.** The development dedicated server started and listed 0.2.6, and so did the development client.
- **The config file.** A 0.2.5 file was there at the first start: it came back with the new settings added at their
  defaults and nothing else changed. A file with a comma taken out of it was kept as `metacelestial.json.bad`, a new
  one was made with the defaults, the log said where the mistake was, and the server started.
- **`config get` and `config set`**, typed while a fight ran: a number, a switch, a word where a number belongs
  (refused), a size of 99 (stored as 4, the limit, and the command said it wasn't what was typed), a setting nobody
  knows (refused), a list of moves with a wrong name in it (the wrong one left out, with a line in the log), and
  two rings where the Orrery needs four (the old list kept, and the command said so).
- **Phases off.** With phases 2 and 4 off and 9000 health the fight went 1, 3, 5, 6, 7 by itself: phase 3 began at
  85%, phase 5 at 65% with its floor at 35%, and the end came after a transformation set to 3 seconds and a death
  set to 4.
- **Rewards.** With the list set to two Nether Stars for each fighter, 70 diamonds, an item that doesn't exist and a
  line that isn't an item: the egg, one heart, the two stars and the diamonds (64 and 6) lay on the ring, and the log
  named the two entries it left out.
- **Sizes**, in pictures: the boss at 1.5 and at 0.6 (changed in the middle of a Mirror; its copies changed with
  it), bigger skulls with their outlines, the Orrery with rings 6 to 18 and then at its usual size again while it
  ran (rings, nodes and sockets moved together), the Eye at 2 and then at 5, the wheel's pointer at 4.
- **Other settings away from their defaults**: seven Orrery nodes for one player; five Dying Stars called for one
  player; no Nova in 24 seconds of phase 4 with the Nova off and its meter set to 10 seconds; the Halo 16 to 20
  blocks up and 20 to 24 out; geysers 10 to 20 blocks from the boss; the boss floating 12 up; four Mirror copies;
  alone, two revives after 2 seconds each with 16 of 20 health, and a hit inside a 6 second shield that did nothing.
- **The whole way in singleplayer** once more, from the ritual to the way out, with an untouched file: no error in
  the log.
- **Every attack once** with an untouched file, as for 0.2.5: 5 minutes 37 of fight, no error in the log, and the fight
  never stopped itself.
- **A server's settings reach a player.** On the development dedicated server (so every packet is really sent),
  with a second client whose own file held the defaults: the settings arrived when it joined and after each of the
  twelve changes typed there, and its pictures show the server's Orrery (rings 6 to 18) and the server's Eye (2
  blocks big), not its own file's. No error in either log.
- **Next to Bubble.** The built jar was started once in the Prism profile of the 0.2.0 run with Bubble 1.46.0, next
  to 47 other mods, straight from Java as before: into the overworld after 41 seconds, 25 seconds there, closed. The
  game lists both mods, Bubble logs that it is ready, the settings arrived in the player's game, there is no crash
  report, and no error in the log names either mod.

Found by these runs and fixed before this build: the Eye, the wheel's pointer and a tether's knot were only bigger
or smaller to hit, and drawn as before; `config set` with a list it couldn't use stored the default without a word;
the Mirror's copies kept their size when `bossScale` changed.

Not run with 0.2.6: a fight with Bubble installed, two players at once, a player with an older build joining a
0.2.6 server, any shader pack in a fight, and most of the new settings at anything but their defaults: about thirty
of the 118 were changed in the runs above; the rest were only read at their defaults, where the fixed numbers used
to stand. Not judged at all: what any of them should be.


Found by these runs and fixed before this build: you couldn't take a node on the next ring while still near the one
you held; a pack of Dying Stars could kill an unarmoured player in seconds (now one hit a second from the lot); their
hit was half as much again on Hard, which a hardcore world always is (now the same on every difficulty); a Fallen
Star whose game mode was changed by a command counted as two players; under BSL the Wither burnt out to plain white
and its cracks couldn't be seen (see *Shader packs*).

One thing these runs showed that is left as it is: the ritual also works inside the arena. Build a Wither next to
the egg there and the fight starts again in place; the way out still leads to where you respawn.

Not tested yet: a fight by a person, more than two players at once, the pack's whole mod list with this build (0.1.0
was run with 109 of them; 0.2.0 with the 45 above), and balance. The numbers in the config are first guesses and have
never met a real build.

## Building

`python get-libs.py` once (GeckoLib and Jade into `libs/`; Jade is only needed to compile), then `gradlew build`.
NeoForge's tools need Java 21; see `gradle.properties` if Gradle can't find one.

`tools/make_assets.py` writes every texture, model and animation the mod ships (it needs Python with NumPy and
Pillow). Run it after changing it; the files it writes are committed.

The boss's white skin, the Dying Stars', the cherubs' wings, the cracks and the sea floor's lights are not shipped:
the game makes them when it loads its resources, out of its own pictures (`client/Remix.java`), so nothing of Mojang's
is in this mod and a resource pack that repaints the Wither repaints the boss too. The sky's black hole is a shader,
`assets/metacelestial/shaders/core/black_hole.fsh`; how it works is written at its top.
