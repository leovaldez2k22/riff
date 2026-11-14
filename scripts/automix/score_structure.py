"""Score Automix plan 2.8's whole-song structure against the owner's marks from mark_sheet.py.

Usage: python scripts/automix/score_structure.py <songs folder> <marks.json> [structure file]

Only songs marked Done count. A guessed change is a hit when the owner kept it (Right) or moved it by at most one
bar (guesses left unjudged are not counted); the owner's changes are the kept and moved guesses plus the ones the owner added. Reported: precision (guesses
that hit; the plan's 2.8 acceptance is 60 % within one bar), recall (the owner's changes with a guess within a bar),
and agreement on the outro start and the entry (both within a bar, or both none). A bar is four beats at the song's
tempo, or 2 s where no beat was found. Writes <songs folder>/structure-report.md and prints it.
"""
import json
import os
import sys


def bar_ms(song):
    return 4 * 60_000 / song["bpm"] if song.get("bpm") else 2_000


def main(folder, marks_path, structure="structure.json"):
    songs = {s["n"]: s for s in json.load(open(os.path.join(folder, structure), encoding="utf-8"))}
    names = {s["n"]: s["file"] for s in json.load(open(os.path.join(folder, "songs.json"), encoding="utf-8"))}
    marks = {int(k): v for k, v in json.load(open(marks_path, encoding="utf-8"))["marks"].items() if v.get("done")}
    hits = guesses = found = truths = 0
    outro_ok = outro_n = entry_ok = entry_n = 0
    endings = {}
    unjudged_all = [0]
    lines = []
    for n, m in sorted(marks.items()):
        s = songs[n]; bar = bar_ms(s)
        truth = list(m.get("added", []))
        song_hits = 0
        for c in s["cues"]:
            g = m["guesses"].get(str(c["atMs"]), {})
            verdict = g.get("verdict")
            if verdict == "right":
                truth.append(c["atMs"]); song_hits += 1
            elif verdict == "move":
                truth.append(g["atMs"])
                if abs(g["atMs"] - c["atMs"]) <= bar: song_hits += 1
        judged = sum(1 for c in s["cues"] if m["guesses"].get(str(c["atMs"]), {}).get("verdict"))
        hits += song_hits; guesses += judged; unjudged_all[0] += len(s["cues"]) - judged
        cues = [c["atMs"] for c in s["cues"]]
        song_found = sum(1 for t in truth if any(abs(t - c) <= bar for c in cues))
        found += song_found; truths += len(truth)

        def agree(key, guess):
            v = m.get(key)
            if v is None: return None
            mark = guess if v["verdict"] == "right" else v.get("atMs")
            return (mark is None and guess is None) or (mark is not None and guess is not None and abs(mark - guess) <= bar)
        o, e = agree("outro", s["outroStartMs"]), agree("entry", s["entryMs"])
        if o is not None: outro_n += 1; outro_ok += o
        if e is not None: entry_n += 1; entry_ok += e
        endings[m.get("ending") or "unset"] = endings.get(m.get("ending") or "unset", 0) + 1
        lines.append(f"| {n + 1} | {os.path.basename(names[n])[:60]} | {round(s['bpm']) if s.get('bpm') else '–'} | "
                     f"{song_hits}/{judged} | {song_found}/{len(truth)} | {'–' if o is None else 'yes' if o else 'no'} | "
                     f"{'–' if e is None else 'yes' if e else 'no'} | {m.get('ending') or '–'} |")
    pct = lambda a, b: f"{100 * a / b:.0f} % ({a}/{b})" if b else "–"
    report = [f"# Automix 2.8 against the owner's marks", "",
              f"Songs marked: {len(marks)}. A bar is four beats at the song's tempo (2 s where none was found).", "",
              f"- Precision, guesses within a bar of a mark (acceptance 60 %): **{pct(hits, guesses)}**",
              f"- Guesses left unjudged (not counted): {unjudged_all[0]}",
              f"- Recall, the owner's changes with a guess within a bar: {pct(found, truths)}",
              f"- Outro start agrees: {pct(outro_ok, outro_n)}",
              f"- Entry agrees: {pct(entry_ok, entry_n)}",
              f"- Endings: {', '.join(f'{k} {v}' for k, v in sorted(endings.items()))}", "",
              "| # | Song | BPM | Guesses hit | Marks found | Outro | Entry | Ends |", "|---|---|---|---|---|---|---|---|", *lines, ""]
    open(os.path.join(folder, os.path.splitext(structure)[0] + "-report.md"), "w", encoding="utf-8").write("\n".join(report))
    print("\n".join(report))


if __name__ == "__main__":
    main(*sys.argv[1:4])
