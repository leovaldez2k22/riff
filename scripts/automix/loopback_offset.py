"""Automix plan section 8.2, measure 2: the true offset between the two players, from a recording of the phone.

Usage: python scripts/automix/loopback_offset.py <recording> [sync-probe.txt] [--mic]

The recording is of the phone while TwoPlayerTimingDeviceTest plays: the main player's 3 ms bursts are 2 kHz on the
left, the tail's 6 kHz on the right, one every 500 ms of song time. Any format ffmpeg reads; it is converted to 48 kHz
16-bit first. With a cable (stereo), each channel is one player. With --mic (one microphone near the speaker) the two
are told apart by pitch: each is band-passed around its own frequency (on synthetic bursts 12 ms apart this reads
12.0 ms, as the cable does).

For each main burst the nearest tail burst within 250 ms gives the offset: the tail's time less the main's, so it is
positive when the main player is ahead in the song, as the probe's `offset_us`. Given the probe's log, the recording's
offsets are laid against the log's (the time shift between them found by the least median difference) and the
difference is printed: gate G1 asks for agreement within 3 ms.
"""
import array
import os
import re
import subprocess
import sys
import tempfile

RATE = 48_000
# How much later the 6 kHz filter puts a burst's start than the 2 kHz one: none to 0.05 ms on synthetic bursts.
MIC_BIAS_MS = 0.0


def decode(path, filt=None, channel=None):
    out = os.path.join(tempfile.mkdtemp(), "x.raw")
    af = []
    if channel is not None:
        af.append(f"pan=mono|c0=c{channel}")
    else:
        af.append("pan=mono|c0=0.5*c0+0.5*c1" if filt else "pan=mono|c0=c0")
    if filt:
        af.append(f"bandpass=f={filt}:width_type=q:w=4")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", path, "-af", ",".join(af), "-ar", str(RATE), "-f", "s16le", out],
                   check=True)
    samples = array.array("h")
    with open(out, "rb") as f:
        samples.frombytes(f.read())
    return samples


def onsets(x):
    """Times (ms) where a burst starts: the first sample over a third of the loud bursts' level, after 100 ms of quiet."""
    step = RATE // 1_000
    env = [max(max(x[i:i + step]), -min(x[i:i + step])) for i in range(0, len(x) - step, step)]
    loud = sorted(env)[int(len(env) * .995)]
    level = loud / 3
    found, last = [], -10_000
    for ms, e in enumerate(env):
        if e > level and ms - last > 100:
            start = max(0, (ms - 1) * step)
            first = next((i for i in range(start, start + 3 * step) if abs(x[i]) > level), start)
            found.append(first * 1_000 / RATE)
        if e > level:
            last = ms
    return found


def offsets(main, tail):
    pairs, j = [], 0
    for t in main:
        while j + 1 < len(tail) and abs(tail[j + 1] - t) <= abs(tail[j] - t):
            j += 1
        if tail and abs(tail[j] - t) <= 250:
            pairs.append((t, tail[j] - t))
    return pairs


def read_log(path):
    rows = []
    for line in open(path, encoding="utf-8"):
        m = re.match(r"sync_probe t_ms=(\d+) offset_us=(-?\d+)", line)
        if m:
            rows.append((int(m.group(1)), int(m.group(2)) / 1_000))
    return rows


def pct(values, p):
    s = sorted(values)
    return s[round((len(s) - 1) * p)] if s else float("nan")


def compare(pairs, log):
    """The shift (ms) putting the log's clock on the recording's, by the least median distance, and the distances."""
    def distances(shift):
        out, j = [], 0
        for t, o in log:
            at = t + shift
            while j + 1 < len(pairs) and pairs[j + 1][0] <= at:
                j += 1
            if pairs and abs(pairs[j][0] - at) <= 500:
                out.append(abs(pairs[j][1] - o))
        return out
    span = int(pairs[-1][0] - log[0][0]) if pairs and log else 0
    best = None
    for shift in range(-log[-1][0], span + 1, 250):
        d = distances(shift)
        if len(d) >= len(log) // 2:
            score = pct(d, .5)
            if best is None or score < best[0]:
                best = (score, shift, d)
    return best


def main(argv):
    path = argv[0]
    mic = "--mic" in argv
    log_path = next((a for a in argv[1:] if not a.startswith("--")), None)
    if mic:
        main_on = onsets(decode(path, filt=2_000))
        tail_on = [t - MIC_BIAS_MS for t in onsets(decode(path, filt=6_000))]
    else:
        main_on, tail_on = onsets(decode(path, channel=0)), onsets(decode(path, channel=1))
    pairs = offsets(main_on, tail_on)
    print(f"bursts main={len(main_on)} tail={len(tail_on)} paired={len(pairs)}")
    if not pairs:
        return
    vals = [o for _, o in pairs]
    print(f"recorded offset ms: p5={pct(vals, .05):.2f} p50={pct(vals, .5):.2f} p95={pct(vals, .95):.2f}")
    for k in range(0, len(pairs), 120):
        chunk = [o for _, o in pairs[k:k + 120]]
        print(f"  at {pairs[k][0] / 1_000:7.1f} s: median {pct(chunk, .5):7.2f} ms")
    if log_path:
        log = read_log(log_path)
        best = compare(pairs, log)
        if best is None:
            print("the log could not be laid against the recording")
            return
        score, shift, d = best
        print(f"log against recording: shift {shift} ms, |recorded - logged| p50={score:.2f} p95={pct(d, .95):.2f} "
              f"within 3 ms {sum(1 for x in d if x <= 3) / len(d):.0%} of {len(d)}")


if __name__ == "__main__":
    main(sys.argv[1:])
