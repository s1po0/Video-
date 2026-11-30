# Auto Subtitle — Mobil APK

ئەم APKـە **دەرکەیەکی وێب (WebView)**ـە بۆ وێب ئەپەکە (`app.py`). مۆاریمی ترانskription
(Whisper + ffmpeg) لەسەر **کۆمپیوتەری ئێوە یان هۆستێک** کار دەکات، و مۆبایلەکە تەنیا
ڕووکاری وێبەکە پیشان دەدات.

This APK is a WebView shell for the web UI (`app.py`). The transcription engine
(Whisper + ffmpeg) runs on your PC/server; the phone only displays the web UI.

## بەکارهێنانی / Usage

1. **سەرچاوەکە ڕاژە بکە** — لە کۆمپیوتەرەکەت:
   ```bash
   pip install -r requirements.txt
   sudo apt install ffmpeg
   python app.py        # -> http://0.0.0.0:5000
   ```
2. **ئادریسی سەرچاوە لە ناو APKـدا دابنێ** — لە ناو ئەپەکە، لە menu (⚙) →
   **Server URL**، ئادریسی کۆمپیوتەرەکەت بنووسە: `http://192.168.x.x:5000`
   (فەرمووە لەسەر هەمان WiFi/LAN).
3. ڤیدیۆ باربکە و سەبەتایتەکان دروست بکە — وەک وێب ئەپەکە.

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

The keystore lives at `keystore/keystore.p12`. Keep it and its password safe —
Android refuses updates unless the APK is signed with the same key.
