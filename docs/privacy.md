---
title: Arc Launcher privacy policy
---

# Arc Launcher privacy policy

**Effective:** 1 January 2027 · **App:** Arc Launcher (`com.arc.launcher`) · **Developer:** Abhishek Singh

Arc Launcher ("Arc") is a home-screen app for Android. This policy explains what data Arc uses, why, and where it goes.

## The short version

- Arc has **no accounts, ads, analytics, trackers or crash reporting**, and no server of its own.
- What Arc reads on your phone stays on your phone. It doesn't sell or share your data.
- Arc sends only what it needs to a few outside services: an approximate location for weather, a city name you search for, speed-test data when you start a test, and requests for public IMD weather pictures.
- Every permission is optional. Arc explains each one before Android asks you, and the rest of the launcher keeps working if you say no.

## Data Arc uses on your phone

Arc processes this data on the device only. It is not uploaded, sold or shared.

| Data | Permission | What Arc uses it for |
|---|---|---|
| Installed apps | (none needed for a launcher) | Showing, searching, sorting and launching your apps |
| Notifications | Notification access | Unread badges, edge lighting, the dynamic notch, StandBy notification cards, music controls and Google Maps directions, the Codes & deliveries widget, and your phone app's spam label for the call blocker. Arc keeps counts, delivery status and item names; one-time codes are kept in memory only and never saved. |
| App usage | Usage access | The screen-time widget, most- and least-used app lists, and hiding edge lighting and the notch while a payment or bank app is open |
| Contacts | Contacts | Showing contacts in search, and letting saved numbers ring when the call blocker is on |
| Calendar events | Calendar | The calendar widget, the cover screen and StandBy |
| Call history | Call log | Letting you block a number from your recent calls |
| Incoming call numbers | Call screening role | Checking each incoming call against your block rules, on the phone |
| Step count | Physical activity | The steps widget |
| Precise location | Precise location | Showing mobile band and cell-tower details in the network widget; not stored or sent |
| Copied text | (none) | The clipboard widget keeps your recent copied text on the phone. Text that the source app marks as sensitive, such as passwords, is skipped. Tapping Clear removes everything you haven't pinned. |
| Fingerprint or face unlock | (Android's own screen) | Unlocking apps you've locked in Arc. Arc never sees your biometric data; Android only tells it whether unlocking worked. |
| Crash details | (none) | If Arc crashes, the error is saved on the phone and shown to you next time. It is never sent anywhere. |

Arc also needs "display over other apps" to draw edge lighting, the notch and StandBy over other apps. It does not read what is on your screen. Arc has no accessibility service.

## Data that leaves your phone

| Service | What is sent | When |
|---|---|---|
| [Open-Meteo](https://open-meteo.com/en/terms) (weather) | Your approximate location, rounded to 2 decimal places (about 1 km) | When a weather widget, the cover screen or StandBy refreshes |
| Open-Meteo geocoding | The city name you type | When you search for a city in the world clock |
| Android's place-name lookup (Geocoder) | Your approximate location | To show your town's name next to the weather. This is a service built into Android and provided by your phone's maker or Google. |
| [India Meteorological Department](https://mausam.imd.gov.in) | Ordinary web requests for public satellite and radar pictures; nothing about you | When the IMD weather widget refreshes |
| [Cloudflare speed test](https://www.cloudflare.com/privacypolicy/) | Test data to measure your connection speed | Only when you start a speed test or open network details |
| Your browser or search app | What you choose to search the web for | Only when you pick "Search the web"; Arc itself sends nothing |

No advertising ID or any other ID that identifies you is attached to these requests. Each service handles requests under its own privacy policy.

## Android backup

If backup is turned on in your phone's settings, Android may include Arc's settings in your phone's backup with Google or your phone's maker. These settings include your layout, widgets, block rules and clipboard history. Turn off backup in Android Settings if you don't want this.

## Keeping and deleting data

Arc keeps its data in its own private storage on your phone. To delete it all, clear Arc's storage in Android Settings › Apps › Arc Launcher, or uninstall Arc. You can withdraw any permission at any time in Android Settings.

## Children

Arc is not directed at children under 13 and does not knowingly collect personal information from them.

## Changes

If this policy changes, the new version will be posted on this page with a new effective date. Arc is open source, so you can check what it does in its [source code](https://github.com/aksonlyaks/arc_launcher).

## Contact

For questions about this policy, open an issue at [github.com/aksonlyaks/arc_launcher/issues](https://github.com/aksonlyaks/arc_launcher/issues).
