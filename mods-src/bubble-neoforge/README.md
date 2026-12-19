# Bubble for NeoForge (1.21.1)

The NeoForge version of Bubble (`../bubble` is the Fabric one). It does the same things and talks to clients the same
way; only the loader hooks are different. Built for NeoForge 21.1.267 (the MoonahBubbleHC Prism instance).

Everyone on the server is tied together inside one bubble, one death can end the run, and there's a shop.

## The bubble

- **Center:** the median position of all players (one runaway can't drag it).
- **Shape:** **Ring** (default) limits how far apart you can be across. **Sphere** also limits up and down, so nobody
  can go caving 100 blocks below everyone else.
- **Edge:** step past the radius (2-500 blocks, 50 by default) and either
  - **Pull** (teleport, the default): you're teleported to the nearest player who is inside,
  - **Push:** you're nudged back toward the group. If you're stuck (in a wall, boxed in, or just not getting any closer)
    for about 4 seconds (2.5 in a wall), you're teleported instead. Anyone more than 24 blocks past the edge is teleported too, or
  - **Wrap** (bubble wrap, like screen wrap): out one side, back in the other. You come in on the opposite side of the
    bubble, a couple of blocks inside the edge, at the open spot nearest your own height, still facing and moving the
    same way. On foot you land on the ground (the top of it, if there's nothing open near your height); gliding or
    flying you can come out in the air. No room at all (open ocean): pulled to the nearest player instead. Riding
    something gets you off it. In sphere mode it goes straight through the middle in 3D.
  Pick it in the Bubble menu (Edge: Pull / Push / Wrap) or with `/bubble edge teleport|push|wrap`.
- **Forcefield:** players with the mod see the edge as a glowing wall (or dome, in sphere mode). It fades in as they
  get near (each player picks how near under *Wall shows within* in the Bubble menu: 4-64 blocks or always; saved in
  their own `config/bubble-client.json`) and ripples when it pushes them. Only the nearby patch is drawn, so it's cheap. Players without the mod see particles.
- **Soul link** (off by default): everyone shares one health bar. When someone gets hurt, everyone else hears a quieter,
  higher-pitched hurt sound and their camera shakes a little. If anyone dies, everyone dies.
- **Portals:** when someone changes dimension, everyone else follows them 2 seconds later.
- **Who counts:** survival/adventure players who are alive. With fewer than two players there's no bubble.

## Tab list and team (1.31.0)

- **Downs and deaths this run** show after each name in the tab list: yellow **✚3** (gone down 3 times) and red
  **☠1** (died once). Counted from the end of the lobby; kept in the world folder (`bubble-tally.json`), so a restart
  keeps it, **Another life** carries on counting, and a new world or a retry starts from nothing.
- **One team:** everyone is on a scoreboard team called "bubble" with friendly fire on. You can still hit, shoot and
  kill each other, but weapons and abilities that check who's on your side leave teammates alone (Simply Swords'
  area abilities, homing shots, summons, pets and most mods' sweeps and explosions that skip allies). Players an op
  put on another team stay there. Ops: `/bubble team on|off` (`teamUp` in `config/bubble.json`).
- **Fix for "codec is null" kicks** (FTB Ultimine and others): Architectury keeps every mod's packets in a list that
  isn't safe when NeoForge builds several mods at once, so now and then a start-up silently lost one, and then using
  that mod (Ultimine, most often) kicked you until the next restart (architectury-api#713). Bubble makes that list
  thread-safe before any mod registers. Ops can check with `/bubble netcheck <mod>`.
- **Fix:** a Rainbow Creeper in a down cam or kill cam replay crashed the game for everyone watching (its colour came
  out negative for the replay's stand-in).
- **Fix (1.31.1): Chisels & Bits with shaders.** A chiseled block in view crashed the game with a shaderpack on
  ("ChunkBuildBuffers cannot be cast to BlockSensitiveBufferBuilder", C&B issues #1381 / #1385, not fixed upstream).
  C&B's rendering library Scena still hands Iris the block it's drawing the old way; Bubble rewrites just that hook to
  current Iris's way when the game starts (the same change as the MIT-licensed chisels-bits-shader-compat patch). It
  only touches that exact broken code, and the log says "Chisels & Bits shader fix: patched ..." when it applied.
- **Fix (1.31.2): Relics' Glitchy Mantle.** When its glitch went off, everyone who could see that player crashed
  ("Not building!", relics issues #343 / #356, still in 0.12.11). Relics draws the glitch mask with the player's
  armour and held items in a buffer that can't take the enchantment glint; Bubble leaves those out of the mask pass
  (they're drawn normally anyway), so the glitch still shows on the body. Client only.

## When someone dies (hardcore reset)

1. **Kill cam** (8 s): a replay of the last 3 seconds of the player who died, with their skin and gear, and the
   whole scene around them (see **Replays show everything** below).
2. **Post-game** (60 s): highlights and everyone's stats, then a **vote**:
   - **Next world:** a new world with a new random seed (or the one an op picked with `/bubble seed`).
   - **Retry seed:** a fresh copy of the same world (same seed).
   - **Another life:** keep this world. Everyone goes back to how they were. The dead get their inventory and XP back at a
     safe spot from a few seconds before they died, with full health and 5 seconds of protection. Lives used are counted.
     If the group has an **Extra Life** banked (from the mid-run wheel), this spends one and the message adds "(But
     it's fair this time)"; without one it works just the same.

   It happens as soon as everyone has voted, or when the timer runs out. Most votes wins, and a tie or no votes means
   Next world. **★ Save seed** votes to keep the seed in the favourites list (`/bubble seeds`).
   Click a column header in the stats table to sort by it (click again to flip it; ▲/▼ shows which). **What happened**
   switches the table to the run's log, with the run time of each: what the start wheel landed on, every Wheel Spin and
   what it landed on, slices an op did, and random events (silent ones are marked). It's kept in the world folder
   (`bubble-runlog.json`), so it survives a server restart mid-run and a new world starts a new one.
3. For a new world, the server archives the old one to `world-archives/run-N_<date>`, the MoonahMC panel restarts it,
   and the disconnect screen has a **Rejoin** button.

## Revive (going down instead of dying)

On by default. A hit that would kill you **knocks you down** instead: you crawl very slowly (no sprinting, jumping or
swimming up, and swimming is slowed too), and you can't attack, shoot, use items, or break or place blocks. Nothing
can hurt you and mobs lose interest. A **REVIVE** sign floats over your head for everyone to see
(through walls, and it stays readable far away). It's yellow and goes red as your time runs out, with the seconds
under it and a green bar while someone revives you. You see "YOU'RE DOWN" with red edges and a countdown.

- A teammate **standing right next to you** (2.5 blocks) for `reviveHoldSeconds` (3) gets you up with 3 hearts,
  Regeneration and a few seconds of Resistance. Your clock stops while they do.
- If your `reviveSeconds` (30) run out you die for real, and that counts like any other death (hardcore reset, kill cam).
- **Revive cooldown (1.32.0):** once you've been revived, you can't go down again for `reviveCooldownSeconds` (300,
  5 minutes). Go down before then and you just die. Your name in the tab list shows "⌛4m" meanwhile, you see your own
  "⌛ 4:12" just right of the hotbar (1.38.0), chat says when it's back, and the clock stops while you're offline.
- **No getting revived from** (1.32.0): lava, the Watcher's stare (its hits still only knock you down), and a fall of
  `noReviveFallBlocks` (30) or more blocks. Lava also finishes you off while you're down.
- You don't go down (you just die) when you're the only one up, when soul link is on, from the void or `/kill`,
  or outside a run. If everyone ends up down, it's over straight away. Leaving while down means bleeding out when you
  come back.
- **Kill cam and revive:** when you go down, the server keeps the few seconds before it. If you then bleed out and that
  ends the run, the kill cam replays how you went down (not you crawling about), and the title says so.
- **Down cam:** when you go down, your screen plays those few seconds back from over your shoulder, slowing at the
  hit, then goes back to your eyes (you're still where you fell). Each player picks in the Bubble menu ("Replay when
  someone goes down"): **Just mine** (default), **Everyone's** (you also see a teammate's knockdown when they go down,
  while you're in the same dimension; it's skipped if you're in a menu, and stops if you get hit) or **Off**. Click to
  skip.
- **Replays show everything:** the kill cam and the down cam don't just show the player. The server keeps the last
  3 seconds of everything within 48 blocks of each player (and whatever is hurting them out to 96, so a Watcher or a
  sniper that got you from far off is in it too): mobs (with their gear, name, size, baby or not), other
  players (skin and gear), arrows, tridents, fireballs and other projectiles in flight, lit TNT, gun bullets (drawn as
  tracers), and explosions. In the replay, all of it is back where it was, moving, swinging, getting hit and dying as
  it did. Nothing in the world is moved: your client plays it with stand-ins and hides the real ones they stand in for,
  on your screen only while it plays, so everything is back where it really is the moment it ends. Anything the
  replay doesn't cover (further off, or not there then) stays where it is instead of vanishing. Up to 64 things within
  44 blocks of the player, whatever hurt them first, then nearest; a busy clip is about 10-20 KB. Ops can check the recording
  with `/bubble replaytest` (records 3 seconds where you stand and reports what it caught).
- **Ragdolls (1.33.0, with Sable Ragdolls installed):** going down turns you into a ragdoll (thrown a little away from
  whatever hit you) and you stay limp until someone revives you; teammates can grab and drag you to safety. When a
  death ends the run, the kill cam's stand-in holds still at the moment of death and your ragdoll (in your gear) drops
  right there; the server tells everyone's replay when it drops, so the two line up (a replay running behind skips to
  that moment). The down cam ends on your real ragdoll too. With Ragdoll Corpse installed, its corpses get your gear,
  and the one from a run-ending death is held back so only the kill cam's body appears (1.40.1). Off with
  `ragdollDowns` in `config/bubble.json`; `/bubble ragdolltest` (ops) drops a test body where you stand.
  **Thrown (1.40.2):** if an explosion or a big hit (5+ hearts) did it, the body flies the way it threw you, both in the
  kill cam and when you go down (explosions harder the more they hurt, always with some lift).
- **How fragile (1.37.0):** Bubble menu > Admin > **Ragdolls** sets, live, what turns players into ragdolls and what
  ragdolls do: presets (**Sturdy**, **Normal** = the mods' own, **Fragile**, **Glass**), then each on its own: the speed
  change that ragdolls you (a sudden stop), the hit damage and fall/crash damage that do, how far hits and blasts throw
  you, the cooldown, whether mobs react too, whether hard landings hurt (and how much), grabbing bodies, and the
  ragdoll key. Saved as `ragdolls` in `config/bubble.json` and put into Ragdoll Reactions / Sable Ragdolls at startup
  (their own toml files are just the starting point). `/bubble ragdolls [sturdy|normal|fragile|glass]` shows what the
  mods are using, or sets a preset. Bubble also turns off Sable Ragdolls' debug logging, which floods the server log.
  Swarmlings (the swarm zombie's minis) never ragdoll (1.44.1): they come in dozens, and that many ragdolls lags.
  **At most 15 mob ragdolls (1.57.0)** on the whole server at once: when one more starts, the oldest go first. A dead
  mob's ragdoll vanishes in a puff of smoke; a live mob gets back up. Players' ragdolls never count and are never
  taken. `maxRagdolls` in `config/bubble.json` (0 = no limit).
- **Fragile mode (wheel, 1.37.0):** a mid-run slice that switches everyone to Glass for 3 minutes (countdown bar), then
  puts the settings back. Only on the wheel with the ragdoll mods installed.
- **Bullet cam (1.32.0):** if what got you was shot from 10+ blocks away (a skeleton's arrow, a sniper's bullet, a
  ghast's fireball), the down cam and the kill cam ride right behind the shot until it hits ("Shot from 63 blocks
  away"), then go back to the normal view. It picks the shot up once it's within 48 blocks of a player.
- **Settings:** the Revive card in the Bubble menu's Settings tab shows everyone how it's set (1.40.0); ops get an Edit
  button there that opens Admin > Rules (on/off, bleed-out time, revive time, cooldown, falls, ragdolling),
  `/bubble revive [on|off] [seconds]`, `/bubble revive cooldown <seconds>`, `/bubble revive fall <blocks>`, or
  `reviveEnabled` / `reviveSeconds` / `reviveHoldSeconds` / `reviveCooldownSeconds` / `noReviveFallBlocks` in
  `config/bubble.json`.

## Drops from mobs (cases, spins, Strange Matter)

Mobs you kill (during a run) can drop cases and Wheel Spins, and Bubble's own mobs pay Strange Matter by how hard they
are. The drops glow; you get a chat line (everyone does for the big ones).

| Mob | Strange Matter | Case | Wheel Spin |
|---|---|---|---|
| Any other hostile mob | - | 0.2% | - |
| Swarmling (the small swarm zombies, there are lots) | 1 (as before) | 0.15% | 0.1% |
| Rainbow creeper (they come 100 at a time) | 1 | 0.4% | 0.3% |
| Gatling skeleton | 12 | 5% | 2% |
| Jockey jockey | 15 | 6% | 2.5% |
| Nuke creeper (kill it before it goes off) | 30 | 12% | 5% |
| Swarm zombie, Watcher | 40 | 20% | 5% |
| Evil Watcher | 120 | always a case or a spin | |
| Warden | 150 | always a case or a spin | |

**Elites (Apotheosis):** Bubble's mobs can spawn as Apotheosis elites, with a coloured name, more health and harder
hits. Some carry Apotheosis gear for your world tier, and drop it.

| Elite | Of | Chance | What's different |
|---|---|---|---|
| Gatling Ace | Gatling skeleton | 10% | +20-40 health, +20-40% arrow damage, a ranged gear set |
| Jockey Champion | Jockey jockey | 10% | +30-50 health, faster, hits harder |
| Swarm Queen | Swarm zombie | 12% | +40-80 health, armour, hits harder, a melee gear set |
| Ancient Watcher | Watcher | 12% | +40-60 health, hits harder |
| Dread Watcher | Evil Watcher | 15% | +60-100 health, hits much harder |
| Doomsday Creeper | Nuke creeper | 12% | +20-40 health, faster |
| Prismatic Creeper | Rainbow creeper | 2% | +10-20 health, faster |

Elites pay 3 times the Strange Matter with 3 times the case and spin chances (`eliteBonus`); an elite Evil Watcher or
Warden drops a case on top of its sure drop, and an elite of any other mob (Apotheosis's own) has a 25% case chance
(`eliteCase`). Swarmlings never become elites. The elites are data in the jar (`data/bubble/apothic_elites/`), and a
datapack can change or replace them. Ops: `/bubble elite <mob>` spawns one, `/bubble odds elite <mob> [kills]`.

A case drop is one of the server's cases at random. All of it is in `config/bubble-cases.json` under `mobDrops`
(`anyMobCase`, and per mob `matter`, `case`, `spin` or `guaranteed`); any mob id works there. Ops:
`/bubble odds mob <mob> [kills]` shows what that many kills would give (simulated, nothing drops).

## Strange Matter and the shop

**Tabs (1.40.0):** the shop has 9 tabs instead of 17: Essentials, Materials, Gear (with Gadgets), Backpacks (with
the upgrades), Fun (with Lucky Blocks, Estrogen and Screens), Mods (Apotheosis, Mekanism, Applied Energistics,
Cyclic), Video, Guns and Charging. In a merged tab, chips along the top (All · Mekanism · ...) filter it. The Gamble
side is one page (cases and Apothic Rolls, with chips) with no tab column. Between shop windows, tabs you can't buy
from show a 🔒 and their items stay visible but dimmed, with what opens the shop; the shop opens on a tab you can buy
from. The Shop button above your inventory has a dot: green = open for you, amber = only the always-open tabs, red =
closed by an admin.

**Shop windows (1.32.0):** during a run, buying (the shop, the Gamble tab and charging) only opens for a while at key
moments. Selling always works, and outside a run (lobby, post-game) it's open.

| What | Open for | Who |
|---|---|---|
| The run starting | 2 min (`shopStartSeconds`) | everyone |
| Someone reaching a new dimension (first time this run) | 90 s (`shopDimensionSeconds`) | everyone |
| A Cataclysm boss going down | 2 min (`shopBossSeconds`) | everyone who helped |
| Killing an elite or a mini-boss | 60 s (`shopEliteSeconds`) | that player |
| Every 10 looter (Lootr) chests you open | 60 s (`shopChestSeconds`, `shopChests`) | that player |
| A stage of the run's goals being cleared (1.38.0) | 90 s (`shopGoalSeconds`) | everyone |
| Using a **Shop Key** (1.38.0) | 60 s (`shopKeySeconds`) | whoever used it |

**Shop Key (1.38.0):** a rare item (Mod Case rare, Boss Case uncommon/epic, and 1 in 3 players who help kill a
Cataclysm boss). Right-click while the shop is closed to open it just for you; it isn't used up if the shop is open
anyway. **On screen (1.38.0):** while the shop is open for you, a "🛒 1:23" timer sits just right of the hotbar.

Chat says when it opens and closes, the shop shows the time left ("OPEN 1:23"), and while it's closed it says what
opens it and how many chests you've got towards the next one.

**Always open (1.36.0):** some tabs stay buyable between windows: by default **Essentials**, **Video**, **Charging**
and **Guns** (the ammo crates). **Ops:** Bubble menu > Admin > **Shop windows** turns the windows on/off, sets how
long each moment opens the shop (or Off), how many looter chests a window takes, and which tabs stay open (one switch
per tab). Every change applies straight away. The same settings are in `config/bubble.json` (`shopWindows`,
`shop...Seconds`, `shopChests`, `shopAlwaysOpen`), and there are commands: `/bubble shopwindow on|off`,
`/bubble shopwindow open <players> [seconds]`, `/bubble shopwindow tab "<tab>" always|windows`. Also in 1.32.0:
ender pearls, blaze rods, netherite scrap, the elytras and the Progression Case aren't sold any more (no buying your
way through the run).

- **Selling:** in your inventory there's a Strange Matter slot above the inventory's top-left corner (or right above the
  trash slot, if the TrashSlot mod is installed). Drop an item in to sell it. **Shift-click** sells every matching item, and **right-click** buys back
  your last sale (9 deep).
- **Quick sell:** Ctrl+click any item in your own inventory (in any container screen) to sell it instantly. You can pick a
  different key under Controls > Bubble > Quick-sell.
- **Report (1.38.0):** `/bubble matter report` (ops) writes every sellable item, blocks first, with what a full
  stack sells for, to `config/bubble-matter-report.txt`, to find what pays too much.
- **Cheaper (1.38.1):** quartz and prismarine sell for about a quarter of what they did (quartz block 1.2, prismarine
  bricks 1.35, dark prismarine about 1.4), so mining out an ocean monument or the Nether's quartz isn't a jackpot.
- **Values:** raw materials have set values (diamond 16, emerald 12, ender pearl 6, iron 2, dirt/cobble about nothing).
  Everything else is worked out from its recipes, plus 8% for each crafting step that combines different things, so
  long crafting trees pay more. Enchantments add value, and damage takes it away. `/bubble matter worth <item>` shows a value.
- **Shop:** the bag button above your inventory (or a key you can bind in Controls). Tabs: Essentials, Materials, Gear,
  Backpacks and Backpack upgrades (Sophisticated Backpacks), Fun, and **Charging**: fill anything that holds NeoForge
  energy (Mekanism, Oritech, Applied Energistics 2, Cyclic, backpack battery upgrades...; 1 matter = 2,000 energy) or
  ProjectE EMC (Klein Stars, gem armour, EMC rings; 1 matter = 500 EMC, `emcRate` in `config/bubble-shop.json`), in
  your inventory, armour, offhand and Curios accessory slots. The Charging tab only shows when an installed mod has
  such items (the server log says which: "Strange Matter charging: ..."). You never pay less than an item sells for.
- **Buying:** pick how many at the top (**×1 / ×5 / ×16 / ×64**) and click an item; with ×1, shift-click still buys 5.
  The tooltip shows the total, and **Need X more** when you can't afford it; tiles you can't afford at the chosen amount
  are dimmed. Your amount is remembered.
- **Search:** the box above the tabs looks through every tab (by name or item id, e.g. `diamond` or `sophisticated`).
  Clicking a tab clears it. On the Gamble side it searches the cases.
- **Sort:** Shop order / Cheapest / Priciest / A–Z (the button next to the amounts; remembered).
- **Favourites:** middle-click an item to star it (★ on the tile). Starred items get a **Favourites** tab at the top of
  the tab list, from every tab. Middle-click again to take it out.
- The shop opens on the tab (and Shop/Gamble side) you had open last, even after restarting the game. Long lists have
  a scroll bar on the right. All of this is saved just for you in `config/bubble-client.json`.
- **Sells for:** hovering an item in your own inventory shows what it would sell for in the sell slot (with your
  Eidolon sell bonus), and the price of one when it's a stack.
- **Apothic Rolls** tab: pay to give a random tool or weapon in your inventory a random Apotheosis rarity with fresh
  affixes (replacing what it had). Any rarity 150, rare or better 450, epic or mythic 1,200. Shift-click rolls up to 5
  times. You only pay for rolls that happened.
- **Lucky Blocks** tab: buy lucky blocks.
- The shop has a **Shop | Gamble** bar at the top: Gamble shows the case tabs, Shop everything else.
- **Gamble:** CS-style cases. Your **Luck** (Luck potions, gear and Apotheosis affixes that add Luck) makes the rarer
  tiers more likely: each point multiplies uncommon odds by 1.08, rare 1.15, epic 1.25 and legendary 1.35 (negative
  luck lowers them). Epic and legendary unboxings are announced to everyone. Odds: Common 79.92%, Uncommon 15.98%,
  Rare 3.2%, Epic 0.64%, Legendary 0.26%.
  - **Cases are items (1.55.0).** Clicking a case in the Gamble tab **buys it** (shift-click buys 5) and puts it in
    your inventory; nothing opens in the shop any more, so you're out of the menu again in a second. The Attachment
    Case is bought the same way. Open cases whenever you like, three ways: right-click one (sneak: up to 5 of the
    stack), press **Open a case** (`,` by default; opens the one in your hand, or else the first you carry; sneak:
    up to 5), or press **Open a case quietly** (`.` by default). Both keys are under Controls > Bubble.
  - **The reel rolls on your HUD, not in a screen (1.55.0).** It's a see-through strip at the top of the screen (under
    any boss bars, clear of the crosshair, chat and hotbar, and sliding left when the goals list pops up): 60 items
    race past, ticking, and slow to a stop on what you won. You keep walking, fighting and looking
    around the whole time, and nothing is paused. One case is one reel; up to five are small reels side by side that
    stop one after another. Pressing **Open a case** again while it rolls stops it right away. The prize arrives when
    the reel stops (or right away if you log out), and stays on show for about 3 seconds.
  - **Reel position (1.55.1).** Each player picks where the reel rolls: **Top** (the default, as above) or **Middle**
    (across the middle of the screen, so the crosshair sits on the marker; still under any boss bars, and it only
    moves aside for the goals list if the list reaches down that far). Set it with **Reel position** in the Bubble
    menu's "Just for you" card, the *Reel* button in the Gamble tab (it cycles Top, Middle, Quiet), or
    `"caseReelPosition": "top"` / `"middle"` in `config/bubble-client.json`. The file is written with the setting in
    it the first time the game starts with 1.55.1, and is now spread over several lines so it's easy to edit.
  - **Quiet opening (1.55.0).** *Open a case quietly* shows no reel at all: the prize just arrives, with the usual
    "You unboxed ..." chat line. To open every case that way, set **Case reel** to *Quiet* (Bubble menu, in the "Just
    for you" card, or the *Reel* button at the top of the Gamble tab). Saved for you in `config/bubble-client.json`
    (`caseReel`: `false` for quiet).
  - A shop file from before 1.55.0 has its case tiles' "Click to open" line changed once to say how buying works
    (migration `~case_items_v1`); nothing else in the file is touched.
  - **Mod Case** (80): items from every mod. **Progression Case** (150): pearls, eyes of ender, blaze rods, netherite,
    elytra, nether stars, with progression items in the rarer tiers. **Weapon Case** (150): Simply Swords and Bows, mod
    swords and Apotheosis gear.
  - The Mod Case's Legendary tier also holds The Shooting Star's **Stellar Remote** (`shooting_star_demo:stellar_remote`),
    about 1 in 940 cases. It's added once to existing case files (migration `stellar_remote_v1`), and left out if that
    mod isn't installed. The remote (and its Stellar Core) can't be sold: the sell slot and Ctrl+click refuse it, also
    inside a shulker box or bundle, "sell every matching item" skips it, and its tooltip says "Can't be sold".
  - Contents are in `config/bubble-cases.json` on the server: a list per tier, each entry an `item` (+ `count`), or a
    `command` with a `show` item and `name` (e.g. `bubble apothloot {player} epic`). Items from missing mods are left
    out. Restart the server after editing it by hand. The server log shows what each case sells back for on average.
  - **Edit cases (ops, in game):** on the Gamble side, *Edit cases* (bottom of the tab column). Pick a case; the tier
    tabs show each tier's chance. Type new odds per tier and *Save odds* (they're weights: any numbers, shown as a share
    of the total; stored as `"odds": [..5 numbers..]`). Pick a tier to see its items: click one twice to remove it, or
    click anything in your inventory (shown below) to add a copy, enchantments and all (saved as a full `stack`).
    Saved to `config/bubble-cases.json` and used from the next case opened.
- **Live table (1.42.0):** the Gamble side opens with a *LIVE TABLE* banner. Click it to sit down at whichever game is
  up. Everyone at the table sees everyone's bets, balls, hands and cash-outs. The game switches every 5 minutes, in
  the order Plinko, Roulette, Blackjack, Crash; a round in play always finishes first. The switch shows on everyone's
  action bar, and wins of 10× or more (and roulette greens) are announced in chat. Bets are 5 to 1,000 by default, from
  your Strange Matter; the space bar plays (drop, bet, cash out). The server decides every result.
  - **Faces (1.43.0):** everyone at the table shows as their skin's face along the top. Plinko balls are the dropper's
    face, roulette bets slide in with the bettor's face, Crash players ride the tip of the curve (cashing out pops your
    face off where you left; whoever's still on falls when it crashes), and blackjack seats have faces, with cards dealt
    out of the shoe and turned over.
  - **Plinko:** 12 rows, low, medium or high risk (0.5–10×, 0.3–33×, 0.2–170×; about 99% back on average). Up to 6
    balls in the air at once; other players' balls fall on the same board.
  - **Roulette:** a 15-slot strip like CS. Red 1–7 and black 8–14 pay 2×, green 0 pays 14×. The first bet starts a
    15 s countdown; you can bet on several colours.
  - **Blackjack:** up to 6 seats, everyone plays at once (25 s to act). The dealer stands on 17, blackjack pays 3:2, and
    you can double on your first two cards (no splits).
  - **Crash:** the multiplier climbs (2× at 10 s, 4× at 20 s, 10× at 33 s) until it crashes at a random point (96% back
    on average, up to 100×). Cash out in time, or set an auto cash-out before the round.
  - **Ops:** *Admin* at the top of the table: turn it on or off (off refunds open bets), how often it switches, the
    biggest bet, which games are in the rotation, and switch now. Also `/bubble table [on|off|next [game]|minutes <n>]`.
    Saved in `config/bubble-table.json`. The table ignores shop windows; it's always open unless an op turns it off.
  - **Jackpot (1.45.0):** 2% of every table bet goes into a pot (starts at 250), shown on the banner and under the
    table's side panel. Won by a Plinko ball in an edge slot, a Crash cash-out at 50× or more (the gold line), or a
    green on Roulette Roulette (split between everyone playing). Announced with a title for everyone. `/bubble table`
    shows the pot.
  - **Hot Table** (wheel slice, 3 min): winning table payouts are ×1.5. **Bad Beat** (wheel slice, 3 min): every bet
    you lose at the table brings a zombie right next to you (at most one a second; Dispel Magic gets you out of it).
  - **Roulette Roulette** (random event, `/bubble table roulette` to fire it by hand): a 15-slot roulette spins on
    everyone's screen. Red brings a zombie siege, black a supply drop, green the jackpot for everyone.
- **The casino (1.46.0)**, everything around the live table. All of it is set in **Bubble menu > Admin > Casino**
  (config/bubble-casino.json): one tab each for Chips, Items, Table, Events and Eidolons, plus a "Run now" tab to set
  things off by hand. `/bubble casino [house|ante|dealer|stage|free <n>]` does the same from chat.
  - **Table Chips** (item): worth 25 (set in Admin) at the table only, spent before Strange Matter, never sold, and
    a slot machine pull costs one. They come from chests (15%, 1-3), elites and mini-bosses (50%, 2-4), each boss
    helper (8), swarm kills (3%), every cleared stage (2 each), and now and then a quantum chest that's full of chips.
  - **House money**: a free stake per player, spent first. A bet made with it pays only its winnings; losing it
    costs nothing. Handed out by House Round, Last Call, Lucky Seat and the House Money slice.
  - **Bets grow with the run**: the most you can bet starts at 100 and goes up 150 per stage cleared (never past the
    table's own limit). The table screen shows your own limit, chips, house money and anything armed.
  - **Table items** (right-click to arm, in chests at 2% and in the shop's Gamble tab under "Table"): Loaded Dice
    (your next roulette bet pays double if it wins), Crash Shield (your next Crash bet comes back if it crashes on
    you), Plinko Magnet (your next ball leans hard to one edge, towards the jackpot slots), Second Chance (takes back
    your next blackjack bust; you stand instead).
  - **Scratch cards**: right-click and rub the three panels off with the mouse; three of a kind wins (Strange Matter,
    chips, a case, a Wheel Spin, a table item, diamonds; about 56% win something). Chests 6%, hostile kills 0.5%,
    half of boss helpers, shop 40.
  - **Slot machine** (block, shop 1500, chests 0.3%): right-click to pull (1 chip, or 20 Strange Matter). Three of a
    kind pops prizes out of the front; 7-7-7 is 25 chips and a case; three skulls lets a zombie out; a pair gives
    your chip back.
  - **House Round** (random event, a gift): for 45 s mobs freeze and nobody takes damage (the director waits), everyone
    gets 50 house money and is dealt a free bet in whatever's on, and the table opens on their screen.
  - **The Dealer** (random event, a gift): a wandering trader in a long coat walks up to the group for 3 minutes.
    Right-click it for a hand of high card (50; chips and house money work); higher card pays double. Kill it and it
    drops 6 chips.
  - **Last Call**: when your shop window has 10 seconds left, 25 house money.
  - **Wheel slices** (mid-run): House Money (100 house money each), Jackpot Boost (+500 to the pot), Mandatory Ante
    (everyone puts 10% of their Strange Matter, max 500, into one roulette spin, half on red and half on black;
    the winners split it, green sends it all to the jackpot).
  - **Table perks** (Eidolons screen, new "Table perks" tab): Cashback (5% a level of what you lose back each stage
    and at the end of the run), High Roller (+50% a level on your biggest bet), Insurance (your first loss of 200+ a
    run comes back, two with level 2), Lucky Seat (25 house money a level each stage). **Milestones** pay Eidolons:
    winning the jackpot (5), three blackjack wins in a row (3), a 20x cash-out in Crash (3), each at most 3 times a run.
  - This run's house money, losses and milestones live in bubble-casino-run.json in the world folder, so a new world
    starts clean.
- **Waifucraft (1.47.0).** Bubble ties the Waifucraft mod into the run (it does nothing without it). Settings: **Admin >
  Casino > Waifus**.
  - **Pets come along.** When Bubble moves you (Pull, Wrap, following through a portal, Swap!, Another life), or a
    portal or command does, the tamed pets that were following you within 32 blocks come too, across dimensions as
    well: waifus and vanilla pets. A pet that's sitting, wandering, leashed, riding something or away on a job stays.
    It's noticed as a jump of more than 48 blocks or a dimension change, so every kind of teleport counts.
  - **Stage locks.** Golden Bouquets (+3 levels) work after 1 stage is cleared and Diamond Rings (level 10: her job and
    her Ocarina song) after 2, wherever they came from: a waifu just won't take one before then. Shop offers for them
    show the lock at the bottom of the tooltip and can't be bought yet. The Waifu Case can be locked the same way (off
    by default).
  - **Waifu Case** (Gamble tab, 200): love potions, snacks and mob-waifu eggs; hats and gear; the less famous Totems and
    Bouquets; the famous Totems, Rings and the 1-Up Mushroom; Makima, Frieren, Zero Two, Miku, Reze, Excalibur, the
    Blood Scythe, Megumin's Staff and the Ocarina of Time. Odds 55 / 28 / 12 / 4 / 1%. **Pity:** after 20 opens
    without an Epic or better, the next is one (per player; resets when the server restarts). A Totem summons her
    where you use it; tame her with what she likes (the Book of Love lists it).
  - **Waifus chip in Fun:** Book of Love 25, Waifu Potion 80, Laser Pointer 60, Golden Bouquet 400, Diamond Ring 900.
  - **Milestones:** a waifu reaching level 10 is announced to everyone, pays 3 Eidolons (once per waifu per run),
    unlocks the **Senpai** title (also 40 Eidolons in the shop) and counts toward **Most devoted** in the hall of fame.
    Finishing the run with a tamed waifu alive pays 2 Eidolons. Everyone hears when someone's waifu dies.
  - Waifucraft keeps each waifu's level on the player, so a new world starts everyone's waifus at 0. Who reached level
    10 this world is in `bubble-waifus.json` in the world folder.
  - Worth turning off on the server: `/gamerule waifucraftSchematics false` stops players building Waifucraft's
    structures anywhere from schematics.
- **Motion:** Bubble screens ease open; shop tiles lift on hover, the selected tab's highlight slides, the grid slides
  in on a tab change and your balance counts up/down.
- **Edit mode (ops):** the Edit button in the shop. Click an item to change its price and amount, move it, or remove it.
  **Add held item** adds whatever is in your main hand (with its enchantments etc.). You can also add and delete tabs.
  Changes show up for everyone right away and are saved in `config/bubble-shop.json`.
- **+N popups:** whenever your Strange Matter changes (selling, kills, rewards, buying) a "+125" (or red "-80") pops out
  of your balance in the inventory and shop, or above the hotbar while playing, floats up and fades. Quick changes add
  up into one number that bumps as it grows (kill a swarm and watch it count).
- Balances are saved in the world (`bubble-matter.json`), so everyone starts at 0 in a new world. "Another life" keeps them.
- Items from mods that aren't installed are hidden (and kept in the file). The default tabs list both Sophisticated
  Backpacks and Traveler's Backpack items, so whichever one is installed shows up.

## Quantum chests (1.43.0)

Every 3 to 8 minutes during a run, a loot chest turns up behind someone or tucked in a corner near them, somewhere
nobody is looking. A faint chime where it appears is the only clue. It's a Lootr chest, so everyone who opens it gets
their own loot (dungeon, mineshaft, desert and jungle temple loot; rarely buried treasure, bastion, end city or ancient
city). It only exists while it's observed: once someone has seen it, the moment nobody can see it (not in front of
anyone's eyes, or a wall in the way), it's gone, loot and all. Anything you put in it goes too. Never noticed, it fades
after 2 minutes. At most 3 at once; none survive a server restart.

- Settings: `config/bubble-quantum.json` (on/off, minutes between, how many at once, the loot tables and their weights).
- Ops: `/bubble quantum` (status), `on` / `off`, `spawn [player]` (one behind them now). The Admin status card shows it.

## Bubble structures (1.57.0)

Builds that generate in new worlds, with Bubble loot in their chests and objectives that pay the whole group.

- **Adding one:** every `<id>.nbt` in `config/bubble/structures/` (on the server) becomes the structure `bubble:<id>`
  from the next server start, in new chunks. Bubble serves the data pack for them itself (the structure, where and how
  often it generates, and its loot), so there's nothing else to write. Make the file in game with
  `/bubble structure save <id> <corner> <corner> [keepAir]` (ops; structure voids are left out, `keepAir false` leaves
  out air too so the ground stays where the build has none), or drop in any vanilla structure file, such as a
  structure block's save (from `generated/minecraft/structure/` in a world). Up to 160 x 256 x 160 blocks; it goes down
  in one piece, turned a random way, on the surface. `/bubble structure place <id>` puts it at your feet to look at
  (after `/reload` for a new one), `/bubble structure list` shows them all, and `/bubble structure goto <id>` takes you
  inside the nearest one (or `/locate structure bubble:<id>`).
- **BuildPaste:** its builds can't be used at world gen. They only exist on BuildPaste's website, its `/paste` places
  them one block at a time through commands while you're in the world, and the mod only accepts Minecraft 1.21 (not
  1.21.1, which the pack is on) and looks client-only, so it would likely stop the pack or a dedicated server from
  starting. Its commands also have almost no permission checks (anyone could place any block). Best kept out of the
  pack: paste a build in a separate 1.21 world, save it with a structure block, and drop that file here.
- **Chests:** every chest, trapped chest and barrel in a build gets Bubble loot (its items go): TUFFium, Table Chips,
  scratch cards, Loaded Dice, Crash Shields, Second Chances, Plinko Magnets, Shop Keys and locators, some supplies, and
  per chest a chance of a case (50%), a Wheel Spin (20%) and a one-use item (35%). A build without a chest gets one on
  its floor. Lootr turns them into Lootr chests as usual (everyone gets their own). A structure's own loot table can go
  in `config/bubble/structures/loot/<id>.json`; otherwise it's `bubble:chests/structure_common` (in the jar).
- **Objectives:** when someone first steps inside, everyone is told what was found and what there is to do there, and
  whoever is inside sees the progress above the hotbar. Each objective pays everyone online (Strange Matter, cases,
  Wheel Spins), and the structure's own reward pays when all of them are done:
  - `find`: someone steps inside.
  - `loot`: every chest in it has been opened.
  - `clear`: no hostile mobs left inside; `"spawn": ["minecraft:zombie", ...]` and `"count"` put some there when it's
    found.
  - `guardian`: `"entity"` spawns (named after the structure) when it's found, and has to die.
  More kinds can be added as the ideas come; progress is kept per world in `bubble-structures.json`.
- **Settings:** `config/bubble/structures/structures.json` gets an entry for each new build: `name`, `enabled`,
  `biomes` (a biome or `#tag`), `spacing` and `separation` (in chunks: about one per 40x40 chunks, at least 12 apart by
  default), `y_offset` (-1 sinks a floor into the ground), `terrain` (`beard_thin`, `bury`, `none`...), the chest
  chances (`case_chance`, `spin_chance`, `one_use_chance`, `chest_case`), `objectives` and `reward`. A README in that
  folder lists them all. Changes to where they generate take effect from the next server start.
- **Shipping builds with Bubble:** put the `.nbt` files (and a `structures.json` with their settings) in
  `src/main/resources/bubble_structures/`; each is copied into the config folder once (one you delete there stays gone).

## Creepers and other mobs

- **Rainbow creeper:** cycles through every colour and is absurdly fast (100x a normal creeper by default). It knows
  where the nearest player is the moment it spawns (up to 128 blocks) and has no fuse: within 3 blocks it goes off
  instantly. Its explosion is all show: the usual bang and smoke, nothing broken, and one heart of damage to anything within 4 blocks.
- **Nuke creeper:** big, slow (40% of normal speed), tanky, with a 4-second fuse. 1 in 100 is **unstable**: it pulses
  red and has no fuse at all. A warning shows when one appears.
  **The nuke (1.57.0)** is Bubble's own now (nuke creepers, `/bubble nuke`, Lucky Blocks): the same shape as Oritech's
  big reactor blast (a ball 27 blocks across the middle, shockwaves running out from it, a scorched rim of basalt,
  magma, tuff and glass), but it no longer freezes the server and everyone's game. Oritech's did it all in one tick and
  hurt every mob again for every block it removed. Bubble's works for a few milliseconds each tick, one chunk section
  at a time from the middle out (it can stop halfway through one), so the server stays at 20 ticks a second and the
  crater visibly grows over a few seconds; mobs and players are hurt once per wave, as it reaches them; it never loads or generates chunks; nothing
  drops. `nuke` in `config/bubble.json`: `size` (20; 3 to 40), `msPerTick` (10; lower is smoother but slower) and
  `scorch` (the burnt rim, on). Oritech's explosion sound still plays when Oritech is installed. The server log says
  how long each one took ("... is done: 112439 blocks gone, ... 600 ms of server time (... at most 26 ms in a tick)").
- **Gatling skeleton:** looks and moves like a normal skeleton, but as soon as it can see its target it sprays arrows,
  8 a tick (160 a second), for as long as it keeps line of sight (up to 24 blocks). Its arrows are light, can't be
  picked up and vanish when they land, so they don't pile up. Hits are still limited by the half-second of
  invulnerability after each one, but that adds up fast; shields help. Spawns in the dark and burns in daylight.
  **Gatling Bow (1.35.0):** one killed by a player drops its bow 8% of the time. Hold right-click and it sprays arrows
  the same way (8 a tick, the same light arrows). It needs no arrows, but every tick of firing costs a point of
  durability: about 19 seconds of fire from new, longer with Unbreaking, and Mending repairs it. Also in the Weapon
  Case (Legendary) since 1.38.0.
- **The Jockey Jockey:** a spider with a cave spider riding it. One bite from the spider gives you every harmful effect
  in the game (every mod's too, but not instant ones like Instant Damage, and not Cursed or Stunned) for 10 seconds. Spawns in the
  dark.
- **Swarm zombie:** looks, sounds and acts exactly like a zombie (it's even called "Zombie"). Kill it and it bursts into
  **100 tiny zombies**: half a heart of health and **any hit kills one** (armour, Resistance and other mods' boosts
  are stripped, and a hit that somehow leaves one alive kills it anyway), a third the size, half a heart per hit, no
  sunburn, no fall or cramming damage, no drops.
  Each one you kill pays **1 Strange Matter**. Spawns in the dark.
- How often each of these appears is set in the *Next run* tab (Off / Rare / Normal / Lots).
- **Watcher:** an enderman with a red outline (visible through walls). Look it in the eyes and you die instantly. A
  carved pumpkin on your head protects you, like with normal endermen. Spawns in the dark. The kill goes straight through
  armour (your armour isn't damaged); a Totem of Undying still saves you. You can't be revived from the stare, but for
  1.5 seconds after it teleports its stare can't kill (its hits can).
- **Evil Watcher:** rarer (a seventh as often as Watchers, same setting), with a rainbow outline and a rainbow aura.
  Looking anywhere at it kills you instantly, even through blocks. Only a carved pumpkin protects you.
- They all spawn near players in survival/adventure (18-36 blocks away, never within 16 of anyone, not in Peaceful).
  How often, and the rainbow creeper's speed, are set in the *Next run* tab and apply straight away. Spawn eggs are in
  the creative menu, and both can come out of lucky blocks.

### The TUFF Witch and Aura Man (1.41.0)

Two small bosses of Bubble's own. Both have their normal health and Resistance I that never runs out. They turn up

- **by themselves, rarely:** in the dark, 18 to 36 blocks from a player, about once every two hours each per player
  on the default setting (**Next run** tab: *The TUFF Witch* and *Aura Man*, Off / Rare / Normal / Lots, applies
  straight away). Never two of the same one near you. Players nearby get a hint when one arrives;
- from the mid-run wheel's **Summon a boss** (see Bosses);
- from spawn eggs.

- **The TUFF Witch:** a witch (13 hearts) with dark red Harming swirls around her, which is how you tell her from any
  other witch.
  **Her potions** go round in a cycle: Harming, Nausea (12 s), Poison (15 s), Wither (8 s), and round again, one every
  1.5 seconds (a witch takes 3). Most throws are one potion at you. About one in five is a **shotgun** (a fan of five)
  and about one in seven a **ring** (eight thrown out all round her, landing about 4 blocks away). Her own Nausea,
  Poison and Wither don't work on her.
  **The giant potion:** every 4 seconds she also lobs one at whoever she's after, from up to 16 blocks: four times the
  size, slow enough to see coming, and it reaches 8 blocks from where it breaks (a normal splash potion reaches 4).
  Everyone it catches is **Cursed** for 8 seconds.
  When she's hurt she drinks **Regeneration**, not Healing (and not while she still has some).
- **Cursed** (an effect, `bubble:cursed`): you can't attack and you can't use items. No eating, drinking, shooting
  (guns too), blocking, throwing or placing. That's all it does: you can still run, jump, break blocks, open doors and
  chests, and you keep your other effects. Milk won't help, because you can't drink it. The one item that still
  works is **Dispel Magic**, which takes the curse off. Trying anything else shows how long is left.
- **Aura Man:** a zombie (10 hearts) that walks about 30% faster, only goes for players and spots them from 48
  blocks. It has to see you, like any zombie, and it burns in daylight like one. Never a baby, no armour.
  **The ring:** a green ring 5 blocks around it; everyone inside takes half a heart every 0.7 seconds (walls don't
  stop it).
  **The zap:** every 12 seconds, 3 hearts on the nearest player it can see within 20 blocks, after a second of sparks.
  Both are before armour (armour and Protection help), the same on every difficulty, and land even if you were hit a
  moment ago. A shield stops the zap but not the ring.
  **It comes back, once:** the first time it would die it drops instead, and nothing can hurt it. For 8 seconds a
  12-block ring builds up around the body, with a second ring growing out to meet it; no green ring and no zaps
  meanwhile. Then it gets up at full health, everyone inside the big ring is stunned (Slowness VI for 2 seconds), and
  the fight carries on as before, except it now loses half a heart every second, so it lasts 20 seconds at most. The
  second death is the real one, and the only one that pays.
- Ops: `/bubble bosstest summon bubble:tuff_witch` or `bubble:aura_man` brings one the way the wheel does.

### One-use items (1.41.0, common since 1.55.0)

Three items you use up, all drawn as a sheet of paper for now, with no tooltips yet. They used to be rare finds. Since
1.55.0 they come from the same places as Table Chips, a little less often than chips everywhere:

| Where | One-use item | Table Chips, to compare |
|---|---|---|
| A chest (any chest loot, Lootr included) | 12% | 15% (1-3) |
| A trial chamber vault, or a beaten trial spawner | 25% | counts as a chest |
| An elite or a mini-boss, killed by a player | 40% | 50% (2-4) |
| A swarm zombie or swarmling, killed by a player | 2% | 3% |
| A boss, for each player who helped | 60% (TUFF Witch, Aura Man: 75%) | 8 chips, always |
| A stage cleared, for everyone playing | 1 each | 2 each |

The wheel's **Paper Trail** slice gives 2 each as well. A boss tells everyone only when someone gets the rare one
(Fuck Moonah); the other two are a line in your own chat.

Which one it is: Knockdown 45%, Dispel Magic 45%, Fuck Moonah 10%. The numbers are `extras` in
`config/bubble-cases.json`: `chestOneUse` (0.12), `trialOneUse` (0.25), `eliteOneUse` (0.4), `swarmOneUse` (0.02),
`bossOneUse` (0.6), `bubbleBossOneUse` (0.75), `stageOneUse` (1: how many each; 1.5 is one, and a second one half the
time), and the weights `oneUseKnockdown`, `oneUseDispelMagic`, `oneUseFuckMoonah` (45 / 45 / 10). They aren't written
into the file: add the ones you want to change (0 turns a source off, and the old rare numbers were 0.03, 0.08 and
0.15). Any boss can have its own chance, `"oneUse"` in its `mobDrops` entry. Ops can also `/give` them or take them
from the creative Tools tab.

- **Knockdown** (`bubble:knockdown`): look at a mob up to 48 blocks away and use it. An anvil (the **Knockdown
  Anvil**, its own entity, not a block) appears over its head, hangs there for 2 seconds following it, then drops.
  On the ground or less than 10 blocks up, the mob is **Stunned** for half a second. Higher than that, it's knocked
  out of the air: stunned all the way down (flyers are dragged down), and the stun's 2 seconds only start when it
  lands. The anvil does no damage itself. It works on players only when PvP is on.
- **Stunned** (an effect, `bubble:stunned`): no moving and no jumping, and a mob does nothing at all, though it still
  falls. Milk and Dispel Magic take it off.
- **Dispel Magic** (`bubble:dispel_magic`): clears every bad effect on you that milk would (your good ones stay), and
  takes the wheel's effects off you alone: its potion effects, upside down, ice ground, and every timed status that's
  running (meteor rain, butterfingers, tiny or giant...) until that one ends. Everyone else keeps theirs. It leaves
  Double Matter and Midas touch (they only pay out), Fragile mode (one switch for the whole server) and run rules like
  Glass cannon. With nothing to clear it isn't used up. It also takes off the TUFF Witch's curse, and it's the one
  item you can use while Cursed.
- **Fuck Moonah** (`bubble:fuck_moonah`): every TUFF Witch and Aura Man that's loaded drops dead, for real (Aura Man
  doesn't come back), with the usual boss rewards for whoever used it and anyone near. And the player called
  creeperkiller704, if they're on, is thrown about 5 blocks in a random direction as a ragdoll (just launched, without
  Sable Ragdolls). With no bosses about and nobody to throw it isn't used up.

## Run goals (top-right HUD)

Every run has a **game mode**: a list of stages plus bonus goals, shown in the top-right corner (Destiny style: the
mode and stage, then objectives with checkboxes and progress, bonus goals, and any run modifiers with timers). Progress
is shared, and anything you did earlier in the run counts when its stage comes up. Clearing an objective or stage pays
Strange Matter to everyone, and most stages (plus the Wither, Warden and Watcher bonus goals) also hand everyone online
**case items**: right-click one (or press *Open a case*) to open it with the usual reel, sneak to open up to 5. Finishing the last stage is a **Victory** (+10 Eidolons each). The HUD stays hidden so it doesn't cover
minimaps: it slides in for 8 seconds whenever the team makes progress (changed lines highlighted in gold), then
fades out. **F4** ("Show/hide objectives" in Controls) pins it open or hides it. Pick the mode for the next world in the *Next run* tab.

- **The Full Run:** Overworld (gear up) > Nether > Aether (Slider, Valkyrie Queen) > Twilight Forest (Naga, Lich,
  Hydra) > Deep Dark (Ancient City, echo shards) > Cataclysm (2 bosses) > the End (dragon). Bonus: Wither, Warden,
  a Watcher, enchanting, taming, world tier Ascent, 5 lucky blocks, a case.
- **Boss Rush:** 2, then 8 different bosses from every mod.
- **Dragon Speedrun:** blaze rods and pearls, then the dragon.
- **Just the Dragon:** no objectives, just kill the Ender Dragon (500 Strange Matter + 3 Mod Cases).

**Editing in game (ops):** Bubble menu > Admin > *Objectives: Edit*. Pick a mode, pick a stage (or Bonus goals), remove
objectives with the ✕, or add one: type (kill / item / dimension / advancement / structure / Bubble event), ID (*Fill*
uses your held item, the mob you're looking at, or your dimension), count, HUD text (blank = automatic), Strange Matter
and an optional case reward. Stages can be added and deleted too. Changes save to `config/bubble-goals.json` and apply
to the run right away; *Use this mode for this run* switches the current run's goals (they start over at stage 1).

Modes live in `config/bubble-goals.json` (objective types: `dimension`, `advancement`, `kill` (with `ids`, `count`,
`distinct`), `item` (team total), `structure`, `custom` (`case_opened`, `lucky_block`, `apothic_roll`)), each with a
Strange Matter `reward`. Any stage or objective can also give cases: `"case": "mod"` (a case id from
`config/bubble-cases.json`: `mod`, `progression`, `weapons`, `twilight`, or your own) and optionally `"cases": 2`.
A case's `"color"` (`"#rrggbb"` or a chat colour name) tints its item. Restart after editing.

## Run modifiers (wheel slices)

The wheel can land on a modifier that lasts the whole run: **Low gravity**, **Tiny mode** (half size), **Glass cannon**
(half your max health, but 5x damage on every hit you deal, bows and modded weapons included), **Swap!** (everyone swaps
places every 5 minutes, with a countdown), **Speedrun** (kill any boss within 30 minutes: 500 Strange Matter each),
**Lifesteal** (every hit you deal heals you for 20% of the damage). Ops can force one with `/bubble modifier <id>`.

**Run buffs (1.55.0)** are the mid-run wheel's version: good news for everyone that lasts until the world ends, and
unlike a modifier a buff has levels. Landing on it again adds a level, up to its maximum; at the top it pays 100
Strange Matter each instead, so the slice is never a dud. They keep working through deaths, Another life, dimension
changes and logins, show under MODIFIERS on the goals HUD (the first few; `/bubble buffs` lists them all, for anyone),
and `/bubble wheel clear buffs` takes them off. The ten that come with Bubble, each level adding the same again:

| Buff | One level | Levels |
|---|---|---|
| **Thick Skin** | +2 hearts | 5 |
| **Fleet Foot** | +10% speed | 3 |
| **Long Arms** | +1 block of reach (blocks and mobs) | 3 |
| **Sharpened** | +10% damage dealt to mobs, with any weapon | 5 |
| **Plated** | +3 armour, +1 armour toughness | 4 |
| **Troll Blood** | half a heart back every 5 seconds | 3 |
| **Lucky Charm** | +1 Luck (better case and loot odds) | 5 |
| **Matter Magnet** | +15% Strange Matter earned (goals, kills, the wheel; not selling) | 4 |
| **Featherfall** | half fall damage, and 3 more blocks before a fall hurts (level 2: no fall damage) | 2 |
| **Quick Hands** | +10% attack speed, +20% mining speed | 3 |

What a buff does is written in its slice in `config/bubble-wheel.json`, so every number above can be changed and new
buffs added without touching the mod. A `buff` action has an `id`, a `max` (levels), a `text` (what one level gives,
for chat and the HUD) and any of: `attribute` + `amount` (+ `op`: `add`, `multiply_base` or `multiply_total`), or a
list of those in `attributes` (any attribute a player has, by id, e.g. `minecraft:generic.max_health`); `damage` (a
fraction: 0.1 is +10% dealt to mobs); `matter` (a fraction more Strange Matter earned); `regen` (health points back
every 5 seconds); `consolation` (Strange Matter each when it's already at the top, 100 if left out). What's on is kept
in the world's `bubble-buffs.json` together with what it does, so editing the wheel file never changes a run that's
already going.

## Eidolons (permanent)

A second currency that never resets (saved in `bubble-eidolons.json` in the server folder). Earned when a run ends:
1 per 100 Strange Matter you hold, 2 per stage cleared, 10 for a victory. Spend them in the shop's **Eidolons** button:

- **Upgrades:** Tough Skin (+1 heart, 3 levels), Four-Leaf (+0.5 Luck, better case odds, 4), Allowance (+50 Strange
  Matter at each run start, 5), Haggler (+5% selling, 4), Head Start (starting kit: stone, iron, then armour).
- **Cosmetics:** particle trails (hearts, flame, music, soul fire, end rod, cherry, rainbow) and titles shown above
  your head, in chat and the tab list (Gambler, Watcher Bait, Nuke Survivor, Bubble Veteran, Legend).
- **Trails** (GMod style, their own tab): a ribbon of texture along the ground behind you that narrows and fades out
  over about 1.5 seconds; everyone sees it. It always comes from your feet (1.57.0), also when you swim, crawl or fly
  with an elytra (it used to come from the middle of your body then), and your own fades out close to the camera (in
  first person, and in third person when the camera follows you through it, like gliding down), so it's never in your
  way. Plasma, Electric, Love, Smoke (25-35), Fire, Stars, Bubbles (35-40),
  Rainbow, Trans flag (60) and LOL (75). You can wear one with a particle trail. The textures are drawn by
  `tools/make_trail_textures.py`.
- **Names** (their own tab, with a preview of your own name): your name's colour in chat (anything that names you,
  including join and death messages), the tab list and above your head. Solid Gold, Aqua, Lime, Hot pink, Crimson,
  Lavender (15); gradients Sunset, Ocean, Toxic, Candy (30); animated Rainbow (55), Aurora, Inferno (50), where the
  colours flow along your name; and glowing Golden, Ghost and Void (70), where a bright shimmer sweeps across it. The
  moving ones use the **Prism** library (already in the pack for Legendary Tooltips); without it they show still. The
  server sends names in their main colour and each client draws the style (`NameStyles`, `client/FancyNames`,
  `client/PrismNames`).
- **Hall of Fame:** longest run, most wins, most runs ended (the last one to end a run wears **[Run Ender]** until the
  next run ends), biggest gambler, most bosses, luckiest unboxing, most Eidolons earned.
- **Betting:** on the ready-up screen, bet Eidolons on who ends this run (or "Nobody: we finish"). Winners split the
  pot by stake; if nobody called it, everyone gets their bet back.
- Ops: `/bubble eidolons give <player> <amount>`.

## Ready-up lobby

A new world (after Next world or Retry seed) starts in a lobby. Everyone waits near spawn in adventure mode, can't be
hurt, and no Bubble mobs spawn. A ready screen opens when you join (or press B), with who's here and who's ready.
When everyone online has pressed **I'm ready**, there's a 5-second countdown, everyone goes back to survival, and the
start-of-run wheel spins. Ops can press **Start now** any time (or `/bubble start`, also from the console). It can be
switched off for the next world in the *Next run* tab.

The ready screen shows each player's head next to their name, and a line of what this run is: the game mode,
difficulty, whether the start wheel will spin, whether random events are on, and Hardcore reset / Soul link if they're
on. A soft chime plays when someone readies up, a bell when the countdown starts, and a tick for the last 3 seconds.

## Admin tab (ops)

The Bubble menu has an **Admin** tab (laid out in groups since 1.40.0):

- **Status** at the top, updated every second: the run (number, lobby/playing, players, stages cleared), what the
  director is doing (or when the next random event is), whether the shop is open for you, and who's down or on a
  revive cooldown.
- **Run:** Start (during the lobby), Skip (kill cam / vote), Revive (everyone spectating comes back next to the
  group; at the end of a run it does Another life), Spin (the start-of-run wheel); and in red, needing a second click
  within 3 seconds: End run (goes to the vote), New world, Retry seed. Hover any of them for what it does.
- **Tuning**, a tile per page: **Shop** (the master "buying on/off" switch that used to be Close shop: off turns off
  buying and charging for everyone while Gamble, case items and selling keep working, saved as `shopClosed`; plus
  the shop windows, their timings and which tabs stay open), **Ragdolls**, **Events & director**, **Wheels** (with
  Spin now), **Objectives**, and **Rules** (revive on/off, bleed-out time, time to get someone up, the revive
  cooldown, falls that kill outright, and ragdolling when you're down).
- **Players:** Currencies.
At the end of a round, an op can **shift-click** a vote button (Next world / Retry seed / Another life) to decide it for
everyone straight away.

Every admin button (and Do it / Move / Force / Silent in the wheel and events screens) answers with a small pop-up in
the top-right corner, over any screen: "✔ Run started", "✔ Shop closed", "✔ Moved Backpacks", or a red "✖" with why it
couldn't be done ("The wheel is already spinning").

**Wheel slices: Edit** opens a screen with a tab for each wheel. Every slice has an on/off switch (off = left off the
wheel but kept in the file), a weight with - and + (how likely it is, 0 = never) and **Do it** (click twice: does that
slice for everyone now, no spin). **→ Mid** / **→ Start** moves a slice to the other wheel (it goes on the end of
that wheel's list). A slice that works differently on the other wheel has its Move button in yellow and needs two
clicks, and once moved it shows a ⚠ you can hover to read what's different: a run rule on the mid-run wheel stays on
from when it lands for the rest of the run (Sky island sends everyone to the Aether right then, Pacifist's 10 minutes
start then), and a timed status on the start wheel only lasts its few seconds or minutes. Moving is refused while a
wheel is spinning. `/bubble wheel move <slice>` does the same from chat. **Random events: Edit** opens the Events tab: random events on/off, whether random
ones are announced, how often they come (between X and Y minutes), when the next one is due, and for each event an
on/off switch, a weight, **Force** (now, announced to everyone) and **Silent** (now, nobody is told). Everything is
saved to `config/bubble-wheel.json` / `config/bubble-events.json` straight away and other ops see the change.

**Dev items (1.48.0)**, in the creative Combat tab or `/give @s bubble:prism_blade` / `bubble:chunk_eater`. They only
work for ops and players in creative; for anyone else the blade does nothing and the pickaxe mines like a bare hand.

- **Prism Blade:** an animated rainbow sword with a rainbow name. 676767 damage. Every swing, even at the air, fires a
  beam (a big spinning copy of the blade with a rainbow trail) that flies about 80 blocks, goes through every mob in
  its way and stops at walls. Blade and beam hits ignore armour, Resistance and bosses' damage caps, and the kill is
  yours, so drops and boss rewards are paid. They never hit players, armour stands or anyone's tamed pets.
- **Chunk Eater:** an animated rainbow pickaxe that breaks anything instantly. Breaking a block clears its whole chunk
  from that block down to the bottom of the world (right-click to switch to the whole chunk, top to bottom), a few
  layers a tick, with no drops. Bedrock and other unbreakable blocks stay; nothing falls in and water doesn't rush
  about. Crouch to break just the one block. If you're standing in the chunk you get Slow Falling. Each use is logged.

## TUFFium (1.49.0, 1.50.0)

A rare ore deep underground (stone and deepslate, y -64 to 0, about one block a chunk). It's the old iron ore (stone
with tan spots, `tuffium_ore_base.png`) with the spots replaced by molten ones that shift from orange to deep red in a
wave across the block and stay lit in the dark (the block gives off light and embers too). Only a **netherite
pickaxe** or better can mine it (`neoforge:needs_netherite_tool`). It drops Raw TUFFium (Fortune works; Silk Touch
gives the ore), smelted or blasted into TUFFium Ingots.

**Next ore (1.50.0):** mining one shows a panel at the top of the screen pointing at the nearest other TUFFium ore
(within 3 chunks each way, any height): an arrow that turns as you do, how far, and how far up or down. It goes after
15 seconds, when you reach it, or when that ore is gone; "No more TUFFium nearby" if there isn't one.

| Item | Stats | Sells for |
|---|---|---|
| Raw TUFFium / Ingot / Ore | | 100 / 110 / 120 |
| TUFFium Sword | 24 damage, 1.6 speed, sets what it hits on fire | ~240 |
| TUFFium Axe | 28 damage, 1.0 speed, sets what it hits on fire | ~360 |
| TUFFium Pickaxe | 14 damage, mines at speed 14, 4062 durability | ~360 |
| Armour (6 / 12 / 10 / 6) | 34 armour, 5 toughness each piece, 20% knockback resistance each | ~2640 the set |

Crafted like iron gear, and fire-proof. Item icons are the iron ones in a pulsing molten tint. Worn, the armour is
dark tuff-metal plates with molten cracks, a glowing visor and a core on the chest
(`textures/models/armor/tuffium_layer_*.png`); the molten parts are drawn again at full brightness
(`*_glow.png`, client/TuffiumGlowLayer, on players): a dim ember with some pieces on, and with the whole set a bright
pulse from orange to deep red running down from the helmet. **Molten Core** (all four pieces): no fire or lava
damage, +4 hearts, no knockback, and anything that hits you in melee is set on fire and takes 4 damage back.

**Molten Surge (1.53.0), the sword's right-click:** a molten take on Cataclysm's Ceraunus wave. Hold right-click to
charge (embers at your feet, lava sparks and a blaze growl at full charge after 1 second), let go (at least 0.4s) and
a fan of erupting magma, netherrack and glowing TUFFium blocks rolls out in front of you (100 degrees, 8 to 15 blocks
with charge; sneak to make it a ring all round you, 6 to 9 blocks). It hits monsters and anything that's after a
player (not villagers, animals, pets or players) for 10 to 20, sets them on fire and throws them up. The blocks are
block displays that burst up and sink back, never real blocks. Two **Molten Golems** (friendly iron golems, burning
but fireproof, red name) climb out beside you and fight for 30 seconds: they go after what you hit and what hits you,
set what they punch on fire, follow you if they wander off, and drop no iron. A new cast replaces your old pair.
20-second cooldown (MoltenSurge).

## Better Combat, VR, EDF Remastered, Lodestone (1.51.0)

All optional; each part only runs when its mod is installed.

- **Better Combat movesets** (`data/bubble/weapon_attributes/`, 1.52.0): TUFFium has its own animations
  (`assets/bubble/player_animations/`) and molten orange trails with a deep red edge. Sword (two-handed): Rising
  Cleave (low crouch into an upward diagonal), Whirlwind (two full spins, hits all round), Meteor Slam (arched
  windup into a lunging ground slam, 1.5x). Axe (heavy): Cleave (diagonal overhead chop) and Reap (low full-body
  sweep). The pickaxe keeps Better Combat's pickaxe swing with the molten trail; the Prism Blade swings as a katana. Better Combat doesn't
  tell the server about swings, so with it the client says when a Prism Blade swing starts and the beam still fires
  (client/CombatCompat, `prism_swing`).
- **Jump crits with Better Combat (1.53.0):** Better Combat's hit lands after the swing's wind-up, usually once
  you've landed, so vanilla's "falling" check failed and crits all but vanished. At the start of each swing the client
  now checks vanilla's crit rules (falling, not on a ladder, in water, blind, riding or sprinting) and tells the server
  (`swing_start`); that swing's hits crit for 1.5x, or your Apothic Crit Damage if it's higher, with the usual crit
  sound and sparks (Crits).
- **VR players (Vivecraft):** while VR is on, Better Combat is switched off on that player's client, so they fight
  by swinging their arms the Vivecraft way; it's back on the moment they leave VR. Desktop players keep Better Combat.
  This is what the VR Combat mod does, which is Fabric only.
- **No ragdolls in VR (1.53.0):** players in VR (asked through Vivecraft's server API) are never turned into a
  Sable ragdoll: going down they crawl instead, and the wheel's toss and Yeet and the Fuck Moonah fling skip them (Fuck
  Moonah falls back to its plain launch).
- **Ender Dragon Fight Remastered:** the dragon becomes a Bubble boss: 600 Strange Matter and 6 Eidolons to everyone
  who helped (added once to the cases file, migration `edf_dragon_v1`; change it in `mobDrops`).
- **Lodestone:** Molten Core (full TUFFium) gets glowing embers drifting up off the armour, a faint heat haze round the
  legs and the odd spark (client/MoltenFx), seen by everyone nearby.

## Pacing: fortresses and strongholds (1.53.0)

Finding the Nether Fortress and the Stronghold took too long. The objectives are the same (you still go there, fight
blazes, throw eyes and fill the portal); only the searching is shorter:

- **Closer structures in new worlds:** when a run's new world is made, it gets a `bubble_pacing` data pack: fortresses
  and bastions share a 19-chunk grid (vanilla 27) with even odds (vanilla 2 : 3), about 2.5x the fortresses, and the
  stronghold rings are at half the distance (the first ring about 640 to 1400 blocks out instead of 1280 to 2800).
  A world that's already being played is never changed (its eyes would point at strongholds that were never built).
  Off with `closerStructures` in config/bubble.json (takes effect at the next new world).
- **Fortress Locator (50) and Stronghold Locator (75)** in Essentials: one use, in the Nether and the Overworld
  respectively; a panel in the top-left corner points to the nearest one (arrow, flat distance) until you're there,
  leave that dimension, or 15 minutes pass. If none is found you keep the locator.
- **Shared finds:** the first time each player reaches a fortress or the stronghold (the vanilla advancements),
  everyone sees who found it and its coordinates, and teammates in that dimension who haven't been to one get the
  pointer to it.
- **Aircraft in the shop** (Mods, Immersive Aircraft): Quadrocopter 250, Biplane 500, Gyrodyne 750, Airship 1200.

## Random events

**The director (1.39.0, on by default):** events come when the run is quiet, not on a timer. Bubble keeps a "heat"
level that goes up when players take damage, go down, have hostile mobs after them or are fighting a boss, and fades
over about half a minute. While it's low, calm builds up; after 3 to 6 minutes of calm (`calmMin` / `calmMax` in
`config/bubble-events.json`) something happens: usually a threat, about 1 in 3 times a gift (supply drop, free spin,
ammo, or the shop opening for a minute). Nothing random is added while a fight is on, and when a real fight ends there's
a good chance of a gift once things settle. Dangerous events (rainbow horde, Evil Watcher, nuke creeper) are rarer
before the first stage is cleared, and an **Enderman pack** is three times as likely while the team has under 12 pearls
and eyes between them. Admin > Random events has a Director on/off button and shows what it's doing; `/bubble director`
does too. With the director on, that screen's minutes are the **calm** it waits for, and a row under them sets the
share of gifts (30%), the chance of a gift after a big fight (60%) and the shortest gap between two events (90 s); each
event's weight is on its own row as before. All of it applies straight away (1.39.1). Off = the old timer (every 10 to 20 minutes).

**Pearls (1.39.0):** Watchers drop 2-4 ender pearls when a player kills them (Evil Watchers 4-6), and about 1 chest in
10 has a pearl or two (`chestPearls` in the cases file's extras).

With the director off, every 10 to 20 minutes of a run (not in the lobby) something happens near a random player. Default events:

- **Rainbow creeper horde:** 100 rainbow creepers spawn 40-64 blocks out (a few chunks away) and come for you.
- **The Watcher** (16-28 blocks away) and, rarer, **the Evil Watcher**.
- **Enderman pack (1.39.0):** 6 endermen come for you. Pearls, delivered.
- **The shop's open (1.39.0, a gift):** everyone can shop for a minute.
- **Zombie siege:** 30 zombies and husks, all from one direction.
- **Gatling squad** (4 gatling skeletons), **The swarm** (a swarm zombie), **Jockey jockeys**, a **Nuke creeper**.
- **Pillager raid party:** pillagers, vindicators and a ravager from one side.
- **Phantom flock:** 8 phantoms in the sky.
- **Meteor shower** and **Lightning storm** (the wheel's timed statuses).
- **Supply drop:** a loot chest lands 20-40 blocks away with a beam of light over it (the announcement says where).
- **Free Wheel Spin:** the mid-run wheel spins by itself.
- **Ammo drop:** a barrel of ammo lands 6-14 blocks from everyone who has a gun, with 4 magazines for each gun they're
  carrying and a beam over it. It only comes up when someone playing has a gun.
- **The TUFF Witch** and **Aura Man (1.44.0):** a title warns everyone, then the boss comes for someone 8 seconds
  later with a lightning strike, like the wheel's "Summon a boss". They pay out like any boss.
- **Quantum chest (1.44.0, a gift):** a quantum chest appears behind someone (see Quantum chests).

Any event can be fired by hand from Admin > Random events (announced or silent); these three are added to an existing
`config/bubble-events.json` once.

Event mobs hunt the player they spawned near, and leave again after a few minutes (they puff away) so they don't pile
up. Announced events get a chat line, a title and a horn. Ops: `/bubble event [id] [silent]` (no id = a random one).
Event types for your own: `horde` (`entity` or `entities`, `count`, `min`/`max` distance, `side`, `air`,
`leave_after`), `status`, `supply_drop`, `wheel`, `ammo_drop` (`magazines`, `min`/`max` distance), `boss` (`bosses`,
`warning` seconds, `distance`), `quantum`.

## Start-of-run wheel

When a new world starts (Next world or Retry seed), a wheel spins for everyone as soon as the lobby ends (or 10 seconds after
the first player joins if the lobby is off).
It's drawn over the game on the left edge of the screen, big, with only its right half showing and the pointer at 3 o'clock: every name runs along its slice, so the one at the pointer reads left to right, and the slice it's on is written out beside the pointer (then the result, big). It ticks as it slows down, and whatever it lands on happens for everyone. Players who join later
still get the items.

**How a spin plays out (1.41.0, both wheels):** the wheel pops up from its centre, winds back anticlockwise a little
and eases into the spin with a small swell, which is when the pointer appears. While it spins it slowly grows, and the
pointer is a flapper: each divider that comes past pushes it down and it springs back. When it stops, the wheel shrinks
back but the slice it landed on stays the size it was, the whole wheel flashes white, and the slice, its name and the
result beside the pointer flash between white and the slice's colour.

Default slices:

- **Warship:** an Immersive Aircraft warship appears next to the group, with a stack of coal blocks.
- **Artifact for everyone:** each player gets one random artifact (anything in the `artifacts:artifacts` tag).
- **Lucky blocks:** 8 each.
- **Charm of Shrinking:** each player gets one.
- **Lifesteal:** the run-long modifier above.
- **Charged railgun:** everyone gets Oritech's Enderic Railgun, fully charged.
- **Legendary sword:** everyone gets a random unique Simply Swords weapon.
- Plus the run modifiers (Low gravity, Tiny mode, Glass cannon, Swap!, Speedrun).

Starting kits (each player gets one):
- **Backpacks:** a Sophisticated Backpacks diamond backpack.
- **Waystone network:** a warp stone and 2 waystones.
- **Air force:** a biplane or gyrodyne and 16 coal blocks.
- **Armed and dangerous:** a random TACZ pistol, loaded, with ammo.
- **Bow master:** a random Simply Bows unique bow and 64 arrows.
- **Relic haul:** 3 random artifacts (fully levelled relics).
- **Portal kit** (dropped once for the group): 14 glowstone, 2 water buckets, a diamond and 12 poppies, enough for an
  Aether portal and a Twilight Forest portal.
- **Treasure hunt:** an Explorer's Compass (find Dungeons Arise and Cataclysm structures).
- **Band camp:** a random Immersive Melodies instrument.
- **Oritech head start:** a charged exo jetpack and a charged railgun.
- **Mythic loot:** a random Apotheosis affix item, epic or better.

Run-long rules:
- **UHC mode:** no natural health regen (the gamerule); potions, golden apples and lifesteal still heal.
- **Hard world:** the shared Apotheosis world tier goes straight to Ascent.
- **Boss bounty:** the first boss killed (Cataclysm bosses included) pays 1000 Strange Matter each.
- **Double loot:** mobs killed by players drop everything twice.
- **Eternal night:** always midnight.
- **Miner's luck:** permanent Haste II and ores drop twice.
- **No hunger:** food stays at 8.5 shanks, so you never starve but never heal from food either.
- **Pacifist start:** you can't hurt mobs for the first 10 minutes, then Strength I for the rest of the run.
- **Explosive mobs:** every mob that dies goes off with a small explosion (hurts, doesn't break blocks).
- **Sky island start:** everyone is sent to the Aether together with Slow Falling, 14 glowstone and a water bucket to
  make a portal home.

## Mid-run wheel (Wheel Spins)

**Wheel Spin** items turn up in cases (rare/epic), in chests (about 3% of chests, Lootr ones included) and in Lucky
Blocks. Right-click one to spin the mid-run wheel; everyone sees it. Default slices:

- **Upside down:** everyone's view flips over for 5 minutes (the mouse and A/D still feel normal).
- **Ice ground:** the ground is as slippery as blue ice for 1 minute.
- **Super speed:** Speed VII for 60 seconds.
- **Sky drop (one of you):** one random player is teleported 100 blocks up with a water bucket in hand. MLG or die.
- **Sky drop (everyone):** the same, for everyone. (Not in the Nether: the roof's in the way.)
- **Girl Power:** Estrogen's Girl Power for 5 minutes (you can dash).
- **Jackpot:** 150 Strange Matter each.
- **Case party (1.34.0):** 5 random cases each.
- **Bonus spins (1.34.0):** 2 more Wheel Spins each.
- **MORE MORE MORE (1.41.0):** a Wheel Spin for everybody.
- **Extra Life (1.41.0):** the group banks an Extra Life. Everyone sees a totem left of their hotbar for each one
  (the row grows; past six it shows a number). When the run would end, **Another life** spends one. They're per run:
  a new world starts with none.
- **Yeet (1.38.0):** one random player is launched high into the air as a ragdoll (back up after 6 seconds). The
  landing can hurt. **Ragdoll roulette (1.38.0):** for 2 minutes, every 20 seconds one random player goes limp for 5
  seconds. Both only with Sable Ragdolls. **Fragile mode (1.37.0):** see Revive.
- **Ragdoll everyone (1.34.0):** everyone goes limp and gets tossed into the air for 10 seconds, then gets back up
  (hard landings hurt; anyone already down stays down). Only on the wheel with Sable Ragdolls installed.

Challenges (each timed one shows a countdown bar at the top of the screen and switches itself off):
- **Hotbar shuffle:** everyone's hotbar is mixed up.
- **Lights out:** Blindness for 60 seconds.
- **A Quiet Place:** a Warden digs up near the group and leaves again after 3 minutes.
- **Meteor rain:** fireballs fall around everyone for 30 seconds.
- **Locked and loaded:** 5 magazines of ammo for every gun each player is carrying (players without a gun get nothing).
- **Mob ambush:** a ring of 6 zombies, skeletons, spiders and creepers around each player.
- **Hunger drain:** Hunger V for 2 minutes.
- **Random gravity:** every 10 seconds gravity turns heavy, floaty or launches you up, for 60 seconds (no fall damage
  from it).
- **Floor is lava:** for 30 seconds every block you stand on turns to magma (sneak!). The blocks go back afterwards.
- **Butterfingers:** for 60 seconds you drop what you're holding every so often.
- **TNT rain:** lit TNT drops around everyone for 20 seconds.
- **Reverse Tag (1.56.0):** PvP tag with a prize. One random player is IT and "holds" 3 mobility items (from Cloud in
  a Bottle, Helium Flamingo, Running Shoes, Bunny Hoppers, Roller Skate, Springy Boot, Elytra with 32 rockets, a charged
  Exo Jetpack, 16 Ender Pearls). IT glows and gets Speed II and Jump Boost II to run with. Hit IT to steal the lot and
  become IT yourself (they can't be tagged for 2 seconds after a tag, and the last IT can't tag straight back for 5).
  Whoever is IT after 30 seconds keeps the items; everyone else who landed a tag gets one mobility item. A bar at the
  top shows who's IT and the time left. Tags do no damage, and IT can't hurt anyone while it's on. IT doesn't count
  toward the bubble's center during the game (running away doesn't drag the bubble along) but is still kept inside
  it. If IT leaves or dies, a random player becomes IT. Needs two players; alone, you just get the items.
- **Chunk Snap (1.54.0):** a whole chunk next to one random player is deleted, top to bottom (bedrock stays). Everyone
  gets a 10 second warning and players nearby see the chunk outlined in red. It's never a chunk a player is standing
  in, or one with chests or other storage, beds or someone's spawn point (if every chunk around them is like that,
  nothing happens). Anyone caught in the hole, or who walks into it in the next 2 minutes, gets Slow Falling.
- **Doom Beam (1.57.0):** the chunk one random player is standing in fills with a column of light from the bottom of
  the world to the top, with waves of light running up it, faster and redder as time runs out. A red **⚠ DOOM BEAM ⚠**
  title warns everyone near; whoever is inside gets **⚠ RUN ⚠** with the seconds left, and a bell counts down. After 15
  seconds the chunk is deleted, top to bottom (bedrock stays), with one last flash. Like Chunk Snap, a chunk with chests,
  storage, beds or a spawn point is never taken (then it's one next to them), and anyone caught falls slowly. The
  light is drawn by each player's game; players without Bubble only get the titles.
- **Lightning storm:** lightning strikes around everyone for 30 seconds.

Buffs:
- **Midas touch:** hitting mobs knocks gold out of them, for 2 minutes.
- **Flight:** creative-style flying for 60 seconds (Slow Falling afterwards if you were still in the air).
- **Heal & feed:** full health and food.
- **Loot pinata:** a burst of chest loot around each player.
- **Double Matter:** Strange Matter earned from goals, kills and the wheel is doubled for 5 minutes (not selling).
- **Item gift:** a random rare item each (totem, god apple, netherite, elytra, trident...).

Funny ones:
- **Hotbar swap:** everyone's hotbar moves on to the next player.
- **Tiny or giant:** everyone is randomly tiny or giant for 3 minutes.
- **Random teleport:** everyone is sent somewhere safe up to 50 blocks away.
- **Chickens everywhere:** 30 chickens, gone again after 2 minutes.

**30 more good ones (1.55.0)**, for everyone unless it says otherwise. They're added once to a wheel file that already
exists, like every new default slice (one you delete stays deleted):
- Potion effects: **Second Wind** (Regeneration II for 45 s and Absorption II for 2 minutes), **Iron Skin**
  (Resistance II, 3 minutes), **Berserk** (Strength II, 2 minutes), **Mining Frenzy** (Haste III, 5 minutes),
  **Fireproof** (Fire Resistance, 10 minutes), **Moon Boots** (Jump Boost II and Slow Falling, 3 minutes), **Lucky
  Streak** (Luck II for 5 minutes: open your cases now), **Deep Breath** (Water Breathing for 10 minutes, Dolphin's
  Grace for 5), **Untouchable** (Resistance V for 15 seconds: nothing hurts), **Big Heart** (10 extra hearts for 5
  minutes, and healed to full).
- Items, each: **Golden Feast** (32 golden carrots, 3 golden apples), **Diamond Shower** (5 diamonds), **Pearl Pouch**
  (8 ender pearls), **Guardian Angel** (a totem of undying), **Chip Stack** (10 Table Chips), **Scratch Cards** (3),
  **Shop Key** (1), **Paper Trail** (2 one-use items), **Arsenal** (2 Weapon Cases).
- Company: **Bodyguards** (3 iron golems near the group for 5 minutes), **Wolf Pack** (2 wolves each, already tamed to
  you).
- Things done for you: **Level Up** (15 levels), **Field Repairs** (everything you carry and wear is repaired),
  **Blessing** (the item in your hand is enchanted as a level 30 table would, or else the first thing you carry that
  can be; with nothing like that you get an enchanted book), **Smelter** (the raw ores and ore blocks in your
  inventory come out smelted; with none you get 8 iron ingots), **Payday** (15% of your Strange Matter on top, at
  least 75 and at most 600), **Shop's Open** (the shop opens for 2 minutes; where shop windows are off, 75 Strange
  Matter each instead).
- Timed, with a countdown bar: **Magnet** (dropped items and XP within 10 blocks fly to whoever is nearest, 5
  minutes), **Double Drops** (mobs killed by players drop everything twice, 5 minutes), **Power Surge** (everything
  you do to a mob hits twice as hard, 45 seconds). Dispel Magic leaves these three on.

**10 run buffs (1.55.0):** Thick Skin, Fleet Foot, Long Arms, Sharpened, Plated, Troll Blood, Lucky Charm, Matter
Magnet, Featherfall and Quick Hands last for the rest of the run and level up when they land again. See *Run
modifiers* above for what each does.

Both wheels are in `config/bubble-wheel.json` (`slices` is the start-of-run wheel, `midrun` the mid-run one). Each slice
has a name, colour, optional weight and a list of actions: `give` (add `"charged": true` for energy items),
`give_random` from a tag, `give_one_of` a list, `summon` (optional `count`, `radius`, `leave_after` seconds), `drop`,
`command`, `modifier`, `effect`, `fx` (`upside_down` / `ice`), `skydrop`, `matter`, `status` (a timed one: `meteor_rain`,
`tnt_rain`, `lightning`, `random_gravity`, `floor_is_lava`, `butterfingers`, `midas`, `flight`, `double_matter`, `size`),
`shuffle_hotbar`, `swap_hotbars`, `heal`, `teleport`, `ambush`, `loot`, `extra_life` (optional `count`), `chunk_snap`
(optional `warning` seconds and `distance` in chunks, default 10 and 2), `doom_beam` (optional `warning` seconds, 15), `reverse_tag` (`seconds`, `bundle` size and a
`pool` of gives; an entry can be a list of gives handed out together). New in 1.55.0: `buff` (a run buff, see *Run
modifiers*), `xp` (`levels`), `one_use` (`count`), `repair`, `enchant` (`level`), `smelt` (`otherwise`: iron ingots when
there's nothing to smelt), `pets` (`entity`, `count`; tamed to each player when it's an animal that can be),
`matter_percent` (`percent`, `min`, `max`), `shop_window` (`seconds`, and `otherwise`: Strange Matter when shop windows
are off), `cases` can name one kind (`"case": "weapons"`), and three more timed statuses: `magnet` (`amount`: reach in
blocks), `double_drops`, `power_surge` (`amount`: the damage multiplier). Actions can have `"who": "all" | "spinner" | "random"`. Add as many as you
like, then `/bubble wheel reload`. Ops can spin with `/bubble wheel` (start-of-run) or `/bubble wheel midrun`. The
start-of-run wheel can be switched off for the next world in the *Next run* tab.

**Fixed in 1.41.0:** a wheel file that Bubble made new got every mid-run slice a second time on the server's second
start. That no longer happens, and a file it already happened to has the second copies taken out once (only copies
that are still exactly the same as the first: one you changed is left alone).

## Better prizes (Enchanted, Apothic, Factory New)

When a case prize is gear (swords, bows, armour, tools), it can come out better, like a skin's wear in CS:

- **Enchanted** (15%): enchanted as if at an enchanting table (level 15-30).
- **Apothic** (8%): a random Apotheosis rarity with affixes.
- **★ Factory New** (3%): both, with strong enchantments (level 35-45) and at least a rare rarity. Everyone hears about it.

The prize shows its glint on the reel and the label in its tooltip and the chat line. The chances are
`conditions` in `config/bubble-cases.json` (`enchanted`, `apothic`, `factoryNew`). Ops: `/bubble odds case <case> [opens]`
opens it that many times for nobody and counts the tiers and the better prizes.

**Guns too (1.41.0, with Apotheosis):** a gun Bubble gives out (a case, the wheel, `/bubble gun`) has the same chances
of coming **Apothic** or **★ Factory New**. Guns can't be enchanted, so there's no Enchanted gun, and a Factory New
gun gets an epic or mythic rarity, the best there are. See Guns for what that does.

**Big prizes have a sale cap.** A case prize worth far more than its tier (ProjectE's red matter gear sells for tens
of thousands by its recipe) sells for at most 40 / 100 / 250 / 600 / 1,500 Strange Matter each (Common to Legendary).
Only those prizes are marked ("Case prize: sells for up to ..." in the tooltip); ordinary ones are left alone so they
still stack. The "sells back for about" numbers in the log count the cap.

**How rare things look (Prism).** With the Prism library (in the pack for Legendary Tooltips):
- Epic prizes shimmer and Legendary ones flow gold: on the case screen, in the chat broadcast (shift-click the name to
  put "[Legendary] ..." in your chat box) and in the prize's tooltip (gear only). **★ Factory New** shimmers too.
- Case editor: a **name style** for each case (plain colour, Legendary gold, Epic shimmer, Factory New, or any Eidolon
  name colour). It shows on the case item and its shop tile (`"style"` in the case's JSON).
- Apotheosis elites' names pulse above their heads.
- Shop tiles and the sell slot show item names in the item's own colour (rarity, name colour).
- The YOU'RE DOWN title and the bleed-out seconds flash faster as time runs out, the down cam title breathes, and
  Strange Matter gains shimmer.

Without Prism the same things show in still colours.

## Bosses (Cataclysm, 1.29.0)

- **Everyone who helped is paid.** When one of Cataclysm's bosses dies, every player who hurt it, or was fighting
  within 48 blocks, gets its Strange Matter and Eidolons, a **Boss Case** (1 in 4 also a Wheel Spin) and a boss kill
  in the hall of fame. Machines' fake players don't count. The server is told who did it and how long it took
  ("⚔ Ignis has fallen! Taken down by ... in 4m 12s"), and it goes in the run log.

  | Boss | Strange Matter | Eidolons |
  |---|---|---|
  | Ender Guardian | 200 | 3 |
  | Netherite Monstrosity, Ancient Remnant, Maledictus | 300 | 4 |
  | The Leviathan, Scylla | 350 | 5 |
  | Ignis, The Harbinger | 400 | 5 |

- **Boss cam.** A moment after the kill, everyone in that world sees the last 3 seconds from over the killer's
  shoulder, slowing down for the final hit, with the boss and everything else in it ("You took down Ignis"). Same
  setting and skip as the down cam.
- **Mini-bosses** pay well and now and then drop a Boss Case (by `/bubble mobpower cataclysm`: health and damage):
  Clawdian 70, Amethyst Crab / Kobolediator / Aptrgangr / Prowler 60, Coralssus / Ender Golem / Wadjet 50, Coral Golem
  25, plus a little for Hippocamtus, Ignited Revenant / Berserker and Deepling Brute.
- **Mini-boss elites** (Apotheosis): Voidforged Golem, Kobolediator Champion, Wadjet Matriarch, Coralssus Titan, Prowler
  Prime, Aptrgangr Jarl, Amethyst Colossus, Clawdian Tyrant, Berserker Warlord. More health and damage, pulsing names,
  triple drops. Ones built into structures get a 12% roll the first time they load. `/bubble elite <mob>` spawns one.
- **Boss Case** (300 in the Gamble tab, or from bosses; odds 55 / 28 / 12 / 4 / 1%): boss metals and the structure
  eyes (common/uncommon), Meat Shredder, Tidal Claws, Ancient Spear, Immolator, Cursed Bow, Ignitium/Cursium helmets
  and boots, boss accessories (rare), Astrape, Ceraunus, Annihilator, the forges, Gauntlet of Guard, Ignitium and
  Cursium chest/legs, shoulder cannons, Ignitium katana and twinblade (epic), The Incinerator, Gauntlets of Maelstrom
  and Bulwark, Soul Render, Ignitium Elytra Chestplate, Laser Gatling (legendary).
- **Mid-run wheel: "Summon a boss".** A random boss from the pool comes for one random player, 20 blocks off, after
  a 10 second warning: a Cataclysm boss (Ender Guardian, Netherite Monstrosity, Ignis, Maledictus, Ancient Remnant or
  an awake Harbinger), or since 1.41.0 **the TUFF Witch** or **Aura Man** (see Creepers and other mobs). Change the
  list in the wheel file: `{"type":"boss", "bosses":["cataclysm:ignis", ...], "warning":10, "distance":20}` (NBT in
  braces after an id is allowed). The two new ones are added to an existing file's list once; take them out and they
  stay out.
- **The TUFF Witch and Aura Man pay like bosses (1.41.0):** everyone who helped gets 80 Strange Matter (the witch) or
  100 (Aura Man), 1 Eidolon, a Boss Case and the rest. Aura Man pays once, on its second death, also when it runs out
  of health by itself. These two are the only bosses that give the one-use items: about 1 in 7 for each helper.
- All of it is in `config/bubble-cases.json` → `mobDrops` → `mobs` (`"boss": true`, `"matter"`, `"eidolons"`,
  `"bossCase"`). Ops: `/bubble bosstest kill <mob>` (a stand-in player kills one where you are and is paid) and
  `/bubble bosstest summon <mob>` (the wheel's arrival, without the warning).

## More in the cases (1.29.0)

- **Weapon Case:** the rest of Simply Swords (iron/diamond/netherite cutlasses, twinblades, halberds..., the runic
  set, and the uniques: Soulkeeper, Harbinger, Sunfire... in Epic; Bramblethorn, Livyatan, Molten Edge, Stars Edge,
  Storm's Edge, Whisperwind, Thunderbrand... in Legendary), Aether swords (Holy, Lightning, Vampire, Valkyrie Lance,
  Hammer of Kingbdogz, Phoenix Bow), more bows, the Chainsaw, and 33 more guns by how good they are: pistols, SMGs
  and shotguns in Rare (Glock, M1911, Uzi, MP5, UMP45, M870...), the Vector, MP7, Taurus, SKS, M700, M4A1, AK-12, SVD,
  MK14... in Epic, and the HK416, SCAR-L/H, AUG, FAL, MCX Spear, AA-12, RPK, PKM and M107 in Legendary.
- **Armor Case** (new, 150): armour from every mod by armour and toughness. Iron, bronze, copper, ironwood (common);
  diamond, steel, steeleaf, gravitite, Exo (uncommon); knightmetal, yeti, fiery, osmium, Neptune, emerald (rare);
  netherite helm/boots, refined obsidian, Valkyrie, Phoenix, crystal, MekaSuit helmet/boots, Dark Matter (epic);
  netherite chest/legs, MekaSuit body/pants, Phoenix chest/legs, Dark Matter chest/legs, Red Matter, Gem helmet,
  Exo jetpack elytra (legendary).
- **Mod Case:** Artifacts accessories (rare/epic), backpacks and upgrades, aircraft (quadrocopter up to the warship),
  Mekanism scuba gear, teleporter and flamethrower, Oritech jetpacks, AE2 portable cells, Aether rings and staffs,
  a couple of guns, and more basics.
- **Progression Case:** a full early game (tools, food, anvil, brewing stand, books) up to beacons, netherite
  templates, conduits, shulker boxes, end crystals and netherite blocks.
- **Aircraft Case (1.57.0, Gamble tab, 250, with Immersive Aircraft):** coal blocks to fly on, hulls, engines, sails,
  propellers, boilers and a telescope (common); the Quadrocopter, Gyrodyne and Bamboo Hopper, the first upgrades
  (Enhanced Propeller, Eco Engine, Gyroscope, Improved Landing Gear, Hull Reinforcement) and the Heavy Crossbow
  (uncommon); the Biplane and Airship, the better upgrades (Nether Engine, Steel Boiler, Industrial Gears, Sturdy Pipes,
  Advanced Gyroscope) and the Rotary Cannon (rare); the Cargo Airship, Electronic Gyroscope and Bomb Bay (epic); the
  Warship (legendary). Odds 55 / 28 / 12 / 4 / 1%. Added once to an existing `config/bubble-cases.json` and shop.
- ProjectE's **Gem of Eternal Density** and **Void Ring** are off too (they turn items into other items by EMC).

## Mods in the cases and shop (1.28.0)

Gear goes in the Weapon Case by how hard it hits (melee damage x attack speed, from `/bubble gearpower <mod>`), next
to what's already there (iron Simply Swords ~9-12, diamond ~10-14, netherite 12.8):

| Tier | Weapon Case additions |
|---|---|
| Common | Bronze, Lapis and Refined Glowstone swords (Mekanism Tools), Nether/Certus Quartz swords (AE2), Copper, Amethyst and Nether swords, Sharpened Boomerang (Cyclic) |
| Uncommon | Steel and Osmium swords, Fluix Sword, Emerald Sword, Magic Boomerang, Fire and Ice scepters, Charged Staff |
| Rare | Electric Bow (Mekanism), Evoker Fang, Lightning and Missile scepters (Cyclic), Matter Cannon (AE2), Dark Matter Hammer |
| Epic | Refined Obsidian Sword (19 dps), Crystal Sword (Cyclic, 23), Dark Matter Sword (21), Atomic Disassembler, Rainbow Cannon |
| Legendary | Red Matter Sword (27), Red Katar (38), Red Morningstar, Refined Obsidian Paxel (27) |

The Mod Case gets metals, crystals and circuits (common/uncommon), jetpack, free runners, wireless terminal, Cyclic
charms, Philosopher's Stone (rare), Heart Container, Charm Talisman, Refined Obsidian and Crystal chestplates, HDPE
elytra, Meka-Tool, Dark Matter chestplate (epic), MekaSuit bodyarmor, Red Matter chestplate and Soulstone (legendary).
New shop tabs: **Mekanism**, **Applied Energistics**, **Cyclic** and **Gadgets** (Chisels & Bits, Dark Utilities),
priced well above what each sells for. Without a mod, its rows and case entries just don't show.

**ProjectE without transmutation.** Turning EMC back into items let you buy something, turn it into EMC, make
cheaper-per-EMC items and sell those for more than you paid, forever. So the Transmutation Table and Tablet, Energy
Condensers and the Mercurial Eye can't be crafted (taken out again after `/reload`), placed or used. The Philosopher's
Stone's fixed swaps stay, except any whose result sells for clearly more than what goes in (1 gold to 8 iron, 1
emerald to 2 diamonds); the way back (8 iron to 1 gold...) stays since it only loses Strange Matter. Alchemy, Dark and
Red Matter gear, rings and amulets all work. The server log lists what was removed (`TransmutationOff`).

Selling: an ingredient that stays in the crafting grid (the Philosopher's Stone, AE2's cutting knives) no longer adds
to what the result is worth (it made ProjectE's alchemy prices snowball tenfold).

Ops: `/bubble gearpower <mod>` lists a mod's gear strongest first (damage, speed, armour, durability, rarity, sell
value); `/bubble gearpower <mod>+` lists every item with its sell value. Both also go to the log.

## Guns (TACZ)

With TACZ installed, guns are super rare: in the Weapon and Mod cases' legendary tier, in about 0.6% of chests, in Lucky
Blocks, and on about 1 in 500 zombies, skeletons, piglins and illagers (they drop it with ammo). Every gun comes with a
full magazine and a stack of its ammo.

**Mobs with guns shoot (1.57.0), badly.** A gunner aims for a moment before its first shot, fires short bursts (single
shots with pistols and rifles) with long pauses between, needs to see you, and reloads slowly when its magazine is
empty, and walks at you the way that mob always does. It aims down the sights, so the gun's own hip-fire spread doesn't
add up, and is off by a few degrees every shot: it lands about 2 shots in 5 at 5 blocks, 1 in 6 at 10 and 1 in 20 at
20. Its bullets do half damage, and your armour counts in full against them. `mobGuns` in `config/bubble.json`:
`shoot` (false: they just carry it, as before), `spread` (6 degrees; more misses more), `damage` (0.5) and `range` (32
blocks). Ops: `/bubble gunner [gun]` puts a gunner zombie in front of you. Rocket and grenade launchers are left out. The chances are in
`config/bubble-cases.json` under `extras` (`chestWheelSpin`, `chestGun`, `mobGunChance`).

**Damage and armour:** guns hit much softer than TACZ's defaults (40%: TACZ's `DamageBaseMultiplier = 0.4` in the
server's `config/tacz-server.toml`; players don't need to change anything), but bullets go through 80% of armour
(`gunArmorPen` in `config/bubble.json`, 0 to 1). On top of that, each gun's own armour-piercing share still ignores armour
completely, so a gun like the P90 goes through almost all of it.

**Ammo:**

- **Ammo Crate** (30) and **Big Ammo Crate** (70) in the shop's Guns tab: 3 or 8 magazines for every gun you're carrying
  (one lot per kind of ammo, at least 10 rounds). You need a gun on you; with none you aren't charged.
- The **Ammo drop** random event and the **Locked and loaded** mid-run wheel slice.
- Ops: `/bubble ammo <players> [magazines]`.

**Attachment Case** (400, in the Gamble tab; bought as an item like every case since 1.55.0): when you open it, it's a
case made for the gun you're holding (or the first one you carry). Without a gun it stays unopened. It
only has attachments that fit that gun and aren't already on it. Grips, lasers and bayonets are common; sights, stocks
and muzzle brakes uncommon; scopes and small extended mags rare; silencers, thermal scopes and bigger mags epic; the
biggest mags and special rounds (hollow point, armour piercing, incendiary, slug...) legendary. Factory parts and
high-explosive rounds are left out. Its odds are the usual case odds, or `attachmentOdds` (5 numbers) in
`config/bubble-cases.json`. Ops: `/bubble attachments <gun>` lists what it has for a gun.

**Gems and affixes (1.41.0, with Apotheosis):** a gun counts as a weapon for Apotheosis, so it can be reforged, get
a rarity with affixes, and hold gems: a gem's **Weapons** line is the one a gun gets. Every gun has 1 socket, an
Apothic one at least 2 and a Factory New one at least 3 (a rarity or a Sigil of Socketing can add more). Socket a gem
the usual way, in a smithing table.

- Critical hit chance and damage, and armour and protection piercing and shredding, count for bullets as they are
  (Apothic Attributes does that for anything you shoot).
- **Fire damage, cold damage, life steal, damage from the target's current health**, and whatever the gun's gems and
  affixes do "on hit" (potion effects and so on) are only ever done for melee hits, so Bubble does them when a bullet
  lands. Each lands at most twice a second on one target, the pace of a sword, or an automatic would multiply them by
  its rate of fire.
- Those are **25% stronger from an Apothic gun and 50% from a Factory New one**; the gun's tooltip says so.
- Attack damage, attack speed and knockback gems only help the gun's melee bash, and the durability gem does nothing
  (guns don't wear out).
- A side effect: the shop's Apothic Roll can now pick a gun, and guns found as loot can come with Apotheosis affixes.
- Ops: `/bubble gun <players> <gun> apothic` or `factory_new` gives one in that condition.

## Video tab (shop)

The shop's **Video** tab has a link box: paste a YouTube / Twitch / video-file link, pay (250 Strange Matter by default;
ops change it in Edit mode like any price) and it plays in a window at the top left of everyone's screen, through
WaterMedia (the library WaterFrames uses). One video at a time, a new one can start 20 seconds after the last, people
who join mid-video catch up, and it closes when it ends. **F7** hides and mutes it just for you. Ops: `/bubble video stop`.

## Accessories (Curios, Artifacts, Relics)

- Right-click an accessory to put it on straight away (a free slot, or it swaps with what's there).
- Artifacts (Reliquified Artifacts) and other relics are fully levelled as soon as they're in your inventory: max level,
  every ability unlocked, researched and maxed, best stats (Relics' own "maximize").
- A death that ends the run keeps your accessories with the rest of your inventory for "Another life".
- **Artifacts leave other players alone (1.57.0).** Because they come fully levelled, every hidden upgrade is on, and
  many of them hit teammates too. Nothing an artifact does reaches another player any more; on mobs they work as
  before, and the wearer keeps their own bonuses and protection:
  - **Areas:** the Whoopee Cushion's push, paralysis and toxic cloud, the Bunny Hoppers' push when you jump, the
    blindness where a Chorus Totem or Warp Drive teleports, the Fire Gauntlet's splash and sparks, the Golden Hook's
    pull, the Withered Bracelet's spreading wither and the Shock Pendant's jumping spark.
  - **Hitting a player:** no bonus damage, fire, wither, stun or extra knockback, no lifesteal, no broken shields, and
    the Golden Hook can't take what they're holding. The hit itself does its normal damage.
  - **Being hit by a player:** the Flame, Thorn and Shock Pendants, the Cross Necklace, the Villager Hat's golems and
    blocking with the Umbrella don't hit back.
  - Only the Artifacts mod's items; Relics' own relics are unchanged. `"artifactsHitPlayers": true` in
    `config/bubble.json` (then restart) gives the mod's own behaviour back. It's done in the `Artifact*Mixin` classes,
    which match Reliquified Artifacts 1.0.9: check them when that mod updates, they're skipped quietly if it changes.

## Joining problems

If joining hangs on *Connecting* or *Loading terrain* for more than 5 seconds, a **Rejoin** and a **Leave** button
appear in the middle of the screen. If joining fails, the disconnected screen has a **Rejoin** button.

## Estrogen and WaterFrames

The shop has an **Estrogen** tab (pills, patches, thigh highs, the Rosy Maple Elytra...) and a **Screens** tab
(WaterFrames frames, TVs and projectors that show a picture or video from a link). Estrogen items are also in the Mod
Case and Lucky Blocks, and Girl Power is a mid-run wheel slice.

## Pre-game setup ("Next run" tab)

The Bubble menu has a second tab. Ops can change, everyone can look:

- **Lucky blocks in the world:** Off / Rare / Normal / Common / Lots, on the surface and in caves.
- **Rainbow creepers**, **rainbow creeper speed** (1x-100x), **nuke creepers**, **gatling skeletons**, **watchers**,
  **Jockey Jockeys**, **swarm zombies**, **the TUFF Witch** and **Aura Man** (1.41.0): apply now.
- **Start-of-run wheel:** On / Off for the next world.
- **Difficulty** and **seed** for the next world.
- **Structures, per mod** (Vanilla, When Dungeons Arise, Twilight Forest, the Aether...): Off / Rare / Normal / Common /
  Lots. Off stops that mod's structures from generating at all.
- Hover a row's name to see what it does.

World settings can't change a world that already exists, so they're written to a data pack (`bubble-next-datapack/` in
the server folder) every time they change. When a run ends (Next world or Retry seed), that pack goes into the new
world's `datapacks/bubble_pregame`. Files for mods that were removed in the meantime are left out, so the world still
loads. Another life keeps the current world, so nothing changes. Settings are saved in `config/bubble-pregame.json`.

## Apotheosis world tiers (shared)

Everyone skips Apotheosis's World Tier tutorial automatically, so affixes and gems work straight away (no "This item has
an unknown power" until you open the World Tier screen).

When Apotheosis is installed, world tiers are shared by everyone:

- When anyone unlocks a tier (Frontier, Ascent, Summit or Pinnacle, by meeting its advancement's requirements),
  everyone gets it unlocked and switched to it straight away, with a message in chat.
- Going into the Nether (or joining while someone is there) unlocks and activates **Ascent** for everyone.
- Players who join later catch up when they log in. Tiers only go up. You can still pick a lower tier yourself in
  Apotheosis' world tier screen; Bubble only moves people up when the shared tier rises.
- It's saved per world (`world/bubble-tiers.json`), so a new world after a hardcore reset starts at Haven again.
  "Another life" keeps it.
- `/bubble tier` shows the shared tier; ops can raise it with `/bubble tier <frontier|ascent|summit|pinnacle>`.

## Screens and GUI scale

The Bubble menu is only as tall as the window: when its tab doesn't fit (the Admin and Next run tabs at GUI scale 3 or 4,
say) the middle scrolls with the mouse wheel, with a scroll bar on the right, and the text stays full size. The
structures list is part of that scroll. The Shop and post-game screens shrink to fit when the window is too small at
your GUI scale, so they never get cut off. At sizes where they fit, nothing changes.

## Commands

- `/bubble` opens the settings screen; `/bubble status` prints them.
- Ops: `/bubble revive [on|off] [seconds]` shows or changes revive (see Revive).
- Ops: `/bubble revive cooldown|fall [n]`, and `/bubble shopwindow on|off|open <players> [seconds]` (see the shop).
- Ops: `/bubble currency matter|eidolons give|take|set <players> <amount>` and `/bubble currency list`: anyone's
  Strange Matter (this world) or Eidolons (forever), online or offline. The same is in the Bubble menu > Admin >
  **Currencies** (type an amount, then + gives, - takes, = sets on any row). Changes are told to ops and the player and
  go in the run log.
- Ops: `/bubble radius <2-500>`, `enable|disable`, `edge teleport|push|wrap`, `team on|off`, `netcheck <mod>`, `shape ring|sphere`, `wraptest` (where bubble wrap would put someone leaving in 8 directions round you), `soullink on|off`,
  `hardcore on|off`, `newrun` (end the run now), `next` (skip the kill cam / end the vote now),
  `decide next|retry|life`, `seed <seed>|random`, `matter give <player> <amount>`, `shop reload`, `tier <name>`,
  `apothloot <player> [common|uncommon|rare|epic|mythic]` (a random Apotheosis item; the lucky blocks use it).
- Ops: `/bubble start` (end the lobby), `/bubble wheel [reload|midrun]`, `/bubble wheel clear [status]` (take wheel statuses off: a run modifier, a timed status, `upside_down`, `ice`, `effects`, or everything), `/bubble wheel apply <slice>` (do one slice right now, no spin), `/bubble wheel move <slice>` (move it to the other wheel), `/bubble event [id] [silent]` (force a random event), `/bubble givecase <players> <case> [count]`,
  `/bubble givespin <players> [count]`, `/bubble gun <players> [gun] [apothic|factory_new]`, `/bubble ammo <players> [magazines]`,
  `/bubble attachments <gun>`, `/bubble odds mob|elite <mob> [n]`, `/bubble odds case <case> [n]`, `/bubble elite <mob>`, `/bubble mobpower <mod>` (a mod's mobs by health, armour and damage), `/bubble bosstest kill|summon <mob>`, `/bubble nuke [pos]` (a Lucky Block can do this), `/bubble gunner [gun]`,
  `/bubble structure save|place|goto|list` (see Bubble structures).
- Everyone: `/bubble vote next|retry|life`, `/bubble saveseed`, `/bubble seeds`, `/bubble matter`, `/bubble matter worth <item>`,
  `/bubble buffs` (the wheel's run buffs that are on). Ops: `/bubble wheel clear buffs` takes them off.
- Settings are saved in `config/bubble.json`, favourite seeds in `bubble-seeds.json`.

## Installing

- **Server:** a NeoForge 21.1.267 server with `bubble-neoforge-1.41.0.jar` in `mods/`.
- **Players:** the MoonahBubbleHC instance (Minecraft 1.21.1, NeoForge 21.1.267) with `bubble-neoforge-1.41.0.jar` in its
  mods folder (also in `MoonahMC2026/client-extras/`). Players without the mod can still join, but they get no screens,
  forcefield, replay, shop or sell slot. They can still vote with `/bubble vote`.

## Building

```
set JAVA_HOME=%APPDATA%\PrismLauncher\java\java-runtime-epsilon
gradlew build
```

Gradle runs on Java 25; NeoForge's tools also need a Java 21, which `gradle.properties` points at Prism Launcher's
(`java-runtime-delta`). The jar ends up in `build/libs/`. `gradlew runServer` starts a test server in `run/`.

## Differences from the Fabric version

- Payloads, commands and settings files are identical, so the server-side behaviour and the test script are the same.
- Death handling: NeoForge's `LivingDeathEvent` keeps the inventory for "Another life", and a small mixin at the end of
  `ServerPlayer.die` runs the rest (like Fabric's after-death event).
- No client mixins: NeoForge already exposes the inventory screen's position and hovered slot.
- `moonahmc.bubble.net` has small stand-ins for Fabric's networking classes so the rest of the code didn't change.
