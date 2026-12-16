"""Makes a Prism Launcher instance for trying the Saprocelestial Wither by yourself, in singleplayer.

The real pack can't be played without its server (Bubble and AutoModpack talk to it), so this makes a second instance
next to it: Minecraft and NeoForge at the same versions, a copy of every mod your pack instance has except Bubble and
AutoModpack, and this mod's freshly built jar. The pack's settings, gun packs, shader packs and resource packs are
copied too (once), so it plays like the pack.

Usage, from this folder, after `gradlew build`:
    python make-test-instance.py              all the pack's mods
    python make-test-instance.py --fight      the mods a fight meets: guns, gear, HUD and rendering mods (FIGHT below)
    python make-test-instance.py --minimal    only GeckoLib, Sodium, Iris, JEI, Jade, TACZ (starts much faster)
    python make-test-instance.py --mods tacz,jade,distanthorizons      your own list of mod ids
With a list, every mod on it is copied together with the mods it can't run without.

Options:
    --shader <name>    turn on a shader pack from the instance's shaderpacks folder, by the start of its file name
                       (--shader BSL). `--shader off` turns shaders off.
    --prism <folder>   Prism Launcher's data folder (default: %APPDATA%/PrismLauncher)
    --from <name>      the instance to copy mods from (default: MoonahBubbleHC)
    --name <name>      the instance to make (default: SaprocelestialTest)

Run it again after every build: it replaces the instance's mods (this one included) and keeps your worlds and settings.
Then: Prism Launcher > SaprocelestialTest > Launch > make a creative world > see README.md for the commands.
"""
import glob
import io
import json
import os
import shutil
import sys
import tomllib
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
# never copied: they need the pack's server (and an older copy of this mod would clash with the new one)
LEAVE_OUT = ("bubble", "automodpack", "saprocelestial")
MINIMAL = ("geckolib", "sodium", "iris", "jei", "jade", "tacz")
# --fight: what a fight in the pack runs into, without the pack's machines, worlds and menus
FIGHT = (
    "geckolib",
    # drawing: the renderer, shader packs, far terrain, the mods that decide what is drawn at all
    "sodium", "iris", "distanthorizons", "entityculling", "moreculling", "modernfix", "ferritecore", "lithium",
    # what sits on the screen during a fight
    "jei", "jade", "journeymap", "appleskin", "advancementplaques", "legendarytooltips",
    # weapons and gear
    "tacz", "apotheosis", "simplyswords", "simplybows", "cataclysm", "artifacts", "relics", "reliquified_artifacts",
    "curios", "mekanism", "mekanismtools", "immersive_aircraft", "aether",
    # players: how they move, look, die and sound
    "notenoughanimations", "skinlayers3d", "ragdoll_corpse", "ragdoll_reactions", "sound_physics_remastered",
)
# copied from the pack instance's game folder the first time only
EXTRAS = ("options.txt", "config", "tacz", "shaderpacks", "resourcepacks", "fancymenu_data", "defaultconfigs")


def option(name, default):
    if name in sys.argv:
        at = sys.argv.index(name)
        if at + 1 >= len(sys.argv):
            sys.exit(__doc__)
        return sys.argv[at + 1]
    return default


def properties(path):
    out = {}
    for line in open(path, encoding="utf-8"):
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            out[key.strip()] = value.strip()
    return out


def mod_info(jar):
    """(the mod ids a jar brings, the mod ids it can't run without). The jars packed inside it count too: the Aether
    carries Accessories, and Accessories needs owo-lib, which is a jar of its own."""
    ids, needs = [], []

    def read(z, depth):
        try:
            toml = tomllib.load(io.BytesIO(z.read("META-INF/neoforge.mods.toml")))
        except Exception:
            toml = {}
        ids.extend(m.get("modId", "") for m in toml.get("mods", []) if isinstance(m, dict))
        dependencies = toml.get("dependencies", {})
        for deps in (dependencies.values() if isinstance(dependencies, dict) else []):
            # usually a list of tables ([[dependencies.modid]]), now and then one table ([dependencies.modid])
            for dep in (deps if isinstance(deps, list) else [deps]):
                if not isinstance(dep, dict) or not dep.get("modId"):
                    continue
                kind = str(dep.get("type", "required")).lower()
                if kind == "required" and dep.get("mandatory", True) and dep.get("modId") not in ("minecraft", "neoforge"):
                    needs.append(dep.get("modId"))
        if depth < 3:
            for inner in z.namelist():
                if inner.endswith(".jar") and inner.startswith(("META-INF/jarjar/", "META-INF/jars/")):
                    try:
                        with zipfile.ZipFile(io.BytesIO(z.read(inner))) as nested:
                            read(nested, depth + 1)
                    except Exception:
                        pass

    try:
        with zipfile.ZipFile(jar) as z:
            read(z, 0)
    except Exception:
        return [], []
    return ids, [n for n in needs if n not in ids]


def plain(text):
    return "".join(c for c in text.lower() if c.isalnum())


def pick(found, wanted_ids):
    """The jars for these mod ids and for everything they can't run without. Returns (jars, ids nothing provides)."""
    info = {base: mod_info(path) for base, path in found.items()}
    by_id = {}
    for base, (ids, _) in info.items():
        for mod_id in ids:
            by_id.setdefault(mod_id, base)

    def provider(mod_id):
        if mod_id in by_id:
            return by_id[mod_id]
        # library jars carry no mod id: go by the file name (kotlinforforge-5.13.0-all.jar)
        for base in sorted(found):
            if plain(base).startswith(plain(mod_id)):
                return base
        return None

    wanted, missing, queue = set(), [], list(wanted_ids)
    while queue:
        mod_id = queue.pop()
        base = provider(mod_id)
        if base is None:
            if mod_id not in missing:
                missing.append(mod_id)
        elif base not in wanted:
            wanted.add(base)
            queue += info[base][1]
    return wanted, missing


def turn_on_shader(game, start):
    """Sets Iris to use the shader pack whose file name starts with `start` (or turns shaders off)."""
    cfg = os.path.join(game, "config", "iris.properties")
    lines = [l.rstrip("\n") for l in open(cfg, encoding="utf-8")] if os.path.exists(cfg) else []
    if start.lower() == "off":
        pack = None
    else:
        packs = [f for f in sorted(os.listdir(os.path.join(game, "shaderpacks"))) if f.lower().endswith(".zip")] \
            if os.path.isdir(os.path.join(game, "shaderpacks")) else []
        match = [f for f in packs if f.lower().startswith(start.lower())]
        if not match:
            sys.exit(f"No shader pack starting with '{start}' in the instance's shaderpacks folder (there: {', '.join(packs) or 'none'}).")
        pack = match[0]
    keep = [l for l in lines if not l.startswith(("enableShaders=", "shaderPack="))]
    keep.append("enableShaders=" + ("true" if pack else "false"))
    if pack:
        keep.append("shaderPack=" + pack)
    else:
        keep += [l for l in lines if l.startswith("shaderPack=")]
    os.makedirs(os.path.dirname(cfg), exist_ok=True)
    with open(cfg, "w", encoding="utf-8") as f:
        f.write("\n".join(keep) + "\n")
    return pack


def built_jar():
    jars = [j for j in glob.glob(os.path.join(HERE, "build", "libs", "saprocelestial-neoforge-*.jar")) if not j.endswith("-sources.jar")]
    if not jars:
        sys.exit("No built jar in build/libs. Run `gradlew build` first.")
    return max(jars, key=os.path.getmtime)


def main():
    if "-h" in sys.argv or "--help" in sys.argv:
        sys.exit(__doc__)
    prism = option("--prism", os.path.join(os.environ.get("APPDATA", ""), "PrismLauncher"))
    source = os.path.join(prism, "instances", option("--from", "MoonahBubbleHC"))
    name = option("--name", "SaprocelestialTest")
    target = os.path.join(prism, "instances", name)
    wanted_ids, which = None, ""
    if "--mods" in sys.argv:
        wanted_ids, which = [m.strip() for m in option("--mods", "").split(",") if m.strip()] + ["geckolib"], " (your list)"
    elif "--fight" in sys.argv:
        wanted_ids, which = list(FIGHT), " (the fight set)"
    elif "--minimal" in sys.argv:
        wanted_ids, which = list(MINIMAL), " (minimal set)"
    shader = option("--shader", "")
    if not os.path.isdir(os.path.join(prism, "instances")):
        sys.exit(f"Prism Launcher's instances folder isn't at {prism}. Say where it is with --prism <folder>.")
    source_game = os.path.join(source, "minecraft")
    if not os.path.isdir(source_game):
        source_game = os.path.join(source, ".minecraft")
    have_source = os.path.isdir(source_game)
    if not have_source:
        print(f"No instance to copy from at {source}: making an instance with only this mod and GeckoLib.")

    jar = built_jar()
    game = os.path.join(target, "minecraft")
    mods = os.path.join(game, "mods")
    os.makedirs(mods, exist_ok=True)

    # the launcher's two files: which Minecraft and NeoForge, and the instance's own settings.
    # The pack instance's own list is used when there is one, so the test runs on exactly what the pack runs on.
    pack_components = os.path.join(source, "mmc-pack.json")
    if os.path.exists(pack_components):
        shutil.copy2(pack_components, os.path.join(target, "mmc-pack.json"))
    else:
        props = properties(os.path.join(HERE, "gradle.properties"))
        components = [
            {"important": True, "uid": "net.minecraft", "version": props.get("minecraft_version", "1.21.1")},
            {"uid": "net.neoforged", "version": props["neo_version"]},
        ]
        with open(os.path.join(target, "mmc-pack.json"), "w", encoding="utf-8") as f:
            json.dump({"components": components, "formatVersion": 1}, f, indent=4)
    cfg = os.path.join(target, "instance.cfg")
    if not os.path.exists(cfg):
        lines = ["[General]", "ConfigVersion=1.3", "InstanceType=OneSix", "name=" + name, "iconKey=enderpearl",
                 "notes=Singleplayer test instance for the Saprocelestial Wither. Made by make-test-instance.py; run it again after a build."]
        # the same Java, memory and Java arguments the pack instance was told to use, if it was told (otherwise the
        # launcher's own settings apply, as they do for the pack)
        pack_cfg = os.path.join(source, "instance.cfg")
        if os.path.exists(pack_cfg):
            keep = ("OverrideJavaLocation=", "JavaPath=", "AutomaticJava=", "OverrideMemory=", "MinMemAlloc=", "MaxMemAlloc=",
                    "OverrideJavaArgs=", "JvmArgs=")
            lines += [l.strip() for l in open(pack_cfg, encoding="utf-8", errors="replace") if l.startswith(keep)]
        with open(cfg, "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")

    # every mod jar the pack instance has: its own mods folder and what AutoModpack downloaded for it
    found = {}
    if have_source:
        folders = [os.path.join(source_game, "mods")] + glob.glob(os.path.join(source_game, "automodpack", "modpacks", "*", "mods"))
        for folder in folders:
            for path in sorted(glob.glob(os.path.join(folder, "*.jar"))):
                base = os.path.basename(path)
                if not base.lower().startswith(LEAVE_OUT):
                    found.setdefault(base, path)
    if not any(b.lower().startswith("geckolib") for b in found):
        for path in glob.glob(os.path.join(HERE, "libs", "geckolib-*.jar")):
            found[os.path.basename(path)] = path
    if not any(b.lower().startswith("geckolib") for b in found):
        sys.exit("GeckoLib isn't in the pack instance or in libs/. Run `python get-libs.py` first.")

    missing = []
    if wanted_ids is not None:
        wanted, missing = pick(found, wanted_ids)
        found = {base: path for base, path in found.items() if base in wanted}

    for old in glob.glob(os.path.join(mods, "*.jar")):
        os.remove(old)
    for base, path in found.items():
        shutil.copy2(path, os.path.join(mods, base))
    shutil.copy2(jar, os.path.join(mods, os.path.basename(jar)))

    copied = []
    if have_source:
        for extra in EXTRAS:
            src, dst = os.path.join(source_game, extra), os.path.join(game, extra)
            if not os.path.exists(src) or os.path.exists(dst):
                continue
            if os.path.isdir(src):
                shutil.copytree(src, dst, ignore=shutil.ignore_patterns("bubble*", "automodpack*", "saprocelestial*"))
            else:
                shutil.copy2(src, dst)
            copied.append(extra)

    pack = turn_on_shader(game, shader) if shader else None

    print(f"Instance '{name}' is ready at {target}")
    print(f"  {len(found)} mods copied from the pack{which}, plus {os.path.basename(jar)}")
    if missing:
        # a mod that comes inside another mod's jar is fine; a real gap shows as a "missing mods" screen at start
        print("  not found as jars of their own (fine if another mod carries them): " + ", ".join(sorted(missing)))
    if copied:
        print("  copied once from the pack instance: " + ", ".join(copied))
    if shader:
        print("  shader pack: " + (pack + " is on" if pack else "off"))
    print("Open Prism Launcher (restart it if the instance isn't listed), launch it, and make a creative world with cheats.")


if __name__ == "__main__":
    main()
