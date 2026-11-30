# Khutbah Live Translation (pilot)

Live Arabic → English captions for the Friday khutbah, running on a local machine
(cloud/multi-masjid service later).

Pipeline: mixer audio → Whisper speech-to-text → local translation model → captions
on the screens (OBS overlay) and on phones over local Wi‑Fi.

## Test data
Four public "Jummah Dars and Khutbah" recordings from the pilot masjid's Facebook page.
Audio is not committed; re-download with:

    pip install yt-dlp faster-whisper
    for v in 1473150774969551 1888643862155193 3523060641363828 1799254781124855; do
      yt-dlp -f "ba/b" -x --audio-format wav --postprocessor-args "-ar 16000 -ac 1" \
        -o "data/raw/%(id)s.%(ext)s" "https://www.facebook.com/watch/?v=$v"
    done

| id | date | length | language |
|---|---|---|---|
| 1473150774969551 | 2026-11-27 | 28 min | English talk; Arabic du'a 21:20–22:00; salah from ~23:30 |
| 1888643862155193 | 2026-11-27 | 43 min | Arabic throughout |
| 3523060641363828 | 2026-11-20 | 36 min | Arabic throughout |
| 1799254781124855 | 2026-11-06 | 41 min | Arabic throughout (brief English at 18:00, 37:00, 38:00) |

## Tools
- `tools/langmap.py` – Arabic/English timeline of a recording (`data/langmap/`)
- `tools/transcribe.py` – offline full-context transcript, the "best case" reference (`data/ref/`)

Set `HF_HUB_DISABLE_XET=1` when downloading models in the cloud dev environment.

## Findings so far
- Whisper large-v3-turbo transcribes the Imam's Arabic very accurately (minor name/spelling slips).
- The Imam mixes Fusha with Levantine colloquial — the translator must handle dialect.
- During salah Whisper hallucinates repeated phrases → the live system must detect recitation and pause captions.
- On a 4-core CPU (no GPU) large-v3-turbo runs ~1–2× real time: a GPU is needed for live use.
