"""Build the owner's marking sheet for Automix plan 2.8 from extract_songs.py's songs.json and the evaluation's
structure.json.

Usage: python scripts/automix/mark_sheet.py <songs folder> <music folder> [structure file]

With a structure file other than structure.json (a run at another gate), the sheet is sheet-<its name>.html and keeps
its own marks, saved as marks-<its name>.json.

Writes <songs folder>/sheet.html, a page that plays the songs from the music folder on this PC (nothing is uploaded).
For each song it lists 2.8's guesses (section changes, the outro start and the first entry worth mixing into); the owner
confirms, moves or rejects each, adds the changes it missed, and picks how the song ends. "Save marks" downloads
marks.json; score it with score_structure.py.
"""
import json
import os
import pathlib
import sys

PAGE = r"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Automix 2.8 marks</title>
<style>
:root { --bg:#fbfaf8; --fg:#1d1b19; --muted:#6c665f; --line:#e3ded7; --card:#fff; --accent:#c2185b; --ok:#2e7d32; --bad:#c62828; --move:#ef6c00; }
@media (prefers-color-scheme: dark) { :root { --bg:#161514; --fg:#ece8e3; --muted:#a39d95; --line:#33302c; --card:#1f1d1b; --accent:#f06292; --ok:#81c784; --bad:#ef9a9a; --move:#ffb74d; } }
* { box-sizing:border-box } body { margin:0; background:var(--bg); color:var(--fg); font:15px/1.45 system-ui, sans-serif }
main { max-width:980px; margin:0 auto; padding:24px 16px 80px }
h1 { font-size:22px; margin:0 0 6px } .muted { color:var(--muted) }
.help { background:var(--card); border:1px solid var(--line); border-radius:10px; padding:12px 16px; margin:14px 0 18px }
.help li { margin:3px 0 }
.bar { position:sticky; top:0; z-index:5; background:var(--bg); border-bottom:1px solid var(--line); padding:8px 0; display:flex; gap:10px; align-items:center; flex-wrap:wrap }
button, select { font:inherit; color:inherit; background:var(--card); border:1px solid var(--line); border-radius:7px; padding:4px 10px; cursor:pointer }
button:hover { border-color:var(--muted) } button.primary { background:var(--accent); border-color:var(--accent); color:#fff }
.song { background:var(--card); border:1px solid var(--line); border-radius:12px; padding:14px 16px; margin:14px 0 }
.song.done { border-color:var(--ok) } .song h2 { font-size:16px; margin:0 0 2px; word-break:break-word }
audio { width:100%; margin:8px 0 4px }
canvas { width:100%; height:56px; display:block; cursor:pointer; border-radius:6px; background:var(--bg) }
table { width:100%; border-collapse:collapse; margin-top:8px } td { padding:5px 6px; border-top:1px solid var(--line); vertical-align:middle }
td.t { font-variant-numeric:tabular-nums; white-space:nowrap; width:92px } td.k { width:110px; color:var(--muted) }
.choice button { margin:2px 2px } .choice button.on.ok { background:var(--ok); border-color:var(--ok); color:#fff }
.choice button.on.bad { background:var(--bad); border-color:var(--bad); color:#fff } .choice button.on.move { background:var(--move); border-color:var(--move); color:#fff }
.row-actions { display:flex; gap:8px; flex-wrap:wrap; margin-top:10px; align-items:center }
.kbd { font:12px ui-monospace, monospace; border:1px solid var(--line); border-radius:4px; padding:0 4px }
</style></head><body><main>
<h1>Automix 2.8: song structure marks</h1>
<div class="muted">__COUNT__ songs, played from your music folder on this PC. Nothing leaves the PC.</div>
<div class="help"><ul>
<li><b>Changes</b> are where a section starts (verse, chorus, bridge, breakdown, solo). For each guess press <b>▶</b> (plays from 4 s before) and choose <b>Right</b>, <b>Wrong</b> (no change near here), or <b>Move here</b> (sets it to where the song is playing now).</li>
<li>Missed one? While the song plays, press <b>Add change here</b> or the <span class="kbd">A</span> key.</li>
<li><b>Outro</b>: where the song starts winding down for good. <b>Entry</b>: the first moment worth mixing into (after an intro you would skip). Set them the same way, or "None" if the song has none.</li>
<li>Pick how the song <b>ends</b>, then <b>Done</b>. Click the loudness strip to jump. Your marks are kept in this browser; press <b>Save marks</b> at the end and tell Claude.</li>
<li>About two minutes a song: you don't need to hear every song through, just around each mark and anything you doubt.</li>
</ul></div>
<div class="bar"><b id="progress"></b><button class="primary" id="save">Save marks</button><span class="muted" id="saved"></span></div>
<div id="songs"></div>
</main>
<script>
const SONGS = __DATA__;
const KEY = "automix-28-marks__SUFFIX__";
let marks = {};
try { marks = JSON.parse(localStorage.getItem(KEY) || "{}"); } catch (e) {}
let active = null;
const fmt = ms => { if (ms == null) return "–"; const s = ms / 1000; return Math.floor(s / 60) + ":" + (s % 60).toFixed(1).padStart(4, "0"); };
function store() { try { localStorage.setItem(KEY, JSON.stringify(marks)); } catch (e) {} progress(); }
function progress() { const done = SONGS.filter(s => marks[s.n] && marks[s.n].done).length; document.getElementById("progress").textContent = done + " of " + SONGS.length + " done"; }
function songMarks(s) {
  if (!marks[s.n]) marks[s.n] = { guesses: {}, added: [], outro: null, entry: null, ending: "", done: false };
  return marks[s.n];
}
function render(s) {
  const m = songMarks(s);
  const el = document.getElementById("song" + s.n);
  el.className = "song" + (m.done ? " done" : "");
  const audio = el.querySelector("audio");
  const rows = el.querySelector("tbody"); rows.innerHTML = "";
  const line = (t, kind, choiceHtml, play) => {
    const tr = document.createElement("tr");
    tr.innerHTML = `<td class="t">${fmt(t)}</td><td class="k">${kind}</td><td class="choice"></td>`;
    if (play != null) { const b = document.createElement("button"); b.textContent = "▶"; b.title = "Play from 4 s before";
      b.onclick = () => { audio.currentTime = Math.max(0, play / 1000 - 4); audio.play(); }; tr.querySelector(".choice").append(b); }
    tr.querySelector(".choice").append(...choiceHtml); rows.append(tr);
  };
  const btn = (label, cls, on, fn) => { const b = document.createElement("button"); b.textContent = label; b.className = cls + (on ? " on" : ""); b.onclick = () => { fn(); store(); render(s); }; return b; };
  for (const c of s.cues) {
    const g = m.guesses[c.atMs] || {};
    const shown = g.verdict === "move" ? g.atMs : c.atMs;
    line(shown, "change" + (g.verdict === "move" ? " (moved)" : ""), [
      btn("Right", "ok", g.verdict === "right", () => m.guesses[c.atMs] = { verdict: "right" }),
      btn("Wrong", "bad", g.verdict === "wrong", () => m.guesses[c.atMs] = { verdict: "wrong" }),
      btn("Move here", "move", g.verdict === "move", () => m.guesses[c.atMs] = { verdict: "move", atMs: Math.round(audio.currentTime * 1000) }),
    ], shown);
  }
  m.added.forEach((t, i) => line(t, "change (yours)", [btn("Remove", "bad", false, () => m.added.splice(i, 1))], t));
  for (const [key, label, guess] of [["outro", "outro", s.outroStartMs], ["entry", "entry", s.entryMs]]) {
    const v = m[key];
    const shown = v == null ? guess : v.atMs;
    line(shown, label + (guess == null ? " (none found)" : ""), [
      ...(guess != null ? [btn("Right", "ok", v && v.verdict === "right", () => m[key] = { verdict: "right", atMs: guess })] : []),
      btn("Set here", "move", v && v.verdict === "set", () => m[key] = { verdict: "set", atMs: Math.round(audio.currentTime * 1000) }),
      btn("None", "bad", v && v.verdict === "none", () => m[key] = { verdict: "none", atMs: null }),
    ], shown);
  }
  el.querySelector("select").value = m.ending || "";
  el.querySelector(".donebtn").textContent = m.done ? "Done ✓" : "Done";
  draw(s);
}
function draw(s) {
  const el = document.getElementById("song" + s.n), cv = el.querySelector("canvas"), audio = el.querySelector("audio"), m = songMarks(s);
  const w = cv.clientWidth, h = cv.clientHeight, dpr = window.devicePixelRatio || 1;
  cv.width = w * dpr; cv.height = h * dpr; const g = cv.getContext("2d"); g.scale(dpr, dpr); g.clearRect(0, 0, w, h);
  const css = getComputedStyle(document.documentElement), col = n => css.getPropertyValue(n).trim();
  const lo = -40, hi = 0, x = ms => ms / s.durationMs * w;
  g.fillStyle = col("--line");
  s.strip.forEach((db, i) => { const v = Math.max(0, Math.min(1, (db - lo) / (hi - lo))); g.fillRect(x(i * 1000), h - v * h, Math.max(1, w / s.strip.length), v * h); });
  const mark = (ms, c, width) => { if (ms == null) return; g.fillStyle = c; g.fillRect(x(ms) - width / 2, 0, width, h); };
  for (const c of s.cues) { const gu = m.guesses[c.atMs] || {}; mark(gu.verdict === "move" ? gu.atMs : c.atMs, gu.verdict === "wrong" ? col("--bad") : col("--accent"), 2); }
  m.added.forEach(t => mark(t, col("--ok"), 2));
  mark(m.outro && m.outro.atMs != null ? m.outro.atMs : s.outroStartMs, col("--move"), 3);
  mark(m.entry && m.entry.atMs != null ? m.entry.atMs : s.entryMs, col("--move"), 3);
  mark(audio.currentTime * 1000, col("--fg"), 1);
}
const list = document.getElementById("songs");
for (const s of SONGS) {
  const el = document.createElement("section"); el.id = "song" + s.n;
  el.innerHTML = `<h2>${s.n + 1}. ${s.title}</h2><div class="muted">${s.folder} · ${fmt(s.durationMs)}${s.bpm ? " · " + Math.round(s.bpm) + " BPM" : " · no steady beat found"}</div>
    <audio controls preload="none" src="${s.url}"></audio><canvas title="Click to jump"></canvas>
    <table><tbody></tbody></table>
    <div class="row-actions"><button class="add">Add change here</button>
    <label>Ends: <select><option value="">choose…</option><option value="fade">fades out</option><option value="cold">stops cold</option><option value="ring">rings out (last note dies away)</option><option value="other">other</option></select></label>
    <button class="donebtn primary">Done</button></div>`;
  list.append(el);
  const audio = el.querySelector("audio"), m = songMarks(s);
  audio.addEventListener("play", () => { active = s; document.querySelectorAll("audio").forEach(a => { if (a !== audio) a.pause(); }); });
  audio.addEventListener("timeupdate", () => draw(s));
  el.querySelector("canvas").onclick = e => { const r = e.target.getBoundingClientRect(); audio.currentTime = (e.clientX - r.left) / r.width * s.durationMs / 1000; audio.play(); };
  el.querySelector(".add").onclick = () => { m.added.push(Math.round(audio.currentTime * 1000)); m.added.sort((a, b) => a - b); store(); render(s); };
  el.querySelector("select").onchange = e => { m.ending = e.target.value; store(); };
  el.querySelector(".donebtn").onclick = () => { m.done = !m.done; store(); render(s); };
  render(s);
}
document.addEventListener("keydown", e => {
  if (e.key.toLowerCase() !== "a" || !active || e.target.tagName === "SELECT") return;
  const audio = document.getElementById("song" + active.n).querySelector("audio"), m = songMarks(active);
  m.added.push(Math.round(audio.currentTime * 1000)); m.added.sort((a, b) => a - b); store(); render(active);
});
window.addEventListener("resize", () => SONGS.forEach(draw));
document.getElementById("save").onclick = () => {
  const blob = new Blob([JSON.stringify({ sheet: "automix-2.8", marks }, null, 1)], { type: "application/json" });
  const a = document.createElement("a"); a.href = URL.createObjectURL(blob); a.download = "marks__SUFFIX__.json"; a.click();
  document.getElementById("saved").textContent = "Saved to your Downloads as marks__SUFFIX__.json";
};
progress();
</script></body></html>
"""


def main(folder, music, structure="structure.json"):
    stem = os.path.splitext(os.path.basename(structure))[0]
    suffix = "" if stem == "structure" else "-" + stem
    songs = {s["n"]: s for s in json.load(open(os.path.join(folder, "songs.json"), encoding="utf-8"))}
    rows = []
    for r in json.load(open(os.path.join(folder, structure), encoding="utf-8")):
        s = songs[r["n"]]
        path = pathlib.Path(music, s["file"]).resolve()
        rows.append({"n": r["n"], "title": pathlib.Path(s["file"]).stem, "folder": pathlib.Path(s["file"]).parent.name,
                     "url": path.as_uri(), "durationMs": r["durationMs"], "bpm": r.get("bpm"),
                     "cues": r["cues"], "outroStartMs": r["outroStartMs"], "entryMs": r["entryMs"], "strip": r["strip"]})
    html = PAGE.replace("__COUNT__", str(len(rows))).replace("__SUFFIX__", suffix).replace("__DATA__", json.dumps(rows, ensure_ascii=False).replace("</", "<\\/"))
    out = os.path.join(folder, f"sheet{suffix}.html")
    open(out, "w", encoding="utf-8").write(html)
    print(out)


if __name__ == "__main__":
    main(*sys.argv[1:4])
