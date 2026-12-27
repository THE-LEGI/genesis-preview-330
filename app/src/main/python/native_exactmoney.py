"""Update 78: exact answers about money and per cent (see native_exact)."""
import math
import re
from fractions import Fraction

from native_exact import IS, IST, many, money, number, rule, show, write

P = r'(?: ?%| ?percent| ?per cent| ?prozent)'
_EACH_EN, _EACH_DE = r'(?:people|persons|friends|of us|guests|adults|ways|)', r'(?:personen|leute|freunde|gäste|köpfe|menschen|)'
_AMOUNT = r'(?P<c1>{c})? ?(?P<a>{n}) ?(?P<c>{c})?'


def _got(m, q, *names):
    """The numbers of a match and its currency; None among them when one is no number."""
    g = m.groupdict(); return [number(g[k], q.de) if g.get(k) else None for k in names] + [g.get('c') or g.get('c1') or '']


@rule(False, r'split|divide|share :: (?:split|divide|share) (?:a bill of |the bill of )?' + _AMOUNT + r' ?(?:between|among|by|with|for)? ?(?P<b>{n}) ?' + _EACH_EN + r'(?:,? (?:with|plus|including|and)(?: a)? (?P<p>{n})' + P + r'(?: tip)?)?', r'tip :: ' + IS + r'(?:a )?(?P<p>{n})' + P + r' tip (?:on|for|of) (?:a bill of )?' + _AMOUNT + r'(?:,?(?: split| shared)?(?: between| by| among| for)? (?P<b>{n}) ' + _EACH_EN + r')?', r'tip & with|plus :: ' + IS + _AMOUNT + r' (?:with|plus) (?:a )?(?P<p>{n})' + P + r' tip(?:,?(?: split| shared)?(?: between| by| among| for)? (?P<b>{n}) ' + _EACH_EN + r')?')
@rule(True, r'teil :: teile? (?:eine rechnung (?:von|über) )?' + _AMOUNT + r' ?(?:durch|auf|unter|zwischen|für) (?P<b>{n}) ?' + _EACH_DE + r'(?: auf)?(?:,? (?:mit|plus|und|inklusive|bei) (?P<p>{n})' + P + r'(?: trinkgeld)?)?', r'trinkgeld :: ' + IST + r'(?P<p>{n})' + P + r' trinkgeld (?:auf|von|für|bei|zu) ' + _AMOUNT + r'(?:,? (?:geteilt )?(?:durch|für|auf) (?P<b>{n}) ' + _EACH_DE + r')?', r'trinkgeld & mit|plus :: ' + IST + _AMOUNT + r' (?:mit|plus) (?P<p>{n})' + P + r' trinkgeld(?:,? (?:geteilt )?(?:durch|für|auf) (?P<b>{n}) ' + _EACH_DE + r')?')
def tip(m, q):
    a, p, b, c = _got(m, q, 'a', 'p', 'b'); g = m.groupdict()
    if a is None or a <= 0 or g.get('p') and (p is None or p < 0) or g.get('b') and (not b or b < 1 or b.denominator != 1) or not c and not g.get('p'):
        return None                                # "divide 10 by 4" is plain arithmetic
    p = p or Fraction(0); extra = a * p / 100; total = a + extra; out = q.t('Tip: %s. With the tip: %s.', 'Trinkgeld: %s. Mit Trinkgeld: %s.') % (money(extra, c, q.de), money(total, c, q.de)) if p else ''
    if b:
        each = total / b; short = Fraction(round(each * 100), 100) * b - total
        out = q.t('Each one pays %s.', 'Jeder zahlt %s.') % money(each, c, q.de) + (' ' + out if out else '') + (q.t(' Rounded to cents, together it is %s %s.', ' Auf Cent gerundet sind es zusammen %s %s.') % (money(abs(short), c, q.de), q.t('too much' if short > 0 else 'too little', 'zu viel' if short > 0 else 'zu wenig')) if abs(short) >= Fraction(1, 100) else '')
    return out


_TAX_EN, _TAX_DE = r'(?:sales tax|value added tax|tax|vat)', r'(?:mwst\.?|mehrwertsteuer|ust\.?|umsatzsteuer|steuer)'
_NET = {'in', 'inside', 'contained in', 'without', 'minus', 'excluding', 'excl', 'excl.', 'before', 'ohne', 'abzüglich', 'exkl', 'exkl.', 'brutto in netto', 'gross to net'}


@rule(False, r'tax|vat :: add (?P<p>{n})' + P + r' ' + _TAX_EN + r' to ' + _AMOUNT, r'tax|vat :: ' + IS + _AMOUNT + r' (?P<w>plus|with|and|including|incl\.?|without|minus|excluding|excl\.?|before) (?P<p>{n})' + P + r' ' + _TAX_EN, r'tax|vat :: how much ' + _TAX_EN + r'(?: is| are)? (?P<w>in|inside|contained in) ' + _AMOUNT + r' (?:at|with|for) (?P<p>{n})' + P + r'(?: ' + _TAX_EN + r')?', r'net & gross :: ' + IS + _AMOUNT + r' (?P<w>net to gross|gross to net) (?:at|with) (?P<p>{n})' + P + r'(?: ' + _TAX_EN + r')?')
@rule(True, r'mwst|mehrwert|ust|steuer :: (?:addiere |schlage |rechne )?(?P<p>{n})' + P + r' ' + _TAX_DE + r' (?:auf|zu) ' + _AMOUNT + r'(?: (?:auf|dazu|hinzu|drauf))?', r'mwst|mehrwert|ust|steuer :: ' + IST + _AMOUNT + r'(?: netto| brutto)? (?P<w>plus|mit|zzgl\.?|zuzüglich|inklusive|inkl\.?|ohne|minus|abzüglich|exkl\.?) (?:(?P<p>{n})' + P + r' )?' + _TAX_DE, r'netto & brutto :: ' + IST + _AMOUNT + r' (?P<w>netto in brutto|brutto in netto)(?: (?:bei|mit) (?P<p>{n})' + P + r'(?: ' + _TAX_DE + r')?)?', r'mwst|mehrwert|ust|steuer :: wie ?viel ' + _TAX_DE + r' (?:ist|sind|steckt|stecken) (?P<w>in) ' + _AMOUNT + r'(?: (?:bei|mit|zu) (?P<p>{n})' + P + r')?')
def tax(m, q):
    a, p, c = _got(m, q, 'a', 'p'); g = m.groupdict(); given = g.get('p'); p = p if given else Fraction(19)
    if a is None or p is None or a < 0 or not 0 < p < 100:
        return None
    out = (g.get('w') or '') in _NET; net = a / (1 + p / 100) if out else a; part = net * p / 100; low = a / Fraction(107, 100) if out else a * Fraction(107, 100)
    return q.t('Net %s + %s%% tax %s = gross %s.', 'Netto %s + %s %% Steuer %s = brutto %s.') % (money(net, c, q.de), write(p, q.de), money(part, c, q.de), money(net + part, c, q.de)) + ('' if given else ' Ich habe mit 19 %% gerechnet. Bei 7 %% wären es %s %s.' % ('netto' if out else 'brutto', money(low, c, True)))


@rule(False, r'off|discount|less|reduc|lower|cheap :: ' + IS + r'(?P<p>{n})' + P + r' (?:off(?: of)?|discount (?:on|off|of)|less than|reduction on) ' + _AMOUNT, r'off|discount|reduction :: ' + IS + _AMOUNT + r' (?:with|at|minus|and|less|after)(?: a)? (?P<p>{n})' + P + r' (?:off|discount|reduction)', r'reduc|discount|lower|cheap :: ' + IS + _AMOUNT + r' (?:reduced|discounted|lowered|cheaper) by (?P<p>{n})' + P)
@rule(True, r'rabatt|nachlass|skonto|ermäß :: ' + IST + r'(?P<p>{n})' + P + r' (?:rabatt|nachlass|skonto|ermäßigung) (?:auf|von|bei) ' + _AMOUNT, r'rabatt|nachlass|skonto|ermäß :: ' + IST + _AMOUNT + r' (?:mit|bei|abzüglich|minus|nach) (?P<p>{n})' + P + r' (?:rabatt|nachlass|skonto|ermäßigung)', r'reduz|günst|billig|gesenkt :: ' + IST + _AMOUNT + r' (?:um )?(?P<p>{n})' + P + r' (?:reduziert|günstiger|billiger|gesenkt)')
def discount(m, q):
    a, p, c = _got(m, q, 'a', 'p')
    return None if a is None or p is None or a <= 0 or not 0 < p <= 100 else q.t('%s. You save %s.', '%s. Du sparst %s.') % (money(a * (1 - p / 100), c, q.de), money(a * p / 100, c, q.de))


@rule(False, r'what was|how much was & discount|off|reduc :: (?:what was|how much was) (?:the )?(?:original |old )?(?:price|it)?(?: before)? ?(?:if |when )?(?:it costs? |something costs? |the price is )?' + _AMOUNT + r'(?: now)? (?:after|with)(?: a)? (?P<p>{n})' + P + r' (?:discount|off|reduction)(?: before)?')
@rule(True, r'war|gekostet|kostete & rabatt|nachlass|ermäß|reduz|vorher|ursprüng|skonto :: (?:was|wie ?viel|wie hoch) (?:war|kostete es|hat es gekostet) (?:der )?(?:ursprüngliche |alte |ursprungs)?(?:preis)? ?(?:vorher,? )?(?:wenn (?:es|etwas) )?(?:jetzt )?(?:bei )?' + _AMOUNT + r' (?:nach|mit|bei) (?P<p>{n})' + P + r' (?:rabatt|nachlass|ermäßigung)(?: (?:kostet|vorher))*')
def before_discount(m, q):
    a, p, c = _got(m, q, 'a', 'p'); return None if a is None or p is None or a <= 0 or not 0 < p < 100 else q.t('%s: %s ÷ %s%%.', '%s: %s ÷ %s %%.') % (money(a / (1 - p / 100), c, q.de), money(a, c, q.de), write(100 - p, q.de))


@rule(False, r'percent|%|increase|decrease|change|growth|rise|drop|difference :: ' + IS + r'(?:percent(?:age)? |relative )?(?:increase|decrease|change|difference|growth|rise|drop) (?:in percent )?from (?P<c1>{c})? ?(?P<a>{n}) ?{c}? to {c}? ?(?P<b>{n}) ?{c}?(?: in (?:percent|%))?', r'percent|% :: (?:by )?(?:how (?:many|much) percent|what percent(?:age)?) (?:is|are) {c}? ?(?P<b>{n}) ?{c}? (?:more|less|bigger|smaller|higher|lower|larger|greater|cheaper) than {c}? ?(?P<a>{n}) ?{c}?', r'percent|% :: from {c}? ?(?P<a>{n}) ?{c}? to {c}? ?(?P<b>{n}) ?{c}? in (?:percent|%)', r'percent|% :: (?:by )?how (?:many|much) percent (?:more|less|higher|lower) (?:is|are) {c}? ?(?P<b>{n}) ?{c}? than {c}? ?(?P<a>{n}) ?{c}?')
@rule(True, r'steigerung|änderung|erhöhung|senkung|zuwachs|rückgang|unterschied|anstieg :: ' + IST + r'(?:prozentuale[rn]? )?(?:steigerung|änderung|veränderung|erhöhung|senkung|zuwachs|rückgang|unterschied|anstieg)(?: in prozent)? von (?P<a>{n}) ?{c}? (?:auf|zu|nach) (?P<b>{n}) ?{c}?(?: in (?:prozent|%))?', r'prozent|% :: (?:um )?wie ?viel (?:prozent|%) (?:ist|sind) (?P<b>{n}) ?{c}? (?:mehr|weniger|größer|kleiner|höher|niedriger|teurer|billiger|günstiger) als (?P<a>{n}) ?{c}?', r'prozent|% :: (?:um )?wie ?viel (?:prozent|%) (?:mehr|weniger|größer|kleiner|höher|niedriger|teurer|billiger|günstiger) (?:ist|sind) (?P<b>{n}) ?{c}? als (?P<a>{n}) ?{c}?', r'prozent|% :: von (?P<a>{n}) ?{c}? auf (?P<b>{n}) ?{c}? in (?:prozent|%)', r'prozent|% :: (?:um )?wie ?viel (?:prozent|%) (?:ist|sind)(?: es)? von (?P<a>{n}) ?{c}? auf (?P<b>{n}) ?{c}?')
def change(m, q):
    a, b = number(m['a'], q.de), number(m['b'], q.de)
    if a is None or b is None or a <= 0 or b < 0:
        return None
    if a == b:
        return q.t('No change: 0%.', 'Keine Änderung: 0 %.')
    sign, text = show(abs(b - a) / a * 100, q.de)
    return q.t('From %s to %s it is %s%s%% %s: %s of %s.', 'Von %s auf %s sind es %s%s %% %s: %s von %s.') % (write(a, q.de), write(b, q.de), '' if sign == '=' else '≈ ', text, q.t('more' if b > a else 'less', 'mehr' if b > a else 'weniger'), write(abs(b - a), q.de), write(a, q.de))


# ---------------------------------------------------------------- interest, loans, saving, wages
_YEARLY_EN = r'(?: (?:interest|interest rate|return|a year|per year|annually|yearly|compound interest|annual interest|p\.? ?a\.?))*'
_YEARLY_DE = r'(?: (?:zinsen|zins|zinssatz|rendite|im jahr|pro jahr|jährlich|zinseszins|p\.? ?a\.?))*'


@rule(False, r'year & %|cent|prozent|interest & month :: (?:how much (?:do i have|will i have|is it|money do i have) )?(?:if i save |saving |save )(?P<c1>{c})? ?(?P<a>{n}) ?(?P<c>{c})? (?:a|per|every|each) month (?:for|over) (?P<y>{n}) years? (?:at|with) (?P<p>{n})' + P + _YEARLY_EN, r'year & %|cent|prozent|interest & month :: ' + IS + _AMOUNT + r' (?:a|per|every|each) month (?:for|over) (?P<y>{n}) years? (?:at|with) (?P<p>{n})' + P + _YEARLY_EN)
@rule(True, r'jahr & monat :: (?:was habe ich,? |wie ?viel habe ich,? |was wird daraus,? )?(?:wenn ich )?' + _AMOUNT + r' (?:im|pro|jeden) monat (?:(?:für|über) )?(?P<y>{n}) jahre?(?: lang)? (?:(?:mit|bei|zu) (?P<p>{n})' + P + _YEARLY_DE + r')?(?: ?(?:spare|anlege|zurücklege|gespart))?(?:,? (?:wie ?viel|was) habe ich(?: dann)?)?')
def saving(m, q):
    a, y, p, c = _got(m, q, 'a', 'y', 'p')
    if None in (a, y, p) or a <= 0 or not 0 < p <= 50 or y.denominator != 1 or not 1 <= y <= 100:
        return None
    r = p / 1200; n = int(y) * 12; end = sum(a * (1 + r) ** i for i in range(1, n + 1)) if n <= 1200 else None; own = a * n
    return q.t('About %s: %s paid in and %s interest (paid in at the start of each month, interest added each month, before tax).', 'Etwa %s: %s eingezahlt und %s Zinsen (eingezahlt am Monatsanfang, Zinsen jeden Monat gutgeschrieben, vor Steuern).') % tuple(money(Fraction(round(x)), c, q.de) for x in (end, own, end - own))


@rule(False, r'year & %|cent|prozent|interest :: (?:how much (?:is|are|will|do|does) |what (?:is|are|will) )?' + _AMOUNT + r' (?:at|with|and) (?P<p>{n})' + P + _YEARLY_EN + r' (?:for|over|after|in) (?P<y>{n}) years?(?: (?:with compound interest|be|become|worth|make))*', r'year & %|cent|prozent|interest :: (?:how much (?:is|are|will|do|does) |what (?:is|are|will) )?' + _AMOUNT + r'(?: be| become)? (?:for|over|after|in) (?P<y>{n}) years? (?:at|with) (?P<p>{n})' + P + _YEARLY_EN)
@rule(True, r'jahr & %|cent|prozent|zins :: (?:(?:wie viel|was) (?:sind|ist|werden aus|wird aus|ergeben|bringen) )?' + _AMOUNT + r' (?:zu|mit|bei) (?P<p>{n})' + P + _YEARLY_DE + r' (?:für|über|nach|in|auf) (?P<y>{n}) jahre?n?(?: (?:mit zinseszins|angelegt|wert))*', r'jahr & %|cent|prozent|zins :: (?:(?:wie viel|was) (?:sind|ist|werden aus|wird aus|ergeben|bringen) )?' + _AMOUNT + r' (?:für|über|nach|in|auf) (?P<y>{n}) jahre?n? (?:zu|mit|bei) (?P<p>{n})' + P + _YEARLY_DE)
def interest(m, q):
    a, p, y, c = _got(m, q, 'a', 'p', 'y')
    if None in (a, p, y) or a <= 0 or not 0 < p <= 100 or y.denominator != 1 or not 0 < y <= 200:
        return None
    end = a * (1 + p / 100) ** int(y); each = a * p / 100
    return q.t('%s with compound interest, %s of it is interest. Without compound interest it is %s (%s a year).', '%s mit Zinseszins, davon sind %s Zinsen. Ohne Zinseszins sind es %s (%s im Jahr).') % (money(end, c, q.de), money(end - a, c, q.de), money(a + each * y, c, q.de), money(each, c, q.de))


@rule(False, r'payment|rate|instal|loan|credit & year|month :: ' + IS + r'(?:monthly )?(?:payment|rate|instal?lments?)(?: (?:for|of|on))?(?: an?)?(?: loan| credit)? ?(?:of|for|over)? ' + _AMOUNT + r'(?: loan| credit)? (?:at|with) (?P<p>{n})' + P + r'(?: interest)?(?: (?:a|per) year)? (?:for|over) (?P<y>{n}) (?P<k>years?|months?)', r'loan|credit & year|month :: (?:a )?(?:loan|credit) of ' + _AMOUNT + r' (?:at|with) (?P<p>{n})' + P + r'(?: interest)?(?: (?:a|per) year)? (?:for|over) (?P<y>{n}) (?P<k>years?|months?)(?:[,.;:]? (?:what is |how much is |how high is )?(?:the )?(?:monthly )?(?:payment|rate|instal?lment))?')
@rule(True, r'rate|kredit|darlehen :: ' + IST + r'(?:monatliche |monats)?(?:raten?|kreditraten?)(?: (?:für|bei|von))?(?: einen?| einem)?(?: kredit| darlehen)? ?(?:von|über)? ' + _AMOUNT + r'(?: kredit| darlehen)? (?:zu|mit|bei) (?P<p>{n})' + P + r'(?: zinsen)?(?: (?:im|pro) jahr)? (?:für|über|auf|und) (?P<y>{n}) (?P<k>jahre?n?|monate?n?)(?: laufzeit)?', r'kredit|darlehen :: (?:ein(?:en)? )?(?:kredit|darlehen) (?:von|über) ' + _AMOUNT + r' (?:zu|mit|bei) (?P<p>{n})' + P + r'(?: zinsen)?(?: (?:im|pro) jahr)? (?:für|über|auf|und) (?P<y>{n}) (?P<k>jahre?n?|monate?n?)(?: laufzeit)?(?:[,.;:]? (?:wie hoch ist |was ist )?(?:die )?(?:monatliche |monats)?rate)?')
def loan(m, q):
    a, p, y, c = _got(m, q, 'a', 'p', 'y'); n = y * (12 if m['k'][0] in 'yj' else 1) if y else Fraction(1, 2)
    if None in (a, p) or a <= 0 or not 0 < p <= 100 or n.denominator != 1 or not 1 <= n <= 600:
        return None
    r = float(p) / 1200; rate = Fraction(round(float(a) * r / (1 - (1 + r) ** -int(n)) * 100), 100)
    return q.t('%s a month for %d months. Together about %s, about %s of it is interest. A bank can add costs of its own.', '%s im Monat, %d Monate lang. Zusammen etwa %s, davon etwa %s Zinsen. Eine Bank kann eigene Kosten dazurechnen.') % (money(rate, c, q.de), int(n), money(rate * n, c, q.de), money(rate * n - a, c, q.de))


@rule(False, r'how long|how many months :: how (?:long|many months)(?: (?:does it take|do i need|will it take|do i have))*(?: to)? save (?P<c1>{c})? ?(?P<a>{n}) ?(?P<c>{c})?,? (?:if|when|with) (?:i save )?{c}? ?(?P<b>{n}) ?{c}? (?:a|per|each|every) (?P<k>month|week|day)', r'if|when & how long :: (?:if|when) i save {c}? ?(?P<b>{n}) ?{c}? (?:a|per|each|every) (?P<k>month|week|day),? how long (?:does it take|do i need|until i have)(?: to (?:have|save|get))? (?P<c1>{c})? ?(?P<a>{n}) ?(?P<c>{c})?')
@rule(True, r'spar|leg|habe & wie :: wie (?:lange|viele monate) (?:muss ich|brauche ich|dauert es)(?:,? (?:um|bis ich|für))? (?P<a>{n}) ?(?P<c>{c})? (?:zu sparen|sparen|gespart habe|habe|ansparen|anzusparen),? (?:wenn ich )?(?:mit )?(?P<b>{n}) ?{c}? (?:im|pro|jeden|jede|in der|am) (?P<k>monat|woche|tag)(?: (?:spare|zurücklege|weglege))?', r'spar :: wenn ich (?P<b>{n}) ?{c}? (?:im|pro|jeden|jede|in der|am) (?P<k>monat|woche|tag) spare,? wie lange (?:brauche ich|dauert es)(?: (?:für|bis ich))? (?P<a>{n}) ?(?P<c>{c})?(?: (?:habe|zusammen habe))?')
def time_to_save(m, q):
    a, b, c = _got(m, q, 'a', 'b'); kind = {'monat': 'month', 'woche': 'week', 'tag': 'day'}.get(m['k'], m['k'])
    if None in (a, b) or a <= 0 or b <= 0 or a / b > 100000:
        return None
    n = -(-a // b); more = {'month': n // 12, 'week': n // 52, 'day': n // 365}[kind]
    return many(n, kind, q.de) + q.t(': then you have %s.', ': Dann hast du %s.') % money(n * b, c, q.de) + (q.t(' That is more than %s.' if n % {'month': 12, 'week': 52, 'day': 365}[kind] else ' That is %s.', ' Das ist mehr als %s.' if n % {'month': 12, 'week': 52, 'day': 365}[kind] else (' Das ist %s.' if more == 1 else ' Das sind %s.')) % many(more, 'year', q.de) if more else '')


_PER_EN, _PER_DE = r'(?:an?|per|each|every)', r'(?:in der|die|pro|im|am|je)'


@rule(False, r'hour & week :: (?:how much (?:is|do i earn with|are)|what (?:is|are)|if i (?:earn|make|get))? ?' + _AMOUNT + ' ' + _PER_EN + r' hour(?: for| at| with|,| and)? (?P<h>{n}) hours ' + _PER_EN + r' week(?:,? (?:how much (?:is that|do i earn|do i make)|what do i earn|what is that))?(?: ?(?:a|per|in a|each) (?:month|year)(?: and (?:year|month))?)?', r'hour & week & month|year :: (?:how much|what) (?:is|are|do i earn with|do i make with) ' + _AMOUNT + ' ' + _PER_EN + r' hour (?:a|per|in a) (?:month|year)(?:,? (?:at|with|for) (?P<h>{n}) hours ' + _PER_EN + r' week)')
@rule(True, r'stunde & woche :: (?:(?:wie ?viel|was) (?:ist|sind|verdiene ich (?:bei|mit)|verdient man (?:bei|mit))|wenn ich)? ?' + _AMOUNT + ' ' + _PER_DE + r' stunde(?: für| bei| mit|,| und)? (?P<h>{n}) stunden ' + _PER_DE + r' woche(?:,? (?:wie ?viel|was) (?:ist das|sind das|verdiene ich))?(?: ?(?:im|pro) (?:monat|jahr)(?: und (?:jahr|monat))?)?', r'stundenlohn & woche :: (?:(?:wie ?viel|was) (?:ist|sind|verdiene ich (?:bei|mit)) )?' + _AMOUNT + r' stundenlohn (?:im|pro) monat (?:bei|mit) (?P<h>{n}) stunden ' + _PER_DE + r' woche')
def wage(m, q):
    a, h, c = _got(m, q, 'a', 'h')
    if None in (a, h) or a <= 0 or not 0 < h <= 100:
        return None
    week = a * h
    return q.t('%s a week, about %s a month and %s a year, before tax. A month counts 52/12 weeks.', '%s in der Woche, etwa %s im Monat und %s im Jahr, vor Abzügen. Ein Monat zählt 52/12 Wochen.') % (money(week, c, q.de), money(week * 52 / 12, c, q.de), money(week * 52, c, q.de))


# ---------------------------------------------------------------- rule of three, the better price
def _stem(w):
    return re.sub(r'(?:es|e?n|e|s)$', '', (w or '').strip().translate(str.maketrans('äöü', 'aou')))


_THING_EN, _THING_DE = r'[a-z][a-z -]{1,30}?', r'[a-zäöüß][a-zäöüß -]{1,30}?'
_MASS = r'(?:g|kg|mg|ml|l|cl|grams?|kilos?|litres?|liters?|cups?|eggs?|gramm|litern?|eiern?|eier|tassen?|kalorien|calories|kcal|km|m|cm)'


@rule(False, r'cost|weigh|need|use|require|contain|have|has & how much|how many|what & if|for|cost|weigh|need :: if (?P<a>{n}) (?P<x>' + _THING_EN + r') (?P<v>costs?|weighs?|needs?|uses?|requires?|contains?|have|has) (?P<c1>{c})? ?(?P<b>{n}) ?(?P<c>{c}|' + _MASS + r')?(?: of [a-z ]+?)?,? (?:then )?(?:how much|how many(?: [a-z]+)?|what)(?: [a-z]+)? (?:do|does|will|would|are|is) (?P<n>{n}) (?P<x2>' + _THING_EN + r')(?: (?:costs?|weighs?|needs?|uses?|requires?|contains?|have))?', r'cost|weigh|need & if :: (?:how much|what) (?:do|does|will|would) (?P<n>{n}) (?P<x2>' + _THING_EN + r') (?P<v>cost|weigh|need),? if (?P<a>{n}) (?P<x>' + _THING_EN + r') (?:costs?|weighs?|needs?) (?P<c1>{c})? ?(?P<b>{n}) ?(?P<c>{c}|' + _MASS + r')?', r'cost|weigh :: (?P<a>{n}) (?P<x>' + _THING_EN + r') (?P<v>costs?|weighs?) (?P<c1>{c})? ?(?P<b>{n}) ?(?P<c>{c}|' + _MASS + r')?[,.;] ?(?:how much|what) (?:do|does|will|would) (?P<n>{n}) (?P<x2>' + _THING_EN + r')? ?(?:cost|weigh)')
@rule(True, r'kost|wieg|brauch|benötig|enthalt|enthält & wie ?viel|wie viel|wieviel|was & wenn|kost|wieg :: wenn (?P<a>{n}) (?P<x>' + _THING_DE + r') (?P<b>{n}) ?(?P<c>{c}|' + _MASS + r')?(?: [a-zäöüß]+?)? (?P<v>kosten?|kostet|wiegen|wiegt|brauchen|benötigen|enthalten|enthält),? (?:dann )?(?:wie ?viele?|was)(?: [a-zäöüß]+)? (?:kosten?|kostet|wiegen|wiegt|brauchen|benötigen|enthalten|enthält)(?: dann)? (?P<n>{n}) (?P<x2>' + _THING_DE + r')', r'kost|wieg & wenn :: (?:wie ?viel|was) (?P<v>kosten?|kostet|wiegen|wiegt) (?P<n>{n}) (?P<x2>' + _THING_DE + r'),? wenn (?P<a>{n}) (?P<x>' + _THING_DE + r') (?P<b>{n}) ?(?P<c>{c}|' + _MASS + r')? (?:kosten?|kostet|wiegen|wiegt)', r'kost|wieg :: (?P<a>{n}) (?P<x>' + _THING_DE + r') (?P<v>kosten?|kostet|wiegen|wiegt) (?P<b>{n}) ?(?P<c>{c}|' + _MASS + r')?[,.;] ?(?:wie ?viel|was) (?:kosten?|kostet|wiegen|wiegt)(?: dann)? (?P<n>{n}) ?(?P<x2>' + _THING_DE + r')?')
def three(m, q):
    a, b, n, c = _got(m, q, 'a', 'b', 'n'); g = m.groupdict()
    if None in (a, b, n) or a <= 0 or b < 0 or n < 0 or g.get('x2') and _stem(g['x']) != _stem(g['x2']) or not c:
        return None
    each = b / a; cash = re.fullmatch(r'(?:€|\$|£|eur|euros?|dollars?|usd|pounds?|pfund|franken|chf|bucks)', c); shown = lambda v: money(v, c, q.de) if cash else show(v, q.de)[1] + ' ' + c
    whole = (each * 100).denominator == 1
    return q.t('%s: %s for one, times %s.', '%s: %s für eins, mal %s.') % (shown(each * n), ('' if whole else q.t('about ', 'etwa ')) + shown(each), write(n, q.de))


_PACK = r'(?:(?P<a%d>{n}) ?(?P<u%d>[a-zäöüß]+?)?(?: [a-zäöüß]+)?|(?P<w%d>one|a|an|ein|eine)(?: [a-zäöüß]+)?) (?:for|at|für|zu) (?P<c%d1>{c})? ?(?P<b%d>{n}) ?(?P<c%d>{c})?'
_BASE = {'g': ('g', 1), 'kg': ('g', 1000), 'gramm': ('g', 1), 'grams': ('g', 1), 'kilo': ('g', 1000), 'kilos': ('g', 1000), 'ml': ('l', Fraction(1, 1000)), 'cl': ('l', Fraction(1, 100)), 'l': ('l', 1), 'liter': ('l', 1), 'litres': ('l', 1), 'liters': ('l', 1), 'm': ('m', 1), 'cm': ('m', Fraction(1, 100)), 'oz': ('oz', 1), 'lb': ('oz', 16), 'lbs': ('oz', 16)}


@rule(False, r'cheaper|deal|price|better & or :: (?:which is|what is|which one is) (?:cheaper|the better deal|the better price|better|a better deal)[:,]? ' + _PACK.replace('%d', '1') + r',? or ' + _PACK.replace('%d', '2'))
@rule(True, r'günstiger|billiger|angebot|besser & oder :: (?:was|welches|welche) ist (?:günstiger|billiger|das bessere angebot|besser)[:,]? ' + _PACK.replace('%d', '1') + r',? oder ' + _PACK.replace('%d', '2'))
def cheaper(m, q):
    g = m.groupdict(); a, b, x, y = (number(g[k], q.de) if g.get(k) else Fraction(1) for k in ('a1', 'b1', 'a2', 'b2')); c = g.get('c1') or g.get('c2') or g.get('c11') or g.get('c21') or ''; u, v = _BASE.get(g['u1'] or ''), _BASE.get(g['u2'] or '')
    if None in (a, b, x, y) or min(a, b, x, y) <= 0 or bool(u) != bool(v) or u and u[0] != v[0]:
        return None
    if u:
        big = 1000 if u[0] == 'g' else 1; a, x = a * u[1] / big, x * v[1] / big; name = {'g': 'kg', 'l': q.t('litre', 'Liter'), 'm': q.t('metre', 'Meter'), 'oz': 'oz'}[u[0]]
    else:
        name = q.t('piece', 'Stück')
    p, r = b / a, y / x; one, two = money(p, c, q.de), money(r, c, q.de)
    if p == r:
        return q.t('Both cost the same: %s per %s.', 'Beides kostet gleich viel: %s pro %s.') % (one, name)
    low, high = (one, two) if p < r else (two, one)
    return q.t('The %s one: %s per %s against %s. That is %s%% less.', 'Das %s: %s pro %s statt %s. Das sind %s %% weniger.') % (q.t('first', 'erste') if p < r else q.t('second', 'zweite'), low, name, high, show(abs(p - r) / max(p, r) * 100, q.de, 0)[1])
