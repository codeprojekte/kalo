# Kalo – Hinweise für die Arbeit an diesem Projekt

Kalo ist ein privater Android-Monatskalender auf Deutsch (Paket `de.eh.kalo`, „eh“ = Kürzel des
Entwicklers). Repository: <https://github.com/codeprojekte/kalo> (öffentlich). Mit dem Nutzer auf
Deutsch kommunizieren; Oberfläche, Code-Kommentare und Doku sind ebenfalls deutsch.

## Funktionen

- Monatsansicht (Compose) im Stil des Google Kalenders: Termine als farbige Streifen in den
  Tageszellen, KW-Spalte, Wochenende rosa, nur gesetzliche NRW-Feiertage rot; Tipp auf einen Tag
  öffnet die Tagesübersicht als Blatt von unten. Termine anlegen/ändern/löschen.
- Homescreen-Widget (RemoteViews): Monat mit KW links, Tage mit Terminen haben einen Balken
  (Farbe wählbar), Wochenende rosa, nur Feiertage rot, Deckkraft einstellbar (Zahnrad).
- Tipp auf den Monatsnamen (App und Widget) öffnet `MonthPicker`: Monate eines Jahres, Tipp aufs
  Jahr zeigt zwölf Jahre zur Auswahl.
- Zwei Sync-Wege, in den Einstellungen umschaltbar:
  - **Weg 2 – `SyncMode.DEVICE`:** Android-`CalendarContract`. Android/Google-Konto synchronisiert.
  - **Weg 1 – `SyncMode.GOOGLE_API`:** direkte Google-Calendar-REST-API v3 mit OAuth über
    `AuthorizationClient` (play-services-auth). Nur **ein** Google-Konto – Mehrkonten-Unterstützung
    hat der Nutzer ausdrücklich abgelehnt.

## Aufbau (`app/src/main/java/de/eh/kalo/`)

| Paket | Inhalt |
|---|---|
| `data/` | `Models.kt` (IDs sind Strings, damit beide Wege passen), `CalendarSource` (Interface + `SyncMode`, `current(context, allowNetwork)`), `CalendarRepository` (Weg 2), `AppPrefs` (SharedPreferences; ausgeblendete Kalender und letzter Kalender getrennt je Weg, Suffix `_api`), `DateUtils` |
| `google/` | `GoogleAuth` (Scope `.../auth/calendar`, Token/NeedsUser/Failed), `GoogleCalendarApi` (HttpURLConnection + org.json; PATCH per `X-HTTP-Method-Override`; bei 401 einmal Token erneuern), `GoogleCache` (`google_cache.json`, Fenster heute −3 Monate bis +15 Monate, `syncToken` je Kalender), `GoogleApiSource` (Weg 1), `GoogleSync` (Sync-Logik, inkrementell per `syncToken`, `changes`-StateFlow, periodischer JobScheduler-Job alle 30 min, JOB_ID 4712), `GoogleChanges` (arbeitet gemeldete Änderungen in den Cache ein, mit Unit-Test) |
| `holidays/` | `NrwHolidays` (inkl. Unit-Test in `app/src/test`) |
| `widget/` | `MonthWidgetProvider`, `WidgetRenderer` (liest bei Weg 1 nur den Cache, `allowNetwork = false`), `MonthPickerActivity` (Monatsauswahl vom Monatsnamen im Widget), `WidgetControls` (Deckkraft + Balkenfarbe), `WidgetSettingsActivity` (durchsichtiges Fenster vom Zahnrad im Widget, Deckkraft-Regler wirkt live über `partiallyUpdateAppWidget`), `WidgetScheduler` + `CalendarChangeJob` (Content-Trigger nur bei Weg 2) |
| `ui/` | `MainActivity`, `CalendarViewModel`, `MonthScreen`, `EditScreen`, `SettingsScreen`, `Theme` (`KaloTheme`) |

Weg 1 aktualisiert: beim App-Start (wenn letzter Abgleich > 5 min alt), per Sync-Knopf, im
Hintergrund alle 30 min. Eigene Änderungen gehen sofort an Google und in den Cache.
Abgleich je Kalender nur mit Änderungen seit dem letzten `syncToken` (Abfrage mit `singleEvents=false`;
bei geänderten Serien werden deren Vorkommen über `events/{id}/instances` neu geholt). Voll geladen
wird ein Kalender ohne Token, bei 410 Gone, bei neuem Kalender/geänderter Farbe und bei Monatswechsel
(Fenster verschiebt sich).

## Bauen und testen

- Stack: Kotlin, Compose/Material3, AGP 9.5.3 (built-in Kotlin, kein kotlin-android-Plugin),
  Gradle 9.9.3, compileSdk/targetSdk 37, minSdk 28, Java 17.
- Android SDK: `C:\Users\Mando\AppData\Local\Android\Sdk` (steht in `local.properties`, nicht im Repo).
- Tests + Lint: `./gradlew -q :app:testDebugUnitTest :app:lintRelease`
- Release-APK: `./gradlew -q :app:assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.
  Ausgeliefert wird sie umbenannt als `Kalo-<versionName>.apk` im Projektordner (per `.gitignore`
  nicht im Repo). Bei neuen Versionen `versionCode`/`versionName` in `app/build.gradle.kts` erhöhen.
- Emulator: AVD `Kalender_Test`; installieren und starten mit
  `adb install -r …app-release.apk` und `adb shell am start -n de.eh.kalo/.ui.MainActivity`.
  Kalender-Berechtigungen ggf. per `adb shell pm grant de.eh.kalo android.permission.READ_CALENDAR`
  (und `WRITE_CALENDAR`). Im Emulator ist kein Google-Konto angemeldet – Weg 1 lässt sich dort
  nicht durchtesten, nur auf dem echten Handy des Nutzers.

## Signatur – wichtig

- Release-Builds werden mit dem eigenen Schlüssel `signing/kalo-release.jks` signiert, Alias `kalo`.
  Zugangsdaten stehen in `signing/keystore.properties`. Beide Dateien sind in `.gitignore` und
  dürfen **nie** eingecheckt werden.
- **`signing/keystore.properties` nicht lesen und das Passwort nie anzeigen oder abfragen.** Das
  Passwort tippt nur der Nutzer selbst (siehe `signing/create-key.ps1`).
- SHA-1 des Schlüssels: `13:0E:0B:77:88:02:E9:0C:B8:30:13:47:05:51:BE:8F:56:6F:02:1B`. Google Cloud
  kennt die App über Paketname + diesen Fingerabdruck. Ein Debug-Build hat einen anderen
  Fingerabdruck – dort schlägt die Google-Anmeldung (Weg 1) fehl.

## Google Cloud (Stand Dezember 2026: fertig eingerichtet)

- Projekt-ID `kalo-kalenderapp`, Google Calendar API aktiviert, Google Auth Platform: extern,
  **veröffentlicht** (nicht im Teststatus), Android-Client mit Paketname + SHA-1 angelegt. Die
  Client-ID wird im Code nicht gebraucht.
- Branding-URLs zeigen auf GitHub Pages aus `docs/`: <https://codeprojekte.github.io/kalo/> und
  `.../datenschutz.html`. Wenn sich ändert, welche Daten die App verarbeitet, die
  Datenschutzerklärung `docs/datenschutz.html` mit anpassen.
- Anleitung für Nutzer: `GOOGLE_API_SETUP.md`.

## Git

- Branch `main`, Remote `origin` = GitHub. Commit-Nachrichten auf Deutsch.
- Vor dem Pushen nachfragen.
