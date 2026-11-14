"""Pick a sample of whole songs for Automix plan 2.8's hand marks and decode each to raw PCM.

Usage: python scripts/automix/extract_songs.py <music folder> <out folder> [count]

The music folder holds one subfolder per album or playlist. Songs are drawn from each subfolder in proportion to its
size (at least two from each), with a fixed seed so the same folder gives the same sample. Songs over 12 minutes are
left out, as the phone leaves them out (SONG_MAX_MS). Each song becomes <n>.pcm (48 kHz, stereo, 16-bit
little-endian) and a line in <out>/songs.json. The songs stay on the PC: never commit or upload them (plan 7.2).
"""
import json
import os
import random
import subprocess
import sys

RATE, CHANNELS = 48_000, 2
SONG_MAX_MS = 12 * 60_000
SEED = 28


def duration_ms(path):
    out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path],
                         capture_output=True, text=True, check=True).stdout
    return int(float(out) * 1000)


def sample(music, count):
    folders = sorted(d for d in os.listdir(music) if os.path.isdir(os.path.join(music, d)))
    songs = {d: sorted(f for f in os.listdir(os.path.join(music, d)) if f.lower().endswith((".m4a", ".mp3", ".opus", ".webm")))
             for d in folders}
    total = sum(len(s) for s in songs.values())
    rng = random.Random(SEED)
    picked = []
    for d in folders:
        want = max(2, round(count * len(songs[d]) / total))
        pool = songs[d][:]
        rng.shuffle(pool)
        kept = 0
        for f in pool:
            if kept == want:
                break
            path = os.path.join(music, d, f)
            if duration_ms(path) <= SONG_MAX_MS:
                picked.append(os.path.join(d, f)); kept += 1
    return picked


def main(music, out, count="32"):
    os.makedirs(out, exist_ok=True)
    rows = []
    for n, rel in enumerate(sample(music, int(count))):
        path = os.path.join(music, rel)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", path, "-f", "s16le", "-ac", str(CHANNELS), "-ar", str(RATE),
                        os.path.join(out, f"{n}.pcm")], check=True)
        rows.append({"n": n, "file": rel, "durationMs": duration_ms(path)})
        print(n, rel, flush=True)
    json.dump(rows, open(os.path.join(out, "songs.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(*sys.argv[1:4])
