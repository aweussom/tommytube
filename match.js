// Is this YouTube Music song the same recording as that track from somewhere else (Apple Music, Spotify)?
// The owner's rule: nothing from another service is shown unless it is verified to exist on YouTube Music.
// "Verified" here means all of: an artist matches, the title matches, the length is within a few seconds,
// and neither title is a different version (live, remix, acoustic…) of the other. Pure, tested.

/** lowercase letters and digits of any script, accents and bracketed parts gone */
export function norm(s) {
  return String(s || "").toLowerCase().normalize("NFKD").replace(/\p{M}/gu, "")
    .replace(/\(.*?\)|\[.*?\]/g, " ").replace(/\s[-–—]\s.*$/, " ").replace(/\b(feat|ft|featuring)\b.*$/, " ")
    .replace(/[^\p{L}\p{N}]+/gu, " ").trim();
}

const names = (s) => String(s || "").split(/,|&|\band\b|\bx\b|\bfeat\.?|\bft\.?|\bwith\b/i).map(norm).filter(Boolean);
// "Single Version", "Radio Edit", "Remastered" name the same recording (lengths are checked anyway)
const VERSION = /\b(live|remix|mix|acoustic|instrumental|karaoke|sped up|slowed|reverb|cover|demo)\b/g;
const versions = (s) => new Set(String(s || "").toLowerCase().match(VERSION) || []);
// with no length to check, an edit is another version too ("Radio Edit", "Phunk Investigation Radio Edit",
// "Album Version", "Extended"): the owner, 2026-12-12
const EDITION = /\b(edit|radio|version|extended|club|dub|cut)\b/g;
const editions = (s) => new Set(String(s || "").toLowerCase().match(EDITION) || []);

/**
 * title and length agree and neither is another version: the same recording if the artist agrees too.
 * anyLen: the length isn't asked about (a compilation's track list that doesn't give one; see pick).
 */
export function alike(t, s, anyLen = false) {
  if (!s || s.video || !s.len) return false;
  if (!anyLen && (!t.len || Math.abs(s.len - t.len) > Math.max(4, t.len * 0.03))) return false;
  const tt = norm(t.title), st = norm(s.title);
  if (!tt || !st || !(tt === st || st.startsWith(tt + " ") || tt.startsWith(st + " "))) return false;
  const sameSet = (a, b) => a.size === b.size && [...a].every((w) => b.has(w));
  if (anyLen && !sameSet(editions(t.title), editions(s.title))) return false;
  return sameSet(versions(t.title), versions(s.title));
}

/** t: { title, artist, len } from elsewhere; s: a YouTube Music song */
export function same(t, s, anyLen = false) {
  if (!alike(t, s, anyLen)) return false;
  const ta = names(t.artist), sa = names(s.artist);
  return ta.some((a) => sa.some((b) => a === b || a.includes(b) || b.includes(a)));
}

/**
 * The first of YouTube Music's top answers that is the same recording, or null.
 * A track marked `loose` (the owner, 2026-12-12: only the old compilations, whose track lists often lack the
 * length or have it from another pressing) also takes the first answer where artist and title agree and neither is
 * another version or an edit ("Radio Edit", "Album Version"…), when none agrees on the length too.
 */
export function pick(t, songs) {
  const top = (songs || []).slice(0, 6);
  return top.find((s) => same(t, s)) || (t.loose && top.find((s) => same(t, s, true))) || null;
}

/** answers that would be the same recording but carry no artist (search rows sometimes don't): ask about these */
export function unsure(t, songs) {
  return (songs || []).slice(0, 6).filter((s) => !s.artist && alike(t, s, !!t.loose)).slice(0, 2);
}

/** one of a's artists is one of b's ("Odd Nordstoga" ~ "Odd Nordstoga, Sigrid Moldestad") */
export function sameArtist(a, b) {
  const x = names(a), y = names(b);
  return x.some((p) => y.some((q) => p === q || p.includes(q) || q.includes(p)));
}

/** the title names another version (live, remix, acoustic, karaoke…) */
export const isVersion = (title) => versions(title).size > 0;

/**
 * One version of each song, from a list in popularity order (an artist's "All songs"). A live recording is dropped
 * when the same song is there as a studio recording, and the studio one is kept even when the live one is more
 * popular; a live recording that's the only version stays. Remix, acoustic, instrumental… are other songs and stay.
 * The kept song takes the place of the song's first (most popular) appearance.
 */
export function oneEach(songs) {
  // "Live" after the title without brackets: "Tennessee Whiskey Live", "Song Live at Red Rocks" (not "Live Forever",
  // not "I Live My Life")
  const liveTail = /\s+live(\s+(at|from|in|on)\s.*)?$/i;
  const key = (t) => {
    const bare = String(t || "").replace(liveTail, "");
    return `${norm(bare)}|${[...versions(t)].filter((w) => w !== "live").sort().join(",")}`;
  };
  const isLive = (t) => versions(t).has("live") || liveTail.test(String(t || ""));
  const groups = new Map(); // key -> the songs, in order
  for (const s of songs || []) {
    const k = key(s.title);
    if (!groups.has(k)) groups.set(k, []);
    groups.get(k).push(s);
  }
  return [...groups.values()].map((g) => g.find((s) => !isLive(s.title)) || g[0]);
}

/** a key for remembering a lookup */
export const key = (t) => `${norm(t.artist)}|${norm(t.title)}|${Math.round((t.len || 0) / 5)}${t.loose ? "|loose2" : ""}`;
