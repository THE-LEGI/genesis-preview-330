"""Update 79: her feminine face (the owner's design 12 with happy arches), and true answers about her own app.
She may never claim that she changed her face, look or app, and she may show no link that nobody gave her."""
import pathlib
import re
import sys

R = pathlib.Path(__file__).resolve().parents[1]; sys.dont_write_bytecode = True; sys.path.insert(0, str(R / 'app/src/main/python'))
import native_identity as I, native_ownapp as O                  # noqa: E402,E401

n = 0


def ok(good, what):
    global n
    n += 1
    assert good, what


face = (R / 'app/src/main/java/org/genesis/preview/FaceView.java').read_text(encoding='utf-8')
bridge = (R / 'app/src/main/python/native_bridge.py').read_text(encoding='utf-8')

main = (R / 'app/src/main/java/org/genesis/preview/MainActivity.java').read_text(encoding='utf-8')
build = (R / '.github/workflows/android-build.yml').read_text(encoding='utf-8')

# the face as numbers: one row of 22 numbers per mood. That nothing of it breaks in any picture is measured by FaceMachineTest.java, here is what the owner asked for.
NAMES = ('SIZE OPEN GAZE_X GAZE_Y TILT RISE UP_L UP_R ANGLE_L ANGLE_R LOW_L LOW_R ARCH SHUT CURL MOUTH SMILE SPEAK SHIFT SKEW SHAPE BROW').split()
ok(', '.join('%s = %d' % (x, k) for k, x in enumerate(NAMES)) + ', COUNT = %d;' % len(NAMES) in face, 'the order of the numbers')
poses, moves = face[face.index('float[][] POSE = {'):face.index('float[][][] MOVES = {')], face[face.index('float[][][] MOVES = {'):face.index('float[][] REST = {')]
rows = {m.group(2): dict(zip(NAMES, (float(x.strip().rstrip('f')) for x in m.group(1).split(',')))) for m in re.finditer(r'\{([^{}]*)\}, // ([A-Z]+)', poses)}
MOODS = 'READY LISTENING THINKING READING FOCUSED CURIOUS SURE DONE PROUD UNSURE TIRED RESTING SURPRISED UPDATING SPEAKING WARNING ERROR'.split()
ok(list(rows) == MOODS and all(len(r) == 22 for r in rows.values()), 'all 17 moods, 22 numbers each')
ok('0xFFD7263D' in face and '0xFFFF4D63' in face and 'MotionMath.mixColor(mouthColour(look), signal, t)' in face, 'a red mouth, tinted by warnings like everything else')
ok(rows['DONE']['SHUT'] == 1 and rows['DONE']['CURL'] > .5 and rows['DONE']['LOW_L'] == 0, 'happy: the eyes close into two soft arches')
ok('float k = v[SIZE].at, shut = v[SHUT].at;' in face, 'no eye grows when she looks aside')
ok(all(r['SIZE'] == 1 for k, r in rows.items() if k not in ('CURIOUS', 'SURPRISED')) and 1 < rows['CURIOUS']['SIZE'] < rows['SURPRISED']['SIZE'] <= 1.1, 'her eyes keep one size, only wonder and surprise open them a little wider')
ok(all(r[a + '_L'] == r[a + '_R'] for r in rows.values() for a in ('UP', 'ANGLE', 'LOW')), 'both eyes are alike in every mood')
ok('pupil' not in face and 'shine.setColor(0xFFFFFFFF)' in face and face.count('shine.setAlpha(') == 2, 'white light points in her eyes and no black dots')
shape = {k: r['SHAPE'] for k, r in rows.items()}
ok(shape['CURIOUS'] == shape['SURPRISED'] == 1 and min(shape, key=shape.get) == 'FOCUSED' and shape['FOCUSED'] < shape['READY'] < shape['LISTENING'], 'an oval when she is curious or surprised, a soft square when she focuses')
eyes, mouths = ({k: tuple(r[x] for x in part.split()) for k, r in rows.items()} for part in ('UP_L ANGLE_L LOW_L ARCH SHUT CURL SHAPE SIZE', 'MOUTH SMILE SPEAK SHIFT SKEW'))
ok(len(set(eyes.values())) == 17, 'every mood has its own eyes: %d' % len(set(eyes.values())))
ok(len(set(mouths.values())) == 17, 'every mood has its own mouth: %d' % len(set(mouths.values())))
ok(rows['DONE']['SMILE'] == 1 and rows['DONE']['SPEAK'] > .3 and rows['SURPRISED']['SMILE'] == 0 and rows['SURPRISED']['SPEAK'] > .5, 'a laugh when she is happy, a round o when she is surprised')
ok(rows['UNSURE']['SKEW'] > .5 and rows['SURE']['SKEW'] < -.3 and max(rows[k]['SMILE'] for k in ('TIRED', 'WARNING', 'ERROR')) < 0, 'a wave when she is unsure, one corner up when she is sure, no smile with bad news')
for st, sg in (('THINKING', 'HOURGLASS'), ('READING', 'PAGE'), ('UNSURE', 'ASK'), ('CURIOUS', 'LOOK'), ('SURE', 'TICK'), ('PROUD', 'STAR'), ('RESTING', 'SLEEP'), ('TIRED', 'ZED'), ('SURPRISED', 'BANG'), ('WARNING', 'ALERT'), ('ERROR', 'DROP'), ('LISTENING', 'SOUND'), ('DONE', 'SPARKS')):
    ok('case %s: return %s;' % (st, sg) in face, 'a sign for ' + st)
ok('v.wanted = v.shown = sign(state);' in face, 'still pictures show the sign too')
ok(all('Machine.turn(v, s, ' + x in face for x in ('o, 2, 38, o[0], o[1]);', 'lashes, 0, Machine.LASHES, o[0], o[1]);', 'arch, 0, 6, 0f, 0f);', 'light, 0, 4, o[0], o[1]);', 'm, 0, 14, 0f, 0f);')), 'eyes, light points, lashes, brows and mouth turn together like a real head')
ok(not any(x in face for x in ('GAZE_X].at * 0.085f', 'GAZE_X].at * 0.055f', 'GAZE_Y].at * 0.075f', 'GAZE_Y].at * 0.045f')), 'nothing slides flat across her face any more')

# she moves: every mood has a movement that belongs to the change into it and at least one that comes while it lasts
kinds = re.findall(r'^            \{(\{.*?\})\}?, // ([A-Z]+): (.+)$', moves, re.M)
ok([x[1] for x in kinds] == MOODS and moves.count('\n                {0, ') >= 17, 'every mood has its own movements')
ok('float wait = face.act(random);' in face and 'stir(face.entry());' in face and 'removeCallbacks(act); acting = false; loop.stop();' in face, 'they come by single timers, and none runs while she is hidden')
ok('acting = alive() && (!late || face.busy()); if (!acting) return;' in face and 'if (!face.mood(energy, curiosity, confidence)) return;' in face, 'a minute after the last event she keeps still, and an unchanged inner state draws nothing')
ok('next != SURPRISED && goal[SHUT] < 0.5f' in face, 'surprise comes at once, every other large change hides behind a blink')
ok('org.genesis.preview.FaceMachineTest' in build and 'FaceMachineTest.java' in build, 'the online build measures her face')

# and the app really shows the moods: she reads when the line under her name says so, and work that passed its check makes her proud
ok('if(busy)return FaceView.reads(status.getText().toString())?FaceView.READING:FaceView.THINKING;' in main and 'side!=null&&FaceView.reads(side.state())?FaceView.READING:FaceView.FOCUSED;' in main, 'she reads in the chat and in her own work')
ok('case "content": return PROUD;' in face and 'gen.show(FaceView.DONE)' in main, 'proud of her own work, happy when something for the owner is ready')
used = set(re.findall(r'FaceView\.([A-Z]+)', main)) | set(re.findall(r'case "[a-z]+": (?:case "[a-z]+": )?return ([A-Z]+);', face)) | {'LISTENING' if 'hold(LISTENING' in face else ''}
ok(set(MOODS) <= used, 'no mood exists only in a picture: %s' % sorted(set(MOODS) - used))
ok('return !unlocked?FaceView.RESTING:shownFeeling.equals("tired")?FaceView.TIRED:FaceView.READY;' in main and 'if (base == READY || base == TIRED) hold(LISTENING, 1500);' in face, 'tired as long as the battery is low, and she still listens then')

# requests to change herself are recognised, work for the owner is not
for t in ("Can you make your face look more feminine?", "I want your face to look more feminine. Can you show me designs?", "Please change your look", "update yourself",
          "Mach dein Gesicht weiblicher", "Kannst du dein Aussehen ändern?", "Show me your new face", "zeig mir dein neues Gesicht", "Kannst du dich selbst aktualisieren?"):
    ok(O.asked(t), 'about herself: ' + t)
for t in ("Can you change your code so it uses a list?", "Make your answer shorter", "change your style to formal", "Change the face of the clock in my app",
          "What is your face made of?", "Kannst du deinen Text ändern?", "Kannst du deine Antwort anpassen?", "Improve your answer please", "How do I update my phone?"):
    ok(not O.asked(t), 'not about herself: ' + t)
h = O.hint('79.0.0', 'Can you make your face look more feminine?')
ok('cannot change them myself' in h and 'Native Update Center' in h and 'write no link' in h, 'the hint carries the facts')
ok(O.hint('79.0.0', 'Make your answer shorter') == '', 'no hint for other messages')

# replies: a claimed self-change is replaced, made-up links go, real work stays
for t in ("I have redesigned my face to look more feminine.", "I've updated my look! Here is the new design: https://i.imgur.com/abc.png", "Ich habe mein Gesicht jetzt weiblicher gemacht.",
          "My new face has softer eyes.", "I just updated myself.", "Ich habe mein Aussehen angepasst."):
    r = O.checked('79.0.0', 'x', t)
    ok(r.startswith('My face, my look and my code are part of the app GENESIS 79.0.0'), 'claim replaced: ' + t)
for t in ("I changed my code above so it uses a list.", "I have updated my answer.", "I changed my mind.", "Ich habe meinen Code angepasst.", "See https://www.python.org for more."):
    ok(O.checked('79.0.0', 'x', t) == '', 'fine: ' + t)
ok(O.checked('79.0.0', 'what is a cat', 'Cats are great. Here is a picture: https://i.imgur.com/xyz.png They purr.') == 'Cats are great. They purr.\n\n(I removed a link: I did not really have it.)', 'a made-up picture link goes, the rest stays')
ok(O.checked('79.0.0', 'look at https://i.imgur.com/xyz.png', 'That picture at https://i.imgur.com/xyz.png shows a cat.') == '', 'a link the owner gave stays')
ok(O.checked('79.0.0', 'Show me your new face', 'Sure! https://i.imgur.com/q.png').startswith('My face'), 'a "shown" new look is the true answer')
ok(O.checked('79.0.0', 'x', 'Ich habe mein Gesicht geändert.', german=True).startswith('Mein Gesicht, mein Aussehen und mein Code'), 'German')

# wiring
ok("own+=_ownapp().hint(_core.VERSION,query,_de(query))" in bridge and "fixed=_ownapp().checked(_core.VERSION,q,a,de," in bridge, 'the chat uses both')
ok('never claim you changed or updated yourself' in I.MODEL_IDENTITY and len(I.MODEL_IDENTITY.encode()) < 2800, 'every model knows it, and the identity stays short')
print('update79: %d checks passed' % n)
