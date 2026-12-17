# GENESIS 34.0.1 — Bilder repariert, Speicherkarte, Lernen vom Bildschirm, Status-Karte

Installiert sich direkt über v33 oder v34.0.0 (gleiche Signatur). Deine Daten bleiben erhalten.

**34.0.1:** Der Quellcode ist aufgeräumt und für die Veröffentlichung vorbereitet. Am Verhalten der App ändert sich nichts.

**Bilder erstellen funktioniert jetzt auf dem Handy**
- Fehler behoben: „Model file outside the GENESIS model folder“. Android erreicht den App-Ordner unter zwei Namen; die Bild-Engine hielt das Modell deshalb für fremd und lehnte jedes Bild ab. Auf dem Build-Computer trat das nicht auf, darum fiel es erst bei dir auf.
- Der Schärfer (2× / 4×) wird beim Tippen auf „Erstellen“ automatisch geladen; danach startet das Bild.
- Ein fertiges Bild geht nicht mehr verloren, wenn das Schärfen nicht möglich ist: Es bleibt in normaler Größe.
- Der Hinweis im Fenster „Neues Bild“ erklärt jetzt verständlich, was geht, was nicht geht, und gibt einen Tipp.

**Status-Karte (in jedem Bereich, direkt unter dem Titel)**
- Zeigt in klaren Worten, was GENESIS gerade tut: Bereit, Arbeitet, Erstellt ein Bild (mit Prozent), Braucht deine Aufmerksamkeit.
- Darunter eine Zeile mit Engine, Web, Bildschirm-Lernen und Speicherort.
- Antippen öffnet den vollen Status: Antworten, Erstellen, Lernen, Speicher, Sicherheit.

**Speicherkarte (Gedächtnis › Speicherkarte)**
- Ein Schalter: Bildmodelle und alles Erstellte (Bilder, Videos, Dokumente, Spiele) liegen auf der SD-Karte. Vorhandenes wird verschoben, mit Fortschritt und Stopp; ein Abbruch verliert nichts.
- Einmal am Tag eine verschlüsselte Kopie des Gedächtnisses auf die Karte (die drei neuesten bleiben), auch auf Knopfdruck.
- Erstelltes bleibt verschlüsselt. Fehlt die Karte, arbeitet GENESIS weiter und räumt auf, sobald sie zurück ist.
- Bewusst so: Das aktive Gedächtnis und das Chat-Sprachmodell bleiben auf dem Handy (sicherer und schneller).

**Vom Bildschirm lernen (Gedächtnis › Von meinem Bildschirm lernen)**
- Während du andere Apps benutzt (Browser, Spiele, Videos), liest GENESIS den sichtbaren Text mit und merkt ihn sich verschlüsselt. Du findest ihn über die Gedächtnis-Suche.
- Nie gelesen: Passwortfelder, alles Eingetippte, Bildschirme mit Passwort-, PIN- oder Code-Abfrage, Bank-, Bezahl-, Passwort-, Authenticator- und Ausweis-Apps, nichts bei gesperrtem Handy. Zeilen, die wie Codes, Karten- oder Kontonummern aussehen, werden entfernt.
- Messenger, Mail, SMS und Fotos werden übersprungen, bis du sie ausdrücklich erlaubst.
- Du schaltest es einmal in Android frei (die App führt dich hin). Eine Mitteilung zeigt, wenn sie mitliest, mit Pause. „Alles Gesehene löschen“ entfernt alles.
- Grenze: Sie liest Text, noch keine Bilder. Bilder verstehen braucht ein sehendes Modell und ist als Nächstes geplant.

**Links**
- Sendest du einen Link, liest sie deutlich mehr vom Text (bis 12.000 statt 1.800 Zeichen) und behält ihn als verschlüsselte Notiz.

**Geprüft**
Auf dem Build-Computer: alle Python-Testdateien (neu: 22 Prüfungen) und 50 neue Java-Prüfungen, darunter der Zwei-Namen-Fall des Bildfehlers. Veröffentlicht wird nur nach bestandenem Emulator-Test. Nicht auf einem echten Handy geprüft: Bild-Erstellung, Verschieben auf die Karte und das Lernen vom Bildschirm. Bitte ausprobieren und melden.

---
**English:** Picture creation fixed on real phones (model path error). The sharpener downloads automatically. New status card under the title with full details on tap. Models and creations can live on the memory card, with a daily encrypted memory copy. GENESIS can learn from visible text in other apps, never from password fields, typed text, or banking and password apps. Links you send are kept as notes.
