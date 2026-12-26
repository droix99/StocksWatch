# StocksWatch

[English](README.md) | **Slovenščina**

Preprosta aplikacija za spremljanje delnic in kripta: seznam z grafi in ročnim razvrščanjem, črtni in svečni graf od 4 ur do celotne zgodovine, widget, alarmi ob ciljni ceni ali dnevnem premiku, denarnica z dobičkom, izvoz in uvoz podatkov, preklop USD/EUR, svetla in temna tema (posebej za aplikacijo in widget), šest jezikov (en, sl, hr, de, it, es).

**[Prenesi zadnjo različico](https://github.com/droix99/StocksWatch/releases/latest)**: APK za Android, IPA za iPhone.

![Seznam, svečni graf, denarnica in temna tema v Androidu, v angleščini](docs/screenshots.png)

Zneski v denarnici so izmišljeni.

Cene delnic, tečaji in iskanje so iz vira [Yahoo Finance](https://finance.yahoo.com/), večina cen kriptovalut pa z [Binance](https://www.binance.com/). Aplikacija ob ceni navede vir. StocksWatch z njima ni povezan. Na strani sredstva je povezava do novic na Yahoo Finance.

V denarnici oko skrije zneske in pusti odstotke. Deliš lahko denarnico, samo v odstotkih, ali aplikacijo.

| Mapa | Vsebina |
|---|---|
| `android/` | aplikacija za Android 8.0 ali novejši, vir besedil in prevodov za obe |
| `ios/` | aplikacija za iPhone z iOS 17 ali novejšim |

## Android

```powershell
Set-Location android
.\gradlew.bat testDebugUnitTest assembleRelease lintDebug
```

APK: `android\app\build\outputs\apk\release\app-release.apk`. Podpisan je s ključem iz mape `keys` ob repozitoriju (`signing.properties` s `storeFile`, `keyAlias` in `password`). Brez ključa je izdaja nepodpisana in je ni mogoče namestiti. Pot do SDK bere iz `ANDROID_HOME`.

### Kje je kaj

V `android/app/src/main/java/com/stockswatch/app/`:

| Datoteka | Vsebina |
|---|---|
| `Model.kt` | stanje, pretvorba valut, pogoj za alarm, shranjevanje v JSON |
| `Prices.kt` | izbira vira in Binance |
| `Yahoo.kt` | Yahoo Finance: cene, iskanje in povezave do novic |
| `Repo.kt` | edini vir resnice, osveževanje |
| `App.kt` | preverjanje v ozadju (15, 30 ali 60 min) in obvestila |
| `PricesWidget.kt` | widget |
| `Chart.kt` | mini graf, črtni in svečni graf |
| `Screens.kt`, `Components.kt` | zasloni |

## iPhone (iOS 17 ali novejši)

Koda je v `ios/`, zaslonska besedila pa ob gradnji nastanejo iz Androidnih (`ios/strings.py`). Datoteka iz »Izvozi« je na obeh telefonih enaka.

Gradi in testira GitHub (`.github/workflows/ios.yml`) ob vsaki spremembi v `ios/`. Datoteka `StocksWatch-iOS.ipa` je na veji `output-ipa`, dnevniki in posnetki zaslonov pa na veji `output-tests`.

```powershell
git fetch origin output-ipa
git worktree add ..\_worktrees\output-ipa origin/output-ipa
```

Namestitev iz Windows, na primer s Sideloadly:

1. IPA namenoma nima podpisa. Podpiše jo orodje s tvojim računom Apple.
2. Na iPhonu vklopi razvijalski način: Nastavitve > Zasebnost in varnost.
3. Z brezplačnim računom aplikacija deluje 7 dni. Podaljšaš jo z novo namestitvijo čez obstoječo, z istim računom. Stare ne odstranjuj, sicer izgubiš podatke.
4. Razširitve (App Extensions) pusti vklopljene, sicer ni widgeta. Widget potrebuje še App Groups. Če jih orodje ne podpiše, aplikacija deluje, v nastavitvah pa piše, da widget seznama ne vidi.

## Izdaja

1. Zvišaj različico v `android/app/build.gradle.kts` in `ios/project.yml` ter počakaj, da GitHub zgradi IPA.
2. Podpisani APK pošlji kot `StocksWatch.apk` na vejo `output-apk`.
3. Dopolni `.github/release.md` in pošlji oznako, na primer `v1.8`. `.github/workflows/release.yml` obe datoteki objavi kot izdajo. Aplikacija enkrat na dan preveri zadnjo izdajo in jo ponudi, kar deluje le, ko je repozitorij javen.

Ključa ne smeš izgubiti: brez njega nove različice ni mogoče namestiti čez staro. Tudi `applicationId` mora ostati enak.

- **Vir cen:** Yahoo Finance je neuradni vir, njegovi pogoji pa za samodejni dostop zahtevajo dovoljenje. Avtor se je odločil, da ga ohrani in da vsak telefon kliče svoje cene. Z licenčnim virom bi se zamenjala samo `Yahoo.kt` in `Yahoo.swift`.
- **Trgovini z aplikacijami:** Apple zahteva, da gredo napitnine razvijalcu prek nakupa v aplikaciji, zato je treba pred objavo v App Store odstraniti povezavo za kavo. Google Play jo dovoli le, če gre prejemniku celoten znesek in uporabnik z njo ničesar ne odklene. Za prenos z GitHuba ti pravili ne veljata.
- **Preverjanje razvijalcev za Android:** Google načrtuje, da bo od leta 2027 povsod zahteval preverjanje razvijalcev, tudi za aplikacije zunaj Google Play.

## Znane omejitve

- Android dovoli preverjanje v ozadju najpogosteje na 15 minut in ga lahko ob varčevanju z baterijo zamakne.
- iOS sam odloča, kdaj preveri cene v ozadju, zato lahko alarmi na iPhonu zamudijo več ur.
- Cene z Binance so v USDT in štejejo kot ameriški dolarji, razlika je približno 0,1 %. Kovanci, ki jih Binance nima, so z Yahooja.
- Če Yahoo zapre dostop, se cene delnic pri vseh ustavijo do nove različice. Aplikacija tedaj pokaže zadnje znane cene z uro.
- Pretekle vrednosti na grafu so v izbrano valuto preračunane po današnjem tečaju.
- Dnevna sprememba denarnice ne upošteva spremembe menjalnega tečaja.

## Avtor

[M. Budja](https://www.linkedin.com/in/matejbudja)

<a href="https://www.buymeacoffee.com/zGR0sF6qzi" target="_blank"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me a Coffee" width="217" height="60"></a>
