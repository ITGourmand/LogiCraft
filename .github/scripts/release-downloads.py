"""Writes the "Downloads" section of the release notes: one row per Minecraft version, one column per loader.

    release-downloads.py <tag> <owner/repository> <directory of the release files>

The targets come from versions/*.properties; a target without its jar is named as missing, and reported as a warning.
MODRINTH_PROJECT_ID and CURSEFORGE_PROJECT_ID add the links to those pages for a final release.
"""

import os
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_targets import build_targets

JAR_PATTERN = re.compile(r"^logicraft-(?P<loader>[a-z]+)-(?P<minecraft>\d+(?:\.\d+)*)-(?P<version>.+)\.jar$")


def main():
    tag, repository, directory = sys.argv[1:4]
    files = sorted(path.name for path in Path(directory).iterdir() if path.is_file())
    url = lambda name: f"https://github.com/{repository}/releases/download/{tag}/{name}"
    jars = {}
    for name in files:
        match = JAR_PATTERN.match(name)
        if match:
            jars[(match["minecraft"], match["loader"])] = name

    targets = build_targets()
    loaders = list(dict.fromkeys((target["loader"], target["loader_name"]) for target in targets))
    minecraft_versions = list(dict.fromkeys(target["minecraft"] for target in targets))
    expected = {(target["minecraft"], target["loader"]) for target in targets}
    missing = [f"{name} {minecraft}" for minecraft in minecraft_versions for loader, name in loaders
               if (minecraft, loader) in expected and (minecraft, loader) not in jars]

    lines = [
        "## Downloads",
        "",
        "Pick the jar of your Minecraft version and mod loader, and put it in the `mods` folder."
        " On Fabric, [Fabric API](https://modrinth.com/mod/fabric-api) is needed too.",
        "",
        "| Minecraft | " + " | ".join(name for _, name in loaders) + " |",
        "|---|" + "---|" * len(loaders),
    ]
    for minecraft in minecraft_versions:
        cells = []
        for loader, _ in loaders:
            jar = jars.get((minecraft, loader))
            cells.append(f"[{jar}]({url(jar)})" if jar else ("not built" if (minecraft, loader) in expected else ""))
        lines.append(f"| {minecraft} | " + " | ".join(cells) + " |")

    if missing:
        lines += ["", f"> Not attached to this release, their builds failed: {', '.join(missing)}."]
        print(f"::warning::published without {', '.join(missing)} (their builds failed)", file=sys.stderr)

    final_release = "-" not in tag
    pages = []
    if final_release and os.environ.get("MODRINTH_PROJECT_ID"):
        pages.append(f"[Modrinth](https://modrinth.com/mod/{os.environ['MODRINTH_PROJECT_ID']})")
    if final_release and os.environ.get("CURSEFORGE_PROJECT_ID"):
        pages.append(f"[CurseForge](https://www.curseforge.com/projects/{os.environ['CURSEFORGE_PROJECT_ID']})")
    if pages:
        lines += ["", f"Also on {' and '.join(pages)}."]

    if "SHA256SUMS.txt" in files:
        lines += ["", "### Checksums", "",
                  f"[SHA256SUMS.txt]({url('SHA256SUMS.txt')}): `sha256sum --check SHA256SUMS.txt --ignore-missing`"
                  " in the folder of the downloaded files."]

    print("\n".join(lines))


if __name__ == "__main__":
    main()
