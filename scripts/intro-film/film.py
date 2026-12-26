"""Films the intro of Riff 1.0: Chrome draws film.html picture by picture, FFmpeg writes them down.

  python scripts/intro-film/film.py master OUT.mkv [--from S] [--to S] [--wide DOTS]   the film, without loss
  python scripts/intro-film/film.py phone MASTER.mkv OUT.mp4 [--crf N]                 as the app carries it
  python scripts/intro-film/film.py still OUT.png SECONDS                              one picture

The story is in film.html; its times are repeated in Intro.kt, whose words and last cut lie over the film.
"""
import argparse, http.server, os, shutil, subprocess, sys, tempfile, threading, time
from pathlib import Path

RATE = 60
END = 15.9
HERE = Path(__file__).parent


def chrome():
    for place in (os.environ.get("CHROME", ""), r"C:\Program Files\Google\Chrome\Application\chrome.exe", shutil.which("google-chrome") or ""):
        if place and Path(place).exists():
            return place
    sys.exit("Chrome not found; name it in CHROME")


def draw(first, last, wide, sink):
    """Hands every picture, as rows of RGBA from the bottom up, to sink."""
    over = threading.Event()
    said = []
    came = [time.time()]

    class Desk(http.server.BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, *_):
            pass

        def answer(self, body=b"", kind="text/plain"):
            self.send_response(200)
            self.send_header("Content-Type", kind)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            self.answer((HERE / "film.html").read_bytes(), "text/html; charset=utf-8")

        def do_POST(self):
            body = self.rfile.read(int(self.headers["Content-Length"]))
            if self.path.startswith("/frame"):
                sink(body)
                came[0] = time.time()
            else:
                said.append((self.path, body.decode("utf8", "replace")))
                over.set()
            self.answer()

    desk = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Desk)
    threading.Thread(target=desk.serve_forever, daemon=True).start()
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as home:
        page = f"http://127.0.0.1:{desk.server_port}/?wide={wide}&rate={RATE}&from={first}&to={last}"
        seen = subprocess.Popen([chrome(), "--headless=new", f"--user-data-dir={home}", "--no-first-run", "--disable-background-timer-throttling", "--force_high_performance_gpu", "--use-angle=d3d11" if os.name == "nt" else "--use-angle=gl", page],
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            while not over.wait(1):
                if seen.poll() is not None:
                    sys.exit("Chrome left before the end")
                if time.time() - came[0] > 60:
                    sys.exit("No picture for a minute")
        finally:
            seen.terminate()
            seen.wait(10)
    if said[0][0] != "/done":
        sys.exit(said[0][1])
    print("drawn by", said[0][1])


def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument("what", choices=["master", "phone", "still"])
    ask.add_argument("paths", nargs="+")
    ask.add_argument("--from", dest="first", type=float, default=0)
    ask.add_argument("--to", dest="last", type=float, default=END)
    ask.add_argument("--wide", type=int, default=1296)
    ask.add_argument("--crf", type=float, default=26)
    told = ask.parse_args()
    if told.what == "phone":
        # Under 1920 by 1088 dots, which every phone's video chip takes at this rate; a whole picture stands where Skip leads.
        subprocess.run(["ffmpeg", "-y", "-v", "error", "-stats", "-i", told.paths[0], "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p", "-c:v", "libx264", "-preset", "veryslow", "-crf", str(told.crf),
                        "-profile:v", "high", "-level", "4.2", "-maxrate", "24M", "-bufsize", "30M", "-aq-mode", "3", "-bf", "2", "-refs", "3", "-g", "120", "-force_key_frames", "11.1", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-color_range", "tv",
                        "-an", "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:v", "+bitexact", "-movflags", "+faststart", told.paths[1]], check=True)
        return
    high = round(told.wide * 20 / 9)
    still = told.what == "still"
    first = round(float(told.paths[1]) * RATE) if still else round(told.first * RATE)
    last = first + 1 if still else round(told.last * RATE)
    keep = ["-frames:v", "1"] if still else ["-c:v", "libx264rgb", "-preset", "ultrafast", "-qp", "0"]
    began = time.time()
    film = subprocess.Popen(["ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", f"{told.wide}x{high}", "-r", str(RATE), "-i", "-", "-vf", "vflip,scale=864:1920:flags=lanczos,format=rgb24", *keep, told.paths[0]], stdin=subprocess.PIPE)
    draw(first, last, told.wide, film.stdin.write)
    film.stdin.close()
    if film.wait():
        sys.exit("FFmpeg failed")
    print(f"{last - first} pictures in {time.time() - began:.0f} s")


if __name__ == "__main__":
    main()
