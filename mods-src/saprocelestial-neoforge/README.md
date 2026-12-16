# The Saprocelestial Wither (NeoForge 1.21.1)

A raid boss in seven phases, in its own mod (`saprocelestial`). You summon it with a dragon egg, a Nether Star and a
Wither, and fight it on a walkable sea under a black hole. It is built for a team with guns, elytra and odd builds, but
one player can finish it.

It needs GeckoLib (already in the pack) and nothing else. It does not need Bubble or the pack's server, so it can be
tried alone in singleplayer. Built for NeoForge 21.1.267.

**Status: 0.1.0, first playable build.** Everything in the design spec is in and runs from the summoning to the way
out. It has been checked by scripted runs in a development client and by a start in the real launcher (see *What was
tested*), not yet by people playing it, and it is not in `pack/` yet.

## Try it alone

The pack can't be played without its server, so there is a script that makes a second Prism Launcher instance with a
copy of the pack's mods (without Bubble and AutoModpack) plus this mod:

```
cd mods-src/saprocelestial-neoforge
python get-libs.py                  (once: fetches GeckoLib and Jade for the build)
gradlew build                       (the jar goes to build/libs)
python make-test-instance.py        (makes or updates the instance "SaprocelestialTest")
```

Then start **SaprocelestialTest** in Prism Launcher and make a creative world with cheats on. Run the script again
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
| `/saprocelestial tp` | Go to the arena without starting anything (again: go home). |
| `/saprocelestial spawn` | The boss appears in front of you. |
| `/saprocelestial phase 1-7` | Jump to a phase. |
| `/saprocelestial gate solve` | Finish the current phase's task (orrery, facets, halo). |
| `/saprocelestial hp 0-100` | Set the boss's health in percent. It stops at the phase's floor, as damage does. |
| `/saprocelestial nova` | Force the Nova. |
| `/saprocelestial wheel jackpot\|bust\|grace\|rot_tide\|low_heaven\|mirror` | Force a phase 6 result. |
| `/saprocelestial veil on\|off` | The Horizon Veil (phase 7). |
| `/saprocelestial freeze` | The boss stops where it is and does nothing; again to go on. |
| `/saprocelestial boneparticles <count>` | Give bone particles. |
| `/saprocelestial quality low\|med\|high` | Your own graphics tier. |
| `/saprocelestial status` | What the fight is doing. |
| `/saprocelestial reset` | End the fight and forget it. |

All of them need operator rights.

## Summoning

1. **The egg.** Right-click a placed dragon egg while holding a Nether Star. The star is used up and the egg becomes a
   **Saprocelestial Dragon Egg**: bone white, gold veins, rings turning round it. It doesn't teleport; mine it to pick
   it up.
2. **The ritual.** Build a Wither within 5 blocks of that egg. While the Wither is still charging up, the egg lifts
   off, dives into its middle head, a force field closes round it, it rises and collapses. The Wither never fights: no
   boss bar, no explosion, no drops.
3. **The singularity.** A black sphere is left where the Wither was. It sinks until its underside is head-high. Walk
   in under it to go to the arena. It stays while the fight goes on. If nobody goes in for 5 minutes, or the fight is
   lost, it closes and gives the egg back (the Nether Star is the price).

## The arena

`saprocelestial:the_drowned_heaven`: a flat sea 50,000 blocks across, always night, under a giant black hole in the
southern sky.

- **You walk on the water.** Its top is solid from above for anything alive. **Sneak to sink**, swim as usual, come back
  up through it from below. Items and bullets go through. Landing on it never hurts. Steps on it chime and leave
  ripples.
- **Blocks can be placed on the water** (a crafting table, for one).
- **The floor** under the sea is a field of stars that slide against each other as you move. It glows under the boss
  and under attacks that are about to land.
- **Halo Geysers**: mint rings on the water. Step in or fly through one and it throws you about 40 blocks up, with a
  moment of slow falling to open an elytra.
- Leaving: the way out is the portal the boss leaves when it dies. `/saprocelestial tp` also takes you home.

## The fight

- **Health** is 3000 for one player, plus 80% of that for each player after the first. It is worked out again when
  someone arrives or leaves; the bar doesn't jump.
- **Gates.** Each phase has a floor the health can't go below until the phase's task is done (the gold mark on the
  bar). A build that does absurd damage finishes phases fast but can't skip them.
- **Damage to you** is a share of your own maximum health, so it means the same to every build. Anything that takes a
  big piece is drawn on the water at least a second and a half before it lands.
- **Nothing forces melee.** The only thing that stops bullets is the Horizon Veil in the last phase, and there are two
  ways through it without a sword.
- **Leash.** If nobody is within 128 blocks for 10 seconds, the boss heals to the start of the phase and the phase's
  task starts over.

| Phase | Health | What to do |
|---|---|---|
| 1 Halo Descent | 100% to 85% | The tutorial: skull volleys, a wall of skulls to shoot a gap in, a ring to jump, rain to step out of. |
| 2 The Orrery | gate at 85% | Three rings lock round the boss as a clock face, seen from the north. Three stars round the sky's black hole show where each ring's notch must point (nearest star: inner ring). Hit a rune node to turn its ring one step toward the side you hit. All three locked: the shield breaks and the boss is staggered. |
| 3 Binary Stars | 85% to 65% | A crystal shield of facets. Hitting one charges it for 2 seconds (6 alone). Two opposite facets charged together shatter. About 70% gone and the shield breaks. |
| 4 Tidefall | 65% to 50% | All movement: gravity wells, water pillars, comets from the sky that burst into rings of Ossified skulls. |
| 5 Sundered Halo | gate at 50%, then to 35% | The Halo flies off and circles 80 to 130 blocks out. Hit it from within 16 blocks to anchor it for 8 seconds (12 alone); then anyone can shoot it. The body can't be hurt until the Halo breaks. |
| 6 Wheel of Heaven | 35% to 20% | A wheel spins every 25 seconds. Hitting the gold pointer while it spins moves the result one on. Jackpot, Bust (a small Nova), Grace, Rot Tide (the water hurts), Low Heaven (low gravity), Mirror (three bosses; the real one stirs the water under it). |
| 7 Singularity | 20% to 0 | The boss eats the sky's black hole and comes back inside the **Horizon Veil**, which devours ranged damage (a projectile, or any hit from more than 5 blocks). Shoot from inside an Inversion Field, or overload the Veil: it banks what it devours, and at 25% of the phase's health it implodes and is down for 8 seconds. At 5%: **Last Light**, 15 seconds to survive, then its guard is down for good. |

### Skulls and bone particles

- **Ossified skulls** are bone white with gold cracks. One hit of anything breaks them, and a broken one can drop a
  **Nucleophilic Bone Particle** (40%). The particle drifts up toward the black hole and is gone after 25 seconds.
- **Void skulls** are black with a magenta rim. Shots go through them. Dodge them.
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
you get one for the whole fight, and it happens by itself after 5 seconds. Off with `reviveEnabled`.

### The end

The boss leaves a portal home inside a ring of bedrock, a **Saprocelestial Heart** for each fighter (a trophy for now:
it does nothing yet), the egg, experience, and the advancement **Event Horizon**. The egg and the hearts hang over the
north side of the ring; take them before you step into the portal. The portal takes you to where you respawn (your
bed, or the world spawn), as the End's does, not back to the place you built the Wither. If everyone is dead or gone for 30 seconds the
fight is lost and the egg comes back at the overworld portal.

## Settings

**Server: `config/saprocelestial.json`** (made on first start; times in seconds, distances in blocks).

| Setting | Default | |
|---|---|---|
| `bossBaseHealth` | 3000 | Health for one player. |
| `bossPartyScaling` | 0.8 | Extra health per further player, as a share of the base. |
| `bossLeashRadius`, `bossLeashSeconds` | 128, 10 | The leash. |
| `damageScale` | 1.0 | Multiplies everything the boss does to players. |
| `damageFloor` | 4 | The least a hit does, in half hearts. |
| `boneParticleDropChance` | 0.40 | |
| `boneParticleLifetimeSeconds`, `boneParticleDriftSpeed` | 25, 0.4 | |
| `nucleoagglomerateRadius`, `nucleoagglomerateSeconds` | 14, 40 | The big Inversion Field. |
| `anomalyRadius`, `anomalySeconds` | 5, 10 | The small one. |
| `veilRadius`, `veilRangedDistance` | 8, 5 | The Horizon Veil, and how far away a hit counts as ranged. |
| `veilOverloadPct`, `veilBankDecayPerSecond` | 25, 0.10 | Overload. |
| `geyserCount`, `geyserLaunchHeight`, `geyserCooldownSeconds` | 6, 40, 8 | |
| `novaMeterSeconds`, `novaChargeSeconds`, `novaRadius`, `novaStaggerThresholdPct` | 90, 6, 200, 8 | The Nova. |
| `phase2ScrambleSeconds` | 20 | How often an unlocked orrery ring is scrambled. |
| `phase3FacetWindowSeconds`, `phase3FacetWindowSoloSeconds` | 2, 6 | How long a facet stays charged. |
| `phase5HaloOrbitMin`, `phase5HaloOrbitMax`, `phase5HaloSpeed`, `phase5HaloBurstSpeed` | 80, 130, 10, 16 | The Halo's flight. |
| `phase5AnchorSeconds`, `phase5AnchorSoloSeconds` | 8, 12 | |
| `phase6SpinInterval` | 25 | |
| `reviveEnabled`, `reviveWindowSeconds` | true, 20 | Fallen Stars. |
| `portalIdleSeconds` | 300 | The overworld portal closes if nobody enters. |
| `wipeSeconds` | 30 | Everyone dead or gone this long: the fight is lost. |

**Each player: `config/saprocelestial-client.json`.**

| Setting | Default | |
|---|---|---|
| `blackHoleQuality` | `MEDIUM` | `LOW`, `MEDIUM` or `HIGH`. With a shader pack on it is always `LOW`. |
| `abyssFloorMode` | `PLANE` | `PLANE` draws the moving star floor. `TEXTURE` only uses the floor block's own animated texture, for shader packs that drop the floor. |
| `clouds` | `SKY` | `SKY`: the arena's own flat clouds, behind the black hole. `VANILLA`: the game's clouds, tinted (they pass in front of the hole). `OFF`. |

### Shader packs

Checked with Iris and BSL 10.1.8, the pack that ships with the modpack. A shader pack paints the sky itself and drops
what a mod draws there, so with one on the mod draws the black hole and the Orrery's guide stars in the world, far off
in the same direction. Attacks, telegraphs, the floor and the boss look as they do without a pack.

Two things are different with a pack on: the hole's quality is always `LOW`, and under BSL the dark middle of the hole
takes the pack's sky colour, so the hole reads as its bright ring and disk and not as a black circle. If the floor's
stars are missing under another pack, set `abyssFloorMode` to `TEXTURE`.

### Other mods

- **Jade**: its tooltip sits at the top of the screen, where the fight's bar is, so it is hidden while the bar is up.
  The boss and the fight's other pieces never get a tooltip (the boss's would show the entity's health, not the
  fight's, and a Mirror copy's would give it away).
- **JourneyMap** shows the boss and its adds on the minimap like any mob.

## Where it differs from the spec

- **Clouds.** The spec asks for vanilla clouds. Vanilla clouds are drawn after the sky, so they covered the black hole.
  By default the mod draws the same cloud map itself, flat, behind the hole and parted round it; in phase 7 it turns
  round the hole. `clouds: VANILLA` gives the spec's version.
- **The floor's stars are drawn on the water's surface**, placed where you would see them through it. Vanilla water is
  too murky for anything under it to glow. With a shader pack they are drawn on the floor itself.
- **Black hole tiers.** `HIGH` is a finer `MEDIUM` with a second halo. The spec's real screen-space lensing (bending
  what is behind the hole) is not done yet. Nothing reads the screen back, so every tier works with every graphics
  setting.
- **The sky's hole** is 40 degrees up (the spec says about 35), so the orrery's stars clear the horizon.
- **Sounds** are vanilla sounds, repitched. The "glass-water" footstep is an amethyst step with a water drop under it,
  not a recorded sound.
- **The way in** comes to rest 1.6 blocks off the ground (the spec says about 2), so you walk into it without jumping.
- **The Saprocelestial Heart** is a trophy without a use; the spec leaves the reward open.
- **Debug commands** `freeze` and `hp` are extra.

## What was tested

By scripted runs of the development client (NeoForge 21.1.267): a script types the commands, walks the player and
takes screenshots; the logs were read and the screenshots looked at one by one. Nobody has played it yet.

With only this mod and GeckoLib, in singleplayer:

- **Winning, the whole way**: Nether Star on a dragon egg, the Wither ritual, walking into the singularity, the
  entrance, a lethal hit (Fallen Star, back up after 5 seconds), Last Light, the death, the advancement, picking the
  egg up from the ring, the portal home. Back in the overworld the egg was in the inventory and the fight was over.
  The phases in between were skipped with `/saprocelestial phase` and `hp`.
- **Losing**: a Fallen Star, then a second death, respawn in the overworld. 30 seconds later the fight was lost, the
  singularity had closed and the egg lay where it had been.
- Each of the seven phases was entered and looked at: the orrery with its guide stars, the facet shield, Tidefall's
  wells, pillars and comets, the Sundered Halo, the wheel (Mirror, Rot Tide, Jackpot, Bust), the Horizon Veil, a
  forced Nova, Last Light.
- The arena (sky, black hole, clouds, the floor from above and from under water), the boss from every side, and the
  ripples of footsteps on the sea.

On a dedicated server (the development server on this machine, one player joined to it, so every packet is really
sent):

- The server starts with the mod; recipes, advancements and the dimension load without errors.
- The whole way again: ritual, singularity, all seven phases, a Fallen Star and its return, a Nova, Last Light, the
  death, the loot, the portal home. Nothing failed to arrive, and the server logged no error and no kick.

With the game's window not in focus:

- In singleplayer the game pauses when its window loses focus, and the fight's clock stops with it. A pause in the
  middle of three 5-second warnings on the water left them where they were (15 of 100 ticks before, 30 after eight
  seconds away), and they landed on time.
- On a server nothing pauses: the menu opened by itself, the fight went on behind it and the warnings kept time.
- The whole way through, winning, with the window unfocused from the first tick to the last, in singleplayer and on
  the server.

With other mods next to it:

- Sodium 0.8.13 and Iris 1.8.14, no shader pack: looks the same, no errors.
- The same with BSL 10.1.8: see *Shader packs*.
- **The pack's mods** (109 of them: everything in the pack but Bubble and AutoModpack, which need the pack's server,
  and the Aether, whose bundled Accessories mod can't start in a development client): the tour of the arena and the
  phases, and the whole way through, winning. No errors. JourneyMap draws the boss on its minimap, and Advancement
  Plaques shows *Event Horizon* as a plaque.
- **The fight set with BSL on** (what `make-test-instance.py --fight --shader BSL` picks, without the Aether: 45 mods,
  among them Distant Horizons, the culling mods, JourneyMap, TACZ, Apotheosis, Cataclysm, Mekanism and the ragdoll
  mods): the tour and the whole way through again, winning. Everything draws as in *Shader packs*, and no error comes
  from this mod.

In the real launcher (Prism Launcher, the instance `make-test-instance.py` makes: the built jar next to the 111 pack
mods it copies, the Aether and Jade included):

- The game starts and Jade loads the mod's plugin.
- A copy of the development world loads with the player standing in the Drowned Heaven. After 20 seconds there the
  game was closed: the world saved and the game ended normally. No crash and no error from this mod.
- Nothing was fought there. This only shows that the built jar loads and runs next to everything else.

Not tested yet: a fight by a person, more than one player at once, a shader pack in the real launcher (the launcher
run above had shaders off; an instance made with `--fight` was only checked for missing dependencies), and balance.
The numbers in the config are the spec's and have never met a real build.

## Building

`python get-libs.py` once (GeckoLib and Jade into `libs/`; Jade is only needed to compile), then `gradlew build`.
NeoForge's tools need Java 21; see `gradle.properties` if Gradle can't find one.

`tools/make_assets.py` writes every texture, model and animation of the mod (it needs Python with NumPy and Pillow).
Run it after changing it; the files it writes are committed.
