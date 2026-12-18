# GENESIS 43.0.0 — Bleibt offen, arbeitet im Hintergrund, verliert nichts Geschriebenes

Installiert sich direkt über v38 bis v42 (gleiche Signatur). Deine Daten bleiben erhalten.

**Was dein Fehlerprotokoll gezeigt hat**
- Beide unerwarteten Enden waren Android selbst: Dem Handy ging der Arbeitsspeicher aus, während GENESIS etwa 2,5 GB belegte. Sprachmodell und Browser-Ansicht waren gleichzeitig im Speicher.
- Deshalb gibt sie das Sprachmodell jetzt frei, bevor ihre Browser-Ansicht öffnet, und lädt es danach wieder. Das kostet nach einer Suche ein paar Sekunden.
- Fehlt nach einer Suche noch Speicher für die Zusammenfassung, wartet sie kurz und versucht es einmal neu. Klappt es nicht, nennt sie den echten Grund statt „Modell nicht geladen“.
- Sie hört beim Schreiben früher auf, wenn der Speicher knapp wird.

**Wie eine normale App (wenn der Passwortschutz aus ist)**
- Verlässt du die App, bleibt alles offen: Einstellungen, Erweitert, Fenster und Dialoge. Nichts wird versteckt, nichts gesperrt.
- Eine Antwort, eine Websuche oder eine Aufgabe läuft im Hintergrund weiter. Eine Benachrichtigung zeigt das an und kann die Arbeit stoppen.
- Ist der Passwortschutz an, gilt weiter die alte Regel: Sperre nach zwei Minuten.
- Der Online-Chat-Modus schaltet sich beim Verlassen weiterhin ab. Lokale Antworten und Websuchen laufen weiter.

**Nichts Geschriebenes geht verloren**
- Egal warum eine Antwort endet (Stopp, Fehler, Speicher): Der bisher geschriebene Text bleibt im Chat, mit einem kurzen Hinweis.
- Während sie schreibt, sichert sie die Antwort alle paar Sekunden verschlüsselt. Wird die App plötzlich beendet, steht der Text beim nächsten Start wieder im Chat.

**„Watch“ und „Download“**
- Kurze Folgewörter wie „Watch“, „Play it“, „Open it“, „Download it“, „Lade es herunter“ gingen bisher an das Sprachmodell, das dann ablehnte. Jetzt öffnet sie die zuletzt genannte Seite in ihrer Browser-Ansicht. Bei „Download“ öffnet sich die Dateiliste von selbst.
- Volle Bilder: Beim Sammeln nahm sie auf einer Bildseite manchmal ein kleineres Nachbarbild statt des großen. Jetzt nimmt sie das größte gezeigte Bild in seiner größten Adresse.

**Aufgeräumt**
- Plus-Menü: „Bild, Dokument, Spiel, Video erstellen“ entfernt. Das bietet der Tab „Erstellen“.
- Gedächtnis-Suche: „Notiz speichern“, „Übersicht“ und „Automatisch merken“ entfernt. Sie stehen direkt im Tab „Gedächtnis“.
- Recherche-Menü: „Thema recherchieren“ und „Seite lesen“ entfernt. Das macht der Chat und „Website öffnen“. „Internet ausschalten“ bleibt.

**Geprüft**
- Alle Tests und der vollständige Build auf dem Computer. Das Verhalten im Hintergrund und der Speicher auf deinem Handy sind noch nicht getestet.

---

# English

Installs directly over v38 to v42 (same signature). Your data stays.

- **Cause of the closes:** Android ran out of memory while the language model and the browser view were loaded together. The model is now released before the browser view opens, the summary gets a second try, and she stops writing earlier when memory is short.
- **Like a normal app (password protection off):** leaving the app closes nothing, hides nothing and does not lock. Answers, searches and tasks continue in the background with a notification that can stop them. With password protection on, the old two-minute rule stays. The online chat mode still switches off when you leave.
- **Nothing written is lost:** whatever ends an answer, the text so far stays in the chat. The answer is saved encrypted every few seconds and returns after a sudden close.
- **"Watch" and "Download":** short follow-ups open the last page in her browser view instead of going to the language model; for a download the file list opens by itself. Collecting full pictures now takes the largest picture shown, not a smaller neighbour.
- **Cleaner menus:** doubled entries removed from the plus menu, the memory search menu and the research menu.
- **Checked:** all tests and the full build on the computer; not yet on a phone.
