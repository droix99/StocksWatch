# StocksWatch

[English](README.md) | **Slovenščina**

Preprosta aplikacija za spremljanje delnic in kripta: seznam z grafi in ročnim razvrščanjem, črtni in svečni graf, widget, alarmi ob ciljni ceni ali dnevnem premiku, denarnica z dobičkom, izvoz in uvoz podatkov, preklop USD/EUR, svetla in temna tema (posebej za aplikacijo in widget), šest jezikov (en, sl, hr, de, it, es).

| Mapa | Vsebina |
|---|---|
| `android/` | aplikacija za Android 8.0 ali novejši, vir besedil in prevodov za obe |
| `ios/` | aplikacija za iPhone z iOS 17 ali novejšim |

## Android

```powershell
Set-Location android
.\gradlew.bat testDebugUnitTest assembleRelease lintDebug
```

APK: `android\app\build\outputs\apk\release\app-release.apk`. Pot do SDK bere iz `ANDROID_HOME`.

### Kje je kaj

V `android/app/src/main/java/com/stockswatch/app/`:

| Datoteka | Vsebina |
|---|---|
| `Model.kt` | stanje, pretvorba valut, pogoj za alarm, shranjevanje v JSON |
| `Yahoo.kt` | cene in iskanje |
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

## Pred objavo

1. V `android/app/build.gradle.kts` zamenjaj razhroščevalni podpis s svojim ključem. Oznake `applicationId` po objavi ni več mogoče spremeniti.
2. Yahoo Finance je neuradni vir brez ključa in jamstva. Za javno ali komercialno objavo preveri pogoje ali uporabi licenčni vir (zamenja se samo `Yahoo.kt`).
3. Za Google Play preveri pravila o zunanjih povezavah za donacije.

## Znane omejitve

- Android dovoli preverjanje v ozadju najpogosteje na 15 minut in ga lahko ob varčevanju z baterijo zamakne.
- iOS sam odloča, kdaj preveri cene v ozadju, zato lahko alarmi na iPhonu zamudijo več ur.
- Pretekle vrednosti na grafu so v izbrano valuto preračunane po današnjem tečaju.
- Dnevna sprememba denarnice ne upošteva spremembe menjalnega tečaja.
