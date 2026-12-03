# Companion app integration (MOD Loader 2)

MOD Loader 2 (ML2, package `com.modloader`) is the source of truth for which
game and which game folder the user is currently working on. Companion apps
(Anim Tool, Body Tool, LOOT, ReSaver and future tools) should read that
selection instead of discovering a game folder themselves.

This is the contract for the companion apps' game-selection section.

## How it works

ML2 writes a small JSON manifest to shared storage whenever the user picks or
changes a game folder, and again when the app resumes:

```
<shared storage>/ModLoader2/current-game.json
```

On a normal device `<shared storage>` is `/storage/emulated/0`, so the full
path is:

```
/storage/emulated/0/ModLoader2/current-game.json
```

Both ML2 and the companion apps reach this path once **all-files access**
(`MANAGE_EXTERNAL_STORAGE`) is granted. A companion without that permission
cannot read the manifest; it should fall back to its own folder picker.

The write is atomic: ML2 writes `current-game.json.tmp` and renames it, so a
companion never reads a half-written file. If ML2 cannot write (permission
missing, storage unmounted), it leaves the previous manifest in place.

## Manifest schema

```json
{
  "schemaVersion": 1,
  "updatedAtMillis": 1764000000000,
  "gameId": "oblivion",
  "gameDisplayName": "Oblivion",
  "gameRootPath": "/storage/emulated/0/Games/Oblivion",
  "dataPath": "/storage/emulated/0/Games/Oblivion/Data",
  "portPath": "/storage/emulated/0/Games/Oblivion/port",
  "pluginsFolderPath": "/storage/emulated/0/Games/Oblivion/port/save/AppData/Local/Oblivion",
  "loaderPackage": "com.modloader"
}
```

| Field | Meaning |
| --- | --- |
| `schemaVersion` | Manifest format. Read `1` and ignore unknown fields. |
| `updatedAtMillis` | When ML2 last wrote the file (Unix millis). |
| `gameId` | Stable game id (see below). |
| `gameDisplayName` | Human-readable name for a heading. |
| `gameRootPath` | Selected game installation folder. |
| `dataPath` | Detected `Data` folder inside the game root. |
| `portPath` | `<gameRoot>/port`, the Android port folder, if it exists. |
| `pluginsFolderPath` | Where the port reads `Plugins.txt` (and `loadorder.txt` for Skyrim). |
| `loaderPackage` | Always `com.modloader`; lets a companion confirm the writer. |

### Game ids

| `gameId` | Game | State |
| --- | --- | --- |
| `skyrim_le` | Skyrim Legendary Edition | supported |
| `oblivion` | Oblivion | supported |
| `fallout_3` | Fallout 3 | coming soon |
| `fallout_nv` | Fallout: New Vegas | coming soon |
| `ttw` | Tale of Two Wastelands | coming soon |

A companion should branch on `gameId`, never on `gameDisplayName`.

## Reading rules

1. Read `<shared storage>/ModLoader2/current-game.json`.
2. If it does not exist, ML2 has not set a game folder yet: fall back to your
   own picker and say so.
3. If `schemaVersion` is not `1`, ignore the file.
4. Treat `updatedAtMillis` older than a few minutes as stale (the user may have
   switched games while your app was closed). Re-read on resume; the values are
   cheap to parse.
5. Validate that `gameRootPath` exists before using it. A game folder can be
   moved or deleted after ML2 wrote the manifest.

## Plugin and load-order locations

Oblivion and Skyrim keep their plugin lists in the **same parent folder** and
differ only by the game name under `AppData/Local`:

```
<gameRoot>/port/save/AppData/Local/Skyrim/Plugins.txt
<gameRoot>/port/save/AppData/Local/Skyrim/loadorder.txt
<gameRoot>/port/save/AppData/Local/Oblivion/Plugins.txt
```

Skyrim writes both `Plugins.txt` (enabled plugins) and `loadorder.txt` (full
order). Oblivion and the Fallout games order with file timestamps and write
only `Plugins.txt`. `pluginsFolderPath` in the manifest already points at the
right folder, so a companion should use it rather than rebuilding the path.

## Reference reader (Kotlin)

```kotlin
import org.json.JSONObject
import java.io.File

data class LoaderGame(
    val gameId: String,
    val displayName: String,
    val gameRoot: String,
    val dataPath: String,
    val pluginsFolder: String
)

fun readLoaderGame(sharedStorageRoot: File = File("/storage/emulated/0")): LoaderGame? {
    val file = File(sharedStorageRoot, "ModLoader2/current-game.json")
    if (!file.isFile) return null
    val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
    if (json.optInt("schemaVersion", 0) != 1) return null
    if (json.optString("loaderPackage") != "com.modloader") return null
    val root = json.optString("gameRootPath")
    if (root.isBlank() || !File(root).isDirectory) return null
    return LoaderGame(
        gameId = json.optString("gameId"),
        displayName = json.optString("gameDisplayName"),
        gameRoot = root,
        dataPath = json.optString("dataPath"),
        pluginsFolder = json.optString("pluginsFolderPath")
    )
}
```

## Checklist for the companion app's section

- [ ] On resume, read `ModLoader2/current-game.json` and show the game and
      folder it names.
- [ ] If the manifest is missing or stale, keep your own folder picker as a
      fallback and explain why.
- [ ] Branch on `gameId`, not on display text.
- [ ] Never write `current-game.json`; it is owned by ML2.
- [ ] Do not cache the game root beyond the current screen; ML2 can change it.
