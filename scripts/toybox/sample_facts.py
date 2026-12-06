"""Made-up facts for the year-end story page: the largest a year can be, the smallest, and awkward names."""
import math
import random


def _words(a):
    return [list(x) for x in a]


def quirks(big):
    n = (lambda hi, lo: hi if big else lo)
    long_title = "I Told the Moon About You and Now the Moon Will Not Return My Calls Any More"
    t = long_title if big else "X"
    artist = "The Extraordinarily Long Named Orchestra of Northern Places" if big else "Io"
    return {
        "zoo": {"n": n(1160, 3), "w": _words([[140, "bird", "birds"], [13, "wolf", "wolves"], [5, "butterfly", "butterflies"]])},
        "storm": {"n": n(1120, 3), "w": _words([[200, "storm", "storms"], [90, "rain", "rains"], [1, "thunder", "thunders"]])},
        "lunch": {"n": n(310, 3), "w": _words([[190, "cherry", "cherries"], [14, "honey", "honeys"], [1, "strawberry", "strawberries"]])},
        "names": {"n": n(188, 3), "one": "Christopher" if big else "Eva", "many": "Christophers" if big else "Evas", "c": n(34, 2)},
        "shout": {"n": n(1190, 5)}, "ask": {"n": n(1180, 3), "t": t}, "love": {"love": n(1240, 3), "hate": n(105, 0)},
        "sums": {"sum": n(98123, 12), "n": n(310, 3), "max": n(2112, 7)},
        "bones": {"w": _words([[190, "heart", "hearts"], [140, "eye", "eyes"], [19, "shoulder", "shoulders"]])},
        "garage": {"n": n(164, 3), "w": _words([[120, "car", "cars"], [17, "motorcycle", "motorcycles"], [1, "tractor", "tractors"]])},
        "longt": {"n": n(34, 6), "t": t if big else "One Two Three Four Five Six"}, "shortt": {"n": n(4, 1), "t": "WXYZ" if big else "X", "by": artist, "p": n(1140, 1)},
        "az": {"n": n(25, 18), "miss": ["X"] if big else list("QXZUVWYI")},
        "atlas": {"n": n(57, 3), "w": _words([[112, "Philadelphia"], [26, "Copenhagen"], [1, "Paris"]])},
        "royal": {"w": _words([[140, "queen", "queens"], [122, "king", "kings"], [13, "princess", "princesses"]])},
        "night": {"moon": n(1130, 6), "sun": n(330, 0)}, "broke": {"n": n(148, 3), "w": _words([[100, "dollar", "dollars"], [20, "diamond", "diamonds"], [1, "cash", "cash"]])},
        "paren": {"n": n(1420, 8), "two": n(131, 0)},
        "toast": {"n": n(144, 3), "t": t}, "wish": {"n": n(131, 3)}, "f13": {"t": t, "n": n(113, 2)}, "moonp": {"p": n(164, 10), "n": n(13, 3)},
        "monday": {"t": t, "n": n(38, 3), "of": n(52, 8)}, "five": {"t": t, "n": n(41, 3)}, "pancake": {"h": "11:59 am" if big else "9:00 am"},
        "duck": {"n": n(290, 10), "t": t}, "pot": {"n": n(331, 10)}, "midnight": {"d": "28 September", "t": t, "s": n(59, 0)},
        "lunchb": {"n": n(214, 10), "p": n(100, 25), "a": artist}, "hiber": {"n": n(60, 3), "d": "28 September", "t": t}, "leap": {"m": n(52, 1), "t": t},
        "skip14": {"s": n(55, 5), "n": n(14200, 20)}, "almost": {"n": n(1260, 5)}, "eleven": {"n": n(127, 4), "t": t, "d": "28 September"},
        "gavein": {"t": t, "s": n(114, 3), "n": n(1160, 5)}, "comfort": {"t": t, "n": n(171, 2)}, "half": {"n": n(1310, 10)}, "undo": {"n": n(1140, 5)},
        "second": {"t": t, "n": n(5, 1)}, "fling": {"a": artist, "d": "28 September", "n": n(161, 8)}, "triangle": {"a": artist, "b": artist, "c": artist},
        "penguin": {"a": artist, "d": "28 September", "n": n(48, 8)}, "crowd": {"n": n(1390, 10), "a": artist, "k": n(124, 2)},
        "dolls": {"t": t, "n": n(11, 3), "k": ["live", "acoustic", "remix", "sped up", "slowed down"] if big else []},
        "twin": {"a": artist, "b": artist, "n": n(1170, 15)}, "exes": {"n": n(1800, 5), "t": t}, "jealous": {"a": artist, "b": artist, "n": n(138, 3)},
        "cake": {"n": n(20000, 100), "t": t, "d": "28 September"}, "longest": {"m": n(59, 7), "t": t, "n": n(126, 1)},
        "first": {"h": "12:04 am", "t": t, "d": "1 January"}, "middle": {"t": t, "d": "28 September"}, "jump": {"a": "Drum and bass", "b": "Singer-songwriter", "d": "28 September"},
        "flip1": {"a": t, "b": t, "n": n(1197, 5)}, "xmas": {"d": "31 October", "h": "11:40 pm"}, "spook": {"n": n(160, 3), "oct": n(12, 0)},
        "only1": {"g": "Singer-songwriter", "d": "28 September", "h": "12:14 am"}, "month1": {"g": "Singer-songwriter", "n": n(30, 5)},
        "dust": {"n": n(13000, 10)}, "trend": {"t": t, "d": "28 September", "n": n(14, 1), "p": n(51, 5)},
        "nap": {"n": n(190, 3)}, "chores": {"h": "12 noon" if big else "9 am", "n": n(46, 3)}, "guilty": {"t": t, "n": n(190, 5)}, "sunday": {"n": n(160, 3)}, "plants": {"h": n(1162, 5)},
        "puffer": {"n": n(1120, 3), "t": t}, "sub": {"n": n(164, 5), "a": artist}, "anchor": {"t": t, "n": n(52, 4)}, "wreck": {"m": n(11, 4), "t": t, "d": "28 September", "n": n(131, 5)},
        "lobster": {"a": artist, "n": n(19, 2)}, "cham": {"n": n(23, 8)}, "spy": {"p": n(64, 20)}, "wiz": {"n": n(1137, 15)}, "vamp": {"p": n(4, 0)}, "urchin": {"n": n(13000, 20)}, "manta": {"n": n(140, 3)},
        "boom": {"t": t, "m": n(11, 4), "n": n(131, 5)}, "ghost": {"a": artist, "n": n(1412, 20), "d": "28 September"},
    }


def facts(kind="big", room="studio", theme="candy", seed=20260):
    """kind: "big", "small" or "odd" (big numbers with names in other scripts, quotes, tags and emoji)."""
    big = kind != "small"
    r = random.Random(seed)
    start = 0 if big else 305
    end = 365 if big else 330
    d = [0] * 365
    for i in range(start, end):
        d[i] = int(r.uniform(150, 900)) if big else (r.choice([0, 3, 12, 40]) if i > start + 2 else 25)
    d[start + 5] = 1104 if big else 66
    hours = [max(1, int(1e5 * math.exp(-min(abs(h - 23), 24 - abs(h - 23)) ** 2 / 18))) for h in range(24)] if big else [0] * 20 + [300, 0, 0, 0]
    songs = [["Paper Tigers of the Northern Sea", "The Extraordinarily Long Named Orchestra"], ["Glass Harbour", "Nila Voss"], ["Slow Voltage", "Kite Season"], ["Tamarind", "Ode Marrow"], ["Room 19", "Nila Voss"]] if big \
        else [["X", "Io"], ["Up", "Io"], ["No", "Io"], ["Go", "Io"], ["Me", "Io"]]
    if kind == "odd":
        songs = [["<img src=x onerror=alert(1)>", "ปาล์มมี่ \"O'Neil\" & Sons"], ["तुम ही हो (From \"Aashiqui 2\")", "अरिजीत सिंह"],
                 ["演歌の海", "米津玄師"], ["موسيقى الليل", "فيروز"], ["\U0001F525\U0001F525\U0001F525", "Beyoncé"]]
    art = songs[0][1]
    gen = [["Singer-songwriter", 34], ["Alternative rock", 24], ["Drum and bass", 18], ["Synth-pop", 14], ["Reggaeton", 10]]
    return {
        "year": 2027 if room == "sea" else 2026, "name": "Maximiliana" if big else "", "th": theme, "room": room, "seed": seed, "short": not big, "n": end - start,
        "since": "This year" if big else "Since 2 November", "D": d, "H": hours, "total": sum(d), "playsAll": 48210 if big else 34, "streakN": 365 if big else 3, "streakEnd": end - 1,
        "night": 78 if big else 100, "morn": 61 if big else 0, "peak": 23 if big else 20, "songs": songs, "plays": 1214 if big else 4, "topH": 81 if big else 0,
        "art": art, "share": 99 if big else 100, "others": ["Nila Voss", "The Second Longest Artist Name Ever"] if big else [], "fan": list(range(start, end, 1 if big else 4)), "fandays": 365 if big else 7, "fanrun": 365 if big else 2,
        "arts": 1420 if big else 1, "disc": .55 if big else .9, "fin": .97 if big else .1, "newA": 1214 if big else 0, "album": ["An Album With an Extremely Long Name, Deluxe Edition", 27] if big else None,
        "gen": gen if big else [], "eras": ["Singer-songwriter", "Alternative rock", "Drum and bass", "Synth-pop"] if big else None, "shift": ["Singer-songwriter", "Drum and bass"] if big else None,
        "rank": [x for s in range(5) for x in [(s + m) % 5 + 1 for m in range(11)] + [s + 1]], "dt": [s[0] for s in songs], "di": [i % 5 if v else -1 for i, v in enumerate(d)],
        "q": quirks(big), "old": ["eyes"] if room == "sea" else [], "keep": [], "prev": {"total": 52000} if big else None, "sound": False,
    }
