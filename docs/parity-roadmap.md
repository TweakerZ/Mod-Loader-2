# Parity Roadmap

This branch tracks the gap between Mod Loader 2 / Mod Loader Tools and the
desktop tools they replace. It is a working roadmap, not a promise that every
item ships in one release.

## Status meanings

- **Implemented** — present in this branch with tests or build coverage.
- **Partial** — some of the behavior exists, but the desktop tool offers more.
- **Planned** — accepted as a parity goal with no implementation yet.
- **Needs design** — useful, but the Android storage or UI constraints need a
  concrete design before coding.

## Mod Loader 2

| Area | Status | Notes |
| --- | --- | --- |
| Deploy preview | Implemented | The dashboard **Preview** action shows the planned adds, updates, removes, backup restores and winning mods without writing files. |
| Missing/wrong-size deployed file repair | Implemented | Ordinary deploy detects missing or truncated target files and rewrites them instead of trusting the manifest. |
| Restore game folder | Implemented | Recovery Tools can remove ML2-managed files, restore pre-existing/manual files, and leave the mod list enabled. |
| Profile loading animation | Implemented | Profile switching and creation use the startup loading screen without the app logo. |
| File-level conflict tree | Partial | Conflict-only filtering and per-mod overlap badges exist. Per-mod file trees with winner/overwritten-by columns are still planned. |
| Whole-profile conflict report | Implemented | A single dialog lists every shared deployable path with its winning mod and overwritten mods. |
| Plugin dependency intelligence | Partial | Missing-master warnings and locked official order exist. Load-after rules, cycle detection and one-click LOOT sorting are still planned. |
| Deploy undo and retry | Planned | Restore repairs the current game folder, but there is no “undo last deploy” snapshot or safe retry from the journal yet. |
| Deployment cancellation and progress | Planned | Long deploys need per-file progress and a safe cancellation boundary. |
| External target drift detection | Partial | Missing targets and deploy-time repair exist. Detecting content changed outside ML2 still needs an integrity pass. |
| Archive/installer parity | Partial | ZIP, 7z, limited RAR5 and FOMOD are supported. Encrypted/multipart RAR, more 7z variants, BSA/BA2 extraction and BAIN are planned. |
| Mod metadata and search | Partial | Name/id search plus all/enabled/conflicts filters exist. Version, author, source URL, categories, notes and favorites are planned. |
| Profile export/import | Planned | Share or back up mod list, order, plugin order and settings together. |
| Large-list performance | Partial | Parallel scanning and cached hashes exist. Large-list progress, queued operations and batch actions are still planned. |

## Mod Loader Tools

| Tool | Status | Notes |
| --- | --- | --- |
| LOOT | Partial | Sorting is available. Group/load-after metadata editing, dirty-plugin warnings, sort reports, undo and direct apply-to-ML2 remain planned. |
| Body | Partial | Preset mesh building and zap defaults exist. Full group/morph diagnostics, conflict reporting and an Outfit Studio–lite workflow are planned. |
| ReSaver | Partial | Save cleaning exists. A detailed pre-clean report, automatic backups, restore and version checks are still planned. |
| X-Tools | Partial | The engine wrapper runs supported tools. Better animation-mod detection, output merging, dependency checks and failure diagnostics are planned. |
| Shared game context | Implemented | ML2 publishes the current game/folder and Tools resolve it or fall back to their own picker. |

## Quality and release work

| Area | Status | Notes |
| --- | --- | --- |
| Golden-file parity tests | Planned | Compare LOOT order, BodySlide output and ReSaver results against original tools where legally and technically practical. |
| Device/API matrix | Planned | Exercise case-insensitive storage, scoped storage and large files on real devices. |
| Performance budgets | Planned | Set limits for indexing, deploy, sort and save cleaning on large mod lists. |
| Diagnostic reports | Partial | Support reports already capture deployment and operation history; path/content redaction and opt-in sharing need review. |
| Documentation sync | Implemented | The Tools README now describes the current tabs, and this roadmap records the remaining gaps. |

## Suggested order

1. File-level conflict tree and whole-profile conflict report.
2. LOOT metadata/rules plus apply-to-ML2.
3. Deploy undo, safe retry and cancellation/progress.
4. ReSaver pre-clean report and automatic backup/restore.
5. Profile export/import and mod metadata/search.
6. Archive/installer and BodySlide depth after the storage and UI work above.