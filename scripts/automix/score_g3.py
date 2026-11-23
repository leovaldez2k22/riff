"""Automix plan, section 8.3's G3: are the beats good enough to stretch to (4.3)?

Usage: python scripts/automix/score_g3.py <set.json> <pcm folder> <marks.json> <report.md> [estimate.json]

G3 passes when, on the set, after fix 1.1:
- (a) the same song's head and tail tempos agree within 0.5 % for 90 % of steady songs;
- (b) beat times are within 20 ms of the reference for 90 % of beats (owner, 21 November: restated from 10 ms, since
  the reference sits on its own 20 ms frames and within 10 ms only counted the same frame).

(a) reads the app's own tempo per window (`bpm`, the line fitted over the longest steady run). Steady songs are the
set's "steady" group, both windows with a tempo. Also given: the same where the reference's own head and tail agree
within 0.5 % (a line fitted to its beats the same way), since a song that changes tempo cannot pass (a).
(b) matches each reference beat one to one with the app's nearest beat within 70 ms (score_beats.py's window), in
windows whose tempo is right (Acc1, within 4 %): a beat at the wrong metrical level is a tempo miss, not a timing one.
The error is |app - reference|. The reference (Beat This!, the full model) sits on its own 20 ms frames, so it is
itself up to 10 ms from the true beat; the share within 10 ms is given beside the target's 20 ms.
"""
import json
import os
import statistics
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from score_beats import HEAD_S, TAIL_S, TOLERANCE_S, tempo_match  # noqa: E402


def fitted_bpm(beats):
    """60 over the least-squares slope of beat time against beat number: the app's tempo (fix 1.1), on all beats."""
    if len(beats) < 8:
        return None
    n = len(beats)
    mx = (n - 1) / 2
    my = sum(beats) / n
    slope = sum((i - mx) * (b - my) for i, b in enumerate(beats)) / sum((i - mx) ** 2 for i in range(n))
    return 60 / slope if slope > 0 else None


def errors(reference, estimate):
    """|estimate - reference| in ms for each reference beat matched one to one within the tolerance."""
    used, out = set(), []
    for r in reference:
        best = None
        for i, e in enumerate(estimate):
            if i not in used and abs(e - r) <= TOLERANCE_S and (best is None or abs(e - r) < abs(estimate[best] - r)):
                best = i
        if best is not None:
            used.add(best)
            out.append(abs(estimate[best] - r) * 1000)
    return out


def agree(a, b):
    return a is not None and b is not None and abs(a - b) <= 0.005 * min(a, b)


def main(set_path, pcm, marks_path, report_path, estimate=None):
    songs = json.load(open(set_path, encoding="utf-8"))
    windows = {w["n"]: w for w in json.load(open(os.path.join(pcm, "windows.json"), encoding="utf-8"))}
    marks = {m["n"]: m for m in json.load(open(marks_path, encoding="utf-8"))}
    rows = {(int(r["n"]), r["part"]): r for r in
            json.load(open(estimate or os.path.join(pcm, "riff-model-beats.json"), encoding="utf-8"))}
    songs_rows, beat_errors, per_window = [], [], []
    for n, song in enumerate(songs):
        w, m = windows[n], marks[n]
        tempos = {}
        for part, start, length in (("head", 0.0, HEAD_S), ("tail", w["tailStartMs"] / 1000, TAIL_S)):
            ref = [b for b in m["beats"] if start <= b < start + length]
            r = rows.get((n, part), {})
            est = [b / 1000 for b in r.get("beats", [])]
            bpm = r.get("bpm")
            bpm = float(bpm) if bpm is not None else None
            tempos[part] = (bpm, fitted_bpm(ref))
            if len(ref) >= 8 and bpm is not None and tempo_match(60 / statistics.median(b - a for a, b in zip(ref, ref[1:])), bpm):
                e = errors(ref, est)
                beat_errors += e
                per_window.append((n, part, len(ref), len(e), sum(x <= 20 for x in e)))
        (h, rh), (t, rt) = tempos["head"], tempos["tail"]
        songs_rows.append(dict(n=n, file=song["file"], group=song["group"], head=h, tail=t, ref_head=rh, ref_tail=rt,
                               app_agrees=agree(h, t), ref_agrees=agree(rh, rt)))

    steady = [s for s in songs_rows if s["group"] == "steady" and s["head"] is not None and s["tail"] is not None]
    a = sum(s["app_agrees"] for s in steady)
    ref_steady = [s for s in steady if s["ref_agrees"]]
    a_ref = sum(s["app_agrees"] for s in ref_steady)
    total = len(beat_errors)
    within10 = sum(x <= 10 for x in beat_errors)
    within20 = sum(x <= 20 for x in beat_errors)
    q = statistics.quantiles(beat_errors, n=20) if total >= 20 else []
    pct = lambda x, y: f"{100 * x / y:.0f} %" if y else "n/a"
    lines = ["# G3 (Automix plan 8.3): beats good enough to stretch to", "",
             f"Set: {len(songs)} songs; estimate: `{os.path.basename(estimate or 'riff-model-beats.json')}`.", "",
             "| Measure | Result | Target |", "|---|---|---|",
             f"| (a) head and tail tempo within 0.5 %, steady songs | {a} of {len(steady)} ({pct(a, len(steady))}) | 90 % |",
             f"| (a) the same, where the reference's own head and tail agree | {a_ref} of {len(ref_steady)} ({pct(a_ref, len(ref_steady))}) | (context) |",
             f"| (b) beats within 20 ms of the reference (one of its frames) | {within20} of {total} ({pct(within20, total)}) | 90 % |",
             f"| (b) beats within 10 ms (the same frame as the reference) | {within10} of {total} ({pct(within10, total)}) | (context) |",
             f"| (b) error median, 95th percentile | {statistics.median(beat_errors):.1f} ms, {q[18]:.1f} ms |" if q else "| (b) error | n/a |",
             f"| (b) windows scored (tempo right) | {len(per_window)} |  |", "",
             "## (a) Steady songs whose head and tail disagree", "",
             "| # | Head BPM | Tail BPM | Reference head | Reference tail | Reference agrees | Song |", "|---|---|---|---|---|---|---|"]
    f = lambda x: f"{x:.2f}" if x is not None else "-"
    for s in steady:
        if not s["app_agrees"]:
            lines.append(f"| {s['n']} | {f(s['head'])} | {f(s['tail'])} | {f(s['ref_head'])} | {f(s['ref_tail'])} | "
                         f"{'yes' if s['ref_agrees'] else 'no'} | {s['file']} |")
    lines += ["", "## (b) Windows with the fewest beats within 20 ms", "",
              "| # | Part | Reference beats | Matched | Within 20 ms |", "|---|---|---|---|---|"]
    for n, part, refs, matched, ok in sorted(per_window, key=lambda w: w[4] / max(w[3], 1))[:12]:
        lines.append(f"| {n} | {part} | {refs} | {matched} | {ok} ({pct(ok, matched)}) |")
    open(report_path, "w", encoding="utf-8").write("\n".join(lines) + "\n")
    print("\n".join(lines[:14]))


if __name__ == "__main__":
    main(*sys.argv[1:])
