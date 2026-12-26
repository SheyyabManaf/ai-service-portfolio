"""Map which parts of a recording are Arabic vs English.

Runs Whisper language detection on fixed windows and prints a compact timeline,
so we can find the Arabic khutbah inside a longer "Dars and Khutbah" recording.

Usage: python tools/langmap.py data/raw/<id>.wav [--window 30] [--model small]
"""
import argparse
import json
import sys

import numpy as np
from faster_whisper import WhisperModel
import wave

SR = 16000


def load_wav(path: str) -> np.ndarray:
    """Read a 16 kHz mono 16-bit WAV (what our download step produces)."""
    with wave.open(path) as w:
        assert w.getframerate() == SR and w.getnchannels() == 1, "expect 16k mono"
        return np.frombuffer(w.readframes(w.getnframes()), np.int16).astype(np.float32) / 32768


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("wav")
    ap.add_argument("--window", type=int, default=30)
    ap.add_argument("--model", default="small")
    ap.add_argument("--out", help="write JSON timeline here")
    a = ap.parse_args()

    model = WhisperModel(a.model, device="cpu", compute_type="int8")
    audio = load_wav(a.wav)
    step = a.window * SR
    rows = []
    for start in range(0, len(audio), step):
        chunk = audio[start : start + step]
        if len(chunk) < SR * 3:
            break
        rms = float(np.sqrt(np.mean(chunk**2)))
        if rms < 0.003:
            lang, prob = "silence", 1.0
        else:
            lang, prob, _ = model.detect_language(chunk)
        t = start // SR
        rows.append({"t": t, "lang": lang, "p": round(prob, 2)})
        print(f"{t // 60:3d}:{t % 60:02d}  {lang:7s} {prob:.2f}", flush=True)
    if a.out:
        json.dump(rows, open(a.out, "w"), indent=1)


if __name__ == "__main__":
    sys.exit(main())
