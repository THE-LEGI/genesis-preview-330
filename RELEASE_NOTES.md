# GENESIS 36.0.0 — Alle Bilder einer Webseite in bester Auflösung; Karte, Route und Apps per Chat öffnen

Installiert sich direkt über v34 oder v35 (gleiche Signatur). Deine Daten bleiben erhalten.

**So benutzt du es**
1. Schick ihr einen Link und bestätige das Lesen wie bisher.
2. Schreib danach „Zeig mir alle Bilder“. Sie fragt einmal nach und holt dann bis zu 40 Bilder der Seite.
3. Du bekommst eine nummerierte Liste mit Beschriftung und Größe und darunter eine Leiste mit den nummerierten Vorschaubildern.
4. Schreib eine Nummer („3“ oder „Bild 3“) oder tippe ein Vorschaubild an. Sie holt dieses Bild in der größten Version, die die Seite anbietet, zeigt es im Chat und speichert es unverändert unter Bilder/GENESIS. Ist die Speicherkarte als Zuhause gewählt, versucht sie zuerst die Karte.

**Wie sie die beste Auflösung findet**
- Sie probiert die verlinkte Originaldatei, den größten Eintrag der Bildquellen, die unskalierte Adresse (zum Beispiel ohne „-300x200“ oder ohne Größenangabe) und bei Wikimedia das Original.
- Sie vergleicht die echten Pixelmaße der geladenen Dateien und behält die größte. Die Antwort nennt Maße und Dateigröße und sagt ehrlich, wenn die Seite nichts Größeres anbietet.
- Das Bild wird nicht hochgerechnet und nicht neu komprimiert.

**Alle Bilder ansehen**
- „Sieh dir alle Bilder an“ lässt das Sehmodell jedes Bild der Seite beschreiben (braucht ein „Eyes“-Modell, etwa 1–3 Minuten pro Bild). Stopp behält, was sie bis dahin gesehen hat. Die Beschreibungen werden als verschlüsselte Notiz behalten.
- Beim Lesen eines Links sieht sie sich weiterhin automatisch nur bis zu drei Bilder an, damit die Antwort schnell bleibt.

**Neu: Dinge auf dem Handy öffnen (einfach in den Chat schreiben)**
- „Öffne Google Maps“, „Zeig mir den Kölner Dom auf der Karte“, „Navigiere nach Berlin Hauptbahnhof“, „Wie komme ich nach Hamburg?“
- „Öffne YouTube“, „Starte die Kamera“, „Spotify öffnen“ (jede installierte App mit ihrem Namen).
- „Stell einen Timer auf 10 Minuten“, „Stell einen Wecker auf 7:30“, „Ruf 030 1234567 an“ (öffnet nur die Telefon-App, den Anruf startest du selbst).
- „Suche auf YouTube nach …“, „Google nach …“.
- Sie übergibt die Anfrage sichtbar an die passende App und schreibt in den Chat, was sie getan hat. Sie bedient die andere App nicht selbst und liest dort nichts mit. Ortssuche und Route gehen dabei an Google Maps.
- Normale Fragen wie „Was ist Google Maps?“ bleiben normale Fragen.

**Grenzen und Schutz**
- Nur öffentliche HTTPS-Bilder; die Zugriffsregeln der Seite (robots.txt) werden beachtet; keine Anmeldung, keine Cookies, keine Umgehung von Sperren. Größenlimit 30 MB pro Bild.
- Bilder, die eine Seite erst per Skript nachlädt, sieht sie nicht.
- Die Liste gilt für die zuletzt gelesene Seite und bis zur nächsten Recherche oder bis die App neu startet. Die Vorschaubilder liegen nur im Zwischenspeicher.
- Formate: JPEG, PNG, WebP, GIF.

**Ehrlich zum Teststand**
- Auf dem Computer geprüft: 25 Python-Prüfungen (Bilder finden, größte Version wählen, Größen aus echten Dateien lesen, Schutzregeln) und 50 Java-Prüfungen (Sätze und Nummern verstehen, Dateinamen). Die App wurde gebaut und startet im Emulator.
- Dazu 74 Prüfungen für die Handy-Befehle (welche Sätze Befehle sind und welche nicht).
- Noch nicht auf einem Handy geprüft: die Bilderleiste im Chat, das Speichern unter Bilder/GENESIS und das Speichern auf der Karte, und das Öffnen von Karte, Apps, Timer und Wecker.

---

# GENESIS 36.0.0 — All pictures of a web page: numbered list, best resolution on request

Installs directly over v34 or v35 (same signature). Your data is kept.

- After she has read a link, write "Show me all pictures". She asks once, then fetches up to 40 pictures of that page and shows them numbered, with a strip of thumbnails.
- Write a number ("3" or "picture 3") or tap a thumbnail. She fetches the largest version the page offers (linked original, largest source, unscaled address, Wikimedia original), compares real pixel sizes, shows it and saves it unchanged in Pictures/GENESIS (on the card first when the card is chosen).
- "Look at all pictures" lets the vision model describe every picture (needs an "Eyes" model, about 1–3 minutes each; Stop keeps what she has seen).
- New phone commands in the chat: "Open Google Maps", "Show me X on the map", "Navigate to X", "Open YouTube" (any installed app by name), "Set a timer for 10 minutes", "Set an alarm for 7:30", "Call 030…" (opens the dialer only), "Search YouTube for …", "Google …". She hands the request visibly to the matching app and does nothing inside it.
- Public HTTPS pictures only, robots.txt respected, no sign-in, no bypassing of protections, 30 MB per picture. Pictures loaded by scripts are not seen.
- Tested on a computer (25 Python and 50 Java checks) and built; not yet tested on a phone: the thumbnail strip, saving to Pictures/GENESIS and to the card, and opening the map, apps, timer and alarm.
