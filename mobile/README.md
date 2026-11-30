# Auto Subtitle — Mobil APK

ئەم APKـە **ڕووکاری ڕاستەقینەی Android** (native)ـە. سەرچاوەکە (Flask backend و
Whisper + ffmpeg) لەسەر کۆمپیوتەر یان هۆست کار دەکات، و ئەپەکە تەنیا clientـەکەیە:
بەکارهێنان، upload، progress، ڕێزبەندی سەبتایتەکان، داگرتن و playback.

This is a **native Android client** for the Auto Subtitle backend. The server
(Flask + Whisper + ffmpeg) runs on your PC or host; the app handles the UI:
upload, progress, caption list, downloads, and playback.

## بەکارهێنانی / Usage

1. **سەرچاوەکە ڕاژە بکە** — لە کۆمپیوتەرەکەت:
   ```bash
   pip install -r requirements.txt
   sudo apt install ffmpeg
   python app.py        # -> http://0.0.0.0:5000
   ```
2. **ئادریسی سەرچاوە لە ناو ئەپەکە دابنێ** — لە سەرەتای ئەپەکە، لە خاناتی
   «ئادریسی سەرچاوە»، ئادریسی کۆمپیوتەرەکەت بنووسە: `http://192.168.x.x:5000`
   (فەرمووە لەسەر هەمان WiFi/LAN).
3. ڤیدیۆ هەڵبژێرە → دوخەکانی بگۆڕە → **دروستکردن**. progress دەبینیت،
   سەبەتایتەکان لە لیستدا دەبن، دواتر **داگرتن** (SRT/VTT/JSON) و **بینینی ڤیدیۆ**.

## تێکەڵ / Features

- هەڵبژاردنی ڤیدیۆ/دەنگ لە مۆبایل (Storage Access Framework)
- هەڵبژاردنی زمان، مۆدێل، فۆرمات، بڕی کۆتا
- ناوەڕۆکی live progress
- لیستی سەبتایتەکان (دەکرێت بچیتە سەر ڤیدیۆ)
- داگرتنی SRT/VTT/JSON
- playbackی ڤیدیۆ بە سەبتایت لەسەر screen

## دروستکردن / Build

دروستکردن لەسەر GitHub Actions دەکرێت — هەر pushێک APKی مۆرکراو دروست دەکات و
لە **GitHub Releases** بڵاو دەکاتەوە (tag: `latest`). بۆ دروستکردنی دەستی:

```bash
# پێویستە: JDK 17 + Android SDK
cd mobile
chmod +x gradlew
KS_PASSWORD=autosub ./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

## مۆرکردن / Signing

Keystore لە `keystore/keystore.p12` (PKCS12, password `autosub`, alias `autosubtitle`).
بە `keystore/gen_keystore.sh` دروست دەکرێت. **واز لە keystore و passwordـەکە بهێنە**
— بێتایە نەتوانیت APK نوێ بکەیتەوە لەسەر مۆبایلەکان کە ئەپەکەیان تێدا دانراوە.

The keystore lives at `keystore/keystore.p12`. Keep it and its password safe,
Android refuses updates unless the APK is signed with the same key.
