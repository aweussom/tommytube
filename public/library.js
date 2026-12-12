// The library's sync between a person's devices: likes, dislikes, saved lists, own playlists. Pure; used by the
// page (app.js `sync`) and the server (main.js /api/library), tested in test/library_test.js.
//
// The Pi keeps one document per signed-in person: { rev, likes: { id: entry }, dislikes, saved, playlists }.
// An entry is { t, v } (the thing, changed at t on the device's clock) or { t, del: 1 } (removed at t: kept, so
// the removal reaches the other devices too). The newest entry wins, whole: a playlist is one entry.
// The server marks each entry it takes with r, the document's rev at that change. A device sends what it changed
// and the rev it last saw, and gets back every entry with a higher r.
//
// A device keeps its lists as before (arrays in localStorage) and beside them `stamps`:
// { kind: { id: { t, del?, d? } } }, d = not yet sent.
export const KINDS = ["likes", "dislikes", "saved", "playlists"];

/** does entry b replace entry a? (newer; at the same instant a removal wins, so both sides agree) */
export const wins = (b, a) => !a || b.t > a.t || (b.t === a.t && !!b.del && !a.del);

// ---------------------------------------------------------------- the server's side
/** take a device's changes into the person's document; true if any was newer than what the Pi had */
export function take(doc, changes, now = Date.now()) {
  let changed = false;
  for (const kind of KINDS) {
    const mine = (doc[kind] ||= {});
    for (const [id, e] of Object.entries(changes?.[kind] || {})) {
      if (!id || id.length > 100 || !e || !Number.isFinite(e.t) || (!e.del && (e.v === null || typeof e.v !== "object"))) continue;
      const entry = { t: Math.min(e.t, now), ...(e.del ? { del: 1 } : { v: e.v }) }; // a clock ahead doesn't win forever
      if (!wins(entry, mine[id])) continue;
      if (!changed) { changed = true; doc.rev = (doc.rev || 0) + 1; }
      mine[id] = { ...entry, r: doc.rev };
    }
  }
  return changed;
}

/** the entries a device that last saw rev `have` is missing */
export function since(doc, have = 0) {
  const out = {};
  for (const kind of KINDS) {
    for (const [id, e] of Object.entries(doc[kind] || {})) if (e.r > have) (out[kind] ||= {})[id] = e;
  }
  return out;
}

// ---------------------------------------------------------------- a device's side
/** a list was written: stamp what was added, changed or removed (before/after: arrays of things with an id) */
export function note(stamps, kind, before, after, now = Date.now()) {
  const st = (stamps[kind] ||= {});
  const was = new Map((before || []).map((x) => [x.id, JSON.stringify(x)]));
  let changed = false;
  for (const x of after || []) {
    if (was.get(x.id) !== JSON.stringify(x)) { st[x.id] = { t: now, d: 1 }; changed = true; }
    was.delete(x.id);
  }
  for (const id of was.keys()) { st[id] = { t: now, del: 1, d: 1 }; changed = true; }
  return changed;
}

/** things from before there was sync get an old stamp (anything newer wins over them), keeping their order */
export function seed(stamps, lists) {
  for (const kind of KINDS) {
    const st = (stamps[kind] ||= {}), l = lists[kind] || [];
    l.forEach((x, i) => { if (!st[x.id]) st[x.id] = { t: l.length - i, d: 1 }; });
  }
}

/** what this device hasn't sent yet: { kind: { id: entry } } */
export function outgoing(stamps, lists) {
  const out = {};
  for (const kind of KINDS) {
    const byId = new Map((lists[kind] || []).map((x) => [x.id, x]));
    for (const [id, s] of Object.entries(stamps[kind] || {})) {
      if (!s.d) continue;
      if (s.del) (out[kind] ||= {})[id] = { t: s.t, del: 1 };
      else if (byId.has(id)) (out[kind] ||= {})[id] = { t: s.t, v: byId.get(id) };
    }
  }
  return out;
}

/** the Pi has `sent`: those are no longer unsent, unless changed again meanwhile */
export function sentOk(stamps, sent) {
  for (const kind of KINDS) {
    for (const [id, e] of Object.entries(sent?.[kind] || {})) {
      const s = stamps[kind]?.[id];
      if (s && s.t === e.t && !!s.del === !!e.del) delete s.d;
    }
  }
}

/** entries from the Pi into this device's lists and stamps; returns the kinds that changed */
export function receive(lists, stamps, entries) {
  const changed = [];
  for (const kind of KINDS) {
    const st = (stamps[kind] ||= {});
    let l = lists[kind] || [], hit = false;
    for (const [id, e] of Object.entries(entries?.[kind] || {})) {
      if (!wins(e, st[id])) continue;
      st[id] = { t: e.t, ...(e.del ? { del: 1 } : {}) };
      l = l.filter((x) => x.id !== id);
      if (!e.del) l.push(e.v);
      hit = true;
    }
    if (!hit) continue;
    // as the device itself orders them: newest first (a playlist by when it was made, which is its id)
    // the same order on every device, so equal stamps are settled by id
    const t = (x) => st[x.id]?.t || 0, byId = (a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0);
    l.sort(kind === "playlists" ? (a, b) => byId(b, a) : (a, b) => t(b) - t(a) || byId(a, b));
    lists[kind] = l;
    changed.push(kind);
  }
  return changed;
}

/** everything unsent again (the Pi lost its copy) */
export function allUnsent(stamps) {
  for (const kind of KINDS) for (const s of Object.values(stamps[kind] || {})) s.d = 1;
}
