// The catalogue for the app (app/): what this server has gathered, as one file a phone reads into its own database,
// so the app can show home, the genres and every checked playlist without a server.
//
//   catalog.ndjson.gz, one JSON value a line:
//     {v:1, at, families, home, genres:{id: page}, lists: n, songs: n}      the head
//     {id, title, sub, info, arts:[…], songs:[n, …]}                        a playlist; n: a line among the songs
//     [id, title, artist, artistId, album, albumId, len, art]               a song (seed.js pack), each once
//   catalog.json: {v, at, bytes, sha256} of that file. The app asks for this small one first, fetches the big one
//   only when `at` is newer than what it has, and checks the sum.
//
// Only what is verified: a playlist is in it when its songs were found on YouTube Music, and a page's Apple
// playlist cards are kept only for those, with the mosaic of their songs' covers and without Apple's artwork
// (CLAUDE.md: nothing from Apple unverified, Apple artwork never shown).
//
// Made every night by deploy/catalog.sh (cron) from the server's state/tommytube.db, into state/catalog/, which
// main.js serves as /catalog/ (open: it holds what the public seed holds, and playlists' names):
//   deno run --allow-read=. --allow-write=./state catalog.js ./state/catalog
// A process of its own, not the server's: all the playlists in memory at once is more than the server should hold.
import * as db from "./db.js";
import { FAMILIES } from "./public/genres.js";
import { pack } from "./seed.js";
import { plain } from "./apple.js";

const out = Deno.args[0] || "./state/catalog";
db.open("./state");
const lists = new Map(db.all("lists").filter(([, l]) => l.songs?.length));
const covers = new Map(db.all("covers"));
const pages = new Map(db.all("pages"));
db.close();

const songs = [], at = new Map(); // each song once, by video id
const lines = [];
for (const [id, l] of lists) {
  const ns = [];
  for (const s of l.songs) {
    if (!s?.id || s.video) continue;
    if (!at.has(s.id)) { at.set(s.id, songs.length); songs.push(pack(s)); }
    ns.push(at.get(s.id));
  }
  if (!ns.length) { lists.delete(id); continue; }
  lines.push({ id, title: l.title || "", sub: plain(l.sub), info: l.info || "", arts: covers.get(id)?.arts || [], songs: ns,
    missing: (l.missing || []).map((m) => [m.artist || "", m.title || ""]) }); // left out, by name: the app offers a search
}

/** a page with only what the app may show */
function clean(page) {
  const shelves = (page.shelves || []).map((s) => ({
    title: s.title,
    items: (s.items || []).flatMap((c) => {
      if (!/^(pl|cd)\./.test(c.id)) return /mzstatic/.test(c.art || "") ? [] : [c];
      if (!lists.has(c.id)) return [];
      return [{ id: c.id, kind: "playlist", title: c.title, sub: plain(c.sub), arts: covers.get(c.id)?.arts || [] }];
    }),
  })).filter((s) => s.items.length);
  return { ...page, shelves };
}
const genres = {};
for (const [k, p] of pages) if (k.startsWith("genre:") && p.data) genres[k.slice(6)] = clean(p.data);
const head = {
  v: 1, at: Date.now(),
  families: FAMILIES.map((f) => ({ id: f.id, name: f.name, genres: f.genres.map((g) => [g[0], g[1]]).filter((g) => genres[g[0]]) })),
  home: clean(pages.get("home")?.data || {}), genres, lists: lines.length, songs: songs.length,
};
const text = [head, ...lines, ...songs].map((x) => JSON.stringify(x)).join("\n") + "\n";
await Deno.mkdir(out, { recursive: true });
const gz = await new Response(new Blob([text]).stream().pipeThrough(new CompressionStream("gzip"))).arrayBuffer();
// the big file under another name first, then the small one last: a reader never sees a sum for a half-written file
await Deno.writeFile(`${out}/catalog.ndjson.gz.tmp`, new Uint8Array(gz));
await Deno.rename(`${out}/catalog.ndjson.gz.tmp`, `${out}/catalog.ndjson.gz`);
const sha256 = [...new Uint8Array(await crypto.subtle.digest("SHA-256", gz))].map((b) => b.toString(16).padStart(2, "0")).join("");
await Deno.writeTextFile(`${out}/catalog.json`, JSON.stringify({ v: 1, at: head.at, bytes: gz.byteLength, sha256 }));
console.log(`catalog: ${lines.length} playlists, ${songs.length} songs, ${Object.keys(genres).length} genres, home ${head.home.shelves.length} shelves; ${(text.length / 1e6).toFixed(1)} MB → ${(gz.byteLength / 1e6).toFixed(2)} MB gzipped`);
