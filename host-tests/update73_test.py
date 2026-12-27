"""Update 73: Gen as a Discord bot: the owner's own bot token in the Keystore, slash commands only, music control for the owner, chess, tic tac toe."""
import os,re
ROOT=os.path.join(os.path.dirname(__file__),'..')
def src(*p):return open(os.path.join(ROOT,*p),encoding='utf-8').read()
J=('app','src','main','java','org','genesis','preview')
BOT=src(*J,'DiscordBot.java');RULES=src(*J,'DiscordRules.java');SOCK=src(*J,'GenSocket.java');MAIN=src(*J,'MainActivity.java');MAN=src('app','src','main','AndroidManifest.xml');CI=src('.github','workflows','android-build.yml')
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
# The token
ok('KeyStore.getInstance("AndroidKeyStore")' in BOT and 'Cipher.getInstance("AES/GCM/NoPadding")' in BOT and '.setRandomizedEncryptionRequired(true)' in BOT,'the token is sealed with a Keystore key')
ok('if (!DiscordRules.tokenShape(t)) throw new IOException(' in BOT,'only something shaped like a bot token is stored')
ok(not re.search(r'DiagLog\.add\([^;]*token\b(?!\()',BOT.replace('"commands','')) and 'DiagLog.add("discord", "connection: " + e.getClass().getSimpleName())' in BOT,'the token and message texts never reach the log')
ok('setContentText(line)' in BOT and 'Never contains the token' in BOT,'nor the notification')
forget=BOT[BOT.index('static void forget(Context c) {'):];forget=forget[:forget.index('\n    }')]
ok(forget.index('prefs(c).edit().clear().commit()')<forget.index('ks.deleteEntry(KEY)')<forget.index('stop(c);') and forget.count('prefs(c).edit().clear().commit()')==2 and 'games(c).delete()' in forget,'forgetting deletes the token and its key first, then stops the bot; nothing that fails later can keep them (Update 78)')
ok('s.close()' not in BOT.replace('ws.close()','') and BOT.count('s.cut();')==2 and 'NetworkOnMainThread' not in BOT and 'void cut()' in SOCK,'the main thread only cuts the line; closing the encrypted layer there would fail (Update 78)')
SMALL=open(os.path.join(ROOT,*J,'SmallWindows.java'),encoding='utf-8').read()
ok('TYPE_TEXT_VARIATION_PASSWORD' in SMALL and SMALL.count('e.setText("")')==2,'the token field is hidden and emptied')
# Only Discord, only TLS, nothing switched off
ok('private static final String CHANNEL = "genesis_discord", KEY = "genesis_discord_bot", API = "https://discord.com/api/v10";' in BOT,'REST goes to discord.com')
ok('again.matches("[a-z0-9.-]{1,80}\\\\.discord\\\\.gg") ? again : "gateway.discord.gg"' in BOT and 'new GenSocket(session == null ? "gateway.discord.gg" : host, 443, "/?v=10&encoding=json", true)' in BOT,'the gateway is always a discord.gg host over TLS')
ok('p.setEndpointIdentificationAlgorithm("HTTPS")' in SOCK and 'TrustManager' not in SOCK and 'HostnameVerifier' not in SOCK and 'TrustManager' not in BOT and 'HostnameVerifier' not in BOT,'the certificate and host name checks stay on')
ok('c.setInstanceFollowRedirects(false)' in BOT,'no redirects with the token')
ok('if (token != null) c.setRequestProperty("Authorization", "Bot " + token);' in BOT and BOT.count('http("POST", address, null, ')==4,'the token is sent only where Discord needs it')
ok('!id.matches("\\\\d{5,25}") || !reply.matches("[A-Za-z0-9_.-]{20,400}")' in BOT,'what goes into an address is checked first')
# What it may do
ok('static final int INTENTS = 1;' in RULES,'no message reading is asked for')
ok('It only answers slash commands and its own buttons' in RULES and 'never run or passed to a model' in RULES,'the rule is written down')
ok('NativeChat' not in BOT and 'NativeChat' not in RULES and 'bridge' not in BOT.lower() and 'Runtime.getRuntime' not in BOT+RULES and 'ProcessBuilder' not in BOT+RULES,'no model, no memory, no commands on the phone')
ok('.put("allowed_mentions", new JSONObject().put("parse", new JSONArray()))' in RULES,'the bot pings nobody')
ok('if (!owner.equals(user)) return say(t("Only my owner controls the music.' in RULES and 'java.security.MessageDigest.isEqual(' in RULES and 'claimCode = ""; return say(t("That code is not right.' in RULES,'music control only after the owner proved it with a one-try code from the app')
ok('new java.security.SecureRandom().nextInt(1000000)' in BOT,'the code is random')
ok('is_music != 0 AND (title LIKE ? ESCAPE' in BOT and 'new String[]{like, like}' in BOT,'the song search is a bound query, not built from text')
# A visible, owner-switched service
ok('<service android:name=".DiscordBot" android:exported="false"' in MAN and 'foregroundServiceType="specialUse"' in MAN.split('.DiscordBot')[1][:200],'a private service with a notice')
ok('Notification.Builder b = new Notification.Builder(this);OneNotice.join(this,b);' in BOT and 'Lang.t("Stop", "Stopp"), stop)' in BOT,'the notice belongs to Gen\'s bundle and has Stop')
ok('return START_NOT_STICKY;      // after Android ended the app, the bot stays off until Gen is opened again; nothing restarts in secret' in BOT and MAN.count('DiscordBot')==1,'no hidden restart')
import glob
users=sorted(os.path.basename(f) for f in glob.glob(os.path.join(ROOT,*J,'*.java')) if re.search(r'DiscordBot\.(start|resume)\(',open(f,encoding='utf-8').read()))
ok(users==['MainActivity.java','SmallWindows.java'],'only the open app and its window start the bot, no job and no receiver: '+str(users))
ok('if (!hasToken(c)) return false; prefs(c).edit().putBoolean("on", true).apply();' in BOT and 'static void resume(Context c) { if (on(c) && hasToken(c) && live == null) start(c); }' in BOT,'on only by the owner\'s switch')
ok('if (closed > 0 && DiscordRules.fatal(closed)) {' in BOT and 'prefs(this).edit().putBoolean("on", false).apply();' in BOT,'a refused token stops the bot instead of trying for ever')
ok('long wait = DiscordRules.backoff(attempt++, random);' in BOT and 'if (!acked[0]) { ws.close(); return; }' in BOT,'reconnects wait longer each time; a dead line is noticed')
ok('if (!application.matches("\\\\d{5,25}") || version.equals(prefs(this).getString("registered", ""))) return;' in BOT,'commands are registered once per version of Gen')
# Update 78: the phone may sleep when there is no connection, and running games survive a restart
ok('wake.acquire();' not in BOT and BOT.count('wake.acquire(')==1 and 'if (wake != null && !stopped) wake.acquire(millis);' in BOT and 'awake(interval + 60000); acked[0] = false;' in BOT,'the wake lock always ends by itself and is renewed only by a living heartbeat')
ok('rest(); say(Lang.t("No internet right now.' in BOT and 'while (!stopped && watched && network == null) net.wait();' in BOT and 'cm.registerDefaultNetworkCallback(netWatch)' in BOT and 'cm.unregisterNetworkCallback(netWatch)' in BOT,'without internet no attempts and no wake lock; back with the network')
ok('reply(interaction);' in BOT and 'keep();' in BOT and 'takeUp(); final java.util.Random random' in BOT and 'if (!hasToken(this)) return; java.io.File to' in BOT and 'half.renameTo(to)' in BOT,'games are written down after the answer and taken up before the connection')
ok('de = i.optString("locale").startsWith("de");' in RULES and '"description_localizations"' in RULES and BOT.count('return "!')==0,'answers in the language of the person\'s own Discord app')
ok('PendingIntent show = Places.open(this, Places.DISCORD);' in BOT,'a tap on the notice leads to the bot')
# The screen
ok('if(key==SettingsPage.DISCORD)discordMenu();' in MAIN and 'case SettingsPage.DISCORD:return discordLine();' in MAIN and 'DiscordBot.resume(this);' in MAIN,'settings row; the bot comes back when Gen opens and the switch is on')
for word in ('Lang.t("Who controls the music", "Wer die Musik steuert")','Lang.t("Invite the bot to a server","Bot auf einen Server einladen")','Lang.t("Hold to forget the token", "Halten: Token vergessen")','Lang.t("How to set it up","So richtest du es ein")'):ok(word in SMALL,word)
ok('private void discordMenu(){if(unlocked&&hostReady&&!closed)net.discord();}' in MAIN and 'InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS' in SMALL and 'e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO)' in SMALL and SMALL.count('DiscordBot.saveToken(')==1,'one window for the bot; the token is typed unseen and goes only into the sealed store')
# The chess pad: a picture with Gen's own board and pieces, eight directions and a few action keys
ok('private static final String[] DIRS = {"nw", "n", "ne", "w", "e", "sw", "s", "se"};' in RULES and 'key(id, "ok", "✔", 3, false)' in RULES and '"🏳 Resign", "🏳 Aufgeben"), 4, false)' in RULES and 'key(id, "pq", t(de, "♛ Queen", "♛ Dame"), 1, false)' in RULES,'eight directions, pick, next, cancel, resign, and the four pieces for a pawn')
ok('ChessArt.piece(this, set, original ? ChessArt.ORIGINAL : board, v)' in BOT and 'getSharedPreferences(ChessScreen.PREF, MODE_PRIVATE)' in BOT,'the picture uses the board and pieces chosen in Gen')
ok('name=\\"payload_json\\"' in BOT and 'name=\\"files[0]\\"; filename=\\"" + FILE' in BOT and '"attachment://" + file' in RULES,'the picture travels with the answer')
ok('static final int LAYOUT_V2 = 1 << 15;' in RULES and 'if (big && code == 400) {' in BOT and 'DiscordRules.classic(data, FILE)' in BOT and '.remove("classic")' in BOT,'the large layout first; when Discord refuses it, the classic one at once')
ok('final int cell = 104' in BOT and 'ChessTint.DUSK' in BOT and 'CompressFormat.JPEG, 92' in BOT,'a large, sharp picture that still uploads fast')
ok('data.remove("_board")' in BOT and 'data.remove("_text")' in BOT and '// no picture possible: the board as text' in BOT,'inner fields never reach Discord; text board as fallback')
ok('parseMove' not in RULES and 'sub("move"' not in RULES,'no typed moves any more')
ok('Base64.getEncoder' not in SOCK+BOT and 'import java.util.Base64' not in SOCK+BOT,'works on Android 7 too')
ok('org.genesis.preview.GenSocketTest' in CI and 'org.genesis.preview.DiscordRulesTest' in CI and 'scripts/host-tests.sh' in CI,'all three tests run on GitHub')
# Self-study: up to 27 searches of her own a day
RES=src('app','src','main','python','native_research.py');BR=src('app','src','main','python','native_bridge.py')
ok('STUDY_MAX=60' in RES and 'return n if 1<=n<=STUDY_MAX else STUDY_PER_DAY' in RES and 'not 1<=per<=research.STUDY_MAX' in BR,'the daily limit goes up to 60 (Update 76; Update 73: 27), still set only by the owner')
SIDE=src(*J,'GenSide.java')
# Self-study in the background: only with the visible notice, only by the owner's switch, never while locked or after the task was swiped away
ok('private boolean standbyAllowed(){return stayOpen()&&selfStudy&&!closed&&taskList==null&&!SelfWork.on(this);}' in MAIN,'only with the switch on and password protection off (a locked Gen does nothing)')
ok('if(standbyAllowed()&&!isFinishing()){boolean idle=!backgroundJob;workInBackground();if(backgroundJob){studyStandby=true;' in MAIN,'the notice goes up when Gen leaves the screen; no notice, no standby')
ok('(resumed?active:studyStandby&&backgroundJob)' in MAIN and 'if(!studyStandby)GenSide.stop();' in MAIN,'no study in the background without the notice')
ok(MAIN.count('WorkService.begin(this,()->{studyStandby=false;')==2,'Stop in the notice ends the standby too')
ok('if(studyStandby){studyStandby=false;backgroundJob=false;WorkService.end(getApplicationContext());}' in MAIN and 'closed=true;side.close();' in MAIN and 'void close() { closed = true; forget(); }' in SIDE and 'void forget() { stop();' in SIDE,'swiping Gen away stops her')
ok('private void endBackgroundIfIdle(){studyStandby=false;' in MAIN,'coming back ends the standby')
ok('@Override public boolean quiet(){return quietNow();}' in MAIN and MAIN.count('side.soon(GenSide.SETTLE)')>=4,'the same quiet-check and the same timer as on screen')
ok("research.study_limit(_core)" in BR,'the daily limit still counts')
q=MAIN[MAIN.index('private boolean quietNow(){'):];q=q[:q.index('\n')]
ok('question.getText()' not in q and '!typingNow()' in q and 'waiting.isEmpty()' in q,'an unsent text does not hold her back; only typing right now does')
ok('private void sendChat(boolean voiceAutomatic){if(!unlocked)return;' in MAIN and 'if(busy){if(!voiceAutomatic)queueMessage();return;}' in MAIN and 'root.post(this::nextWaiting);' in MAIN and 'busy=true;GenSide.stop();' in MAIN and 'jobRunning=true;SelfWork.handOver(20000);' in MAIN,'a message sent during her own work is answered at once; her step ends first and comes again later (Update 78)')
print('PASS update73',n,'checks')
