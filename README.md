# Kalo

Ein schlichter Monatskalender für Android, auf Deutsch.

- Monatsansicht mit Kalenderwochen und den Feiertagen in Nordrhein-Westfalen
- Widget für den Startbildschirm, Tage mit Terminen sind unterstrichen
- Termine anlegen, ändern und löschen
- Abgleich mit dem Google Kalender, wahlweise über das Android-Konto oder direkt über die
  Google-Kalender-API (Einrichtung: [GOOGLE_API_SETUP.md](GOOGLE_API_SETUP.md))

Webseite und Datenschutzerklärung: <https://codeprojekte.github.io/kalo/>

## Bauen

Kotlin, Jetpack Compose, Android 9 (API 28) oder neuer.

```
gradlew assembleRelease
```

Ohne `signing/keystore.properties` entsteht eine unsignierte Release-APK. Der Signaturschlüssel ist
nicht Teil des Repositorys.
