// The year lists (compilations.js years): the chart's songs first, then the year's discs, no song twice.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { years } from "../compilations.js";

const ones = [
  { artist: "Babylon Zoo", title: "Spaceman", from: "1996-04", to: "1996-10", weeks: 7 },
  { artist: "No Doubt", title: "Don't Speak", from: "1996-52", to: "1997-06", weeks: 8 },
];
const discs = [
  { id: "cd.a", shelf: "Absolute Music", sub: "1996", tracks: [{ title: "Spaceman", artist: "Babylon Zoo", len: 240 }, { title: "Wannabe", artist: "Spice Girls", len: 173 }] },
  { id: "cd.k", shelf: "Absolute Kidz", sub: "1996", tracks: [{ title: "Barnesang", artist: "Noen", len: 100 }] },
  { id: "cd.c", shelf: "Mr Music Country", sub: "1996", tracks: [{ title: "Achy", artist: "Billy", len: 100 }] },
  { id: "cd.b", shelf: "Mr Music 1988–1990", sub: "1988", tracks: [{ title: "Faith", artist: "George Michael", len: 190 }] },
];

test("a year: the chart's songs, then the discs', each once, with the disc's length", () => {
  const y = years(ones, discs), of = (n) => y.find((l) => l.id === `cd.year-${n}`);
  assert.deepEqual(of(1996).tracks, [
    { title: "Spaceman", artist: "Babylon Zoo", len: 240 },
    { title: "Don't Speak", artist: "No Doubt", len: 0 },
    { title: "Wannabe", artist: "Spice Girls", len: 173 },
  ]);
  assert.deepEqual(of(1997).tracks.map((t) => t.title), ["Don't Speak"]); // on top into the next year
  assert.equal(of(1996).shelf, "1990s");
  assert.deepEqual(y.map((l) => l.sub), ["1996", "1997", "1988"]); // newest decade first, its years in order
});

test("the seed's years", () => {
  const seed = (n) => JSON.parse(readFileSync(new URL(`../seed/${n}`, import.meta.url), "utf8"));
  const y = years(seed("number-ones.json"), seed("compilations.json"));
  assert.ok(y.length >= 60);
  for (const l of y) {
    assert.match(l.id, /^cd\.[\w-]{8,64}$/);
    assert.ok(l.tracks.length && l.tracks.every((t) => t.title && t.artist), l.id);
  }
});
