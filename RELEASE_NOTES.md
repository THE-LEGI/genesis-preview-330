# GENESIS 37.0.0 — Videos und Töne einer Webseite, und ihr eigenes Gesicht als App-Symbol

Installiert sich direkt über v35 oder v36 (gleiche Signatur). Deine Daten bleiben erhalten.

**Videos, Musik und Töne einer Seite**
1. Schick ihr einen Link und bestätige das Lesen wie bisher.
2. Schreib „Zeig mir alle Videos“ (oder „… alle Sounds“, „… die Musik der Seite“). Sie fragt einmal nach und listet dann nummeriert auf, was die Seite enthält.
3. Hinter jedem Eintrag steht „herunterladbar“ oder „nur ansehen oder anhören“.
4. Schreib eine Nummer („2“ oder „Video 2“):
   - Eine Datei, die die Seite offen anbietet, lädt sie unverändert auf dein Handy: Videos nach Filme/GENESIS, Töne nach Musik/GENESIS (zuerst auf die Karte, wenn sie als Zuhause gewählt ist). Darunter erscheint „▶ Datei öffnen“.
   - Alles andere (Streams, YouTube und andere Player, geschützte Medien) lädt sie nicht herunter, sondern öffnet es dir zum Ansehen oder Anhören.
- Stopp bricht einen Download ab und entfernt die halbe Datei. Grenze: 700 MB und 15 Minuten pro Datei.
- Bilder und GIFs gehen weiter über „Zeig mir alle Bilder“. „Bild 3“ meint immer ein Bild, „Video 3“ immer ein Video; eine nackte Zahl gehört zur zuletzt gezeigten Liste.

**Ihr Bild**
- Dein Bild ist jetzt das App-Symbol (auch in der Liste der letzten Apps und in den Einstellungen).
- Es erscheint groß in allen GENESIS-Benachrichtigungen, im Widget und über „Wie kann ich helfen?“.
- Das winzige Zeichen ganz oben in der Statusleiste bleibt ein einfaches Symbol: Android zeigt dort nur einfarbige Umrisse, ein Foto würde als weißer Fleck erscheinen.

**Schutz**
- Nur öffentliche HTTPS-Dateien, die Zugriffsregeln der Seite werden beachtet, keine Anmeldung, kein Umgehen von Sperren oder Kopierschutz.
- Medien, die eine Seite erst per Skript nachlädt, sieht sie nicht.

**Ehrlich zum Teststand**
- Auf dem Computer geprüft: 23 Python-Prüfungen (finden, offen oder nur ansehen, Download Stück für Stück, Abbruch, Schutzregeln) und 43 Java-Prüfungen (Sätze und Nummern). Die App wurde gebaut und startet im Emulator.
- Noch nicht auf einem Handy geprüft: ein echter großer Download, das Speichern unter Filme und Musik, und wie das Symbol auf deinem Startbildschirm zugeschnitten wird.
- Die Prüfung im Emulator war bei 36.0.0 einmal ohne Grund fehlgeschlagen und beim zweiten Lauf gut; sie meldet ab jetzt genau, was sie gesehen hat.

---

**English, short:** After she has read a link, write "Show me all videos" (or sounds, music): she lists them numbered. A number downloads a file the page offers openly (Movies/GENESIS or Music/GENESIS); streams, players of other services and protected media are only opened for watching or listening. Your picture is now the app icon and appears in notifications, the widget and the welcome screen. Tested on a computer, not yet on a phone.
