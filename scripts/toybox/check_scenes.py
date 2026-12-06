"""Runs every scene of the year-end story in a headless browser with the largest, the smallest and the oddest facts.

    python scripts/toybox/check_scenes.py [--shots DIR] [--only id,id]

Fails on a page error, a shader that does not compile, text that leaves the screen or covers the controls, or a title drawn as page code.
Needs Playwright for Python and an installed Microsoft Edge or Chrome (nothing is downloaded).
"""
import argparse
import json
import pathlib
import sys

from playwright.sync_api import sync_playwright

sys.path.insert(0, str(pathlib.Path(__file__).parent))
from sample_facts import facts  # noqa: E402

ROOT = pathlib.Path(__file__).resolve().parents[2]
PAGE = ROOT / "app/src/main/assets/toybox"
INTER = ROOT / "app/src/main/res/font/inter_variable.ttf"
KINDS = {".js": "text/javascript", ".css": "text/css", ".html": "text/html", ".woff2": "font/woff2", ".ttf": "font/ttf"}
# Made-up covers for the pictures Riff hands the page (ToyboxCovers.kt): a colour and a letter each.
COVERS = {"song": ("#3b2bd9", "S"), "artist": ("#f2a516", "A"), "album": ("#0d8f6a", "L"), **{f"top{i}": (c, str(i + 1)) for i, c in enumerate(["#3b2bd9", "#d9382b", "#2b9ad9", "#8a2bd9", "#d92b8a"])}}


def cover_svg(slot):
    colour, letter = COVERS[slot]
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><rect width="100" height="100" fill="{colour}"/>'
            f'<circle cx="70" cy="30" r="22" fill="#fff" opacity=".35"/><text x="12" y="88" font-size="52" font-family="Arial" font-weight="900" fill="#fff">{letter}</text></svg>')


def with_covers(block):
    block = dict(block)
    block["cov"] = {"song": "cov/song.jpg", "artist": "cov/artist.jpg", "album": "cov/album.jpg", "top": [f"cov/top{i}.jpg" for i in range(5)]}
    return block


SIZES = {"tall": (393, 873), "small": (360, 640), "tablet": (800, 1280), "wide": (1280, 800)}

# Every box of text inside the open scene, with whether it leaves the screen or sits on the controls.
TEXT = """() => {const out=[],W=innerWidth,H=innerHeight;for(const e of document.querySelectorAll('.sc.in .t:not(.pin), .sc.in .opts, .sc.in .card, .sc.in .world, .sc.in .lane, .sc.in .arm')){
 const s=getComputedStyle(e);if(s.visibility=='hidden'||+s.opacity<.05)continue;const r=document.createRange();r.selectNodeContents(e);for(const b of r.getClientRects()){if(b.width<1)continue;
 if(b.left<-1||b.right>W+1||b.top<40||b.bottom>H+1){out.push((e.className||'')+': '+e.textContent.slice(0,60)+' '+[b.left,b.top,b.right,b.bottom].map(Math.round));break}}}return out}"""


def main():
    args = argparse.ArgumentParser()
    args.add_argument("--shots")
    args.add_argument("--only")
    args.add_argument("--sizes", default="tall,small,tablet,wide")
    args.add_argument("--kinds", default="big,small,odd")
    args.add_argument("--no-covers", action="store_true", help="the story as it is when no picture could be had")
    args.add_argument("--soft", action="store_true", help="draw without the graphics chip: slow, and the same on every computer")
    args = args.parse_args()
    bad = []
    seen = set()
    with sync_playwright() as p:
        browser = p.chromium.launch(channel="msedge", args=["--use-angle=swiftshader" if args.soft else "--use-angle=default", "--enable-gpu", "--enable-webgl", "--ignore-gpu-blocklist"])
        for size in args.sizes.split(","):
            w, h = SIZES[size]
            for kind in args.kinds.split(","):
                for room, theme in (("studio", "candy"), ("sea", "pearl")) if kind != "odd" else (("studio", "wool"),):
                    block = facts(kind, room, theme)
                    if not args.no_covers:
                        block = with_covers(block)
                    page = browser.new_page(bypass_csp=True, viewport={"width": w, "height": h}, device_scale_factor=1)
                    where = f"{size}/{kind}/{room}"

                    def serve(route, _request, block=block, where=where):
                        name = route.request.url.split("/")[-1] or "index.html"
                        if not route.request.url.startswith("https://toybox.invalid/"):
                            bad.append(f"{where}: asked for {route.request.url}")
                            return route.abort()
                        if "/cov/" in route.request.url and name.removesuffix(".jpg") in COVERS:
                            return route.fulfill(body=cover_svg(name.removesuffix(".jpg")), content_type="image/svg+xml")
                        if name == "facts.js":
                            return route.fulfill(body="const FACTS=" + json.dumps(block), content_type="text/javascript")
                        file = INTER if name == "inter.ttf" else PAGE / name
                        return route.fulfill(body=file.read_bytes(), content_type=KINDS[file.suffix]) if file.exists() else route.fulfill(status=404)
                    page.route("**/*", serve)
                    page.on("pageerror", lambda e: bad.append(f"{where}: {str(e)[:300]}"))
                    page.on("console", lambda m: bad.append(f"{where}: console {m.text[:300]}") if m.type == "error" else None)
                    page.on("dialog", lambda d: (bad.append(f"{where}: a title ran as code"), d.dismiss()))
                    page.add_init_script("window.SAID=[];window.RiffToybox={say:(a,b)=>SAID.push([a,b])}")
                    page.goto("https://toybox.invalid/index.html")
                    try:
                        page.wait_for_function("SAID.some(x=>x[0]=='ready'||x[0]=='fail')", timeout=60_000)
                    except Exception as e:
                        bad.append(f"{where}: never started {e}")
                        continue
                    picked = page.evaluate("Y.ids")
                    if len(picked) < 8:
                        bad.append(f"{where}: only {len(picked)} scenes: {picked}")
                    print(where, "story:", " ".join(picked), flush=True)
                    if kind == "small":  # Only what such a year could really be shown.
                        ids = page.evaluate("scores(Y).filter(x=>x.w>0).map(x=>x.id)")
                    else:
                        ids = page.evaluate("Object.keys(CAT).filter(i=>(NEEDS[i]||'')!='never'&&NEEDS[i]!='tempo'&&(CAT[i].s!='quirk'||Y.q[i])&&scores(Y).find(x=>x.id==i).w>=0)")
                        sea = "(!!CAT[i].sea||['kelp','whirl','clam','anem','jelly','then','shell','octo','fish','star5','bottle'].includes(i))"
                        ids = page.evaluate(f"ids=>ids.filter(i=>{sea}=={'true' if room == 'sea' else 'false'})", ids)
                    if args.only:
                        ids = [i for i in ids if i in args.only.split(",")]
                    if not ids:
                        continue
                    seen.update(ids)
                    page.evaluate("ids=>{Y.ids=ids;S=Y.ids.map(scene);build();cur=-1;auto=false;go(0);cancel=1}", ids)
                    for i, name in enumerate(ids):
                        try:
                            page.evaluate("i=>{if(i!=cur)go(i,[0,-.5]);for(let k=0;k<45;k++)adv(1/60);draw();const s=document.querySelector('.sc.in');s.style.transition='none';s.querySelectorAll('*').forEach(e=>e.style.transition='none')}", i)
                            if not page.evaluate("lamp.p.every(Number.isFinite)&&blocks.every(b=>b.l.every(l=>Number.isFinite(l.y)))"):
                                bad.append(f"{where} {name}: the heading or the lamp is nowhere, so the scene is black")
                            out = page.evaluate(TEXT)
                            if out:
                                bad.append(f"{where} {name}: {out[0]}")
                            if args.shots:
                                page.evaluate("()=>{for(let k=0;k<60;k++)adv(1/60);draw()}")
                                page.screenshot(path=f"{args.shots}/{size}-{kind}-{room}-{name}.png")
                            if page.evaluate("!!rev(S[cur].id)"):
                                page.evaluate("()=>{rev(S[cur].id)([0,0]);for(let k=0;k<45;k++)adv(1/60);draw()}")
                                out = page.evaluate(TEXT)
                                if out:
                                    bad.append(f"{where} {name} (opened): {out[0]}")
                                if args.shots:
                                    page.screenshot(path=f"{args.shots}/{size}-{kind}-{room}-{name}-open.png")
                        except Exception as e:
                            bad.append(f"{where} {name}: {str(e)[:300]}")
                    page.close()
        browser.close()
    print(f"{len(seen)} scenes run")
    for b in dict.fromkeys(bad):
        print("BAD", b)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
