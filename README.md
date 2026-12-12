# Arc Launcher

A native Android home-screen launcher modeled on Microsoft Launcher, built with Kotlin and Jetpack Compose.

## Features

- **Home screen:** multiple pages, a free-placement grid (5×6 up to 7×10), a dock and folders. Long-press to enter edit mode, then drag icons and widgets, resize widgets, and add or remove pages.
- **App drawer:** opens with a swipe up from anywhere. Grid, list or details view, an A–Z scrubber, sorting, Recent apps, and top-5 lists for most used, least used and most notifying apps. Rows can be tinted by usage.
- **Icons:** sizes, shapes, notification badges, and unified icon styles: Original, Themed (wallpaper colours), and six monochrome styles. Single-colour icons are generated for apps that don't ship one.
- **Widgets:** hosts any Android widget, plus Arc's own glass widgets:
  - clock, dial clock, flip clock and weather, stacked time, two-tone time, time card, stacked date;
  - weather, calendar, battery and storage, screen time, steps, compass, quote, countdown, music, world clock, sticky note.

  The widget picker shows live samples.
- **Edge lighting:** a glow around the screen in the colour of the app you open. It can pulse (adjustable length) or stay on, with per-app colours and exclusions.
- **Gestures:** swipe up or down, double tap and pinch, each mapped to actions or apps.
- **Privacy:** app lock with fingerprint or screen lock, and hidden apps.
- **Extras:** cover screen and charging screensaver, universal search, and appearance settings: theme, accent, glass tint and opacity.

## Build

Requirements: JDK 17 and the Android SDK (compileSdk 35). Arc supports Android 8.0 (API 26) and later.

```bash
./gradlew :app:testDebugUnitTest   # unit and UI tests (Robolectric)
./gradlew :app:assembleRelease     # APK in app/build/outputs/apk/release/
```

## Permissions (all optional, asked when needed)

| Permission | Used for |
|---|---|
| Accessibility service | Lock screen and Recents gestures; edge lighting (it notes only which app is open) |
| Notification access | Badge counts and the notification-senders list (counts only, no content) |
| Usage access | Screen time and most/least used apps |
| Location | Weather |
| Calendar, Activity recognition | Calendar and Steps widgets |
