# Retro Store (Milou r)

A personal fork of [milou](https://github.com/santiifm/milou) for an AYN Thor running the Cocoon frontend with an
ES-DE-style `ROMs/<platform>` library. The app is **Retro Store**: a game store on both of the Thor's screens, driven
by the controller, that installs games straight into the library. Its release build installs as `com.santiifm.milou`
(the original's id), signed with the fork's own key, so the original's releases can't update it and it can't update
the original: uninstall the original first (that deletes the original's data). The repository, its branch
(`milou-r`), the workflow and the releases keep the name Milou r (`Milou-r-<version>.apk`), which Obtainium follows.
There is no update check in the app: Obtainium installs the releases.

Upstream has no license file.

## Releases

`.github/workflows/milou-r.yml` runs every 6 hours, on every push to `milou-r` and on demand (Actions > Milou r >
Run workflow). When upstream `master` or `milou-r` has changed since the last release, it rebases the fork's commits
onto upstream inside the run (the branch itself is not rewritten), runs the unit tests, builds the release APK,
checks it is signed with the fork's key, and publishes it as a release named after its version, e.g. `1.0.5-r.3`.
Obtainium on the device follows these releases.

- If the fork's commits no longer rebase cleanly, the run fails (GitHub emails about failed runs) and they need
  rebasing by hand.
- Pull requests to `milou-r` get the unit tests and a signed APK as a workflow artifact, without a release. The APK
  carries the latest release's number (its versionCode and versionName), and the artifact is named after it
  (`milou-r-pr-12-r14` replaces r.14). `adb install -r -i dev.imranr.obtainium.fdroid <apk>` puts it over the
  installed release and keeps the data and Obtainium as the installer of record (plain `adb install -r` would make
  Obtainium's later updates ask instead of installing silently); Obtainium sees nothing new, and the next release
  replaces it.
  - Once a newer release is installed, an older artifact won't install (`INSTALL_FAILED_VERSION_DOWNGRADE`): re-run
    the pull request's workflow (`gh run rerun <run id>`) to renumber it.
  - A pull request that changes the database version gets no APK (the run says so in a warning). Installed over the
    release, it would migrate the owner's database, and a release without that exact schema (another pull request
    merged first, a review round changed it, its migration was renumbered) could then never open it again: Room
    refuses at every start, until the app's data is cleared. Those pull requests are tried as the dev build (below),
    which has its own database.
  - Pull request runs aren't rebased onto upstream: once upstream has moved, a pull request's APK lacks the upstream
    changes the release has, until the next release.
  - They do check that the release's rebase would go through after the merge (`.github/milou-r/replay.sh`). That
    rebase drops merge commits, so a conflict resolved in a merge commit stops it: rebase a branch onto `milou-r`'s
    tip and resolve conflicts in the commits themselves. A change a merge commit makes of its own (a call fixed for a
    rename the other side made) replays without a conflict and is lost all the same, so the rebased tree must also be
    the one the run built; put such a change in a commit of its own. Locally:
    `bash .github/milou-r/replay.sh upstream/master`.
- Each run also checks the Room schemas: `app/schemas` must be what is committed after the build (an entity changed
  without a new version, or a new version's schema wasn't committed, fails the run), and a schema the latest release
  has must not have changed. The checks are in `.github/milou-r/`, with their tests (`bash .github/milou-r/test.sh`).

Secrets: `KEYSTORE` (the keystore, base64), `KEYSTORE_KEY_ALIAS`, `KEYSTORE_KEY_PASSWORD`, `KEYSTORE_STORE_PASSWORD`.
The keystore is also kept off GitHub; without it no update can be installed over the app.

Local release build: put the keystore and a `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`,
`keyPassword`) in the repository root (both are gitignored), then `./gradlew :app:assembleRelease`.

Debug builds are a separate app, "Retro Store dev" (`com.santiifm.milou.dev`, named after `app_name` in
`strings.xml`), that installs next to the release with its own data, permissions and folder grants:
`./gradlew :app:assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

The fork's own build settings (the dev build, Room's schemas, the fork's dependencies) are in `app/milou-r.gradle.kts`,
applied by one line at the end of `app/build.gradle.kts`.

## The app

- `MainActivity` is the store. The launcher component stays `.MainActivity` (the one launchers and Cocoon keep for
  the app); it extends `store/StoreActivity`, an abstract activity that holds everything the store does, and has the
  store's theme (`Theme.RetroStore`) and the configChanges that keep it the same activity when it moves between the
  screens. The name is `app_name` ("Retro Store"); the icon is `ic_launcher_retro` and `ic_launcher_retro_round`
  (adaptive, with a monochrome layer for themed icons), next to upstream's `ic_launcher` files, which stay as they
  are. `MainActivityHostsStoreTest` and `ManifestTest` hold this.
- Upstream's screens (Sources, Downloads, Settings, their NavHost routes and view models) stay in the sources,
  unreachable, and so does the update check (`VersionCheckerService` returns at once). The fork's own first UI went
  when the store took over (#28): Browse, the Details page, the tab navigation and `AppViewModel`, the companion's
  content on the second screen, the gamepad shortcuts and focus helpers, and the ROM library settings page. What the
  store still uses of it stays where it was: the hold gesture (`ui/companion/HoldButton.kt`), the removal's summary
  (`ui/screens/details/RemovalSummary.kt`), the controller's text-field keys (`ui/input/GamepadTextField.kt`) and the
  Vita3K row's texts (`ui/screens/settings/Vita3kStorageRow.kt`). `SettingsRepository` still has the old Browse's
  `browseFilter` and `browseGrid`; nothing reads them.
- The start-up work (`store/boot/StartupWork.kt`) runs once per process, from the store's onStart: the catalog seed
  (Consoles reach existing installs, below), unfinished removals, the library scan, the download queue, the store
  games, then the catalog scrape; next to them, the store games follow every rescan. A failed step is logged and the
  next one runs. Whenever the store comes back to the front afterwards (from Cocoon, Home, Android's settings), the
  library is scanned again (`FrontScan`), so a game copied in by hand shows as installed.
- Full screen (`StoreBars`): no status or navigation bar; a swipe from the edge shows them for a moment, and they are
  hidden again on resume and when the window gets its focus back.
- One state for both screens (`store/state/`): `StoreViewModel` reduces every input at once (`StoreReducer`, pure) and
  runs the work it asks for on IO (`store/effects/StoreController`), which comes back as more inputs. The cursor is
  that state, never Compose's focus: `StoreActivity.dispatchKeyEvent` takes every controller key
  (`store/input/ControllerMapper`: the Odin's buttons and hat, Megingiard's letters while Search takes text, Back as
  B), so touching either screen never changes what the controller drives. A held D-pad moves on every repeat and the
  views glide faster, never more than a step behind. B on the Store tab's featured display leaves the app.
- The top screen (`store/ui/top/`, `store/stage/`): the header (logo, Store/Library/Downloads on L1/R1 with the
  downloads ring, Search on Y, no rail) over a `Stage`. `store/stage3d/stage/FilamentStage` is the stage the store
  uses: the mockup's Shelves 3D room in Filament (a world per tab with its camera glide and swing, shelves of the
  kit's objects, the featured cards, Search's cubbies; `ShelfPlanner` plans it, taps pick objects on the CPU), no
  frames when nothing moves, nor while the settings page or a game's media viewer covers it (`StageScene.covered`,
  `FrameClock.hold`). `FlatStage` (box-art tiles at each object's front size, as the mockup lays them out:
  `SceneLayout`) stands in where Filament can't start. A game's page (`PageStage3d`) flies a copy of the game from its
  shelf to the page, where it opens, over the game's first screenshot (or its box art tinted). Screenshot mode: the
  boolean extra `com.santiifm.milou.store.SCREENSHOTS` (`adb shell am start -n
  com.santiifm.milou/.MainActivity --ez com.santiifm.milou.store.SCREENSHOTS true`) shows every change at once.
- The Store tab: the featured display and shelves (Featured, per console, With achievements, In your library).
  Featured is `assets/featured.json` (the mockup's sixteen, curated), then up to 24 with the games LaunchBox users
  rated most (`GameMetaDao.mostRated`, once the media index has them; the count is never shown), one of each title.
- A game's page (A on any game): the console's name over the title, the meta line (genre, year, developer, and the
  publisher when someone else, from the media index: the first of its genres), the Achievements chip, Get with the
  selected version's size (or Installed, the progress, the place in line), the description from the media index, and
  the media strip (Media, below). X selects the next version. Get downloads every disc of the version the library
  doesn't have yet (with its size: the last disc of three is one download), or all of them again; the installer
  writes the game folder's playlist itself, so a RetroAchievements .m3u is never started (it would queue the discs a
  second time).
- Installed (`store/effects/InstallFacts.kt`) goes by who put the files there: a version is installed when every
  disc of it is, a disc when its install's game files (`install_files`, not its playlist) are on disk or, for games
  put in by hand, when the library has a file or folder of the disc's name. One disc of three, the playlist of two
  or the game folder they share isn't the game; a disc extracted under names of its own is. "Installed in" is the
  file or folder the discs share, or their playlist when they lie apart (the flat layout); "Installs to" is where
  the selected version's discs go (`InstallPlanner.folderOf`: a multi-disc game's own folder, `bios`, a rom pack's
  download folder; nothing for a PS Vita game, which its emulator installs, nor when library install is off or lacks
  storage access, as downloads then go to the download folder). An install, a removal or a scan reloads
  the open pages' and the cursor's versions at once and the rest when they show again, so a removal shows without
  a restart; the same goes for the console pages (as many games as were loaded) and an open search's results, so
  Refresh catalog's new games show on a console page already loaded.
- Library: one shelf per console, the library's files that aren't store games (Apotris) as objects of their own.
  Downloads: Downloading, Up next (in line order), Didn't finish (when there are some), Finished; X cancels.
- Search (Y): the header's field takes Megingiard's or a hardware keyboard's typing, or the bottom screen's keys (A on
  the field, then the D-pad: A types, X deletes, Y is a space). Results are one per game: the name's prefix, then its
  words, then inside it, then the games of a console the query names, then the games whose genre, developer or
  publisher has a word starting with the query (the most rated first; three letters at least; "RPG" is
  Role-Playing; once the media index is there). An empty query shows the consoles; A opens a console's games.
- The bottom screen (`store/ui/bottom/`, `StoreBottom`): while the store is in front and the second-screen switch is
  on, a window on the second screen (`store/screen2/`: a Presentation that never takes the focus; leaving the store
  gives the screen back to Cocoon). It shows the game under the cursor (the turntable's place, size, versions,
  languages, where it installs or is), the install panel on a game's page (the versions, a tap selects one; `+N other
  files`; achievements; no screenshots or title screens, those are the top screen's), the keyboard on Search (its taps
  type; the best result opens at once), the downloads strip on Downloads, and a console's panel on its page (where
  the library puts its games, the folder the owner mapped it to if they did; nothing for the PS Vita). Get, Cancel and
  Remove there act after a 600 ms hold; a shorter touch says to keep holding.
- The turntable (`store/stage3d/turntable/`, `store/ui/bottom/TurntableHost.kt`): in the details panel the game under
  the cursor stands on a platter in 3D, the kit's object with every side printed (the back: the media index's facts,
  the default version's regions and size, libretro's in-game screenshot when it has one). It is a TextureView in the
  bottom screen's window, on the process's one Engine and its frame clock (`Store3dCore.clock`, which the top screen's
  3D shares). A drag turns it (0.75° a dp; on release it settles on a quarter turn, carried at most 120° further),
  Select turns it a quarter, a tap opens the game. Resting on a side or its back it comes to the middle of the screen,
  x1.9 or x1.5, and the details dim behind it; its scene is drawn 1.9 times larger and scaled down, so the zoomed
  print is sharp. Nothing says how to turn it (no Select hint, no arrow). Without 3D the box art stands there.
- Settings (Start, again or B to close; `store/state/SettingsReducer.kt`, `store/effects/SettingsBackend.kt`): a page
  over the top screen, its sections on L1/R1, the focused row's details and controls on the bottom screen (switches,
  the volume's notches, Previous/Next).
  - Library: install into the ROM library, the library folder, keep .zip, the multi-disc layout, each console's folder
    (Left/Right step through ES-DE's folders, A picks one of the owner's in the library folder; written once the
    choice rests 600 ms), through `data/library/LibraryOptions.kt`.
  - Access: all files access (A opens the system's page; read again when the store is back in front), the folder
    Cocoon is told about (Frontend refresh), and Vita3K's storage (A opens the picker at `VitaRoot` once Vita3K ZX is
    installed; a refusal says why on the row). Android's folder picker opens from the store's activity and comes back
    to the page; only the storage's own folders count (not the Downloads provider's or a cloud's).
  - Music and screens: music on/off and its volume (0 to 10, into `StorePrefs` at once, so the music hears it before
    the next press) and the bottom screen on/off.
  - Catalog: Refresh every console or one (see Consoles reach existing installs); a console a refresh would repair
    (failed sources, or no files yet) is marked.
  - System files: the BIOS files the store installed, each removed with `LibraryRemover` after showing what goes and
    what stays (A twice, or a hold on the bottom screen).
  - About: LaunchBox Games Database, YouTube, libretro-thumbnails, Milou, and each track as `assets/music/CREDITS.txt`
    credits it.
  - Upstream's download settings have no row: the download folder (library install off, and rom packs), concurrent
    downloads (3 by default), the speed limit, separate folders by console and unzip keep the values they have.

## Library and downloads

- **ROM library installs** (Settings > Library, on by default, needs "All files access"): downloads go to
  `ROMs/<platform>/` with ES-DE folder names (`core/platform/PlatformCatalog.kt`). Cartridge systems keep single-ROM
  zips (setting), disc systems are extracted, multi-disc games get a game folder plus `<platform>/<Game>.m3u`, BIOS
  files (and SNES enhancement chip firmware, "(Enhancement Chip)") go to `ROMs/bios/`. Consoles without a library
  folder (rom packs) go to `Download/Milou/<console>/`. A console can be mapped to another folder in the settings.
- Each install records the files it put in place (`install_files`), and whether something was there before: shared
  storage is case-insensitive on the Thor, so `bios/scph1001.bin` lands on the owner's `SCPH1001.BIN`, and a file
  that was there before is never the app's to remove. A BIOS file the library has at the same size isn't written
  again. Downloading a game again in another layout (the keep-zip setting changed) deletes what the earlier install
  wrote and the new one didn't, unless another install also claims it. Installs (and removals) take turns
  (`LibraryLock`). A Cancel counts until an install starts writing (also while it waits its turn); from there the
  install finishes, records what it wrote and its download ends installed, even if it is cancelled meanwhile. The
  flat disc layout's bin/cue discs, each in a folder of its own, get their `.m3u` too, and a playlist only goes when
  an install wrote it.
- **Removing games** (the store's Remove, below; `data/library/LibraryRemover.kt`, planned by
  `core/install/RemovalPlanner.kt`): the whole game, every version and disc in the library, including copies put in
  by hand, ROM files only (the platform's ROM extensions, directly in the platform folder or in one game folder; a
  game folder named like the game also loses the files its .cue names and dump junk). Saves and states always stay,
  also one that came in a game's archive (and an install never writes over a save the owner has).
  The confirmation shows what goes and what stays before anything happens. Never touched: files that were there
  before an install, files another install claims, anything outside the platform folders (or the rom pack folder;
  never the storage's own folders like `Download/`, `DCIM/` or `Android/`, wherever the library root is),
  `bios/` (only a BIOS item's own removal), folders unless empty, symbolic links, playlists no install wrote. The
  title's queued and running downloads are cancelled once the removal goes ahead as confirmed (a torrent whose last
  byte is in but whose install hasn't started too; one that moved on to installing meanwhile blocks it), and its
  downloads leave the list. Files are hidden first (`.<name>.rs-removing`), the game leaves the library at once,
  then they are deleted; once started, a removal finishes even if its page closes. A removal a crash or a failed
  delete left unfinished is finished at the next start with all files access, before the library scan: only the
  hidden files go (a copy of the game put back meanwhile stays), and a disc's playlist is rewritten. Getting the game
  again deletes such hidden leftovers at once. While a download of the game installs, it can't be removed.
  - In the store (`store/state/RemoveFlow.kt`, `store/effects/StoreRemovals.kt`): on a game's page one press right of
    its action when the library has some of the game (never where the cursor starts, nor while a download of it
    installs), and X on the Library shelf; never on Store shelves, console pages or in search results. The
    confirmation is the store's state, not a window: over everything on the top screen, a card in the bottom
    screen's panel. It shows the remover's plan (what goes, "Saves stay." and what else stays and why, the downloads
    it also cancels, Cocoon's line when Cocoon is installed), Keep (where the cursor starts; B) and Remove; on the
    bottom screen a hold removes. A library that changed since the plan asks again with the new one, a failure says
    why and offers Retry, and a removal that left files behind says so. Afterwards the page's cursor is on its action
    (Get), and a library file's page closes.
- The library is scanned at start, after installs, and whenever the store comes back to the front, so games you
  already have show as installed. Only game files count: the platform's ROM extensions as ES-DE lists them for
  Android, plus `.m3u` (`core/library/RomExtensions.kt`), and a folder only when it holds one. Saves, save states,
  cheats and patches never count, so the emulators' files in the ROM folders (Azahar's `n3ds/nand`, PPSSPP's
  `psp/PSP`, a melonDS `.ml1` next to its game) don't make a game installed. A console mapped to a folder without a
  list (another of ES-DE's, `lynx`, or one of the owner's own) takes any file that isn't a save or plainly not a game;
  removing a game there takes only the catalog's kinds of file (and what its .cue, .gdi or .m3u names), never its
  other files.
- The download queue is kept in the database: queued and interrupted downloads resume after a restart, in their
  order. A download waiting for its turn is queued, with its place in line; the concurrent downloads setting applies
  to waiting downloads too (`data/service/DownloadQueue.kt`). Downloads are told apart by console, file name and
  source, so a GB and a GBC game of one name, or a game and its RetroAchievements twin, are two downloads (one after
  the other: they can share a cache path or a library folder).
- Torrents: libtorrent's session is started and stopped on a background thread (`data/service/TorrentSessionKeeper.kt`):
  the first time a torrent needs it, it starts; 10 s after the last download it is paused, and after 10 minutes with
  nothing to download it is stopped (stopping it on the main thread used to freeze the screen for at least 0.75 s
  each time the last download ended). The metadata of the last few torrents is remembered, so the next file from one
  of them starts without fetching it from peers again.
- HTTP downloads (in library mode) continue where they stopped (`data/service/RangeDownload.kt`): after a dropped
  connection, a cancel and a new Get, or a restart, the server is asked for the rest (`Range`). Attempts that get
  further don't count; three in a row that don't fail the download. A finished file must be the size the server said,
  the catalog's size (to the byte, or as closely as a directory listing showed it) and, when the catalog has one, its
  SHA-256; otherwise it is deleted and the download fails without retrying. Unfinished files wait in
  `cache/http_data/<link>/` while their download is in the list, and go when it is installed or removed. With library
  mode off, HTTP downloads go straight into the download folder and start again each time, as upstream's do. The
  speed limit is one budget the running HTTP downloads share (`HttpSpeedBudget`, slots taken in turn); torrents keep
  libtorrent's own session limit.
- **Consoles reach existing installs** (`store/boot/CatalogBootstrap.kt`). The fork's consoles go in its own
  `assets/consoles_r.json` (same format as upstream's `consoles.json`, which the fork never edits; a console in both
  is the fork's). At every start, bundled consoles the database has never had are added and scraped, and a first
  scrape that was cut short is finished; before, the catalog was only made on an empty database. Consoles are added
  with IGNORE inserts, never REPLACE: replacing a console deletes its row, and the catalog's foreign key cascades to
  every file of it. A console the owner deleted in the old app's Sources stays deleted. Which consoles were added and
  how far their scrape got is kept in the `milou_r_catalog` preferences; on an existing database, a console with
  catalog files counts as finished. Only a console whose start-up scrape was cut short is cleared and scraped again.
  One whose scrape failed without a single file is tried again at each start (the failure is logged, and Settings >
  Catalog marks the console), until it has files. A scrape that failed partway is finished as it is. A console's
  sources (its catalog JSON files) are scraped one by one, and the ones that failed are kept with it
  (`failed sources:<console>`, with the catalog's size when they failed); Settings > Catalog refreshes a console or
  all of them through the same work, and gets only a console's failed sources again while its catalog is as it was
  then, or clears and scrapes it all again (a refresh cut short is finished at the next start, one that got no file is
  retried there).
  - Upstream's list counts too: a console upstream adds to `consoles.json` is in the next release (the release CI
    rebases onto upstream), and the start after that adds and scrapes it, with the rescan progress. A console upstream
    drops stays, and one deleted in Sources stays deleted.
- **The store's games** (`store/catalog/`). One row per title and console (`store_games`) instead of one per file:
  `VersionGrouper` makes a game's versions from its files (discs summed, so FF7 USA is 3 discs and 1.38 GB; a
  RetroAchievements file with the same name as a GAME file is that version, marked as having achievements; demos,
  betas, hacks, translations, BIOS and subsets go behind "+N other files"; USA first). `GameCatalog` reads them:
  shelves, console pages, search grouped by game ("zel oca" is one result), a game's versions, and the library's
  games and the files in it that aren't catalog games. `StoreGamesBuilder` builds a console's games after its
  start-up scrape, after every rescan or refresh, and at start for any console whose catalog changed since
  (`store_builds` keeps each console's file count, highest file id and grouping rules version). The Thor's catalog
  (60,740 files) makes about 28.5k games.
- **Media index** (`core/media/`, `store/meta/`). The store games' facts and media come from the
  [LaunchBox Games Database](https://gamesdb.launchbox-app.com/): genres, year, developer, publisher, players,
  overview, a YouTube video, up to six gameplay screenshots, the title screen, a box front, and how many LaunchBox
  users rated the game (the store's popularity, never shown).
  `tools/media-index` (a standalone Gradle build that compiles `core/media/` and `PlatformCatalog.kt` from the app's
  sources) turns LaunchBox's `Metadata.zip` into one gzipped JSON file per library platform (`PlatformCatalog.LAUNCHBOX`
  says which LaunchBox platforms each one takes: PSP and PSP Minis are `psp`); `.github/workflows/media-index.yml`
  runs it every Monday and force-pushes the files and a `manifest.json` as one commit to the `media-data` branch,
  unless no file changed (only from the default branch; elsewhere a run is a dry run). Pull requests and releases run
  the builder's tests too. In the app, `MediaRepository.ensure(console)` fetches the console's file the first time the
  store needs it (`files/media-index/`; asked again a week later with its ETag; a failed or wrong fetch keeps the last
  file), matches its games to the console's store games and imports them into `game_meta`, again whenever the file
  or the store games change. The store (`MediaStoreMeta`, the `StoreMetaSource`) asks for each console once per store
  session when its games first show (the Store tab's shelves in turn, the featured games' consoles first; the console
  of the game under the cursor or of a page that opens goes next), one console at a time and never on the main thread;
  the repository's week and quarter-hour rules decide whether anything is fetched. An import is a change the store
  follows: the facts of the games shown reload (the whole store only when the featured games change), and reach
  what is on the screens. Until a console's file is published (the fetch is a 404), its games simply have no facts.
  Titles match by `MediaKey`: the exact normalised name (accents, punctuation, "The" and LaunchBox's "(1990)" don't
  count), then a loose one (Roman numerals are digits, "Version"/"Edition"/"Disney" and small words don't count);
  `tools/media-index/overrides.json` pins a title to a LaunchBox id, or to 0 for no match.
  Images load from LaunchBox's image server. `VideoCheck` asks YouTube's oEmbed endpoint whether a video still plays
  embedded before it is offered, on a validated network only (`ACCESS_NETWORK_STATE`); dead videos are never offered
  again. The dev build has a probe: `adb shell "am broadcast -n
  com.santiifm.milou.dev/com.santiifm.milou.store.meta.MediaProbeReceiver --es console playstation_portable --es title
  'Ridge Racer'"` fetches and imports the console's file and logs what came of it (tag `MediaProbe`).
- Box art comes from [libretro-thumbnails](https://github.com/libretro-thumbnails) (no account or key), matched
  against each system's repo index, cached on the device. BIOS and firmware entries keep the plain console tile
  (libretro gives every SNES enhancement chip the same placeholder box).

### Frontends (Cocoon)

Cocoon keeps one registered folder per platform (its `rom_folders` table) and never imports new games silently:
it finds them and asks. Launchers and Cocoon keep the launcher component they found, `.MainActivity`, so the store
took that component over rather than getting one of its own.

- Cocoon watches the document URIs of the ROMs folder and of each registered platform folder
  (`content://com.android.externalstorage.documents/tree/primary%3AROMs/document/primary%3AROMs%2F<platform>/children`,
  a WorkManager content-URI job with a 5-30 s delay), and also looks every 6 hours and when it comes back to the
  foreground (throttled).
- Files written with plain file access don't touch those URIs, so after each install or removal the app sends the
  change notifications itself. Android only allows that with a grant for the folder: pick the ROMs folder once in
  Settings > Access > Frontend refresh.
- With the grant, about 15 s after an install Cocoon shows a notification "1 new game found. Open to choose what
  Cocoon imports." Opening it shows Library changes (per platform); Y imports, then Cocoon offers to scrape artwork.
  (Tested on the Thor with Cocoon EE, 2026-12-04.)
- The first game for a platform Cocoon has no folder for (say `ROMs/nes`) shows up the same way as "1 platform
  found": Library changes lists the platform as "New platform", and Y adds the folder and its games. Platforms can
  also be added by hand in Cocoon under Settings > Library & data > Platforms; Rescan games is next to it.
- Removing a game doesn't take it off Cocoon's list: Cocoon only drops games at "Rescan games" in its settings, and
  launching a removed one meanwhile says the ROM file isn't found. The removal's confirmation says so when Cocoon is
  installed (the manifest's `<queries>` lets the app see it).

### 3D kit

`store/stage3d/` is the store's 3D object kit: the mockup's d-kit.js objects rebuilt as Filament meshes on one shared
Engine, with a CSS-stage camera (1 world unit = 1 dp at the stage plane, so the mockup's layout holds), frames only
while something moves, and the box art, spines, backs and labels drawn with Canvas into a shared texture pool.
Filament 1.75.1 is pinned in `app/milou-r.gradle.kts`; its native libraries add about 17 MB to the APK (6 MB on
arm64). 1.75.1 never gives back the native window it takes from a Surface for a SwapChain (fixed in 1.81.0, which
needs compileSdk 37), which left a fence fd open for every screen closed. So the screens hold that window themselves
(`store/stage3d/WindowSwapChain.kt`) through the fork's own small JNI library, `app/src/main/cpp` (libstore3d, built
with the installed NDK 27.3.13750724 and CMake 3.22.1).

The cases (`store/stage3d/kit/`): jewel cases with a CD (PS1, Dreamcast's GD-ROM, Sega CD), keep cases with a disc
(PS2, GameCube's mini disc, generic), the PSP case with its UMD (the disc turns behind the back window), DS and 3DS
cases with their game card, and the PS Vita case and card (size and colour from research/vita.md, unverified). An
object builds its inside, its back print and its medium the first time it opens or turns round. The effects are
geometry and vertex colours, no custom shaders: the download fill splits the cover (and a card's label) at the
progress line with an accent edge, the spine's veil, the progress ring on the medium (one mesh, two index ranges),
the focus ring, the contact shadow and the lifted medium's shadow on the tray floor, and a small prefiltered cubemap
of a soft box for the gloss. The back prints only the facts the data has. `store/meta/CoverColors.kt` reads a
cover's vivid and average colours (as the mockup's scripts/images.py) and keeps them in `cover-colors.tsv` in the
app's files dir, so there is no database change. The store's objects on both screens take them from one cache for
the process (`store/stage3d/CoverTones.kt`), by console and cover name, so a game has the same colours on the
shelves, its page and the turntable, and in the next session.

The cartridges (`store/stage3d/kit/Cartridge*.kt`): SNES, NES, N64, Mega Drive, GBA (the mockup's), and the Game
Boy, Game Boy Color and Master System (sizes from Wikipedia and ConsoleMods, faces and crops a first drawing,
unverified). A cartridge is its outline extruded (concave ones too: the GBA's and the Game Boy's notches are
triangulated by ear clipping), with the format's face and back prints (shell light, the label's recess, grip ridges,
the step) shared by every game of the format, and the game's label (the box art cropped for the format, filling with
the download), end label on the left wall and sticker on the back. It opens by lifting toward the viewer and turning
(640 ms); its focus ring follows the outline.

The dev build has a kit viewer (no launcher entry): `adb shell am start -n
com.santiifm.milou.dev/com.santiifm.milou.store.stage3d.KitViewerActivity`. The top screen shows the mockup's PSP shelf
(for a 1:1 overlay with its screenshot) and a plank with one game of every other case format; L2/R2 (or the set
button) switch to the cartridges: the mockup's SNES shelf (as in its screenshot, with libretro's box art) and a plank
with one of every other cartridge at the mixed shelf's sizes. The bottom screen has the turntable (drag it) and the
controls. Controller: D-pad left/right selects, A focuses and opens, B closes, X spine, Y steps a download, L1/R1
turn the turntable.

### Music

`store/audio/` is the store's background music, which plays only while the store is in front. Five tracks in
`assets/music/` (Ogg Opus, 64 kbit/s, -20 LUFS, 9.46 MB, 17:14; credits and licences in `assets/music/CREDITS.txt`)
play through Media3 ExoPlayer 1.11.1 as game audio: shuffled (each round in a new order, no track back within two of
its last play), repeated, with the audio focus handled (it ducks under notifications, pauses for a call, and stops
for good when another app takes the focus), paused when headphones are unplugged, and no media session, notification
or service. aapt stores the `.ogg` files uncompressed in the APK.

- The store's activity attaches it in onCreate (`StoreMusicHost.attach`, in `StoreActivity`, which `MainActivity`
  is) and keeps the host for trailers; nothing else attaches it (`StoreMusicAttachTest`). The music fades in (1.5 s)
  when the activity starts, unless something else is already playing (then it stays silent until the next start),
  and fades out (250 ms) and stops when it stops, which gives the focus back. A recreation doesn't interrupt it: the
  music lives in a ViewModel. The screen going off silences it at once (back with the screen, after the unlock when
  the lock screen shows). The volume buttons set the media volume.
- `trailerSound()` (for trailers with sound): the music fades out (400 ms) and comes back 0.8 s after the last
  trailer ends.
- Settings in the `milou_r_store` preferences (`store/StorePrefs.kt`, set from Settings > Music and screens): on by
  default at volume 7 of 10 (the step squared: about -6 dB). Switched off, the player is released.

The release APK grows by about 10.4 MB: 9.5 MB of music and about 0.9 MB of Media3 dex.

### Media

A game's page shows its media strip under the description (`store/ui/top/MediaStrip.kt`), from the media index
(`store/meta/LaunchBoxMedia.kt`): its video (YouTube's thumbnail with a play glyph, 128 x 72 dp), up to six gameplay
shots, then the title screen, at the console's screen shape (pixel consoles' without smoothing), and libretro's snap
and title screen for games LaunchBox has fewer than two pictures of. No strip and no label when there is nothing,
and none at all for a console whose media index isn't there (until it is published, the strip asks nothing of
anyone). A picture that doesn't load leaves the strip. The video's tile shows only on a validated network, once
YouTube's oEmbed says the video is there (`VideoCheck`).

- Down from Get enters the strip, Left/Right move along it, Up goes back; A or a tap opens the viewer, the whole top
  screen, over the header. Screenshots are contain-fit on black, pixel art at a whole multiple of its size. A video
  plays in android-youtube-player 13.1.0's `YouTubePlayerView` (YouTube's IFrame player in a WebView: the
  privacy-enhanced host, origin `https://com.santiifm.milou` in both builds, no related videos or annotations), never
  focusable and with nothing drawn over it; YouTube's own controls take touches. Nothing autoplays: only A starts a
  video. The viewer takes every button: A play/pause, L1/R1 10 s back/on, Left/Right the previous/next item, Y mute,
  B back to the tile. The end of a video goes back to its tile; one longer than 10 min starts 10 % in (at most 3 min).
  It pauses when the store stops.
- The bottom screen shows the strip's thumbnails and large buttons (10 s back, play/pause, 10 s on, mute, Close) while
  the viewer is open, and the install panel, without media, otherwise.
- The music gives way to a video from its first PLAYING with sound until it ends, fails, is muted, or the viewer
  closes or moves on to a picture (`store/media/MusicDuck.kt` holds `trailerSound()`); a pause keeps it away.
- A video the player finds gone (not found, or not playable embedded: errors 100, 101 and 150) is stored dead in
  `video_checks`, never offered or asked about again. Other errors, and a player not ready after 20 s, skip it for the
  session only, so a WebView that can't play doesn't bury every video.
- The WebView spike, debug builds only: `adb shell am start -n
  com.santiifm.milou.dev/com.santiifm.milou.store.media.VideoSpikeActivity` (`--es id <id>` for another video) plays
  the two videos of research/media.md §5.2 from the app's origin; `adb logcat -s VideoSpike` shows the WebView's
  version, when the player is ready, each state and error, and which view has the focus at each key.

### PS Vita

The `psvita` platform (`sony_playstation_vita`, shown as VITA) has its own archive policy, `EMULATOR_INSTALL`: its
games are PKGs that only Vita3K can install, so nothing of it is ever copied or unpacked into `ROMs/psvita`. A game
there is its `.dpt` stub (`[vita_game_id] PCSA00011`), which Cocoon starts Vita3K from.

A console source whose link ends in `.tsv` is a NoPayStation list (`PSV_GAMES.tsv`). `NpsTsvScrapingService` reads it
with `NoPayStationTsvParser` (columns by header name; rows without a PKG link or a licence, such as `MISSING` or
`CART ONLY`, are left out; regions become No-Intro names; ™ and ® go and ": " becomes " - "), so each title is a
catalog file "<name> (<region>).pkg" like the other consoles'. Each file's title id, content id, zRIF licence and
SHA-256 go into `psn_content`, which a console's rescan clears with its files. zRIFs are never logged and never put in
a URL (`ZrifNotLoggedTest`). `consoles_r.json` adds the console with NoPayStation's list.

Installs (`data/library/VitaInstaller.kt`) go into Vita3K ZX (`org.vita3k.emulator.ikhoeyZX`), the only build with a
DocumentsProvider: Android 11+ keeps every app out of another's `Android/data`, all files access included. They need
the owner's grant on its storage once (Settings > Access > Vita3K storage; the picker opens at `VitaRoot`, and a
folder in it is refused); the grant is Android's persisted permission, nothing else is stored. The install's
messages send the owner to the store's settings (`SettingsPlacesTest`).
- The PKG downloads over plain http from Sony's CDN (`res/xml/network_security_config.xml` allows cleartext for
  `zeus.dl.playstation.net`, `ares.dl.playstation.net` and `gs.ww.np.dl.playstation.net` only), resumes like the
  other HTTP downloads, and must have the list's SHA-256.
- It then moves to `files/vita/` and becomes a job in `files/vita/jobs.json` (no database change; it outlasts a
  restart). With the grant it is copied to Vita3K's `retrostore-inbox/<content id>.pkg` and the app's copy goes.
- Vita3K is started only while the store is in front (`AppForeground`, `lifecycle-process`): Android blocks activity
  starts from the background. A job ready then waits for the app's next start, or a Get of the game. Its Emulator
  activity gets `AppStartParameters` `--pkg <inbox file> --zrif <zRIF>`, installs and quits without booting the game;
  one job at a time. The zRIF is read from `psn_content` for that intent and is never written anywhere else.
- While the app is in front it looks every 2 s for the app's `param.sfo` (its TITLE_ID) and an `eboot.bin` whose size
  stays the same. Back in front after Vita3K has quit, the inbox PKG goes and the stub `ROMs/psvita/<name>.dpt` is
  written atomically (24 bytes, no newline, at the top of the folder: Cocoon doesn't look in subfolders) and recorded
  as the file's install; the library is scanned and Cocoon told. A stub of the title already there (the owner's
  `GRAVITY RUSH.dpt`) is kept and nothing is written or recorded; a name another game's stub has gets " [<TID>]".
- Nothing installed 2 minutes after the hand-off, or not done after 20, fails: the job waits for a Get of the game.
  A Get of a game Vita3K already has downloads nothing and only writes its stub.
- The finished download's line in the list says where the install has got to. The store reads it
  (`VitaInstaller.lineOf`): until Vita3K has the game it shows the install under way (with nothing to cancel), or Get
  while it waits for the owner (the grant, a failed hand-off), which moves it on without downloading it again.

The library scan files a stub under the catalog game of the title id it names, whatever the stub is called, and by
its name when the catalog doesn't have the title. A removal (`RemovalCapability.VITA`) deletes the stub and, with the
grant, the title's `ux0/app`, `ux0/patch` and `ux0/addcont` folders in Vita3K's storage (title ids from the catalog
and from the stubs, so games put in by hand too); never `ux0/user`, the saves, which `VitaDocIds.isRemovable` checks
again before each delete. Without the grant only the stub goes, and the confirmation says so, and that the grant is
in Settings (Start) > Access. Vita3K's folders have no journal: one that can't be deleted is reported and stays.

DLC: the scrape of `PSV_GAMES.tsv` also reads NoPayStation's `PSV_DLCS.tsv` beside it, the same way (rows without a
PKG link or a zRIF, or whose content id isn't their title id's, are left out), into `psn_dlc` by the game's title id; a
DLC list that can't be read is logged and leaves the games as they are. A PS Vita game's page lists the selected
version's DLC under Get (name and size; Down from Get, then A, or a hold on the bottom screen's install panel), with
the ones Vita3K has (`ux0/addcont/<TID>/<content id after its 20th character>`, no `_dec` beside it) as installed.
They can be got once Vita3K has the game (with library install and the grant); until then the page says why. A DLC
downloads over the games' HTTP path (its SHA-256 checked when the list has one; `VitaDlcFile`: source `DLC`, the
content id in its file name, so the saved queue finds it) and goes to Vita3K through the same job and hand-off with
its own zRIF; Vita3K's pkg installer handles DLC PKGs (content type 0x16). It is done once its folder is there, seen
twice with the app in front; no stub. A DLC job whose game isn't in Vita3K waits for it. DLC downloads aren't games:
the Downloads tab doesn't list them, their rows show their progress. Removing the game removes its DLC with
`ux0/addcont/<TID>`; there is no removal of one DLC.

### Database

Room version 9. The 2→3 migration parses every catalog row (title, regions, languages, flags, disc) and rebuilds the
FTS index, so the original app's database carries over. 4→5 keys the download queue by console, file name and source
(`DownloadQueueKey`): a saved entry gets the source of the catalog file it stands for, GAME when the file has twins.
5→6 adds the store's tables (`store_games`, `store_game_keys`, `store_builds`) empty; the first start after it builds
them (`Migration5To6Test`, through the whole chain from the owner's v4 database). 6→7 (`InstallFilesSchema`) splits
each install's `paths` into `install_files` rows (kind guessed from the path, size read from the disk when needed) and
gives `installs` the journal state a removal uses, the library root and the game folder the install created
(`InstallFilesMigrationTest`). 7→8 (`store/meta/GameMetaSchema.kt`) adds the media index's tables (`game_meta`,
`game_meta_imports`, `video_checks`) empty; `MediaRepository` fills a console's rows the first time the store needs
them (`GameMetaMigrationTest`, also from the owner's v4 database). 8→9 adds `psn_content` (the PS Vita files'
licences) and `psn_dlc` (their DLC) empty; the next catalog scrape of a Vita console fills them
(`PsnContentMigrationTest`). Bump
`StoreGamesBuilder.RULES` when `VersionGrouper` changes, or anything else that computes a column of `store_games`
(`SearchRank.normalize`, `regionGroupOf`, the sort key), and every console is built again. The switch to Retro Store
(#28) changed no table: the release goes over the installed one and keeps its database, settings and library.

Room exports each version's schema to `app/schemas/`. The migrations are listed in `data/local/ForkSchema.kt`.
`MigrationHarnessTest` runs them on a database made from the exported v4 schema and on the schema of the Thor's real
database (`milou_db-4-thor.sql` in the test resources, which went through 2→3→4), and checks that the rows survive. A
new version bumps `MilouDatabase.version`, appends its migration to `ForkMigrations.ALL` and commits the new schema.
A released schema never changes: a change to it is a new version with its own migration (CI fails the run
otherwise). Pull requests that add a version are tried on the device as the dev build, never over the release.
