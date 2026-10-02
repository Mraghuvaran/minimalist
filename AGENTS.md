# AGENTS.md — Minimalist Launcher

Project: a minimal AMOLED Android launcher (Kotlin, Jetpack Compose, minSdk 29,
targetSdk 35). Single `app` module. Package `com.minimalist.launcher`.

## Architecture

- `ui/LauncherViewModel.kt` — central state. Exposes DataStore prefs as
  `StateFlow` (`WhileSubscribed(5000)`, except PIN credentials which are
  `Eagerly`). All screens share this one ViewModel.
- `ui/AppSearchFilterEngine.kt` — pure, unit-tested search/filter/rank.
  `buildDisplayList()` runs on app-list/prefs change; `filterPrebuilt()` runs
  per keystroke. Keep per-keystroke work allocation-light (no substrings in
  hot loops; lowercase forms are prebuilt).
- `data/LauncherPrefs.kt` — single DataStore file, `PrefKeys` + `Flow` per
  pref + `suspend set*()`. `backupSnapshot()` feeds export.
- `data/BackupManager.kt` + `BackupEncryption.kt` — manual `org.json`
  export/import. PIN hash is opt-in (`includePin`); never log secrets.
- `data/AppIconCache.kt` — memory LruCache + `filesDir/app_icons` disk cache,
  in-flight coalescing. Filenames are sanitized (`safeName`); legacy raw names
  are migrated on read.
- `data/HomePager.kt` — pure, unit-tested paging math for the multi-page home
  grid (`rowsFor`/`perPage`/`pageCount`/`page`). Pages are chunked from the flat
  `FavoriteOrder` list, so no page ids are persisted and nothing migrates.
- `focus/` — timer state machine (`FocusTimer`, pure `tick()`), foreground
  `FocusService`, DND helpers, boot recovery (reboot *interrupts*, never
  completes, a session).
- `ui/Haptics.kt`, `ui/UiSounds.kt` — all touch feedback lives here.

## Hard rules (learned from real crashes)

1. **Device boundaries: `catch (Exception)` AND `catch (Error)`.**
   `PackageManager`, `LauncherApps`, `AudioTrack`, bitmap ops, and OEM ROMs
   throw `Error`s (`NoSuchMethodError`, `TransactionTooLargeError`, OOM) that
   an `Exception`-only catch misses. Every IPC / system-service call needs
   both. Never let one bad app entry fail `loadApps()` — isolate per-item.
2. **Never do IPC on the main thread during composition.** `LauncherApps`
   shortcut lookups go through `produceState { }` (see both `launchApp`
   dialogs). Same for disk reads — `Dispatchers.IO`.
3. **Thread confinement for shared mutable state.** `_quoteHistory` is touched
   from Main and Default dispatchers — all access under
   `synchronized(_quoteHistory)`; snapshot before crossing threads.
4. **Runtime receivers on Android 14+ need an explicit flag.** Use
   `RECEIVER_NOT_EXPORTED` on API 33+ (`MainActivity` pattern).
5. **Safe casts for system services** (`as?` + null fallback). Services can be
   absent on odd devices (widgets, usage stats, sensors, notifications).
6. **SAF export mode is `"w"`**, not `"wt"` — some providers reject `"wt"`.
7. **Compose keys are package-scoped** (`uniquePackageApps` guarantees
   distinct package names for `LazyColumn` keys).
8. **Secrets stay out of git.** `signing.properties`, `local.properties`,
   `*.jks`/`*.keystore` are gitignored — verify with `git ls-files` before
   committing. No logging of PINs/hashes.
9. **Never use the Activity Result API in this app.** `MainActivity` must stay
   a `FragmentActivity` (biometric prompt), and `FragmentActivity` rejects the
   API's random 32-bit request codes ("Can only use lower 16 bits for
   requestCode" crash). Route ALL permission/result flows through
   `MainActivity.launchForResult()` / `requestAppPermission()` (small
   controlled codes): focus notification permission, torch camera, voice
   search, widget pick/config, backup export (`ACTION_CREATE_DOCUMENT`) and
   import (`ACTION_OPEN_DOCUMENT`).

## Touch feedback conventions

- Haptics via `Haptics.tap/longPress/confirm/reject/tick(view, enabled)` —
  always pass `LocalView.current` and the `hapticsEnabled` toggle. Never call
  `view.performHapticFeedback` directly (bypasses the toggle). Internals use
  `VibrationEffect.createPredefined` on API 29+ (our minSdk) with a
  `performHapticFeedback` fallback; system-service lookups use `as?` + null.
- Sounds via `UiSounds.pop/chime/thunk(context, enabled)` — Mixkit
  `res/raw` assets when present (`pop/chime/thunk.mp3`, resolved with
  `getIdentifier` so missing files fall back), else synthesized PCM. `pop` = tap micro-interaction (short downward sweep <100ms),
  `chime` = success hero (ascending E5→G5→C6 major arpeggio ~380ms),
  `thunk` = error (gentle two-note descent, always with on-screen text).
  Per Material/Apple earcon research: ascending major = positive, descending
  = negative, shared sine+harmonic timbre = one family, sound always rides
  with a haptic + visual and never carries meaning alone. `UiSounds` already skips silent/vibrate mode; callers only
  gate on the `soundsEnabled` toggle. Sounds use `USAGE_MEDIA` (follows the
  music volume users actually turn up — `SONIFICATION` was whisper-quiet on
  some ROMs) with `MODE_STREAM` playback. Current assets: Mixkit "Cool
  interface click tone" / "Relaxing bell chime" / "Click error"
  ([Mixkit License](https://mixkit.co/license/#sfxFree), commercial use,
  no attribution).
- New toggles: add `PrefKeys` boolean (default in the `Flow` mapping, not just
  UI), `LauncherPrefs.set*()`, ViewModel `StateFlow` + setter, and a
  `SettingsToggleRow`. Feel prefs (haptics/sounds) are device-local — keep
  them out of `BackupPayload` like `widgetId`.

## Search engine notes

- `fuzzyContains(haystack, needle)` must never run the sliding window when
  `needle.length > haystack.length` (out-of-bounds crash). Longer-by-one
  needles are matched per-word only. Keep the bounds guard in
  `editDistance1Region`.
- Multi-token: longest token is `primary` (removed **by index** — duplicates!),
  the rest are cheap `contains`/fuzzy checks.
- Highlight `IntRange`s are computed on lowercased text; `AppRow` already
  falls back to plain text if a range exceeds the display name — keep that
  guard if highlight logic changes.

## Home grid & gestures

- The grid is a `HorizontalPager` (`PagedAppGrid` in `HomeScreen.kt`) of 4-column
  pages sliced out of `viewModel.favorites`. A page holds exactly what the
  measured grid height fits, so the grid never scrolls vertically and swipe-up
  stays free for search.
- `GRID_ROW_HEIGHT_DP` / `GRID_V_SPACING_DP` are single-sourced in
  `HomeScreen.kt` because `HomePager.rowsFor()` derives apps-per-page from them —
  drift means pages silently holding a row too many or few. Related: the page-dot
  strip always keeps its 20dp height, since letting it collapse would shrink the
  grid and could drop a row.
- Horizontal page swipes and the outer `detectVerticalDragGestures` coexist:
  the vertical detector only consumes when vertical movement dominates, so a
  horizontal drag cancels it and reaches the pager. Keep new parent drag
  detectors vertical-only.
- Home: swipe up = app search drawer, swipe down = notifications on the left half
  / quick settings on the right half (needs `EXPAND_STATUS_BAR`), double tap =
  torch. Reflection-based shade calls need `catch (Exception)` **and**
  `catch (Error)`.

## Verification

- `./gradlew :app:testDebugUnitTest` — must stay green (77 tests; search,
  backup, focus, PIN, privacy, home paging).
- Install on a device with `adb install -r app-debug.apk`; smoke-test: long
  nonsense query (e.g. `zzzzzzzz`), app launch, PIN lock/unlock, focus
  start → complete, backup export/import, split shade (left swipe-down =
  notifications, right = quick settings), and pin >8 apps then swipe between
  pages (dots must move, no vertical grid scroll, swipe up still opens search).
