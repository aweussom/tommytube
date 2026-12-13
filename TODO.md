# TODO

- **Standard parts instead of home-made ones** (the owner, 2026-12-01: "best practices"; CLAUDE.md Conventions).
  Done the same evening: oauth2-proxy (sign-in), SQLite (`db.js`), nodemailer (`notify.js`), Hono (`main.js`),
  MiniSearch (`search.js`). Not done: youtubei.js (TODONT; `yt.js` follows TubeHaus instead, watched daily).
  Left: **the page on Preact + htm** (no build step, ~5 kB, imported in the browser), the owner's rule being "a
  normal-sized library made for this kind of app, that Claude knows well: use it". A rewrite of `app.js` (~1000
  lines) view by view, keeping the player, offline (`off`) and storage code as plain modules.

- **Search index: start-up build in a Worker** (optional). Done 2026-12-02: the index is updated song by song
  (`search.js` put) instead of rebuilt; the one full build at start runs in steps of 300 docs, 25 s for ~147k
  entries on the Pi, while requests and streams go on (searches meanwhile see what's in so far). A Worker would only
  shorten that window; not needed unless starts get much longer.
- **Library sync: built 2026-12-12, on the Pi** (`public/library.js`, `/api/library`; not Drive: TODONT). Tried in
  Chrome against a second device played by curl: a like, a playlist and removals both ways. Confirmed the same day:
  the iPhone's playlists showed in Chrome on the PC after a reload, and a song moved from one
  playlist to another on the iPhone moved on the PC too. Still to check: a Home Screen app next to Safari. Not synced: the queue,
  history, visited artists, downloads. A playlist is one entry (the newest change wins, whole): two devices
  adding songs to the same list while one is offline lose one side's additions; per-song entries if it happens.
- **Offline playlists: built 2026-12-01 (`off` in `app.js`, `sw.js`).** Confirmed on the iPhone the same day:
  a list downloaded and played in flight mode; per-song marks and the progress bar show; pictures were missing
  and are now kept too (confirmed offline in Chrome and on the iPhone). Still to check: a 100-song list, seeking on
  the iPhone offline, surviving a few days unused, and a list Apple changed following. Still open: the Pi's disk cache (below).
  The plan as made (on a train where every song went through Tailscale's Helsinki relay):
  a "Download" button on a saved list and on Liked songs (never automatic from a like: hundreds of MB over mobile
  data). The page fetches the songs one at a time into Cache Storage; a service worker answers `/stream/<id>`
  from it, including Range requests (Safari asks for audio in ranges; seeking breaks without them). Then: storage
  used shown, "Remove download", and a downloaded list follows Apple's changes when online (new songs fetched,
  dropped ones removed). Constraints: service workers need HTTPS, so only on the Tailscale address (not the LAN
  `http://` one); on iPhone only as a Home Screen app (Safari may evict a plain site's storage after weeks
  unused); Safari doesn't say Wi-Fi vs mobile, so the listener starts it. Size: AAC ~128 kbps ≈ 4 MB a song,
  ~400 MB for a 100-song list. Pair with the Pi's disk cache (below) so phone, Mac and kitchen don't each ask
  YouTube, and pace the Pi's fetches. Same HTTPS + Home Screen ground as the Drive sync.
- **Done 2026-12-01 ~23:15, live at `https://tommytube.duckdns.org:8443`. Left from the move:** the kitchen radio's
  shortcut to the new address (it signs in once); TT_SMTP mail tested from 9c98 (`docker compose exec tommytube deno task alert-test`).
  History: **Move to Docker on 9c98 (172.16.172.2), open to the internet** (decided 2026-12-01: through Tailscale a phone
  away from home went via the Helsinki relay, and a song could take longer to start than to play). Built and
  tested on the workstation the same day: `Dockerfile`, `compose.yaml` (Caddy + TommyTube), sign-in with Google
  (`auth.js`), `TT_CRAWL=off` for a second install. Left: a Google OAuth client (Web application, redirect URIs
  `https://tommytube.duckdns.org/auth/callback` and `http://localhost:8080/auth/callback`); a fresh SD card in
  9c98 with Docker; the router (Ubiquiti) forwarding 80 and 443 to 9c98, and the name working at home too
  (`tommytube.duckdns.org` from inside answered with the router's own UI: needs hairpin NAT or a local DNS
  entry, or the kitchen radio and phones on Wi-Fi can't reach it); copy `state/` over from radio-ai-9 (found,
  checked lists, covers) so the new one doesn't search everything again; then radio-ai-9's TommyTube off. The
  LAN listener isn't used in Docker (everything signs in, the kitchen radio too: the owner's choice).
  **Done 2026-12-01:** 9c98 = Pi 4, 8 GB, 128 GB card, Debian 13 trixie 64-bit, fresh; passwordless sudo; Docker
  29.10 (official script), `pi` in the docker group, `/etc/docker/daemon.json` log-driver journald (journald is
  volatile on Pi OS: no container logs on the card); swap zram only (`/etc/rpi/swap.conf.d/50-zram-only.conf`, as
  on the radio Pis); `/` noatime and `/tmp` tmpfs were already there. Repo cloned to `~/tommytube`, radio-ai-9's
  `state/` copied as a checked snapshot (818 JSON files; a plain tar of the live dir tore found.json). Running as
  a LAN-only test: `http://172.16.172.2:8080`, `TT_CRAWL=off`, sign-in off. Tailscale not installed yet (the owner
  runs `tailscale up`).
- **Search, next steps**: the Pi's own index (`search.js`, from tabtabtab) is live and merged with YouTube Music's.
  Suggestions while typing come from it too (`localSuggest`). Still open: artist pictures in the index,
  more aliases as gaps show up (`ALIASES` in `search.js`), and Apple's own search for artists/playlists the crawl
  hasn't reached.
- **Agentry as a second opinion** (`C:\devel\aweussom\python\agentry`, OpenAI-compatible on :8765, the Pi may
  call it): judge the near-misses the match rules leave out (length still checked strictly), and map genres/moods
  for the search index. Not needed for matching so far: Top 100 Norway went 100/100 on rules alone.
- **Sign in with the owner's own Google account** (YouTube Premium; Google AI Pro is said to include a seat,
  not visible yet): the Pi would ask as that account, giving Premium's 256 kbps audio, the account's own
  playlists, likes and history, and fewer "not a bot" walls. TubeHaus does sign-in (cookies / OAuth device
  flow); the account's cookies would live only on the Pi.
- **Radio, next steps** (built 2026-12-01 from Apple's similar artists, `stationPools`/`mix` in `explore.js`;
  measured: Sigrid Moldestad → Norwegian folk, a-ha → 80s synth-pop, ~3 s cold, cached 6 h): weight by likes and
  dislikes; for an artist Apple doesn't know it falls back to YouTube's radio (videos and live versions filtered).
- **Karaoke for the Sing lists**: Apple's Sing is vocal reduction + timed lyrics in Apple's player; ours plays
  YouTube Music's recording. Options to measure: synced lyrics (LRCLIB) and a voice-down switch.

- **Try it on the phones** (Android, and the iPhone from Safari → Add to Home Screen): a locked-screen session of an
  hour or more, track changes while locked, Bluetooth/headset buttons, the silent switch on the iPhone. The
  lock-screen recipe (plain `<audio>`, `navigator.audioSession.type = "playback"`, play on when the page comes back
  if the system paused it) is TommyTube's and i-want-sangkor's. **2026-12-01:** plays with the iPhone's screen off
  (first real confirmation); the lock screen showed ±10 s instead of next track. Leaving the
  seekbackward/seekforward handlers unset was not enough; setting them to `null` explicitly (and the buttons again
  on every `playing`) gave previous/next track, confirmed on the iPhone. Still open: an hour locked, and the track change at a song's end while locked.
- **Starting a station is slow when cold** (2026-12-01, iPhone: "tok laaaang tid"): ~3.4 s to build a cold artist
  station, plus a 2.3 s search-index rebuild that blocked the Pi at the same moment. The page now says
  "Starting radio…" and primes `<audio>` with silence on the tap (so iOS can't refuse the late play). The Web
  Worker index (above) removes the block; warming the stations of liked artists in the background would remove
  the cold build.
- **Music videos on albums**: some album tracks are the music video's id (OMV, e.g. "Take on Me"
  `djV11Xbc914`), so they play the video's sound (intros, endings). YouTube Music swaps in the song's own
  recording (ATV); find where its `next` answer names the counterpart and use that.
- **Lyrics, karaoke style** (the owner, 2026-12-05: "Putt i TODO"). Two steps:
  1. **Lines from LRCLIB** (lrclib.net: free, no key, `/api/get` by artist, title, album, length). Looked up the
     first time a song plays, kept in the database (a miss too), shown in time with the song. The view is ready in
     `i-want-nyhetene-pa-nordnorsk` `src/nyhetene/radio/static/jukebox.html` (`loadLyrics` / `tickLyrics`: the line
     now with its words lit, the next one dimmed, vanilla JS), and its JSON (lines with start, end, words) from
     `radio/lyrics.py`. We have clean title, artist and length, so none of TubeHaus' title cleaning (`lyrics.py`).
     Tried 2026-12-05: Summer in the City, Tennessee Whiskey, Kontroll på kontinentet all synced; Sigrid Moldestad's
     "Vise til ein vill fugl" not there. LRCLIB's timing is per line, no word times in any hit.
  2. **Words lit one by one** (later, only for songs in use): LRCLIB's text as the reference for
     `python/extract-lyrics-and-timing` (OpenRouter `mai-transcribe`, ~5 s, ~$0.005 a song, or
     free on the 5090). All ~109k songs would be ~$550, so per song on request, from the workstation.
  Ties in with "Karaoke for the Sing lists" above and the Kassegitar-Hero player (`karaoke.` site).
- **Long playlists**: only the first page (~100) of a playlist is read; continuations not followed.
- **Disk cache for liked songs** on the Pi: a song played often fetched once (and works when YouTube walls).
- **SABR fallback** only if the side-door clients (VISIONOS, IOS_PRODUCER, ANDROID_VR) all close. TubeHaus'
  `server/sabr/` is the reference; it's large (BotGuard in jsdom), so not before it's needed.
- A daily `deno task check` on the Pi (cron/systemd timer) that tells you when YouTube changed something.

## The app (`app/`, branch `app`)

- Android's backup of the library and the history is switched on, not yet seen to restore (reinstall, or
  `adb shell bmgr backupnow org.tommytube.app`). Sync with the Pi's library (`public/library.js`) is a separate question.
- The search index is built at start (3.2 s on a Galaxy S22, 152,511 entries, 2026-12-12); until then typing
  finds nothing. Left so (the owner: a newly fetched catalogue needs it built anyway).
- Seen by the owner on the phone (2026-12-12): playing with the screen locked, next and pause from there, Browse
  and the genre pages. Not tried: mobile network, an hour with the screen locked, the app swiped away, Bluetooth
  and headset keys, a 403 on the file (the new lookup), deleting a playlist, seeking.
- The player's volatile values (`PLAYERS` in `Yt.kt`) fetched from the server, so a YouTube change doesn't need a new APK.
- Built 2026-12-12, not yet seen on the phone: 👎 (a disliked song is passed by in a queue and never comes from a
  radio or a mix; `Library.kt`), Repeat (all, one song; the player's own repeat mode), and nothing live or video
  unasked (`Music.unasked`: radio, mixes, an artist's radio and shuffle; a song picked or in a list plays as it is).
- **Downloads (offline): built 2026-12-13** (`Downloads.kt`, `Songs.keep`). Seen on the owner's phone the same
  day: a 4-song playlist downloaded in seconds, the marks on its songs, the Library's line with the
  size; a 100-song catalogue playlist (360 MB with the first, a few minutes), the Offline pill on its card and
  in the Library. Playing in flight mode: fine (the owner, the same day).
  Not tried: waiting for Wi-Fi on mobile data, a like followed,
  removing one, the app in the background while it fetches (the worker lives in the app's process, no service of
  its own: a long download with the app put away may stop until it is opened again; WorkManager if it does).
  Covers are kept with the songs (`Covers.kt`, 2026-12-13, not yet seen offline); the lock screen's cover is
  still fetched (the player's own loader, from the address). A queue played offline skips what isn't on the phone,
  three in a row at most; "only what is downloaded" when offline isn't built.
- **Automatic downloads** (the owner, 2026-12-13, for later; YouTube Music has it as "smart downloads"): people
  forget to download before the flight, so the app keeps some music on the phone by itself: the listener sets how
  much (a number of songs, or a share of the disk), and it is chosen from what they play most, their playlists
  and likes (the owner's guess at how YouTube picks). `History.kt` has the plays. On Wi-Fi only, and it needs the
  worker to run with the app put away (WorkManager). Until then a like fetches nothing (the owner: "a like is
  only a like"): downloaded Liked songs are the ones liked when Download was pressed.
- The library's sync with the Pi (after the move to a repository of its own),
  Norwegian radio stations (Radio Browser).
- Possibly later: saving a catalogue playlist to the library, as the page does (the owner, 2026-12-12: doesn't
  think he wants it).
- **Chromecast** (the owner, 2026-12-12: must have). Nothing tried. The plan: Media3's `media3-cast` (`CastPlayer`,
  Google's Default Media Receiver, so no receiver of our own to register), and the phone serving the song's file
  to the Chromecast over the home network (a small HTTP server in the app, Range requests answered): the app
  already fetches every song whole to a file, and a googlevideo URL can't be handed on (it needs the Range header
  and the asker's address). To find out: Opus in WebM on the Chromecast at hand (AAC as the fallback), the queue
  and next song while casting, what the phone's battery saver does to the server.
- **Xbox**: the Android app can't be built for it (Xbox runs UWP apps, no Android). The page in the Xbox's Edge is
  the way that exists; whether it plays on when Edge is left is not known. A packaged web app (PWABuilder, Store
  or Dev Mode) is the next step if it doesn't.
- **Signing in with the listener's Google account, for Premium's better audio** (the owner has YouTube Premium
  Family, 2026-12-12). Signed out the app gets Opus ~130 kbit/s (itag 251) or AAC 128 (140); Premium is
  said to add AAC 256 (itag 141) and Opus 256 (774) on the YouTube Music clients (from memory, not looked up). To find out first: which player client
  hands those out signed in (the three in `PLAYERS` are the signed-out ones), how the app signs in (TubeHaus and
  yt-dlp use the TV client's device code; cookies are the other way), and what it puts at risk: this is an
  unofficial client on the listener's real account. Nothing here is tried.
- A name and a package id of its own before anyone else installs it; a signing key of its own; its own repository.
- The catalogue's address is the Pi (`CATALOG` in `App.kt`, `fetchCatalog` in the build): to a static host later.
- The queue opens at its top, not at the playing song. Icons are text glyphs.

## Playing

- **Play starts the radio when the queue has stopped by itself** (the app, 2026-12-12; the owner: one press on the
  lock screen's play button). A list played round stops, and so does radio left untouched for 3 h; what would
  follow is fetched while the last song plays and kept back (`spare` in `PlaybackService`), and Play (lock screen,
  headset, the app; a `ForwardingPlayer` in front of the session) starts it. The app's screen says so in a bar
  (`Ask.kt`), with no time limit now. When the list ends the player moves to the
  radio's first song and waits there, so the lock screen shows what Play starts. Seen by the owner the same day:
  the list went round, the radio's first song stood in the display, Play started it. Not known: how long Android keeps the stopped
  service and its notification; once it is gone, so is the play button. The page has none of this.
- **The radio after a list is made from the list** (`Mix.kt`, the app, 2026-12-12): 40 songs from the phone's
  catalogue, 24 by the list's artists (shared out by how many songs each has in it), the rest by other artists
  from the playlists that hold most of the same ones, two each at most. Under 10 found (artists the catalogue
  doesn't know): YouTube Music's radio from a song by the artist the list has most of. Not yet listened to. By
  voice: not built.
- **The page: a list stops after its round, and Play starts its radio** (2026-12-12, as in the app). Until then
  the page did not stop: the last song's radio was added behind the list (found by reading the code; the round
  itself was never played to its end). Now what follows is kept back (`P.spare`, `extendWithRadio` in `app.js`)
  after a list, and when nobody has touched the player for 3 h; the music stops with the radio's first song
  standing ready. A list's radio is made from its artists (`explore.listMix`, `/api/radio?mix=`; from the kept
  playlists, no search), the station of the artist it has most of when that gives under 10. ✕ behind a recent
  search removes it. None of it seen in a browser or on a phone yet: a list to its end, Play on the iPhone's lock
  screen after that (iOS may refuse a page that has been silent a while), three hours of radio.

## The old compilations (`compilations.js`)

- Found by the evening of 2026-12-12: Absolute Music 857 of 1,110 tracks (60 albums), the children's 647 of 784
  (31 of the 34 albums kept; three not yet). 24 of the kept albums were saved before the left-out songs were
  named, so they show the count but no names until rechecked (opened, or the nightly crawl). Still to do: a look
  at what the loose rule let through.
- **Mr Music** (the owner's wife, 2026-12-12: there was that series too). Gathered from MusicBrainz the same
  evening (scratch script, kept outside the repo): about 300 Swedish releases 1988–2016, 4,452 tracks, all but 23
  with a length; none from Norway. Mostly "Mr Music Hits" (about 185, monthly), then "Plus" (30), "Dansband" (12),
  "Country" (8) and the early numbered ones (about 23); a few listed twice under two spellings, and a dozen
  unrelated titles to drop. In the server since that night (genre page `mrmusic`): the numbered ones, Hits and
  Country, 237 discs, 3,318 tracks (the owner: not Plus, not Dansband). Not seen: how many of them were found.


## Playlists from other services (the owner, 2026-12-12; not started)

- **A user's own playlists from Spotify** (first; YouTube Music's later). A Spotify list is a track list with
  artist, title and length, like Apple's, so the looking-up and the same-recording rule are there already. It
  becomes a playlist of the user's own in Library; what isn't found is listed with a search link. One YouTube
  search a song from the home address, paced like the background.
- How the list gets out of Spotify, the owner's picture: **a browser inside the app, signed in to Spotify's own
  web page**, used only to read the playlists (no playing). In the Android app that is a WebView; the page in a
  browser can't open another site that way, so there it would be a pasted link (Spotify's open page for a shared
  list, read by the server as Apple's are) or a file. Not looked into: what Spotify's sign-in does in a WebView
  (Google's refuses them), how many songs its open page gives for a long list, and what its developer API now
  asks of a small app (Premium and very few users, as remembered; check before counting on it).
- YouTube Music's lists are on YouTube already: a pasted link can be opened and saved without any looking-up.
- Not tried before; nothing in TODONT.
- **The owner, later the same evening: the Android app first** (a WebView on Spotify's page; the web page
  inherits it later). The other way, for the page: **a script laid over Spotify's page** (as TabTabTab does, a
  bookmarklet) that lets the user milk the playlists out themselves and hand them to TommyTube. One script can
  serve both: the app injects it in its WebView, a browser runs it as a bookmarklet.
- Tried in desktop Chrome, signed out, on a public playlist (2026-12-12): the script read all 50 songs in 2.9 s.
  The list is a `role=grid` whose `aria-rowcount` is the songs plus one; only the rows in view exist, so it scrolls
  the last row into view and collects by `aria-rowindex` until nothing new comes. In a row, by structure and not
  by labels: `a[href^="/track/"]` is the title (and Spotify's id), `a[href^="/artist/"]` the artists,
  `a[href^="/album/"]` the album, the trailing `m:ss` the length. Not tried: a long list, a signed-in page
  (Liked Songs, the list of one's playlists), and a phone's WebView, which may get Spotify's mobile page (another
  layout, pushes its own app) unless it asks as a desktop browser.
- Signed in, in desktop Chrome (the owner's free account, 2026-12-13): the same script works. The library is a
  grid too ("Your Library"); each of its rows has an element with id `listrow-title-spotify:playlist:<id>` (or
  `spotify:collection:tracks` for Liked Songs), so the user's playlists can be listed from it. Liked Songs
  (`/collection/tracks`) is a track grid like any playlist's.

## The hits of a year (`compilations.js` `years`, 2026-12-13)

- In the server: `cd.year-<year>`, genre page `years`, 65 years, 4,610 tracks. Not seen: how many of the chart's
  songs the loose rule finds (no lengths), and the page in a browser.
- **Only the number ones** of Norway's chart (799 songs, the Norwegian Wikipedia). The whole weekly top 10/20
  would give a couple of hundred songs a year before 1988 too, but both places that have it (VG's own archive,
  norwegiancharts.com) reserve their content; taking their whole database is the owner's to decide, not done.
  Wikipedia's table ends in 2022.
- "The music from when I was 16": the same lists from a year of birth, kept in Library. Waits until the year
  lists have been used (the owner agreed to wait).
- The lists play in the order chart first, then the discs as they came out; shuffled was the first thought.
- **"Hits for Kids"** (the owner, 2026-12-12), gathered from MusicBrainz, not in the server: 94 titles, 2,108
  tracks, 95 without a length. Norway's own: 17 discs (nos. 4–32, with holes); Denmark's 25, Sweden's 23, and
  their numbers aren't the same discs. Which to take is the owner's to say.
- **"Now That's What I Call Music!"**: the British ones (the owner: those were the ones sold here). MusicBrainz'
  search kept answering 503 and 400 on 2026-12-12; to be fetched again.

## TommyTube as the player, the sources replaceable (the owner, 2026-12-13; not started)

- The streaming services are all taking AI music out; TommyTube should take it in. **The default source becomes
  the owner's own AI music** (Tommy RadioAI, the repository `i-want-nyhetene-pa-nordnorsk`: its jukebox on
  `:8791`, songs in a tree `music/<service>/<family>/<genre>/<artist>/<release>/<id>/`). **YouTube is something
  the user turns to themselves, by editing the address the player calls** to a TommyTube server of their own.
  What is handed out then has no grey area in it.
- TommyTube then is also **the radio player for Tommy RadioAI**: its channels (`/api/channels`, `/live.m3u8`,
  `/api/now`) belong in the player, on top.
- The contract between player and source: **this server's own API** (`home`, `genre`, `search`, `album`,
  `artist`, `radio`, `stream/<id>`, `library`; the table in README), not YouTube's answers (deeply nested, changed
  without notice; a source imitating them would write fake answers only for our parsers to unpack). The radio's
  server gets these routes beside the ones it has (it is in use, and Python); it isn't rebuilt.
- To settle: the Android app doesn't use a server today (it talks to YouTube on the phone), so it needs a second
  source that speaks this API to an address (then it can play through the Pi at home too). The page comes from
  the same server as the API, behind the sign-in: simplest is that every source serves the same page, and
  "another source" is another address; a chooser inside the page needs CORS and a sign-in across sites. Home and
  the genre pages have no Apple side for AI music; they are made from the tree. Other people's AI music means
  uploads, moderation and rights: later.
- This turns the naming plan round: not the older TommyTube renamed "tubai" (CLAUDE.md), but one TommyTube with
  sources. The jukebox's code hasn't been read, only its routes and README.
