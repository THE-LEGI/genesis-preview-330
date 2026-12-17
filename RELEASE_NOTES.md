# GENESIS 36.0.0 — Alle Bilder einer Webseite in bester Auflösung; Karte, Route und Apps per Chat öffnen

Installiert sich direkt über v34 oder v35 (gleiche Signatur). Deine Daten bleiben erhalten.

**So benutzt du es**
1. Schick ihr einen Link und bestätige das Lesen wie bisher.
2. Schreib danach „Zeig mir alle Bilder“. Sie fragt einmal nach und holt dann bis zu 40 Bilder der Seite.
3. Du bekommst eine nummerierte Liste mit Beschriftung und Größe und darunter eine Leiste mit den nummerierten Vorschaubildern.
4. Schreib eine Nummer („3“ oder „Bild 3“) oder tippe ein Vorschaubild an. Sie holt dieses Bild in der größten Version, die die Seite anbietet, zeigt es im Chat und speichert es unverändert unter Bilder/GENESIS. Ist die Speicherkarte als Zuhause gewählt, versucht sie zuerst die Karte.

**Wie sie die beste Auflösung findet**
- Sie probiert die verlinkte Originaldatei, den größten Eintrag der Bildquellen, die unskalierte Adresse (zum Beispiel ohne „-300x200“ oder ohne Größenangabe) und bei Wikimedia das Original.
- Sie vergleicht die echten Pixelmaße und behält die größte Datei, unverändert. Die Antwort nennt Maße und Größe und sagt ehrlich, wenn es nichts Größeres gibt.

**Alle Bilder ansehen**
- „Sieh dir alle Bilder an“ lässt das Sehmodell jedes Bild der Seite beschreiben (braucht ein „Eyes“-Modell, etwa 1–3 Minuten pro Bild). Stopp behält, was sie bis dahin gesehen hat. Die Beschreibungen werden als verschlüsselte Notiz behalten.

**Neu: Dinge auf dem Handy öffnen (einfach in den Chat schreiben)**
- „Öffne Google Maps“, „Zeig mir den Kölner Dom auf der Karte“, „Navigiere nach Berlin Hauptbahnhof“, „Wie komme ich nach Hamburg?“
- „Öffne YouTube“, „Starte die Kamera“, „Spotify öffnen“ (jede installierte App mit ihrem Namen).
- „Erstelle einen Timer für 2 Minuten“ und „Stell einen Wecker auf 7:30“ (starten direkt in der Uhr-App), „Ruf 030 1234567 an“ (öffnet nur die Telefon-App, den Anruf startest du selbst).
- „Suche auf YouTube nach …“, „Google nach …“.
- Sie übergibt die Anfrage sichtbar an die passende App und schreibt in den Chat, was sie getan hat. Sie bedient die andere App nicht selbst und liest dort nichts mit. Ortssuche und Route gehen dabei an Google Maps.
- Normale Fragen wie „Was ist Google Maps?“ bleiben normale Fragen.

**Grenzen und Schutz**
- Nur öffentliche HTTPS-Bilder; die Zugriffsregeln der Seite (robots.txt) werden beachtet; keine Anmeldung, keine Cookies, keine Umgehung von Sperren. Größenlimit 30 MB pro Bild.
- Bilder, die eine Seite erst per Skript nachlädt, sieht sie nicht.
- Die Liste gilt für die zuletzt gelesene Seite, bis zur nächsten Recherche oder zum Neustart der App. Formate: JPEG, PNG, WebP, GIF.

**Ehrlich zum Teststand**
- Auf dem Computer geprüft: 25 Python-Prüfungen (Bilder finden, größte Version wählen, Größen aus echten Dateien lesen, Schutzregeln) und 50 Java-Prüfungen (Sätze und Nummern verstehen, Dateinamen). Die App wurde gebaut und startet im Emulator.
- Dazu 84 Prüfungen für die Handy-Befehle (welche Sätze Befehle sind und welche nicht).
- Noch nicht auf einem Handy geprüft: die Bilderleiste im Chat, das Speichern unter Bilder/GENESIS und das Speichern auf der Karte, und das Öffnen von Karte, Apps, Timer und Wecker.

---

**English, short:** After she has read a link, write "Show me all pictures": she lists up to 40 pictures numbered; a number ("3") gives that picture in the largest version the page offers, saved unchanged in Pictures/GENESIS. New phone commands: "Open Google Maps", "Navigate to …", "Open YouTube", "Set a timer for 10 minutes", "Call …" (dialer only). Tested on a computer, not yet on a phone.
