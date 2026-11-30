"""Offline (full-context) transcription of a time range — our 'best case' reference.

Usage: python tools/transcribe.py data/raw/<id>.wav --start 1260 --end 1680 \
           [--model large-v3-turbo] [--lang ar] [--out file.json]
"""
import argparse
import json
import time
import wave

import numpy as np
from faster_whisper import WhisperModel

SR = 16000


def load_wav(path: str, start: float = 0, end: float | None = None) -> np.ndarray:
    with wave.open(path) as w:
        assert w.getframerate() == SR and w.getnchannels() == 1, "expect 16k mono"
        w.setpos(int(start * SR))
        n = (int(end * SR) if end else w.getnframes()) - int(start * SR)
        return np.frombuffer(w.readframes(n), np.int16).astype(np.float32) / 32768


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("wav")
    ap.add_argument("--start", type=float, default=0)
    ap.add_argument("--end", type=float)
    ap.add_argument("--model", default="large-v3-turbo")
    ap.add_argument("--lang", default=None, help="force language, e.g. ar")
    ap.add_argument("--out")
    a = ap.parse_args()

    model = WhisperModel(a.model, device="cpu", compute_type="int8")
    audio = load_wav(a.wav, a.start, a.end)
    t0 = time.time()
    segs, info = model.transcribe(audio, language=a.lang, beam_size=5, vad_filter=True)
    rows = []
    for s in segs:
        t = a.start + s.start
        rows.append({"start": round(t, 2), "end": round(a.start + s.end, 2), "text": s.text.strip()})
        print(f"[{int(t) // 60:2d}:{int(t) % 60:02d}] {s.text.strip()}", flush=True)
    took = time.time() - t0
    print(f"\n# {len(audio) / SR:.0f}s audio in {took:.0f}s ({len(audio) / SR / took:.2f}x realtime)")
    if a.out:
        json.dump(rows, open(a.out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main()
