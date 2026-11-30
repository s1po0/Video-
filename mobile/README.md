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

دروستکردن لەسەر GitHub Actions دەکرێت — هەر pushێک APK دروست دەکات و لە
**GitHub Releases** بڵاو دەکاتەوە (tag: `latest`)، بەڵام **تەنها ئەگەر keyـەکە
لە GitHub Secrets هەبێت** مۆرکراو (signed) دەبێت. بۆ دروستکردنی دەستی:

```bash
# پێویستە: JDK 17 + Android SDK
cd mobile
chmod +x gradlew
./gradlew assembleRelease
# بێ signing.properties، APKی ئیمزانەکراو دروست دەبێت.
```

## مۆرکردن / Signing (بە keyـی خۆت)

Key و passwordـەکان لە `mobile/signing.properties` وەردەگرێت، کە
**gitignoredـە و هەرگیز ناچێتە ناو GitHub**. بەم شێوەیە ئیمزا دەکەیت:

```bash
# 1) نموونەکە کۆپی بکە و دابنێ
cp mobile/signing.properties.example mobile/signing.properties

# 2) keystoreـەکە دروست بکە (یەک جار)
keytool -genkeypair -v \
  -keystore /home/you/.android/autosubtitle-release.keystore \
  -alias autosubtitle -keyalg RSA -keysize 2048 -validity 10000 \
  -storetype PKCS12 -storepass YOUR_KEYSTORE_PASS -keypass YOUR_KEY_PASS \
  -dname "CN=autosubtitle-release, OU=AutoSubtitle, O=AutoSubtitle, C=IQ"

# 3) ناوەڕۆکی signing.properties بگۆڕە بۆ ڕێگا و پاسۆکی خۆت

# 4) دروست بکە و مۆر بکە
bash mobile/build_apk.sh
# APKی مۆرکراو: mobile/app/build/outputs/apk/release/app-release.apk
```

**واز لە keystore و passwordـەکە بهێنە** — بێتایە نەتوانیت APK نوێ بکەیتەوە
لەسەر مۆبایلەکان کە ئەپەکەیان تێدا دانراوە. Android ڕەوت ناكات unless the APK
هەمان keyـی پێشتر بەکارهاتووە.

The signing key is read from `mobile/signing.properties` (gitignored, never
committed). Keep your keystore and passwords safe; Android refuses updates
unless the APK is signed with the same key. To let CI sign automatically, add
`KS_KEYSTORE_B64` (base64 of your keystore file) and `KS_PASSWORD` to the
repository Secrets — otherwise CI builds an unsigned APK and does not touch the
`latest` release.
