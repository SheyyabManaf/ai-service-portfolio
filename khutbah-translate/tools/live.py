"""Run the live translation service.

  # From the masjid's sound system (default input device):
  python tools/live.py --mic --llm /path/to/model.gguf

  # Rehearsal: replay a recorded khutbah at real speed, as if it were live:
  python tools/live.py --file data/raw/<id>.wav --start 300 --llm /path/to/model.gguf

Then open http://<this-computer>:8000/ on a phone, or add
http://localhost:8000/?overlay=1 as a Browser Source in OBS over the camera feed.
"""
import argparse
import os
import queue
import sys
import threading
import time

import numpy as np

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from khutbah.asr import SpeechRecognizer  # noqa: E402
from khutbah.audio import SR, StreamSegmenter, load_wav  # noqa: E402
from khutbah.server import CaptionHub, serve  # noqa: E402

CHUNK_S = 0.5
SALAH_STREAK = 3  # this many suspicious sentences in a row → assume salah/recitation


def file_source(path: str, start: float, end: float | None):
    audio = load_wav(path, start, end)
    n = int(CHUNK_S * SR)
    t_next = time.time()
    for i in range(0, len(audio), n):
        yield audio[i : i + n]
        t_next += CHUNK_S
        time.sleep(max(0.0, t_next - time.time()))  # real-time pacing


def mic_source(device):
    import sounddevice as sd  # optional dependency, only needed at the masjid

    q: queue.Queue = queue.Queue()
    with sd.InputStream(samplerate=SR, channels=1, dtype="float32", device=device,
                        blocksize=int(CHUNK_S * SR), callback=lambda d, *_: q.put(d[:, 0].copy())):
        while True:
            yield q.get()


def main() -> None:
    ap = argparse.ArgumentParser()
    src = ap.add_mutually_exclusive_group(required=True)
    src.add_argument("--mic", action="store_true")
    src.add_argument("--file")
    ap.add_argument("--device", help="input device name/number for --mic")
    ap.add_argument("--start", type=float, default=0)
    ap.add_argument("--end", type=float)
    ap.add_argument("--asr", default="large-v3-turbo")
    ap.add_argument("--llm", required=True, help="GGUF translation model")
    ap.add_argument("--port", type=int, default=8000)
    a = ap.parse_args()

    from khutbah.translate import Translator

    print("loading models…", flush=True)
    asr = SpeechRecognizer(a.asr)
    tr = Translator(a.llm)
    hub = CaptionHub()
    serve(hub, port=a.port)
    print(f"captions at http://0.0.0.0:{a.port}/  (overlay: /?overlay=1)", flush=True)

    work: queue.Queue = queue.Queue()
    clock0 = time.time() - a.start

    def worker():
        streak, paused = 0, False
        while True:
            u = work.get()
            t = asr.transcribe(u.audio)
            if t.suspicious or not t.text:
                streak += 1
                if streak >= SALAH_STREAK and not paused:
                    paused = True
                    hub.publish({"paused": True, "tgt_lang": "en" if t.lang == "ar" else "ar"})
                continue
            streak, paused = 0, False
            tgt = tr.translate(t.text, t.lang)
            delay = (time.time() - clock0) - u.end
            hub.publish({"src": t.text, "src_lang": t.lang, "tgt": tgt,
                         "tgt_lang": "en" if t.lang == "ar" else "ar", "start": u.start})
            m, s = divmod(int(u.start), 60)
            print(f"[{m:2d}:{s:02d}] {t.lang} +{delay:.1f}s  {t.text}\n          → {tgt}", flush=True)

    threading.Thread(target=worker, daemon=True).start()

    seg = StreamSegmenter()
    seg.t0 = a.start
    source = mic_source(a.device) if a.mic else file_source(a.file, a.start, a.end)
    try:
        for chunk in source:
            for u in seg.feed(np.asarray(chunk, np.float32)):
                work.put(u)
                if work.qsize() > 3:
                    print(f"! falling behind: {work.qsize()} sentences waiting (need a faster machine)",
                          flush=True)
        while not work.empty():
            time.sleep(0.5)
        time.sleep(2)
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
