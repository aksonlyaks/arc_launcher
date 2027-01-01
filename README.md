# Arc Launcher

A native Android home-screen launcher modeled on Microsoft Launcher, built with Kotlin and Jetpack Compose.

**Private by design:** no accounts, no ads, no analytics, no tracking. Your apps, usage and notifications never leave the phone. [Details](#privacy)

[Download the latest APK](https://github.com/aksonlyaks/arc_launcher/releases/latest)

<p align="center">
  <img src="docs/arc_demo.gif" width="280" alt="Arc Launcher demo: home screen, switching icon styles, edge lighting">
</p>

| Home (themed icons) | Original icons | Black on grey icons |
|---|---|---|
| <img src="docs/screenshots/home_themed.jpg" width="240"> | <img src="docs/screenshots/home_original.jpg" width="240"> | <img src="docs/screenshots/home_grey.jpg" width="240"> |

| Widget picker with live samples | Launcher settings | Edge lighting settings |
|---|---|---|
| <img src="docs/screenshots/widget_picker.png" width="240"> | <img src="docs/screenshots/settings.png" width="240"> | <img src="docs/screenshots/edge_lighting_settings.png" width="240"> |

## Features

- **Home screen:** multiple pages, a free-placement grid (5×6 up to 7×10), a dock and folders. Long-press to enter edit mode, then drag icons and widgets, resize widgets, and add or remove pages.
- **App drawer:** opens with a swipe up from anywhere. Grid, list or details view, an A–Z scrubber, sorting, Recent apps, and top-5 lists for most used, least used and most notifying apps. Rows can be tinted by usage.
- **Icons:** sizes, shapes, notification badges, and unified icon styles: Original, Themed (wallpaper colours), and six monochrome styles. Single-colour icons are generated for apps that don't ship one.
- **Widgets:** hosts any Android widget, plus Arc's own glass widgets:
  - clock, dial clock, flip clock and weather, stacked time, two-tone time, time card, stacked date;
  - weather, calendar, battery and storage, screen time, steps, compass, quote, countdown, music, world clock, sticky note.

  The widget picker shows live samples.
- **Edge lighting:** the screen edge lights up in the colour of the app you open. Effects: glow, breathing, moving light, matrix rain and rainbow, with a live preview. It can pulse (adjustable length) or stay on, with per-app colours and exclusions.
- **Gestures:** swipe up or down, double tap and pinch, each mapped to actions or apps.
- **Privacy:** app lock with fingerprint or screen lock, and hidden apps.
- **Dynamic notch:** a pill round the front camera for calls, music, timers, charging, alerts, live internet speed and one-time codes. Hidden over payment apps and during StandBy.
- **StandBy:** an iPhone-style bedside screen while charging and locked. Swipe between widgets (clocks, month, up next, weather, alarm, music), clock styles (Bold, Purple, Ocean, Analog, World map, World) and a photo slideshow. Full-screen Now Playing, a Google Maps split view while navigating (also works in Android split screen next to Google Maps), and dim red at night.
- **Smart dock:** different dock apps for work hours, the car, headphones and night charging. Long-press any app › Add to Smart dock.
- **IMD weather widget:** India Meteorological Department satellite and radar pictures (needs internet; images © IMD).
- **App shortcuts:** an app's own long-press shortcuts in Arc's menu, and a widget of shortcuts you pick.
- **Call blocker:** numbers, series, countries, hidden numbers and calls your operator labels as spam, with notifications, Unblock, and a backup that reads the Phone app's spam label.
- **Equaliser:** iPhone-like and other presets, 10 bands, bass, spatial, loudness, Late Night and balance, set per speaker, headphones and Bluetooth device.
- **More widgets:** internet speed and network details (band, tower, signal, band-switch history), weather for several cities, clipboard history, and codes & deliveries.
- **Extras:** cover screen, universal search, and appearance settings: theme, accent, glass tint and opacity.

## Build

Requirements: JDK 17 and the Android SDK (compileSdk 35). Arc supports Android 8.0 (API 26) and later.

```bash
./gradlew :app:testDebugUnitTest   # unit and UI tests (Robolectric)
./gradlew :app:assembleRelease     # APK in app/build/outputs/apk/release/
```

## Privacy

Full policy: [aksonlyaks.github.io/arc_launcher/privacy.html](https://aksonlyaks.github.io/arc_launcher/privacy.html)

A launcher needs powerful permissions, so here is exactly what Arc does with them:

- **No accounts, ads, analytics, trackers or crash reporting.** Arc has no server. Crash logs are kept on the phone and shown to you only.
- **Everything it reads stays on the phone.** App usage, notifications, contacts, calendar events, the call log and clipboard are processed on the device and never uploaded. One-time codes are kept in memory only.
- **Network requests: weather and the speed test.** The speed test downloads and uploads test data to Cloudflare (speed.cloudflare.com) only when you start it or open the network details. Weather widgets send your approximate location (rounded to about 1 km) to [Open-Meteo](https://open-meteo.com), a free weather service that needs no account or key. Searching for a city in the world clock sends the city name you type. The IMD weather widget downloads public satellite and radar pictures from the India Meteorological Department's websites (mausam.imd.gov.in, satellite.imd.gov.in), with nothing about you attached. Nothing else is sent, and no ID that identifies you is attached.
- **Web search hands off to your browser.** Arc itself sends nothing.
- **No backups.** Arc turns off Android backup and phone-to-phone transfer, so its data never leaves the phone that way either.
- **Open source.** You can read every line, or build the APK yourself (see [Build](#build)).

## Permissions (all optional, asked when needed)

Before Android's own prompt, Arc shows a short screen explaining what the permission is for and where the data goes. Arc has no accessibility service.

| Permission | Used for | What Arc does **not** do |
|---|---|---|
| Notification access | Badges, edge lighting, the notch, codes & deliveries, StandBy notification cards and navigation, the call blocker's spam-label backup | It reads notifications on the phone to show them. It keeps only counts, delivery status and item names; codes are never saved. |
| Call screening role, Call log | Call blocker and recent-call suggestions | Calls are judged on the phone; nothing is sent. |
| Precise location | Band and tower details in the network widget | Used only on the phone. |
| Usage access | Screen time, most/least used apps, hiding edge lighting and the notch in payment apps | The data stays on the phone. |
| Display over other apps | Edge lighting, the notch, opening StandBy | It draws only these and StandBy. |
| Location (approximate) | Weather | Only approximate location, rounded, and only sent to Open-Meteo. |
| Contacts | Universal search | Used only for search on the phone. |
| Calendar, Activity recognition | Calendar and Steps widgets | Used only to show the widgets. |
| Internet | Weather and the speed test | See above. |

## Credits

StandBy uses the Inter Display font by Rasmus Andersson, under the SIL Open Font License 1.1.
