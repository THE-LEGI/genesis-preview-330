"""Update 52: every small window of Gen has one look, with real buttons and list rows that read as tappable."""
import os,glob
ROOT=os.path.join(os.path.dirname(__file__),'..');DIR=os.path.join(ROOT,'app','src','main','java','org','genesis','preview')
def src(name):return open(os.path.join(DIR,name),encoding='utf-8').read()
STYLE=src('DialogStyle.java');JAVA=src('MainActivity.java');VIEW=src('Viewer.java'); FETCH=src('FetchWindow.java')
n=0
def ok(cond,name):
    global n
    assert cond,name
    n+=1
ok('private final class PrivateDialogBuilder extends DialogStyle.Builder {' in JAVA and 'final AlertDialog dialog=super.create();dialogs.add(dialog);' in JAVA and '@Override public AlertDialog create() { return watch(super.create(), this); }' in STYLE,'every window of the app goes through the shared look')
ok('DialogStyle.builder(a)' in VIEW and 'DialogStyle.builder(a)' in FETCH and VIEW.count('new FetchWindow(a, ')>=4 and 'new AlertDialog.Builder(' not in VIEW+FETCH,'the browser windows too')
plain=[f for f in glob.glob(os.path.join(DIR,'*.java')) if 'new AlertDialog.Builder(' in open(f,encoding='utf-8').read() and not f.endswith('DialogStyle.java')]
ok(not plain,'no window is built without the shared look: '+str(plain))
ok('addOnAttachStateChangeListener' in STYLE and 'try { apply(dialog); } catch (RuntimeException ignored) {}' in STYLE,'the look is applied when the window appears and can never break a window')
ok('button(dialog.getButton(AlertDialog.BUTTON_POSITIVE), true, d);' in STYLE and 'b.setAllCaps(false)' in STYLE and 'b.setMinHeight(Math.round(48 * d))' in STYLE,'buttons look like buttons: main one filled, 48dp high')
ok('-android.R.attr.state_enabled' in STYLE,'a button that cannot be pressed looks switched off')
ok('list.setAdapter(new Rows(base, d));' in STYLE and 'child.setMinimumHeight(Math.round(56 * d))' in STYLE,'list choices are drawn as separate rows, measured with their real height')
ok('if (checked >= 0) list.setItemChecked(checked, true);' in STYLE,'a chosen entry stays chosen')
ok('setOnClickListener' not in STYLE and STYLE.count('setText(')==1 and 'm.setText(RichText.of(shown.toString(), d))' in STYLE,'the same words, marks shown as formatting')
# Update 78: what cannot be taken back is held, not tapped; the window's own action runs, nothing else
ok('if (made.yesDoes != null) made.yesDoes.onClick(dialog, AlertDialog.BUTTON_POSITIVE);' in STYLE and 'final String[] words = made.tap ? null : lasting(made.yes);' in STYLE,'a final button asks for a hold and then does exactly what the button did')
ok('&& !asksPassphrase(made.body)' in STYLE and '!made.unsure' in STYLE,'the button does not claim a deletion that still has to be checked')
# body check
BODY=src('Body.java');JOB=src('BodyJob.java');MAN=open(os.path.join(ROOT,'app','src','main','AndroidManifest.xml'),encoding='utf-8').read()
ok('case SettingsPage.BODY:bodyCheck();return;' in JAVA and 'BODY_ASK.matcher(text).matches()' in JAVA,'the body check is in Settings and answers to "check my phone"')
ok('static boolean usageAllowed(' in BODY and 'boolean allowed = usageAllowed(c); List<String> appLines = allowed ? apps(c, now, findings)' in BODY and src('SetupWindows.java').count('ACTION_USAGE_ACCESS_SETTINGS')==1,'app figures are only read after the owner switched on usage access himself')
ok('android.permission.PACKAGE_USAGE_STATS' in MAN and '.BodyJob' in MAN,'the manifest declares the usage access request and the hourly watch')
for word in ('INTERNET','HttpURLConnection','URL(','Socket'):
    ok(word not in BODY and word not in JOB and word not in src('BodyRules.java'),'the body check sends nothing: '+word)
ok('Android does not show me how much battery or working memory a single other app uses.' in BODY,'she says what Android does not let her see')
ok('if (!Body.watching(c) && !SelfWork.on(c)) { js.cancel(ID); return; }' in JOB and 'if (Body.watching(c)) {' in JOB and 'setPeriodic(60 * 60000L)' in JOB and 'BodyRules.worth(serious, ' in JOB and '>= 12 * HOUR) return serious;' in src('BodyRules.java'),'the hourly watch can be switched off and does not nag')
ok('on -> { Body.watch(app, on); BodyJob.ensure(app); }' in src('SetupWindows.java'),'the switch is in the body check window')
# memory card by default
ok('private void autoCard(){' in JAVA and 'if(!StorageHome.wanted(this)&&!first)return;' in JAVA and 'moveStorage(true);' in JAVA,'with a card in the phone the big files go there by themselves; a later choice for the phone stands')
ok('card.getUsableSpace()<left+(512L<<20)' in JAVA,'she does not start moving when the card is too full')
ok('The battery list is my own estimate: I compare what was on the screen while the battery dropped.' in BODY and 'ACTION_POWER_USAGE_SUMMARY' in src('SetupWindows.java'),'the battery list per app is marked as her estimate; Android\'s own page is one tap away')
for word in ('BATTERY_STATS','android.permission.DUMP','dumpsys','getDeclaredMethod','Runtime.getRuntime'):
    ok(word not in BODY and word not in MAN and word not in JOB,'no way around Android\'s protection: '+word)
ok('private static void keepButtonsVisible(AlertDialog dialog)' in STYLE and 'panel.setMinimumHeight(asked[0])' in STYLE and 'keepButtonsVisible(dialog);' in STYLE,'buttons never hide behind scrolling; the text scrolls instead')
# Update 54: she answers from her measurements; weekly report
ok('if(!made&&BodyRules.asksAboutBody(text)){' in JAVA and 'Do not state a number that is not listed here' in JAVA and 'Body.forAnswer(getApplicationContext())' in JAVA,'asked about the phone she answers from her own measurements and may not invent numbers')
ok('static String weekDue(Context c)' in BODY and '7 * BodyRules.DAY' in BODY and 'if (week != null) weekly(c, week);' in JOB,'the weekly report comes once in seven days')
print('update52_test: '+str(n)+' checks passed')
