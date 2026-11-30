# Khutbah Live Translation (pilot)

Live two-way captions for the Friday khutbah: when the Imam speaks Arabic the
screens show English, when he switches to English they show Arabic. Runs on a
local computer at the masjid — no internet needed (cloud / multi-masjid later).

```
mixer audio → sentence splitter (pauses) → Arabic/English detection
           → Whisper speech-to-text → Qur'an lookup ─┬─ verse quoted?  show the verified verse + reference
                                                     └─ otherwise      local LLM translation (with safety checks)
           → caption server → phones (QR / Wi‑Fi) and screens (OBS overlay)
```

## Run it

    pip install faster-whisper llama-cpp-python rapidfuzz pyarrow   # + sounddevice for a real mic
    # rehearsal with a recorded khutbah, at real speed:
    python tools/live.py --file data/raw/3523060641363828.wav --start 300 --llm models/Qwen3-14B-Q4_K_M.gguf
    # live from the sound system:
    python tools/live.py --mic --llm models/Qwen3-14B-Q4_K_M.gguf

- Phones: `http://<computer-ip>:8000/` — scrolling captions with the original underneath.
- Screens: in OBS add a Browser Source `http://localhost:8000/?overlay=1` over the camera feed.

### Models
| Part | Model | Notes |
|---|---|---|
| Speech-to-text | Whisper `large-v3-turbo` (faster-whisper) | downloaded automatically |
| Translation | `unsloth/Qwen3-14B-GGUF` → `Qwen3-14B-Q4_K_M.gguf` | best of 5 tested; needs a GPU with ~12–16 GB for live speed |

### Qur'an data (not committed)
Tanzil Qur'an text (CC BY 3.0) and Saheeh International (© Noor International, reference
use with attribution — get permission before any commercial use), from the QuranLab corpus:

    for c in arabic-simple-clean arabic-uthmani en-saheeh; do
      curl -L -o data/quran/$c.parquet \
        "https://huggingface.co/datasets/quranlab/quran/resolve/main/$c/train-00000-of-00001.parquet"
    done

## Test data
Four public "Jummah Dars and Khutbah" recordings from the pilot masjid's Facebook page.
Audio is not committed; re-download with:

    for v in 1473150774969551 1888643862155193 3523060641363828 1799254781124855; do
      yt-dlp -f "ba/b" -x --audio-format wav --postprocessor-args "-ar 16000 -ac 1" \
        -o "data/raw/%(id)s.%(ext)s" "https://www.facebook.com/watch/?v=$v"
    done

| id | date | length | language |
|---|---|---|---|
| 1473150774969551 | 2026-11-27 | 28 min | English talk; Arabic du'a 21:20–22:00; salah from ~23:30 |
| 1888643862155193 | 2026-11-27 | 43 min | Arabic throughout |
| 3523060641363828 | 2026-11-20 | 36 min | Arabic throughout |
| 1799254781124855 | 2026-11-06 | 41 min | Arabic, switching to English ~35:15 |

## Tools
- `tools/live.py` – the live service (mic or real-time file replay) + caption server
- `tools/simulate.py` – replay a recording through the pipeline and measure caption delay (`data/sim/`)
- `tools/compare_mt.py` – side-by-side translation comparison of models (`data/mt/`)
- `tools/langmap.py` – Arabic/English timeline of a recording (`data/langmap/`)
- `tools/transcribe.py` – offline full-context transcript, the "best case" reference (`data/ref/`)

In the cloud dev environment set `HF_HUB_DISABLE_XET=1` for downloads and
`HF_HUB_OFFLINE=1` once models are cached.

## Findings so far
- Whisper large-v3-turbo transcribes the Imam's Arabic very accurately (minor name/spelling slips).
- The Imam mixes Fusha with Levantine colloquial — the translator must handle dialect.
- Translation: Qwen3 14B is the best of five local models (3B–14B); smaller models invent text or
  output the wrong language. A safety check rejects bad output (wrong script, CJK, run-on repetition)
  and shows nothing rather than garbage.
- Qur'an quotes are looked up, not translated: 6/6 test quotes found (Arabic and English), no false
  matches on 93 ordinary sentences, < 1 ms per sentence.
- Captions continue through salah (by request); garbage lines (repeated phrases) are hidden.
- On a 4-core CPU (no GPU) everything runs far slower than real time: a GPU is needed for live use.
