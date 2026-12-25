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

    /** One chess game on Discord. Players are Discord user ids, "gen" for her, "" for a seat that is still free. */
    static final class Chess {
        ChessRules board = new ChessRules(); boolean gen = true; String white = "", black = ""; int elo = 800;
        int cursor = 12, selected = -1, promoFrom = -1, promoTo = -1, lastFrom = -1, lastTo = -1; List<Integer> targets = new java.util.ArrayList<>();
        String last = "", resigned = "", asking = "";
        String seat(int side) { return side == 1 ? white : black; }
        boolean over() { return !resigned.isEmpty() || board.status() != ChessRules.PLAYING; }
        /** The side the picture is seen from: against Gen the person's side, with two people the side to move. */
        int view() { return gen ? ("gen".equals(white) ? -1 : 1) : (over() ? 1 : board.side); }
    }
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
        all.put(command("chess", "Chess with a control pad, against Gen or a friend here",
            option(3, "opponent", "Against whom", false).put("choices", new JSONArray().put(choice("Gen", "gen")).put(choice("A friend here", "friend"))),
            option(3, "side", "Your colour", false).put("choices", new JSONArray().put(choice("White", "white")).put(choice("Black", "black")).put(choice("Random", "random"))),
            option(4, "elo", "Gen's strength, " + ChessBrain.ELO_MIN + " to " + ChessBrain.ELO_MAX, false).put("min_value", ChessBrain.ELO_MIN).put("max_value", ChessBrain.ELO_MAX)));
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
        if (type == 3) { String cid = data.optString("custom_id"); return cid.startsWith("ch:") ? chessPress(user, cid) : button(user, cid); }
        if (type != 2) return null;
        String name = data.optString("name"); JSONArray options = data.optJSONArray("options"); JSONObject first = options == null ? null : options.optJSONObject(0);
        boolean hasSub = first != null && first.optInt("type") == 1; String subName = hasSub ? first.optString("name") : ""; Map<String, Object> v = values(hasSub ? first.optJSONArray("options") : options);
        String channel = i.optString("channel_id");
        switch (name) {
            case "gen": return "claim".equals(subName) ? claim(user, String.valueOf(v.get("code"))) : say(HELP, true);
            case "music": return music(user, subName, v);
            case "chess": return chessStart(user, v);
            case "tictactoe": return ticStart(user, v);
            default: return say("I do not know this command.", true);
        }
    }

    static final String HELP = "I am **Gen**, an AI that lives on her owner's phone. This bot is part of the app, so I am only here while the phone is on.\n"
        + "• `/music now` and `/music queue` show what plays on the phone. Play, pause and skip are for my owner.\n"
        + "• `/chess` starts a game against me or a friend here. You play with the control pad under the board: arrows move the frame, ✔ picks a piece and then its square.\n"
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
    /** Gen's move. She thinks at most about a second here, because Discord wants its answer within three. */
    /** Gen makes her move. The frame of the person stays where it is; her move is marked on the picture. */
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
        Chess g = new Chess(); g.gen = !"friend".equals(String.valueOf(v.get("opponent")));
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
        g.last = g.board.san(m); g.lastFrom = ChessRules.from(m); g.lastTo = ChessRules.to(m); g.board.make(m); g.selected = -1; g.targets.clear(); g.promoFrom = g.promoTo = -1; return true;
    }
    private static String who(String seat, String colour) { return ("gen".equals(seat) ? "Gen" : seat.isEmpty() ? "free seat, press a button to join" : "<@" + seat + ">") + " (" + colour + ")"; }
    private static String chessState(Chess g) {
        if (!g.resigned.isEmpty()) return (g.resigned.equals(g.white) ? "White" : "Black") + " resigned. " + (g.resigned.equals(g.white) ? "Black" : "White") + " wins.";
        switch (g.board.status()) {
            case ChessRules.MATE: return "Checkmate. " + (g.board.side == 1 ? "Black" : "White") + " wins" + (g.gen ? ("gen".equals(g.seat(-g.board.side)) ? ". That one is mine." : ". Well played!") : "!");
            case ChessRules.STALEMATE: return "Stalemate. A draw.";
            case ChessRules.DRAW_FIFTY: return "Draw: fifty moves without a capture or a pawn move.";
            case ChessRules.DRAW_REPEAT: return "Draw: the same position came three times.";
            case ChessRules.DRAW_MATERIAL: return "Draw: not enough pieces left to mate.";
            default: break;
        }
        String turn = (g.board.side == 1 ? "White" : "Black") + " to move" + (g.board.inCheck() ? " · Check!" : "");
        if (g.promoTo >= 0) return turn + " · choose the new piece for " + ChessRules.name(g.promoTo);
        return turn + " · frame on " + ChessRules.name(g.cursor) + (g.selected >= 0 ? " · picked " + ChessRules.name(g.selected) + ", move the frame to a marked square and press ✔" : " · press ✔ on a piece to pick it");
    }
    private static JSONObject key(String id, String act, String label, int style, boolean off) throws JSONException { return new JSONObject().put("type", 2).put("style", style).put("label", label).put("custom_id", "ch:" + id + ":" + act).put("disabled", off); }
    private static JSONObject row(JSONObject... keys) throws JSONException { JSONArray a = new JSONArray(); for (JSONObject k : keys) a.put(k); return new JSONObject().put("type", 1).put("components", a); }

    /** The message of a chess game: a status line, the control pad, and what the picture must show ("_board", drawn by the app; "_text" when no picture can be sent). */
    private JSONObject chessData(String id, Chess g) throws JSONException {
        JSONArray rows = new JSONArray();
        if (!g.over()) {
            if (!g.asking.isEmpty()) rows.put(row(key(id, "ry", "Yes, resign", 4, false), key(id, "rn", "No, play on", 2, false)));
            else if (g.promoTo >= 0) rows.put(row(key(id, "pq", "♛ Queen", 1, false), key(id, "pr", "♜ Rook", 2, false), key(id, "pb", "♝ Bishop", 2, false), key(id, "pn", "♞ Knight", 2, false), key(id, "cancel", "✖", 2, false)));
            else {
                rows.put(row(key(id, "nw", ARROW[0], 2, false), key(id, "n", ARROW[1], 2, false), key(id, "ne", ARROW[2], 2, false), key(id, "next", g.selected >= 0 ? "⏭ Next square" : "⏭ Next piece", 2, false)));
                rows.put(row(key(id, "w", ARROW[3], 2, false), key(id, "ok", "✔", 3, false), key(id, "e", ARROW[4], 2, false), key(id, "cancel", "✖ Cancel", 2, g.selected < 0)));
                rows.put(row(key(id, "sw", ARROW[5], 2, false), key(id, "s", ARROW[6], 2, false), key(id, "se", ARROW[7], 2, false), key(id, "resign", "🏳 Resign", 4, false)));
            }
        }
        JSONArray marks = new JSONArray(); for (int t : g.targets) marks.put(t);
        JSONObject picture = new JSONObject().put("fen", g.board.fen()).put("view", g.view()).put("cursor", g.over() ? -1 : g.cursor).put("selected", g.selected).put("targets", marks).put("from", g.lastFrom).put("to", g.lastTo);
        String head = "♟ " + who(g.white, "White") + " against " + who(g.black, "Black") + (g.gen ? " · Elo " + g.elo : "") + "\n" + chessState(g) + (g.last.isEmpty() ? "" : " · last move " + g.last);
        StringBuilder marked = new StringBuilder(); for (int t : g.targets) marked.append(' ').append(ChessRules.name(t));
        return new JSONObject().put("content", head).put("components", rows).put("allowed_mentions", new JSONObject().put("parse", new JSONArray()))
            .put("_board", picture).put("_text", draw(g.board, g.view()) + (g.over() ? "" : "\nFrame: " + ChessRules.name(g.cursor) + (g.selected >= 0 ? " · picked: " + ChessRules.name(g.selected) + " · can go to:" + marked : "")));
    }
    private List<Integer> movable(Chess g) { List<Integer> out = new java.util.ArrayList<>(); for (int m : g.board.legalList()) if (!out.contains(ChessRules.from(m))) out.add(ChessRules.from(m)); java.util.Collections.sort(out); return out; }
    private void pick(Chess g, int square) { g.selected = square; g.targets.clear(); for (int m : g.board.legalList()) if (ChessRules.from(m) == square && !g.targets.contains(ChessRules.to(m))) g.targets.add(ChessRules.to(m)); java.util.Collections.sort(g.targets); }

    private JSONObject chessPress(String user, String cid) throws JSONException {
        String[] p = cid.split(":"); if (p.length != 3) return say("I do not know this button.", true);
        Chess g = chess.get(p[1]); if (g == null) return say("This game is over or too old. Start a new one with `/chess`.", true);
        String act = p[2]; JSONObject shown = new JSONObject().put("type", FLAG_UPDATE);
        if (g.over()) return shown.put("data", chessData(p[1], g));
        boolean player = user.equals(g.white) || user.equals(g.black);
        // Giving up: either player, at any time, with one question.
        if ("resign".equals(act)) { if (!player) return say("Only the two players can resign.", true); g.asking = user; return shown.put("data", chessData(p[1], g)); }
        if ("ry".equals(act) || "rn".equals(act)) {
            if (!user.equals(g.asking)) return say("That question is not for you.", true);
            g.asking = ""; if ("ry".equals(act)) { g.resigned = user; g.selected = -1; g.targets.clear(); g.promoTo = -1; }
            return shown.put("data", chessData(p[1], g));
        }
        if (!g.asking.isEmpty()) return say("Wait a moment: a player is deciding whether to resign.", true);
        // Whose turn. A free seat is taken by the first other person who presses.
        String seat = g.seat(g.board.side);
        if (seat.isEmpty()) { if (player) return say("You already play the other colour. Somebody else takes this seat.", true); if (g.board.side == 1) g.white = user; else g.black = user; seat = user; }
        if (!seat.equals(user)) return say(player ? "It is not your turn." : "This game belongs to two other players. Start your own with `/chess`.", true);
        int me = g.board.side;
        if (g.promoTo >= 0) {
            if ("cancel".equals(act)) { g.promoFrom = g.promoTo = -1; return shown.put("data", chessData(p[1], g)); }
            int piece = "pq".equals(act) ? ChessRules.Q : "pr".equals(act) ? ChessRules.R : "pb".equals(act) ? ChessRules.B : "pn".equals(act) ? ChessRules.N : 0;
            if (piece == 0) return say("Choose the new piece first.", true);
            if (!play(g, g.board.find(g.promoFrom, g.promoTo, piece))) return say("That is not possible here.", true);
            if (g.gen) genTurn(g); return shown.put("data", chessData(p[1], g));
        }
        for (int d = 0; d < DIRS.length; d++) if (DIRS[d].equals(act)) {
            int view = g.view(), f = (g.cursor & 7) + STEP[d][0] * view, r = (g.cursor >> 3) + STEP[d][1] * view;      // "up" is up on the picture, whichever side it is seen from
            g.cursor = Math.max(0, Math.min(7, r)) * 8 + Math.max(0, Math.min(7, f)); return shown.put("data", chessData(p[1], g));
        }
        if ("cancel".equals(act)) { g.selected = -1; g.targets.clear(); return shown.put("data", chessData(p[1], g)); }
        if ("next".equals(act)) {
            List<Integer> ring = g.selected >= 0 ? g.targets : movable(g); if (ring.isEmpty()) return say("Nothing can move.", true);
            int at = ring.indexOf(g.cursor); g.cursor = ring.get(at < 0 ? 0 : (at + 1) % ring.size()); return shown.put("data", chessData(p[1], g));
        }
        if ("ok".equals(act)) {
            int here = g.board.sq[g.cursor]; boolean own = here * me > 0;
            if (g.selected >= 0 && g.targets.contains(g.cursor)) {
                int options = 0; for (int m : g.board.legalList()) if (ChessRules.from(m) == g.selected && ChessRules.to(m) == g.cursor) options++;
                if (options > 1) { g.promoFrom = g.selected; g.promoTo = g.cursor; return shown.put("data", chessData(p[1], g)); }      // a pawn reaches the last row: ask for the piece
                if (!play(g, g.board.find(g.selected, g.cursor, 0))) return say("That is not possible here.", true);
                if (g.gen) genTurn(g); return shown.put("data", chessData(p[1], g));
            }
            if (g.selected == g.cursor) { g.selected = -1; g.targets.clear(); return shown.put("data", chessData(p[1], g)); }
            if (own) { pick(g, g.cursor); if (g.targets.isEmpty()) { g.selected = -1; return say("This piece cannot move right now. Try ⏭ to jump to one that can.", true); } return shown.put("data", chessData(p[1], g)); }
            return say(g.selected >= 0 ? "The picked piece cannot go there. The marked squares are possible." : "Put the frame on one of your pieces first.", true);
        }
        return say("I do not know this button.", true);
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
