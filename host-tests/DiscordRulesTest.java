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

        // Chess
        ok(text(d.handle(cmd(GUEST, "chess", "move", "move", "e4"))).contains("no game here"), "no game yet");
        JSONObject g = d.handle(cmd(GUEST, "chess", "new", "side", "white", "elo", 900)); ok(text(g).contains("You play White") && text(g).contains("Elo 900") && text(g).contains("8 ♜ ♞ ♝ ♛ ♚ ♝ ♞ ♜") && text(g).contains("1 ♖ ♘ ♗ ♕ ♔ ♗ ♘ ♖") && text(g).contains("a b c d e f g h"), "a new game shows the board from White");
        JSONObject bad = d.handle(cmd(GUEST, "chess", "move", "move", "e5")); ok(onlyYou(bad) && text(bad).contains("cannot play"), "an illegal move is refused");
        long before = System.nanoTime(); JSONObject mv = d.handle(cmd(GUEST, "chess", "move", "move", "e4")); long took = (System.nanoTime() - before) / 1000000L;
        ok(text(mv).startsWith("You: **e4** · Gen: **") && took < 2500, "your move, then hers, in time for Discord (" + took + " ms)");
        ok(text(d.handle(cmd(GUEST, "chess", "board"))).startsWith("Your move. Last: e4, then "), "the board on request");
        ok(text(d.handle(cmd(THIRD, "chess", "move", "move", "d4"))).contains("no game here"), "games belong to their player");
        JSONObject blk = d.handle(cmd(THIRD, "chess", "new", "side", "black", "elo", 99999)); ok(text(blk).contains("You play Black") && text(blk).contains("Elo 1500") && text(blk).contains("I open with **") && text(blk).contains("h g f e d c b a"), "as Black she opens, the board is turned, Elo stays in range");
        ok(text(d.handle(cmd(GUEST, "chess", "resign"))).contains("resigned") && text(d.handle(cmd(GUEST, "chess", "board"))).contains("no game here"), "resign");
        ChessRules b = new ChessRules();
        ok(DiscordRules.parseMove(b, "e4") != 0 && DiscordRules.parseMove(b, "e2e4") == DiscordRules.parseMove(b, "e4") && DiscordRules.parseMove(b, "E2-E4") == DiscordRules.parseMove(b, "e4") && DiscordRules.parseMove(b, "Nf3") != 0 && DiscordRules.parseMove(b, "nf3") == DiscordRules.parseMove(b, "Nf3"), "ways to write a move");
        ok(DiscordRules.parseMove(b, "e5") == 0 && DiscordRules.parseMove(b, "") == 0 && DiscordRules.parseMove(b, null) == 0 && DiscordRules.parseMove(b, "O-O") == 0 && DiscordRules.parseMove(b, "Ke2 and more words") == 0, "what is not a move");
        ChessRules castle = new ChessRules("r3k2r/pppq1ppp/2n5/3p4/3P4/2N5/PPPQ1PPP/R3K2R w KQkq - 0 1");
        ok(castle.san(DiscordRules.parseMove(castle, "0-0")).equals("O-O") && castle.san(DiscordRules.parseMove(castle, "o-o-o")).equals("O-O-O") && DiscordRules.parseMove(castle, "e1g1") == DiscordRules.parseMove(castle, "O-O"), "castling, also with zeros");
        ChessRules pro = new ChessRules("8/4P1k1/8/8/8/8/6K1/8 w - - 0 1");
        ok(pro.san(DiscordRules.parseMove(pro, "e8=N")).startsWith("e8=N") && pro.san(DiscordRules.parseMove(pro, "e7e8r")).startsWith("e8=R") && pro.san(DiscordRules.parseMove(pro, "e7e8")).startsWith("e8=Q") && pro.san(DiscordRules.parseMove(pro, "e8Q")).startsWith("e8=Q"), "promotion");
        ChessRules two = new ChessRules("4k3/8/8/8/8/2B5/1P6/4K3 b - - 0 1"); two = new ChessRules("4k3/8/8/8/3p4/2B5/1P6/4K3 w - - 0 1");
        ok(two.san(DiscordRules.parseMove(two, "Bxd4")).startsWith("Bxd4") && two.san(DiscordRules.parseMove(two, "bd4")).startsWith("Bxd4") && two.san(DiscordRules.parseMove(two, "b4")).equals("b4"), "bishop and b-pawn are told apart");
        // A whole game: she must always answer with a legal position until it ends.
        DiscordRules d2 = new DiscordRules(phone, new Random(3)); d2.handle(cmd(GUEST, "chess", "new", "side", "white", "elo", 300)); Random pick = new Random(5); int moves = 0; String lastText = "";
        ChessRules shadow = new ChessRules();
        for (; moves < 60; moves++) {
            JSONObject shown = d2.handle(cmd(GUEST, "chess", "board")); String body = text(shown);
            if (!body.startsWith("Your move")) { lastText = body; break; }
            List<Integer> legal = shadow.legalList(); int m = legal.get(pick.nextInt(legal.size())); String coord = ChessRules.name(ChessRules.from(m)) + ChessRules.name(ChessRules.to(m)) + (ChessRules.promo(m) == 0 ? "" : "" + " nbrq".charAt(ChessRules.promo(m) - 1));
            String yours = shadow.san(m); JSONObject res = d2.handle(cmd(GUEST, "chess", "move", "move", coord)); String t = text(res); ok(t.startsWith("You: **" + yours + "**"), "move " + moves + " accepted: " + coord + " -> " + t.split("\n")[0]);
            shadow.make(m); int gi = t.indexOf("Gen: **"); if (gi >= 0) { String hers = t.substring(gi + 7, t.indexOf("**", gi + 7)); int hm = DiscordRules.parseMove(shadow, hers); ok(hm != 0, "her move is legal: " + hers); shadow.make(hm); }
            ok(t.contains(DiscordRules.draw(shadow, 1)), "the shown board is the real position");
        }
        ok(moves > 3, "a game of " + moves + " moves ran" + (lastText.isEmpty() ? "" : " and ended"));

        // Tic Tac Toe with buttons
        JSONObject t3 = d.handle(cmd(OWNER, "tictactoe", null)); ok(t3.getInt("type") == 4 && t3.getJSONObject("data").getJSONArray("components").length() == 3 && text(t3).contains("against Gen") && text(t3).contains("X to move"), "a 3×3 round against Gen");
        String cid = cell(t3, 3, 4).getString("custom_id"); String game = cid.split(":")[1]; ok(cid.equals("ttt:" + game + ":4") && cell(t3, 3, 4).getString("label").equals("\u2800") && !cell(t3, 3, 4).getBoolean("disabled"), "empty squares can be pressed");
        ok(onlyYou(d.handle(press(GUEST, cid))), "a stranger cannot press in somebody's round against Gen");
        JSONObject p1 = d.handle(press(OWNER, cid)); ok(p1.getInt("type") == 7 && cell(p1, 3, 4).getString("label").equals("X") && cell(p1, 3, 4).getBoolean("disabled"), "X is set and the message is updated");
        int os = 0; for (int i = 0; i < 9; i++) if (cell(p1, 3, i).getString("label").equals("O")) os++; ok(os == 1 && text(p1).contains("X to move"), "Gen answered with one O");
        ok(onlyYou(d.handle(press(OWNER, cid))) , "a taken square");
        ok(onlyYou(d.handle(press(OWNER, "ttt:zzzz:1"))) && onlyYou(d.handle(press(OWNER, "ttt:" + game + ":99"))) && onlyYou(d.handle(press(OWNER, "other"))), "unknown or broken buttons");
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
