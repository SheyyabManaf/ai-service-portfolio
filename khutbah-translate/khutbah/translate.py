"""Arabic <-> English translation with a small local language model (llama.cpp)."""
from __future__ import annotations

from collections import deque

NAMES = {"ar": "Arabic", "en": "English"}

SYSTEM = {
    "en": (
        "You are a live interpreter at a masjid during the Friday khutbah. "
        "Translate the Imam's latest Arabic sentence into natural, dignified English. "
        "His Arabic mixes Modern Standard Arabic with Levantine colloquial speech. "
        "Keep 'Allah' as 'Allah'; write 'the Prophet ﷺ' for رسول الله / النبي; keep common terms "
        "like iman, sabr, sahabah, du'a, jannah, akhirah in transliteration. "
        "If the sentence is a Qur'an verse or du'a, translate its meaning faithfully. "
        "The sentence may be a fragment: translate only what is there, do not complete it. "
        "Output only the English translation, nothing else."
    ),
    "ar": (
        "أنت مترجم فوري في المسجد أثناء خطبة الجمعة. "
        "ترجم الجملة الأخيرة التي قالها الإمام بالإنجليزية إلى عربية فصحى واضحة وسهلة. "
        "قد تكون الجملة ناقصة: ترجم ما قيل فقط ولا تكملها. "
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

    def translate(self, text: str, src: str) -> str:
        tgt = "en" if src == "ar" else "ar"
        user = text
        if self.context:
            prev = "\n".join(self.context)
            user = f"(Previous sentences, for context only — do not translate:)\n{prev}\n\n(Translate this:)\n{text}"
        out = self.llm.create_chat_completion(
            messages=[{"role": "system", "content": SYSTEM[tgt]}, {"role": "user", "content": user}],
            temperature=0.0,
            max_tokens=min(400, 20 + len(text) * 2),
        )
        self.context.append(text)
        return out["choices"][0]["message"]["content"].strip()
