# StocksWatch

Preprosta Android aplikacija (8.0+) za spremljanje delnic in kripta: seznam z grafi in ročnim razvrščanjem, črtni in svečni graf, widget, alarmi ob ciljni ceni ali dnevnem premiku, denarnica z dobičkom, izvoz in uvoz podatkov, preklop USD/EUR, svetla in temna tema (posebej za aplikacijo in widget), šest jezikov (en, sl, hr, de, it, es).

## Gradnja

```powershell
.\gradlew.bat testDebugUnitTest assembleRelease lintDebug
```

APK: `app\build\outputs\apk\release\app-release.apk`. Pot do SDK bere iz `ANDROID_HOME`.

## Kje je kaj

| Datoteka | Vsebina |
|---|---|
| `Model.kt` | stanje, pretvorba valut, pogoj za alarm, shranjevanje v JSON |
| `Yahoo.kt` | cene in iskanje |
| `Repo.kt` | edini vir resnice, osveževanje |
| `App.kt` | preverjanje v ozadju (15, 30 ali 60 min) in obvestila |
| `PricesWidget.kt` | widget |
| `Chart.kt` | mini graf, črtni in svečni graf |
| `Screens.kt`, `Components.kt` | zasloni |

## Pred objavo

1. V `app/build.gradle.kts` zamenjaj razhroščevalni podpis s svojim ključem. Oznake `applicationId` po objavi ni več mogoče spremeniti.
2. Yahoo Finance je neuradni vir brez ključa in jamstva. Za javno ali komercialno objavo preveri pogoje ali uporabi licenčni vir (zamenja se samo `Yahoo.kt`).
3. Za Google Play preveri pravila o zunanjih povezavah za donacije.

## Znane omejitve

- Android dovoli preverjanje v ozadju najpogosteje na 15 minut in ga lahko ob varčevanju z baterijo zamakne.
- Pretekle vrednosti na grafu so v izbrano valuto preračunane po današnjem tečaju.
- Dnevna sprememba denarnice ne upošteva spremembe menjalnega tečaja.
