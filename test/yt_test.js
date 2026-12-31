import { test } from "node:test";
import assert from "node:assert/strict";
import { byteRange, pickAudio } from "../yt.js";

test("byteRange", () => {
  assert.equal(byteRange(null, 1000), null);
  assert.equal(byteRange("bytes=", 1000), null);
  assert.equal(byteRange("items=0-1", 1000), null);
  assert.deepEqual(byteRange("bytes=0-", 1000), { start: 0, end: 999 });
  assert.deepEqual(byteRange("bytes=100-199", 1000), { start: 100, end: 199 });
  assert.deepEqual(byteRange("bytes=900-5000", 1000), { start: 900, end: 999 });
  assert.deepEqual(byteRange("bytes=-100", 1000), { start: 900, end: 999 });
  assert.deepEqual(byteRange("bytes=-5000", 1000), { start: 0, end: 999 });
  assert.equal(byteRange("bytes=1000-", 1000), false);
  assert.equal(byteRange("bytes=500-400", 1000), false);
});

test("pickAudio: Opus first, AAC on request, no dubs, no DRC", () => {
  const f = (itag, extra = {}) => ({ itag, url: "u" + itag, mimeType: itag === 140 ? "audio/mp4" : "audio/webm", contentLength: "100", ...extra });
  const formats = [{ itag: 137, url: "v", mimeType: "video/mp4", contentLength: "9" }, f(140), f(251, { isDrc: true }), f(251), f(250)];
  assert.equal(pickAudio(formats).itag, 251);
  assert.equal(pickAudio(formats).isDrc, undefined);
  assert.equal(pickAudio(formats, "aac").itag, 140);
  const dubbed = [f(251, { audioTrack: { audioIsDefault: false } }), f(140, { audioTrack: { audioIsDefault: true } })];
  assert.equal(pickAudio(dubbed).itag, 140);
  assert.equal(pickAudio([]), null);
});

// An identity (visitorData) YouTube gives player answers but no audio (2026-12-31). YouTube is played by a fake
// fetch: every new identity is V1, V2 …; `bad` says which song an identity is refused.
let instance = 0;
async function fakeYouTube(bad, fn) {
  const real = globalThis.fetch;
  const seen = { visitors: 0, players: 0, files: [] };
  globalThis.fetch = (url, { headers, body } = {}) => {
    if (url.includes("/visitor_id")) return Promise.resolve(Response.json({ responseContext: { visitorData: `V${++seen.visitors}` } }));
    if (url.includes("/player")) {
      seen.players++;
      const vid = JSON.parse(body).videoId, v = headers["X-Goog-Visitor-Id"];
      return Promise.resolve(Response.json({ playabilityStatus: { status: "OK" }, streamingData: { adaptiveFormats: [
        { itag: 251, url: `https://x.googlevideo.com/${v}/${vid}?expire=4102444800`, mimeType: "audio/webm", contentLength: "1000" }] } }));
    }
    const [, v, vid] = new URL(url).pathname.split("/");
    seen.files.push(`${v}/${vid} ${headers.Range}`);
    return Promise.resolve(new Response("x", { status: bad(v, vid) ? 403 : 206 }));
  };
  try {
    const yt = await import(`../yt.js?fake=${++instance}`); // its own identity and cache
    yt.config.log = () => {};
    await fn(yt, seen);
  } finally { globalThis.fetch = real; }
}

test("open: an identity refused the audio twice is replaced, and the next song uses the new one", () =>
  fakeYouTube((v) => v === "V1", async (yt, seen) => {
    const got = await yt.open("a", { range: "bytes=100-" });
    assert.equal(got.s.visitor, "V2");
    assert.deepEqual([got.start, got.end], [100, 999]);
    assert.deepEqual(seen.files, ["V1/a bytes=100-999", "V1/a bytes=100-999", "V2/a bytes=100-999"]);
    await yt.open("b");
    assert.equal(seen.files.at(-1), "V2/b bytes=0-999");
    assert.equal(seen.visitors, 2);
  }));

test("open: at most two new identities, then the refusal is passed on", () =>
  fakeYouTube(() => true, async (yt, seen) => {
    await assert.rejects(yt.open("a"), (e) => e.status === 502);
    await assert.rejects(yt.open("b"), (e) => e.status === 502);
    assert.equal(seen.visitors, 3);
  }));

test("open: one refused song doesn't cost an identity that delivers; two in a row do", () =>
  fakeYouTube((v, vid) => vid === "broken" || (v === "V1" && vid.startsWith("late")), async (yt, seen) => {
    await yt.open("a");
    await assert.rejects(yt.open("broken"));
    await assert.rejects(yt.open("broken"));
    await yt.open("b");
    assert.equal(seen.visitors, 1);
    await assert.rejects(yt.open("late1"));
    assert.equal((await yt.open("late2")).s.visitor, "V2");
  }));

test("open: several songs refused at once get one new identity between them", () =>
  fakeYouTube((v) => v === "V1", async (yt, seen) => {
    const got = await Promise.all(["a", "b", "c"].map((id) => yt.open(id)));
    assert.deepEqual(got.map((g) => g.s.visitor), ["V2", "V2", "V2"]);
    assert.equal(seen.visitors, 2);
  }));

test("open: a range the file doesn't have asks googlevideo for nothing", () =>
  fakeYouTube(() => false, async (yt, seen) => {
    assert.equal((await yt.open("a", { range: "bytes=1000-" })).up, null);
    assert.equal(seen.files.length, 0);
  }));
