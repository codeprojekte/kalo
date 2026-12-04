# Kalo

Ein schlichter Monatskalender für Android, auf Deutsch – mit Widget für den Startbildschirm und
Abgleich mit dem Google Kalender.

Webseite und Datenschutzerklärung: <https://codeprojekte.github.io/kalo/>

## Funktionen

- **Monatsansicht** mit Kalenderwochen, Feiertagen in Nordrhein-Westfalen und einer Terminliste für
  den gewählten Tag
- **Widget** für den Startbildschirm: zeigt den Monat mit KW links, Tage mit Terminen sind
  unterstrichen, Sonn- und Feiertage rot; blättern direkt im Widget
- **Termine** anlegen, ändern und löschen – ganztägig oder mit Uhrzeit, mit Ort, Beschreibung,
  Erinnerung und Kalenderauswahl
- **Kalender ein- und ausblenden**, z. B. Geburtstage oder geteilte Kalender
- **Dunkles Design**, folgt der Systemeinstellung

## Abgleich mit Google

In den Einstellungen wählst du zwischen zwei Wegen:

| | Über das Android-Konto (Weg 2) | Direkt mit Google (Weg 1) |
|---|---|---|
| Wie | Kalo nutzt den Kalenderspeicher von Android, Android synchronisiert mit Google | Kalo spricht selbst mit der Google-Kalender-API |
| Einrichtung | keine, nur Kalender-Berechtigung | einmalig in der Google Cloud Console, siehe [GOOGLE_API_SETUP.md](GOOGLE_API_SETUP.md) |
| Aktualisierung | sofort, sobald Android synchronisiert | beim Öffnen, per Sync-Knopf und alle 30 Minuten |
| Weitere Konten | alle auf dem Handy eingerichteten Kalender | ein Google-Konto |

Kalo hat keinen eigenen Server und sammelt keine Daten. Die Termine liegen auf dem Handy oder bei
Google.

## Bauen

Voraussetzungen: Android Studio bzw. Android SDK, Java 17. Kalo läuft ab Android 9 (API 28).

```
gradlew :app:testDebugUnitTest
gradlew :app:assembleRelease
```

Die Release-APK liegt danach unter `app/build/outputs/apk/release/`.

Signiert wird mit einem eigenen Schlüssel, den `signing/create-key.ps1` einmalig anlegt. Schlüssel
und Passwort (`signing/kalo-release.jks`, `signing/keystore.properties`) sind bewusst nicht im
Repository. Ohne sie entsteht eine unsignierte APK, die sich nicht installieren lässt. Wer Kalo
selbst baut, braucht einen eigenen Schlüssel und für Weg 1 eine eigene Registrierung bei Google.

## Projektaufbau

```
app/src/main/java/de/eh/kalo/
  data/      Datenmodell, Einstellungen, Zugriff über Android (Weg 2)
  google/    Anmeldung, Google-Kalender-API, Cache und Hintergrund-Sync (Weg 1)
  holidays/  Feiertage NRW
  widget/    Homescreen-Widget
  ui/        Bildschirme (Jetpack Compose)
docs/        Webseite und Datenschutzerklärung (GitHub Pages)
signing/     Skript zum Anlegen des Signaturschlüssels
```

## Lizenz

MIT, siehe [LICENSE](LICENSE).
