# GENESIS 37.0.1 — Links mit Parametern werden gelesen

Installiert sich direkt über v36 oder v37 (gleiche Signatur). Deine Daten bleiben erhalten.

**Behoben nach deinem Test von 37.0.0**
- Ein Link wie „…/index.php?page=post&s=list&tags=all“ wurde abgelehnt mit „Nur öffentliche HTTPS-Links ohne Parameter oder Fragment“. Links, die du selbst schickst und bestätigst, dürfen jetzt gewöhnliche Parameter enthalten. Der Teil nach „#“ wird weggelassen.
- Weiter abgelehnt werden Links, die eine Anmeldung, einen Schlüssel, eine Sitzung oder eine Signatur in den Parametern tragen. Solche Links sind privat.
- Links, die sie selbst findet oder baut, tragen weiterhin nie Parameter.

**Stabilität**
- Die App behält ihren Bildschirm jetzt, wenn sich am Gerät etwas ändert (Tastatur angeschlossen, Dunkelmodus, Schriftgröße, Anzeige). Vorher konnte Android den Bildschirm mitten in der Arbeit verwerfen und neu aufbauen. Das war vermutlich auch der Grund, warum die Emulator-Prüfung zweimal erst im zweiten Lauf bestand.

**Ehrlich zum Teststand**
- Auf dem Computer geprüft, darunter dein Link aus dem Bildschirmfoto in gleicher Form. Die App wurde gebaut.
- Ob die Seite aus deinem Bildschirmfoto automatisches Lesen erlaubt, weiß ich nicht. Verbietet sie es, sagt GENESIS das, statt es zu umgehen.

---

**English, short:** Links you send may now carry ordinary parameters ("?page=…&tags=…"); links with a login, key, session or signature are still refused. The app keeps its screen through device changes. Tested on a computer, not yet on a phone.
