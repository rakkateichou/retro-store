# Retro Store

A game store for an AYN Thor (a dual-screen Android handheld) running the Cocoon frontend with an ES-DE-style
`ROMs/<platform>` library. It is driven by the controller on both screens: a 3D room of shelves on the top screen, the
game under the cursor, its versions and the keyboard on the bottom one. It downloads games from the catalogs of public
archives and installs them straight into the library, where Cocoon finds them.

Started from santiifm/milou (https://github.com/santiifm/milou).

The app is `io.github.rakkateichou.retrostore` (the dev build `io.github.rakkateichou.retrostore.dev`); the code's
package stays `com.santiifm.milou`. Obtainium installs its releases; there is no update check in the app.

## Features

- **The store** (Store, Library and Downloads on L1/R1, Search on Y, Settings on Start). One state for both screens
  (`store/state/`, a pure reducer); the cursor is that state, never Compose's focus, so touching a screen never
  changes what the controller drives. The top screen is a Filament 3D room (`store/stage3d/`): jewel and keep cases,
  UMDs, game cards and cartridges built from the box art, a featured display and shelves per console. Where Filament
  can't start, flat box-art tiles stand in.
- **Browse by console** opens from Search. Click the left stick (L3) or tap the sort control for A–Z, Popular or
  Newest. Click the right stick (R3) or tap the filter for All games, Installed or Achievements. Featured and
  Discover rotate games from across the catalog, including consoles without a media index.
- **Local covers** can be PNG, JPEG or WebP files named after the game. Put them in
  `Android/media/io.github.rakkateichou.retrostore/covers/<platform>/` (for example, `psvita/Gravity Rush.png`)
  and restart the app. The store can also reuse artwork from Cocoon's `downloaded_media/<platform>/icon` folder.
- **A game's page**: the meta line, Get with the size (or Installed, the progress, the place in line), the description
  and the media strip (a YouTube trailer, screenshots, the title screen) from the media index. X selects a version.
  The bottom screen shows the game on a turntable, its versions, languages and where it installs.
- **Installs into the library** (`data/library/LibraryInstaller.kt`): ES-DE folder names
  (`core/platform/PlatformCatalog.kt`), single-ROM zips kept for cartridge systems, disc games extracted, multi-disc
  games in a folder with an `.m3u`, BIOS files in `ROMs/bios/`. Consoles without a library folder (rom packs) go to
  `Download/Milou/<console>/`. Each install records the files it wrote, and never writes over a save or a file that
  was there before. Needs "All files access"; without it, or with library install off, downloads go to the download
  folder picked in Settings.
- **Removal**: a game's Remove (and X on the Library shelf) shows what goes and what stays, then removes every version
  and disc it has in the library. Saves, states, BIOS files, files that were there before and anything outside the
  platform folders stay. A removal cut short is finished at the next start.
- **Downloads**: HTTP downloads resume (`Range`) and are checked against the catalog's size and SHA-256; torrents run
  in libtorrent's session, paused when idle. The queue is kept in the database and resumes after a restart. Settings
  has the number of downloads at once (1 to 5) and the speed limit.
- **Cocoon**: after an install or a removal the app notifies the ROMs folder's document URIs, which Cocoon watches,
  once the folder is granted in Settings > Access > Frontend refresh. Cocoon then offers the new game about 15 s later.
  Removed games stay in Cocoon's list until its "Rescan games".
- **From other apps**: a launcher can open the store at a game: start it with the string extra `search`
  (`adb shell am start -n <app>/com.santiifm.milou.MainActivity --es search "Gravity Rush"`).
- **Music**: five tracks in `assets/music/` (credits in `assets/music/CREDITS.txt`), shuffled while the store is in
  front, out of the way of trailers with sound.
- **Settings** (Start): Library (install into the library, its folder, keep .zip, the disc layout, downloads at once,
  the speed limit, the download folder, each console's folder), Access (all files access, frontend refresh, Vita3K's
  storage), Music and screens, Catalog (refresh a console or all), System files (the BIOS files installed) and About.

## Building

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The debug build is "Retro Store dev", a separate app with its own data that installs next to the release:
`adb install -r app/build/outputs/apk/debug/app-debug.apk`. Debug builds also have a 3D kit viewer
(`adb shell am start -n io.github.rakkateichou.retrostore.dev/com.santiifm.milou.store.stage3d.KitViewerActivity`) and
a media index probe (`MediaProbeReceiver`, tag `MediaProbe`).

A local release build needs the keystore and a `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`,
`keyPassword`) in the repository root, both gitignored: `./gradlew :app:assembleRelease`. Without them the release is
signed with the debug key.

The native code (`app/src/main/cpp`, libstore3d, which keeps Filament 1.75.1's SwapChains from leaking their native
windows) builds with NDK 27.3.13750724 and CMake 3.22.1. The dev build, the native build, Room's schemas and the
dependencies with literal coordinates are in `app/app.gradle.kts`.

## CI and releases

`.github/workflows/release.yml`:

- A push to `main` that changes more than Markdown and `docs/` runs the unit tests and the media index builder's
  tests, builds the release APK, checks it is signed with the app's key, and publishes a release: version `1.0.N`
  (also its tag), versionCode `N`, N being the count of releases with it, titled "Retro Store 1.0.N" with
  `Retro-Store-1.0.N.apk`. Actions > Release > Run workflow releases by hand (a commit that already is the latest
  release only with "force").
- A pull request to `main` gets the tests and a signed APK as a workflow artifact, numbered like the latest release
  (`retro-store-pr-12-1.0.14`), so `adb install -r -i dev.imranr.obtainium.fdroid <apk>` puts it over the installed
  release and keeps its data and Obtainium as the installer. A pull request that changes the database version gets no
  APK: try it as the dev build, which has its own database.
- Both check the Room schemas: `app/schemas` must be what is committed after the build, and a schema the latest
  release has must not change.

Secrets: `KEYSTORE` (the keystore, base64), `KEYSTORE_KEY_ALIAS`, `KEYSTORE_KEY_PASSWORD`, `KEYSTORE_STORE_PASSWORD`.
Keep the keystore off GitHub too: without it no update installs over the app. The scripts and their tests are in
`.github/ci/` (`bash .github/ci/test.sh`).

## Media index

The games' facts and media come from the [LaunchBox Games Database](https://gamesdb.launchbox-app.com/): genres,
year, developer, publisher, overview, a YouTube video, screenshots, the title screen, a poster or the advertising flyer
of the time (the store's walls hang them; a game without one hangs as its box art printed as a poster), and how many
users rated it (used for Popular sorting and Featured). `tools/media-index`, a standalone Gradle build that compiles the app's
`core/media/` and `PlatformCatalog.kt`, turns LaunchBox's `Metadata.zip` into one gzipped JSON file per library
platform. `.github/workflows/media-index.yml` runs it every Monday (and by hand) and force-pushes the files as one
commit to this repository's `media-data` branch, only from the default branch and only when a file changed. The app
fetches a console's file from `https://raw.githubusercontent.com/rakkateichou/retro-store/media-data/` the first time
the store needs it, asks again a week later with its ETag, and imports it into `game_meta`. Until a console's file is
published its games have no facts. `tools/media-index/overrides.json` pins a title to a LaunchBox id (or to none).
An edition can specify its own release year alongside the id. The Switch entry for A Little to the Left uses the
game's media and the [2024 release year of the Extra Tidy Edition](https://www.wearesecretmode.com/news/a-little-to-the-left-extra-tidy-edition-out-now-in-europe).

The bundled cover lookup uses [HexFlow Covers](https://github.com/Andiweli/HexFlow-Covers) with
[Libretro's release names and serials](https://github.com/libretro/libretro-database) for PSP and Vita. On Switch,
it uses official Nintendo eShop icons indexed by [TitleDB](https://github.com/blawar/titledb) when a box front is
missing. Run `python tools/cover-index/build.py` to refresh the lookup. The images themselves load on demand.

Trailers play in YouTube's IFrame player (android-youtube-player) from the privacy-enhanced host, with the app's id
as the origin, only when A starts them; YouTube's oEmbed is asked first whether a video still plays embedded.

Box art comes from [libretro-thumbnails](https://github.com/libretro-thumbnails), matched against each system's repo
index: the exact name, else the same title (then compared loosely: punctuation, spaces, accents and "The"/"and" don't
count) in the best region, a USA, World or European box before an Asian one for a western game. When libretro has no
box, or only an Asian one for a western game, the console's LaunchBox box front is used once its media index is
imported (`CoverPick`). Every cover, 2D and 3D, comes from `CoverRepository.coverUrl`.

## My Abandonware

Browse **MS-DOS** or **Windows** in the Store, or search for a title. Both shelves include the My Abandonware catalogue and locally matched LaunchBox metadata. A game page also loads the source’s edition-specific screenshots and available files. Hold **Get** to choose an edition file or visit the source page for purchase links and installation notes. In library mode, DOSBox Pure can mount a downloaded DOS ZIP directly. Windows archives retain the original installer and directory layout in `ROMs/windows/`.

Early PC boxes include a 3½-inch floppy with a printed title, metal shutter and drive hub. An identified CD or floppy edition takes precedence. The visual defaults to a floppy through 1994 and a disc from 1995. The Blender source for the metalwork is in `tools/floppy-model/`.

**More like this** looks across all platforms. It uses overlapping genres, gameplay descriptions, series and developer, with smaller contributions from publisher, release year and popularity. Close matches can favour a platform that has appeared less often on the row.

To refresh the bundled data, run `python tools/abandonware-index/build.py <cache-directory>` followed by `gradlew -p tools/media-index run "--args=--abandonware <Metadata.zip> <absolute-path-to-app/src/main/assets/abandonware>"`. Use a fresh listing cache for a new snapshot and update the catalogue revision in `AbandonwareCatalog.kt`.

## Steam through GameNative

In Retro Store, press Start, open **Catalog**, then **Steam library**. Choose **Share library** in GameNative while signed in to Steam. Retro Store can then show this account’s games in Browse by console, search, and the Store shelves.

Both Steam filters are on by default in **Catalog**. **Hide demanding Steam games** checks the published minimum PC requirements. Every listed graphics option must be a recognized desktop GPU, and the game must require at least 8 GB of RAM. The filter then looks for a strong GPU requirement, at least 12 GB of system RAM, a 100 GB or larger install, or DirectX 12 with additional hardware or storage requirements. Games with incomplete or inconclusive requirements stay visible. **Hide multiplayer-only Steam games** checks for a multiplayer mode on a listing without single-player.

Both settings apply to Steam browsing, search, Featured, Discover and **More like this**, including suggestions on other platforms’ game pages. Installed Steam games remain accessible through the library, Steam browsing and search. Recommendations still follow the filters for those games. Each filter can be switched off independently.

Steam cards show the published release year alongside the platform. GameNative supplies it from your Steam library, with the local Steam listing as a fallback. Browse by console also uses the year for **Newest** sorting.

Steam shelves use the artwork paths published by Steam and cache them locally. Older titles can use their store banner. A demo or beta without its own art can use the cover of its base game in your library.

Steam game pages also cache the store description, genre, developer, publisher and screenshot list. The media strip shows up to six screenshots and a Steam trailer when available. Trailers play in the app with the same pause, seek and mute controls as console trailers. GameNative shows the download size in its install prompt.

Retro Store checks these flags on the device using a bundled index derived from public Steam listings in [frankjc2022/steam-dataset](https://huggingface.co/datasets/frankjc2022/steam-dataset). The source revision and rebuild command are in [the index generator](tools/steam-filters/build.py).

**Get** opens the selected game’s install prompt in GameNative. GameNative manages the download and game files. With Retro Store’s library mode and storage access enabled, completed installations get a Cocoon shortcut in the `steam` folder under your ROM library. Existing shortcuts are preserved. Reopen **Steam library** to disconnect or to share a different account.

## PS Vita

PS Vita games come from [NoPayStation](https://nopaystation.com/)'s lists: a console source ending in `.tsv`
(`PSV_GAMES.tsv`, with `PSV_DLCS.tsv` beside it) is read by `NpsTsvScrapingService`. Each title's id, content id,
zRIF licence and SHA-256 go into `psn_content` (DLC into `psn_dlc`); zRIFs are never logged or put in a URL.

They install into Vita3K ZX (`org.vita3k.emulator.ikhoeyZX`), the only Vita3K build with a DocumentsProvider, after
a grant on its storage once (Settings > Access > Vita3K storage). The PKG downloads from Sony's CDN (cleartext only
for its hosts), is checked, copied into Vita3K's `retrostore-inbox/`, and
Vita3K is started with `--pkg` and `--zrif` while the store is in front; it installs and quits. Then the app writes
the stub `ROMs/psvita/<name>.dpt` that Cocoon starts the game from. DLC is listed on a game's page once Vita3K has
the game and installs the same way. Removing a game deletes its stub and, with the grant, the title's `ux0/app`,
`ux0/patch`, `ux0/addcont` and `ux0/license` folders; never `ux0/user`, the saves. The jobs live in
`files/vita/jobs.json`.

## Database

Room (`MilouDatabase`, the file `milou_db`), version 10. Each version's schema is exported to `app/schemas/`, and the
migrations are listed in `data/local/ForkSchema.kt`: 2→3 parses the catalog rows, 4→5 keys the download queue, 5→6
adds the store's games, 6→7 the install journal (`install_files`), 7→8 the media index's tables, 8→9 the PS Vita
licences and DLC, 9→10 the games' posters. `MigrationHarnessTest` runs them from a real v4 database. A new version bumps
`MilouDatabase.version`, appends its migration to `ForkMigrations.ALL` and commits the new schema; a released schema
never changes in place (CI fails the run).

Besides the database the app keeps the DataStore `user_settings` (the library and download settings), the
SharedPreferences `milou_r_store` (music), `milou_r_companion` (the bottom screen) and `milou_r_catalog` (the catalog
scrape's progress), and in its files dir `media-index/`, `thumbnail-index/`, `vita/` and `cover-colors.tsv`.
