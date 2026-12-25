# Gen73 (GENESIS 73.0.0) — Gen als Discord-Bot: Musik, Schach, Tic Tac Toe

Installiert sich direkt über v38 bis v72 (gleiche Signatur). Deine Daten bleiben erhalten.
Diese Version ist weder auf einem echten Handy noch mit dem echten Discord getestet. Die Regeln und die Verbindung sind auf dem Build-Rechner geprüft.

**Neu: Discord-Bot** (Einstellungen → Discord-Bot)
- Du erstellst deinen eigenen Bot im Discord-Entwicklerportal und gibst Gen sein Token. „So richtest du es ein“ zeigt die sechs Schritte.
- Das Token wird mit dem Android-Keystore versiegelt und nur an Discord gesendet.
- Der Bot läuft, solange der Schalter an ist und das Handy läuft. Eine Benachrichtigung mit „Stopp“ zeigt es immer an.
- Der Bot ist Teil der App: Eine neue Version von Gen bringt seine neuen Befehle von selbst mit.
- Er beantwortet nur Slash-Befehle und seine eigenen Knöpfe. Andere Nachrichten liest er nicht.

**/music**
- `/music now` und `/music queue` zeigen allen, was in Gens Musik-Player auf dem Handy läuft.
- `/music play`, `pause`, `resume`, `next`, `previous` steuern den Player. Das darfst nur du: einmal „Besitzer-Code“ in der App holen und auf Discord `/gen claim` tippen.
- Wichtig: Die Musik spielt auf deinem Handy, nicht in einem Discord-Sprachkanal. Das wäre ein eigener, großer Schritt.

**/chess**
- `/chess new` startet eine Partie gegen Gen (Farbe und Elo wählbar), `/chess move` zieht, zum Beispiel `e4`, `Nf3`, `O-O` oder `e2e4`.
- Jeder hat pro Kanal seine eigene Partie. Auf Discord denkt Gen höchstens etwa eine Sekunde pro Zug.

**/tictactoe**
- Mit Knöpfen, 3×3 bis 5×5, gegen Gen (leicht, mittel, schwer) oder gegen einen Freund auf dem Server.

**Gut zu wissen**
- Ist Gen beendet oder das Handy aus, ist der Bot offline. Nach einem Neustart des Handys öffnest du Gen einmal.
- Die Antworten des Bots sind auf Englisch.
- Laufende Partien gehen verloren, wenn der Bot neu startet.

---

# Gen73 (GENESIS 73.0.0) — Gen as a Discord bot: music, chess, Tic Tac Toe

Installs directly over v38 to v72 (same signature). Your data stays.
This version is tested neither on a real phone nor with the real Discord. The rules and the connection are checked on the build machine.

**New: Discord bot** (Settings → Discord bot)
- You create your own bot in Discord's developer portal and give Gen its token. "How to set it up" shows the six steps.
- The token is sealed with the Android Keystore and sent only to Discord.
- The bot runs while the switch is on and the phone is running. A notification with "Stop" always shows it.
- The bot is part of the app: a new version of Gen brings its new commands by itself.
- It only answers slash commands and its own buttons. It reads no other messages.

**/music**
- `/music now` and `/music queue` show everybody what plays in Gen's music player on the phone.
- `/music play`, `pause`, `resume`, `next`, `previous` control the player. Only you may: get "Owner code" in the app once and type `/gen claim` on Discord.
- Important: the music plays on your phone, not in a Discord voice channel. That would be a large step of its own.

**/chess**
- `/chess new` starts a game against Gen (colour and Elo to choose), `/chess move` plays, for example `e4`, `Nf3`, `O-O` or `e2e4`.
- Everybody has their own game per channel. On Discord Gen thinks about one second per move at most.

**/tictactoe**
- With buttons, 3×3 to 5×5, against Gen (easy, medium, hard) or a friend on the server.

**Good to know**
- When Gen is closed or the phone is off, the bot is offline. After a restart of the phone you open Gen once.
- The bot's answers are in English.
- Running games are lost when the bot restarts.
