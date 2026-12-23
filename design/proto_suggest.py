"""Prototype of the NovaKeys suggestion/autocorrect scoring; Words.kt mirrors this. Run: python design/proto_suggest.py"""
import math
from pathlib import Path

WORDS = []
FREQ = {}
for line in (Path(__file__).resolve().parent.parent / "app/src/main/assets/words.txt").read_text(encoding="utf-8").splitlines():
    w, c = line.split()
    WORDS.append(w); FREQ[w.lower()] = max(FREQ.get(w.lower(), 0), int(c))
FORM = {}
for w in WORDS:
    FORM.setdefault(w.lower(), w)

ROWS = ["qwertyuiop", "asdfghjkl", "zxcvbnm"]
POS = {ch: (r, i + (0.5 * r)) for r, row in enumerate(ROWS) for i, ch in enumerate(row)}
def near(a, b):
    if a not in POS or b not in POS: return False
    (r1, c1), (r2, c2) = POS[a], POS[b]
    return abs(r1 - r2) <= 1 and abs(c1 - c2) <= 1.0

SUB_NEAR, SUB, INS, DEL, DOUBLE, APOS, SWAP, FIRST = 0.6, 1.0, 1.0, 1.0, 0.25, 0.1, 0.6, 0.5

def cost(t, w, limit=2.2):
    """Weighted restricted Damerau-Levenshtein from typed t to dictionary word w (both lower case)."""
    n, m = len(t), len(w)
    if abs(n - m) > 2: return 99
    prev2 = None
    prev = [0.0] * (m + 1)
    for j in range(1, m + 1):
        prev[j] = prev[j - 1] + (APOS if w[j - 1] == "'" else INS)
    for i in range(1, n + 1):
        cur = [0.0] * (m + 1)
        cur[0] = prev[0] + DEL
        best = cur[0]
        for j in range(1, m + 1):
            a, b = t[i - 1], w[j - 1]
            if a == b: s = prev[j - 1]
            else: s = prev[j - 1] + (SUB_NEAR if near(a, b) else SUB)
            ins_c = APOS if b == "'" else (DOUBLE if (j >= 2 and w[j - 2] == b) or (j < m and w[j] == b) else INS)
            del_c = DOUBLE if (i >= 2 and t[i - 2] == a) else DEL
            v = min(s, cur[j - 1] + ins_c, prev[j] + del_c)
            if i > 1 and j > 1 and a == w[j - 2] and t[i - 2] == b:
                v = min(v, prev2[j - 2] + SWAP)
            cur[j] = v
            best = min(best, v)
        if best > limit: return 99
        prev2, prev = prev, cur
    c = prev[m]
    if t[0] != w[0] and not (w[0] == "'" ): c += FIRST
    return c

def suggest(typed):
    t = typed.lower()
    tf = FREQ.get(t, 0)
    cands = []  # (score, word, kind, cost)
    for w in WORDS:
        lw = w.lower()
        if lw == t: continue
        f = FREQ[lw]
        if len(lw) > len(t) and lw.startswith(t) and "'" not in lw[len(t):len(t)+1]:
            cands.append((math.log(f) - 1.0 - 0.15 * (len(lw) - len(t)), w, "complete", 0))
        elif len(t) >= 2:
            c = cost(t, lw)
            if c < 99:
                cands.append((math.log(f) - 4.0 * c, w, "fix", c))
    cands.sort(reverse=True)
    auto = None
    if cands and len(t) >= 2:
        s, w, kind, c = cands[0]
        limit = 1.0 if len(t) <= 4 else (1.6 if len(t) <= 7 else 2.0)
        second = cands[1][0] if len(cands) > 1 else -99
        common = tf >= 0.01 * FREQ[w.lower()]  # the typed word is a real, common enough word
        if kind == "fix" and c <= limit and s - second >= 0.5 and not common:
            auto = w
    return [w for _, w, _, _ in cands[:4]], auto

if __name__ == "__main__":
    tests = {"mome": None, "wprking": "working", "becuse": "because", "realy": "really", "helo": "hello",
             "thsi": "this", "dont": "don't", "im": "I'm", "cant": "can't", "teh": "the", "ill": None, "its": None,
             "were": None, "well": None, "recieve": "receive", "tommorow": "tomorrow", "beacuse": "because",
             "whta": "what", "goin": "going", "abd": "and", "yuo": "you", "hwo": "how", "lvoe": "love",
             "amazng": "amazing", "definately": "definitely", "u": None, "lol": None, "ok": None, "hi": None,
             "thanx": None, "wanna": None, "gonna": None, "jst": "just", "knw": "know", "pls": None}
    ok = 0
    for t, want in tests.items():
        top, auto = suggest(t)
        good = (auto or None) == want
        ok += good
        print(f"{'OK ' if good else 'XX '} {t:12s} auto={str(auto):10s} want={str(want):10s} top={top}")
    print(f"{ok}/{len(tests)}")
