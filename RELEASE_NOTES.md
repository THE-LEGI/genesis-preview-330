# GENESIS 36.0.0 — Alle Bilder einer Webseite: nummeriert zeigen und in bester Auflösung geben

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

**Grenzen und Schutz**
- Nur öffentliche HTTPS-Bilder; die Zugriffsregeln der Seite (robots.txt) werden beachtet; keine Anmeldung, keine Cookies, keine Umgehung von Sperren. Größenlimit 30 MB pro Bild.
- Bilder, die eine Seite erst per Skript nachlädt, sieht sie nicht.
- Die Liste gilt für die zuletzt gelesene Seite und bis zur nächsten Recherche oder bis die App neu startet. Die Vorschaubilder liegen nur im Zwischenspeicher.
- Formate: JPEG, PNG, WebP, GIF.

**Ehrlich zum Teststand**
- Auf dem Computer geprüft: 25 Python-Prüfungen (Bilder finden, größte Version wählen, Größen aus echten Dateien lesen, Schutzregeln) und 50 Java-Prüfungen (Sätze und Nummern verstehen, Dateinamen). Die App wurde gebaut und startet im Emulator.
- Noch nicht auf einem Handy geprüft: die Bilderleiste im Chat, das Speichern unter Bilder/GENESIS und das Speichern auf der Karte.

---

# GENESIS 36.0.0 — All pictures of a web page: numbered list, best resolution on request

Installs directly over v34 or v35 (same signature). Your data is kept.

- After she has read a link, write "Show me all pictures". She asks once, then fetches up to 40 pictures of that page and shows them numbered, with a strip of thumbnails.
- Write a number ("3" or "picture 3") or tap a thumbnail. She fetches the largest version the page offers (linked original, largest source, unscaled address, Wikimedia original), compares real pixel sizes, shows it and saves it unchanged in Pictures/GENESIS (on the card first when the card is chosen).
- "Look at all pictures" lets the vision model describe every picture (needs an "Eyes" model, about 1–3 minutes each; Stop keeps what she has seen).
- Public HTTPS pictures only, robots.txt respected, no sign-in, no bypassing of protections, 30 MB per picture. Pictures loaded by scripts are not seen.
- Tested on a computer (25 Python and 50 Java checks) and built; not yet tested on a phone: the thumbnail strip, saving to Pictures/GENESIS and saving to the card.
