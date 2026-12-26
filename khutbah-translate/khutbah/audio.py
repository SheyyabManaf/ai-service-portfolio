"""Audio loading and sentence-level segmentation (split at the speaker's pauses)."""
from __future__ import annotations

import wave
from dataclasses import dataclass

import numpy as np
from faster_whisper.vad import VadOptions, get_speech_timestamps

SR = 16000


def load_wav(path: str, start: float = 0, end: float | None = None) -> np.ndarray:
    """Read a 16 kHz mono 16-bit WAV as float32 in [-1, 1]."""
    with wave.open(path) as w:
        if w.getframerate() != SR or w.getnchannels() != 1:
            raise ValueError(f"{path}: expected 16 kHz mono WAV")
        w.setpos(int(start * SR))
        stop = int(end * SR) if end is not None else w.getnframes()
        frames = w.readframes(max(0, stop - int(start * SR)))
    return np.frombuffer(frames, np.int16).astype(np.float32) / 32768


@dataclass
class Utterance:
    start: float  # seconds from the start of the recording
    end: float
    audio: np.ndarray


def split_utterances(
    audio: np.ndarray,
    offset: float = 0.0,
    min_silence_ms: int = 600,
    max_len_s: float = 12.0,
    min_len_s: float = 2.5,
) -> list[Utterance]:
    """Cut speech into sentence-sized pieces at pauses (Silero VAD).

    `max_len_s` caps how long the Imam can talk before we force a caption, which
    bounds the delay on long, unbroken sentences.
    """
    opts = VadOptions(
        min_silence_duration_ms=min_silence_ms,
        max_speech_duration_s=max_len_s,
        speech_pad_ms=300,
    )
    spans: list[list[int]] = []
    for ts in get_speech_timestamps(audio, opts):
        s, e = ts["start"], ts["end"]
        # Join a short piece onto the previous one when the gap is small: a short
        # fragment on its own loses context and words at its edges.
        if spans and (
            (spans[-1][1] - spans[-1][0]) < min_len_s * SR or (e - s) < min_len_s * SR
        ) and s - spans[-1][1] < SR and (e - spans[-1][0]) <= max_len_s * SR:
            spans[-1][1] = e
        else:
            spans.append([s, e])
    return [
        Utterance(offset + s / SR, offset + e / SR, audio[s:e])
        for s, e in spans
        if e - s >= int(0.4 * SR)  # coughs, clicks
    ]


class StreamSegmenter:
    """Live version of `split_utterances`: feed audio as it arrives, get sentences out.

    A sentence is released once the speaker pauses (600 ms), or when it reaches
    `max_len_s` so a long unbroken passage still produces captions.
    """

    def __init__(self, min_silence_ms: int = 600, max_len_s: float = 12.0, min_len_s: float = 2.5):
        self.opts = VadOptions(
            min_silence_duration_ms=min_silence_ms, max_speech_duration_s=max_len_s, speech_pad_ms=300
        )
        self.pause = int(min_silence_ms / 1000 * SR)
        self.max_len = int(max_len_s * SR)
        self.min_len = int(min_len_s * SR)
        self.buf = np.zeros(0, np.float32)
        self.t0 = 0.0  # recording time of buf[0]

    def feed(self, chunk: np.ndarray) -> list[Utterance]:
        self.buf = np.concatenate([self.buf, chunk])
        spans = [[t["start"], t["end"]] for t in get_speech_timestamps(self.buf, self.opts)]
        if not spans:
            if len(self.buf) > SR:
                self._drop(len(self.buf) - SR // 2)  # only silence so far: keep a short tail
            return []
        # A span followed by another span is finished: the VAD already saw a pause.
        # The last span is finished once the trailing silence (beyond padding) is long enough.
        last_done = len(self.buf) - spans[-1][1] >= self.pause // 2
        done = spans if last_done else spans[:-1]
        # Join short pieces with their neighbour, as the offline splitter does.
        merged: list[list[int]] = []
        for s, e in done:
            if merged and ((merged[-1][1] - merged[-1][0]) < self.min_len or (e - s) < self.min_len) \
                    and e - merged[-1][0] <= self.max_len:
                merged[-1][1] = e
            else:
                merged.append([s, e])
        # Hold back a trailing short piece briefly (≤1.5 s) in case the next words join it.
        if merged and not last_done and merged[-1][1] - merged[-1][0] < self.min_len \
                and len(self.buf) - merged[-1][1] < int(1.5 * SR):
            merged.pop()
        out = [
            Utterance(self.t0 + s / SR, self.t0 + e / SR, self.buf[s:e].copy())
            for s, e in merged
            if e - s >= int(0.4 * SR)
        ]
        if merged:
            self._drop(merged[-1][1])
        return out

    def _drop(self, n: int) -> None:
        self.buf = self.buf[n:]
        self.t0 += n / SR
