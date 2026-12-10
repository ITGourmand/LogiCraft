"""Prints the build targets as GitHub Actions matrices, one job per Minecraft version and loader.

    build_targets.py

"all" holds every target; "primary" the loaders of the default Minecraft version (minecraft_version in
gradle.properties), which a release needs; "others" every other version, which a release can do without.
"""

import json
from pathlib import Path

LOADER_NAMES = {"fabric": "Fabric", "neoforge": "NeoForge", "forge": "Forge"}


def read_properties(path):
    properties = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            name, value = line.split("=", 1)
            properties[name.strip()] = value.strip()
    return properties


def version_key(minecraft_version):
    return tuple(int(part) for part in minecraft_version.split("."))


def build_targets(root=Path(".")):
    targets = []
    for path in sorted((root / "versions").glob("*.properties"), key=lambda path: version_key(path.stem), reverse=True):
        for loader in read_properties(path)["loaders"].split(","):
            loader = loader.strip()
            targets.append({"minecraft": path.stem, "loader": loader, "loader_name": LOADER_NAMES.get(loader, loader)})
    return targets


def main():
    default_version = read_properties(Path("gradle.properties"))["minecraft_version"]
    targets = build_targets()
    primary = [target for target in targets if target["minecraft"] == default_version]
    others = [target for target in targets if target["minecraft"] != default_version]
    print(f"all={json.dumps({'include': targets})}")
    print(f"primary={json.dumps({'include': primary})}")
    print(f"others={json.dumps({'include': others})}")
    print(f"has_others={'true' if others else 'false'}")


if __name__ == "__main__":
    main()
