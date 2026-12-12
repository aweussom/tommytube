// Old compilation albums as playlists: the Norwegian "Absolute Music" series and its children's series. They
// aren't on any streaming service as albums (licensed track by track, for the disc only), but nearly all their
// songs are. The track lists are in the repo (seed/compilations.json); each song is verified on YouTube Music like
// an Apple playlist's (explore.js), by the loose rule of match.js, since a track list often lacks the length.
//
//   seed/compilations.json   [{ id: "cd.<name>", genre, shelf, title, sub, tracks: [{ title, artist, len }] }]
//
// genre: the genre page that lists it (public/genres.js); shelf: the row there. len 0: not known.
//
// The hits of a year (cd.year-1996, the genre page "years") are made here from two things: the songs that topped
// Norway's singles chart that year (seed/number-ones.json: [{ artist, title, from: "1996-03", to, weeks }], from
// the Norwegian Wikipedia's table, 1958 to 2022), then the tracks of that year's discs. A year with only the
// chart's songs is a short list; the discs cover 1988 to 2016.
import { norm } from "./match.js";

let all = null;
const read = (name) => {
  try {
    return JSON.parse(Deno.readTextFileSync(new URL(`./seed/${name}`, import.meta.url)));
  } catch (e) {
    if (!(e instanceof Deno.errors.NotFound)) throw e;
    return [];
  }
};
function load() {
  if (all) return;
  const discs = read("compilations.json");
  all = new Map([...discs, ...years(read("number-ones.json"), discs)].map((c) => [c.id, c]));
}

const NOT_THE_CHARTS = /kid|country/i; // the children's discs and the country ones aren't a year's hits
/** the year lists, newest decade first: [{ id, genre, shelf, title, sub, tracks }]. Pure. */
export function years(ones, discs) {
  const by = new Map(); // year -> Map(key -> track), in the order they go in
  const key = (t) => `${norm(t.title)}|${norm(t.artist).split(" ")[0]}`;
  const put = (y, t) => {
    if (!by.has(y)) by.set(y, new Map());
    const m = by.get(y), k = key(t), old = m.get(k);
    if (!old) m.set(k, t);
    else if (!old.len && t.len) m.set(k, { ...old, len: t.len }); // the disc knows the length, the chart doesn't
  };
  for (const o of ones) for (const y of new Set([o.from.slice(0, 4), o.to.slice(0, 4)])) put(y, { title: o.title, artist: o.artist, len: 0 });
  for (const c of discs) {
    if (!/^(19|20)\d\d$/.test(c.sub) || NOT_THE_CHARTS.test(c.shelf)) continue;
    for (const t of c.tracks) put(c.sub, t);
  }
  return [...by].sort((a, b) => (b[0].slice(0, 3) - a[0].slice(0, 3)) || (a[0] - b[0])).map(([y, m]) => ({
    id: `cd.year-${y}`, genre: "years", shelf: `${y.slice(0, 3)}0s`, title: `Hits of ${y}`, sub: y, tracks: [...m.values()],
  }));
}

export const ID = /^cd\.[\w-]{8,64}$/;

/** a compilation as explore.js reads a playlist: { id, title, sub, info, art, tracks }, or null */
export function playlist(id) {
  load();
  const c = all.get(id);
  return c ? { id, title: c.title, sub: c.sub || "", info: "", art: "", tracks: c.tracks.map((t) => ({ ...t, album: "", loose: true })) } : null;
}

/** the rows of playlist cards a genre page gets */
export function shelves(genre) {
  load();
  const by = new Map();
  for (const c of all.values()) {
    if (c.genre !== genre) continue;
    if (!by.has(c.shelf)) by.set(c.shelf, []);
    by.get(c.shelf).push({ id: c.id, kind: "playlist", title: c.title, sub: c.sub || "", art: "" });
  }
  return [...by].map(([title, items]) => ({ title, items }));
}
