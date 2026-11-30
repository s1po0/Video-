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

## ڤیدیۆی درێژ — Long Videos

ڤیدیۆ درێژەکان بە شێوازی **کۆتا (chunked)** كەسەوە: دەنگی ڤیدیۆکە دەکرێتە کۆتایی
`--chunk-seconds` (بەپێی ڕێکخستن ١٠ خولەک)، هەر کۆتایهەکە بە تایبەتی دەتوێتەوە و
کاتی سەبەتایتەکان دەگۆڕێتەوە بۆ کاتی ڕێکتی ڤیدیۆکە. کۆتاکان بە یەکەوە دەتوێنەوە بە
بێ ڕەچاوکردنی ناشیرینی نیوانیان، و progress (٪) لە وێب ئەپەکەدا دەردەکەوێت.

Long videos are transcribed in **chunks** of `--chunk-seconds` seconds (default 600 =
10 min). Each chunk is transcribed separately, timestamps are offset back onto the full
timeline, and chunks merge into one seamless caption set. Progress (%) is shown in the
web UI. `--chunk-seconds 0` disables chunking.

```bash
# ڤیدیۆیەکی درێژ بەم شێوازە
python auto_subtitle.py long_video.mp4 --language ckb --chunk-seconds 600

# کۆتا بەماوەی ٣٠ چرکە
python auto_subtitle.py long_video.mp4 --chunk-seconds 30
```

| ئاڵا / Flag | واتاکە / Meaning |
|---|---|
| `-m/--model` | `tiny, base, small, medium, large, turbo` (گەورەتر = وردتر، هێواشتر) |
| `-l/--language` | کۆدی زمان (`ckb` کوردی، `en`، `ar`...) یان `auto` |
| `-f/--format` | `srt`, `vtt`, `json`, `both` |
| `--chunk-seconds` | کۆتا بەماوەی N چرکە بۆ ڤیدیۆی درێژ (0 = هەموو ڤیدیۆکە) |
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

## مۆبایل / Mobile APK

ئەپەکە دەتوانرێت بکرێت بە **APK** بۆ مۆبایل — تەنیا دەرکەیەکی WebViewـی وێب ئەپەکەیە.
Mۆاریمی transcription لەسەر کۆمپیوتەری ئێوە کار دەکات. APKی مۆرکراو بە خۆکار لە
**GitHub Releases** دروست و بڵاو دەکرێتەوە.

A mobile APK is available: it is a WebView shell for the web UI (transcription runs
on your PC/server). A signed APK is auto-built and published to GitHub Releases on
every push — see [mobile/README.md](mobile/README.md).

## پێکهاتە / Structure

```
auto_subtitle.py   # core engine + CLI (Whisper, SRT/VTT, burn/mux)
app.py             # Flask web UI
templates/         # web interface
mobile/            # Android APK project (WebView shell) + signing keystore
.github/workflows/ # GitHub Actions: build & release the APK
requirements.txt
```
