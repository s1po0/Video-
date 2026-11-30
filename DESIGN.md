# DESIGN: Auto Subtitle

Design direction for the Auto Subtitle web app and the mobile APK shell.

## Design Read

Reading this as: video subtitle tool web app for Kurdish Sorani users, in a dark
media-tool visual language, dial ENERGY 2 / RHYTHM 2 / MOTION 1.

## Dials

- **ENERGY 2 (Balanced):** a working tool, not a showcase. Quiet confidence, one red accent.
- **RHYTHM 2 (Balanced):** player area dominant, controls panel secondary, consistent spacing scale.
- **MOTION 1 (Calm):** hover states and the progress transition only. No decorative motion.

## Decisions (one line each, R-31)

- **Dark theme:** media/video tool, dark reduces glare for long video preview (R-21).
- **Red `#ff0033` as the single accent:** the product's brand color, used on the primary action and progress only (R-29).
- **Neutral greys for surfaces and text:** secondary hierarchy, not decoration (R-29).
- **Segoe UI + Tahoma + Noto Sans Arabic:** RTL Kurdish/Arabic rendering with system fonts, no web font download (R-06).
- **Radius 14px cards / 10px primary button / 8px inputs:** radius varies by component role, not uniform pills (R-11).
- **No shadows, no gradients, no glass:** flat surfaces keep a media tool grounded (R-12, R-01, R-10).
- **Play glyph (▶) logo:** directly represents video and captions, not a generic AI icon (R-04).
- **Progress bar:** the one motion element, it communicates real work state (R-19).
