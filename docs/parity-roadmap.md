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
| File-level conflict tree | Implemented | Conflict-only filtering, per-mod overlap badges, and per-file winner/overwritten-by trees are available from the whole-profile conflict report and mod file preview. |
| Whole-profile conflict report | Implemented | A single dialog lists every shared deployable path with its winning mod and overwritten mods. |
| Plugin dependency intelligence | Implemented | Missing-master warnings, locked official order, persisted load-after rules, cycle detection and one-click auto-sort are available. |
| Deploy undo and retry | Implemented | Recovery Tools can undo the most recent deploy-like manifest snapshot, and Retry Deploy archives the failed journal before rewriting the current winners. |
| Deployment cancellation and progress | Implemented | Deploy, retry, undo, restore and full redeploy report per-file progress and stop at a safe cancellation boundary; the active job can be cancelled from Recovery Tools. |
| External target drift detection | Implemented | Recovery Tools can run a read-only SHA-256 comparison of recorded deployment entries and report missing, modified, type-changed and unreadable files. |
| Archive/installer parity | Partial | ZIP, 7z, RAR4/RAR5, FOMOD, BAIN, BSA v103/v104 plus uncompressed v105, and BA2 GNRL are supported. Encrypted/multipart RAR, BSA v105 LZ4 entries, BA2 DX10 and more 7z variants remain. |
| Mod metadata and search | Partial | Name/id search plus all/enabled/conflicts filters exist. Version, author, source URL, categories, notes and favorites are planned. |
| Profile export/import | Implemented | Manage Profiles can export a JSON bundle of settings, mod order, plugin order and load-after rules, then import it into a new profile while reusing local mod folders where ids match. |
| Large-list performance | Implemented | Mod rows are paged instead of eagerly composing every entry, batch selection can enable/disable chosen mods in one save, and parallel scanning, cached hashes, deploy progress and queued operations remain in place. |

## Mod Loader Tools

| Tool | Status | Notes |
| --- | --- | --- |
| LOOT | Implemented | Sorting, user metadata/group/load-after editing, dirty-plugin warnings, sort reports, undo and direct apply-to-ML2 are available. |
| Body | Implemented | Slider-set diagnostics, pre-build output conflict reporting, preset parsing and an Outfit Studio–lite NIF inspector are available. |
| ReSaver | Implemented | Save cleaning includes detailed pre-clean reports, automatic backups, restore/version checks and failure diagnostics. |
| X-Tools | Implemented | Animation-mod detection, output merging, launch/merge dependency checks and copyable/savable failure diagnostics are available. |
| Shared game context | Implemented | ML2 publishes the current game/folder and Tools resolve it or fall back to their own picker. |

## Quality and release work

| Area | Status | Notes |
| --- | --- | --- |
| Golden-file parity tests | Planned | Compare LOOT order, BodySlide output and ReSaver results against original tools where legally and technically practical. |
| Device/API matrix | Planned | Exercise case-insensitive storage, scoped storage and large files on real devices. |
| Performance budgets | Planned | Set limits for indexing, deploy, sort and save cleaning on large mod lists. |
| Diagnostic reports | Implemented | Support reports redact filesystem paths, e-mail addresses, bearer tokens and explicit secret values from summaries and persistent logs; sharing remains user-initiated. |
| Documentation sync | Implemented | The Tools README now describes the current tabs, and this roadmap records the remaining gaps. |

## Suggested order

1. File-level conflict tree and whole-profile conflict report.
2. LOOT metadata/rules plus apply-to-ML2.
3. Deploy undo, safe retry and cancellation/progress.
4. ReSaver pre-clean report and automatic backup/restore.
5. Profile export/import and mod metadata/search.
6. Archive/installer and BodySlide depth after the storage and UI work above.