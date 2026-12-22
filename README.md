# Liquid Glass Launcher

A translucent, animated **Liquid Glass** Android home launcher featuring colorful 3D crystal icons, a prismatic depth clock, gyroscope parallax, a frosted minus-one widgets page, realistic water drop touch ripples, and **no app drawer** — all installed apps live directly on your home pages.

Designed and built for universal compatibility across **Android 7.0 – 17** (`minSdk 24`, `targetSdk 35`), tuned for both **Google Pixel 10a** (120Hz, 1080×2424) and **Realme C83** (144Hz, 720×1570).

---

## Download APK

Tap below to download the signed release APK directly on your Android phone:
- **Direct Download:** [LiquidGlassLauncher.apk](https://github.com/nischaymagre28-commits/LiquidGlassLauncher/raw/main/apk/LiquidGlassLauncher.apk) (`7.3 MB`)
- **Release Notes:** [v1.0.0](https://github.com/nischaymagre28-commits/LiquidGlassLauncher/releases/tag/v1.0.0)
- **Package:** `com.liquidglass.launcher` (`v1.0.0`)
- **Signing:** APK Signature Scheme v2 + v3 (non-debuggable release build)
- **Compatibility:** Android 7.0+ (`minSdk 24`, `targetSdk 35`), zero native `.so` libraries (16KB page-size safe across ARM64, ARM32, x86_64)

### Install & Setup
1. Download `LiquidGlassLauncher.apk` from Releases and tap to install (allow "Install unknown apps" if prompted).
2. Open **Liquid Glass** → **Settings** → tap **Set as Default Home Launcher** (or go to *Settings → Apps → Default apps → Home app → Liquid Glass*).
3. To set your own wallpaper or couple photo, open **Liquid Glass Studio** (double-tap empty space on the Clock page, long-press wallpaper, or tap `⚙` on the Widgets page) → **Choose Photo from Gallery**.
4. For true **behind-subject clock depth**, pick a transparent cutout PNG via **Add Subject Cutout PNG**.
5. Optional: enable **Notification Access** to display live song title/artist in the frosted Music widget.

---

## Features

- **73 Colorful 3D Liquid Glass Icons + Universal App Wrapper**
  - Bespoke translucent squircle crystal icons with rainbow prism rims, glossy highlights, and water droplets for WhatsApp, Phone, Messages, Contacts, Camera, Chrome, Photos, Drive, Maps, Gmail, Play Store, Instagram, YouTube, Telegram, Gemini, Calendar, Clock, Calculator, ZArchiver, MX Player, PhonePe/GPay/Paytm/UPI, Music/Spotify, Settings, Files, Netflix, Amazon, Flipkart, Truecaller, Discord, Reddit, GitHub, and more.
  - **Every other installed app** automatically gets a dynamic liquid-glass wrapper matching its dominant hue, water droplets, specular curve, and live wallpaper refraction.
  - 3 selectable styles: **Colorful Liquid Glass**, **Crystal Frosted**, and **Bubble Lens**.
  - Per-app icon picker & label renaming via long-press.

- **No App Drawer Mode**
  - Left page (`-1`): **Frosted Widgets Screen** — Music player, large Analog Glass Clock with ticking red second hand, full-month Calendar with today highlight, Battery/Storage & Wi-Fi/BT/Torch controls.
  - Center default page: **Hero Prismatic Depth Clock** + floating `Search` pill + chromatic-rim **Liquid Glass Dock**.
  - Remaining pages: all installed apps directly on the home screen grid (auto-adds new apps, auto-removes uninstalled apps).
  - Swipe down anywhere on home/apps pages to expand the notification shade.

- **Depth Clock & Depth Wallpaper**
  - 6 clock styles: *Prismatic Glass*, *Liquid Bubble*, *Crystal Neon*, *Frosted Minimal*, *Bold Stack*, and *Analog Hero*.
  - Real-time wallpaper refraction inside the giant clock digits, animated rainbow shimmer, and water-droplet colon dots.
  - 3 built-in depth wallpapers (*Blossom Garden*, *Aurora Glass*, *Water Prism*) + Gallery photo picker + Foreground Subject Cutout PNG sandwich.
  - Live ambient effects: *Water Bubbles*, *Sakura Petals*, *Prism Dust*, *Fireflies*, or combined *Sakura + Bubbles*.

- **Live Animations & Water Drop Effects**
  - Subtle floating/bobbing icon wave, diagonal specular shine sweep, live ticking hands on the Clock icon, and gyroscope 3D tilt parallax.
  - 6 animated page transitions: *Liquid Depth*, *3D Cube*, *Crystal Stack*, *Carousel*, *Accordion*, and *Slide*.
  - Touch-anywhere **Water Drop Ripples** with scattering micro-droplets, drag wake trail, optional haptics, and **AGSL `RuntimeShader` real-time wave distortion** on Android 13+.

- **Liquid Glass Studio (40+ Settings)**
  - Grid size, icon size/shape/opacity/prism/droplets, dock & search pill visibility, clock typography/position/format, animation speeds, water drop physics, blur/dim/parallax controls, performance presets (`Ultra 120Hz`, `Smooth Balanced`, `Battery Saver`), JSON backup export/import, and layout reset.

---

## Build From Source

Requires JDK 17+, Android SDK (`platforms/android-35`, `build-tools/35.0.0`), and Gradle 8.8+.

```bash
gradle assembleRelease -x lintVitalRelease -x lintVitalAnalyzeRelease -x lintVitalReportRelease
```

---

## Project Structure

- `app/src/main/java/com/liquidglass/launcher/`
  - `MainActivity.kt` — Launcher host, edge-to-edge insets, shared animation loop, menus
  - `SettingsActivity.kt` — Liquid Glass Studio customization UI
  - `LiquidGlassIconEngine.kt` & `IconPackMapper.kt` — Icon pack mapping & dynamic crystal shader wrapper
  - `AppRepository.kt` — `QUERY_ALL_PACKAGES` discovery & persistent home-only layout/folders
  - `GlassClockView.kt` — Prismatic refracting depth clock
  - `GlassIconView.kt` & `GlassDockView.kt` — Live icons, dock capsule, search pill, page indicator
  - `GlassWidgetsPageView.kt` & `GlassNotificationListener.kt` — Minus-one Widgets page & media metadata
  - `DepthWallpaperView.kt` — Multi-layer wallpaper, frosted blur cross-fade, AGSL wave shader
  - `AmbientEffectsView.kt` — Floating bubbles, sakura petals, prism dust, fireflies
  - `WaterDropOverlayView.kt` — Non-blocking touch ripples & droplet physics
  - `GlassPagedWorkspace.kt` — Custom horizontal pager with 6 3D transitions
- `app/src/main/assets/icons/` — 73 WebP liquid glass icons
- `app/src/main/assets/wallpapers/` — 3 built-in WebP depth wallpapers & thumbnails
