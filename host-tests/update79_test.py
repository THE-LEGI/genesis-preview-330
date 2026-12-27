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

# the face: lashes and brows come from the same pose numbers, the mouth line is red and smaller, happy eyes are two arches
ok('static final int EYE = 57;' in face and 'o[50] = x; o[51] = i < 0 ? tl : tr;' in face, 'the eye shares half width, corners and how closed it is')
ok('static void lashes(MotionMath.Spring[] v, int i, float s, float[] o, float[] out)' in face and 'MotionMath.mix(p[k], MotionMath.mix(d[k], h[k], happy), shut)' in face, 'lashes mix open, hanging and happy positions, so a blink never jumps')
ok('static void brow(MotionMath.Spring[] v, int i, float s, float[] o, float[] out)' in face and 'Math.toRadians(v[ANGLE_L + r].at)' in face, 'brows follow the angle of the lids')
ok('0xFFD7263D' in face and '0xFFFF4D63' in face and 'MotionMath.mixColor(mouthColour(look), signal, t)' in face, 'a red mouth line, tinted by warnings like everything else')
ok('static final float SMALL = 0.8f, THIN = 0.85f, BROW = 0.03f;' in face and 'v[Machine.MOUTH].at * s * Machine.SMALL' in face, 'the mouth line is smaller and thinner')
done = re.search(r'\{([^}]*)\}, // DONE', face).group(1).split(',')
ok(len(done) == 21 and float(done[13].strip().rstrip('f')) == 1 and float(done[14].strip().rstrip('f')) > 0.5 and float(done[10].strip().rstrip('f')) == 0, 'happy: the eyes close into two soft arches')
ok('float k = v[SIZE].at, shut = v[SHUT].at;' in face, 'no eye grows when she looks aside')
sizes = [float(m.group(1).rstrip('f')) for m in re.finditer(r'\{([^,{}]+),[^{}]*\}, // [A-Z]+', face)]
ok(len(sizes) == 17 and all(x == 1 for x in sizes[:12]) and max(sizes) <= 1.1 and min(sizes) == 1, 'her eyes keep one size, only surprise opens them a little wider')
unsure = re.search(r'\{([^}]*)\}, // UNSURE', face).group(1).split(',')
ok(unsure[6].strip() == unsure[7].strip() and unsure[8].strip() == unsure[9].strip(), 'unsure: both eyes alike')
for st, sg in (('THINKING', 'HOURGLASS'), ('UNSURE', 'ASK'), ('CURIOUS', 'LOOK'), ('RESTING', 'SLEEP'), ('TIRED', 'ZED'), ('SURPRISED', 'BANG'), ('WARNING', 'ALERT'), ('ERROR', 'DROP'), ('LISTENING', 'SOUND'), ('DONE', 'SPARKS')):
    ok('case %s: return %s;' % (st, sg) in face, 'a sign for ' + st)
ok('private void flipNow() { if (face.state() != THINKING || !alive()) return;' in face and 'removeCallbacks(flip); loop.stop();' in face, 'the hourglass turns only while she thinks and is seen')
ok('static void turn(MotionMath.Spring[] v, float s, float[] p, int from, int to, float ox, float oy)' in face and 'Machine.turn(v, s, leaves, 0, Machine.LEAVES, o[0], o[1]);' in face and 'Machine.turn(v, s, arch, 0, 6, 0f, 0f);' in face and 'Machine.turn(v, s, m, 0, 8, 0f, 0f);' in face, 'eyes, lashes, brows and mouth turn together like a real head')
ok(not any(x in face for x in ('GAZE_X].at * 0.085f', 'GAZE_X].at * 0.055f', 'GAZE_Y].at * 0.075f', 'GAZE_Y].at * 0.045f')), 'nothing slides flat across her face any more; only the pupils move inside the eyes')
ok('o[n] = bx + px * wd / 2f * i;' in face and 'o[n + 8] = bx - px * wd / 2f * i;' in face, 'the left lashes are the mirror of the right ones, never twisted')
ok('static void light(float[] o, float[] out)' in face and 'out[6] = 1f - MotionMath.part(o[53], 0.12f, 0.45f);' in face and 'Machine.turn(v, s, light, 0, 4, o[0], o[1]);' in face, 'light points in her eyes: one light for both eyes, they fade while the eye closes and turn with her head')
ok('PUPIL = 20, COUNT = 21;' in face and 'static void pupil(MotionMath.Spring[] v, float[] o, float[] out)' in face and 'c.clipPath(path);' in face, 'pupils inside the eyes, covered by the lids')
pupils = {m.group(2): float(m.group(1).rstrip('f')) for m in re.finditer(r', ([.0-9]+f?)\}, // ([A-Z]+)', face)}
ok(pupils['CURIOUS'] > pupils['READY'] > pupils['SURPRISED'] and pupils['LISTENING'] > pupils['READY'] > pupils['WARNING'], 'pupils grow with interest and shrink with shock or worry')
rows = {m.group(2): [x.strip() for x in m.group(1).split(',')] for m in re.finditer(r'\{([^{}]*)\}, // ([A-Z]+)', face)}
eyes = {k: tuple(r[6:14] + r[20:21]) for k, r in rows.items() if len(r) == 21}
ok(len(set(eyes.values())) >= 15, 'almost every mood has its own eyes: %d different' % len(set(eyes.values())))
ok('v.wanted = v.shown = sign(state);' in face, 'still pictures show the sign too')
ok(face.count('c.drawPath(path, lash)') == 1 and face.count('c.drawPath(path, brow)') == 1, 'lashes and brows are drawn once per eye')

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
