# Auto Subtitle · ژێرنووسی خۆکار

**ئەپی ئەندرۆید، بێ پێویستی بە سێرڤەر.** قسەکانی ڤیدیۆ/دەنگ دەکاتە ژێرنووس بە
هەمان زمان، بێ وەرگێڕان و بێ بارکردنی ڤیدیۆ.

## واژۆی جێگیر بۆ نوێکردنەوەکان — 3.5.1

CI ئێستا بۆ بەرهەمی **autosubtitle-signed-apk** هەمان کلیلی خاوەنەکە لە
`KS_KEYSTORE_B64` و `KS_PASSWORD` بەکاردەهێنێت، نەک کلیلی debugی کاتی.
[داگرتنی APKی واژۆکراوی 3.5.1](https://github.com/s1po0/Video-/actions/runs/47167044570/artifacts/15756911841)
— ZIPـەکە بکەرەوە و `autosubtitle-release.apk` دامەزرێنە.
واژۆ و دامەزراندنەوە بەبێ سڕینەوەی داتا لە Android API 35 تاقی کرانەوە.
بەستەری خوارەوە بەرهەمی debugی کۆنی 3.5ـە؛ بۆ نوێکردنەوە بەکاری مەهێنە.
بۆ گواستنەوە لە debug بۆ release، لەوانەیە تەنها جارێکی کۆتایی پێویست بە
سڕینەوە بێت؛ پێشتر دەرئەنجامە گرنگەکان هەناردە بکە.
[ڕێنمایی پاراستنی کلیلی واژۆ و نوێکردنەوە](mobile/SIGNING.md).

## داگرتنی APKی سەربەخۆی 3.5 (debugی کۆن)

[داگرتنی autosubtitle-debug-apk](https://github.com/s1po0/Video-/actions/runs/47155935382/artifacts/15751852659)

ZIPـەکە بکەرەوە و `app-debug.apk` دامەزرێنە. Android 8+ و 64-bit پێویستە. ئەمە
وەشانی بێ‌سێرڤەرە؛ یەکەم جار مۆدێل دادەگرێت. [Build و تاقیکردنەوەی دەنگی ڕاستەقینە
لە ئەندرۆیدی ئۆفلاین سەرکەوتوون](https://github.com/s1po0/Video-/actions/runs/47155935382).

### نوێ لە 3.5: Turbo

- **Turbo** بۆ کارە نوێکان چالاکە: بەشی ٢٠ چرکەیی، contextی گونجاو بە درێژی دەنگ
  و بێ دووبارەهەوڵدانەوەی دەق. ڕەنگە وردی دەق/کات کەمتر بێت؛ بۆ باری ئاسایی ناچالاکی بکە.
- بۆ هەمان **٤٤ چرکە دەنگ** لەسەر CPUی ARMی تاقیکردنەوە، ٢ thread و medianی ٣ جار:
  Tiny بە FP16 لە ٣.٤٨٢ بۆ ١.٨٠٠ چرکە؛ Base لە ٨.٤٠٧ بۆ ٣.٧٦٦ چرکە.
  ئەمانە **پێوانەی S23 Ultraی بەکارهێنەر نین** و بۆ هەموو فیلمێک بەڵێن نادرێن.
- کرنێڵی FP16 دوای پشکنینی kernel HWCAP بار دەکرێت؛ بۆ ئامێری کۆن وەشانی گشتی هەیە.
  Q5 و I8MMیش تاقی کرانەوە، بەڵام لە بەراوردەکەدا هێواشتر بوون؛ لە وەشانی کۆتاییدا نەدانران.
- بۆ تێکەڵەی خێرایی/وردی **Base + Turbo** تاقی بکەرەوە؛ بۆ زۆرترین خێرایی Tiny + Turbo.
  زمانی فیلم بە دەستی دیاری بکە: English / 中文 / 日本語، نەک Auto کاتێک زمانەکە دەزانیت.
- **Resume** ڕێکخستنی کاری پاشەکەوتکراو دەپارێزێت؛ بۆ گۆڕینی باری کاری پێشوو،
  دوای وەستاندن کارێکی نوێ دەست پێ بکە. مۆدێلە داگیراوەکان هەر بەکار دێن.
- هەموو دەنگ‌ناسینەکە **لە ناو مۆبایل، بێ سێرڤەر و بێ وەرگێڕانە**.
  [توێژینەوە و پێوانەکان](mobile/PERFORMANCE_RESEARCH.md).

### چاکسازییە پارێزراوەکانی 3.2

- **پاککردنەوە / Reset** ژێرنووسە ناوخۆییەکان، ئەنجام و هەڵبژاردنی فایل پاک دەکاتەوە؛
  مۆدێل، ڤیدیۆی ڕەسەن و فایلە هەناردەکراوەکان دەپارێزێت. لە کاتی کارکردن پێشتر Cancel بکە.
- هەڵبژاردنی دەقی پەیامە گۆڕاوەکان و Android Smart Selection ناچالاک کران بۆ دوورکەوتنەوە
  لە هەڵەی null Layout؛ **کۆپیکردنی پەیام** جێگرەوەیەکی سەلامەتە.
- نووسینی دوگمەکان سپی کرا و پەیامی «تەواو بوو» چیتر دووبارە نابێتەوە.

## لە مۆبایل چۆن کار دەکات؟

1. یەکەم جار مۆدێلی **Base (142 MiB)** یان **Tiny (75 MiB)** دابگرە؛ ڕەزامەندیی
   بەکارهێنانی داتا و پشکنینی دروستی مۆدێل هەیە. دەتوانیت فایلی مۆدێلی فەرمی هێنیت.
2. ڤیدیۆ یان دەنگ هەڵبژێرە و زمانی قسەکان دیاری بکە یان خۆکار بەکاربهێنە.
3. ژێرنووس لە ناو مۆبایلەکە خۆیدا دروست دەبێت. دوای داگرتنی مۆدێل، ئینتەرنێت ناوێت.
4. لەگەڵ ڤیدیۆ ببینە و **SRT / VTT / JSON** لە شوێنی هەڵبژێردراو پاشەکەوت بکە.

**پێداویستی:** Android 8+، مۆبایلی 64-bit، بیرگە و شوێنی بەتاڵی گونجاو. بۆ فیلمی
درێژ ڕەنگە کات و باتریی زۆر پێویست بێت؛ کارکردنی CPU لە هەموو مۆبایلێک خێرا نییە.
کار لە پاشبنەما بە ئاگادارکردنەوە و دوگمەی وەستاندن بەردەوام دەبێت. لە ڕێکخستنەکانی
باتریدا ئەپەکە لە Unrestricted دابنێ. ئەگەر ئەندرۆید/بەرهەمهێنەر کارەکەی وەستاند، یان
Force stop کرا، ئەپ بکەرەوە و Resume هەڵبژێرە؛ بەردەوامبوونی ئۆتۆماتیکی دوای Force stop نییە.

**گرنگ:** ڕووکار بە سۆرانییە، بەڵام مۆدێلە ئاساییەکانی Whisper دەنگی سۆرانی و
کورمانجی پشتگیری ناکەن. خۆکار ئەمە چارەسەر ناکات. بۆ ئینگلیزی، عەرەبی، فارسی، تورکی
و زمانە پشتگیریکراوەکانە. ئەنجامەکان پێداچوونەوەیان پێویستە.

## Standalone Android architecture

```text
One-time HTTPS model download/import → pinned checksum verification → private model file
Local document → Android audio decoder → streaming 16kHz mono windows
→ whisper.cpp CPU inference (translate=false) → timed SRT/VTT/JSON → local playback/export
```

No server URL/account/API key is needed. Only model download uses HTTP; media stays on
the device. Native source is pinned and compiled from whisper.cpp v1.8.3. No model weights
are bundled in the APK. See [mobile/README.md](mobile/README.md) for requirements,
privacy, runtime limitations, signing and build instructions.

```bash
# JDK 17 + Android SDK 34 + NDK 27.2 + CMake 3.22.1
cd mobile
./gradlew assembleDebug lintDebug testDebugUnitTest
```

The **Android APK** GitHub Actions workflow produces an installable debug APK and a
separate unsigned release, runs Java unit tests, signs trusted releases in an isolated
owner-secret job, and includes a real-model offline
Android emulator test. Check the actual run outcome before treating it as verified.
The old 2.x client/server APK is **not** this standalone version.

## Optional Python engine/web companion

The repository also retains a separate Python CLI/Flask implementation for desktop or
server use. It is **not required or called by the standalone Android app**.

```bash
python3 -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
# Install ffmpeg separately (e.g. sudo apt install ffmpeg).
python auto_subtitle.py film.mp4 --language en --model base
python auto_subtitle.py film.mp4 --language ar --format both
python auto_subtitle.py film.mp4 --burn   # MP4 hard captions
python auto_subtitle.py film.mp4 --mux    # MKV subtitle track
python app.py                            # optional web/API, port 5000
```

Python engines download their own model weights on first use. `--demo` is explicitly
synthetic sample text; real recognition never silently falls back to it. The Flask
companion is single-process with an in-memory bounded job queue, no user authentication,
a 2 GB upload limit and no automatic file retention cleanup. Do not expose it publicly
without authentication, TLS, persistent jobs, quotas and retention limits. Files remain
in `uploads/`/`outputs/` until the operator removes them; a restart loses job routes/state.

## Verification

```bash
pip install -r requirements-dev.txt
python -m pytest -q
# Includes real ffmpeg integration when ffmpeg is installed, otherwise skips it.
```

Python tests use mocked recognition engines; they do not establish speech accuracy.
Android Java tests cover bounded resampling, timeline overlaps, formatting and Unicode.
The instrumentation test uses an actual Tiny model, Android decoding and JNI, asserts
known JFK speech, exports files and checks cancellation with emulator networking off.
See [VERIFICATION.md](VERIFICATION.md) for results of runs actually completed and
[TESTING.md](TESTING.md) for device acceptance requirements.
