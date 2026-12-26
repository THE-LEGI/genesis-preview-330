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
    /** The same interaction from a person whose Discord app speaks this language. */
    static JSONObject in(String language, JSONObject i) throws Exception { return i.put("locale", language); }
    static void german(Object o, String at) throws Exception {
        if (o instanceof JSONArray) { JSONArray a = (JSONArray) o; for (int i = 0; i < a.length(); i++) german(a.get(i), at + "." + i); return; }
        if (!(o instanceof JSONObject)) return; JSONObject x = (JSONObject) o;
        if (x.has("description")) { JSONObject l = x.getJSONObject("description_localizations"); ok(l.length() == 1 && l.getString("de").length() >= 3 && l.getString("de").length() <= 100 && !l.getString("de").equals(x.getString("description")), "a German description at " + at); }
        if (x.has("name_localizations")) ok(x.getJSONObject("name_localizations").getString("de").length() <= 100, "a German choice at " + at);
        for (String k : x.keySet()) if (!k.endsWith("_localizations")) german(x.get(k), at + "." + k);
    }
    /** Words that only stand in English texts of the bot. */
    static void noEnglish(JSONObject r, String at) {
        String all = r.toString().replaceAll("\\\\u201e.*?\\\\u201c", " ").replaceAll("\\\\u[0-9a-fA-F]{4}", " ");      // the person's own words stand in quotes
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(the|this|your|you|is|to|against|White|Black|move|piece|resign|wins|frame|picked|press|nothing|song|music now playing|queue is|playing|paused|cancel|queen|draw)\\b", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(all.replaceAll("\"custom_id\":\"[^\"]*\"", "").replaceAll("\"(from|to|selected|cursor|view|fen|targets)\":", "").replaceAll("`[^`]*`", ""));
        if (m.find()) throw new AssertionError("English word \"" + m.group() + "\" in a German answer at " + at + ": " + all.substring(0, Math.min(400, all.length()))); n++;
    }
    static void languages(DiscordRules.Phone phone, String OWNER, String GUEST, String THIRD) throws Exception {
        // Update 78: both languages. Discord says which language the person's own app has.
        german(DiscordRules.commands(), "commands"); int choices = 0; for (String w : new String[]{"Weiß", "Schwarz", "Zufall", "Leicht", "Mittel", "Schwer", "Jemand von hier"}) if (DiscordRules.commands().toString().contains(w)) choices++; ok(choices == 7, "the choices are translated too");
        DiscordRules g1 = new DiscordRules(phone, new Random(11)); playing = "";
        String[][] asked = {{"gen", "help"}, {"music", "now"}, {"music", "queue"}, {"music", "pause"}, {"gen", "claim"}, {"music", "explode"}, {"nothing", null}};
        for (String[] q : asked) noEnglish(g1.handle(in("de", cmd(GUEST, q[0], q[1], "code", "1"))), q[0] + " " + q[1]);
        g1.owner = OWNER; for (String q : new String[]{"pause", "play", "explode"}) { noEnglish(g1.handle(in("de", cmd(OWNER, "music", q, "song", "nothing"))), "owner " + q); noEnglish(g1.handle(in("de", cmd(GUEST, "music", q, "song", "nothing"))), "guest " + q); }
        for (String reason : new String[]{DiscordRules.NOT_ALLOWED, DiscordRules.NOT_READABLE, DiscordRules.NOT_STARTED}) {
            DiscordRules g2 = new DiscordRules(new DiscordRules.Phone() { public String now() { return "Lied · Band" + DiscordRules.PAUSED; } public List<String> upNext(int limit) { return new ArrayList<>(); } public String play(String q) { return reason; } public boolean control(String a1) { return true; } }, new Random(1)); g2.owner = OWNER;
            JSONObject e = g2.handle(in("en-US", cmd(OWNER, "music", "play", "song", "abc"))), g = g2.handle(in("de", cmd(OWNER, "music", "play", "song", "abc"))); noEnglish(g, reason); ok(!text(e).startsWith("!") && text(e).length() > 25 && !text(e).contains(reason.substring(1) + "\"") && onlyYou(g), "the reason in words: " + text(e));
            ok(text(g2.handle(in("de", cmd(GUEST, "music", "now")))).equals("🎵 Jetzt läuft: Lied · Band (pausiert)") && text(g2.handle(in("fr", cmd(GUEST, "music", "now")))).equals("🎵 Now playing: Lied · Band (paused)"), "the resting music in both languages");
            for (String c1 : new String[]{"pause", "resume", "next", "previous", "queue"}) noEnglish(g2.handle(in("de", cmd(OWNER, "music", c1))), c1);
        }
        JSONObject dg = g1.handle(in("de", cmd(GUEST, "chess", null, "side", "white", "elo", 400))); String did1 = pad(dg, 0, 0).getString("custom_id").split(":")[1]; noEnglish(dg, "chess start"); ok(text(dg).contains("(Weiß) gegen Gen (Schwarz) · Elo 400\nWeiß ist am Zug · Rahmen auf e2") && pad(dg, 2, 3).getString("label").equals("🏳 Aufgeben"), "a German board: " + text(dg));
        JSONObject dm = g1.handle(in("en-GB", press(GUEST, "ch:" + did1 + ":n"))); ok(text(dm).contains("Weiß ist am Zug · Rahmen auf e3"), "a game keeps the language it began in"); for (String act : new String[]{"ok", "next", "ok", "next", "cancel", "fly", "resign", "n", "ry"}) noEnglish(g1.handle(in("de", press(GUEST, "ch:" + did1 + ":" + act))), "chess " + act);
        noEnglish(g1.handle(in("de", press(THIRD, "ch:" + did1 + ":resign"))), "resigned"); noEnglish(g1.handle(in("de", press(GUEST, "ch:none:n"))), "too old");
        for (String fen : new String[]{"6k1/5ppp/8/8/8/8/8/R3K3 w - - 0 1", "7k/5Q2/8/8/8/8/8/K7 b - - 0 1", "7k/8/8/8/8/8/8/K7 w - - 0 1", "3n2k1/4P3/8/8/8/8/6K1/8 w - - 0 1", "4k3/8/8/8/8/8/4r3/4K3 w - - 0 1", "7k/8/8/8/8/8/8/K5R1 w - - 100 90"}) {
            JSONObject two = g1.handle(in("de", cmd(OWNER, "chess", null, "opponent", "friend"))); String tid = pad(two, 0, 0).getString("custom_id").split(":")[1]; DiscordRules.Chess set = g1.game(tid); set.black = GUEST; set.board = new ChessRules(fen); noEnglish(g1.handle(in("de", press(set.board.side == 1 ? OWNER : GUEST, "ch:" + tid + ":cancel"))), fen);
            if (fen.startsWith("3n2k1")) { JSONObject pr = go(g1, OWNER, tid, g1.handle(press(OWNER, "ch:" + tid + ":cancel")), "e7", "d8"); noEnglish(pr, "promotion"); ok(text(pr).contains("wähle die neue Figur für d8"), "promotion in German"); noEnglish(g1.handle(in("de", press(OWNER, "ch:" + tid + ":n"))), "piece first"); }
            if (fen.startsWith("6k1")) { JSONObject mate = go(g1, OWNER, tid, g1.handle(press(OWNER, "ch:" + tid + ":cancel")), "a1", "a8"); noEnglish(mate, "mate"); ok(text(mate).contains("Schachmatt. Weiß gewinnt!"), "mate in German"); }
            noEnglish(g1.handle(in("de", press(THIRD, "ch:" + tid + ":n"))), "a stranger");
        }
        JSONObject dt = g1.handle(in("de", cmd(GUEST, "tictactoe", null, "opponent", "friend", "size", 4))); String dtid = cell(dt, 4, 0).getString("custom_id").split(":")[1]; noEnglish(dt, "ttt"); ok(text(dt).contains("(vier in einer Reihe) · <@" + GUEST + "> (X) gegen die Person, die zuerst drückt (O)\nX ist dran."), "a German round: " + text(dt));
        for (String who1 : new String[]{THIRD, GUEST, GUEST, THIRD, OWNER}) noEnglish(g1.handle(in("de", press(who1, "ttt:" + dtid + ":" + (who1.equals(THIRD) ? 1 : 0)))), "ttt press"); noEnglish(g1.handle(in("de", press(GUEST, "ttt:old:0"))), "old round"); noEnglish(g1.handle(in("de", press(GUEST, "ttt:x"))), "strange");
    }
    static void restart(DiscordRules.Phone phone, String OWNER, String GUEST, String THIRD) throws Exception {
        // Update 78: running games survive a restart
        DiscordRules s1 = new DiscordRules(phone, new Random(21)); JSONObject c1 = s1.handle(in("de", cmd(GUEST, "chess", null, "side", "black", "elo", 700))); String cid1 = pad(c1, 0, 0).getString("custom_id").split(":")[1]; Random hand = new Random(9);
        for (int k = 0; k < 6; k++) { ChessRules sh = new ChessRules(board(c1).getString("fen")); List<Integer> l = sh.legalList(); int m = l.get(hand.nextInt(l.size())); c1 = go(s1, GUEST, cid1, c1, ChessRules.name(ChessRules.from(m)), ChessRules.name(ChessRules.to(m))); }
        JSONObject c2 = s1.handle(cmd(OWNER, "chess", null, "opponent", "friend")); String cid2 = pad(c2, 0, 0).getString("custom_id").split(":")[1]; c2 = go(s1, OWNER, cid2, c2, "e2", "e4"); c2 = walk(s1, GUEST, cid2, s1.handle(press(GUEST, "ch:" + cid2 + ":n")), ChessRules.square("g8")); c2 = s1.handle(press(GUEST, "ch:" + cid2 + ":ok"));      // a knight is picked, not moved yet
        JSONObject c3 = s1.handle(cmd(THIRD, "chess", null)); String cid3 = pad(c3, 0, 0).getString("custom_id").split(":")[1]; s1.handle(press(THIRD, "ch:" + cid3 + ":resign")); s1.handle(press(THIRD, "ch:" + cid3 + ":ry"));      // over
        JSONObject c4 = s1.handle(cmd(THIRD, "chess", null)); String cid4 = pad(c4, 0, 0).getString("custom_id").split(":")[1]; c4 = s1.handle(press(THIRD, "ch:" + cid4 + ":resign"));      // the question is still open
        JSONObject t1 = s1.handle(cmd(GUEST, "tictactoe", null, "size", 5, "level", "hard")); String tid1 = cell(t1, 5, 0).getString("custom_id").split(":")[1]; t1 = s1.handle(press(GUEST, "ttt:" + tid1 + ":12"));
        JSONObject t2 = s1.handle(cmd(GUEST, "tictactoe", null, "opponent", "friend")); String tid2 = cell(t2, 3, 0).getString("custom_id").split(":")[1]; t2 = s1.handle(press(GUEST, "ttt:" + tid2 + ":4"));
        ok(s1.running() == 5, "five games are running"); String kept = s1.save().toString(); ok(kept.length() < 4000 && !kept.contains(cid3 + "\"") && !kept.toLowerCase().contains("name"), "what is kept is small and holds no names (" + kept.length() + " characters)");
        DiscordRules s2 = new DiscordRules(phone, new Random(22)); ok(s2.restore(new JSONObject(kept)) == 5 && s2.running() == 5, "all five go on after a restart");
        ok(s2.save().toString().equals(kept), "nothing is lost on the way");
        JSONObject again = s2.handle(press(GUEST, "ch:" + cid2 + ":next")), same = s1.handle(press(GUEST, "ch:" + cid2 + ":next")); ok(again.toString().equals(same.toString()) && board(again).getInt("selected") == ChessRules.square("g8"), "a picked piece is still picked");
        again = s2.handle(in("en", press(GUEST, "ch:" + cid1 + ":next"))); same = s1.handle(in("en", press(GUEST, "ch:" + cid1 + ":next"))); ok(again.toString().equals(same.toString()) && text(again).contains("(Weiß) gegen <@" + GUEST + "> (Schwarz) · Elo 700"), "the same board, the same words");
        ok(text(s2.handle(press(GUEST, "ch:" + cid4 + ":ry"))).contains("not for you"), "the open question still belongs to the asker"); ok(text(s2.handle(press(THIRD, "ch:" + cid4 + ":ry"))).contains("resigned"), "and can be answered");
        ok(text(s2.handle(press(THIRD, "ch:" + cid3 + ":n"))).contains("over or too old"), "a finished game is not taken up");
        again = s2.handle(press(GUEST, "ttt:" + tid1 + ":0")); ok(again.getInt("type") == 7 && text(again).contains("5×5"), "Tic Tac Toe goes on"); again = s2.handle(press(THIRD, "ttt:" + tid2 + ":0")); ok(cell(again, 3, 0).getString("label").equals("O") && cell(again, 3, 4).getString("label").equals("X"), "the free seat is still free, the crosses stand");
        String fresh = pad(s2.handle(cmd(OWNER, "chess", null)), 0, 0).getString("custom_id").split(":")[1]; ok(!fresh.equals(cid1) && !fresh.equals(cid2) && !fresh.equals(cid3) && !fresh.equals(cid4), "new games get new numbers");
        // The same position three times is still a draw when the restart lies in between
        DiscordRules r1 = new DiscordRules(phone, new Random(3)); JSONObject rp = r1.handle(cmd(OWNER, "chess", null, "opponent", "friend")); String rid = pad(rp, 0, 0).getString("custom_id").split(":")[1]; r1.game(rid).black = GUEST; String[][] dance = {{"g1", "f3"}, {"g8", "f6"}, {"f3", "g1"}, {"f6", "g8"}};
        for (int k = 0; k < 4; k++) rp = go(r1, k % 2 == 0 ? OWNER : GUEST, rid, rp, dance[k][0], dance[k][1]);
        DiscordRules r2 = new DiscordRules(phone, new Random(4)); ok(r2.restore(new JSONObject(r1.save().toString())) == 1, "one game"); rp = r2.handle(press(OWNER, "ch:" + rid + ":cancel"));
        for (int k = 0; k < 4; k++) rp = go(r2, k % 2 == 0 ? OWNER : GUEST, rid, rp, dance[k][0], dance[k][1]); ok(text(rp).contains("the same position came three times"), "repetition is counted across the restart: " + text(rp));
        // Damaged or invented files never reach a game
        DiscordRules bad1 = new DiscordRules(phone, new Random(1)); ok(bad1.restore(null) == 0 && bad1.restore(new JSONObject()) == 0 && bad1.restore(new JSONObject("{\"v\":1,\"chess\":[1,{},{\"id\":\"a:b\"}],\"tic\":\"x\"}")) == 0, "nonsense is left out");
        JSONObject one = new JSONObject(kept); JSONArray list = one.getJSONArray("chess"); list.getJSONObject(0).put("fen", "not a position"); list.getJSONObject(1).put("w", "<@&1>"); one.getJSONArray("tic").getJSONObject(0).put("cells", "xxxxxxxxxxxxxxxxxxxxxxxxx"); one.getJSONArray("tic").getJSONObject(1).put("cells", "xox").put("x", 5);
        DiscordRules part = new DiscordRules(phone, new Random(1)); ok(part.restore(one) == 1, "only the readable game goes on");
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
        languages(phone, OWNER, GUEST, THIRD); restart(phone, OWNER, GUEST, THIRD);
        System.out.println("PASS DiscordRules " + n + " checks");
    }
}
