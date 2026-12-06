# AutoRus Pro 1.1.0

Kotlin / Jetpack Compose application for runtime interface translation using Android AccessibilityService and Google ML Kit On-device Translation.

## Included
- Dashboard with Shizuku and Accessibility status
- Installed app list, search, system-app filter and per-app selection
- Shizuku permission request and setup instructions
- Activity log and local translation-cache controls
- Light/dark theme preference
- Automatic source-language identification and Russian translation
- SQLite translation cache
- GitHub Actions debug APK build

## Important Android limitations
Shizuku cannot impersonate another installed app, change this app's UID, or make it appear to be a file manager. Shizuku grants are tied to the real package/UID. AutoRus appears in Shizuku under its own package identity and requests its own permission.

Android also requires the user to enable AccessibilityService manually in system settings. Shizuku cannot silently enable it. Some apps render text in Canvas, images, games or protected windows and do not expose readable accessibility nodes; those elements cannot be translated by this implementation.

The overlay places a translated label over the original text. It does not patch third-party APKs, change signatures or replace app resources.

## Build
Requires JDK 17 and Android SDK. Run `gradle assembleDebug` or use the included GitHub Actions workflow.
APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Setup
1. Install and start Shizuku using Wireless debugging or root.
2. Install and open AutoRus Pro.
3. Open the Shizuku tab and grant permission.
4. Open Android Accessibility settings and manually enable AutoRus.
5. Select target apps in the Apps tab.
6. Open a selected app. ML Kit downloads needed models on first use; subsequent translations are on-device.
