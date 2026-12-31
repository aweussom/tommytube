# TODO

Open work only. What was built is in the README (Milestones) and the git history; what was tried and dropped is in
`TODONT.md`. "The owner" is Tommy; dates are when something was said or measured.

## Playing, on the server's page and in the app

- **Not yet seen on a phone, the page:** a list to its end, then Play on the iPhone's lock screen (iOS may refuse a
  page that has been silent a while); three hours of radio ("Still listening?"); an hour with the screen locked; the
  track change at a song's end while locked; Bluetooth and headset buttons; the iPhone's silent switch.
- **Not yet seen on a phone, the app:** mobile network, an hour with the screen locked, the app swiped away, Bluetooth
  and headset keys, deleting a playlist, seeking, 👎, Repeat, and that nothing live or video comes unasked
  (`Music.unasked`). Not known: how long Android keeps the stopped service and its notification; once it is gone, so
  is the play button that starts a list's radio.
- **The radio made from a list** (`Mix.kt`, `explore.listMix`): not yet listened to.
- **A station is slow when cold** (~3.4 s for an artist not asked for before): warm the stations of liked artists in
  the background. Also: weight a station by likes and dislikes. For an artist Apple doesn't know it falls back to
  YouTube's radio.
- **Music videos on albums**: some album tracks are the video's id ("Take on Me", `djV11Xbc914`) and play the video's
  sound. YouTube Music swaps in the song's own recording; find where its `next` answer names it.
- **Long playlists**: only the first page (~100) of a YouTube playlist is read.
- **Lyrics, karaoke style** (the owner, 2026-12-05):
  1. Lines from LRCLIB (free, no key; by artist, title, album, length), looked up the first time a song plays, kept in
     the database (a miss too), shown in time. The view exists in `i-want-nyhetene-pa-nordnorsk`,
     `src/nyhetene/radio/static/jukebox.html` (`loadLyrics`, `tickLyrics`), its JSON in `radio/lyrics.py`. Of four
     songs tried three were there, timed per line, never per word.
  2. Words lit one by one, later, on request only: `python/extract-lyrics-and-timing` with LRCLIB's text as the
     reference (~$0.005 a song, or free on the workstation's 5090; all of them would be ~$550).
- **Karaoke for the Sing lists**: Apple's is vocal reduction and timed lyrics in its own player. To measure: the
  lyrics above and a voice-down switch. The Kassegitar-Hero player (the `karaoke.` site) is related.

## The server and the page

- **Look through the open `tubehaus` issues** (25 on 2026-12-31) and close them. The watch's word list catches much that
  isn't ours (`bot`, `player`, `Range`), and TubeHaus split its server into `server/tubehaus/` on 2026-12-25: narrow the
  watch to `youtube/client.py`, `youtube/video.py` and `streams/googlevideo.py`?
- **A daily `deno task check` on the Pi** that says when YouTube changed something.
- **A disk cache for liked songs**: a song played often is fetched once, and plays when YouTube walls.
- **The page on Preact + htm** (no build step, ~5 kB; the owner: "a normal-sized library made for this kind of app,
  that Claude knows well"): `app.js` (1,343 lines) view by view, the player, offline and storage code kept as plain
  modules.
- **Search**: artist pictures in the index, more `ALIASES` as gaps show up, Apple's own search for what the crawl
  hasn't reached. The full build at start takes 25 s on the Pi, in steps while requests go on; a Worker only if starts
  get much longer.
- **Library sync**: a Home Screen app next to Safari not checked. A playlist is one entry, so two devices adding to the
  same list while one is offline lose one side's songs; per-song entries if it happens.
- **Offline in the page**: not checked: a 100-song list, seeking on the iPhone, a few days unused, a list that Apple
  changed.
- **The kitchen radio's shortcut** to the new address, and the alert mail tested from 9c98
  (`docker compose exec tommytube deno task alert-test`): not confirmed.
- **Agentry as a second opinion** (`python/agentry`, OpenAI-compatible on :8765): the near-misses the match rules leave
  out, and genres and moods for the search. Not needed so far: Top 100 Norway went 100/100 on rules alone.
- **A third player client** behind VISIONOS and IOS_PRODUCER, if TubeHaus or yt-dlp finds one that gives whole files.
- **SABR** only if both player clients close. TubeHaus is the reference; it's large (BotGuard in jsdom).

## The app (`app/`)

- **Chromecast** (the owner, 2026-12-12: must have). Nothing tried. The plan: `media3-cast` (`CastPlayer`, Google's
  Default Media Receiver), and the phone serving the song's file over the home network (a small HTTP server, Range
  answered), since a googlevideo URL can't be handed on. To find out: Opus in WebM on the Chromecast at hand (else AAC),
  the queue and next song while casting, what the battery saver does to the server.
- **The player's volatile values** (`PLAYERS` in `Yt.kt`) fetched from the server, so a YouTube change doesn't need a
  new APK.
- **A song's radio from Apple's similar artists**, as on the page; the app's is YouTube Music's own.
- **The library shared with the server** (`public/library.js` has the rules); the app has no sign-in today.
- **Downloads**, not tried: waiting for Wi-Fi, a list that changes, removing one, the app put away while it fetches (the
  worker lives in the app's process; WorkManager if it stops), covers offline. The lock screen's cover is still fetched
  from the network. Not built: showing only what is downloaded when offline.
- **Automatic downloads** (the owner, 2026-12-13, later; YouTube Music's "smart downloads"): people forget to download
  before the flight. The listener sets how much, and it is chosen from what they play most, their playlists and likes
  (`History.kt` has the plays). On Wi-Fi only; needs WorkManager. Until then a like fetches nothing (the owner: "a like
  is only a like").
- **Android's backup** is on, not yet seen to restore (reinstall, or `adb shell bmgr backupnow org.tommytube.app`).
- **Before anyone outside the house installs it**: a name and a package id of its own, a signing key (today the debug
  key), and the catalogue from a static host (today the Pi: `CATALOG` in `App.kt`, `fetchCatalog` in the build).
- **Norwegian radio stations** (Radio Browser).
- **Xbox**: no Android there. The page in its Edge is the way that exists; whether it plays on when Edge is left isn't
  known. Next step if not: a packaged web app (PWABuilder).
- Small: the queue opens at its top, not at the playing song; icons are text glyphs. The search finds nothing for the
  first seconds after start (3.2 s to build on a Galaxy S22), left so. Saving a catalogue playlist to the library, as
  the page does: the owner doesn't think he wants it.

## Signing in with one's own Google account at YouTube (the owner has Premium; nothing tried)

For the server and the app. Premium is said to give AAC 256 (itag 141) and Opus 256 (774), and the account's own
playlists and fewer bot walls (from memory, not looked up). To find out first: which player client hands those out
signed in, how to sign in (the TV client's device code, or cookies), and what it puts at risk: this is an unofficial
client on a real account.

## The compilation discs and the hits of a year (`compilations.js`)

- Found by the evening of 2026-12-12: Absolute Music 857 of 1,110 tracks, the children's 647 of 784. Not looked at: what
  the loose rule let through, how much of Mr Music and of the years' number ones was found, the year pages in a browser.
- **Before 1988 a year has only its number ones.** The weekly top 10/20 would give a couple of hundred songs a year, but
  both places that have it reserve their content (VG, norwegiancharts.com); taking it is the owner's to decide.
- **"The music from when I was 16"**: the year lists from a year of birth, kept in Library. Waits until the year lists
  have been used (the owner).
- **"Hits for Kids"**: gathered from MusicBrainz, not in the server: 94 titles (Norway 17, Denmark 25, Sweden 23; their
  numbers aren't the same discs). Which to take is the owner's to say.
- **"Now That's What I Call Music!"**, the British ones: MusicBrainz' search answered 503 and 400 on 2026-12-12; to be
  fetched again.

## A listener's own playlists from Spotify (the owner, 2026-12-12; not built)

- The Android app first: a WebView on Spotify's own page, signed in, with a script that reads the playlists. The same
  script as a bookmarklet serves the web page later. YouTube Music's lists need no looking-up: a pasted link.
- A list is artist, title and length, like Apple's, so the same-recording rule applies; it becomes a playlist of the
  listener's own, and what isn't found is listed with a search link. One YouTube search a song, paced like the background.
- **The script works in desktop Chrome**, signed out (50 songs in 2.9 s) and signed in (a free account). A list is a
  `role=grid`, `aria-rowcount` the songs plus one; only the rows in view exist, so scroll the last one into view and collect
  by `aria-rowindex`. In a row: `a[href^="/track/"]`, `a[href^="/artist/"]`, `a[href^="/album/"]`, and the trailing
  `m:ss`. The library is a grid too, its rows with ids `listrow-title-spotify:playlist:<id>`; Liked Songs is
  `/collection/tracks`.
- Not tried: a long list, Spotify's sign-in in a WebView, and the mobile page a phone may get.

## TommyTube as the player, the sources replaceable (the owner, 2026-12-13; not started)

- The streaming services are taking AI music out; TommyTube should take it in. **The default source becomes the owner's
  own AI music** (Tommy RadioAI, `i-want-nyhetene-pa-nordnorsk`, its jukebox on `:8791`). **YouTube is something the user
  turns to themselves**, by pointing the player at a TommyTube server of their own. What is handed out then has no grey
  area in it. The radio's channels (`/api/channels`, `/live.m3u8`, `/api/now`) belong in the player, on top.
- **The contract is this server's own API** (the table in the README), not YouTube's answers. The radio's server gets
  these routes beside its own; it isn't rebuilt.
- To settle: the app talks to YouTube on the phone, so it needs a second source that speaks this API (it could then
  play through the Pi too). The page comes from the same server as the API, so simplest is that every source serves the
  same page. Home and genres have no Apple side for AI music; they are made from its folders. Other people's AI music means
  uploads, moderation and rights: later.
- One TommyTube with sources, then, and no renaming of the older one.
