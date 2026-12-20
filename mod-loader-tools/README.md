# Mod Loader Tools (Android)

Mod Loader Tools (`com.modloader.tools`) bundles the companion tools into a
single app with a pill switcher at the top:

| Tab | Tool |
| --- | --- |
| Loot | LOOT load-order sorting with libloot (Skyrim LE, Oblivion, Fallout 3, Fallout: New Vegas) |
| Body | BodySlide preset mesh builder |
| ReSaver | Save cleaner |
| X-Tools | Winlator engine wrapper for tools such as Nemesis |

Each tool is also shipped as a standalone companion app; this app is the
combined entry point. It shares the Material You design system vendored at
`../skyrim-suite-ui`.

Remaining parity work against the original tools is tracked in
[`docs/parity-roadmap.md`](../docs/parity-roadmap.md).

## Game selection

The tools read the game and folder from Mod Loader 2 through its
`.modloader2/current-game.json` manifest and its `CURRENT_GAME` broadcast, or
fall back to their own folder picker.

## Build

The tools app is its own Gradle build inside the Mod Loader 2 repository:

```bash
./gradlew :app:assembleRelease
```

LOOT needs a build-time Python 3.13 matching its runtime. Set
`LOOT_BUILD_PYTHON` if the default is not found:

```bash
LOOT_BUILD_PYTHON=/path/to/python3.13 ./gradlew :app:assembleRelease
```

The shared suite comes from `../skyrim-suite-ui`; keep the sibling folder in
place (this repository already vendors it at the repository root).

## Credits and licence

See the repository `LICENSE` and `CREDITS.md`. LOOT and libloot are by the
[LOOT team](https://github.com/loot); BodySlide is by Ousnius and Caliente;
FNIS is by fore; ReSaver is by the FallrimTools authors.
