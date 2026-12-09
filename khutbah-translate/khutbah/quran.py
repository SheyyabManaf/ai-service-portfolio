"""Recognise Qur'an quotations in a sentence and return the verified verse.

Machine translation must never paraphrase the Qur'an. When the Imam quotes a
verse — in Arabic or in English — we look it up and show:
  - Arabic quote  -> Saheeh International English, with the reference
  - English quote -> the Arabic verse (Uthmani script), with the reference

Data (not committed; see README): Tanzil text + Saheeh International from
the QuranLab corpus on Hugging Face, in data/quran/*.parquet.
"""
from __future__ import annotations

import os
import re
from collections import Counter, defaultdict
from dataclasses import dataclass

from rapidfuzz import fuzz

DATA = os.path.join(os.path.dirname(__file__), "..", "data", "quran")

_DIACRITICS = re.compile(r"[ؐ-ًؚ-ٰٟۖ-ۭـ]")


def norm_ar(s: str) -> str:
    s = _DIACRITICS.sub("", s)
    s = re.sub("[إأآٱا]", "ا", s)
    s = s.replace("ى", "ي").replace("ة", "ه").replace("ؤ", "و").replace("ئ", "ي").replace("ء", "")
    s = re.sub(r"[^ء-ي ]", " ", s)
    return re.sub(r"\s+", " ", s).strip()


_EN_STOP = {"the", "and", "of", "to", "a", "in", "is", "who", "those", "you", "that", "it", "for"}


def norm_en(s: str) -> str:
    s = s.lower().replace("zakāh", "zakah").replace("zakat", "zakah")
    s = re.sub(r"\[[^\]]*\]", " ", s)  # Saheeh's bracketed insertions
    s = re.sub(r"[^a-z ]", " ", s)
    return re.sub(r"\s+", " ", s).strip()


@dataclass
class VerseMatch:
    key: str  # "22:41"
    surah_name: str
    score: float  # 0-100 fuzzy similarity of the quoted part
    coverage: float  # share of the verse that was quoted
    share: float  # share of the sentence that is Qur'an (vs. the Imam's own words)
    arabic: str  # Uthmani text of the whole verse
    english: str  # Saheeh International

    @property
    def label(self) -> str:
        return f"Qur'an {self.key} ({self.surah_name})"


class QuranIndex:
    def __init__(self, data_dir: str = DATA):
        import pyarrow.parquet as pq

        def load(name):
            return pq.read_table(os.path.join(data_dir, f"{name}.parquet"),
                                 columns=["verse_key", "surah_name_en", "text"]).to_pylist()

        simple, uthmani, saheeh = load("arabic-simple-clean"), load("arabic-uthmani"), load("en-saheeh")
        self.verses = []
        for s, u, e in zip(simple, uthmani, saheeh):
            assert s["verse_key"] == u["verse_key"] == e["verse_key"]
            self.verses.append({
                "key": s["verse_key"], "name": s["surah_name_en"], "uthmani": u["text"],
                "saheeh": e["text"], "ar": norm_ar(s["text"]).split(), "en": norm_en(e["text"]).split(),
            })
        self.index = {"ar": self._build("ar"), "en": self._build("en")}

    def _build(self, lang: str) -> dict[tuple, set[int]]:
        idx: dict[tuple, set[int]] = defaultdict(set)
        for i, v in enumerate(self.verses):
            w = v[lang]
            for j in range(len(w) - 2):
                idx[tuple(w[j : j + 3])].add(i)
        return idx

    def match(self, text: str, lang: str, min_words: int = 4, recent: tuple[str, ...] = ()) -> VerseMatch | None:
        """Best verse quoted in `text`, or None. Tuned to prefer missing a quote over a false one.

        `recent`: verse keys quoted in the last few sentences. A phrase that occurs in
        several verses ("enjoin what is right…") is attributed to the one being quoted.
        """
        words = (norm_ar(text) if lang == "ar" else norm_en(text)).split()
        if len(words) < min_words:
            return None
        hits: Counter = Counter()
        for j in range(len(words) - 2):
            for i in self.index[lang].get(tuple(words[j : j + 3]), ()):
                hits[i] += 1
        if not hits:
            return None
        best = None
        for i, n in hits.most_common(10):
            if n < 2:  # need at least two shared 3-word phrases
                break
            vw = self.verses[i][lang]
            quote = " ".join(words)
            verse = " ".join(vw)
            # How well the quoted words line up with some part of the verse (or vice versa).
            score = fuzz.partial_ratio(quote, verse) if len(quote) < len(verse) else fuzz.partial_ratio(verse, quote)
            content = [w for w in words if lang == "ar" or w not in _EN_STOP]
            shared = sum(1 for w in set(content) if w in set(vw))
            if shared < min_words:
                continue
            coverage = min(1.0, shared / max(1, len(set(w for w in vw if lang == "ar" or w not in _EN_STOP))))
            share = shared / max(1, len(set(content)))
            v = self.verses[i]
            rank = (score, v["key"] in recent, coverage)
            if score >= (85 if lang == "ar" else 80) and (best is None or rank > best[0]):
                best = (rank, VerseMatch(v["key"], v["name"], round(score, 1), round(coverage, 2),
                                         round(share, 2), v["uthmani"], v["saheeh"]))
        return best[1] if best else None
