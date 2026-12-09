"""Arabic <-> English translation with a small local language model (llama.cpp)."""
from __future__ import annotations

import os
import re
from collections import deque

NAMES = {"ar": "Arabic", "en": "English"}

ARABIC = re.compile(r"[\u0600-\u06FF\u0750-\u077F\uFB50-\uFDFF\uFE70-\uFEFF]")
LATIN = re.compile(r"[A-Za-z]")
CJK = re.compile(r"[\u3040-\u30FF\u3400-\u9FFF\uAC00-\uD7AF\u0400-\u04FF]")  # + Cyrillic
NOTE = re.compile(r"\s*\((?:note|translation)[^)]*\)?.*$|\s*(?:note|translation)\s*:.*$", re.I | re.S)


def clean(reply: str) -> str:
    reply = re.sub(r"<think>.*?</think>", "", reply, flags=re.S)
    reply = NOTE.sub("", reply).strip()
    return reply.strip('"“”«» ').strip()


def looks_valid(out: str, src_text: str, tgt: str) -> bool:
    """Catch the failure modes we saw: wrong script, CJK, run-on repetition, commentary."""
    if not out or CJK.search(out):
        return False
    ar, la = len(ARABIC.findall(out)), len(LATIN.findall(out))
    letters = ar + la or 1
    if tgt == "ar" and (ar / letters < 0.85 or re.search(r"[A-Za-z]{2,}", out)):
        return False  # Arabic captions must not contain Latin words (e.g. "يزيدهonor")
    if tgt == "en" and la / letters < 0.85:
        return False
    if len(out) > 3 * len(src_text) + 40:
        return False
    words = out.split()
    if len(words) >= 8 and len(set(words)) / len(words) < 0.4:  # stuck repeating
        return False
    return True

SYSTEM = {
    "en": (
        "You are a live interpreter at a masjid during the Friday khutbah. "
        "Translate the Imam's latest Arabic sentence into natural, dignified English. "
        "His Arabic mixes Modern Standard Arabic with Levantine colloquial speech. "
        "Keep 'Allah' as 'Allah'; write 'the Prophet ﷺ' for رسول الله / النبي; keep common terms "
        "like iman, sabr, sahabah, du'a, jannah, akhirah in transliteration. "
        "If the sentence is a Qur'an verse or du'a, translate its meaning faithfully. "
        "The sentence may be a fragment: translate only what is there, do not complete it. "
        "If it is a question, translate the question; never answer it. "
        "Output only the English translation, nothing else."
    ),
    "ar": (
        "أنت مترجم فوري في المسجد أثناء خطبة الجمعة. "
        "ترجم الجملة الأخيرة التي قالها الإمام بالإنجليزية إلى عربية فصحى واضحة وسهلة. "
        "قد تكون الجملة ناقصة: ترجم ما قيل فقط ولا تكملها ولا تضف شيئًا من عندك. "
        "إذا كانت الجملة سؤالًا فترجم السؤال نفسه ولا تجب عنه أبدًا. "
        "اكتب الترجمة العربية فقط دون أي إضافة."
    ),
}


class Translator:
    def __init__(self, model_path: str, n_threads: int | None = None, n_gpu_layers: int = -1):
        from llama_cpp import Llama

        self.llm = Llama(
            model_path=model_path,
            n_ctx=2048,
            n_threads=n_threads,
            n_gpu_layers=n_gpu_layers,
            verbose=False,
        )
        self.context: deque[str] = deque(maxlen=2)  # previous source sentences
        # Qwen3 "thinks" out loud by default; switch that off for speed.
        self.no_think = "qwen3" in os.path.basename(model_path).lower()

    def _ask(self, text: str, tgt: str, with_context: bool) -> str:
        # Earlier sentences go in the system message as background, so the model
        # never mistakes them for the text to translate.
        system = SYSTEM[tgt]
        if with_context and self.context:
            system += "\n\nWhat the Imam said just before (background only):\n" + "\n".join(self.context)
        user = text + (" /no_think" if self.no_think else "")
        out = self.llm.create_chat_completion(
            messages=[{"role": "system", "content": system}, {"role": "user", "content": user}],
            temperature=0.0,
            repeat_penalty=1.1,
            max_tokens=min(400, 30 + len(text) * 2),
        )
        return clean(out["choices"][0]["message"]["content"])

    def translate(self, text: str, src: str) -> str:
        """Translate into the other language; returns "" rather than garbage."""
        tgt = "en" if src == "ar" else "ar"
        out = self._ask(text, tgt, with_context=True)
        if not looks_valid(out, text, tgt):
            out = self._ask(text, tgt, with_context=False)
            if not looks_valid(out, text, tgt):
                out = ""
        self.context.append(text)
        return out
