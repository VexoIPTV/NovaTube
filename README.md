# NovaTube

YouTube-Client nur für **Android TV** (Kotlin, Jetpack Compose, Media3/ExoPlayer, NewPipeExtractor).
Kein Google-Konto, keine Werbung, Bedienung komplett mit der Fernbedienung.

> **Stand:** Der Code wurde geschrieben, aber noch nie kompiliert oder auf einem Gerät getestet.
> Rechne mit einer Runde Fehlerbehebung nach dem ersten Build.

## Funktionen

- **Start:** Videozeilen im Stil von YouTube TV (weißer Fokusrahmen, rote Akzente) für Weiterschauen, Abos, Live, Musik, Gaming, Filme
- **Suche:** Eingabe mit Vorschlägen und letzten Suchen, Ergebnisse als Raster (Videos oder Kanäle), automatisches Nachladen
- **Kanäle:** Kopfbereich mit Banner, Abonnieren-Knopf, Videoliste
- **Abos:** gemeinsamer Feed aller abonnierten Kanäle (lokal gespeichert, kein Konto nötig)
- **Verlauf:** zuletzt gesehen, mit Fortschrittsbalken; Videos setzen dort fort, wo du aufgehört hast
- **Player:** bis 4K (VP9/AV1/H.264), Qualitätswahl, Tempo 0,5×–2×, Untertitel, Live per HLS,
  SponsorBlock (überspringt Sponsor, Eigenwerbung, Intro, Abspann), automatisch nächstes Video
- **Einstellungen:** maximale Auflösung, SponsorBlock, Autoplay, automatische Untertitel

## Fernbedienung im Player

| Taste | Steuerung ausgeblendet | Steuerung sichtbar |
|---|---|---|
| Links / Rechts | Spulen (10 s, bei Dauerdruck schneller) | Auf der Zeitleiste spulen, sonst Knopf wechseln |
| Hoch / Runter | Steuerung zeigen | Zwischen Zeitleiste und Knöpfen wechseln |
| OK | Pause / Weiter | Gewählten Knopf drücken |
| Zurück | Player verlassen | Seitenleiste schließen, dann Steuerung ausblenden |
| Medientasten | Play/Pause, Vor/Zurück spulen, Nächstes Video | wie links |

## APK bauen (ohne Android Studio)

1. Neues GitHub-Repository anlegen und den **Inhalt** dieses Ordners hochladen (nicht den Ordner selbst).
2. Im Repository auf **Actions → „APK bauen“ → Run workflow** gehen (läuft auch bei jedem Push auf `main`).
3. Nach ein paar Minuten unter dem Lauf das Artefakt **NovaTube-APK** herunterladen und entpacken.
4. `NovaTube.apk` auf den Fernseher bringen (z. B. mit „Send Files to TV“ oder per USB-Stick) und installieren.
   Unbekannte Quellen müssen auf dem Fernseher erlaubt sein.

Lokal: `./gradlew assembleRelease` (JDK 17, Android SDK 35). Die APK ist mit dem Debug-Schlüssel signiert,
reicht also für Sideloading, nicht für den Play Store.

## Aufbau

```
app/src/main/java/app/novatube/
  NovaApp.kt, MainActivity.kt      Start, NewPipe-Initialisierung, Bild-Cache
  data/                            YouTubeRepo (Suche, Kanal, Streams), Store (Verlauf, Abos, Einstellungen),
                                   SponsorBlock, NovaDownloader (HTTP für NewPipe), Models, Format
  player/                          PlayerController (ExoPlayer, Rückfallkette, SponsorBlock),
                                   Streams (Auswahl der Streams), YoutubeDataSource (Header, POST-Format)
  ui/                              NovaRoot (Navigation), Home/Search/Channel/Library/Watch-Screen,
                                   Components, VideoCard, Sidebar, Theme
```

## Bekannte Risiken

- **YouTube ändert sich ständig.** Bricht die Wiedergabe oder Suche, hilft meist ein Update von
  `newpipe = "…"` in `gradle/libs.versions.toml` (aktuelle Version: github.com/TeamNewPipe/NewPipeExtractor/releases).
- **Streams im Player:** `YoutubeDataSource` ahmt die Anfragen des Web-Clients nach. Klappt das nicht,
  fällt der Player automatisch auf andere Wege zurück (anderer Anfragetyp, niedrigere Auflösung, Video mit Ton, HLS).
  Die Fehlermeldung nennt dann den HTTP-Code.
- **Startseite:** YouTube hat die „Trends“-Seite entfernt. Die Zeilen nutzen Live/Musik/Gaming/Filme
  und weichen bei leeren Ergebnissen auf Suchen aus.
- **Nutzungsbedingungen:** Inoffizielle Clients verstoßen gegen die YouTube-Nutzungsbedingungen.
  Nur für den privaten Gebrauch gedacht, nicht für den Play Store.
- Name und Paket (`app.novatube.tv`) lassen sich in `strings.xml`, `app/build.gradle.kts` und den Ordnern unter `java/` ändern.
