# GENESIS 37.0.0 — Jeder Link wird erkannt, Uhr und Timer öffnen sich wirklich, Videos und Töne, ihr Gesicht als Symbol

Installiert sich direkt über v35 oder v36 (gleiche Signatur). Deine Daten bleiben erhalten.

**Behoben nach deinem Test von 36.0.0**
- Links: Jede Nachricht mit einem Link führt jetzt zur Frage, ob sie die Seite lesen soll, egal was sonst dabeisteht und auch mit Zeilenumbruch. Vorher antwortete das Sprachmodell „Ich kann keine Links öffnen“.
- „Check this link and show me all pictures“ liest die Seite und zeigt danach direkt die nummerierten Bilder, ohne zweite Nachfrage. Das geht auch bei Seiten, die fast nur aus Bildern bestehen.
- „Open the clock app“ öffnet jetzt wirklich die Uhr, auch wenn sie auf deinem Handy „Uhr“ heißt. Gleiches gilt für Kamera, Einstellungen, Kalender, Kontakte, Galerie, Rechner, Dateien, Nachrichten, Musik, E-Mail und Browser.
- Findet sie eine App nicht, sagt sie das klar, statt so zu tun, als hätte sie sie geöffnet.
- Timer und Wecker: Die Uhr-App öffnet sich jetzt sichtbar mit dem Wert. In 36.0.0 wurde der Timer nur still im Hintergrund übergeben.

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

**Deine Inhaltsregeln gelten auch für Bilder und Videos aus dem Netz**
- Inhalte für Erwachsene sind nicht eingeschränkt, auch gezeichnete.
- Übersprungen wird, was die Schlagwörter der Seite als Minderjährige, Tiere, die ausgeschlossenen Themen oder als echte oder gefälschte Personen ausweisen. Die Antwort nennt die Anzahl.
- Auf einer Erwachsenen-Seite holt sie nur Bilder, deren Schlagwörter sie prüfen kann. Bilder ganz ohne Schlagwörter überspringt sie dort.
- Normale Seiten und normale Bilder sind davon nicht betroffen.

**Schutz**
- Nur öffentliche HTTPS-Dateien, die Zugriffsregeln der Seite werden beachtet, keine Anmeldung, kein Umgehen von Sperren oder Kopierschutz.
- Medien, die eine Seite erst per Skript nachlädt, sieht sie nicht. Seiten, die automatisches Lesen verbieten oder eine Anmeldung verlangen, liest sie nicht und sagt das.

**Ehrlich zum Teststand**
- Auf dem Computer geprüft: 26 Python- und 57 Java-Prüfungen, darunter genau deine Nachrichten aus den Bildschirmfotos. Die App wurde gebaut und startet im Emulator.
- Noch nicht auf einem Handy geprüft: ein echter großer Download, das Speichern unter Filme und Musik, und wie das Symbol auf deinem Startbildschirm zugeschnitten wird.

---

**English, short:** After she has read a link, write "Show me all videos" (or sounds, music): she lists them numbered. A number downloads a file the page offers openly (Movies/GENESIS or Music/GENESIS); streams, players of other services and protected media are only opened for watching or listening. Your picture is now the app icon and appears in notifications, the widget and the welcome screen. Tested on a computer, not yet on a phone.
