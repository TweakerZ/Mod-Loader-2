# Companion app integration (MOD Loader 2)

MOD Loader 2 (ML2, package `com.modloader`) is the source of truth for which
game and which game folder the user is currently working on. Companion apps
read that selection instead of discovering a game folder themselves.

There are **two ways** to get it, and companions can use either or both:

1. **Manifest file** at `/sdcard/.modloader2/current-game.json` — pull, works
   even while your app was closed.
2. **Android intent broadcast** — push, ML2 sends it when the game changes and
   on resume; your app can also request a fresh copy.

This is the contract for the companion apps' game-selection section.

## Shared location

```
/sdcard/.modloader2/current-game.json
```

`/sdcard` is `/storage/emulated/0`. The folder is a **hidden dot-folder**
(`.modloader2`), so it does not appear in file managers. Both ML2 and the
companion apps reach it once **all-files access** (`MANAGE_EXTERNAL_STORAGE`)
is granted. A companion without that permission cannot read the file and must
fall back to its own folder picker or to the intent.

## Companion packages

ML2 targets these packages for the intent broadcast. ReSaver keeps its existing
package id.

| Tool | Package |
| --- | --- |
| Anim Tool | `com.modloader.animtool` |
| Body Tool | `com.modloader.bodytool` |
| LOOT | `com.modloader.loot` |
| ReSaver | `com.skyrimandroid.resaver` |

## Way 1 — manifest file

ML2 writes the file atomically (`current-game.json.tmp` then rename) whenever
the user picks or changes a game folder, and again when the app resumes. If ML2
cannot write, it leaves the previous manifest in place.

### Schema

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

### Reading rules

1. Read `/sdcard/.modloader2/current-game.json`.
2. If it does not exist, ML2 has not set a game folder yet: fall back to your
   own picker and say so.
3. If `schemaVersion` is not `1` or `loaderPackage` is not `com.modloader`,
   ignore the file.
4. Treat `updatedAtMillis` older than a few minutes as stale (the user may have
   switched games while your app was closed). Re-read on resume.
5. Validate that `gameRootPath` exists before using it. A game folder can be
   moved or deleted after ML2 wrote the manifest.

## Way 2 — Android intent broadcast

ML2 broadcasts the same data as intent extras.

| Action | Direction | Meaning |
| --- | --- | --- |
| `com.modloader.action.CURRENT_GAME` | ML2 → companions | Current game changed (or resumed). |
| `com.modloader.action.REQUEST_CURRENT_GAME` | companion → ML2 | Ask ML2 to re-broadcast. |

ML2 sends `CURRENT_GAME` **explicitly** to each package above (via
`Intent.setPackage`), so it works on API 26+ where implicit broadcasts are not
delivered to manifest receivers. To pull the newest value at any time, send the
request broadcast to ML2's package and ML2 replies to every companion:

```kotlin
val request = Intent("com.modloader.action.REQUEST_CURRENT_GAME").setPackage("com.modloader")
context.sendBroadcast(request)
```

### Extras

| Extra key | Value |
| --- | --- |
| `gameId` | Same as the manifest. |
| `gameDisplayName` | Same as the manifest. |
| `gameRootPath` | Same as the manifest. |
| `dataPath` | Same as the manifest. |
| `portPath` | Same as the manifest. |
| `pluginsFolderPath` | Same as the manifest. |
| `manifestPath` | Absolute path to `current-game.json`. |
| `sharedFolderPath` | Absolute path to the `.modloader2` folder. |
| `updatedAtMillis` | String of the Unix millis. |
| `loaderPackage` | Always `com.modloader`. |

### Receiver

Declare a receiver for the broadcast:

```xml
<receiver android:name=".LoaderGameReceiver" android:exported="true">
    <intent-filter>
        <action android:name="com.modloader.action.CURRENT_GAME" />
    </intent-filter>
</receiver>
```

```kotlin
class LoaderGameReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.modloader.action.CURRENT_GAME") return
        if (intent.getStringExtra("loaderPackage") != "com.modloader") return
        val gameRoot = intent.getStringExtra("gameRootPath") ?: return
        val gameId = intent.getStringExtra("gameId") ?: return
        // Update your screen from gameId / gameRoot / pluginsFolderPath.
    }
}
```

When your app starts, register the receiver (above) and also send the request
broadcast so you get the current value even if ML2 has not changed the game
since your app was launched.

## Game ids

| `gameId` | Game | State |
| --- | --- | --- |
| `skyrim_le` | Skyrim Legendary Edition | supported |
| `oblivion` | Oblivion | supported |
| `fallout_3` | Fallout 3 | supported |
| `fallout_nv` | Fallout: New Vegas | supported |
| `ttw` | Tale of Two Wastelands | coming soon |

Branch on `gameId`, never on `gameDisplayName`.

## Plugin and load-order locations

Oblivion and Skyrim keep their plugin lists under `AppData/Local`; the Fallout
ports keep theirs under `Documents`:

```
<gameRoot>/port/save/AppData/Local/Skyrim/Plugins.txt
<gameRoot>/port/save/AppData/Local/Skyrim/loadorder.txt
<gameRoot>/port/save/AppData/Local/Oblivion/Plugins.txt
<gameRoot>/port/save/Documents/Fallout3/Plugins.txt
<gameRoot>/port/save/Documents/Fallout3/loadorder.txt
<gameRoot>/port/save/Documents/FalloutNV/Plugins.txt
<gameRoot>/port/save/Documents/FalloutNV/loadorder.txt
```

Skyrim and the Fallout ports write both `Plugins.txt` (enabled plugins) and
`loadorder.txt` (full order). Oblivion orders with file timestamps and writes
only `Plugins.txt`. `pluginsFolderPath` already points at the right folder, so
use it rather than rebuilding the path.

## Reference: read the manifest file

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

fun readLoaderGame(sharedStorageRoot: File = File("/sdcard")): LoaderGame? {
    val file = File(sharedStorageRoot, ".modloader2/current-game.json")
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

- [ ] On start and resume, read `.modloader2/current-game.json` (Way 1).
- [ ] Declare the `CURRENT_GAME` receiver and, on start, send the
      `REQUEST_CURRENT_GAME` broadcast (Way 2).
- [ ] Ignore a manifest or intent whose `loaderPackage` is not `com.modloader`.
- [ ] If both are missing or stale, keep your own folder picker as a fallback
      and explain why.
- [ ] Branch on `gameId`, not on display text.
- [ ] Never write `current-game.json`; it is owned by ML2.
- [ ] Do not cache the game root beyond the current screen; ML2 can change it.
