# Radio+

Minimalistisches Internetradio für Android ab 8.0. Inspiration: klassisches funktionales Industriedesign – warmes Weiß, Anthrazit und Orange. Eigenständiges Design, keine Verbindung zu Braun.

## Installation
[Radio+ als APK herunterladen](https://github.com/lupperma-pixel/radio-plus/raw/refs/heads/main/downloads/RadioPlus.apk)

Die Installation aus dem Browser ggf. in den Android-Einstellungen erlauben. Die APK ist bereits signiert. Bei Updates dieselbe Signatur verwenden, damit die Sender erhalten bleiben.

## Funktionen
- Weltweite Sendersuche über die öffentliche Radio-Browser-API (Name, Land, Genre).
- Beliebig viele Radiosender: bis sechs Plätze werden freie Kacheln angezeigt, ab sechs belegten Plätzen nur gespeicherte Sender. Neue Sender über die Sendersuche hinzufügen. Tippen zum Belegen oder Abspielen; lange halten und direkt auf einen anderen Speicherplatz ziehen (belegte Plätze tauschen). Zum Entfernen auf den beim Ziehen sichtbaren Papierkorb ziehen.
- Manuell startbarer Automodus über das Autosymbol: bis zu acht separat in den Einstellungen unter „Automodus konfigurieren“ ausgewählte, frei anordenbare Favoriten (Radiosender oder Spotify-Playlist-Verknüpfungen, beliebig gemischt). Die erste Belegung übernimmt bis zu acht vorhandene Sender; die Ansicht passt sich ohne Scrollen an Hoch- und Querformat an. Ein aus der normalen Radiosammlung vollständig gelöschter Sender entfällt auch im Automodus. Große Kacheln mit verfügbaren Senderlogos, dunkle Oberfläche, gedimmtes Display (Systemhelligkeit umschaltbar) und Display bleibt im Vordergrund an. Logos werden lokal zwischengespeichert; fehlen sie, bleibt der Sendername sichtbar. Nur im Stand bedienen.
- Radio im Hintergrund; native Android-Mediensteuerung, Sperrbildschirm und Benachrichtigung.
- Titel/Interpret, sofern der Stream ICY-Metadaten liefert. Fehlt der Titel, wird die Zeile ausgeblendet.
- Systemlautstärke, Bluetooth-Ausgabe, frei wählbare Darstellung (System, Hell, Dunkel).
- Einstellungen: datensparende Sendersuche (bis 96 kbit/s), optionale Wiedergabe nur im WLAN und Sleep-Timer (15/30/60/90 Minuten).
- Tägliche Updateprüfung (Internet); manuell in den Einstellungen.
- „Radio+ teilen“ in den Einstellungen: direkter Downloadlink zur jeweils neuesten signierten APK über die Android-Teilen-Funktion.
- Kein Konto, keine App-Werbung, keine Analyse- oder Tracking-SDKs.

## Spotify-Playlist-Verknüpfungen (experimentell)
In Spotify bei einer Playlist „Teilen → Link kopieren“ auswählen; in Radio+ unter Einstellungen → Automodus konfigurieren → Kachel hinzufügen → Spotify-Playlist einen Namen und den vollständigen `https://open.spotify.com/playlist/…`-Link (oder die öffentliche Spotify-Playlist-URI) eintragen. Das Acht-Kachel-Limit gilt für beide Quelltypen zusammen. Auf eine Spotify-Kachel im Konfigurationsmenü tippen, um sie zu bearbeiten.
- Radio+ speichert ausschließlich den eingegebenen Namen und die Playlist-ID lokal. Kein Spotify-Login, keine Spotify-API, keine Übernahme von Audiodateien, keine Spotify-Cover-Abfragen. Die Original-App ist für die gesamte Spotify-Wiedergabe verantwortlich; Radio+ ist kein Spotify-Client.
- Bei Auswahl wird das Internetradio beendet. Radio+ versucht eine reguläre Android-Mediensitzung der installierten Spotify-App zu nutzen, sofern sie verfügbar ist und den Befehl für eine Medien-URI bzw. Medien-ID meldet. Eine öffentlich angebotene Android-MediaBrowser-Verbindung wird nur genutzt, wenn die App sie gestattet. Falls der Befehl nicht unterstützt wird oder keine erkennbare Reaktion erfolgt, öffnet Radio+ einen normalen Spotify-Deep-Link; die experimentelle öffentliche URI-Form mit `:play` bittet um Wiedergabe. Das Verhalten ist nicht durch Spotify garantiert. Über die Pfeiltaste kann der normale Playlist-Link geöffnet werden.
- Im Konfigurationsmenü lässt sich optional der Android-Benachrichtigungszugriff für die Mediensteuerung freigeben. Die App verarbeitet keine Benachrichtigungsinhalte und verwendet ausschließlich die Mediensitzung von Spotify; der Zugriff ist jederzeit in Android widerrufbar. Play/Pause erscheint nur, wenn die aktive Sitzung entsprechende Befehle unterstützt. Ohne diese Freigabe funktionieren die Links weiterhin.
- Je nach Spotify-Version und Berechtigungen ist möglicherweise ein manueller Start in Spotify und eine Rückkehr per Android-Zurück-Taste oder App-Wechsel nötig. Radio+ bleibt bei einem unterstützten Hintergrundbefehl im Automodus. Die standardmäßig aktive, abschaltbare Testoption „Automatische Rückkehr“ bittet Android nach dem vom Nutzer ausgelösten Öffnen des Links einmalig und unmittelbar, die eigene Radio+-Aufgabe wieder in den Vordergrund zu holen (ActivityManager.AppTask.moveToFront). Android kann diese Bitte ablehnen; es gibt keine erzwungene spätere Rückkehr, keine Overlays und keine Bedienungshilfen-Automatisierung. Über die Pfeiltaste lässt sich Spotify bei Bedarf ausdrücklich im Vordergrund öffnen. Ein garantierter Start beim ersten Playlist-Titel oder eine Bestätigung der exakten Playlist ist mit diesen OS-Funktionen nicht möglich. Die Spotify-Kachel zeigt die ausgewählte Verknüpfung, nicht eine verifizierte Spotify-Wiedergabeliste. Praxistest zunächst im Stand durchführen.
- Beim Wechsel zurück zum Radio wird Spotify nach Möglichkeit über die Android-Mediensitzung pausiert; ansonsten übernimmt Android die normale Audio-Fokus-Steuerung.

## Echo verbinden
„Alexa, Bluetooth koppeln“ sagen, dann in Radio+ die Einstellungen öffnen und „Bluetooth & Audiogeräte“ wählen. Den Echo mit Android koppeln und für Medien-Audio verbinden. Die App spielt über die Systemausgabe. Direkte Alexa-WLAN-/Cast-/Multiroom-Wiedergabe ist nicht integriert.

## Hinweise
Internetverbindung erforderlich; kein terrestrischer DAB+-Empfang. Senderverfügbarkeit, Geoblocking und senderseitige Werbung sind vom Anbieter abhängig. Unterstützt werden die vom Android-Mediaplayer unterstützten Streamingformate. ICY-Metadaten sind nicht bei allen Streams verfügbar. Die IP-Adresse wird technisch bedingt an Radio Browser, die ausgewählten Streamanbieter sowie GitHub bei der Updateprüfung und ggf. an die von Radio Browser angegebenen Logo-Anbieter übertragen. Manche offizielle Radio-Streams verwenden HTTP statt HTTPS. Senderdaten und Favoriten werden lokal auf dem Gerät gespeichert; keine personenbezogenen Daten werden von Radio+ gespeichert oder an einen eigenen Server übertragen.

## Build
Android SDK Platform 35, SDK Build Tools und JDK 17+ installieren. Ohne externe Bibliotheken:
```bash
export ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
export BUILD_TOOLS="$ANDROID_HOME/build-tools/35.0.0"
./build.sh
```
Ergebnis: build/RadioPlus-unsigned.apk. Für eine signierte Aktualisierung müssen die **privat aufbewahrte** Original-Keystore-Datei und ihr Passwort über RADIOPLUS_KEYSTORE und RADIOPLUS_KEY_PASSWORD bereitstehen. Private Schlüssel gehören nicht in dieses Repository. Die veröffentlichte APK liegt in downloads/. Die Versionsnummern in AndroidManifest.xml, MainActivity.java und downloads/version.json bei jeder Veröffentlichung erhöhen.
