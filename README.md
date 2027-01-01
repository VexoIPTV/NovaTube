# VexoTube

YouTube-Client nur für **Android TV** (Kotlin, Jetpack Compose, Media3/ExoPlayer, NewPipeExtractor).
Kein Google-Konto, keine Werbung, Bedienung komplett mit der Fernbedienung.

> **Stand (2.0.11):** Der Build läuft über GitHub Actions. Auf einem echten Fernseher getestet ist vieles noch nicht
> (Startseite nach dem Verlauf, automatische Qualität, Kanal-Gruppen, Kapitel mit Vorschaubildern, Warteschlange, Fehlerprotokoll, Reihe „Ähnliche Videos“ im Player, Weiterschauen auf dem Startbildschirm, Menü bei langem OK, Profile und PIN, Kommentare, Abo-Import, Hintergrund-Wiedergabe, automatische Bildrate,
> Handy-Fernbedienung, Auto-Update, DeArrow-Bilder).
> Rechne mit Fehlerbehebung nach den ersten Tests auf dem Gerät.

## Funktionen

- **Flottere Steuerung (2.0.11):** Scrollen und Fokus-Vergrößerung sind straffer eingestellt (vorher liefen die Listen dem Fokus hinterher). Die Startseite berechnet beim Durchklicken nicht mehr alle sichtbaren Karten neu, die Einstellungen tauschen den rechten Bereich erst, wenn die Auswahl kurz stillsteht, und das Vorladen der Videoinfos läuft mit niedrigerer Priorität und erst nach 0,7 s Ruhe.
- **Schnellerer Start (2.0.10):** Ein Baseline-Profil sagt dem Gerät vorab, welche Teile der App beim Start und beim ersten Scrollen gebraucht werden. Dadurch wird der Code früher übersetzt, und die App startet und scrollt gerade auf schwachen Boxen flüssiger. Dazu läuft bei jedem Push ein Testlauf auf simulierten Android-Geräten (7 und 11), der Bildschirmfotos und Logcat als Artefakt ablegt.
- **Karte wächst zum Video (2.0.9):** Beim Öffnen eines Videos wächst das Vorschaubild der Karte weich auf Vollbild und geht in den Player über (bei „Reduziert“ nur Einblenden, bei „Aus“ nichts).
- **Ruckel-Messung (2.0.9):** Die App misst pro Bildschirm, wie viele Bilder langsam oder ruckelnd waren. Die Zahlen stehen in Einstellungen → Fehlerprotokoll unter „Ruckeln seit dem App-Start“ (auch am Handy in der Protokoll-Datei).
- **Gegen die YouTube-Sperre (2.0.8):** Meldet YouTube „Anmelden, um zu bestätigen, dass du kein Bot bist“, erklärt die App die IP-Sperre verständlich, probiert im Automatik-Modus einmal die andere Adressart (IPv6, falls vorhanden), lädt in der Sperre nichts mehr auf Verdacht vor und lädt sonst nur noch ein Video zugleich vor. In den Einstellungen unter „Netzwerk“ lässt sich die Adressart fest wählen.
- **Lesbares Fehlerprotokoll (2.0.7):** Die Anzeige in den Einstellungen zeigt vom letzten Eintrag den Fehlernamen, Version und Gerät, die ersten Aufrufzeilen und alle Zeilen aus dem eigenen Code, dazu die Liste der letzten Einträge. Vorher war nur das Ende der Datei zu sehen, und der Fehlername oben fehlte.
- **Neue Einstellungen und neuer Player (2.0.6):** Die Einstellungen sind in acht Kategorien geteilt (Allgemein, Wiedergabe & Qualität, Audio & Untertitel, Inhalte & Startseite, Profile, Daten & Backup, Netzwerk & Fernbedienung, Über & Update): links die Liste, rechts die Zeilen der gewählten Kategorie, An/Aus als Schalter. Der Player zeigt unten eine Glasfläche mit Zeit, Restzeit, Kapitelnamen unter der Leiste, beschrifteten Tasten (Vorheriges, Zurück, Pause, Vor, Nächstes, Untertitel, Qualität, Tempo, Kanal, Vorschläge, Mehr), Uhrzeit oben rechts und einer Karte „Als Nächstes“.
- **Weicheres Spulen und Öffnen (2.0.5):** Die Suchleiste gleitet beim Spulen und beim Abspielen jedes Bild weiter, statt in Schritten zu springen. Das Vorschaubild folgt der Leiste, behält das letzte Bild, bis das nächste geladen ist, und blendet ein und aus. Beim Öffnen eines Videos blendet ein schwarzer Vorhang über der Liste ein, Vorschaubild und Titel wachsen heran und blenden am Ende weich aus. Der Lade-Kreisel erscheint erst nach einem Moment und blinkt bei kurzem Puffern nicht mehr. Bei „Reduziert“ kürzer, bei „Aus“ ohne Animation.
- **Schneller zum Kanal (2.0.4):** Im Player gibt es in der Steuerleiste einen Knopf „Kanal“. Im Menü einer Videokarte (OK lange drücken) steht „Zum Kanal“ jetzt ganz oben und hat sofort den Fokus. Wird der Speicher knapp, steht das im Fehlerprotokoll.
- **Robuster im Alltag (2.0.3):** Das Laden der Videoinfos bricht nach 30 Sekunden mit klarer Meldung ab. Kehrt das Netz nach einem Ausfall zurück, laden Fehlerseiten und das Video von selbst neu. Kurze Aussetzer in Suche, Kanälen und Listen werden einmal wiederholt. Ändert YouTube etwas, sagt die App das verständlich und sucht ein Update. Ein beschädigter Eintrag in Verlauf, Abos oder Playlists macht nicht mehr die ganze Liste leer (der Rohtext bleibt als „.defekt“ erhalten), und der Verlauf wird beim Schauen seltener komplett neu geschrieben. Stürzt die App zweimal kurz nach dem Start ab, setzt der sichere Start Größe, Bildrand, Animationen, HDR und Lautstärke-Angleichung zurück; nach einem Absturz zeigt die App einen Hinweis. Das Update wird erst als vollständige Datei abgelegt.
- **Erholung bei Verbindungsaussetzern:** Kommt vom Videoserver gar keine Antwort (WLAN-Aussetzer, Standby), verwirft der Player einmal die alten Verbindungen und holt frische Adressen, statt alle Versuche nacheinander in die Zeitgrenze laufen zu lassen. Das Ladeprotokoll nennt jetzt die Fehlerart.
- **Verbindung testen** (Einstellungen): prüft Netz, Videoserver, Tempo, IPv4/IPv6-Bindung der Stream-Adresse und die Decoder des Geräts, zeigt eine Ampel mit Empfehlung und schreibt das Ergebnis ins Fehlerprotokoll.
- **Einrichtungs-Assistent** beim ersten Start (Aussehen, Wiedergabe, Abos vom Handy übernehmen) und **QR-Code** für die Handy-Fernbedienung in den Einstellungen.
- **Animationen** in drei Stufen (Voll, Reduziert, Aus), dazu **Größe der Oberfläche** (90 bis 130 %), **Bildrand** gegen Overscan und „Zurück noch einmal drücken zum Beenden“.
- **Player:** Wiederholen (Video oder Playlist), Untertitel-Stil (Größe, Hintergrund, Farbe), Tonspur wählbar (Original oder Gerätesprache), „Lautstärke angleichen“ (ab Android 9) und **HDR bevorzugen** (Test, standardmäßig aus).
- **Automatische Tests:** über 150 Tests laufen bei jedem Build mit (Logik, Import, Formate, Scroll-Berechnung).
- **Weichere Bewegung:** Die Auswahl federt leicht, Reihen und Listen gleiten sanft und zeigen schon ein Stück der nächsten Karte, Seiten und Menüs blenden ein, die Seitenleiste klappt weich auf.
- **Neue Videos der Abos:** Ein Hinweis oben rechts auf der Startseite und ein Zähler an „Abos“ in der Seitenleiste zeigen, was seit dem letzten Besuch der Abo-Seite erschienen ist. Es gibt keine Benachrichtigung außerhalb der App.
- **Bild im Bild:** Im Player unter „Mehr“ verkleinert sich das Video in ein Fenster am Rand, sofern das Gerät es unterstützt (Fire TV nicht).
- **Kanalbilder in den Karten:** Jede Videokarte zeigt links unter dem Bild das runde Kanalbild (ohne Bild der Anfangsbuchstabe).
- **Farben:** In den Einstellungen sind Akzentfarbe (Rot, Blau, Grün, Orange, Violett) und reines Schwarz für OLED-Fernseher wählbar.
- **Sprachsuche per Mikrofontaste:** Kommt die Taste der Fernbedienung bei der App an, öffnet sie die Suche mit Spracheingabe. Dazu mehr Medientasten (Stopp, 30 Sekunden vor und zurück).
- **Position merken:** Aus Video, Kanal oder Playlist zurück landet man wieder an derselben Stelle (Scrollposition und Auswahl).
- **Große Vorschau oben auf Start:** Bild, Titel und Infos des Videos, das gerade ausgewählt ist. Dazu Schimmer-Platzhalter und weiche Übergänge.
- **Startseite nach deinem Verlauf:** oben „Für dich“ (passt zu mehreren der zuletzt gesehenen Videos), „Neu von Kanälen, die du oft schaust“ und „Weil du … geschaut hast“. Rechnet nur auf dem Gerät, in den Einstellungen abschaltbar.
- **Start:** Videozeilen im Stil von YouTube TV (weißer Fokusrahmen, rote Akzente) für Weiterschauen, Abos, Live, Musik, Gaming, Filme
- **Suche:** Eingabe mit Vorschlägen und letzten Suchen, Ergebnisse als Raster (Videos oder Kanäle), automatisches Nachladen
- **Kanäle:** Kopfbereich mit Banner, Abonnieren-Knopf, Videoliste
- **Abos:** gemeinsamer Feed aller abonnierten Kanäle (lokal gespeichert, kein Konto nötig), schnell über die
  RSS-Feeds der Kanäle, neue Videos tragen ein „NEU“. **Import** aus YouTube (Takeout, abos.csv), NewPipe, FreeTube
  oder OPML über die Handy-Seite
- **Menü zu jedem Video** (OK lange drücken oder Menütaste): Später ansehen, Zu Playlist, Zum Kanal, Kanal ausblenden,
  Aus dem Verlauf entfernen
- **Gesehen:** gesehene Videos erscheinen abgedunkelt mit „GESEHEN“ (oder werden im Abo-Feed ausgeblendet); im Menü eines
  Videos von Hand setzbar
- **Weiterschauen auf dem Startbildschirm** von Android TV (angefangene Videos, Klick setzt fort; nicht auf Fire TV,
  auf Google TV je nach Gerät)
- **Ähnliche Videos:** im Player nach unten drücken zeigt eine Reihe mit passenden Videos unter der Steuerung (nach oben schließt sie)
- **Warteschlange:** im Videomenü „Als Nächstes abspielen“ oder „Ans Ende der Warteschlange“; sie läuft vor Playlist und Vorschlägen
  (Anzeige im Player unter „Mehr“, Abspielen über den Tab Playlists; sie bleibt nur bis zum Beenden der App)
- **Fehlerprotokoll:** Abstürze und nicht abspielbare Videos werden gespeichert (Einstellungen oder am Handy über die Fernbedienungs-Seite)
- **Kapitel mit Vorschaubildern** und **Videobeschreibung** im Player (Menü „Mehr“)
- **Kanal-Gruppen** bei den Abos (zum Beispiel Musik, Gaming): Reiter über den Kanälen, filtert Kanäle und Feed;
  einen Kanal mit OK lange drücken ordnet ihn Gruppen zu
- **Automatische Qualität:** bei Rucklern wird die Auflösung gesenkt und nach stabiler Wiedergabe vorsichtig wieder angehoben
  (abschaltbar; eine im Player gewählte Qualität bleibt)
- **Kommentare** im Player (Menü „Mehr“), mit Nachladen
- **Profile** (bis zu 5, je mit eigenen Abos, Verlauf, Playlists und Einstellungen) mit optionaler **PIN** –
  ein Zugangsschutz, kein Jugendschutz: Inhalte werden nicht gefiltert
- **Verlauf:** zuletzt gesehen, mit Fortschrittsbalken; Videos setzen dort fort, wo du aufgehört hast
- **Player:** bis 4K (VP9/AV1/H.264), Qualitätswahl, Tempo 0,5×–2×, Untertitel, Live per HLS,
  SponsorBlock (überspringt Sponsor, Eigenwerbung, Intro, Abspann), automatisch nächstes Video
- **Schneller Start:** Videoinfos werden beim Fokussieren einer Karte vorgeladen; vor dem Abspielen prüft ein
  Schnelltest, welche Anfrage-Art YouTube annimmt; geladen wird in kleinen Stücken (DASH wie NewPipe)
- **Kapitel** in der Suchleiste (Kanal hoch/runter springt zwischen ihnen), **Dislikes** (Return YouTube Dislike),
  **Schlaf-Timer**, **Statistik und Ladeprotokoll** (Menü „Mehr“ im Player)
- **Playlists:** eigene Playlists und „Später ansehen“, YouTube-Playlists in der Suche und auf Kanälen, Abspielliste mit Autoplay
- **Kanäle mit Tabs** (Videos, Live, Playlists …), Shorts lassen sich ausblenden
- **Player:** Codec-Wahl (H.264/VP9/AV1, nur was das Gerät kann), Nur-Ton-Modus, Hintergrund-Wiedergabe,
  Bildformat (einpassen/Zoom/strecken), Vorschaubilder beim Spulen, automatische Bildrate (Fernseher auf 24/25/30/50/60 Hz stellen)
- **SponsorBlock** mit wählbaren Kategorien, **DeArrow** (sachliche Titel und Vorschaubilder, optional)
- **Sprachsuche** (wenn das Gerät eine Spracherkennung hat)
- **Handy-Fernbedienung:** kleiner Webserver im WLAN (aus, solange nicht eingeschaltet; PIN-geschützt):
  Links abspielen, suchen, Play/Pause, Spulen, Tempo, Backup laden und einspielen, Abos importieren
- **Backup** (Datei im App-Ordner oder über die Handy-Fernbedienung) und **Auto-Update** (prüft `download/version.json` auf GitHub,
  lädt die APK und startet die Installation)
- **Einstellungen:** Auflösung, Videoformat, SponsorBlock-Kategorien, Autoplay, Untertitel, Dislike-Zahlen, Shorts,
  DeArrow, Hintergrund-Wiedergabe, Bildrate, Fernbedienung, Update, Backup

## Selbstreparatur

- **YouTube-Wächter** (`.github/workflows/waechter.yml`): läuft täglich auf GitHub. Er testet mit dem eingebauten Extractor, ob YouTube
  noch Videoinfos, Suche und Stream-Daten liefert, und sucht nach einer neueren NewPipeExtractor-Version. Gibt es eine (und besteht sie den Test
  oder wird nur vom Test-Server ausgesperrt), baut er die App neu, signiert sie mit dem festen Schlüssel und veröffentlicht sie.
  Dafür müssen die Secrets `NOVA_KEYSTORE_B64` und `NOVA_KEYSTORE_PASSWORD` im Repository hinterlegt sein; ohne sie wird nur gebaut und gemeldet.
- **In der App:** Meldet der Player einen Fehler, sucht VexoTube selbst nach einem Update und bietet es gleich an.
- Grenzen: Ändert YouTube etwas, das der Extractor noch nicht kann, hilft kein Wächter, bis die Entwickler von NewPipe nachziehen.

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

Lokal: `./gradlew assembleRelease` (JDK 17, Android SDK 35). Die APK aus dem Workflow ist mit einem zufälligen Debug-Schlüssel signiert.
Die Datei unter `download/NovaTube.apk` wird nach dem Bauen mit einem festen Schlüssel neu signiert, damit Updates über die
installierte App gehen. Der Schlüssel liegt bewusst nicht im Repository.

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
- **Streams im Player:** `YoutubeDataSource` ahmt die Anfragen von NewPipe nach (POST, `rn`, passende Header, OkHttp).
  `StreamProbe` testet vorab die Anfrage-Arten; der Player fällt bei Fehlern sofort auf andere Wege zurück
  (andere Anfrage-Art, niedrigere Auflösung, Video mit Ton, HLS). Bei einem Fehler zeigt der Bildschirm ein
  Ladeprotokoll mit den HTTP-Codes. Ob die Wiedergabe auf einem echten Gerät klappt, lässt sich nur dort prüfen.
- **Startseite:** YouTube hat die „Trends“-Seite entfernt. Die Zeilen nutzen Live/Musik/Gaming/Filme
  und weichen bei leeren Ergebnissen auf Suchen aus.
- **Nutzungsbedingungen:** Inoffizielle Clients verstoßen gegen die YouTube-Nutzungsbedingungen.
  Nur für den privaten Gebrauch gedacht, nicht für den Play Store.
- Name und Paket (`app.novatube.tv`) lassen sich in `strings.xml`, `app/build.gradle.kts` und den Ordnern unter `java/` ändern.
