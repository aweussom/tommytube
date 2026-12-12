// Old compilation albums as playlists: the Norwegian "Absolute Music" series and its children's series. They
// aren't on any streaming service as albums (licensed track by track, for the disc only), but nearly all their
// songs are. The track lists are in the repo (seed/compilations.json); each song is verified on YouTube Music like
// an Apple playlist's (explore.js), by the loose rule of match.js, since a track list often lacks the length.
//
//   seed/compilations.json   [{ id: "cd.<name>", genre, shelf, title, sub, tracks: [{ title, artist, len }] }]
//
// genre: the genre page that lists it (public/genres.js); shelf: the row there. len 0: not known.

let all = null;
function load() {
  if (all) return;
  try {
    all = new Map(JSON.parse(Deno.readTextFileSync(new URL("./seed/compilations.json", import.meta.url))).map((c) => [c.id, c]));
  } catch (e) {
    if (!(e instanceof Deno.errors.NotFound)) throw e;
    all = new Map();
  }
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
