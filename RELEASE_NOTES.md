# GENESIS 42.0.0 — Stabiler, versteht Recherche-Wünsche, denkt bei Aufgaben weiter

Installiert sich direkt über v38 bis v41 (gleiche Signatur). Deine Daten bleiben erhalten.

**Gegen das plötzliche Schließen**
- Nimmt Android der Browser-Technik den Speicher weg, schloss sich bisher die ganze App. Jetzt schließt sich nur das Browserfenster. Das ist die wahrscheinlichste Ursache für dein Problem, bestätigt ist sie nicht.
- Während sie eine Antwort schreibt, prüft sie alle paar Sekunden den freien Arbeitsspeicher. Wird er knapp, hört sie auf, behält das Geschriebene und sagt warum, bevor Android sie schließt.
- Der Bildschirm bleibt an, solange sie arbeitet. Vorher konnte die Bildschirmsperre eine lange Antwort abschneiden.
- Nach einem unerwarteten Ende sagt sie dir beim nächsten Start einmal, welchen Grund Android nennt. Jeder Grund steht im Fehlerprotokoll (Einstellungen → Erweitert).

**Sie versteht, wenn du Recherche willst**
- „Take research on …“, „research …“, „look up …“, „recherchiere …“, „mach eine Recherche zu …“ starten jetzt die Websuche. Bisher antwortete das Modell, es habe keinen Webzugriff.
- Sagt ihr Modell trotzdem einmal, es könne etwas nicht nachsehen, steht darunter „Das kann ich nachsehen: im Web danach suchen“.
- Bei Fragen nach Aktuellem (heute, neueste, Preis, Nachrichten, Jahreszahl) bietet sie die Websuche selbst an. Der neue Knopf „Ohne Web“ lässt sie aus eigenem Wissen antworten.

**Sie kennt sich selbst**
- Fragen wie „Was kannst du?“, „Was kannst du noch nicht?“ oder „What skill and knowledge gap do you got?“ beantwortet sie jetzt selbst aus ihrem echten Stand: was sie kann, wo ihre Lücken sind, wie viele Notizen und Berichte sie hat. Vorher kam der allgemeine Text des Sprachmodells („I am an AI model …“).
- Ihr Modell weiß jetzt, dass GENESIS im Web suchen, sich erinnern und Dinge erstellen kann, und soll das nicht mehr abstreiten.

**Aufgaben: zweite Runde und eigenes Wissen**
- Bleibt in einem Bericht etwas offen, bietet sie darunter eine zweite Runde mit bis zu zwei weiteren Suchen an. Du siehst sie, bevor etwas gesendet wird. Der vollständigere Bericht ersetzt den ersten.
- Frühere Berichte nutzt sie als eigene, markierte Quelle.
- Neu im Plus-Menü: „Meine Berichte“ zum Öffnen, Löschen und Fortsetzen. Unter Web-Antworten: „Tiefer gehen: daraus eine Aufgabe machen“.

**Weitere Fehler behoben (aus einer Durchsicht des ganzen Codes)**
- Wartende Nachrichten gingen verloren, wenn du die App kurz verlassen hast.
- Nach einem Fehler war die getippte Frage weg; jetzt steht sie wieder in der Schreibleiste.
- Eine schon gesendete Nachricht konnte nach einem Neustart wieder in der Schreibleiste stehen.
- Eine hängende Seite oder ein Pop-up konnte ihre Websuche anhalten; eine Seite mit Ladefehler ließ die nächste leer aussehen.
- „Volle Bilder sammeln“ verlor Vorschauen, die sie nicht erreicht hatte. „Stoppen“ wirkt bei hängenden Downloads sofort. Kleine Dateien galten fälschlich als leer. Gespeicherte Fotos standen manchmal auf der Seite.

**Ehrlich zum Teststand**
- Auf dem Computer geprüft und gebaut. Nichts davon ist auf einem Handy geprüft.
- Die Ursache deiner zwei Abbrüche kenne ich nicht sicher. Bitte schick mir nach dem Update das Fehlerprotokoll, falls es wieder passiert; dort steht dann der Grund.
- Noch offen: Auf Android 7 bis 9 zeigt „Meine Dateien“ nichts (dein Handy ist nicht betroffen). Rund 270 seltene Fehlermeldungen sind nur englisch.

---

**English, short:** Stability first: losing the browser engine no longer closes the app, she watches free memory while writing and stops early instead of being killed, the screen stays on while she works, and the reason Android gives for an unexpected exit is shown once and logged. She now understands "take research on …" and similar wording, and offers a web search herself. Tasks get a second round, earlier reports become her own source, and "My reports" is new. Not tested on a phone.
