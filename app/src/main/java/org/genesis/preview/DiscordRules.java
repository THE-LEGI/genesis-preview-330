package org.genesis.preview;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Update 73: what Gen's Discord bot understands and answers. Pure rules, no network and no Android, so they are tested on the build machine.
 *
 * The bot is an official Discord bot (the owner's own application and token). It only answers slash commands and its own buttons; it reads no
 * other messages, so it needs none of Discord's special message permissions. Everything it can do is defined here, inside the app:
 * an update of Gen is an update of the bot. What a Discord user types is data: it is matched against fixed commands and never run or passed to a model.
 * Update 78: she answers in the language of the person's own Discord app (German or English); a game keeps the language of whoever started it.
 * Running games can be written down and taken up again, so a restart of the app or the phone ends no game.
 */
final class DiscordRules {
    /** What the bot needs from the phone. The service fills it in; the tests use a stand-in. */
    interface Phone {
        /** The running song as one line, or "" when nothing plays. */
        String now();
        /** The next songs, at most this many lines. */
        List<String> upNext(int limit);
        /** Plays the best match from the owner's own music; returns its line, or "" when nothing matches, or one of the reasons below why it could not start. */
        String play(String query);
        /** "pause", "resume", "next", "previous". Returns false when no music is loaded. */
        boolean control(String action);
    }

    static final int EPHEMERAL = 64, GAMES = 200, FLAG_TEXT = 4, FLAG_UPDATE = 7;
    /** Why the phone could not play. The rules put them into words in the language of the person who asked. */
    static final String NOT_ALLOWED = "!permission", NOT_READABLE = "!unreadable", NOT_STARTED = "!background";
    /** Added by the phone to the song line while the music rests. */
    static final String PAUSED = " (paused)";
    final Phone phone; final Random random;
    /** The owner's Discord user id ("" until claimed) and the code the app shows for claiming. */
    volatile String owner = ""; volatile String claimCode = "";
    private final Map<String, Chess> chess = new LinkedHashMap<String, Chess>(16, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Chess> e) { return size() > GAMES; } };
    private final Map<String, Tic> tics = new LinkedHashMap<String, Tic>(16, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Tic> e) { return size() > GAMES; } };
    private int ticCount;
    /** The language of the answer being written. Set for every interaction; handle() is synchronized. */
    private boolean de;
    private String t(String english, String german) { return de ? german : english; }
    private static String t(boolean de, String english, String german) { return de ? german : english; }

    DiscordRules(Phone phone, Random random) { this.phone = phone; this.random = random; }

    /** One chess game on Discord. Players are Discord user ids, "gen" for her, "" for a seat that is still free. */
    static final class Chess {
        ChessRules board = new ChessRules(); boolean gen = true, de; String white = "", black = ""; int elo = 800;
        final StringBuilder moves = new StringBuilder();      // every move as "e2e4", so a saved game knows its whole way (a position that came three times is a draw)
        int cursor = 12, selected = -1, promoFrom = -1, promoTo = -1, lastFrom = -1, lastTo = -1; List<Integer> targets = new java.util.ArrayList<>();
        String last = "", resigned = "", asking = "";
        String seat(int side) { return side == 1 ? white : black; }
        boolean over() { return !resigned.isEmpty() || board.status() != ChessRules.PLAYING; }
        /** The side the picture is seen from: against Gen the person's side, with two people the side to move. */
        int view() { return gen ? ("gen".equals(white) ? -1 : 1) : (over() ? 1 : board.side); }
    }
    static final class Tic { TicTacRules r; String x = "", o = ""; boolean gen, de; int level; }

    // ---------------------------------------------------------------- gateway messages

    static final int INTENTS = 1;      // GUILDS only. Slash commands and buttons arrive without any message permission.
    static String identify(String token) throws JSONException {
        return new JSONObject().put("op", 2).put("d", new JSONObject().put("token", token).put("intents", INTENTS).put("properties", new JSONObject().put("os", "android").put("browser", "gen").put("device", "gen"))).toString();
    }
    static String heartbeat(long seq) throws JSONException { return new JSONObject().put("op", 1).put("d", seq < 0 ? JSONObject.NULL : (Object) seq).toString(); }
    static String resume(String token, String session, long seq) throws JSONException {
        return new JSONObject().put("op", 6).put("d", new JSONObject().put("token", token).put("session_id", session).put("seq", seq)).toString();
    }
    /** Close codes after which trying again cannot help: wrong token, or a setting of the bot that Discord refuses. */
    static boolean fatal(int code) { return code == 4004 || (code >= 4010 && code <= 4014); }
    /** Whether the session can be continued after this close, instead of starting fresh. */
    static boolean resumable(int code) { return !fatal(code) && code != 4007 && code != 4009 && code != 1000 && code != 1001; }
    /** Wait before the next connection attempt: 2 s, 4 s, 8 s … at most 5 minutes, with a little spread. */
    static long backoff(int attempt, Random random) { long base = Math.min(300000L, 2000L << Math.min(8, Math.max(0, attempt))); return base + random.nextInt(1000); }
    /** A bot token looks like three dot-separated parts of letters, digits, _ and -. Checked before anything is sent anywhere. */
    static boolean tokenShape(String t) { return t != null && t.length() >= 50 && t.length() <= 120 && t.matches("[A-Za-z0-9_-]{18,40}\\.[A-Za-z0-9_-]{4,10}\\.[A-Za-z0-9_-]{20,80}"); }
    /** The invitation link for the owner's own bot: bot plus slash commands, permission to send messages and embed links only. */
    static String invite(String applicationId) { return "https://discord.com/oauth2/authorize?client_id=" + applicationId + "&scope=bot+applications.commands&permissions=18432"; }

    // ---------------------------------------------------------------- the commands, as Discord wants them registered

    /** Every description stands in English and German; Discord shows each person the one that fits their own app. */
    private static JSONObject about(JSONObject o, String english, String german) throws JSONException { return o.put("description", english).put("description_localizations", new JSONObject().put("de", german)); }
    private static JSONObject option(int type, String name, String english, String german, boolean required) throws JSONException { return about(new JSONObject().put("type", type).put("name", name), english, german).put("required", required); }
    private static JSONObject sub(String name, String english, String german, JSONObject... options) throws JSONException { JSONObject o = about(new JSONObject().put("type", 1).put("name", name), english, german); if (options.length > 0) { JSONArray a = new JSONArray(); for (JSONObject x : options) a.put(x); o.put("options", a); } return o; }
    private static JSONObject choice(String english, String german, Object value) throws JSONException { JSONObject o = new JSONObject().put("name", english).put("value", value); if (!english.equals(german)) o.put("name_localizations", new JSONObject().put("de", german)); return o; }
    private static JSONObject command(String name, String english, String german, JSONObject... options) throws JSONException { JSONArray a = new JSONArray(); for (JSONObject x : options) a.put(x); return about(new JSONObject().put("type", 1).put("name", name), english, german).put("options", a); }

    static JSONArray commands() throws JSONException {
        JSONArray all = new JSONArray();
        all.put(command("gen", "About Gen and this bot", "Über Gen und diesen Bot",
            sub("help", "What I can do here", "Was ich hier kann"),
            sub("claim", "Gen's owner: prove it is you with the code from the app", "Gen gehört dir? Zeige es mit dem Code aus der App", option(3, "code", "The six digits Gen shows on the phone", "Die sechs Ziffern, die Gen auf dem Handy zeigt", true))));
        all.put(command("music", "Gen's music player on her owner's phone", "Gens Musik-Player auf dem Handy",
            sub("now", "The song that is playing", "Das Lied, das gerade läuft"), sub("queue", "What comes next", "Was danach kommt"),
            sub("play", "Owner: play a song from the phone's own music", "Nur mit Besitzer-Code: ein Lied vom Handy spielen", option(3, "song", "Title or artist", "Titel oder Band", true)),
            sub("pause", "Owner: pause", "Nur mit Besitzer-Code: Pause"), sub("resume", "Owner: go on", "Nur mit Besitzer-Code: weiter"), sub("next", "Owner: next song", "Nur mit Besitzer-Code: nächstes Lied"), sub("previous", "Owner: previous song", "Nur mit Besitzer-Code: voriges Lied")));
        all.put(command("chess", "Chess with a control pad, against Gen or a friend here", "Schach mit Steuerkreuz, gegen Gen oder jemanden von hier",
            option(3, "opponent", "Against whom", "Gegen wen", false).put("choices", new JSONArray().put(choice("Gen", "Gen", "gen")).put(choice("A friend here", "Jemand von hier", "friend"))),
            option(3, "side", "Your colour", "Deine Farbe", false).put("choices", new JSONArray().put(choice("White", "Weiß", "white")).put(choice("Black", "Schwarz", "black")).put(choice("Random", "Zufall", "random"))),
            option(4, "elo", "Gen's strength, " + ChessBrain.ELO_MIN + " to " + ChessBrain.ELO_MAX, "Gens Stärke, " + ChessBrain.ELO_MIN + " bis " + ChessBrain.ELO_MAX, false).put("min_value", ChessBrain.ELO_MIN).put("max_value", ChessBrain.ELO_MAX)));
        all.put(command("tictactoe", "Tic Tac Toe with buttons", "Tic Tac Toe mit Knöpfen",
            option(3, "opponent", "Against whom", "Gegen wen", false).put("choices", new JSONArray().put(choice("Gen", "Gen", "gen")).put(choice("A friend here", "Jemand von hier", "friend"))),
            option(4, "size", "Board size", "Größe des Feldes", false).put("choices", new JSONArray().put(choice("3 x 3", "3 x 3", 3)).put(choice("4 x 4", "4 x 4", 4)).put(choice("5 x 5", "5 x 5", 5))),
            option(3, "level", "How strong Gen plays", "Wie stark Gen spielt", false).put("choices", new JSONArray().put(choice("Easy", "Leicht", "easy")).put(choice("Medium", "Mittel", "medium")).put(choice("Hard", "Schwer", "hard")))));
        return all;
    }

    // ---------------------------------------------------------------- answering

    private static JSONObject say(String text, boolean onlyYou) throws JSONException {
        JSONObject data = new JSONObject().put("content", text.length() > 1900 ? text.substring(0, 1900) + "…" : text).put("allowed_mentions", new JSONObject().put("parse", new JSONArray()));      // the bot never pings anybody
        if (onlyYou) data.put("flags", EPHEMERAL);
        return new JSONObject().put("type", FLAG_TEXT).put("data", data);
    }
    /** Text of a Discord user as plain text inside an answer: no formatting, no links, no mentions, one line. */
    static String plain(String s, int max) {
        if (s == null) return ""; String t = s.replaceAll("[\\p{Cntrl}]", " ").replaceAll("[`*_~|>@#\\\\\\[\\]()<]", "").trim().replaceAll("\\s+", " ");
        return t.length() > max ? t.substring(0, max) : t;
    }
    private static String userOf(JSONObject i) {
        JSONObject m = i.optJSONObject("member"), u = m != null ? m.optJSONObject("user") : i.optJSONObject("user");
        String id = u == null ? "" : u.optString("id"); return id.matches("\\d{5,25}") ? id : "";
    }
    private static Map<String, Object> values(JSONArray options) {
        Map<String, Object> out = new LinkedHashMap<>(); if (options != null) for (int k = 0; k < options.length() && k < 10; k++) { JSONObject o = options.optJSONObject(k); if (o != null && o.has("value")) out.put(o.optString("name"), o.opt("value")); }
        return out;
    }

    /** The answer to one interaction from Discord, as the body of the callback. Null means: nothing to answer. */
    synchronized JSONObject handle(JSONObject i) throws JSONException {
        int type = i.optInt("type"); String user = userOf(i); de = i.optString("locale").startsWith("de");
        if (type == 1) return new JSONObject().put("type", 1);
        if (user.isEmpty()) return null;
        JSONObject data = i.optJSONObject("data"); if (data == null) return null;
        if (type == 3) { String cid = data.optString("custom_id"); return cid.startsWith("ch:") ? chessPress(user, cid) : button(user, cid); }
        if (type != 2) return null;
        String name = data.optString("name"); JSONArray options = data.optJSONArray("options"); JSONObject first = options == null ? null : options.optJSONObject(0);
        boolean hasSub = first != null && first.optInt("type") == 1; String subName = hasSub ? first.optString("name") : ""; Map<String, Object> v = values(hasSub ? first.optJSONArray("options") : options);
        switch (name) {
            case "gen": return "claim".equals(subName) ? claim(user, String.valueOf(v.get("code"))) : say(t(HELP, HILFE), true);
            case "music": return music(user, subName, v);
            case "chess": return chessStart(user, v);
            case "tictactoe": return ticStart(user, v);
            default: return say(t("I do not know this command.", "Diesen Befehl kenne ich nicht."), true);
        }
    }

    static final String HELP = "I am **Gen**, an AI that lives on her owner's phone. This bot is part of the app, so I am only here while the phone is on.\n"
        + "• `/music now` and `/music queue` show what plays on the phone. Play, pause and skip are for my owner.\n"
        + "• `/chess` starts a game against me or a friend here. You play with the control pad under the board: arrows move the frame, ✔ picks a piece and then its square.\n"
        + "• `/tictactoe` starts a round with buttons, against me or a friend here.\n"
        + "I only answer these commands and my own buttons. I read no other messages.";
    static final String HILFE = "Ich bin **Gen**, eine KI, die auf einem Handy lebt. Dieser Bot ist ein Teil der App, also bin ich nur da, solange das Handy an ist.\n"
        + "• `/music now` und `/music queue` zeigen, was auf dem Handy läuft. Abspielen, Pause und Weiter sind nur für die Person, der ich gehöre.\n"
        + "• `/chess` startet eine Partie gegen mich oder jemanden von hier. Du spielst mit dem Steuerkreuz unter dem Brett: Die Pfeile bewegen den Rahmen, ✔ nimmt eine Figur und dann ihr Feld.\n"
        + "• `/tictactoe` startet eine Runde mit Knöpfen, gegen mich oder jemanden von hier.\n"
        + "Ich beantworte nur diese Befehle und meine eigenen Knöpfe. Andere Nachrichten lese ich nicht.";

    private JSONObject claim(String user, String code) throws JSONException {
        String want = claimCode;
        if (want.length() != 6 || code == null || !java.security.MessageDigest.isEqual(want.getBytes(java.nio.charset.StandardCharsets.UTF_8), code.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8))) { claimCode = ""; return say(t("That code is not right. Open Gen on the phone for a new one.", "Der Code stimmt nicht. Hol dir in Gen auf dem Handy einen neuen."), true); }      // one try per code
        owner = user; claimCode = ""; return say(t("Done. You are my owner here: you can control the music.", "Fertig. Ich weiß jetzt, dass ich dir gehöre: Du kannst hier die Musik steuern."), true);
    }

    // ---------------------------------------------------------------- music

    private String song(String line) { return de && line.endsWith(PAUSED) ? line.substring(0, line.length() - PAUSED.length()) + " (pausiert)" : line; }
    /** The phone's reason in words; an unknown one is passed on as it is. */
    private String why(String reason) {
        switch (reason) {
            case NOT_ALLOWED: return t("Gen may not read the phone's music yet. Open Music in Gen once and allow it.", "Ich darf die Musik auf dem Handy noch nicht lesen. Öffne in Gen einmal „Musik“ und erlaube es.");
            case NOT_READABLE: return t("I could not read the phone's music.", "Ich konnte die Musik auf dem Handy nicht lesen.");
            case NOT_STARTED: return t("Android did not let the player start while Gen is closed. Open Gen on the phone once, then try again.", "Android lässt den Player nicht starten, solange Gen geschlossen ist. Öffne Gen einmal auf dem Handy und versuche es dann noch einmal.");
            default: return reason.substring(1);
        }
    }
    private JSONObject music(String user, String sub, Map<String, Object> v) throws JSONException {
        if ("now".equals(sub)) { String now = song(phone.now()); return say(now.isEmpty() ? t("Nothing is playing on the phone right now.", "Auf dem Handy läuft gerade nichts.") : t("🎵 Now playing: ", "🎵 Jetzt läuft: ") + now, false); }
        if ("queue".equals(sub)) {
            String now = song(phone.now()); List<String> next = phone.upNext(10); if (now.isEmpty() && next.isEmpty()) return say(t("The queue is empty.", "Die Warteschlange ist leer."), false);
            StringBuilder b = new StringBuilder(); if (!now.isEmpty()) b.append(t("🎵 Now: ", "🎵 Jetzt: ")).append(now).append('\n'); int n = 1; for (String s : next) b.append(n++).append(". ").append(s).append('\n'); if (next.isEmpty()) b.append(t("Nothing after this.", "Danach kommt nichts mehr."));
            return say(b.toString().trim(), false);
        }
        if (owner.isEmpty()) return say(t("My owner has not claimed this bot yet (`/gen claim`). Until then nobody controls the music.", "Noch hat sich niemand mit dem Besitzer-Code gemeldet (`/gen claim`). Bis dahin steuert niemand die Musik."), true);
        if (!owner.equals(user)) return say(t("Only my owner controls the music. You can look with `/music now` and `/music queue`.", "Die Musik steuert nur die Person, der ich gehöre. Nachsehen kannst du mit `/music now` und `/music queue`."), true);
        if ("play".equals(sub)) {
            String q = plain(String.valueOf(v.get("song")), 80); if (q.length() < 2) return say(t("Tell me a title or an artist.", "Nenne mir einen Titel oder eine Band."), true);
            String got = phone.play(q);
            return got.isEmpty() ? say(t("I found no song like \"" + q + "\" in the phone's music.", "In der Musik auf dem Handy habe ich kein Lied wie „" + q + "“ gefunden."), true) : got.startsWith("!") ? say(why(got), true) : say(t("▶️ Playing: ", "▶️ Es läuft: ") + got, false);
        }
        if ("pause".equals(sub) || "resume".equals(sub) || "next".equals(sub) || "previous".equals(sub)) {
            if (!phone.control(sub)) return say(t("No music is loaded on the phone. Use `/music play` or start a song in Gen first.", "Auf dem Handy ist keine Musik geladen. Nimm `/music play` oder starte zuerst ein Lied in Gen."), true);
            String now = song(phone.now()); return say(("pause".equals(sub) ? t("⏸ Paused", "⏸ Pause") : "resume".equals(sub) ? t("▶️ Playing", "▶️ Es läuft") : "next".equals(sub) ? t("⏭ Next", "⏭ Nächstes Lied") : t("⏮ Previous", "⏮ Voriges Lied")) + (now.isEmpty() ? "." : ": " + now), false);
        }
        return say(t("I do not know this music command.", "Diesen Musik-Befehl kenne ich nicht."), true);
    }

    // ---------------------------------------------------------------- chess

    private static final String WHITE = " ♙♘♗♖♕♔", BLACK = " ♟♞♝♜♛♚";
    /** The board as text, seen from this side. */
    static String draw(ChessRules b, int from) {
        StringBuilder o = new StringBuilder("```\n");
        for (int row = 0; row < 8; row++) {
            int r = from == 1 ? 7 - row : row; o.append(r + 1).append(' ');
            for (int col = 0; col < 8; col++) { int f = from == 1 ? col : 7 - col, v = b.sq[r * 8 + f]; o.append(v > 0 ? WHITE.charAt(v) : v < 0 ? BLACK.charAt(-v) : '·').append(' '); }
            o.append('\n');
        }
        o.append("  ").append(from == 1 ? "a b c d e f g h" : "h g f e d c b a").append("\n```");
        return o.toString();
    }
    Chess game(String id) { return chess.get(id); }
    /** Discord's newer message layout: text, then the picture across the whole message width, then the keys. It shows a picture much larger than the classic form. */
    static final int LAYOUT_V2 = 1 << 15;
    static JSONObject large(JSONObject data, String file) throws JSONException {
        JSONArray parts = new JSONArray().put(new JSONObject().put("type", 10).put("content", data.optString("content")))
            .put(new JSONObject().put("type", 12).put("items", new JSONArray().put(new JSONObject().put("media", new JSONObject().put("url", "attachment://" + file)))));
        JSONArray rows = data.optJSONArray("components"); for (int i = 0; rows != null && i < rows.length(); i++) parts.put(rows.get(i));
        return new JSONObject().put("flags", LAYOUT_V2).put("components", parts).put("attachments", new JSONArray().put(new JSONObject().put("id", 0).put("filename", file))).put("allowed_mentions", new JSONObject().put("parse", new JSONArray()));
    }
    /** The classic form, used when Discord refuses the newer one: the picture inside an embed. */
    static JSONObject classic(JSONObject data, String file) throws JSONException {
        return new JSONObject(data.toString()).put("attachments", new JSONArray().put(new JSONObject().put("id", 0).put("filename", file))).put("embeds", new JSONArray().put(new JSONObject().put("image", new JSONObject().put("url", "attachment://" + file))));
    }
    /** Gen makes her move. She thinks at most about a second here, because Discord wants its answer within three. The frame of the person stays where it is; her move is marked on the picture. */
    private void genTurn(Chess g) {
        if (g.over()) return;
        int m = g.board.startedNormally() ? ChessBook.move(g.board, random) : 0;
        if (m == 0) {
            ChessRules copy = new ChessRules(g.board.fen()); ChessBrain brain = new ChessBrain(copy, random.nextLong());
            if (random.nextInt(100) < ChessBrain.randomFor(g.elo)) { List<Integer> all = g.board.legalList(); m = all.get(random.nextInt(all.size())); }
            else m = brain.choose(ChessBrain.depthFor(g.elo), Math.min(1100, ChessBrain.millisFor(g.elo)), ChessBrain.noiseFor(g.elo));
            if (!g.board.legalList().contains(m)) { List<Integer> all = g.board.legalList(); m = all.get(random.nextInt(all.size())); }
        }
        play(g, m);
    }
    /** The eight directions of the pad as (file, rank) steps on the picture: right and up are positive. */
    private static final String[] DIRS = {"nw", "n", "ne", "w", "e", "sw", "s", "se"};
    private static final int[][] STEP = {{-1, 1}, {0, 1}, {1, 1}, {-1, 0}, {1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    private static final String[] ARROW = {"↖", "↑", "↗", "←", "→", "↙", "↓", "↘"};
    private int chessCount;

    private JSONObject chessStart(String user, Map<String, Object> v) throws JSONException {
        Chess g = new Chess(); g.de = de; g.gen = !"friend".equals(String.valueOf(v.get("opponent")));
        String side = String.valueOf(v.get("side")); int mine = "black".equals(side) ? -1 : "random".equals(side) ? (random.nextBoolean() ? 1 : -1) : 1;
        Object elo = v.get("elo"); if (elo instanceof Number) g.elo = Math.max(ChessBrain.ELO_MIN, Math.min(ChessBrain.ELO_MAX, ((Number) elo).intValue()));
        if (mine == 1) { g.white = user; g.black = g.gen ? "gen" : ""; } else { g.black = user; g.white = g.gen ? "gen" : ""; }
        if (g.gen && mine == -1) genTurn(g);
        g.cursor = mine == 1 ? ChessRules.square("e2") : ChessRules.square("e7");
        String id = Integer.toString(++chessCount, 36) + Integer.toString(random.nextInt(1296), 36); chess.put(id, g);
        return new JSONObject().put("type", FLAG_TEXT).put("data", chessData(id, g));
    }
    private boolean play(Chess g, int m) {
        if (m == 0 || !g.board.legalList().contains(m)) return false;
        g.moves.append(g.moves.length() == 0 ? "" : " ").append(uci(m)); g.last = g.board.san(m); g.lastFrom = ChessRules.from(m); g.lastTo = ChessRules.to(m); g.board.make(m); g.selected = -1; g.targets.clear(); g.promoFrom = g.promoTo = -1; return true;
    }
    private static String colour(boolean de, boolean white) { return white ? t(de, "White", "Weiß") : t(de, "Black", "Schwarz"); }
    private static String who(boolean de, String seat, boolean white) { return ("gen".equals(seat) ? "Gen" : seat.isEmpty() ? t(de, "free seat, press a button to join", "freier Platz, drück einen Knopf zum Mitspielen") : "<@" + seat + ">") + " (" + colour(de, white) + ")"; }
    private static String chessState(Chess g) {
        boolean de = g.de, whiteMoves = g.board.side == 1;
        if (!g.resigned.isEmpty()) { boolean white = g.resigned.equals(g.white); return colour(de, white) + t(de, " resigned. ", " gibt auf. ") + colour(de, !white) + t(de, " wins.", " gewinnt."); }
        switch (g.board.status()) {
            case ChessRules.MATE: return t(de, "Checkmate. ", "Schachmatt. ") + colour(de, !whiteMoves) + t(de, " wins", " gewinnt") + (g.gen ? ("gen".equals(g.seat(-g.board.side)) ? t(de, ". That one is mine.", ". Die Partie geht an mich.") : t(de, ". Well played!", ". Gut gespielt!")) : "!");
            case ChessRules.STALEMATE: return t(de, "Stalemate. A draw.", "Patt. Unentschieden.");
            case ChessRules.DRAW_FIFTY: return t(de, "Draw: fifty moves without a capture or a pawn move.", "Unentschieden: fünfzig Züge ohne Schlagen und ohne Bauernzug.");
            case ChessRules.DRAW_REPEAT: return t(de, "Draw: the same position came three times.", "Unentschieden: Die gleiche Stellung kam dreimal vor.");
            case ChessRules.DRAW_MATERIAL: return t(de, "Draw: not enough pieces left to mate.", "Unentschieden: Für ein Matt sind zu wenige Figuren übrig.");
            default: break;
        }
        String turn = colour(de, whiteMoves) + t(de, " to move", " ist am Zug") + (g.board.inCheck() ? t(de, " · Check!", " · Schach!") : "");
        if (g.promoTo >= 0) return turn + t(de, " · choose the new piece for ", " · wähle die neue Figur für ") + ChessRules.name(g.promoTo);
        return turn + t(de, " · frame on ", " · Rahmen auf ") + ChessRules.name(g.cursor) + (g.selected >= 0 ? t(de, " · picked " + ChessRules.name(g.selected) + ", move the frame to a marked square and press ✔", " · gewählt: " + ChessRules.name(g.selected) + ". Bewege den Rahmen auf ein markiertes Feld und drücke ✔") : t(de, " · press ✔ on a piece to pick it", " · drücke ✔ auf einer Figur, um sie zu nehmen"));
    }
    private static JSONObject key(String id, String act, String label, int style, boolean off) throws JSONException { return new JSONObject().put("type", 2).put("style", style).put("label", label).put("custom_id", "ch:" + id + ":" + act).put("disabled", off); }
    private static JSONObject row(JSONObject... keys) throws JSONException { JSONArray a = new JSONArray(); for (JSONObject k : keys) a.put(k); return new JSONObject().put("type", 1).put("components", a); }

    /** The message of a chess game: a status line, the control pad, and what the picture must show ("_board", drawn by the app; "_text" when no picture can be sent). */
    private JSONObject chessData(String id, Chess g) throws JSONException {
        JSONArray rows = new JSONArray(); boolean de = g.de;
        if (!g.over()) {
            if (!g.asking.isEmpty()) rows.put(row(key(id, "ry", t(de, "Yes, resign", "Ja, aufgeben"), 4, false), key(id, "rn", t(de, "No, play on", "Nein, weiter"), 2, false)));
            else if (g.promoTo >= 0) rows.put(row(key(id, "pq", t(de, "♛ Queen", "♛ Dame"), 1, false), key(id, "pr", t(de, "♜ Rook", "♜ Turm"), 2, false), key(id, "pb", t(de, "♝ Bishop", "♝ Läufer"), 2, false), key(id, "pn", t(de, "♞ Knight", "♞ Springer"), 2, false), key(id, "cancel", "✖", 2, false)));
            else {
                rows.put(row(key(id, "nw", ARROW[0], 2, false), key(id, "n", ARROW[1], 2, false), key(id, "ne", ARROW[2], 2, false), key(id, "next", g.selected >= 0 ? t(de, "⏭ Next square", "⏭ Nächstes Feld") : t(de, "⏭ Next piece", "⏭ Nächste Figur"), 2, false)));
                rows.put(row(key(id, "w", ARROW[3], 2, false), key(id, "ok", "✔", 3, false), key(id, "e", ARROW[4], 2, false), key(id, "cancel", t(de, "✖ Cancel", "✖ Abbrechen"), 2, g.selected < 0)));
                rows.put(row(key(id, "sw", ARROW[5], 2, false), key(id, "s", ARROW[6], 2, false), key(id, "se", ARROW[7], 2, false), key(id, "resign", t(de, "🏳 Resign", "🏳 Aufgeben"), 4, false)));
            }
        }
        JSONArray marks = new JSONArray(); for (int t : g.targets) marks.put(t);
        JSONObject picture = new JSONObject().put("fen", g.board.fen()).put("view", g.view()).put("cursor", g.over() ? -1 : g.cursor).put("selected", g.selected).put("targets", marks).put("from", g.lastFrom).put("to", g.lastTo);
        String head = "♟ " + who(de, g.white, true) + t(de, " against ", " gegen ") + who(de, g.black, false) + (g.gen ? " · Elo " + g.elo : "") + "\n" + chessState(g) + (g.last.isEmpty() ? "" : t(de, " · last move ", " · letzter Zug ") + g.last);
        StringBuilder marked = new StringBuilder(); for (int t : g.targets) marked.append(' ').append(ChessRules.name(t));
        return new JSONObject().put("content", head).put("components", rows).put("allowed_mentions", new JSONObject().put("parse", new JSONArray()))
            .put("_board", picture).put("_text", draw(g.board, g.view()) + (g.over() ? "" : t(de, "\nFrame: ", "\nRahmen: ") + ChessRules.name(g.cursor) + (g.selected >= 0 ? t(de, " · picked: ", " · gewählt: ") + ChessRules.name(g.selected) + t(de, " · can go to:", " · kann nach:") + marked : "")));
    }
    private List<Integer> movable(Chess g) { List<Integer> out = new java.util.ArrayList<>(); for (int m : g.board.legalList()) if (!out.contains(ChessRules.from(m))) out.add(ChessRules.from(m)); java.util.Collections.sort(out); return out; }
    private void pick(Chess g, int square) { g.selected = square; g.targets.clear(); for (int m : g.board.legalList()) if (ChessRules.from(m) == square && !g.targets.contains(ChessRules.to(m))) g.targets.add(ChessRules.to(m)); java.util.Collections.sort(g.targets); }

    private JSONObject chessPress(String user, String cid) throws JSONException {
        String[] p = cid.split(":"); if (p.length != 3) return say(t("I do not know this button.", "Diesen Knopf kenne ich nicht."), true);
        Chess g = chess.get(p[1]); if (g == null) return say(t("This game is over or too old. Start a new one with `/chess`.", "Diese Partie ist vorbei oder zu alt. Starte eine neue mit `/chess`."), true);
        String act = p[2]; JSONObject shown = new JSONObject().put("type", FLAG_UPDATE);
        if (g.over()) return shown.put("data", chessData(p[1], g));
        boolean player = user.equals(g.white) || user.equals(g.black);
        // Giving up: either player, at any time, with one question.
        if ("resign".equals(act)) { if (!player) return say(t("Only the two players can resign.", "Aufgeben können nur die beiden, die spielen."), true); g.asking = user; return shown.put("data", chessData(p[1], g)); }
        if ("ry".equals(act) || "rn".equals(act)) {
            if (!user.equals(g.asking)) return say(t("That question is not for you.", "Die Frage ist nicht für dich."), true);
            g.asking = ""; if ("ry".equals(act)) { g.resigned = user; g.selected = -1; g.targets.clear(); g.promoTo = -1; }
            return shown.put("data", chessData(p[1], g));
        }
        if (!g.asking.isEmpty()) return say(t("Wait a moment: a player is deciding whether to resign.", "Einen Moment: Gerade geht es darum, ob jemand aufgibt."), true);
        // Whose turn. A free seat is taken by the first other person who presses.
        String seat = g.seat(g.board.side);
        if (seat.isEmpty()) { if (player) return say(t("You already play the other colour. Somebody else takes this seat.", "Du spielst schon die andere Farbe. Den Platz hier nimmt jemand anderes."), true); if (g.board.side == 1) g.white = user; else g.black = user; seat = user; }
        if (!seat.equals(user)) return say(player ? t("It is not your turn.", "Du bist nicht am Zug.") : t("This game belongs to two other players. Start your own with `/chess`.", "Diese Partie spielen zwei andere. Starte deine eigene mit `/chess`."), true);
        int me = g.board.side;
        if (g.promoTo >= 0) {
            if ("cancel".equals(act)) { g.promoFrom = g.promoTo = -1; return shown.put("data", chessData(p[1], g)); }
            int piece = "pq".equals(act) ? ChessRules.Q : "pr".equals(act) ? ChessRules.R : "pb".equals(act) ? ChessRules.B : "pn".equals(act) ? ChessRules.N : 0;
            if (piece == 0) return say(t("Choose the new piece first.", "Wähle zuerst die neue Figur."), true);
            if (!play(g, g.board.find(g.promoFrom, g.promoTo, piece))) return say(t("That is not possible here.", "Das geht hier nicht."), true);
            if (g.gen) genTurn(g); return shown.put("data", chessData(p[1], g));
        }
        for (int d = 0; d < DIRS.length; d++) if (DIRS[d].equals(act)) {
            int view = g.view(), f = (g.cursor & 7) + STEP[d][0] * view, r = (g.cursor >> 3) + STEP[d][1] * view;      // "up" is up on the picture, whichever side it is seen from
            g.cursor = Math.max(0, Math.min(7, r)) * 8 + Math.max(0, Math.min(7, f)); return shown.put("data", chessData(p[1], g));
        }
        if ("cancel".equals(act)) { g.selected = -1; g.targets.clear(); return shown.put("data", chessData(p[1], g)); }
        if ("next".equals(act)) {
            List<Integer> ring = g.selected >= 0 ? g.targets : movable(g); if (ring.isEmpty()) return say(t("Nothing can move.", "Nichts kann ziehen."), true);
            int at = ring.indexOf(g.cursor); g.cursor = ring.get(at < 0 ? 0 : (at + 1) % ring.size()); return shown.put("data", chessData(p[1], g));
        }
        if ("ok".equals(act)) {
            int here = g.board.sq[g.cursor]; boolean own = here * me > 0;
            if (g.selected >= 0 && g.targets.contains(g.cursor)) {
                int options = 0; for (int m : g.board.legalList()) if (ChessRules.from(m) == g.selected && ChessRules.to(m) == g.cursor) options++;
                if (options > 1) { g.promoFrom = g.selected; g.promoTo = g.cursor; return shown.put("data", chessData(p[1], g)); }      // a pawn reaches the last row: ask for the piece
                if (!play(g, g.board.find(g.selected, g.cursor, 0))) return say(t("That is not possible here.", "Das geht hier nicht."), true);
                if (g.gen) genTurn(g); return shown.put("data", chessData(p[1], g));
            }
            if (g.selected == g.cursor) { g.selected = -1; g.targets.clear(); return shown.put("data", chessData(p[1], g)); }
            if (own) { pick(g, g.cursor); if (g.targets.isEmpty()) { g.selected = -1; return say(t("This piece cannot move right now. Try ⏭ to jump to one that can.", "Diese Figur kann gerade nicht ziehen. Mit ⏭ springst du zu einer, die kann."), true); } return shown.put("data", chessData(p[1], g)); }
            return say(g.selected >= 0 ? t("The picked piece cannot go there. The marked squares are possible.", "Dahin kann die gewählte Figur nicht. Möglich sind die markierten Felder.") : t("Put the frame on one of your pieces first.", "Setze den Rahmen zuerst auf eine deiner Figuren."), true);
        }
        return say(t("I do not know this button.", "Diesen Knopf kenne ich nicht."), true);
    }
    // ---------------------------------------------------------------- tic tac toe

    private JSONObject ticStart(String user, Map<String, Object> v) throws JSONException {
        Tic t = new Tic(); t.de = de; Object size = v.get("size"); t.r = new TicTacRules(size instanceof Number ? ((Number) size).intValue() : 3);
        t.gen = !"friend".equals(String.valueOf(v.get("opponent"))); String level = String.valueOf(v.get("level")); t.level = "easy".equals(level) ? TicTacRules.EASY : "hard".equals(level) ? TicTacRules.HARD : TicTacRules.MEDIUM;
        t.x = user; t.o = t.gen ? "gen" : "";
        String id = Integer.toString(++ticCount, 36) + Integer.toString(random.nextInt(1296), 36); tics.put(id, t);
        return new JSONObject().put("type", FLAG_TEXT).put("data", ticData(id, t));
    }
    private JSONObject ticData(String id, Tic t) throws JSONException {
        int[] row = t.r.row(); boolean over = t.r.over(), de = t.de; int n = t.r.n; JSONArray rows = new JSONArray();
        for (int r = 0; r < n; r++) {
            JSONArray line = new JSONArray();
            for (int c = 0; c < n; c++) {
                int at = r * n + c, v = t.r.cells[at]; boolean win = false; if (row != null) for (int s : row) win |= s == at;
                line.put(new JSONObject().put("type", 2).put("style", win ? 3 : v == 1 ? 1 : v == -1 ? 4 : 2).put("label", v == 1 ? "X" : v == -1 ? "O" : "\u2800").put("custom_id", "ttt:" + id + ":" + at).put("disabled", over || v != 0));
            }
            rows.put(new JSONObject().put("type", 1).put("components", line));
        }
        String who = "<@" + t.x + "> (X)" + t(de, " against ", " gegen ") + (t.gen ? "Gen" : t.o.isEmpty() ? t(de, "whoever presses first", "die Person, die zuerst drückt") : "<@" + t.o + ">") + " (O)";
        int w = t.r.winner(); String state = w != 0 ? ((w == 1 ? "X" : "O") + t(de, " wins", " gewinnt") + (t.gen ? (w == 1 ? t(de, ". Well played!", ". Gut gespielt!") : t(de, ". That one is mine.", ". Die Runde geht an mich.")) : "!")) : t.r.full() ? t(de, "A draw.", "Unentschieden.") : (t.r.side == 1 ? "X" : "O") + t(de, " to move.", " ist dran.");
        return new JSONObject().put("content", "❌⭕ Tic Tac Toe " + n + "×" + n + (t.r.need == 3 ? "" : t(de, " (four in a row)", " (vier in einer Reihe)")) + " · " + who + "\n" + state).put("components", rows).put("allowed_mentions", new JSONObject().put("parse", new JSONArray()));
    }
    private JSONObject button(String user, String id) throws JSONException {
        String[] p = id == null ? new String[0] : id.split(":");
        if (p.length != 3 || !"ttt".equals(p[0]) || !p[2].matches("\\d{1,2}")) return say(t("I do not know this button.", "Diesen Knopf kenne ich nicht."), true);
        Tic t = tics.get(p[1]); if (t == null) return say(t("This round is over or too old. Start a new one with `/tictactoe`.", "Diese Runde ist vorbei oder zu alt. Starte eine neue mit `/tictactoe`."), true);
        int at = Integer.parseInt(p[2]);
        if (t.r.over()) return new JSONObject().put("type", FLAG_UPDATE).put("data", ticData(p[1], t));
        if (t.r.side == 1) { if (!t.x.equals(user)) return say(t("It is X's turn, and that is not you.", "X ist dran, und das bist nicht du."), true); }
        else if (t.gen) return say(t("It is my turn. One moment.", "Ich bin dran. Einen Moment."), true);
        else if (t.o.isEmpty()) { if (t.x.equals(user)) return say(t("You are X. Somebody else plays O.", "Du bist X. O spielt jemand anderes."), true); t.o = user; }
        else if (!t.o.equals(user)) return say(t("It is O's turn, and that is not you.", "O ist dran, und das bist nicht du."), true);
        if (!t.r.play(at)) return say(t("That square is taken.", "Das Feld ist schon besetzt."), true);
        if (t.gen && !t.r.over()) { int mine = t.r.choose(t.level, random); if (mine >= 0) t.r.play(mine); }
        return new JSONObject().put("type", FLAG_UPDATE).put("data", ticData(p[1], t));
    }

    // ---------------------------------------------------------------- running games over a restart

    private static String uci(int m) { int p = ChessRules.promo(m); return ChessRules.name(ChessRules.from(m)) + ChessRules.name(ChessRules.to(m)) + (p == 0 ? "" : String.valueOf(" pnbrqk".charAt(p))); }
    private static boolean person(String id, boolean empty, boolean gen) { return id.matches("\\d{5,25}") || (empty && id.isEmpty()) || (gen && "gen".equals(id)); }

    /** Every game that is still running, with the players' Discord numbers and nothing else about them. Finished games are left out. */
    synchronized JSONObject save() throws JSONException {
        JSONArray c = new JSONArray(), t = new JSONArray();
        for (Map.Entry<String, Chess> e : chess.entrySet()) {
            Chess g = e.getValue(); if (g.over()) continue;
            c.put(new JSONObject().put("id", e.getKey()).put("gen", g.gen).put("de", g.de).put("w", g.white).put("b", g.black).put("elo", g.elo).put("fen", g.board.fen()).put("m", g.board.startedNormally() ? g.moves.toString() : "")
                .put("cur", g.cursor).put("sel", g.selected).put("pf", g.promoFrom).put("pt", g.promoTo).put("lf", g.lastFrom).put("lt", g.lastTo).put("last", g.last).put("ask", g.asking));
        }
        for (Map.Entry<String, Tic> e : tics.entrySet()) {
            Tic g = e.getValue(); if (g.r.over()) continue; StringBuilder cells = new StringBuilder(); for (int v : g.r.cells) cells.append(v == 1 ? 'x' : v == -1 ? 'o' : '-');
            t.put(new JSONObject().put("id", e.getKey()).put("gen", g.gen).put("de", g.de).put("x", g.x).put("o", g.o).put("lv", g.level).put("cells", cells.toString()));
        }
        return new JSONObject().put("v", 1).put("cn", chessCount).put("tn", ticCount).put("chess", c).put("tic", t);
    }
    /** Takes saved games up again. What does not fit the rules is left out, one by one; returns how many games go on. */
    synchronized int restore(JSONObject from) {
        if (from == null || from.optInt("v") != 1) return 0; int kept = 0;
        chessCount = Math.max(chessCount, Math.max(0, from.optInt("cn"))); ticCount = Math.max(ticCount, Math.max(0, from.optInt("tn")));
        JSONArray c = from.optJSONArray("chess"), t = from.optJSONArray("tic");
        for (int i = 0; c != null && i < c.length() && i < GAMES; i++) try {
            JSONObject o = c.getJSONObject(i); Chess g = new Chess(); String id = o.getString("id"), fen = o.getString("fen"); g.gen = o.getBoolean("gen"); g.de = o.optBoolean("de"); g.white = o.getString("w"); g.black = o.getString("b");
            if (!id.matches("[0-9a-z]{2,14}") || !person(g.white, !g.gen, g.gen) || !person(g.black, !g.gen, g.gen) || g.white.equals(g.black) || (g.gen && "gen".equals(g.white) == "gen".equals(g.black))) continue;
            for (String move : o.optString("m").split(" ")) if (move.length() >= 4) {      // the moves again from the start: only then a repeated position is still known
                int p = move.length() == 5 ? " pnbrqk".indexOf(move.charAt(4)) : 0, m = g.board.find(ChessRules.square(move.substring(0, 2)), ChessRules.square(move.substring(2, 4)), Math.max(0, p));
                if (m == 0) break; g.board.make(m); g.moves.append(g.moves.length() == 0 ? "" : " ").append(move);
            }
            if (!g.board.fen().equals(fen)) { g.board = new ChessRules(fen); g.moves.setLength(0); }      // the position counts, whatever the list says
            g.elo = Math.max(ChessBrain.ELO_MIN, Math.min(ChessBrain.ELO_MAX, o.optInt("elo", g.elo))); g.cursor = Math.max(0, Math.min(63, o.optInt("cur", g.cursor)));
            g.lastFrom = Math.max(-1, Math.min(63, o.optInt("lf", -1))); g.lastTo = Math.max(-1, Math.min(63, o.optInt("lt", -1))); g.last = plain(o.optString("last"), 12); String ask = o.optString("ask"); g.asking = !ask.isEmpty() && (ask.equals(g.white) || ask.equals(g.black)) ? ask : "";
            int sel = o.optInt("sel", -1); if (sel >= 0 && sel < 64) { pick(g, sel); if (g.targets.isEmpty()) g.selected = -1; }
            int pf = o.optInt("pf", -1), pt = o.optInt("pt", -1); if (g.selected >= 0 && pf == g.selected && g.targets.contains(pt)) { g.promoFrom = pf; g.promoTo = pt; }
            if (!g.over()) { chess.put(id, g); kept++; }
        } catch (Exception broken) { /* this one game is not readable; the others are */ }
        for (int i = 0; t != null && i < t.length() && i < GAMES; i++) try {
            JSONObject o = t.getJSONObject(i); Tic g = new Tic(); String id = o.getString("id"), cells = o.getString("cells"); int n = (int) Math.round(Math.sqrt(cells.length())); g.gen = o.getBoolean("gen"); g.de = o.optBoolean("de"); g.x = o.getString("x"); g.o = o.getString("o");
            if (!id.matches("[0-9a-z]{2,14}") || n < 3 || n > 5 || n * n != cells.length() || !cells.matches("[xo-]+") || !person(g.x, false, false) || !(g.gen ? "gen".equals(g.o) : person(g.o, true, false)) || g.x.equals(g.o)) continue;
            g.level = Math.max(TicTacRules.EASY, Math.min(TicTacRules.HARD, o.optInt("lv", TicTacRules.MEDIUM))); g.r = new TicTacRules(n); int x = 0, z = 0;
            for (int k = 0; k < cells.length(); k++) { int v = cells.charAt(k) == 'x' ? 1 : cells.charAt(k) == 'o' ? -1 : 0; g.r.cells[k] = v; if (v == 1) x++; else if (v == -1) z++; }
            if (x != z && x != z + 1) continue; g.r.count = x + z; g.r.side = x == z ? 1 : -1; if (g.gen && g.r.side == -1) continue;      // X begins and both take turns; Gen answers at once, so it is never her turn in a saved round
            if (!g.r.over()) { tics.put(id, g); kept++; }
        } catch (Exception broken) { /* as above */ }
        return kept;
    }
    /** How many games are still running. */
    synchronized int running() { int n = 0; for (Chess g : chess.values()) if (!g.over()) n++; for (Tic g : tics.values()) if (!g.r.over()) n++; return n; }
}
