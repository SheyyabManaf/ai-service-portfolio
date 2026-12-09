"""Turn one transcribed sentence into a caption: Qur'an lookup first, then translation."""
from __future__ import annotations

from collections import deque

from .quran import QuranIndex
from .translate import Translator


class Captioner:
    def __init__(self, translator: Translator | None, quran: QuranIndex | None):
        self.tr = translator
        self.quran = quran
        self.recent: deque[str] = deque(maxlen=3)  # verse keys quoted lately
        self.shown: deque[tuple[str, str]] = deque(maxlen=3)  # (verse key, caption language) on screen

    def caption(self, text: str, lang: str) -> dict | None:
        """Caption dict for the screens, or None if there's nothing new to show."""
        tgt_lang = "en" if lang == "ar" else "ar"
        m = self.quran.match(text, lang, recent=tuple(self.recent)) if self.quran else None
        cap = {"src": text, "src_lang": lang, "tgt_lang": tgt_lang, "ref": None, "source": "mt"}
        if m and m.share >= 0.6:
            # The sentence is (mostly) a Qur'an quote: show the verified verse, never a paraphrase.
            if (m.key, tgt_lang) in self.shown:
                self.recent.append(m.key)
                return None  # same verse quoted in pieces: it's already on screen in this language
            self.shown.append((m.key, tgt_lang))
            cap.update(tgt=m.english if lang == "ar" else m.arabic, ref=m.label, source="quran")
            if self.tr:
                self.tr.context.append(text)
        else:
            cap["tgt"] = self.tr.translate(text, lang) if self.tr else ""
            if m:  # a short quote inside the Imam's own words: translate, but cite it
                cap["ref"] = m.label
        if m:
            self.recent.append(m.key)
        return cap
