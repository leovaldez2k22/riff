"""Score Automix plan 2.4's acceptance: does each blend start inside the owner's marked outro?

Usage: python scripts/automix/score_outro.py <songs folder> [marks.json]

Reads <songs folder>/outro-plans.json (written by AutomixOutroEvaluation) and the owner's marks from mark_sheet.py
(default <songs folder>/marks.json). A song's marked outro runs from its outro mark to the song's end. A plan's start
is inside when it is at or after the mark (strict), or no more than one bar before it (within a bar; a bar is four
beats at the tail's tempo, 2 s where none was found). The plan's acceptance is 70 % of songs. Writes
<songs folder>/outro-report.md and prints it.
"""
import json
import os
import sys


def main(folder, marks_path=None):
    plans = json.load(open(os.path.join(folder, "outro-plans.json"), encoding="utf-8"))
    names = {s["n"]: s["file"] for s in json.load(open(os.path.join(folder, "songs.json"), encoding="utf-8"))}
    marks = json.load(open(marks_path or os.path.join(folder, "marks.json"), encoding="utf-8"))["marks"]
    modes = [("smart", "Smart (Riff)"), ("automix", "Automix (Riff+)"), ("automixSong", "Automix with 2.8's whole song")]
    totals = {m: [0, 0, 0] for m, _ in modes}  # strict, within a bar, planned
    rows = []
    for p in plans:
        m = marks.get(str(p["n"]), {})
        outro = (m.get("outro") or {}).get("atMs")
        if not m.get("done") or outro is None:
            continue
        bar = 4 * 60_000 / p["bpm"] if p.get("bpm") else 2_000
        cells = []
        for key, _ in modes:
            plan = p.get(key)
            if plan is None:
                cells.append("no plan"); continue
            start = plan["startMs"]
            strict = outro <= start <= p["durationMs"]
            near = outro - bar <= start <= p["durationMs"]
            totals[key][0] += strict; totals[key][1] += near; totals[key][2] += 1
            cells.append(f"{(start - outro) / 1000:+.1f} s {'in' if strict else 'bar' if near else 'out'}")
        rows.append(f"| {p['n'] + 1} | {os.path.basename(names[p['n']])[:50]} | {m.get('ending') or '–'} | "
                    f"{outro / 1000:.1f} | {p['durationMs'] / 1000:.1f} | " + " | ".join(cells) + " |")
    songs = len(rows)
    pct = lambda a, b: f"{100 * a / b:.0f} % ({a}/{b})" if b else "–"
    report = ["# Automix 2.4: blend starts against the owner's outro marks", "",
              f"Songs marked: {songs}. Each song blends into the next, as a download (64 s tail, 30 s head). "
              "Acceptance: 70 % of songs start inside the marked outro.", "",
              "| Planner | Inside (at or after the mark) | Within a bar before it, or inside |", "|---|---|---|"]
    for key, label in modes:
        s, n, planned = totals[key]
        report.append(f"| {label} | {pct(s, songs)} | {pct(n, songs)} |")
    report += ["", "Cells: the plan's start less the outro mark, then in / bar (within a bar before) / out.", "",
               "| # | Song | Ends | Outro mark (s) | Length (s) | " + " | ".join(label for _, label in modes) + " |",
               "|---|---|---|---|---|---|---|---|", *rows, ""]
    open(os.path.join(folder, "outro-report.md"), "w", encoding="utf-8").write("\n".join(report))
    print("\n".join(report))


if __name__ == "__main__":
    main(*sys.argv[1:3])
