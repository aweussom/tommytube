// The library's sync (public/library.js). Runs under both `deno test` and `node --test`.
import { test } from "node:test";
import assert from "node:assert/strict";
import * as L from "../public/library.js";

const song = (id, title = id) => ({ id, title });
/** a device: its lists and stamps, the rev it last saw, and store.set as the page does it */
function device() {
  const d = { lists: { likes: [], dislikes: [], saved: [], playlists: [] }, stamps: {}, rev: 0 };
  d.set = (kind, arr, now) => { L.note(d.stamps, kind, d.lists[kind], arr, now); d.lists[kind] = arr; };
  return d;
}
/** one round with the Pi, as app.js and main.js do it */
function sync(d, doc, now = 1e6) {
  L.seed(d.stamps, d.lists);
  const changes = L.outgoing(d.stamps, d.lists);
  L.take(doc, changes, now);
  const entries = JSON.parse(JSON.stringify(L.since(doc, d.rev, changes))); // as it arrives: a copy
  const changed = L.receive(d.lists, d.stamps, entries, changes);
  d.rev = doc.rev || 0;
  return changed;
}
const ids = (l) => l.map((x) => x.id);

test("a like on one device reaches the other, newest first", () => {
  const doc = {}, phone = device(), pc = device();
  phone.set("likes", [song("a")], 100);
  sync(phone, doc);
  pc.set("likes", [song("b")], 200);
  assert.deepEqual(sync(pc, doc), ["likes"]);
  assert.deepEqual(ids(pc.lists.likes), ["b", "a"]);
  sync(phone, doc);
  assert.deepEqual(ids(phone.lists.likes), ["b", "a"]);
});

test("a removal reaches the other device and isn't brought back by it", () => {
  const doc = {}, phone = device(), pc = device();
  phone.set("likes", [song("a"), song("b")], 100);
  sync(phone, doc);
  sync(pc, doc);
  pc.set("likes", [song("b")], 200);
  sync(pc, doc);
  sync(phone, doc);
  assert.deepEqual(ids(phone.lists.likes), ["b"]);
  sync(pc, doc);
  assert.deepEqual(ids(pc.lists.likes), ["b"]);
});

test("the newest change to a playlist wins, whole", () => {
  const doc = {}, phone = device(), pc = device();
  phone.set("playlists", [{ id: "p1", name: "Road", songs: [song("a")] }], 100);
  sync(phone, doc);
  sync(pc, doc);
  pc.set("playlists", [{ id: "p1", name: "Road", songs: [song("a"), song("b")] }], 300);
  phone.set("playlists", [{ id: "p1", name: "Road trip", songs: [song("a")] }], 200);
  sync(phone, doc);
  sync(pc, doc);
  sync(phone, doc);
  assert.deepEqual(phone.lists.playlists, pc.lists.playlists);
  assert.equal(phone.lists.playlists[0].name, "Road");
  assert.deepEqual(ids(phone.lists.playlists[0].songs), ["a", "b"]);
});

test("lists from before sync are merged, in their order, and lose to anything newer", () => {
  const doc = {}, phone = device(), pc = device();
  phone.lists.likes = [song("a"), song("b"), song("c")];
  pc.lists.likes = [song("x")];
  pc.lists.playlists = [{ id: "m5", name: "Old", songs: [] }];
  sync(phone, doc);
  sync(pc, doc);
  sync(phone, doc);
  assert.deepEqual(ids(phone.lists.likes), ["a", "b", "c", "x"]);
  assert.deepEqual(ids(phone.lists.likes), ids(pc.lists.likes));
  assert.deepEqual(ids(phone.lists.playlists), ["m5"]);
});

test("only what changed travels", () => {
  const doc = {}, phone = device();
  phone.set("likes", [song("a")], 100);
  sync(phone, doc);
  assert.deepEqual(L.outgoing(phone.stamps, phone.lists), {});
  assert.deepEqual(L.since(doc, phone.rev), {});
  phone.set("likes", [song("b"), song("a")], 200);
  assert.deepEqual(Object.keys(L.outgoing(phone.stamps, phone.lists).likes), ["b"]);
});

test("a change made while the answer was on its way is still unsent", () => {
  const phone = device();
  phone.set("likes", [song("a")], 100);
  const sent = L.outgoing(phone.stamps, phone.lists);
  const doc = {};
  L.take(doc, sent, 1000);
  phone.set("likes", [], 150);
  assert.deepEqual(L.receive(phone.lists, phone.stamps, L.since(doc, 0, sent), sent), []);
  assert.deepEqual(L.outgoing(phone.stamps, phone.lists), { likes: { a: { t: 150, del: 1 } } });
});

test("the Pi: a clock ahead is held to now, and junk is left out", () => {
  const doc = {};
  assert.equal(L.take(doc, { likes: { a: { t: 9e15, v: song("a") }, b: { t: "x", v: song("b") }, c: { t: 5 } }, other: { z: { t: 1, v: {} } } }, 1000), true);
  assert.deepEqual(doc, { rev: 1, likes: { a: { t: 1000, v: song("a"), r: 1 } }, dislikes: {}, saved: {}, playlists: {} });
  assert.equal(L.take(doc, { likes: { a: { t: 900, del: 1 } } }, 2000), false);
  assert.equal(doc.rev, 1);
});

test("the Pi lost its copy: a device sends everything again", () => {
  const doc = {}, phone = device();
  phone.set("likes", [song("a")], 100);
  sync(phone, doc);
  const fresh = {};
  L.allUnsent(phone.stamps);
  phone.rev = 0;
  sync(phone, fresh);
  assert.deepEqual(Object.keys(fresh.likes), ["a"]);
});

test("a device with a slow clock still removes what it has seen", () => {
  const doc = {}, fast = device(), slow = device();
  fast.set("likes", [song("a")], 5000);
  sync(fast, doc, 9000);
  sync(slow, doc, 9000);
  slow.set("likes", [], 100); // its clock says 100, long before the like
  sync(slow, doc, 9000);
  sync(fast, doc, 9000);
  assert.deepEqual(fast.lists.likes, []);
  assert.deepEqual(slow.lists.likes, []);
});

test("what the Pi turns down comes back: the device takes the Pi's", () => {
  const doc = {}, phone = device(), pc = device();
  phone.set("likes", [song("a")], 100);
  sync(phone, doc);
  sync(pc, doc);
  // both change the same thing unseen by the other; the pc's stamp is the older one
  phone.set("likes", [], 300);
  pc.set("likes", [{ id: "a", title: "A, renamed" }], 200);
  sync(phone, doc);
  assert.deepEqual(sync(pc, doc), ["likes"]);
  assert.deepEqual(pc.lists.likes, []);
  assert.deepEqual(L.outgoing(pc.stamps, pc.lists), {});
});

test("a clock ahead: the device takes the stamp the Pi gave, so later changes from others win", () => {
  const doc = {}, ahead = device(), pc = device();
  ahead.set("playlists", [{ id: "p", name: "One", songs: [] }], 9e15);
  sync(ahead, doc, 1000);
  assert.equal(ahead.stamps.playlists.p.t, 1000);
  sync(pc, doc, 1000);
  pc.set("playlists", [{ id: "p", name: "Two", songs: [] }], 1500);
  sync(pc, doc, 2000);
  sync(ahead, doc, 2000);
  assert.equal(ahead.lists.playlists[0].name, "Two");
});
