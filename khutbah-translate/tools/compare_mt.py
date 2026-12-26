"""Translate the same khutbah sentences with several local models, side by side.

Input: a JSON list of {"lang": "ar"|"en", "text": ...} (in order, so the
translator's running context matches a live khutbah).
Output: a Markdown table for a bilingual reviewer, with per-model speed.

Usage: python tools/compare_mt.py data/mt/sentences.json /root/models/*.gguf --out data/mt/compare.md
"""
import argparse
import json
import os
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from khutbah.translate import Translator  # noqa: E402


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("sentences")
    ap.add_argument("models", nargs="+")
    ap.add_argument("--out", required=True)
    a = ap.parse_args()

    sents = json.load(open(a.sentences, encoding="utf-8"))
    results: dict[str, list[tuple[str, float]]] = {}
    for path in a.models:
        name = os.path.basename(path).replace(".gguf", "")
        tr = Translator(path)
        rows = []
        for s in sents:
            t0 = time.time()
            rows.append((tr.translate(s["text"], s["lang"]), time.time() - t0))
            print(f"{name} {rows[-1][1]:5.1f}s  {rows[-1][0][:100]}", flush=True)
        results[name] = rows
        del tr

    names = list(results)
    with open(a.out, "w", encoding="utf-8") as f:
        f.write("# Translation comparison\n\n")
        for n in names:
            ts = [t for _, t in results[n]]
            f.write(f"- **{n}**: average {sum(ts) / len(ts):.1f}s per sentence (CPU, 4 cores)\n")
        f.write("\n| # | Imam said | " + " | ".join(names) + " |\n")
        f.write("|---|---|" + "---|" * len(names) + "\n")
        for i, s in enumerate(sents):
            cells = [results[n][i][0].replace("\n", " ").replace("|", "/") for n in names]
            f.write(f"| {i + 1} | {s['text']} | " + " | ".join(cells) + " |\n")
    print("wrote", a.out)


if __name__ == "__main__":
    main()
