"""Makes a Prism Launcher instance for trying the Saprocelestial Wither by yourself, in singleplayer.

The real pack can't be played without its server (Bubble and AutoModpack talk to it), so this makes a second instance
next to it: Minecraft and NeoForge at the same versions, a copy of every mod your pack instance has except Bubble and
AutoModpack, and this mod's freshly built jar. The pack's settings, gun packs, shader packs and resource packs are
copied too (once), so it plays like the pack.

Usage, from this folder, after `gradlew build`:
    python make-test-instance.py              all the pack's mods
    python make-test-instance.py --minimal    only GeckoLib, Sodium, Iris, JEI, Jade, TACZ and what they need (starts much faster)

Options:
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
    """(the mod ids in a jar, the mod ids they can't run without)"""
    try:
        with zipfile.ZipFile(jar) as z:
            toml = tomllib.load(io.BytesIO(z.read("META-INF/neoforge.mods.toml")))
    except Exception:
        return [], []
    ids = [m.get("modId", "") for m in toml.get("mods", [])]
    needs = []
    for deps in toml.get("dependencies", {}).values():
        for dep in deps:
            kind = str(dep.get("type", "required")).lower()
            if kind == "required" and dep.get("mandatory", True) and dep.get("modId") not in ("minecraft", "neoforge"):
                needs.append(dep.get("modId"))
    return ids, needs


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
    minimal = "--minimal" in sys.argv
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

    if minimal:
        info = {base: mod_info(path) for base, path in found.items()}
        by_id = {}
        for base, (ids, _) in info.items():
            for mod_id in ids:
                by_id.setdefault(mod_id, base)
        wanted, queue = set(), [m for m in MINIMAL if m in by_id]
        while queue:
            mod_id = queue.pop()
            base = by_id.get(mod_id)
            if base is None or base in wanted:
                continue
            wanted.add(base)
            queue += info[base][1]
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

    print(f"Instance '{name}' is ready at {target}")
    print(f"  {len(found)} mods copied from the pack" + (" (minimal set)" if minimal else "") + f", plus {os.path.basename(jar)}")
    if copied:
        print("  copied once from the pack instance: " + ", ".join(copied))
    print("Open Prism Launcher (restart it if the instance isn't listed), launch it, and make a creative world with cheats.")


if __name__ == "__main__":
    main()
