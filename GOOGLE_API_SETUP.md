# Weg 1 einrichten: direkte Anbindung an die Google-Kalender-API

Die Option „Direkt mit Google (Weg 1)“ in den Einstellungen funktioniert erst, wenn die App bei Google
registriert ist. Das ist einmalig nötig und kostet nichts. Du brauchst dafür etwa 10 Minuten.

Google erkennt die App an zwei Angaben:

| Angabe | Wert |
|---|---|
| Paketname | `de.eh.kalo` |
| SHA-1-Fingerabdruck | `13:0E:0B:77:88:02:E9:0C:B8:30:13:47:05:51:BE:8F:56:6F:02:1B` |

Der Fingerabdruck gehört zu deinem eigenen Signaturschlüssel `signing\kalo-release.jks`. Das
Passwort steht in `signing\keystore.properties`. Sichere beide Dateien und das Passwort. Solange du
diesen Schlüssel weiterverwendest, auch auf einem neuen PC, bleibt der Fingerabdruck gleich.

## Schritte

1. Öffne <https://console.cloud.google.com> und melde dich mit deinem Google-Konto an.
2. Klick oben auf die Projektauswahl → **Neues Projekt**. Gib z. B. den Namen „Kalo“ ein → **Erstellen**.
3. **APIs & Dienste → Bibliothek** → suche nach **Google Calendar API** → **Aktivieren**.
4. **Google Auth Platform** (früher „OAuth-Zustimmungsbildschirm“) → **Jetzt starten**:
   - **App-Name:** „Kalo“.
   - **Support-E-Mail:** deine Adresse.
   - **Zielgruppe:** **Extern**.
   - **Kontaktdaten:** deine Adresse.
   - Unter **Branding** eintragen:
     - **Startseite der App:** `https://codeprojekte.github.io/kalo/`
     - **Link zur Datenschutzerklärung:** `https://codeprojekte.github.io/kalo/datenschutz.html`
     - **Autorisierte Domains:** `codeprojekte.github.io`
     - Speichern.
     Die beiden Seiten liegen im Ordner `docs\` und werden über GitHub Pages veröffentlicht
     (Repository `codeprojekte/kalo`, siehe unten).
   - Danach unter **Zielgruppe** auf **App veröffentlichen** tippen und bestätigen. Dann gilt die
     Anmeldung dauerhaft. Im Status „Testen“ verlangt Google sonst etwa jede Woche eine neue
     Anmeldung, und nur eingetragene Testnutzer dürfen sich anmelden. Google weist darauf hin, dass
     die App nicht überprüft ist. Das kannst du ignorieren, sie funktioniert trotzdem.
5. **Google Auth Platform → Clients → Client erstellen**:
   - **Anwendungstyp:** **Android**.
   - **Paketname:** `de.eh.kalo`.
   - **SHA-1-Fingerabdruck:** `13:0E:0B:77:88:02:E9:0C:B8:30:13:47:05:51:BE:8F:56:6F:02:1B`.
   - Dann **Erstellen**. Eine Client-ID musst du nirgends eintragen, Google ordnet die App über
     Paketname und Fingerabdruck zu.
6. Auf dem Handy: öffne die App → **Einstellungen** (Zahnrad) → **Direkt mit Google (Weg 1)**.
   1. Wähle dein Konto aus.
   2. Google warnt „Google hat diese App nicht überprüft“, weil es deine private App ist. Tippe auf
      **Weiter** und erlaube den Kalenderzugriff.

Es kann ein paar Minuten dauern, bis ein neu angelegter Client bei Google aktiv ist. Wenn direkt danach
„Die App ist bei Google noch nicht eingerichtet“ erscheint, warte kurz und versuch es nochmal.

## Webseiten auf GitHub Pages

Das ganze Projekt liegt öffentlich unter `https://github.com/codeprojekte/kalo`. Die beiden Webseiten
sind im Ordner `docs\`.

1. Im Repository: **Settings → Pages** → Source **Deploy from a branch** → Branch **main**,
   Ordner **/docs** → **Save**.
2. Nach ein bis zwei Minuten ist die Seite unter `https://codeprojekte.github.io/kalo/` erreichbar.
3. Änderungen an den Seiten werden mit jedem `git push` automatisch übernommen.

## Gut zu wissen

- **Erneute Anmeldung:** Falls Google doch einmal eine neue Bestätigung verlangt, zeigt die App einen
  roten Hinweis. Antippen genügt.
- **Wer die App nutzen kann:** Auch veröffentlicht kann niemand Fremdes deine Registrierung nutzen.
  Google akzeptiert nur Apps mit dem Paketnamen `de.eh.kalo`, die mit deinem Schlüssel signiert
  sind, also nur APKs, die auf deinem PC gebaut wurden.
- **Wie aktuell die Daten sind:** Was du in der App einträgst, geht sofort zu Google. Änderungen, die du
  woanders machst (z. B. am PC), holt die App beim Öffnen, über den Sync-Knopf und im Hintergrund etwa
  alle 30 Minuten. Das Widget zeigt immer den Stand des letzten Abgleichs.
- **Erinnerungen:** Die App trägt die Erinnerung bei Google ein. Die Benachrichtigung selbst kommt von
  Google, also von der Google-Kalender-App auf dem Handy, falls sie installiert ist und synchronisiert.
- **Abmelden:** In den Einstellungen unter **Abmelden**. Das widerruft den Zugriff bei Google und
  schaltet zurück auf Weg 2.
