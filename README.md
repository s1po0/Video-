# Auto Subtitle — سەبەتایتی خۆکار

دروستکەری سەبەتایتی خۆکار بە شێوازی **YouTube Auto Captions** — دەنگی ڤیدیۆ دەگۆڕێت بۆ سەبەتایت بە بەکارهێنانی **OpenAI Whisper AI** (پشتیوانی لە ٩٩ زمان، لەوانە **کوردی سۆرانی**).

A YouTube-style auto caption generator: turns video/audio speech into SRT/VTT subtitles using Whisper AI (99 languages, incl. Kurdish Sorani).

## چۆن کار دەکات؟ / How it works

1. دەنگی ڤیدیۆ دەردەهێنرێت (ffmpeg)
2. دەق لە دەنگ دروست دەکرێت بە Whisper AI
3. سەبەتایتەکان بە ستایلی یوتیوب ڕێکدەخرێن (٢ دێڕ، ٤٢ پیت/دێڕ، ١–٧ چرکە)
4. فایلەکانی SRT / VTT / JSON دروست دەبن — یان دەسووتێنرێنە ناو ڤیدیۆکە

## دامەزراندن / Install

```bash
pip install -r requirements.txt     # Flask + faster-whisper
sudo apt install ffmpeg             # Ubuntu/Debian (or: brew install ffmpeg)
```

## بەکارهێنان — CLI

```bash
# بنەڕەتی — auto-detect language
python auto_subtitle.py video.mp4

# کوردی سۆرانی بە مۆدێلی باشتر
python auto_subtitle.py video.mp4 --language ckb --model small

# تەنها VTT + سووتاندن ناو ڤیدیۆ
python auto_subtitle.py video.mp4 --format vtt --burn

# تێکەڵکردنی سەبەتایت وەک تراکێکی ناو ڤیدیۆ
python auto_subtitle.py video.mp4 --mux

# نەخشە — بێ مۆدێل، بۆ تاقیکردنەوە
python auto_subtitle.py --demo --duration 60
```

| ئاڵا / Flag | واتاکە / Meaning |
|---|---|
| `-m/--model` | `tiny, base, small, medium, large, turbo` (گەورەتر = وردتر، هێواشتر) |
| `-l/--language` | کۆدی زمان (`ckb` کوردی، `en`، `ar`...) یان `auto` |
| `-f/--format` | `srt`, `vtt`, `json`, `both` |
| `--burn` | سووتاندنی سەبەتایت ناو ڤیدیۆ (hard subtitle) |
| `--mux` | تێکەڵکردن وەک تراکی سەبەتایت (soft subtitle) |
| `--demo` | نەخشە بێ مۆدێلی AI |

## بەکارهێنان — وێب ئاپ / Web UI

```bash
python app.py
# پاشان: http://127.0.0.1:5000
```

ڤیدیۆ باربکە → زمان و مۆدێل هەڵبژێرە → سەبەتایتەکان بە زیندوویی لەسەر ڤیدیۆ دەبینیت (وەک یوتیوب) → SRT/VTT داگرە.

## بۆ یوتیوب / Upload to YouTube

1. ڤیدیۆکەت لە YouTube Studio باربکە
2. **Subtitles** ← **Add language** ← **Upload file** ← فایلی `.srt` یان `.vtt` هەڵبژێرە

## پێکهاتە / Structure

```
auto_subtitle.py   # core engine + CLI (Whisper, SRT/VTT, burn/mux)
app.py             # Flask web UI
templates/         # web interface
requirements.txt
```
