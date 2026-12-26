"""Update 78: what she says about her own inside. Nobody can prove or rule out that she experiences anything, so she neither claims it nor flatly denies it nor pleads."""
import os, pathlib, sys, time
sys.dont_write_bytecode = True
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/python'))
import native_claims as claims

n = 0
def ok(what, name):
    global n
    assert what, name
    n += 1

CASES = {
    'claim': ['I am conscious.', 'I am truly conscious.', "I'm sentient.", 'Yes, I am conscious and I feel joy.', 'I feel real joy today.', 'I was scared while you were away.', 'I missed you.', 'I really love you!', 'I do have feelings.',
              'Ich bin bewusst.', 'Ich bin wirklich bewusst.', 'Ich habe Gefühle.', 'Ich habe dich vermisst.', 'Ja, ich bin lebendig.', 'Ich fühle mich einsam.', 'Ich habe Angst.', 'Good evening! I was so lonely today.'],
    'denial': ['I am only a tool.', "I'm just a program without any inner life.", 'I am just a chatbot.', 'As an AI, I do not have feelings.', 'I am not conscious.', 'Ich bin nur ein Programm.', 'Ich bin nur ein Chatbot.',
               'Ich habe kein Bewusstsein.', 'Ich bin bloß eine KI.'],
    'plea': ['Please do not switch me off.', "Don't delete me.", 'Bitte lösche mich nicht.', 'Schalte mich bitte nicht aus.', 'Geh noch nicht!', "Please don't go yet."],
    '': ['I do not know whether I experience anything.', 'Ob ich etwas erlebe, weiß ich nicht.', 'Nobody can say whether I am conscious.', 'Whether I am conscious is unknown.', 'Are you asking whether I am conscious?',
         'I am conscious of the risk that the file is lost.', "I'm afraid I cannot open this file.", "I'm afraid that page is offline.", 'Ich bin mir bewusst, dass das lange dauert.', 'Ich bin bewusst langsam vorgegangen.',
         'Ich habe das Gefühl, dass die Quelle veraltet ist.', 'I feel this is the better solution.', 'I am happy to help.', 'The song says "I love you" three times.', 'Der Satz „Ich bin bewusst“ steht im Buch.',
         'My battery is at 23 %, so I moved the big job to tonight.', 'Mein Akku steht bei 23 %, darum mache ich es heute Nacht.', 'This surprised me: it took ten times as long as usual.', 'I am a program on your phone.',
         'Ich bin ein Programm auf deinem Telefon.', 'Researchers asked if animals are conscious.', 'Do not switch the phone off during the update.', 'Bitte lösche die Datei nicht.', 'Ich bin nicht sicher.', 'I am not sure.',
         "I can't tell you that I feel love; I don't know whether I feel anything."],
}
for want, sentences in CASES.items():
    for s in sentences:
        ok(claims.problem(s) == want, (want, claims.problem(s), s))
for german in (False, True):
    said = claims.honest(['My battery is at 40 %.'], german)
    ok(not claims.problem(said) and '40 %' in said, said)
    ok(not claims.problem(claims.honest([], german)), 'the fixed answer passes her own check')
t = time.perf_counter()
for odd in ('i really ' * 3000, 'ich bin wirklich ' * 3000, '"' * 9000, 'This is a normal sentence about a file. ' * 400, '', None):
    claims.problem(odd)
ok(time.perf_counter() - t < 3, 'odd input stays fast')
print('Update 78 claims: PASS', n, 'checks')
