package org.genesis.preview;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Update 73: the Discord bot's rules with made-up interactions: commands, who may control the music, chess moves, tic tac toe buttons. */
public final class DiscordRulesTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    static final List<String> did = new ArrayList<>();
    static String playing = "";
    static JSONObject cmd(String user, String name, String sub, Object... kv) throws Exception {
        JSONArray opts = new JSONArray(); for (int i = 0; i < kv.length; i += 2) opts.put(new JSONObject().put("name", kv[i]).put("value", kv[i + 1]));
        JSONObject data = new JSONObject().put("name", name).put("options", sub == null ? opts : new JSONArray().put(new JSONObject().put("type", 1).put("name", sub).put("options", opts)));
        return new JSONObject().put("type", 2).put("channel_id", "777").put("member", new JSONObject().put("user", new JSONObject().put("id", user))).put("data", data);
    }
    static JSONObject press(String user, String id) throws Exception { return new JSONObject().put("type", 3).put("user", new JSONObject().put("id", user)).put("data", new JSONObject().put("custom_id", id)); }
    static JSONObject pad(JSONObject r, int row, int col) throws Exception { return r.getJSONObject("data").getJSONArray("components").getJSONObject(row).getJSONArray("components").getJSONObject(col); }
    static JSONObject board(JSONObject r) throws Exception { return r.getJSONObject("data").getJSONObject("_board"); }
    /** Plays a move with the pad only: walks the frame with the arrows as seen on the picture, ✔ on the piece, walks again, ✔ on the square. */
    static JSONObject walk(DiscordRules d, String user, String id, JSONObject r, int to) throws Exception {
        for (int guard = 0; guard < 20; guard++) {
            int at = board(r).getInt("cursor"), view = board(r).getInt("view"), df = ((to & 7) - (at & 7)) * view, dr = ((to >> 3) - (at >> 3)) * view; if (df == 0 && dr == 0) return r;
            String key = (dr > 0 ? "n" : dr < 0 ? "s" : "") + (df > 0 ? "e" : df < 0 ? "w" : ""); r = d.handle(press(user, "ch:" + id + ":" + key)); ok(r.getInt("type") == 7, "an arrow redraws the message");
        }
        throw new AssertionError("the frame did not arrive");
    }
    static JSONObject go(DiscordRules d, String user, String id, JSONObject r, String from, String to) throws Exception {
        r = walk(d, user, id, r, ChessRules.square(from)); r = d.handle(press(user, "ch:" + id + ":ok")); ok(r.getInt("type") == 7 && board(r).getInt("selected") == ChessRules.square(from), "picked " + from);
        r = walk(d, user, id, r, ChessRules.square(to)); return d.handle(press(user, "ch:" + id + ":ok"));
    }
    static String text(JSONObject r) { return r.getJSONObject("data").getString("content"); }
    static boolean onlyYou(JSONObject r) { return r.getJSONObject("data").optInt("flags") == 64; }
    static JSONObject cell(JSONObject r, int size, int at) { return r.getJSONObject("data").getJSONArray("components").getJSONObject(at / size).getJSONArray("components").getJSONObject(at % size); }

    public static void main(String[] a) throws Exception {
        DiscordRules.Phone phone = new DiscordRules.Phone() {
            public String now() { return playing; }
            public List<String> upNext(int limit) { List<String> l = new ArrayList<>(); if (!playing.isEmpty()) { l.add("Second song · B"); l.add("Third song · C"); } return l; }
            public String play(String q) { did.add("play " + q); if (q.contains("nothing")) return ""; if (q.contains("blocked")) return "!Open Gen once."; playing = "Found " + q + " · A"; return playing; }
            public boolean control(String action) { did.add(action); return !playing.isEmpty(); }
        };
        DiscordRules d = new DiscordRules(phone, new Random(7));
        final String OWNER = "100000000000000001", GUEST = "200000000000000002", THIRD = "300000000000000003";

        // Gateway messages and small rules
        JSONObject id = new JSONObject(DiscordRules.identify("tok")); ok(id.getInt("op") == 2 && id.getJSONObject("d").getInt("intents") == 1 && id.getJSONObject("d").getString("token").equals("tok"), "identify asks only for the server list, no message reading");
        ok(new JSONObject(DiscordRules.heartbeat(-1)).isNull("d") && new JSONObject(DiscordRules.heartbeat(42)).getLong("d") == 42, "heartbeat carries the last number");
        ok(new JSONObject(DiscordRules.resume("t", "s", 5)).getJSONObject("d").getString("session_id").equals("s"), "resume");
        ok(DiscordRules.fatal(4004) && DiscordRules.fatal(4014) && !DiscordRules.fatal(4000) && !DiscordRules.fatal(1006), "a wrong token or a refused setting stops the bot");
        ok(DiscordRules.resumable(4000) && DiscordRules.resumable(1006) && !DiscordRules.resumable(4007) && !DiscordRules.resumable(4009) && !DiscordRules.resumable(4004), "when a session can be continued");
        Random r = new Random(1); long last = 0; for (int i = 0; i < 12; i++) { long w = DiscordRules.backoff(i, r); ok(w >= 2000 && w <= 301000 && w + 1000 >= last, "waiting grows and stays under five minutes"); last = w; }
        // The sample is put together here from repeated letters, so no token-shaped text stands in the code. It is not a real token.
        String k1 = "A".repeat(26), k2 = "B".repeat(6), k3 = "C".repeat(38);
        ok(DiscordRules.tokenShape(k1 + "." + k2 + "." + k3) && !DiscordRules.tokenShape("hello") && !DiscordRules.tokenShape(null) && !DiscordRules.tokenShape("a.b.c") && !DiscordRules.tokenShape(k1 + "." + k2 + "." + "C".repeat(20) + " " + "C".repeat(17)) && !DiscordRules.tokenShape(k1 + "." + k3), "the shape of a bot token");
        ok(DiscordRules.invite("123").equals("https://discord.com/oauth2/authorize?client_id=123&scope=bot+applications.commands&permissions=18432"), "the invitation asks only for sending messages and links");
        JSONArray c = DiscordRules.commands(); ok(c.length() == 4, "four commands");
        for (int i = 0; i < c.length(); i++) { JSONObject x = c.getJSONObject(i); ok(x.getString("name").matches("[a-z]{1,32}") && x.getString("description").length() <= 100, "name and description fit Discord's limits");
            JSONArray o = x.getJSONArray("options"); ok(o.length() <= 25, "options"); for (int k = 0; k < o.length(); k++) { JSONObject s = o.getJSONObject(k); ok(s.getString("name").matches("[a-z]{1,32}") && s.getString("description").length() <= 100, "sub name " + s.getString("name")); JSONArray so = s.optJSONArray("options"); if (so != null) for (int q = 0; q < so.length(); q++) ok(so.getJSONObject(q).getString("description").length() <= 100 && so.getJSONObject(q).getString("name").matches("[a-z]{1,32}"), "option"); } }
        ok(DiscordRules.plain("**hi** @everyone <@1> [x](http://a) `c`\n\tnext", 50).equals("hi everyone 1 xhttp://a c next"), "a user's words are shown as plain text: " + DiscordRules.plain("**hi** @everyone <@1> [x](http://a) `c`\n\tnext", 50));
        ok(d.handle(new JSONObject().put("type", 1)).getInt("type") == 1, "ping");
        ok(d.handle(new JSONObject().put("type", 2).put("data", new JSONObject().put("name", "gen"))) == null, "no user: no answer");
        ok(d.handle(cmd("abc", "gen", "help")) == null, "a strange user id: no answer");
        JSONObject help = d.handle(cmd(GUEST, "gen", "help")); ok(onlyYou(help) && text(help).contains("I read no other messages"), "help");
        ok(help.getJSONObject("data").getJSONObject("allowed_mentions").getJSONArray("parse").length() == 0, "the bot never pings anybody");

        // Music: everybody may look, only the claimed owner controls
        ok(text(d.handle(cmd(GUEST, "music", "now"))).contains("Nothing is playing"), "nothing plays");
        ok(text(d.handle(cmd(GUEST, "music", "queue"))).equals("The queue is empty."), "empty queue");
        ok(onlyYou(d.handle(cmd(GUEST, "music", "pause"))) && did.isEmpty(), "unclaimed: nobody controls");
        ok(text(d.handle(cmd(GUEST, "gen", "claim", "code", "123456"))).contains("not right") && d.owner.isEmpty(), "no code set: no claim");
        d.claimCode = "482913";
        ok(text(d.handle(cmd(GUEST, "gen", "claim", "code", "000000"))).contains("not right") && d.owner.isEmpty() && d.claimCode.isEmpty(), "a wrong code burns the code");
        ok(text(d.handle(cmd(GUEST, "gen", "claim", "code", "482913"))).contains("not right"), "the burned code no longer works");
        d.claimCode = "771204"; ok(text(d.handle(cmd(OWNER, "gen", "claim", "code", " 771204 "))).startsWith("Done") && d.owner.equals(OWNER) && d.claimCode.isEmpty(), "the right code makes the owner");
        JSONObject no = d.handle(cmd(GUEST, "music", "play", "song", "anything")); ok(onlyYou(no) && text(no).contains("Only my owner") && did.isEmpty(), "a guest cannot play");
        ok(onlyYou(d.handle(cmd(GUEST, "music", "next"))) && did.isEmpty(), "a guest cannot skip");
        ok(text(d.handle(cmd(OWNER, "music", "pause"))).contains("No music is loaded"), "nothing loaded");
        ok(text(d.handle(cmd(OWNER, "music", "play", "song", "nothing here"))).contains("found no song"), "no match");
        ok(text(d.handle(cmd(OWNER, "music", "play", "song", "blocked"))).equals("Open Gen once."), "the phone's reason is passed on");
        ok(onlyYou(d.handle(cmd(OWNER, "music", "play", "song", "x"))), "too short a search");
        JSONObject played = d.handle(cmd(OWNER, "music", "play", "song", "**Blue** @everyone")); ok(text(played).equals("▶️ Playing: Found Blue everyone · A") && !onlyYou(played) && did.contains("play Blue everyone"), "the owner plays; formatting is stripped from the search");
        ok(text(d.handle(cmd(GUEST, "music", "now"))).contains("Found Blue everyone"), "a guest sees the song");
        ok(text(d.handle(cmd(GUEST, "music", "queue"))).contains("1. Second song · B") && text(d.handle(cmd(GUEST, "music", "queue"))).contains("2. Third song"), "the queue");
        for (String s : new String[]{"pause", "resume", "next", "previous"}) ok(!onlyYou(d.handle(cmd(OWNER, "music", s))) && did.contains(s), "owner: " + s);
        ok(onlyYou(d.handle(cmd(OWNER, "music", "explode"))), "unknown music command");

        // Chess: a control pad under a picture of the board
        JSONObject g = d.handle(cmd(GUEST, "chess", null, "side", "white", "elo", 900)); String cgid = pad(g, 0, 0).getString("custom_id").split(":")[1];
        ok(text(g).contains("<@" + GUEST + "> (White) against Gen (Black) · Elo 900") && text(g).contains("White to move · frame on e2") && !onlyYou(g), "a game against Gen starts for everyone to see");
        JSONArray rows = g.getJSONObject("data").getJSONArray("components"); ok(rows.length() == 3 && rows.getJSONObject(0).getJSONArray("components").length() == 4, "three rows of four keys");
        String[] want = {"↖", "↑", "↗", "⏭ Next piece", "←", "✔", "→", "✖ Cancel", "↙", "↓", "↘", "🏳 Resign"};
        for (int i = 0; i < 12; i++) ok(pad(g, i / 4, i % 4).getString("label").equals(want[i]), "key " + want[i]);
        ok(pad(g, 1, 3).getBoolean("disabled") && board(g).getInt("cursor") == ChessRules.square("e2") && board(g).getInt("view") == 1 && board(g).getString("fen").startsWith("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w"), "what the picture shows");
        ok(g.getJSONObject("data").getString("_text").contains("8 ♜ ♞ ♝ ♛ ♚ ♝ ♞ ♜") && g.getJSONObject("data").getString("_text").contains("Frame: e2"), "a text board in case no picture can be sent");
        JSONObject cr = d.handle(press(GUEST, "ch:" + cgid + ":n")); ok(cr.getInt("type") == 7 && board(cr).getInt("cursor") == ChessRules.square("e3"), "up moves the frame");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":ok")); ok(onlyYou(cr) && text(cr).contains("one of your pieces"), "an empty square cannot be picked");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":sw")); ok(board(cr).getInt("cursor") == ChessRules.square("d2"), "diagonal");
        for (int i = 0; i < 9; i++) cr = d.handle(press(GUEST, "ch:" + cgid + ":w")); ok(board(cr).getInt("cursor") == ChessRules.square("a2"), "the frame stops at the edge");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":s")); cr = d.handle(press(GUEST, "ch:" + cgid + ":ok")); ok(onlyYou(cr) && text(cr).contains("cannot move right now"), "a blocked rook cannot be picked");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":next")); ok(board(cr).getInt("cursor") == ChessRules.square("b1"), "Next jumps to a piece that can move");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":ok")); ok(board(cr).getInt("selected") == ChessRules.square("b1") && board(cr).getJSONArray("targets").toString().equals("[16,18]") && !pad(cr, 1, 3).getBoolean("disabled") && pad(cr, 0, 3).getString("label").equals("⏭ Next square"), "picked: its squares are marked");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":next")); ok(board(cr).getInt("cursor") == 16, "Next walks the marked squares"); cr = d.handle(press(GUEST, "ch:" + cgid + ":next")); ok(board(cr).getInt("cursor") == 18, "and on"); cr = d.handle(press(GUEST, "ch:" + cgid + ":next")); ok(board(cr).getInt("cursor") == 16, "and around");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":e")); cr = d.handle(press(GUEST, "ch:" + cgid + ":ok")); ok(onlyYou(cr) && text(cr).contains("cannot go there"), "an unmarked square is refused");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":cancel")); ok(board(cr).getInt("selected") == -1 && board(cr).getJSONArray("targets").length() == 0, "Cancel lets go");
        ok(onlyYou(d.handle(press(THIRD, "ch:" + cgid + ":n"))) && text(d.handle(press(THIRD, "ch:" + cgid + ":ok"))).contains("belongs to two other players"), "nobody else moves the frame in a game against Gen");
        long before = System.nanoTime(); cr = go(d, GUEST, cgid, cr, "e2", "e4"); long took = (System.nanoTime() - before) / 1000000L;
        ok(board(cr).getString("fen").contains(" w ") && !board(cr).getString("fen").startsWith("rnbqkbnr/pppppppp/8/8/4P3") && board(cr).getInt("from") >= 48 && text(cr).contains("last move ") && took < 2500, "my move, then hers at once, marked on the picture (" + took + " ms)");
        ok(text(d.handle(press(GUEST, "ch:nope:n"))).contains("over or too old") && text(d.handle(press(GUEST, "ch:" + cgid + ":fly"))).contains("do not know") && text(d.handle(press(GUEST, "ch:" + cgid))).contains("do not know"), "strange buttons");
        JSONObject blk = d.handle(cmd(THIRD, "chess", null, "side", "black", "elo", 99999)); ok(text(blk).contains("Gen (White) against <@" + THIRD + "> (Black) · Elo " + ChessBrain.ELO_MAX) && board(blk).getInt("view") == -1 && board(blk).getString("fen").contains(" b ") && board(blk).getInt("cursor") == ChessRules.square("e7") && text(blk).contains("last move "), "as Black she opens and the board is turned");
        String bid = pad(blk, 0, 0).getString("custom_id").split(":")[1]; cr = d.handle(press(THIRD, "ch:" + bid + ":n")); ok(board(cr).getInt("cursor") == ChessRules.square("e6"), "up is up on the turned picture");
        cr = d.handle(press(THIRD, "ch:" + bid + ":e")); ok(board(cr).getInt("cursor") == ChessRules.square("d6"), "right is right on the turned picture");
        // Resign: a question first
        cr = d.handle(press(GUEST, "ch:" + cgid + ":resign")); ok(cr.getJSONObject("data").getJSONArray("components").length() == 1 && pad(cr, 0, 0).getString("label").equals("Yes, resign"), "resign asks first");
        ok(text(d.handle(press(THIRD, "ch:" + cgid + ":ry"))).contains("not for you"), "only the asker answers"); cr = d.handle(press(GUEST, "ch:" + cgid + ":rn")); ok(cr.getJSONObject("data").getJSONArray("components").length() == 3, "No goes on");
        d.handle(press(GUEST, "ch:" + cgid + ":resign")); cr = d.handle(press(GUEST, "ch:" + cgid + ":ry")); ok(text(cr).contains("White resigned. Black wins.") && cr.getJSONObject("data").getJSONArray("components").length() == 0 && board(cr).getInt("cursor") == -1, "resigned: the pad is gone");
        cr = d.handle(press(GUEST, "ch:" + cgid + ":n")); ok(cr.getInt("type") == 7 && cr.getJSONObject("data").getJSONArray("components").length() == 0, "a finished game stays finished");
        // Two people
        JSONObject cf = d.handle(cmd(OWNER, "chess", null, "opponent", "friend")); String cfid = pad(cf, 0, 0).getString("custom_id").split(":")[1];
        ok(text(cf).contains("<@" + OWNER + "> (White) against free seat") && !text(cf).contains("Elo"), "a game for two");
        cr = go(d, OWNER, cfid, cf, "e2", "e4"); ok(board(cr).getString("fen").startsWith("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b") && board(cr).getInt("view") == -1 && text(cr).contains("Black to move"), "White moved; the picture turns to Black");
        ok(text(d.handle(press(OWNER, "ch:" + cfid + ":n"))).contains("already play the other colour"), "one person cannot take both seats");
        cr = d.handle(press(GUEST, "ch:" + cfid + ":n")); ok(text(cr).contains("<@" + GUEST + "> (Black)"), "the first other person takes the free seat");
        ok(text(d.handle(press(THIRD, "ch:" + cfid + ":n"))).contains("two other players") && text(d.handle(press(OWNER, "ch:" + cfid + ":n"))).contains("not your turn"), "turns and seats are kept");
        cr = go(d, GUEST, cfid, cr, "d7", "d5"); cr = go(d, OWNER, cfid, cr, "e4", "d5"); ok(board(cr).getString("fen").startsWith("rnbqkbnr/ppp1pppp/8/3P4/8/8/PPPP1PPP/RNBQKBNR b") && text(cr).contains("last move exd5"), "a capture is the same two presses");
        // Special moves with the same keys
        DiscordRules.Chess sp = d.game(cfid); sp.board = new ChessRules("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1"); cr = d.handle(press(OWNER, "ch:" + cfid + ":cancel")); cr = go(d, OWNER, cfid, cr, "e1", "g1");
        ok(board(cr).getString("fen").startsWith("r3k2r/8/8/8/8/8/8/R4RK1 b") && text(cr).contains("last move O-O"), "castling: move the king two squares");
        cr = go(d, GUEST, cfid, cr, "e8", "c8"); ok(board(cr).getString("fen").startsWith("2kr3r/") && text(cr).contains("O-O-O"), "long castling");
        sp.board = new ChessRules("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"); cr = d.handle(press(OWNER, "ch:" + cfid + ":cancel")); cr = go(d, OWNER, cfid, cr, "e5", "d6"); ok(board(cr).getString("fen").startsWith("4k3/8/3P4/8/8/8/8/4K3 b"), "en passant");
        sp.board = new ChessRules("3n2k1/4P3/8/8/8/8/6K1/8 w - - 0 1"); cr = d.handle(press(OWNER, "ch:" + cfid + ":cancel")); cr = go(d, OWNER, cfid, cr, "e7", "d8");
        ok(pad(cr, 0, 0).getString("label").equals("♛ Queen") && cr.getJSONObject("data").getJSONArray("components").getJSONObject(0).getJSONArray("components").length() == 5 && text(cr).contains("choose the new piece for d8") && board(cr).getString("fen").startsWith("3n2k1/4P3"), "a pawn on the last row asks for the piece");
        ok(text(d.handle(press(OWNER, "ch:" + cfid + ":n"))).contains("Choose the new piece first"), "nothing else until it is chosen");
        cr = d.handle(press(OWNER, "ch:" + cfid + ":cancel")); ok(cr.getJSONObject("data").getJSONArray("components").length() == 3 && board(cr).getInt("selected") == ChessRules.square("e7"), "or step back");
        cr = d.handle(press(OWNER, "ch:" + cfid + ":ok")); cr = d.handle(press(OWNER, "ch:" + cfid + ":pn")); ok(board(cr).getString("fen").startsWith("3N2k1/8/") && text(cr).contains("exd8=N"), "promotion to a knight, with a capture");
        sp.board = new ChessRules("6k1/5ppp/8/8/8/8/8/R3K3 w - - 0 1"); cr = d.handle(press(OWNER, "ch:" + cfid + ":cancel")); cr = go(d, OWNER, cfid, cr, "a1", "a8");
        ok(text(cr).contains("Checkmate. White wins!") && cr.getJSONObject("data").getJSONArray("components").length() == 0 && board(cr).getInt("view") == 1, "mate ends the game");
        JSONObject raw = d.handle(cmd(GUEST, "chess", null)).getJSONObject("data"); raw.remove("_board"); raw.remove("_text"); JSONObject big = DiscordRules.large(raw, "board.jpg"), old = DiscordRules.classic(raw, "board.jpg");
        ok(big.getInt("flags") == 32768 && !big.has("content") && !big.has("embeds") && big.getJSONArray("components").length() == 5 && big.getJSONArray("components").getJSONObject(0).getInt("type") == 10 && big.getJSONArray("components").getJSONObject(0).getString("content").equals(raw.getString("content"))
            && big.getJSONArray("components").getJSONObject(1).getJSONArray("items").getJSONObject(0).getJSONObject("media").getString("url").equals("attachment://board.jpg") && big.getJSONArray("components").getJSONObject(2).getInt("type") == 1 && big.getJSONObject("allowed_mentions").getJSONArray("parse").length() == 0, "the large layout: text, picture, keys");
        ok(old.getString("content").equals(raw.getString("content")) && old.getJSONArray("components").length() == 3 && old.getJSONArray("embeds").getJSONObject(0).getJSONObject("image").getString("url").equals("attachment://board.jpg") && !old.has("flags") && !raw.has("embeds"), "the classic layout as a fallback");
        // A whole game against Gen with nothing but the pad
        DiscordRules d2 = new DiscordRules(phone, new Random(3)); JSONObject cur = d2.handle(cmd(GUEST, "chess", null, "side", "random", "elo", 300)); String id2 = pad(cur, 0, 0).getString("custom_id").split(":")[1]; Random pick = new Random(5); int moves = 0;
        while (cur.getJSONObject("data").getJSONArray("components").length() > 0 && moves < 400) {
            ChessRules shadow = new ChessRules(board(cur).getString("fen")); List<Integer> legal = shadow.legalList(); int m = legal.get(pick.nextInt(legal.size()));
            cur = go(d2, GUEST, id2, cur, ChessRules.name(ChessRules.from(m)), ChessRules.name(ChessRules.to(m)));
            if (ChessRules.promo(m) != 0) { ok(pad(cur, 0, 0).getString("label").equals("♛ Queen"), "promotion asked in the long game"); cur = d2.handle(press(GUEST, "ch:" + id2 + ":" + new String[]{"", "", "pn", "pb", "pr", "pq"}[ChessRules.promo(m)])); }
            ok(cur.getInt("type") == 7 && !onlyYou(cur), "move " + moves + " went through the pad"); moves++;
            if (cur.getJSONObject("data").getJSONArray("components").length() > 0) { ChessRules now = new ChessRules(board(cur).getString("fen")); ok(now.side == shadow.side && now.status() == ChessRules.PLAYING, "she answered and it is my turn again"); }
        }
        ok(moves > 5 && new ChessRules(board(cur).getString("fen")).status() != ChessRules.PLAYING, "the game ends by the rules after " + moves + " moves");
        // Gen on Hard never loses a 3×3 round, whatever is pressed.
        for (int seed = 0; seed < 40; seed++) {
            DiscordRules dd = new DiscordRules(phone, new Random(seed)); JSONObject s = dd.handle(cmd(OWNER, "tictactoe", null, "level", "hard")); String gid = cell(s, 3, 0).getString("custom_id").split(":")[1]; Random rr = new Random(seed * 31L);
            for (int step = 0; step < 9 && !text(s).contains("wins") && !text(s).contains("draw"); step++) { List<Integer> free = new ArrayList<>(); for (int i = 0; i < 9; i++) if (!cell(s, 3, i).getBoolean("disabled")) free.add(i); if (free.isEmpty()) break; s = dd.handle(press(OWNER, "ttt:" + gid + ":" + free.get(rr.nextInt(free.size())))); }
            ok(!text(s).contains("X wins"), "hard Gen does not lose round " + seed); if (text(s).contains("O wins")) { int green = 0; for (int i = 0; i < 9; i++) { if (cell(s, 3, i).getInt("style") == 3) green++; ok(cell(s, 3, i).getBoolean("disabled"), "a finished board is locked"); } ok(green == 3, "the winning row is green"); }
        }
        // Friend mode on 5×5: the first other person becomes O, then only those two play, in turn.
        JSONObject f = d.handle(cmd(OWNER, "tictactoe", null, "opponent", "friend", "size", 5)); String fg = cell(f, 5, 0).getString("custom_id").split(":")[1];
        ok(f.getJSONObject("data").getJSONArray("components").length() == 5 && text(f).contains("whoever presses first") && text(f).contains("four in a row"), "5×5 against a friend");
        ok(onlyYou(d.handle(press(GUEST, "ttt:" + fg + ":0"))), "O cannot start");
        f = d.handle(press(OWNER, "ttt:" + fg + ":0")); ok(text(f).contains("O to move"), "X starts");
        ok(onlyYou(d.handle(press(OWNER, "ttt:" + fg + ":1"))), "X cannot play for O");
        f = d.handle(press(GUEST, "ttt:" + fg + ":5")); ok(text(f).contains("<@" + GUEST + "> (O)") && cell(f, 5, 5).getString("label").equals("O"), "the first other person is O");
        ok(onlyYou(d.handle(press(THIRD, "ttt:" + fg + ":6"))) && onlyYou(d.handle(press(GUEST, "ttt:" + fg + ":6"))), "a third person and the wrong turn are refused");
        for (int[] step : new int[][]{{1, 10}, {2, 15}, {3, -1}}) { f = d.handle(press(OWNER, "ttt:" + fg + ":" + step[0])); if (step[1] >= 0) f = d.handle(press(GUEST, "ttt:" + fg + ":" + step[1])); }
        ok(text(f).contains("X wins!") && cell(f, 5, 3).getInt("style") == 3 && cell(f, 5, 24).getBoolean("disabled"), "four in a row wins and locks the board");
        ok(d.handle(press(GUEST, "ttt:" + fg + ":20")).getInt("type") == 7, "pressing a finished board only shows it again");
        ok(text(d.handle(cmd(GUEST, "unknown", null))).contains("do not know"), "an unknown command");
        System.out.println("PASS DiscordRules " + n + " checks");
    }
}
