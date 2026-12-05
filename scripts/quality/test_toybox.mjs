#!/usr/bin/env node
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import vm from "node:vm";

const DIR = path.resolve("app/src/main/assets/toybox");
const read = (f) => fs.readFileSync(path.join(DIR, f), "utf8");

function makeDom() {
  const listeners = new Map();
  const makeEl = (id = "") => ({
    id,
    style: { setProperty() {}, visibility: "" },
    classList: {
      set: new Set(),
      add(...c) { c.forEach((x) => this.set.add(x)); },
      remove(...c) { c.forEach((x) => this.set.delete(x)); },
      contains(c) { return this.set.has(c); },
    },
    dataset: {},
    hidden: true,
    textContent: "",
    innerHTML: "",
    offsetWidth: 100,
    offsetHeight: 20,
    setAttribute() {},
    focus() {},
    setPointerCapture() {},
    closest(sel) { return sel === "button" && this.isButton ? this : null; },
    addEventListener(ev, fn) {
      if (!listeners.has(ev)) listeners.set(ev, []);
      listeners.get(ev).push(fn);
    },
    dispatch(ev, e) {
      for (const fn of listeners.get(ev) || []) fn(e);
    },
  });

  const stage = makeEl("stage");
  const elems = new Map([["#stage", stage]]);
  const getEl = (sel) => {
    if (!elems.has(sel)) elems.set(sel, makeEl(sel));
    return elems.get(sel);
  };
  const body = makeEl("body");
  let rafQueue = [];
  const raf = (fn) => { rafQueue.push(fn); return rafQueue.length; };
  const flushRaf = () => {
    const q = rafQueue;
    rafQueue = [];
    q.forEach((fn) => fn(now));
  };

  let now = 1000;
  const told = [];
  const ctx = {
    W: 393,
    H: 873,
    asp: 393 / 873,
    RM: false,
    on: false,
    ac: { currentTime: 0 },
    PENT: Array(15).fill(60),
    FACTS: { sound: false },
    S: [],
    K: {},
    cur: 0,
    auto: true,
    el: 0,
    held: false,
    age: 5,
    solved: false,
    vel: 0,
    mine: false,
    quiet: 0,
    pp: ["#000", "#111", "", "#fff"],
    lamp: { p: [-0.25, 0.36, 0.95], t: [0, 0], show: 0, grab: false, moved: false, seen: false },
    LT: [{ p: [0, 0, 0], g: null, w: [0, 0, 0] }],
    WB: [{ p: [0, 0], r: 0.25, v: [0, 0], h: [0, 0] }],
    VR: new Float32Array(33).fill(1),
    SM: Array(365).fill(0.5),
    st: {
      kind: "mark",
      ptr: [0, 0],
      pv: [0, 0],
      hov: 0,
      dayT: 1,
      act: 10,
      off: [0, 0],
      pull: 0,
      pullT: 0,
      rot: 0,
      spin: 0,
      yaw: 0,
      pit: 0,
      vy: 0,
      prog: 0.5,
      sun: 12,
    },
    SPIN: { disc: 1, wheel: 1 },
    TURN: { gift: 1, align: 1, seal: 1 },
    HOLDY: {},
    ACT: {},
    KITS: {},
    WAYS: {},
    CAT: {},
    PULLS: (id) => id === "gift" || id === "cracker",
    is: (id) => ctx.cur >= 0 && ctx.S[ctx.cur]?.id === id,
    clamp: (v, a, b) => Math.max(a, Math.min(b, v)),
    TAU: Math.PI * 2,
    ks: () => 1,
    hitL: () => ctx.LT[0], // Always simulates tapping over a 3D letter!
    tell: (what, more) => told.push([what, more]),
    tone: () => {},
    pluck: () => {},
    snap: () => {},
    paint: () => {},
    sound: () => {},
    share: () => {},
    morph: () => {},
    solve: () => { ctx.solved = true; },
    rev: () => null,
    actCalls: 0,
    act: () => { ctx.actCalls++; },
    goCalls: [],
    nextCalls: [],
    go: (i, p) => { ctx.goCalls.push([i, p]); ctx.cur = i; },
    next: (p) => { ctx.nextCalls.push(p); if (ctx.cur < ctx.S.length - 1) ctx.cur++; },
    $: getEl,
    document: {
      body,
      fonts: { ready: Promise.resolve() },
      images: [],
      querySelector: getEl,
      querySelectorAll: () => [],
    },
    performance: { now: () => now },
    requestAnimationFrame: raf,
    setTimeout,
    clearTimeout,
    addEventListener: () => {},
    Math,
    Object,
    Array,
    Promise,
    String,
    Number,
    Set,
    Map,
  };
  ctx.window = ctx;
  ctx.globalThis = ctx;
  vm.createContext(ctx);
  return { ctx, stage, told, setNow: (v) => { now = v; }, getNow: () => now, flushRaf, makeEl };
}

// 1) Extract ALL 212 scenes from cat.js + kit.js + quirks.js
function allScenes() {
  const ctx = {
    CAT: {},
    KITS: {},
    ACT: {},
    TURN: {},
    HOLDY: {},
    NEEDS: {},
    TAU: Math.PI * 2,
    Math,
    Object,
    Array,
    String,
    Number,
    RegExp,
    Set,
    Map,
    Float32Array,
    clamp: (v, a, b) => Math.max(a, Math.min(b, v)),
    hsh: () => 0.5,
  };
  vm.createContext(ctx);
  vm.runInContext(read("shapes.js"), ctx);
  vm.runInContext(read("cat.js"), ctx);
  vm.runInContext(read("copy.js"), ctx);
  vm.runInContext(read("kit.js"), ctx);
  vm.runInContext(read("quirks.js"), ctx);
  vm.runInContext(read("objects.js"), ctx);
  vm.runInContext(read("looks.js"), ctx);
  const out = vm.runInContext("({ CAT, KITS, ACT, TURN, HOLDY })", ctx);
  Object.keys(out.KITS).forEach((k) => {
    if (out.CAT[k] && out.CAT[k].s !== "gift") out.ACT[k] = 1;
    out.TURN[k] = 1;
    out.HOLDY[k] = 0.35;
  });
  return { ids: Object.keys(out.CAT), CAT: out.CAT, ACT: out.ACT, TURN: out.TURN, KITS: out.KITS };
}

const catalog = allScenes();
assert.ok(catalog.ids.length >= 200, `Expected ~212 scenes, found ${catalog.ids.length}`);

// 2) Test item 1.3: tap-to-advance/back on ALL scenes
{
  const { ctx, stage, setNow, makeEl } = makeDom();
  ctx.CAT = catalog.CAT;
  ctx.ACT = catalog.ACT;
  ctx.TURN = catalog.TURN;
  ctx.KITS = catalog.KITS;
  vm.runInContext(read("hand.js"), ctx);

  function tap(x, y, ms = 80, dx = 0, dy = 0, target = stage) {
    setNow(1000);
    stage.dispatch("pointerdown", { clientX: x, clientY: y, pointerId: 1, pointerType: "touch", target });
    if (dx !== 0 || dy !== 0) {
      setNow(1000 + Math.floor(ms / 2));
      stage.dispatch("pointermove", { clientX: x + dx, clientY: y + dy, pointerId: 1, pointerType: "touch", target });
    }
    setNow(1000 + ms);
    stage.dispatch("pointerup", { clientX: x + dx, clientY: y + dy, pointerId: 1, pointerType: "touch", target });
  }

  for (const id of catalog.ids) {
    const kind = catalog.CAT[id].k || id;
    ctx.S = [{ id: "open", kind: "mark" }, { id, kind }, { id: "end", kind: "card" }];
    // Right two-thirds (center and right) MUST advance on every scene, even over letters/balls/toys
    for (const xFrac of [0.5, 0.78]) {
      ctx.cur = 1;
      ctx.st.kind = kind;
      ctx.solved = false;
      ctx.nextCalls = [];
      ctx.goCalls = [];
      tap(ctx.W * xFrac, ctx.H * 0.5, 90, 4, 3); // < 250ms, 5px < 10px
      assert.equal(ctx.nextCalls.length, 1, `Scene '${id}' (kind '${kind}') failed to advance on short tap at x=${xFrac}`);
    }
    // Left third MUST go back on every scene
    ctx.cur = 1;
    ctx.st.kind = kind;
    ctx.solved = false;
    ctx.nextCalls = [];
    ctx.goCalls = [];
    tap(ctx.W * 0.28, ctx.H * 0.5, 90, 2, 2); // 0.28 < 1/3
    assert.equal(ctx.goCalls.length, 1, `Scene '${id}' failed to go back on left-third short tap`);
    assert.equal(ctx.goCalls[0][0], 0, `Scene '${id}' went to wrong index on back tap`);

    // Drag (>= 10px) MUST NOT advance
    ctx.cur = 1;
    ctx.st.kind = kind;
    ctx.nextCalls = [];
    ctx.goCalls = [];
    tap(ctx.W * 0.6, ctx.H * 0.5, 120, 15, 0);
    assert.equal(ctx.nextCalls.length, 0, `Scene '${id}' advanced on a 15px drag`);
    assert.equal(ctx.goCalls.length, 0, `Scene '${id}' went back on a 15px drag`);

    // Hold (>= 250ms) MUST NOT advance
    ctx.cur = 1;
    ctx.st.kind = kind;
    ctx.nextCalls = [];
    ctx.goCalls = [];
    tap(ctx.W * 0.6, ctx.H * 0.5, 300, 0, 0);
    assert.equal(ctx.nextCalls.length, 0, `Scene '${id}' advanced on a 300ms hold`);
  }

  // Opening card (cur === 0) MUST advance on right-two-thirds short tap
  ctx.S = [{ id: "mark", kind: "mark" }, { id: "mins", kind: "mins" }];
  ctx.cur = 0;
  ctx.st.kind = "mark";
  ctx.nextCalls = [];
  ctx.goCalls = [];
  tap(ctx.W * 0.6, ctx.H * 0.5, 80);
  assert.ok(ctx.goCalls.some(([i]) => i === 1) || ctx.nextCalls.length === 1, "Opening card (cur=0) must advance on short tap");

  // Button tap MUST NOT trigger stage tap-to-advance
  const btn = makeEl("btn");
  btn.isButton = true;
  ctx.cur = 1;
  ctx.S = [{ id: "mark", kind: "mark" }, { id: "mins", kind: "mins" }, { id: "end", kind: "card" }];
  ctx.nextCalls = [];
  tap(ctx.W * 0.7, ctx.H * 0.5, 60, 0, 0, btn);
  assert.equal(ctx.nextCalls.length, 0, "Button click must not trigger stage advance");
}

// 3) Test item 1.5: Share waits for document.fonts.ready, every img.decode(), and 2 rAFs, with a 3s cap
async function testShare() {
  const uiSrc = read("ui.js");
  // Extract shareReady / share / shotDone in a fresh context
  let fontRes, imgRes;
  const fontsReady = new Promise((r) => { fontRes = r; });
  const imgDecode = new Promise((r) => { imgRes = r; });
  const { ctx, told, flushRaf } = makeDom();
  ctx.document.fonts = { ready: fontsReady };
  ctx.document.images = [{ complete: true, naturalWidth: 100, decode: () => imgDecode }];
  const helperStart = uiSrc.indexOf("let sharing_");
  assert.ok(helperStart >= 0, "ui.js must define sharing_ / shareReady() for asset-gated sharing");
  const slice = uiSrc.slice(helperStart, uiSrc.indexOf("const FONTS="));
  vm.runInContext(slice, ctx);

  ctx.share();
  await Promise.resolve();
  flushRaf();
  flushRaf();
  assert.equal(told.length, 0, "share() must not fire before fonts and images resolve");

  fontRes();
  await Promise.resolve();
  flushRaf();
  assert.equal(told.length, 0, "share() must still wait for image decode()");

  imgRes();
  await new Promise((r) => setTimeout(r, 10));
  assert.equal(told.length, 0, "share() must wait for two animation frames after assets resolve");
  flushRaf();
  assert.equal(told.length, 0, "share() must wait for the second animation frame");
  flushRaf();
  await new Promise((r) => setTimeout(r, 0));
  assert.deepEqual(told, [["share", undefined]], "share() must fire after assets + 2 rAFs");
  ctx.shotDone();

  // Verify timeout cap works when an asset hangs
  ctx.document.fonts = { ready: new Promise(() => {}) };
  ctx.document.images = [];
  told.length = 0;
  const p = ctx.shareReady(ctx.document, ctx.requestAnimationFrame, 40);
  await new Promise((r) => setTimeout(r, 60));
  flushRaf();
  flushRaf();
  await p;
}

await testShare();

// 4) Test item 1.4: Hold > 200ms on empty space pauses story timers & sound; release resumes; never counts as tap;
// toys that use holds keep them.
async function testHoldPause() {
  const { ctx, stage, told, setNow } = makeDom();
  ctx.CAT = catalog.CAT;
  ctx.ACT = catalog.ACT;
  ctx.TURN = catalog.TURN;
  ctx.KITS = catalog.KITS;
  ctx.hitL = () => null; // Empty space (not hitting a 3D letter)
  ctx.on = true;
  let suspended = 0, resumed = 0;
  ctx.ac = {
    currentTime: 1,
    state: "running",
    suspend() { this.state = "suspended"; suspended++; },
    resume() { this.state = "running"; resumed++; },
  };
  ctx.storyPaused = false;
  ctx.pauseSound = (p) => {
    if (ctx.ac && ctx.on) p ? ctx.ac.suspend() : ctx.ac.resume();
  };
  ctx.setStoryPaused = (p) => {
    if (ctx.storyPaused === p) return;
    ctx.storyPaused = p;
    ctx.pauseSound(p);
    ctx.tell("pause", p ? "1" : "0");
  };
  vm.runInContext(read("hand.js"), ctx);

  // Also verify loop.js respects storyPaused in adv(), sound.js defines pauseSound() & setExternalSound(), and story.js emits scene category
  const loopSrc = read("loop.js");
  const soundSrc = read("sound.js");
  const storySrc = read("story.js");
  assert.ok(loopSrc.includes("storyPaused"), "loop.js must check storyPaused in adv()");
  assert.ok(soundSrc.includes("function pauseSound"), "sound.js must define pauseSound()");
  assert.ok(soundSrc.includes("function setExternalSound"), "sound.js must define setExternalSound()");
  assert.ok(storySrc.includes('tell("scene"'), "story.js must notify native of scene category changes");

  ctx.S = [{ id: "open", kind: "mark" }, { id: "card", kind: "card" }, { id: "end", kind: "card" }];
  ctx.cur = 1;
  ctx.st.kind = "card";
  ctx.nextCalls = [];
  ctx.goCalls = [];

  // Press on empty space and hold > 200ms without moving
  setNow(1000);
  stage.dispatch("pointerdown", { clientX: ctx.W * 0.7, clientY: ctx.H * 0.5, pointerId: 1, pointerType: "touch", target: stage });
  assert.equal(ctx.storyPaused, false, "Must not pause immediately on pointerdown");

  await new Promise((r) => setTimeout(r, 230));
  assert.equal(ctx.storyPaused, true, "Holding > 200ms on empty space must pause story timers");
  assert.equal(suspended, 1, "Holding > 200ms must suspend sound");
  assert.deepEqual(told[told.length - 1], ["pause", "1"]);

  // Release after hold: resumes timers & sound, and NEVER advances/goes back
  setNow(1240);
  stage.dispatch("pointerup", { clientX: ctx.W * 0.7, clientY: ctx.H * 0.5, pointerId: 1, pointerType: "touch", target: stage });
  assert.equal(ctx.storyPaused, false, "Release must resume story timers");
  assert.equal(resumed, 1, "Release must resume sound");
  assert.equal(ctx.nextCalls.length, 0, "Hold-pause must NEVER count as a tap to advance");
  assert.equal(ctx.goCalls.length, 0, "Hold-pause must NEVER count as a tap to go back");

  // Hold on a toy that uses holds ('mins' or 'eyes') MUST NOT pause the story
  for (const toy of [{ id: "mins", kind: "mins" }, { id: "eyes", kind: "eyes" }]) {
    ctx.S = [{ id: "open", kind: "mark" }, toy, { id: "end", kind: "card" }];
    ctx.cur = 1;
    ctx.st.kind = toy.kind;
    setNow(2000);
    stage.dispatch("pointerdown", { clientX: ctx.W * 0.5, clientY: ctx.H * 0.5, pointerId: 2, pointerType: "touch", target: stage });
    await new Promise((r) => setTimeout(r, 230));
    assert.equal(ctx.storyPaused, false, `Toy '${toy.id}' uses holds and must not trigger story hold-pause`);
    setNow(2240);
    stage.dispatch("pointerup", { clientX: ctx.W * 0.5, clientY: ctx.H * 0.5, pointerId: 2, pointerType: "touch", target: stage });
  }

  // Moving >= 10px before 200ms cancels the hold-pause timer
  ctx.S = [{ id: "open", kind: "mark" }, { id: "card", kind: "card" }, { id: "end", kind: "card" }];
  ctx.cur = 1;
  ctx.st.kind = "card";
  setNow(3000);
  stage.dispatch("pointerdown", { clientX: ctx.W * 0.5, clientY: ctx.H * 0.5, pointerId: 3, pointerType: "touch", target: stage });
  stage.dispatch("pointermove", { clientX: ctx.W * 0.5 + 20, clientY: ctx.H * 0.5, pointerId: 3, pointerType: "touch", target: stage });
  await new Promise((r) => setTimeout(r, 230));
  assert.equal(ctx.storyPaused, false, "Dragging >= 10px must cancel hold-pause");
  setNow(3240);
  stage.dispatch("pointerup", { clientX: ctx.W * 0.5 + 20, clientY: ctx.H * 0.5, pointerId: 3, pointerType: "touch", target: stage });
}

await testHoldPause();
console.log(`PASS: Toybox tap-to-advance verified across all ${catalog.ids.length} scenes + share asset gate + hold-to-pause`);
