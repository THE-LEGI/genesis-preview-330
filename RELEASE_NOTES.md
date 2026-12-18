# GENESIS 38.0.0 — Jeder Link, eine Sprache, aufgeräumte Einstellungen

Installiert sich direkt über v36 oder v37 (gleiche Signatur). Deine Daten bleiben erhalten.

**Links, die du schickst**
- Links mit Parametern („…/index.php?page=post&s=list&tags=all“) werden jetzt gelesen. Vorher kam „Nur öffentliche HTTPS-Links ohne Parameter oder Fragment“.
- Eine Seite, die du selbst schickst und bestätigst, öffnet sie jetzt wie ein Browser. Die Datei robots.txt richtet sich an automatische Suchroboter und hält sie bei deinen Links nicht mehr auf. Das gilt auch für die Bilder, Videos und Töne dieser Seite.
- Weiter gestoppt wird nur echter Zugangsschutz: Anmeldeseiten, Bezahlschranken und Links, die selbst ein Passwort, einen Schlüssel oder eine Sitzung tragen. Sie gibt sich auch nicht als anderer Browser aus. Lehnt eine Seite sie ab, sagt sie das ehrlich.
- Bei allem, was sie von sich aus nachschlägt, gelten die Regeln für Suchroboter unverändert.

**Eine Sprache statt Mischung**
- Die deutschen Meldungen in der englischen App kamen aus dem älteren Kern. Alle 258 Meldungen haben jetzt eine englische Fassung. Steht die App auf Englisch, erscheinen sie englisch; auf Deutsch bleiben sie deutsch. Ein Sprachwechsel wirkt sofort.
- Die Java-Oberfläche habe ich komplett durchsucht: Dort gab es keinen deutschen Text ohne englisches Gegenstück.
- Noch offen: Steht die App auf Deutsch, sind einige seltene Fehlermeldungen der neueren Teile noch englisch. Das folgt im nächsten Update.

**Einstellungen aufgeräumt**
- Sechs selten gebrauchte Einträge (NEXUS, Paket-Werkzeuge, Erweiterter Arbeitsbereich, Systemdiagnose, Entwicklungs-Charta, Release-Bereitschaft) liegen jetzt gemeinsam unter „Erweitert“. Die Seite hat damit 12 statt 17 Zeilen. Nichts wurde entfernt.
- Jeder dieser Einträge hat jetzt eine kurze Erklärung, was er tut.

**Stabilität**
- Die App behält ihren Bildschirm, wenn sich am Gerät etwas ändert (Tastatur, Dunkelmodus, Schriftgröße, Anzeige). Vorher konnte Android ihn mitten in der Arbeit neu aufbauen.

**Ehrlich zum Teststand**
- Auf dem Computer geprüft: alle Python- und Java-Tests, darunter dein Link aus dem Bildschirmfoto in gleicher Form und der Sprachwechsel. Die App wurde gebaut.
- Nicht auf einem Handy geprüft. Ob die Seite aus deinem Bildschirmfoto antwortet oder Programme grundsätzlich ablehnt, zeigt erst dein Test.

---

**English, short:** Links you send are opened like a browser would: parameters are fine and robots.txt no longer stops a page you typed and confirmed. Only real access protection stops her (sign-in pages, paywalls, links that carry a password, key or session). All 258 German core messages now appear in English when the app is English. Six rarely used settings moved under "Advanced"; nothing was removed. Tested on a computer, not yet on a phone.
