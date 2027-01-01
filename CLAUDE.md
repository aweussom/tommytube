# TommyTube: how to work on it

One repository for the server, its page (`public/`) and the Android app (`app/`), on one branch, `main`.
(Called Husmusikk until 2026-12-01. "TommyTube" in `i-want-nyhetene-pa-nordnorsk` is another, older program: the AI-music
player there. The plan is to join them, not rename: TODO.md, "the sources replaceable".)

Read `TODONT.md` before proposing anything structural. `TODO.md` holds open work only: when something is done, take it
out (a line in the README's Milestones if a listener would notice).

## Layout: the server and the page

- `yt.js`: talking to YouTube. InnerTube calls, visitor identity, the player-client chain, stream lookup cache. **Ported
  from TubeHaus** (`biolend83/tubehaus`, Python; since 2026-12-25 in `server/tubehaus/youtube/client.py`,
  `youtube/video.py` and `streams/googlevideo.py`) and kept in step with it: a daily Action
  (`.github/workflows/tubehaus-watch.yml`) opens an issue labelled `tubehaus` when TubeHaus changes that code. Port its
  fixes rather than finding our own (the owner: don't chase YouTube's moving goalposts alone).
- `players.json`: **what YouTube makes us change now and then** (client versions, User-Agents, formats in order), one file
  for the server (`yt.js`) and the app. The app has a copy inside (`Players.kt`) and fetches the one on `main` from
  GitHub at start and when a song fails (`Yt.renew`): **a push to `main` reaches the phones**, with no build in between.
  What it can't use (`Players.parse`) it leaves. Raise `format` only when an older app couldn't read the file: that app
  then stays on the values it has. The server gets it with a deploy.
- `music.js`: pure parsers, WEB_REMIX JSON to `{song}` / `{card}` objects. No network, no Deno: tested under
  Deno and Node against `test/fixtures/` (real answers, trimmed, saved 2026-12-01 from Norway).
- `main.js`: **Hono** on `Deno.serve`. JSON API with a TTL cache (stale served if YouTube fails), `/stream/<id>` proxy,
  static `public/` (serveStatic + etag, no-cache). Dependencies: `deno.json` imports, pinned in `deno.lock`.
- `db.js`: the state, **SQLite** (`node:sqlite`), `state/tommytube.db`, a key-value table per kind (found, covers,
  lists, pages, meta). Callers keep Maps; writes are queued and committed once a minute and on SIGTERM (SD card).
- `public/`: the page. Vanilla JS, hash routes, no build step. Open pages reload themselves after a deploy:
  the build writes `version.txt` (`TT_VERSION`, `git describe --always --dirty`; gitignored),
  `/api/version` answers it, `checkVersion` in `app.js` reloads when it changed and the listener isn't playing.
  Commit before deploying so the version names a real commit.
- `explore.js`: content to browse: home, genre pages (`public/genres.js` is the map), Apple Music playlists made
  playable (each song verified with `match.js`), kept in the database, walked in the background, playlist covers.
- `search.js`: the Pi's own search, on **MiniSearch**, plus Norwegian folding, aliases and the exact/prefix/correct
  rules (from tabtabtab; `test/search_test.js`);
  `explore.js` feeds it (verified songs, checked lists, page cards, genres), `main.js` merges it with YouTube's.
- **The crawl** (`main.js`): every genre page after start and nightly at 04; its playlists go to the walk, which is
  paced to one YouTube search a second in the background (`pace()` in `explore.js`).
- `apple.js`: pure parsers for music.apple.com pages (`serialized-server-data`). `match.js`: the same-recording rule.
- `seed.js` + `seed/found.json.gz`: **the seed**, songs this Pi verified on YouTube Music (only hits, keyed like
  the database's `found`), shipped in the repo so a new installation doesn't search them again from its own address.
  Read at start (`explore.loadSeed`, never overrides the server's own lookups). **Refresh it now and then** (not every
  commit: 12.9 MB at 111k songs on 2026-12-12, and each refresh stays in git history; not automated, the owner,
  2026-12-12: it only matters to a new installation). From the development machine: `deploy/seed-refresh.sh`
  (a one-off container on 9c98 while the server keeps going, SQLite WAL lets both read; written to /tmp so the
  Pi's git tree stays clean for `git pull`), then commit. Documented only here and in the script (the owner's wish).
- `compilations.js` + `seed/compilations.json`: **the old compilation albums as playlists** (ids `cd.…`, the genre page
  `absolute`): the Norwegian "Absolute Music" 1–60 (1991–2009, 1,110 tracks) and the children's series ("Absolute Kidz",
  33 albums, mostly the Swedish pressings, and Norway's "Absolute Kids"; 845 tracks). Track lists: Absolute Music from
  the nynorsk Wikipedia's articles, with lengths from MusicBrainz where it has the album and the track (949 of 1,110);
  the children's from MusicBrainz. And Sweden's monthly **"Mr Music"** (genre page `mrmusic`; 237 discs, 3,318 tracks,
  1988–2016, from MusicBrainz, 2026-12-12): the numbered ones, "Hits" and "Country"; "Plus", "Dansband" and the yearly
  collections were left out (the owner). Named by year and month ("Mr Music Hits 1995-05"), since the discs spell it a
  dozen ways. **The hits of a year** (`cd.year-1996`, genre page `years`) aren't in that file: `years()` makes them at
  start from `seed/number-ones.json` (the 799 songs that topped Norway's singles chart 1958–2022, from the Norwegian
  Wikipedia's table; no lengths) and the discs of that year (not the children's or the country ones), so a disc added to
  the file is in its year too. Only the chart's number ones, from Wikipedia: the chart's own archive (VG) and
  norwegiancharts.com both reserve their content, and their whole database wasn't taken (2026-12-13). Their songs are
  verified by the **loose rule** (`match.pick`, tracks marked `loose`: the length first; else artist and title alone,
  and no edit or other version; the owner, 2026-12-12, for these only). Checked, kept and walked like Apple's playlists.
  The file was made once, by hand (MusicBrainz: one request a second at most, it shuts the door for a while otherwise).
- `catalog.js` + `deploy/catalog.sh`: **the catalogue for the app**: every verified playlist with
  its songs, home and the genres as `state/catalog/catalog.ndjson.gz`, and `catalog.json` with its time, size and
  SHA-256. From pi's crontab on 9c98 at 05:10, in a one-off container (not in the server: too much memory);
  `main.js` serves `/catalog/` and the Caddyfile leaves it open (the app can't sign in; it holds what the public
  seed holds). Its log: `state/catalog.log`.
- **Backup**: `deploy/backup.sh` from pi's crontab on 9c98 at 04:30: `sqlite3 .backup` of the database, gzipped, by
  rclone to the owner's Google Drive (the remote is named `tommytube-backup` on 9c98, so the crontab line sets
  `TT_BACKUP_REMOTE=tommytube-backup:tommytube-backup`; Drive keeps the earlier nights as versions). Its log:
  `state/backup.log`. The script says how to set it up and how to get a copy back.
- `public/library.js`: **the library's sync** (likes, dislikes, saved lists, own playlists), pure, shared by the
  page (`sync` in `app.js`; `store.set` stamps every change) and the server (`POST /api/library`, kind `library` in
  the database, one document per e-mail address from `X-Auth-Request-Email`). Newest entry wins, removals are kept
  as entries; a device sends its changes and the rev it saw, and gets what it lacks (`test/library_test.js`).
  A new page file must also be in `sw.js` `FILES` and the Caddyfile's `@open`; a changed Caddyfile needs
  `docker compose restart caddy` (a single-file mount doesn't follow `git pull`).
- `notify.js`: mail to the owner by **nodemailer** over SMTP (Gmail by default; `deno task alert-test`); does nothing
  unless configured.
- `check.js`: the live check. Run it on the Pi after any change to `yt.js` or `music.js`.

## Layout: the app (`app/`)

**The Android app, plain Kotlin**, which plays straight from YouTube on the phone, without the Pi. `core/` is `yt.js`
and `music.js` translated (`Yt.kt`, `Music.kt`; no Android, tested on the PC against the same `test/fixtures`:
`./gradlew :core:test`); a fix in `yt.js` or `music.js` goes there too. `android/` is the app (Compose, Media3):
`PlaybackService` owns the queue and fetches each song whole to a file (`Songs.kt`). Build: `JAVA_HOME` = Android
Studio's `jbr`, `./gradlew :android:assembleRelease` (the APK is also written as `app/build/tommytube.apk`). React
Native was tried first (TODONT).

**The catalogue** (home, genres, the checked playlists with their songs) comes from this server: `catalog.js`
writes `catalog.ndjson.gz` from the database (run like the seed, in a one-off container; 16.6 MB on 2026-12-12,
not in git), and the app reads it into a SQLite database of its own (`Catalog.kt`; 113k lines in 2 s on a
Galaxy S22). It ships inside the app: the build fetches it from the server when it has a newer one (`fetchCatalog` in
`app/android/build.gradle.kts`, checked against its SHA-256; into `assets/`, gitignored). The
app asks the server for a newer one at start, at most every six hours (`Catalog.refresh`); one can also be laid on a
phone by hand (`adb push catalog.ndjson.gz /sdcard/Android/data/org.tommytube.app/files/`, then start the app again).

`History.kt` keeps what was played, on the phone
only; Home's "Recently played" and "You might like" (playlists holding most of the artists played and liked)
are made from it and the catalogue.

**Downloads** (`Downloads.kt`): the lists the listener keeps on the phone (`downloads.json`: liked songs, own
playlists, catalogue playlists, albums) and one worker that fetches what is missing, on Wi-Fi unless told
otherwise; the files are `Songs`' kept ones (`files/kept`, outside the cache, moved there, never trimmed), and their
covers are kept beside them (`Covers.kt`, `files/kept-art`; every picture on a screen asks there first, `pic`). A
refusal from YouTube (503) pauses it an hour, as the server's background work stops at a wall.

**Search** is the phone's own, as it is typed: `core/Search.kt` has the rules of `search.js` (folding, aliases,
exact/prefix/corrected; the same tests) and an index of its own in place of MiniSearch; `LocalSearch.kt` builds
it at start from the catalogue. A change to the rules in `search.js` goes there too. The search key asks YouTube
as well.

**Backup**: Android's own, only `library.json`, `searches.txt`, `downloads.json` and `history.db`
(`res/xml/backup_rules*.xml`).

## Invariants (measured; 2026-12-01 where no date is given)

- **Every player request carries `visitorData`** (context + `X-Goog-Visitor-Id`). Without one, VISIONOS
  answers `LOGIN_REQUIRED` "Sign in to confirm you're not a bot"; with one, OK in ~110 ms.
- **Always send a `Range` header to googlevideo.** Without one the download is throttled to ~33 KB/s
  (112 s for a 3.7 MB song); with `Range: bytes=0-<size-1>` the same file takes ~0.4 s. `yt.open` turns
  a request with no Range into a full explicit range upstream.
- **A visitor identity can be refused all audio** (403 on every file, though the player answers OK; 6 of 16 fresh ones,
  2026-12-31): `yt.open` (the app: `Songs.file` with `Yt.refused`) replaces it. Fetch audio through those, not by hand.
- **Stream URLs only work from the address that asked for them**, so the page's audio must go through
  the server; a browser can never be handed a googlevideo URL. The app asks and fetches on the phone itself.
- **Parse by structure, not by labels.** Unfiltered search is a flat list of rows (no shelves since late
  2026); a row's kind comes from `pageType` / `musicVideoType` / the presence of a `videoId`, and credits
  from which runs link to `UC…` (artist) or `MPRE…` (album). Texts like "Song • …" are localized.
- Songs come from the songs-filtered search (`params` in `main.js`): unfiltered rows often lack the artist.
- Without Docker (the old way; not in use): the server binds `127.0.0.1:8796` for `tailscale serve` (HTTPS :8444 on the
  tailnet) and, with `TT_LAN_PORT=8444`, plain HTTP on the same port number on every LAN address (found at start; the
  owner wants one port to remember). No login there: home network and tailnet only, never Funnel or a router port.
- **The home address is shared with the household's own YouTube.** Background searches (walk, crawl) are paced to one a
  second, optionally capped per day (`TT_CRAWL_PER_DAY`; off since the owner doesn't use YouTube himself, 2026-12-01);
  the first sign of a wall (429/503, `LOGIN_REQUIRED`) stops all background work for 24 h (`yt.config.onWall` →
  `explore.wall`, kept in the database, meta `crawl`). Never retry past a wall or fetch new visitor identities for the
  background. `/api/health` shows today's count and any pause. The first sign of a wall is also mailed (`notify.js`:
  SMTP, Gmail by default; secrets only in `/etc/tommytube.env` on the Pi or `.env` in Docker, never in the repo).
- **Format per player**: AAC (MP4) for iPhone/iPad/Safari, Opus (WebM) for the rest; `?f=aac|opus` on `/stream/<id>`
  decides for anything else (the kitchen radio). One player answer serves both (`yt.stream`).

- **Apple first, YouTube Music fills gaps** (the owner: "YouTube is a mess"). The page never names a source.
- **Nothing from Apple is shown unverified** (owner rule, see TODONT). Apple artwork is never shown (owner).
- **Answer at once, refresh behind**: home/genre/album/artist answers and kept Apple lists are served even when old;
  the fresh one is fetched in the background. State on disk: `state/tommytube.db` (`db.js`).
- **Where it runs** (2026-12-01): 9c98 (172.16.172.2, Pi 4, Docker compose in `~/tommytube`),
  `https://tommytube.duckdns.org:8443`: the ISP blocks incoming 80/443, so the router forwards 8443 to 9c98's 443 and
  the certificate comes by DNS challenge (TODONT). radio-ai-9's old systemd install is stopped and disabled. Deploy:
  `ssh 172.16.172.2 'cd ~/tommytube && git pull && TT_VERSION=$(git describe --always --dirty) docker compose up -d --build'`
  (commit and push first). `deploy/deploy.sh` is the old Pi/systemd way.
- **Open to the internet only behind oauth2-proxy** (Docker: `compose.yaml`, `deploy/Caddyfile`): Caddy's
  `forward_auth` asks oauth2-proxy first; `/api/*` and `/stream/*` are never served signed out, or the house
  becomes an open YouTube proxy. The page's own files stay open (public repo; a Home Screen app installs and its
  offline copy starts). The app trusts `X-Auth-Request-Email` only because Caddy strips it from requests and sets
  it from oauth2-proxy. `sw.js` never treats `/oauth2/*` or a redirected answer as the page.
- **Other sites behind the same sign-in** (2026-12-03): `deploy/sites/*.caddy` on the Pi (not in git;
  `example.caddy.txt` shows how), one cookie for all (`TT_COOKIE_DOMAIN`, `TT_REDIRECT_DOMAINS` in `.env`).
  Now: `karaoke.tommytube.duckdns.org:8443` → the Kassegitar-Hero player (`python/i-want-akustisk-karaoke`,
  `spiller.py`) on the workstation, `172.16.172.4:8794`; it answers only 172.16.172.2 and gets `X-Auth-Request-Email`.
  **`allowed-emails.txt` is also the list of who may edit karaoke songs** (from a PC; phones and tablets only play):
  the player has no list of its own (the owner: one file to keep). A 502 there means the workstation is off.
  In a site file, `redir * /path`, never `redir /path` (a bare path is a matcher; that kept Caddy down a minute).

## When YouTube breaks it

1. `docker compose exec tommytube deno task check` on the Pi says which step fails; for the app, `adb logcat -s tt`.
2. Player failures: update the client versions in `players.json` (server and app). TubeHaus' `ENG_PLAYERS` and yt-dlp's
   `_base.py` are where current values show up first.
3. Parser failures: save a fresh answer (see how `test/fixtures` were made: trim `menu`, tracking params)
   and fix `music.js` and `Music.kt` against it, with a test in both.
4. The Pi gets it with a deploy. The app fetches `players.json` by itself once it is on `main`; a change to the code
   needs a new APK (built from a clean commit, so its version names one).

## Conventions

- **Server: the standard way, not home-made** (the owner, 2026-12-01). Where a problem has a solution everyone uses
  (SQLite for state, an OIDC proxy or library for sign-in, nodemailer for mail, a common router), use that, so the
  next reader recognises it instead of having to understand it. Small, well-known dependencies (npm:/jsr:) are
  fine; inventing our own version is not. (The earlier "no dependencies" rule is gone.)
- **Page: no framework, no build step.** Plain JS modules in `public/`; avoiding a heavy JavaScript stack in the
  browser was the point, and still is.
- **One repository, one branch** (the owner, 2026-12-31; TODONT). A fix to YouTube's moving parts, the parsers or the
  search rules goes into the JavaScript and the Kotlin in the same commit. Name the files when
  committing, never `git add -A` or `git commit -a` with new files about. (2026-12-13: 1,363 of the app's build files
  went to GitHub that way and had to be force-pushed away; `app/.gitignore` covers them now.)
- Deno permissions stay narrow (`deno.json` tasks and the systemd unit list them).
- `deploy/deploy.sh` and `deploy/tommytube.service` are for the way without Docker: low priority and a 300 MB cap, since
  that Pi was a radio station's first.
