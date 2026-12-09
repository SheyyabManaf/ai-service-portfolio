"""Play a recorded khutbah through the live pipeline and measure caption delay.

Each sentence only becomes available when the Imam finishes saying it, and the
machine handles one sentence at a time — exactly as it would live. We record
when each caption would appear on screen.

Usage:
  python tools/simulate.py data/raw/<id>.wav --start 0 --end 600 \
      --llm /root/models/Qwen2.5-7B-Instruct-Q4_K_M.gguf --out data/sim/<name>.jsonl
  (--no-translate to measure speech recognition alone)
"""
import argparse
import json
import os
import statistics
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from khutbah.asr import SpeechRecognizer  # noqa: E402
from khutbah.audio import load_wav, split_utterances  # noqa: E402


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("wav")
    ap.add_argument("--start", type=float, default=0)
    ap.add_argument("--end", type=float)
    ap.add_argument("--asr", default="large-v3-turbo")
    ap.add_argument("--llm", help="path to GGUF translation model")
    ap.add_argument("--no-translate", action="store_true")
    ap.add_argument("--out", required=True)
    a = ap.parse_args()

    audio = load_wav(a.wav, a.start, a.end)
    utts = split_utterances(audio, offset=a.start)
    print(f"{len(utts)} sentences in {len(audio) / 16000:.0f}s of audio", flush=True)

    asr = SpeechRecognizer(a.asr)
    tr = None
    if a.llm and not a.no_translate:
        from khutbah.translate import Translator

        tr = Translator(a.llm)
    from khutbah.pipeline import Captioner
    from khutbah.quran import QuranIndex

    cap_maker = Captioner(tr, QuranIndex())

    os.makedirs(os.path.dirname(a.out) or ".", exist_ok=True)
    clock = a.start  # when the machine is free again (seconds on the recording's timeline)
    delays = []
    with open(a.out, "w", encoding="utf-8") as f:
        for u in utts:
            begin = max(clock, u.end)  # can't start before the sentence is finished
            t0 = time.time()
            t = asr.transcribe(u.audio)
            asr_s = time.time() - t0
            translation, ref, mt_s = "", None, 0.0
            if t.text and not t.suspicious:
                t1 = time.time()
                cap = cap_maker.caption(t.text, t.lang)
                mt_s = time.time() - t1
                if cap:
                    translation, ref = cap["tgt"], cap["ref"]
            clock = begin + asr_s + mt_s
            delay = clock - u.end
            delays.append(delay)
            row = {
                "start": round(u.start, 2), "end": round(u.end, 2), "lang": t.lang, "lang_p": t.lang_p,
                "src": t.text, "tgt": translation, "ref": ref, "suspicious": t.suspicious,
                "asr_s": round(asr_s, 2), "mt_s": round(mt_s, 2), "shown_at": round(clock, 2),
                "delay": round(delay, 2),
            }
            f.write(json.dumps(row, ensure_ascii=False) + "\n")
            f.flush()
            m, s = divmod(int(u.start), 60)
            flag = " [SKIP]" if t.suspicious else ""
            print(f"[{m:2d}:{s:02d}] {t.lang} +{delay:4.1f}s{flag} {t.text}", flush=True)
            if translation or ref:
                print(f"           → {translation}" + (f"  [{ref}]" if ref else ""), flush=True)

    if delays:
        q = sorted(delays)
        print(
            f"\n# caption delay after sentence ends: median {statistics.median(q):.1f}s, "
            f"90% {q[int(len(q) * 0.9)]:.1f}s, max {q[-1]:.1f}s",
        )


if __name__ == "__main__":
    main()
