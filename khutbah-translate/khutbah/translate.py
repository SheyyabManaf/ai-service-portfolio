"""Arabic <-> English translation with a small local language model (llama.cpp)."""
from __future__ import annotations

import os
import re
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
        "إذا كانت الجملة ترجمة لآية قرآنية أو حديث معروف، فاكتب النص العربي الأصلي إن كنت متأكدًا منه. "
        "قد تكون الجملة ناقصة: ترجم ما قيل فقط ولا تكملها ولا تضف شيئًا من عندك. "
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

    def translate(self, text: str, src: str) -> str:
        tgt = "en" if src == "ar" else "ar"
        # Earlier sentences go in the system message as background, so the model
        # never mistakes them for the text to translate.
        system = SYSTEM[tgt]
        if self.context:
            system += "\n\nWhat the Imam said just before (background only):\n" + "\n".join(self.context)
        user = text + (" /no_think" if self.no_think else "")
        out = self.llm.create_chat_completion(
            messages=[{"role": "system", "content": system}, {"role": "user", "content": user}],
            temperature=0.0,
            max_tokens=min(400, 20 + len(text) * 2),
        )
        self.context.append(text)
        reply = out["choices"][0]["message"]["content"]
        return re.sub(r"<think>.*?</think>", "", reply, flags=re.S).strip()
