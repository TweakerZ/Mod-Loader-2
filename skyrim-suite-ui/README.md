# skyrim-suite-ui

One shared Material 3 (Material You / Expressive) design system for the four
Skyrim-on-Android tools:

| App | Repo | UI before |
| --- | --- | --- |
| Droid Mod Loader | `DroidModLoader` | Jetpack Compose |
| Skyrim Anim Tool (FNIS) | `fnis-android` | XML views |
| LOOT Android | `loot-android` | XML views |
| BodySlide Android | `bodyslide-android` | XML views |

## Why a source-set module and not an AAR

The four apps are separate repositories on four different toolchains
(AGP 8.4 – 9.2, Kotlin 1.9 – 2.2). A published `com.android.library` module
would force every repo onto one AGP/Kotlin/compileSdk combination and make
each app's release cadence depend on the library being rebuilt.

Instead this folder is consumed as an **extra Kotlin source root**. Each app
adds one line to `app/build.gradle(.kts)`:

```kotlin
android {
    sourceSets["main"].java.srcDir(rootProject.file("../skyrim-suite-ui/src/main/kotlin"))
}
```

and one dependency for the Material icon set:

```kotlin
implementation("androidx.compose.material:material-icons-core")
```

That gives a single source of truth (fix a component once, all four apps get
it) without coupling build tooling. The trade-off: the shared code must stick
to APIs that exist in the oldest Compose Material3 version in the fleet
(1.2.x). Everything in this folder is written against that baseline.

Keep `skyrim-suite-ui/` a sibling of the app repos:

```
GIT/
├── skyrim-suite-ui/      <- this folder
├── Skyrim-Mod-Loader/
├── fnis-android/
├── loot-android/
├── bodyslide-android/
└── resaver-android/
```

`bodyslide-android` and `resaver-android` keep a vendored copy at
`<repo>/suite-ui/` and point `srcDirs` at it (they do not use the sibling
folder). The copies are byte-identical to this one except for a single line in
`SuiteComponents.kt` — those two resolve Material 3 to a version whose
`ModalBottomSheet` takes `windowInsets = WindowInsets(0, 0, 0, 0)` instead of
`contentWindowInsets = { WindowInsets(0, 0, 0, 0) }`. When editing a shared
component, re-copy it into both vendored folders and keep that one line as-is.

## Contents

* `com.skyrimsuite.ui.theme.SkyrimSuiteTheme` — dynamic colour
  (`dynamicLightColorScheme` / `dynamicDarkColorScheme`) on Android 12+,
  fixed Nordic-teal fallback below, bold type scale, 24–36 dp shapes.
* `com.skyrimsuite.ui.SuiteScreen` — centered text title, optional gear that
  opens the advanced-settings sheet, chip row, scrolling body, pinned
  pill-button action bar.
* `SuiteStatusChip`, `SuiteChipRow` — replace paragraph-length status banners.
* `SuiteCard`, `SuiteSectionHeader`, `SuiteEmptyState` — 28 dp tonal cards.
* `SuitePrimaryButton`, `SuiteSecondaryButton`, `SuiteDangerButton` — pills.
* `SuiteSettingsSheet` + `SuitePathRow` — every filesystem path lives here,
  never on the main screen.
* `SuiteToggleRow`, `SuiteCheckRow`, `SuiteTextField`, `SuiteDropdown`.
* `SuitePermissionNotice` — renders nothing when the permission is granted.
* `SuiteLogCard`, `SuiteDetailRow`, `SuiteBarAction`.
* `SuiteAlertDialog`, `SuiteTextInputDialog`, `SuiteLogDialog` — themed M3
  replacements for platform/AppCompat dialogs (no grey system surface).
* `SuiteSettingsSheet` is pinned to full height, so the advanced panel always
  reaches the top of the screen instead of sizing itself from its content.

## Scale and window sizes

* `SuiteUiScale` (default `0.85f`) shrinks the whole UI by overriding the
  composition's density: type, padding, corners and touch targets all scale
  together. Pass `uiScale = 1f` to `SkyrimSuiteTheme` to opt out.
* A Compose `Dialog`, `Popup` or `ModalBottomSheet` is composed in its own
  window, and that window re-derives density from the system configuration, so
  the theme's override stops at the window boundary — unstyled, a sheet or
  dialog renders at full size while the rest of the app is scaled.
  `LocalSuiteDensity` is an ordinary composition local and does cross that
  boundary, so every window re-applies the scale:
  - wrap whatever a window composes in `SuiteScaledContainer { ... }`;
  - use `SuiteScaledAlertDialog` instead of Material's `AlertDialog`;
  - `SuiteSettingsSheet`, `SuiteAlertDialog`, `SuiteTextInputDialog`,
    `SuiteLogDialog` and `SuiteDropdown` already do this internally.
* `SuiteScreen` measures the window with `BoxWithConstraints`. Under 620 dp of
  height (a landscape phone, split screen, or DeX window) the pinned action bar
  collapses from two stacked rows to one, so the body keeps the space.
* Top and bottom bars pad `WindowInsets.safeDrawing` on **all** sides. In
  landscape the status bar, display cutout and navigation bar live on the
  sides; without the horizontal half the settings gear and edge controls end
  up underneath them.
* The screen body and the settings sheet are capped in width (840 dp / 600 dp)
  and centered so a wide window does not stretch one column across the display.
* Every suite activity declares
  `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|navigation"`,
  so rotating keeps the running build/job and the on-screen state instead of
  recreating the activity.

## Rules

1. No logos, launcher icons or brand images inside app UI. Titles are text.
2. Path selectors are only reachable through the gear / bottom sheet.
3. A granted permission is a chip; a missing permission is a card with an action.
4. Primary actions are pills and live in the pinned bottom bar.

## Per-app integration

| App | Consumed as | Compose entry point |
| --- | --- | --- |
| DroidModLoader | `.kts` `srcDir` + version catalog entry | `DroidModLoaderScreen` (native Compose) |
| fnis-android | `.kts` `srcDir` | `MainActivity` -> `FnisScreen` |
| loot-android | Groovy `srcDirs +=` | `MainActivity` -> `LootScreen` |
| bodyslide-android | Groovy `srcDirs +=` | `MainActivity` -> `BodySlideScreen` |

Groovy apps use:

```groovy
android {
    buildFeatures { compose true }
    sourceSets { main.java.srcDirs += rootProject.file('../skyrim-suite-ui/src/main/kotlin') }
}
```

and apply the Compose compiler plugin from their root build's
`buildscript`/`plugins` block (`org.jetbrains.kotlin.plugin.compose`, pinned to
the same Kotlin version the app already uses).
