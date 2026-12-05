# Mod Loader 2 (Android)

Mod Loader 2 (ML2) is a general mod manager for Bethesda games running under a
static Android port. It manages mod archives, installed mods, profiles and
plugin load order, and deploys the result into the selected game folder.

ML2 is a fork of [Droid Mod Loader](https://github.com/CyberShonk/DroidModLoader)
by CyberShonk, rebuilt around the shared Material You suite and generalised from
Skyrim Legendary Edition to a game catalog.

## Repository layout

This repository holds two apps that share one design system:

| Path | App |
| --- | --- |
| `app/` | Mod Loader 2 (`com.modloader`) |
| `mod-loader-tools/` | Mod Loader Tools (`com.modloader.tools`) — LOOT, Anim, Body and ReSaver in one app |
| `skyrim-suite-ui/` | Shared Material You suite, vendored so both builds are self-contained |

ML2 and Mod Loader Tools are independent Gradle builds. Build each from its own
directory (see [Build](#build)).

## Supported games

| Game | State |
| --- | --- |
| Skyrim Legendary Edition | Supported |
| Oblivion | Supported |
| Fallout 3 | Coming soon |
| Fallout: New Vegas | Coming soon |
| Tale of Two Wastelands | Coming soon |

A profile belongs to one game, so profiles for different games live side by side
in the same profile folder (`skyrim_le_<id>`, `oblivion_<id>`, ...). The last
game folder you set for a game is remembered and pre-filled for the next profile
of the same game.

## What it does

- Imports `.zip`, `.7z` and RAR5 mod archives from the Android file picker, including FOMOD installers with option previews.
- Manages installed mods: enable or disable, reorder by priority, set a load position, and delete.
- Shows file overlaps between installed mods.
- Editable ESP/ESM/ESL plugin list. Skyrim's locked official masters stay pinned at the top.
- Detects the port folder at `<game root>/port` and writes the plugin lists into `save/AppData/Local/<game>` (Skyrim and Oblivion share the parent and differ only by the game name).
- Deploys the resolved mod setup to the game folder and reconciles plugins after installs, removals, toggles and deploys.
- Stores mods, profiles and deployment data in one chosen folder. Choosing a folder that already has ML2 profiles restores them and shows each profile's last deployment.
- Publishes the current game and folder for companion apps to read (see `docs/companion-integration.md`).
- Companion apps: [Anim Tool](https://github.com/TweakerZ/skyrim-anim-tool), [Body Tool](https://github.com/TweakerZ/skyrim-body-tool), [LOOT Android](https://github.com/TweakerZ/loot-android) and [ReSaver](https://github.com/TweakerZ/resaver-android).

## Requirements

- Android 11 (API 30) or newer.
- All files access. ML2 reads and writes real game folders on shared storage.
- A game installation that exposes its folder on shared storage.

## Usage

1. Install the APK from [Releases](https://github.com/TweakerZ/Mod-Loader-2/releases).
2. Create a profile, pick the game, then choose the installed game folder. ML2 validates it, finds the Data folder and detects the port folder when present.
3. Import mod archives, then enable and order your mods and plugins.
4. **Deploy Mods** copies the mod setup into the game folder. **Save ESP Order** writes the plugin lists.

## Build

Mod Loader 2:

```bash
./gradlew :app:assembleDebug
```

Mod Loader Tools:

```bash
cd mod-loader-tools
./gradlew :app:assembleRelease
```

Both builds consume the vendored `skyrim-suite-ui/` source; see its README.

## Credits and licence

Forked from [Droid Mod Loader](https://github.com/CyberShonk/DroidModLoader) by
CyberShonk. See [CREDITS.md](CREDITS.md) for full credits and licence details.
