"""Builds app/src/main/assets/words.txt from FrequencyWords en_50k.txt.

Source: https://github.com/hermitdave/FrequencyWords (content/2018/en/en_50k.txt), CC-BY-SA-4.0,
built from OpenSubtitles. Usage: python design/build_words.py path/to/en_50k.txt
Output lines: "word count", most common first.
"""
import sys
from pathlib import Path

src = Path(sys.argv[1])
out = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets" / "words.txt"

counts = {}
for line in src.read_text(encoding="utf-8").splitlines():
    parts = line.split()
    if len(parts) != 2:
        continue
    w, c = parts[0], int(parts[1])
    if w.isascii() and w.isalpha():
        counts[w] = counts.get(w, 0) + c

# Subtitle tokenising split "don't" into "don" + "'t"; these halves are not words on their own.
fragments = {"don": "don't", "didn": "didn't", "doesn": "doesn't", "isn": "isn't", "wasn": "wasn't",
             "weren": "weren't", "aren": "aren't", "couldn": "couldn't", "wouldn": "wouldn't",
             "shouldn": "shouldn't", "haven": "haven't", "hasn": "hasn't", "hadn": "hadn't",
             "ain": "ain't", "mustn": "mustn't", "needn": "needn't"}
for frag, full in fragments.items():
    counts[full] = counts.pop(frag, 0)
for junk in ["t", "s", "m", "ll", "ve", "re", "d", "o", "n", "y", "e", "c", "b", "r", "x", "j", "k",
             "p", "f", "g", "h", "l", "q", "v", "w", "z"]:
    counts.pop(junk, None)

# Other contractions, weighted from their base word so they rank sensibly.
def base(w, share):
    return int(counts.get(w, 0) * share)
extra = {
    "can't": base("can", 0.35), "won't": base("will", 0.25), "I'm": 4_300_000, "I've": 900_000,
    "I'll": 1_200_000, "I'd": 600_000, "you're": 1_500_000, "you've": 350_000, "you'll": 400_000,
    "you'd": 200_000, "we're": 700_000, "we've": 250_000, "we'll": 300_000, "they're": 600_000,
    "they've": 120_000, "they'll": 150_000, "it's": 3_000_000, "that's": 2_000_000, "what's": 900_000,
    "there's": 700_000, "here's": 200_000, "where's": 200_000, "who's": 150_000, "how's": 60_000,
    "let's": 800_000, "he's": 1_000_000, "she's": 700_000, "it'll": 80_000, "that'll": 50_000,
    "y'all": 30_000,
}
counts.update(extra)
counts.pop("i", None)
counts["I"] = 27_000_000

words = sorted(counts.items(), key=lambda kv: -kv[1])
words = [(w, c) for w, c in words if c >= 20]
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text("\n".join(f"{w} {c}" for w, c in words) + "\n", encoding="utf-8")
print(f"wrote {len(words)} words to {out} ({out.stat().st_size // 1024} KB)")
