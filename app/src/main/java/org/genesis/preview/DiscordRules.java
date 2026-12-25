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
 */
final class DiscordRules {
    /** What the bot needs from the phone. The service fills it in; the tests use a stand-in. */
    interface Phone {
        /** The running song as one line, or "" when nothing plays. */
        String now();
        /** The next songs, at most this many lines. */
        List<String> upNext(int limit);
        /** Plays the best match from the owner's own music; returns its line, or "" when nothing matches, or a line starting with "!" that says why it could not start. */
        String play(String query);
        /** "pause", "resume", "next", "previous". Returns false when no music is loaded. */
        boolean control(String action);
    }

    static final int EPHEMERAL = 64, GAMES = 200, FLAG_TEXT = 4, FLAG_UPDATE = 7;
    final Phone phone; final Random random;
    /** The owner's Discord user id ("" until claimed) and the code the app shows for claiming. */
    volatile String owner = ""; volatile String claimCode = "";
    private final Map<String, Chess> chess = new LinkedHashMap<String, Chess>(16, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Chess> e) { return size() > GAMES; } };
    private final Map<String, Tic> tics = new LinkedHashMap<String, Tic>(16, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Tic> e) { return size() > GAMES; } };
    private int ticCount;

    DiscordRules(Phone phone, Random random) { this.phone = phone; this.random = random; }

    static final class Chess { ChessRules board = new ChessRules(); int human = 1, elo = 800; String last = ""; }
    static final class Tic { TicTacRules r; String x = "", o = ""; boolean gen; int level; }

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

    private static JSONObject option(int type, String name, String about, boolean required) throws JSONException { return new JSONObject().put("type", type).put("name", name).put("description", about).put("required", required); }
    private static JSONObject sub(String name, String about, JSONObject... options) throws JSONException { JSONObject o = new JSONObject().put("type", 1).put("name", name).put("description", about); if (options.length > 0) { JSONArray a = new JSONArray(); for (JSONObject x : options) a.put(x); o.put("options", a); } return o; }
    private static JSONObject choice(String name, Object value) throws JSONException { return new JSONObject().put("name", name).put("value", value); }
    private static JSONObject command(String name, String about, JSONObject... options) throws JSONException { JSONArray a = new JSONArray(); for (JSONObject x : options) a.put(x); return new JSONObject().put("type", 1).put("name", name).put("description", about).put("options", a); }

    static JSONArray commands() throws JSONException {
        JSONArray all = new JSONArray();
        all.put(command("gen", "About Gen and this bot",
            sub("help", "What I can do here"),
            sub("claim", "Gen's owner: prove it is you with the code from the app", option(3, "code", "The six digits Gen shows on the phone", true))));
        all.put(command("music", "Gen's music player on her owner's phone",
            sub("now", "The song that is playing"), sub("queue", "What comes next"),
            sub("play", "Owner: play a song from the phone's own music", option(3, "song", "Title or artist", true)),
            sub("pause", "Owner: pause"), sub("resume", "Owner: go on"), sub("next", "Owner: next song"), sub("previous", "Owner: previous song")));
        all.put(command("chess", "Play chess against Gen",
            sub("new", "Start a game",
                option(3, "side", "Your colour", false).put("choices", new JSONArray().put(choice("White", "white")).put(choice("Black", "black")).put(choice("Random", "random"))),
                option(4, "elo", "Gen's strength, " + ChessBrain.ELO_MIN + " to " + ChessBrain.ELO_MAX, false).put("min_value", ChessBrain.ELO_MIN).put("max_value", ChessBrain.ELO_MAX)),
            sub("move", "Make your move", option(3, "move", "For example e4, Nf3, O-O or e2e4", true)),
            sub("board", "Show the board"), sub("resign", "Give up this game")));
        all.put(command("tictactoe", "Tic Tac Toe with buttons",
            option(3, "opponent", "Against whom", false).put("choices", new JSONArray().put(choice("Gen", "gen")).put(choice("A friend here", "friend"))),
            option(4, "size", "Board size", false).put("choices", new JSONArray().put(choice("3 x 3", 3)).put(choice("4 x 4", 4)).put(choice("5 x 5", 5))),
            option(3, "level", "How strong Gen plays", false).put("choices", new JSONArray().put(choice("Easy", "easy")).put(choice("Medium", "medium")).put(choice("Hard", "hard")))));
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
        int type = i.optInt("type"); String user = userOf(i);
        if (type == 1) return new JSONObject().put("type", 1);
        if (user.isEmpty()) return null;
        JSONObject data = i.optJSONObject("data"); if (data == null) return null;
        if (type == 3) return button(user, data.optString("custom_id"));
        if (type != 2) return null;
        String name = data.optString("name"); JSONArray options = data.optJSONArray("options"); JSONObject first = options == null ? null : options.optJSONObject(0);
        boolean hasSub = first != null && first.optInt("type") == 1; String subName = hasSub ? first.optString("name") : ""; Map<String, Object> v = values(hasSub ? first.optJSONArray("options") : options);
        String channel = i.optString("channel_id");
        switch (name) {
            case "gen": return "claim".equals(subName) ? claim(user, String.valueOf(v.get("code"))) : say(HELP, true);
            case "music": return music(user, subName, v);
            case "chess": return chessCommand(channel + ":" + user, subName, v);
            case "tictactoe": return ticStart(user, v);
            default: return say("I do not know this command.", true);
        }
    }

    static final String HELP = "I am **Gen**, an AI that lives on her owner's phone. This bot is part of the app, so I am only here while the phone is on.\n"
        + "• `/music now` and `/music queue` show what plays on the phone. Play, pause and skip are for my owner.\n"
        + "• `/chess new` starts a game against me, `/chess move` plays, for example `e4` or `Nf3`.\n"
        + "• `/tictactoe` starts a round with buttons, against me or a friend here.\n"
        + "I only answer these commands and my own buttons. I read no other messages.";

    private JSONObject claim(String user, String code) throws JSONException {
        String want = claimCode;
        if (want.length() != 6 || code == null || !java.security.MessageDigest.isEqual(want.getBytes(java.nio.charset.StandardCharsets.UTF_8), code.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8))) { claimCode = ""; return say("That code is not right. Open Gen on the phone for a new one.", true); }      // one try per code
        owner = user; claimCode = ""; return say("Done. You are my owner here: you can control the music.", true);
    }

    // ---------------------------------------------------------------- music

    private JSONObject music(String user, String sub, Map<String, Object> v) throws JSONException {
        if ("now".equals(sub)) { String now = phone.now(); return say(now.isEmpty() ? "Nothing is playing on the phone right now." : "🎵 Now playing: " + now, false); }
        if ("queue".equals(sub)) {
            String now = phone.now(); List<String> next = phone.upNext(10); if (now.isEmpty() && next.isEmpty()) return say("The queue is empty.", false);
            StringBuilder b = new StringBuilder(); if (!now.isEmpty()) b.append("🎵 Now: ").append(now).append('\n'); int n = 1; for (String s : next) b.append(n++).append(". ").append(s).append('\n'); if (next.isEmpty()) b.append("Nothing after this.");
            return say(b.toString().trim(), false);
        }
        if (owner.isEmpty()) return say("My owner has not claimed this bot yet (`/gen claim`). Until then nobody controls the music.", true);
        if (!owner.equals(user)) return say("Only my owner controls the music. You can look with `/music now` and `/music queue`.", true);
        if ("play".equals(sub)) {
            String q = plain(String.valueOf(v.get("song")), 80); if (q.length() < 2) return say("Tell me a title or an artist.", true);
            String got = phone.play(q);
            return got.isEmpty() ? say("I found no song like \"" + q + "\" in the phone's music.", true) : got.startsWith("!") ? say(got.substring(1), true) : say("▶️ Playing: " + got, false);
        }
        if ("pause".equals(sub) || "resume".equals(sub) || "next".equals(sub) || "previous".equals(sub)) {
            if (!phone.control(sub)) return say("No music is loaded on the phone. Use `/music play` or start a song in Gen first.", true);
            String now = phone.now(); return say(("pause".equals(sub) ? "⏸ Paused" : "resume".equals(sub) ? "▶️ Playing" : "next".equals(sub) ? "⏭ Next" : "⏮ Previous") + (now.isEmpty() ? "." : ": " + now), false);
        }
        return say("I do not know this music command.", true);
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
    /** The legal move a player means: short notation (e4, Nf3, exd5, O-O, e8=Q) or squares (e2e4, e7e8q). 0 when none or more than one fits. */
    static int parseMove(ChessRules b, String typed) {
        if (typed == null) return 0; String t = typed.trim().replace("0", "O").replaceAll("[+#!?\\s]", ""); if (t.isEmpty() || t.length() > 8) return 0;
        String lower = t.toLowerCase(java.util.Locale.ROOT);
        if (lower.matches("[a-h][1-8][-x]?[a-h][1-8]=?[qrbn]?")) {
            String s = lower.replaceAll("[-x=]", ""); int promo = s.length() == 5 ? " nbrq".indexOf(s.charAt(4)) + 1 : 0;
            int m = b.find(ChessRules.square(s.substring(0, 2)), ChessRules.square(s.substring(2, 4)), promo); if (m != 0) return m;
        }
        String want = t.replaceAll("[x=]", ""); int exact = 0, loose = 0, exactCount = 0, looseCount = 0;
        for (int m : b.legalList()) {
            String san = b.san(m).replaceAll("[+#x=]", "");
            if (san.equals(want)) { exact = m; exactCount++; }
            if (san.equalsIgnoreCase(want)) { loose = m; looseCount++; }
        }
        return exactCount == 1 ? exact : exactCount == 0 && looseCount == 1 ? loose : 0;
    }
    private static String ending(ChessRules b, int human) {
        switch (b.status()) {
            case ChessRules.MATE: return b.side == human ? "Checkmate. I won this one." : "Checkmate. You won!";
            case ChessRules.STALEMATE: return "Stalemate. A draw.";
            case ChessRules.DRAW_FIFTY: return "Draw: fifty moves without a capture or a pawn move.";
            case ChessRules.DRAW_REPEAT: return "Draw: the same position came three times.";
            case ChessRules.DRAW_MATERIAL: return "Draw: not enough pieces left to mate.";
            default: return "";
        }
    }
    /** Gen's move. She thinks at most about a second here, because Discord wants its answer within three. */
    private String genMove(Chess g) {
        if (g.board.status() != ChessRules.PLAYING) return "";
        int m = g.board.startedNormally() ? ChessBook.move(g.board, random) : 0;
        if (m == 0) {
            ChessRules copy = new ChessRules(g.board.fen()); ChessBrain brain = new ChessBrain(copy, random.nextLong());
            if (random.nextInt(100) < ChessBrain.randomFor(g.elo)) { List<Integer> all = g.board.legalList(); m = all.get(random.nextInt(all.size())); }
            else m = brain.choose(ChessBrain.depthFor(g.elo), Math.min(1100, ChessBrain.millisFor(g.elo)), ChessBrain.noiseFor(g.elo));
            if (!g.board.legalList().contains(m)) { List<Integer> all = g.board.legalList(); m = all.get(random.nextInt(all.size())); }
        }
        String san = g.board.san(m); g.board.make(m); return san;
    }
    private JSONObject chessCommand(String key, String sub, Map<String, Object> v) throws JSONException {
        Chess g = chess.get(key);
        if ("new".equals(sub)) {
            g = new Chess(); String side = String.valueOf(v.get("side")); g.human = "black".equals(side) ? -1 : "random".equals(side) ? (random.nextBoolean() ? 1 : -1) : 1;
            Object elo = v.get("elo"); if (elo instanceof Number) g.elo = Math.max(ChessBrain.ELO_MIN, Math.min(ChessBrain.ELO_MAX, ((Number) elo).intValue()));
            chess.put(key, g); String mine = g.human == -1 ? genMove(g) : "";
            return say("♟ New game. You play " + (g.human == 1 ? "White" : "Black") + ", I play at about Elo " + g.elo + "." + (mine.isEmpty() ? " Your move: `/chess move`." : " I open with **" + mine + "**. Your move.") + "\n" + draw(g.board, g.human), false);
        }
        if (g == null) return say("You have no game here. Start one with `/chess new`.", true);
        if ("board".equals(sub)) return say((g.board.status() == ChessRules.PLAYING ? (g.board.side == g.human ? "Your move." : "My move.") : ending(g.board, g.human)) + (g.last.isEmpty() ? "" : " Last: " + g.last + ".") + "\n" + draw(g.board, g.human), false);
        if ("resign".equals(sub)) { chess.remove(key); return say("You resigned. Good game. `/chess new` starts another.", false); }
        if ("move".equals(sub)) {
            if (g.board.status() != ChessRules.PLAYING) return say("This game is over. " + ending(g.board, g.human) + " Start another with `/chess new`.", true);
            if (g.board.side != g.human) { String mine = genMove(g); g.last = mine; }
            String typed = plain(String.valueOf(v.get("move")), 10); int m = parseMove(g.board, typed);
            if (m == 0) return say("I cannot play \"" + typed + "\" here. Write it like `e4`, `Nf3`, `exd5`, `O-O` or `e2e4`.", true);
            String yours = g.board.san(m); g.board.make(m); String mine = genMove(g); g.last = mine.isEmpty() ? yours : yours + ", then " + mine;
            String end = ending(g.board, g.human);
            String line = "You: **" + yours + "**" + (mine.isEmpty() ? "" : " · Gen: **" + mine + "**") + (end.isEmpty() ? (g.board.inCheck() ? " · Check!" : "") : " · " + end);
            return say(line + "\n" + draw(g.board, g.human), false);
        }
        return say("I do not know this chess command.", true);
    }

    // ---------------------------------------------------------------- tic tac toe

    private JSONObject ticStart(String user, Map<String, Object> v) throws JSONException {
        Tic t = new Tic(); Object size = v.get("size"); t.r = new TicTacRules(size instanceof Number ? ((Number) size).intValue() : 3);
        t.gen = !"friend".equals(String.valueOf(v.get("opponent"))); String level = String.valueOf(v.get("level")); t.level = "easy".equals(level) ? TicTacRules.EASY : "hard".equals(level) ? TicTacRules.HARD : TicTacRules.MEDIUM;
        t.x = user; t.o = t.gen ? "gen" : "";
        String id = Integer.toString(++ticCount, 36) + Integer.toString(random.nextInt(1296), 36); tics.put(id, t);
        return new JSONObject().put("type", FLAG_TEXT).put("data", ticData(id, t));
    }
    private JSONObject ticData(String id, Tic t) throws JSONException {
        int[] row = t.r.row(); boolean over = t.r.over(); int n = t.r.n; JSONArray rows = new JSONArray();
        for (int r = 0; r < n; r++) {
            JSONArray line = new JSONArray();
            for (int c = 0; c < n; c++) {
                int at = r * n + c, v = t.r.cells[at]; boolean win = false; if (row != null) for (int s : row) win |= s == at;
                line.put(new JSONObject().put("type", 2).put("style", win ? 3 : v == 1 ? 1 : v == -1 ? 4 : 2).put("label", v == 1 ? "X" : v == -1 ? "O" : "\u2800").put("custom_id", "ttt:" + id + ":" + at).put("disabled", over || v != 0));
            }
            rows.put(new JSONObject().put("type", 1).put("components", line));
        }
        String who = t.gen ? "<@" + t.x + "> (X) against Gen (O)" : "<@" + t.x + "> (X) against " + (t.o.isEmpty() ? "whoever presses first (O)" : "<@" + t.o + "> (O)");
        int w = t.r.winner(); String state = w != 0 ? ((w == 1 ? "X" : "O") + " wins" + (t.gen ? (w == 1 ? ". Well played!" : ". That one is mine.") : "!")) : t.r.full() ? "A draw." : (t.r.side == 1 ? "X" : "O") + " to move.";
        return new JSONObject().put("content", "❌⭕ Tic Tac Toe " + n + "×" + n + (t.r.need == 3 ? "" : " (four in a row)") + " · " + who + "\n" + state).put("components", rows).put("allowed_mentions", new JSONObject().put("parse", new JSONArray()));
    }
    private JSONObject button(String user, String id) throws JSONException {
        String[] p = id == null ? new String[0] : id.split(":");
        if (p.length != 3 || !"ttt".equals(p[0]) || !p[2].matches("\\d{1,2}")) return say("I do not know this button.", true);
        Tic t = tics.get(p[1]); if (t == null) return say("This round is over or too old. Start a new one with `/tictactoe`.", true);
        int at = Integer.parseInt(p[2]);
        if (t.r.over()) return new JSONObject().put("type", FLAG_UPDATE).put("data", ticData(p[1], t));
        if (t.r.side == 1) { if (!t.x.equals(user)) return say("It is X's turn, and that is not you.", true); }
        else if (t.gen) return say("It is my turn. One moment.", true);
        else if (t.o.isEmpty()) { if (t.x.equals(user)) return say("You are X. Somebody else plays O.", true); t.o = user; }
        else if (!t.o.equals(user)) return say("It is O's turn, and that is not you.", true);
        if (!t.r.play(at)) return say("That square is taken.", true);
        if (t.gen && !t.r.over()) { int mine = t.r.choose(t.level, random); if (mine >= 0) t.r.play(mine); }
        return new JSONObject().put("type", FLAG_UPDATE).put("data", ticData(p[1], t));
    }
}
