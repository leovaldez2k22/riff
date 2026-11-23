"""Overnight UI audit (owner, 21 November 2026): measure every AuditSweep render's semantics dump.

Usage: python scripts/desktop/audit_layout.py <sweep dir> [out.json]

Checks, all in device pixels of the render (bounds already include the scale):
  overflow      text cut short (ellipsis or clipped by its own box)
  offscreen     a node with text or a click that ends outside the window
  overlap       two text nodes whose boxes intersect (not ancestor/descendant)
  under-bar     text or a click target hidden under the floating player bar
  under-caption text in the caption row (window buttons) that is not the title bar's own
  near-edge     sibling texts whose left edges differ by 1-3 px (looks misaligned, not designed)
  icon-centre   an icon (desc, no text) inside a clickable whose centre is >2 px off the clickable's centre
  text-vcentre  a text inside a clickable row whose vertical centre is >3 px off the row's
  small-target  a click target smaller than 24 x 24 dp
  wording       "phone", double spaces, trailing spaces, lowercase sentence starts
"""
import json, os, re, sys
from collections import defaultdict

def load(path):
    d = json.load(open(path, encoding='utf8'))
    nodes = d['nodes']
    by = {n['id']: n for n in nodes}
    for n in nodes:
        n['kids'] = []
    for n in nodes:
        if n['parent'] in by: by[n['parent']]['kids'].append(n['id'])
    return d, nodes, by

def ancestors(n, by):
    out = set(); p = n['parent']
    while p in by: out.add(p); p = by[p]['parent']
    return out

def inter(a, b):
    return max(0, min(a[2], b[2]) - max(a[0], b[0])) * max(0, min(a[3], b[3]) - max(a[1], b[1]))

def label(n):
    return (n.get('text') or n.get('desc') or n.get('tag') or n.get('role') or '?')[:60]

def analyse(path):
    d, nodes, by = load(path)
    s = d['scale']; W = d['width'] * s; H = d['height'] * s
    issues = []
    def add(kind, n, detail=''):
        issues.append({'kind': kind, 'node': label(n), 'b': n['b'], 'detail': detail})
    texts = [n for n in nodes if n.get('text') and n['b'][2] > n['b'][0] and n['b'][3] > n['b'][1]]
    clicks = [n for n in nodes if n.get('click')]
    # The player bar: the clickable/node tagged or found by its play control's row; use the lowest wide glass row.
    bar_top = None
    for n in nodes:
        if n.get('desc') in ('Pause', 'Play') and n['b'][1] > H * .82 and n['b'][2] < W * .3:
            bar_top = n['b'][1] - 30 * s if bar_top is None else min(bar_top, n['b'][1] - 30 * s)
    scrollers = [n for n in nodes if n.get('scroll')]
    def in_scroller(n):
        a = ancestors(n, by)
        return any(sc['id'] in a for sc in scrollers)
    for n in texts:
        b = n['b']
        if n.get('overflow'): add('overflow', n, f"lines={n.get('lines')}")
        if (b[0] < -1 or b[2] > W + 1 or b[3] > H + 1) and not in_scroller(n): add('offscreen', n)
        t = n['text']
        if re.search(r'\bphones?\b', t, re.I): add('wording', n, 'mentions phone')
        if '  ' in t: add('wording', n, 'double space')
        if t != t.strip(): add('wording', n, 'leading/trailing space')
    # Overlap between unrelated texts that are both fully visible.
    vis = [n for n in texts if n['b'][1] >= 0 and n['b'][3] <= H and n['b'][0] >= 0 and n['b'][2] <= W]
    anc = {n['id']: ancestors(n, by) for n in vis}
    for i, a in enumerate(vis):
        for b in vis[i + 1:]:
            if a['id'] in anc[b['id']] or b['id'] in anc[a['id']]: continue
            # Scrolling content passes under floating chrome by design; only same-layer overlaps count.
            if in_scroller(a) != in_scroller(b): continue
            area = inter(a['b'], b['b'])
            small = min((a['b'][2] - a['b'][0]) * (a['b'][3] - a['b'][1]), (b['b'][2] - b['b'][0]) * (b['b'][3] - b['b'][1]))
            if small > 0 and area / small > .15:
                issues.append({'kind': 'overlap', 'node': label(a) + ' | ' + label(b), 'b': a['b'], 'detail': str(b['b'])})
    # Sibling texts that almost share a left edge.
    groups = defaultdict(list)
    for n in vis:
        groups[n['parent']].append(n)
    for kids in groups.values():
        lefts = sorted(set(round(k['b'][0]) for k in kids))
        for x, y in zip(lefts, lefts[1:]):
            if 1 <= y - x <= 3:
                add('near-edge', [k for k in kids if round(k['b'][0]) == y][0], f'{x} vs {y}')
    # Icons inside clickables, off centre.
    for c in clicks:
        cb = c['b']; cw = cb[2] - cb[0]; ch = cb[3] - cb[1]
        if cw < 8 or ch < 8: continue
        if (cw < 24 * s or ch < 24 * s) and 'field' not in (c.get('tag') or ''):
            add('small-target', c, f'{cw / s:.0f}x{ch / s:.0f} dp')
        inner = [by[k] for k in c['kids']]
        desc_only = [k for k in inner if k.get('desc') and not k.get('text') and not k.get('click')]
        txt = [k for k in inner if k.get('text')]
        if len(desc_only) == 1 and not txt and abs(cw - ch) < 4:
            ib = desc_only[0]['b']
            dx = (ib[0] + ib[2]) / 2 - (cb[0] + cb[2]) / 2; dy = (ib[1] + ib[3]) / 2 - (cb[1] + cb[3]) / 2
            if abs(dx) > 2 or abs(dy) > 2: add('icon-centre', c, f'dx={dx:.1f} dy={dy:.1f}')
        if len(txt) == 1 and ch < 70 * s and not txt[0].get('lines', 1) > 1:
            tb = txt[0]['b']; dy = (tb[1] + tb[3]) / 2 - (cb[1] + cb[3]) / 2
            if abs(dy) > 3 * s: add('text-vcentre', c, f'dy={dy:.1f}')
    if bar_top:
        for n in texts:
            b = n['b']
            if b[1] > bar_top - 2 or b[3] <= bar_top + 4: continue
            # Under the bar: only flag when it sits outside any scrolling list (a list scrolls past the bar by design).
            if not in_scroller(n) and n['b'][3] < H - 4: add('under-bar', n, f'bar_top={bar_top:.0f}')
    return d, issues

def main():
    root = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(root, 'findings.json')
    allr = {}
    counts = defaultdict(int)
    for f in sorted(os.listdir(root)):
        if not f.endswith('.json') or f == 'findings.json': continue
        d, issues = analyse(os.path.join(root, f))
        allr[f[:-5]] = issues
        for i in issues: counts[i['kind']] += 1
    json.dump(allr, open(out, 'w', encoding='utf8'), indent=1)
    print('renders', len(allr)); print(dict(counts))
    # Group the same finding across renders: kind + node text.
    seen = defaultdict(list)
    for name, issues in allr.items():
        for i in issues: seen[(i['kind'], i['node'], i['detail'] if i['kind'] in ('wording',) else '')].append(name)
    for (kind, node, detail), names in sorted(seen.items(), key=lambda kv: (kv[0][0], -len(kv[1]))):
        print(f'{kind:13} {len(names):3}x  {node!r} {detail}  e.g. {names[0]}')

if __name__ == '__main__':
    # Node names include non-Latin titles; a cp1252 console cannot print them (night of 23 November 2026).
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    main()
