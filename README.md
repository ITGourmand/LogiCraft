# LogiCraft

A Minecraft mod for Fabric, NeoForge and Forge that runs **Logisim classic** circuits in the world. Circuits live in
**projects**; a **LIC** (Logical Interface Computer) is the terminal that manages them, and wireless **IO** blocks tie each
variable of a project to redstone.

Right-click a LIC to see the world's projects (every LIC shows the same list), then create, rename, delete or open
one in a **Logisim-like editor**: place gates, draw wires with the mouse, build your own **modules** (reusable chips,
like an adder) and step inside them. Right-click an IO to pick its project and variable. Every project is a real
folder of Logisim `.circ` files, so it also opens in [logisim.app](https://logisim.app) or Logisim 2.7.

## Downloads

Each [release](../../releases) carries one jar per Minecraft version and loader, and its notes list them:

| Minecraft | Fabric | NeoForge | Forge |
|---|---|---|---|
| 26.3 | ✓ | ✓ | ✓ |
| 26.2 | ✓ | ✓ | ✓ |
| 26.1.2 | ✓ | ✓ | ✓ |
| 26.1.1 | ✓ | ✓ | ✓ |
| 26.1 | ✓ | ✓ | ✓ |

Put `logicraft-<loader>-<minecraft>-<version>.jar` in the `mods` folder. Fabric also needs
[Fabric API](https://modrinth.com/mod/fabric-api); with [Mod Menu](https://modrinth.com/mod/modmenu), LogiCraft's
settings open from its list. Java 25 is required, as for Minecraft 26.

## Playing

### Crafting

| LIC | IO |
|---|---|
| <img width="372" height="187" alt="image" src="https://github.com/user-attachments/assets/f2e9926c-fcfb-426d-9926-4d2fdaea3285" />| <img width="370" height="186" alt="image" src="https://github.com/user-attachments/assets/b64a8ddb-a47f-4b59-b0ce-032bd3716115" />|

The LIC faces you when placed. An IO shows what it does on every face: **blank** until it has a variable, then blue
**input** or orange **output**; gray once its variable is set back to none (it keeps the look of its last mode); a closed
face shows the closed sprite of its mode. While its signal is on, an IO lights up like a redstone lamp. An IO is an
end of the redstone line, like a block of redstone: what powers it is read by that IO alone and never passed on to the
blocks around it, so two inputs can sit side by side.

### Controls

| Action | Effect |
|---|---|
| Right-click a LIC | The world's projects: **New project** (Ctrl+N), and on each row open, rename or delete (a second click confirms: the folder goes too). Double-click to open |
| Right-click an IO | Two lists: the project, then the variable (a pin of its main circuit). An input pin makes the IO read redstone, an output pin makes it emit redstone |
| Sneak + right-click an IO's face with an empty hand | Opens or closes that face: an IO only reads and powers through its open faces |
| Break an IO | Drops it with its link, so it can be moved without setting it up again. An explosion or a command that breaks it drops it the same way |
| `/logicraft projects` | Lists the projects with their state, modules, IO blocks and clock |
| `/logicraft list` | Lists the `.circ` files of `<game>/logicraft/circuits/` |
| `/logicraft clock <ticks> <project>` ★ | Circuit ticks per game tick for the project's clocks and delays: 1 by default, so one tick is one game tick (20 a second); 0 stops their time |
| `/logicraft import <file>` ★ | Creates a project from one of those files; its subcircuits, and the `.circ` files it uses as libraries, become modules |
| `/logicraft reload` ★ | Reads every project from disk again, after editing files by hand |

★ On a server, or in a world open to LAN, these three ask for operator rights (permission level 2, like `/give`); a
player alone in their world can always use them. Only who may use them is shown where the folders are on the disk.

### Projects

A project is a folder of the world: `<world>/logicraft/projects/<Name>/`, with `main.circ` (the main circuit), one
`.circ` per module and `project.properties` (its id and clock). A module placed in another circuit is written as a
Logisim `file#module.circ` library, so the folder opens as it is in Logisim.

- **One simulation per project**: a project runs once for the whole world, whatever the number of IO blocks and LICs.
  Every IO of a variable shares its value, at any distance and in any dimension, as long as its chunk is loaded.
- **IO blocks follow their project** by id, so renaming breaks nothing. An IO whose variable disappears goes back to
  none and shows as disconnected; an IO whose project is deleted becomes blank. A project that no longer loads keeps its
  IO blocks as they are.
- **A project whose files cannot be read** shows as failed and does not open in the editor: the project list names
  the file and the reason instead, so nothing is ever saved over it. Repair or remove the file, then `/logicraft reload`.
- **Folders edited by hand**: the project list is read again every 10 seconds; `/logicraft reload` also reads their
  content again.

### The editor

- **Toolbar**: save, go up (leave the module), new module, import (a `.circ` of `<game>/logicraft/circuits/`, whose
  circuits become modules), edit and test tools, undo/redo, rotate, delete, world or local test, clock tick, automatic
  clock (at the game's 20 ticks a second; right-click it for 1, 2, 5 or 10), the "Project › module" path (click it to
  rename the open module), zoom, settings, help, full screen and close. Buttons only show icons; their name appears on
  hover.
- **Import** brings the `.circ` files the imported one uses as libraries along with it (a project of LogiCraft or of
  Logisim names them `file#adder.circ`): they are looked for next to it, in its subfolders, then at the root of
  `circuits/`, and each becomes a module. A library that cannot be found is named and nothing is imported.
- **Zoom** goes from about 25 % to 300 % by steps that give each grid step a whole number of screen pixels at the
  game's GUI scale, so every line keeps the same thickness at a given zoom.
- **Settings**: the gear of the editor, or LogiCraft's button in the mod list (Mod Menu on Fabric, the Mods screen on
  NeoForge and Forge), opens automatic saving, full screen and every color of the editor. A color is picked on a
  square with a hue bar and an opacity bar, or typed as `#RRGGBB` or `#AARRGGBB`; ↑ and ↓ go through them. A small
  circuit in the corner shows the colors chosen; **Apply** (or Enter) puts them in the editor and writes
  `<game>/logicraft/settings/colors.properties`. That file can also be edited by hand: it is read when the first
  LogiCraft screen opens and each time the settings open.
- **Window or full screen**: by default the editor floats in a window over the dimmed world, which keeps running
  behind it. The arrows next to the close button, or the settings, switch to full screen. The choice is remembered.
- **Help**: no explanation text on screen. Everything is behind **?** (or H): the essential shortcuts, and one page per
  component with its drawing, what it does and its attributes.
- **Modules**: in the Modules tab, a click places a module like any component and a double-click opens it. Hover a row
  to open, rename or delete it (refused while it is placed somewhere). Shift+click or double-click a placed module to
  step inside; ↑ or Esc goes back up. A module can never contain itself, even through others.
- **IO**: the side panel lists the variables of the project, the pins of its main circuit, with their live value and
  the look their IO blocks take. To tie an IO to one, place the IO in the world and right-click it. The pins of a module
  are its connections where it is placed.
- **Module names** shrink to fit their box, and end with "…" when they are still too long; hovering the module shows
  the whole name.
- **Module size and facing**: a placed module takes a facing (R or the arrows turn it) and a size: Logisim's layout, or
  a length of 20, 30 or 40. Given a length, its pins follow each other on the grid and its box is no taller than its
  rows of pins, so modules stack like compact gates and keep a small gap between them. Logisim ignores the size and
  draws the module its own way, with its pins elsewhere.
- **Gates** have Logisim's shapes (NOT is a triangle, AND a D, OR a shield…), with the lines that bring their inputs to
  the curve and the bubbles of negated inputs; the component list shows each gate's shape next to its name.
- **Compact gates**: besides Logisim's sizes 30, 50 and 70, a gate can take size 20. It is then 2 grid steps long (3
  for a parity gate, which holds a text) and its inputs follow each other on the grid, so a gate of N inputs is N steps
  tall: compact gates stack with no free row between them and wire straight to the pins of a module, which are a step
  apart too. With an even number of inputs the tip falls between two grid points, where no wire can end: the gate gives
  its output on the point above and on the point below, and draws the short way from its tip to the ones in use. While
  nothing takes the output, a wire dragged from the tip leaves by the point nearer to where it goes. A port that
  touches one of the two points takes the output as a wire does, so a gate set right against two pins feeds both.
- **Minimal components**: the flip-flops, Register, Counter, Adder, Subtractor, Multiplier and Divider have a
  "Minimal" attribute that keeps only the pins that make them what they are: D and clock in, Q out for a D flip-flop
  (Q̄ is one NOT away); a single input for a T flip-flop, whose every edge toggles Q as if T were 1 (an AND in front
  chooses when); data and clock in, value out for a register; the clock in, the count out for a counter; A and B in,
  the result out for the arithmetic. The pins kept stay where Logisim puts them, so wires stay attached when it is
  turned on or off, and the box shrinks to them. Logisim ignores the attribute and shows the whole component, whose
  extra pins then act as unconnected (a minimal T flip-flop has T unconnected there, and does not toggle).
- **World or local test**: on the unmodified main circuit, the editor shows the project as it runs in the world
  (Logisim colors: light green 1, dark green 0, blue unknown, red error, orange width mismatch). Once modified, inside
  a module, or with the test tool (W), it simulates your version locally and you can click input bits. The square in
  the corner of the world button gives the state (green running, gray empty, blue local test, orange oscillating, red
  error); hovering it gives the details.
- **Saving** (Ctrl+S, and automatic unless turned off in the settings) writes the project's files and reloads it in the world. A circuit
  that does not simulate is still saved, so no work is lost; the project then shows as failed.
- **Placing**: the mouse holds a component by its middle. A placed component is selected and the editor goes back to
  editing; hold Ctrl to place several. The next one takes the attributes of the last of its kind (facing, bits…),
  except its label. Components never overlap
  and copies (Ctrl+D, Ctrl+V) land right below. Two pins never share a label, since the label names the variable.
- **Wires**: drag from a port or a wire to draw one; from the middle of a wire, the new one leaves across it. Dragging
  along a wire erases what you go over, from one of its ends (even around bends) or from its middle. From a free end or
  a port, going back along the wire and then turning moves the end there. Moving a component redraws each wire
  leading to it from its other end: straight when possible, otherwise with the fewest bends, around components, never
  touching another network.
- **Shortcuts**: H help, Shift+click a numeric attribute to type it, drag the background to select, right-drag to pan,
  scroll to zoom, R or arrows to rotate, Del, Ctrl+Z/Y/C/X/V/D, Tab for the test tool, Ctrl+T/K for the clock, Esc to
  go up then back to the projects.

**Redstone and logic**: a 1-bit pin reads 1 for any signal above 0, and an output at 1 emits 15. A pin of 2 to 4 bits
uses the signal strength (0 to 15) as its value, which is why pins placed in the editor are 4 bits wide by default
(1 to 32 can be set). Wider pins only pass their 4 lowest bits for now.

**Timing**: on every game tick, each project reads all its loaded input IO blocks, lets the circuit settle (and
advances its clocks and delays), then writes its output IO blocks. A loop through the world therefore takes one tick. A
project with no loaded IO and no open editor does not run, and leaves memory after a minute.

**Delay**: the one component Logisim does not have. Its output takes the value of its input once the input has held it
for a number of ticks: "Ticks before 1" to turn on, "Ticks before 0" to turn off (0 to 24,000 each, 20 by default, that
is one second). A change that does not last that long never shows, so it also filters short pulses, and makes a clock
when looped through a NOT gate. In the world the wait is exact: a lever read at one game tick changes the output that
many game ticks later. A bus is delayed as one number (off at 0, on otherwise), so the output never shows a value the
input did not send. A file that uses it names the library `#LogiCraft`, which Logisim does not know: that file no longer
opens whole there, and opens again once the delay is removed.

**Limits**: an IO only counts while its chunk is loaded.

### Supported Logisim components

- **Wiring**: Pin, Tunnel, Splitter, Probe, Pull Resistor, Constant, Power, Ground, Clock, Bit Extender
- **Gates**: NOT, Buffer, AND, OR, NAND, NOR, XOR, XNOR, Odd/Even Parity, Controlled Buffer/Inverter
- **Plexers**: Multiplexer, Demultiplexer, Decoder
- **Arithmetic**: Adder, Subtractor, Multiplier, Divider, Negator, Comparator, Shifter
- **Memory**: D, T, J-K and S-R flip-flops, Register, Counter
- **I/O**: LED, 7-Segment Display, Hex Digit Display (passive displays), Button (always released)
- Subcircuits (default and custom appearance), files from older Logisim versions (before 2.6.3)
- **LogiCraft's own**: Delay (see above), and gates of size 20: Logisim refuses that size, names the gate and opens
  the circuit without it. Module sizes and minimal components are attributes Logisim ignores (see above).

Not yet: RAM, ROM, Shift Register, Random, Priority Encoder, BitSelector, BitAdder, BitFinder, Transistor, Joystick,
Keyboard, TTY, DotMatrix, and `.circ` libraries outside the project. Loading stops with a message naming the component.

### Languages

Translated by hand into English, French, German, Spanish, Italian, Brazilian Portuguese, Russian, Polish, Japanese and
Simplified Chinese, with generated regional variants (fr_ca, es_mx and the other Spanish ones, pt_pt, de_at, de_ch,
en_gb/ca/au/nz, Traditional Chinese zh_tw and zh_hk). Minecraft shows English for any other language. To add one, copy
`en_us.json` under the language's Minecraft code, translate it, then run `python3 tools/lang/sync_languages.py`, which
checks the keys and regenerates the variants (`pip install opencc-python-reimplemented` for the Chinese ones).

## Building

JDK 25 is needed (IntelliJ IDEA 2025.3 or later for the IDE).

```sh
./gradlew :engine:test                               # the simulator and the editor, without Minecraft
./gradlew build                                      # every loader, for Minecraft 26.3 (minecraft_version in gradle.properties)
./gradlew build -Pminecraft_version=26.1.2           # every loader, for another Minecraft version
./gradlew :neoforge:build -Pminecraft_version=26.2   # one loader
./gradlew :fabric:runClient                          # play (also :neoforge:runClient and :forge:runClient)
```

The jars land in `<loader>/build/libs/logicraft-<loader>-<minecraft>-<version>.jar`.

### Minecraft versions

Each file of `versions/` is a build target: the loaders it is built for and their versions.

```properties
loaders=fabric,neoforge,forge
minecraft_sources=26.3
minecraft_version_range=[26.3, 26.4)
neo_form_version=26.3-1
fabric_version=0.160.6+26.3
modmenu_version=21.0.3
neoforge_version=26.3.0.1-beta
forge_version=66.1.8
forge_loader_version_range=[66,)
```

Almost all the code is shared. The few calls that differ between Minecraft versions live in
`common/src/minecraft-<minecraft_sources>/java` (a loader can have the same folder): today the current screen, which
moved from `Minecraft` to `Gui` in 26.2, and the key codes, which went from GLFW to SDL in 26.3. Adding a version is
adding its file in `versions/`, and a `minecraft-<version>` folder only if its API differs. `modmenu_version` is the
[Mod Menu](https://modrinth.com/mod/modmenu/versions) built for that Minecraft version: only its API is compiled
against, for the settings button in its list.

### Code layout

```
engine/      Plain Java, no Minecraft: .circ reading and writing, component catalog, simulator, the whole editor
             (model, wires, views, drawing through Painter) and the network format. Tested without the game.
common/      Minecraft code shared by the loaders: blocks, commands, resources, project/ (running projects, open screens
             on the server side) and the thin screen and packet adapters (client/, network/)
fabric/      Fabric entry points and metadata, and the settings button of Mod Menu
neoforge/    NeoForge entry points and metadata, and the settings button of the mods screen
forge/       Forge entry points and metadata (ForgeGradle 7), and the settings button of the mods screen
versions/    One file per Minecraft version built
examples/    Example circuits
tools/       logisim-oracle/: the comparison bench against the real Logisim 2.7.2; lang/: translation checks
```

The engine is compiled into each loader's jar: players need nothing else.

### The bench against Logisim

`engine/src/test/resources/golden/` holds circuits, scripts and the outputs expected from the real Logisim 2.7.2 (built
from the logisim.app repository): the engine reproduces them exactly on 2,858 test circuits. To regenerate or extend
them:

```sh
cd tools/logisim-oracle
./build-oracle.sh                      # clones logisim.app and builds Logisim and the tool
./oracle.sh fuzz /tmp/fuzz 42 20       # one-component circuits with random attributes
./oracle.sh fuzzmulti /tmp/multi 7 100 # random networks joined by tunnels
./oracle.sh expect /tmp/fuzz           # writes the .expected files with Logisim
../../gradlew -p ../.. :engine:runScript -Pcirc=/tmp/fuzz/fuzz-Adder-0.circ -Pscript=/tmp/fuzz/fuzz-Adder-0.script
```

`build-oracle.sh` compiles Logisim with `--release 8`; with a JDK that refuses it, point to a JDK 17 or 21:
`JAVAC=/path/to/jdk21/bin/javac ./build-oracle.sh`.

To try an existing file in game: copy `examples/half-adder.circ` into `<game>/logicraft/circuits/`, then run
`/logicraft import half-adder.circ`, or use **Import** in the editor to add it as a module.

## Continuous integration and releases

- **CI** (`.github/workflows/ci.yml`, on every push to `main` and every pull request): the engine tests, a jar for every
  Minecraft version and loader of `versions/` (downloadable from the run for two weeks), the translations, and a lint
  of the workflows and scripts.
- **Release** (`.github/workflows/release.yml`), two ways:
  1. Let the workflow do everything: **Actions › Release › Run workflow**, then choose the bump (`auto` from the
     commit messages, `patch`, `minor`, `major`, or `none` to publish the version of `gradle.properties` as it is) and
     an optional pre-release suffix such as `rc1`. It commits the new version, tags, builds and publishes.
  2. Or tag yourself, the tag matching `version` in `gradle.properties`:
     ```sh
     git tag v1.0.0 && git push origin v1.0.0
     ```

  `auto` follows [Conventional Commits](https://www.conventionalcommits.org) since the last tag: a breaking change
  (`feat!:`, `BREAKING CHANGE:`) gives a major (a minor while the major is 0), a `feat:` a minor, anything else a
  patch. The release holds every jar that built, with SHA-256 checksums, a download table and the commits grouped by
  type. The jars of the default Minecraft version are required; a jar of another version that fails to build is left
  out and named in the notes.
- **Modrinth and CurseForge** (optional, final releases only): set the repository variables `MODRINTH_PROJECT_ID`
  and/or `CURSEFORGE_PROJECT_ID`, and the secrets `MODRINTH_TOKEN` and/or `CURSEFORGE_TOKEN`; every jar of the release
  is then uploaded with its loader and Minecraft version.
- **Dependabot** updates the pinned GitHub Actions once a month.

## Roadmap

1. Minecraft 26.4 (released on December 8, 2026: commands, block sounds and screens changed).
2. Custom module appearance, selecting the bits of a splitter.
3. Dropping a `.circ` on the window, and reloading when the file changes.
4. Split multi-bit IO blocks, the value shown on the IO, cable bundles.
5. Circuits compiled to bytecode, and high-frequency clocks on their own thread.
6. RAM, ROM and the other missing components.

## License

GPL-3.0-or-later. The simulation semantics and the component geometry are ported from **Logisim 2.7.2** by Carl Burch
(GPLv2 or later), as published by DRS Software on [logisim.app](https://github.com/De-Rossi-Consulting/logisim.app).
The example circuits of `engine/src/test/resources/golden/` that come from Logisim keep their original license (GPLv2
or later).
