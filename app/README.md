# TommyTube for Android

A music player for Android that plays straight from YouTube Music on the phone, with no server in between
and no account. Plain Kotlin: Jetpack Compose for the screens, Media3 for the playing.

It is the phone version of [TommyTube](../README.md), the music server for a Raspberry Pi at home, and lives in the
same repository. The server's page needs the Pi to fetch every song; the app only needs it for the catalogue, and has
a copy of that inside. For an iPhone there is only the page.

## What it does

- **Home, Browse, genres and playlists** from a catalogue of some 3,000 checked playlists and 115,000 songs
  (2026-12-31) that ships inside the app. Browsing needs no network; the covers and the songs do.
- **Search as you type**, on the phone, over the catalogue: Norwegian letters folded (`pata` finds *Påtå*),
  word aliases (`jul` finds Christmas songs), prefixes, and misspelt words corrected. The keyboard's search
  key asks YouTube Music as well, for what the catalogue lacks. Earlier searches are listed under an empty box.
- **Plays in the background**, with the lock screen's and the headset's controls. A song tapped in search is
  followed by a radio that goes on as long as you listen. A playlist plays once round and stops, with the first
  song of its radio waiting: Play, on the lock screen too, starts it. That radio is made from the whole list:
  mostly its own artists, the ones with most songs most, and some from playlists like it.
- **No live versions** in a radio or an artist's songs, unless you pick one yourself. **Repeat** (all, one
  song) and **dislike** (skipped, never played again) on the player page.
- After three hours with no one touching it, the music stops at the end of a song; Play goes on.
- **Library**: liked and disliked songs and your own playlists. The build (commit and time) is
  at its foot. A song's menu suggests a playlist named after its genre.
- **Downloads**: a Download button on Liked songs, your own playlists, the catalogue's playlists and albums.
  The songs and their covers are kept on the phone and play with no network; a `↓` marks each one, and a green
  "Offline" pill each downloaded list, wherever it shows (the Library lists the downloaded albums and catalogue
  playlists too). A downloaded playlist of your own follows its changes; a like fetches nothing (Liked songs offers
  "Download 2 more"). Fetched on Wi-Fi only unless you say otherwise (at the foot of the Library), and only while the
  app is running. A tap on "✓ Downloaded" removes it.
- **Recently played** and **You might like** on Home, from what was played on this phone.
- **Backup**: Android's own, to your Google account: the library, the play history, the searches and the list of
  downloads (not the songs: they are fetched again).

Not there yet: Chromecast, the library shared with the server's page, Norwegian radio.
[`../TODO.md`](../TODO.md) has the list.

## How it works

- `core/`: pure Kotlin, no Android. `Yt.kt` talks to YouTube (InnerTube, the visitor identity, the chain of
  player clients), `Music.kt` parses its answers, `Search.kt` is the search. They are the server's `yt.js`,
  `music.js` and `search.js` translated, with the same tests against the same saved answers (`test/fixtures`).
  A fix in one goes in the other, in the same commit.
- `android/`: the app. `PlaybackService` owns the queue; each song is fetched whole to a file in the cache
  before it plays (`Songs.kt`; YouTube throttles a download without a `Range` header to about 33 KB/s).
  `Catalog.kt` keeps the catalogue in SQLite, `LocalSearch.kt` builds the search index from it at start
  (about 3 s on a Galaxy S22), `History.kt` keeps what was played, `Library.kt` the likes and
  playlists, `Mix.kt` makes a list's radio.
- **The catalogue** is made by the server every night (`../catalog.js`) as `catalog.ndjson.gz` with a
  `catalog.json` beside it (time, size, SHA-256). The build fetches it into the app when the server has a
  newer one; the app asks for a newer one at most every six hours. The address is `CATALOG` in `App.kt`
  and `fetchCatalog` in `android/build.gradle.kts`.

## Build

Needs the Android SDK and a JDK; Android Studio's own (`jbr`) is the one used. From this folder:

```sh
export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"
./gradlew :core:test                  # the parsers, the player chain, the search; on the PC
./gradlew :android:assembleRelease    # build/tommytube.apk
adb install -r build/tommytube.apk
```

`local.properties` needs `sdk.dir=<the Android SDK>`. The release build is signed with the debug key, so it installs
over an earlier one built on the same computer (library and downloads kept) but is not for a store. If the catalogue's
server is out of reach the build uses the copy it has, and fails only when it has none.

The tests in `core` read the saved answers in `../test/fixtures`, the same as the server's tests.

A newer catalogue can be laid on a phone by hand:

```sh
adb push catalog.ndjson.gz /sdcard/Android/data/org.tommytube.app/files/
```

and is read the next time the app starts.

## When YouTube breaks it

YouTube changes; the player clients in [`../players.json`](../players.json) are what goes stale first.
[`../CLAUDE.md`](../CLAUDE.md) says where current values show up. The app fetches that file from `main` by itself, at
start and when a song fails, so new values need no new build; a change to the code does.

What the app is doing: `adb logcat -s tt`. Songs that never start, with "YouTube answered 403 for the file" there, were
in builds before 2026-12-31 a visitor identity YouTube refused; later builds replace it by themselves.

## What to know before using it

This uses YouTube's own interfaces the way its apps do, without an agreement with YouTube. It is for
private use. It shows no ads and pays no one, so it is not a replacement for buying music or paying for a
streaming service if you want the artists to be paid.
