# StocksWatch

**English** | [Slovenščina](README.sl.md)

A simple, clean app for following stocks and crypto on Android and iPhone. No account and no ads. Your list and wallet stay on your phone.

**[Download the latest version](https://github.com/droix99/StocksWatch/releases/latest)**: the APK for Android, the IPA for iPhone.

![Watchlist, candle chart, wallet and dark theme on Android](docs/screenshots.png)

The amounts in the wallet are made up.

## What it does

- **Watchlist** of stocks, ETFs and crypto, with small charts and an order you set by dragging
- **Line and candle charts** for 4 hours, a day, week, month and year
- **Home screen widget** with prices, changes and small charts
- **Alerts** at a target price or at a daily move in percent
- **My wallet**: the approximate value of what you own and, if you enter a buy price, your gain. The eye hides the amounts and leaves the percentages
- **Sharing** of the wallet, in percentages only, or of the app
- **News** about a stock, one tap away on Yahoo Finance
- **USD or EUR**, switched with one tap
- **Light and dark theme**, set separately for the app and the widget
- **Export and import** of all your data. The file has the same format on Android and iPhone
- **Six languages**: English, Slovenian, Croatian, German, Italian and Spanish

Stock prices, exchange rates and search come from [Yahoo Finance](https://finance.yahoo.com/), most crypto prices from [Binance](https://www.binance.com/). The app names the source beside each price. StocksWatch is not connected with either of them.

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

The APK is in `android\app\build\outputs\apk\release\app-release.apk`. It is signed with the key in the folder `keys` beside the repository (`signing.properties` with `storeFile`, `keyAlias` and `password`). Without that key the release is unsigned and cannot be installed. The build finds the Android SDK through `ANDROID_HOME`.

The code is in `android/app/src/main/java/com/stockswatch/app/`:

| File | Contents |
|---|---|
| `Model.kt` | the state, currency conversion, alert conditions, saving as JSON |
| `Prices.kt` | the choice of the source, and Binance |
| `Yahoo.kt` | Yahoo Finance: prices, search and news links |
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
- Binance prices are in USDT and count as US dollars, which is off by about 0.1 %. Coins that Binance does not have come from Yahoo.
- If Yahoo closes its access, stock prices stop for everyone until a new version. The app then keeps the last known prices with their time.
- Past prices on a chart are converted at today's exchange rate.
- The daily change of the wallet does not include changes in exchange rates.

## Release

1. Raise the version in `android/app/build.gradle.kts` and `ios/project.yml`, and wait until GitHub has built the IPA.
2. Push the signed APK as `StocksWatch.apk` to the branch `output-apk`.
3. Update `.github/release.md` and push a tag such as `v1.8`. `.github/workflows/release.yml` puts both files into a release. The app looks for the latest release once a day and offers it, which works only while the repository is public.

Never lose the key: without it nobody can install a new version over the old one. The `applicationId` has to stay too.

- **Price source:** Yahoo Finance is an unofficial source, and its terms ask for permission for automated access. The author has chosen to keep it, with each phone asking for its own prices. A licensed source would replace only `Yahoo.kt` and `Yahoo.swift`.
- **App stores:** Apple wants tips for the developer to go through in-app purchase, so the coffee link has to go before the App Store. Google Play allows it only if the whole amount goes to the receiver and nothing is unlocked. Neither rule covers downloads from GitHub.
- **Android developer verification:** from 2027 Google plans to ask developers everywhere to verify themselves, also for apps from outside Google Play.

## Author

[M. Budja](https://www.linkedin.com/in/matejbudja).

<a href="https://www.buymeacoffee.com/zGR0sF6qzi" target="_blank"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me a Coffee" width="217" height="60"></a>
