# StocksWatch

**English** | [Slovenščina](README.sl.md)

A simple, clean app for following stocks and crypto on Android and iPhone. No account and no ads. Your list and wallet stay on your phone.

## What it does

- **Watchlist** of stocks, ETFs and crypto, with small charts and an order you set by dragging
- **Line and candle charts** for a day, week, month and year
- **Home screen widget** with prices, changes and small charts
- **Alerts** at a target price or at a daily move in percent
- **My wallet**: the approximate value of what you own and, if you enter a buy price, your gain
- **USD or EUR**, switched with one tap
- **Light and dark theme**, set separately for the app and the widget
- **Export and import** of all your data. The file has the same format on Android and iPhone
- **Six languages**: English, Slovenian, Croatian, German, Italian and Spanish

StocksWatch is for information only and is not financial advice. Prices can be delayed or wrong, and alerts can be late.

## What is where

| Folder | Contents |
|---|---|
| `android/` | the app for Android 8.0 or later (Kotlin, Jetpack Compose), and the texts and translations for both apps |
| `ios/` | the app for iPhone with iOS 17 or later (SwiftUI, WidgetKit) |

## Android

```powershell
Set-Location android
.\gradlew.bat testDebugUnitTest assembleRelease lintDebug
```

The APK is in `android\app\build\outputs\apk\release\app-release.apk`. The build finds the Android SDK through `ANDROID_HOME`.

The code is in `android/app/src/main/java/com/stockswatch/app/`:

| File | Contents |
|---|---|
| `Model.kt` | the state, currency conversion, alert conditions, saving as JSON |
| `Yahoo.kt` | prices and search |
| `Repo.kt` | the single source of truth, price refresh |
| `App.kt` | the background check (every 15, 30 or 60 minutes) and notifications |
| `PricesWidget.kt` | the widget |
| `Chart.kt` | the small, line and candle charts |
| `Screens.kt`, `Components.kt` | the screens |

## iPhone

GitHub builds and tests the app after every change in `ios/` (`.github/workflows/ios.yml`), so no Mac is needed. `ios/strings.py` makes the texts from the Android ones during the build.

`StocksWatch-iOS.ipa` is on the branch `output-ipa`; the logs and screenshots of the tests are on `output-tests`.

To install it from Windows, for example with Sideloadly:

1. The IPA is not signed on purpose. The tool signs it with your Apple account.
2. Turn on Developer Mode on the iPhone, under Settings > Privacy & Security.
3. With a free Apple account the app works for 7 days. Install it again over the old one, with the same account. Do not delete the old one first, or you lose your data.
4. Keep App Extensions on, or there is no widget. The widget also needs App Groups. Without them the app still works, and its settings say that the widget cannot see the list.

## Known limits

- Android checks prices in the background every 15 minutes at most, and can delay a check to save battery.
- iOS decides when to check prices in the background, so alerts on an iPhone can be hours late.
- Past prices on a chart are converted at today's exchange rate.
- The daily change of the wallet does not include changes in exchange rates.

## Before a public release

1. Replace the debug signature in `android/app/build.gradle.kts` with your own key. The `applicationId` cannot be changed after publishing.
2. Yahoo Finance is an unofficial source, without a key or guarantee. Check its terms or use a licensed source. Only `Yahoo.kt` and `Yahoo.swift` would change.
3. Check the rules of the app stores on links for donations.

## Author

[M. Budja](https://www.linkedin.com/in/matejbudja). If you like the app, you can [buy me a coffee](https://buymeacoffee.com/zgr0sf6qzi).
