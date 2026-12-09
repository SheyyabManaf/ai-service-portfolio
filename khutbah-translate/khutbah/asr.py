"""Speech-to-text with per-sentence Arabic/English detection."""
from __future__ import annotations

from dataclasses import dataclass

import numpy as np
from faster_whisper import WhisperModel

LANGS = ("ar", "en")

# Phrases the Imam uses often; nudges Whisper toward correct spelling.
ARABIC_HINTS = "بسم الله الرحمن الرحيم. الحمد لله رب العالمين. صلى الله عليه وسلم. أيها الإخوة. رضي الله عنه."


@dataclass
class Transcript:
    lang: str
    lang_p: float  # confidence of ar-vs-en decision (0.5 – 1.0)
    text: str
    suspicious: bool  # looks like a hallucination (e.g. repeated phrase); hidden from screens


class SpeechRecognizer:
    def __init__(self, model: str = "large-v3-turbo", device: str = "auto", compute_type: str = "int8"):
        self.model = WhisperModel(model, device=device, compute_type=compute_type)
        self.lang = "ar"  # khutbah usually opens in Arabic
        # Separate context per language, so English context never pushes Arabic
        # speech into Latin transliteration (and vice versa).
        self.history: dict[str, list[str]] = {"ar": [], "en": []}

    def detect(self, audio: np.ndarray) -> tuple[str, float]:
        """Arabic or English for this sentence, with hysteresis so we don't flap.

        Whisper sometimes labels the Imam's Arabic as Urdu/Persian; we only compare
        the two languages we actually expect.
        """
        _, _, probs = self.model.detect_language(audio)
        p = dict(probs)
        ar, en = p.get("ar", 0.0), p.get("en", 0.0)
        total = ar + en or 1.0
        best = "ar" if ar >= en else "en"
        conf = max(ar, en) / total
        duration = len(audio) / 16000
        # Short fragments ("Allahu akbar", "ameen") keep the current language
        # unless the evidence is overwhelming.
        needed = 0.9 if duration < 2.0 else 0.7
        if best != self.lang and conf >= needed:
            self.lang = best
        return self.lang, round(conf if best == self.lang else 1 - conf, 2)

    def transcribe(self, audio: np.ndarray) -> Transcript:
        lang, conf = self.detect(audio)
        hist = self.history[lang]
        prompt = " ".join(hist[-2:]) or (ARABIC_HINTS if lang == "ar" else None)
        segs, _ = self.model.transcribe(
            audio,
            language=lang,
            beam_size=5,
            initial_prompt=prompt,
            condition_on_previous_text=False,
            vad_filter=False,  # already segmented
        )
        segs = list(segs)
        text = " ".join(s.text.strip() for s in segs).strip()
        suspicious = (
            not text
            or any(s.compression_ratio > 2.4 for s in segs)
            or (len(hist) >= 2 and text == hist[-1] == hist[-2])
            or all(s.no_speech_prob > 0.6 for s in segs)
        )
        if text and not suspicious:
            hist.append(text)
        return Transcript(lang, conf, text, suspicious)
