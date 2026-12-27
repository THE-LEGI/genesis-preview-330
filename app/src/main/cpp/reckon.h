// Update 78: the calculator in her writing.
//
// Small models choose the right steps and then write a wrong sum: of the wrong answers to word problems that were read one by one, six of seven had
// right steps and one wrong result ("24.89 × 35 = 870.15"). So the engine looks at every number that directly follows an equals sign. When everything in
// front of the sign is numbers (with units), it works the value out and compares. Only a number that does not fit leaves the text, and the right one
// takes its place, written the way she wrote hers. Whatever this file does not understand for certain stays as it is: variables, times, dates, units
// that would have to be converted, sums that somebody else claimed and program code.
//
// It knows nothing about models. host-tests/reckon_test.cpp holds the cases it was made for and many that it must leave alone.
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <map>
#include <string>
#include <utility>
#include <vector>

namespace reckon {
using Real = long double;

// ------------------------------------------------------------------ letters
inline bool digit(char c) { return c >= '0' && c <= '9'; }
inline bool ascii_letter(char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); }
inline bool starts(const std::string &s, size_t i, const char *what) { return s.compare(i, std::strlen(what), what) == 0; }
inline bool ends(const std::string &s, size_t end, const char *what) { const size_t n = std::strlen(what); return end >= n && s.compare(end - n, n, what) == 0; }
inline size_t width(const std::string &s, size_t i) {          // bytes of the letter at i
    const auto c = static_cast<unsigned char>(s[i]);
    return std::min(s.size() - i, static_cast<size_t>(c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4));
}
inline size_t space(const std::string &s, size_t i) {          // bytes of the blank at i, 0 when there is none; a line break is none
    if (i >= s.size()) return 0;
    if (s[i] == ' ' || s[i] == '\t' || s[i] == '\r') return 1;
    if (starts(s, i, "\xC2\xA0")) return 2;
    return starts(s, i, "\xE2\x80\xAF") || starts(s, i, "\xE2\x80\x89") || starts(s, i, "\xE2\x80\x8A") ? 3 : 0;
}
inline size_t letter(const std::string &s, size_t i) {         // bytes of the letter of a word at i (Latin with accents), 0 when it is none
    if (i >= s.size()) return 0;
    if (ascii_letter(s[i])) return 1;
    const auto c = static_cast<unsigned char>(s[i]);
    if (c == 0xC3 && i + 1 < s.size() && static_cast<unsigned char>(s[i + 1]) != 0x97 && static_cast<unsigned char>(s[i + 1]) != 0xB7) return 2;      // not × and ÷
    return (c == 0xC4 || c == 0xC5) && i + 1 < s.size() ? 2 : 0;
}
inline std::string lower(std::string w) {
    for (size_t i = 0; i < w.size(); ++i) {
        if (w[i] >= 'A' && w[i] <= 'Z') w[i] = static_cast<char>(w[i] + 32);
        else if (static_cast<unsigned char>(w[i]) == 0xC3 && i + 1 < w.size() && static_cast<unsigned char>(w[i + 1]) >= 0x80 && static_cast<unsigned char>(w[i + 1]) <= 0x9E) w[i + 1] = static_cast<char>(w[i + 1] + 32);
    }
    return w;
}
inline int raised(const std::string &s, size_t i, size_t &n) {        // ² and the other raised digits; -1 when there is none
    if (starts(s, i, "\xC2\xB2")) { n = 2; return 2; }
    if (starts(s, i, "\xC2\xB3")) { n = 2; return 3; }
    if (starts(s, i, "\xC2\xB9")) { n = 2; return 1; }
    if (i + 2 < s.size() && starts(s, i, "\xE2\x81") && static_cast<unsigned char>(s[i + 2]) >= 0xB0 && static_cast<unsigned char>(s[i + 2]) <= 0xB9) { n = 3; return static_cast<unsigned char>(s[i + 2]) - 0xB0; }
    return -1;
}

// ------------------------------------------------------------------ numbers
/** The end of the number that begins at i: "1,234.50", "1.234,50", "1 234" with a narrow blank. A point or comma that no digit follows is not part of it. */
inline size_t number_end(const std::string &s, size_t i) {
    while (i < s.size()) {
        if (digit(s[i])) { ++i; continue; }
        if ((s[i] == '.' || s[i] == ',' || s[i] == '\'') && i + 1 < s.size() && digit(s[i + 1])) { i += 2; continue; }
        const size_t n = s[i] == ' ' ? 0 : space(s, i);
        if (n > 1 && i + n + 3 <= s.size() && digit(s[i + n]) && digit(s[i + n + 1]) && digit(s[i + n + 2]) && !(i + n + 3 < s.size() && digit(s[i + n + 3]))) { i += n + 3; continue; }
        break;
    }
    return i;
}
struct Number { bool ok = false, unclear = false; Real value = 0; int places = 0; char point = 0, group = 0; };
/** @param point the decimal mark that the text around it uses, 0 = nobody knows. "1.234" is then unclear and read as 1.234. */
inline Number read_number(const std::string &w, char point) {
    Number r; std::string s; int dots = 0, commas = 0;
    for (size_t i = 0; i < w.size(); ++i) {
        if (digit(w[i])) s += w[i];
        else if (w[i] == '.') { ++dots; s += '.'; } else if (w[i] == ',') { ++commas; s += ','; }
        else if (w[i] == '\'') r.group = '\'';
        else if (static_cast<unsigned char>(w[i]) >= 0xC0) r.group = ' ';
    }
    auto groups = [&](char g, size_t end) {        // 1.234.567 : the first part has one to three digits, every other one three
        size_t from = 0; bool first = true;
        while (from <= end) {
            size_t to = s.find(g, from); if (to == std::string::npos || to > end) to = end;
            const size_t n = to - from; if (first ? n < 1 || n > 3 : n != 3) return false;
            first = false; from = to + 1; if (to == end) break;
        }
        return s[0] != '0';
    };
    const size_t dot = s.rfind('.'), comma = s.rfind(',');
    if (dots && comma != std::string::npos) {
        const char p = dot > comma ? '.' : ',', g = p == '.' ? ',' : '.'; const size_t at = std::max(dot, comma);
        if ((p == '.' ? dots : commas) != 1 || !groups(g, at)) return r;
        r.point = p; r.group = g;
    } else if (dots || commas) {
        const char c = dots ? '.' : ','; const size_t at = dots ? dot : comma, behind = s.size() - at - 1;
        if (dots + commas > 1) { if (!groups(c, s.size())) return r; r.group = c; }
        else if (behind != 3 && c == ',' && point == '.') return r;                              // 1+3=4,1+4=5: a list
        else if (behind > 3 && s.back() == '0' && point != c) return r;                          // 16,0000: a slip of the pen
        else if (behind != 3 || at > 3 || s[0] == '0') { r.point = c; r.unclear = !point && c == ',' && behind < 2; }        // 5,1: a number or a list?
        else if (point == 0) { r.unclear = true; r.point = c; }
        else if (point == c) r.point = c; else { r.group = c; r.unclear = c == '.' && s.back() != '0'; }        // models write 4.879 in German texts and mean 4,879
    }
    std::string plain; for (char c : s) { if (digit(c)) plain += c; else if (c == r.point) { plain += '.'; r.places = 0; continue; } else continue; if (plain.find('.') != std::string::npos) ++r.places; }
    const size_t whole = plain.find('.') == std::string::npos ? plain.size() : plain.find('.');
    if (plain.size() > 18 || whole == 0 || (whole > 1 && plain[0] == '0')) return r;        // 0171 is a telephone number
    // Digits as one whole number, then divided once: the value is as exact as it can be.
    Real v = 0; for (char c : plain) if (c != '.') v = v * 10 + (c - '0');
    r.value = v / std::pow(static_cast<Real>(10), r.places); r.ok = true;
    return r;
}
/** Which decimal mark does this text use? 0 when it shows none, 'b' when it shows both. */
inline char decimal_mark(const std::string &s, bool english = false) {
    int dot = 0, comma = 0;
    for (size_t i = 0; i < s.size();) {
        if (!digit(s[i])) { i += width(s, i); continue; }
        const size_t e = number_end(s, i); const Number n = read_number(s.substr(i, e - i), 0);
        const bool open = e < s.size() && (s[e] == '.' || s[e] == ',') && e + 1 < s.size() && digit(s[e + 1]);
        const bool tenth = n.point == ',' && n.places == 1;                                        // 5,1 is a list in English and a number in German
        if (n.ok && !open && (tenth ? !english : !n.unclear)) { if (n.point == '.' || n.group == ',') ++dot; else if (n.point == ',' || n.group == '.') ++comma; }
        i = std::max(e, i + 1);
    }
    return dot && comma ? 'b' : dot ? '.' : comma ? ',' : '\0';
}

/** Is x only the rounded form of a longer number that stands in the text? */
inline bool shortened(const std::string &s, const Number &x, char point) {
    const Real room = .5L * std::pow(static_cast<Real>(10), -x.places) * (1 + 1e-9L);
    for (size_t i = 0; i < s.size();) {
        if (!digit(s[i])) { i += width(s, i); continue; }
        const size_t e = number_end(s, i); const Number n = read_number(s.substr(i, e - i), point);
        if (n.ok && n.places > x.places && n.value != x.value && std::fabs(n.value - x.value) <= room) return true;
        i = std::max(e, i + 1);
    }
    return false;
}

/** Does the question say this number? */
inline bool shown(const std::string &question, Real v, char point) {
    for (size_t i = 0; i < question.size();) {
        if (!digit(question[i])) { i += width(question, i); continue; }
        const size_t e = number_end(question, i); const Number n = read_number(question.substr(i, e - i), point); if (n.ok && std::fabs(n.value - v) < 1e-9L) return true;
        i = std::max(e, i + 1);
    }
    return false;
}
/** Does the text use this sign between thousands for certain (1.234.567 or 1.234,50)? */
inline bool groups(const std::string &s, char sign) {
    for (size_t i = 0; i < s.size();) {
        if (!digit(s[i])) { i += width(s, i); continue; }
        const size_t e = number_end(s, i); const Number n = read_number(s.substr(i, e - i), 0); if (n.ok && !n.unclear && n.group == sign) return true;
        i = std::max(e, i + 1);
    }
    return false;
}
/** Is x the name of something here (x1, x_2)? Then 3x1 is no sum. */
inline bool names_x(const std::string &s) {
    for (size_t i = 0; i + 1 < s.size(); ++i) if ((s[i] == 'x' || s[i] == 'X') && (digit(s[i + 1]) || s[i + 1] == '_') && (i == 0 || (!digit(s[i - 1]) && !ascii_letter(s[i - 1]) && s[i - 1] != ')'))) return true;
    return false;
}
/** 'e' English, 'd' German, 0 nobody knows. */
inline char tongue(const std::string &s) {
    int e = 0, d = 0; const std::string all = " " + lower(s) + " ";
    for (const char *w : {" the ", " and ", " of ", " is ", " to ", " per ", " for ", " so ", " total ", " each ", " with "}) if (all.find(w) != std::string::npos) ++e;
    for (const char *w : {" der ", " die ", " das ", " und ", " ist ", " zu ", " pro ", " für ", " also ", " mit ", " von "}) if (all.find(w) != std::string::npos) ++d;
    return e > d ? 'e' : d > e ? 'd' : '\0';
}

// ------------------------------------------------------------------ units
enum Family { OTHER, TIME, LENGTH, MASS, VOLUME, MONEY, POWER, DATA };
struct Unit { const char *names; Family family; double size; };
inline const std::vector<Unit> &units() {
    static const std::vector<Unit> all = {
        {" ms ", TIME, .001}, {" s sec secs second seconds sek sekunde sekunden ", TIME, 1}, {" min mins minute minutes minuten ", TIME, 60}, {" h hr hrs hour hours std stunde stunden ", TIME, 3600},
        {" day days tag tage tagen ", TIME, 86400}, {" week weeks woche wochen ", TIME, 604800}, {" month months monat monate monaten ", TIME, 2629800}, {" year years yr yrs jahr jahre jahren ", TIME, 31557600},
        {" mm millimeter millimeters millimetre millimetres millimetern ", LENGTH, .001}, {" cm centimeter centimeters centimetre centimetres zentimeter zentimetern ", LENGTH, .01}, {" dm dezimeter ", LENGTH, .1},
        {" m meter meters metre metres metern ", LENGTH, 1}, {" km kilometer kilometers kilometre kilometres kilometern ", LENGTH, 1000}, {" inch inches zoll ", LENGTH, .0254}, {" ft foot feet fuß ", LENGTH, .3048},
        {" yd yard yards ", LENGTH, .9144}, {" mi mile miles meile meilen ", LENGTH, 1609.344},
        {" mg milligram milligrams milligramm ", MASS, .001}, {" g gram grams gramm ", MASS, 1}, {" kg kilo kilos kilogram kilograms kilogramm ", MASS, 1000}, {" t ton tons tonne tonnes tonnen ", MASS, 1e6},
        {" lb lbs pound pounds ", MASS, 453.59237}, {" oz ounce ounces ", MASS, 28.349523125}, {" pfund ", MASS, 500},
        {" ml milliliter milliliters millilitre millilitres ", VOLUME, .001}, {" cl ", VOLUME, .01}, {" dl ", VOLUME, .1}, {" l liter liters litre litres litern ", VOLUME, 1},
        {" tsp teaspoon teaspoons tl teelöffel ", VOLUME, .005}, {" tbsp tablespoon tablespoons el esslöffel ", VOLUME, .015}, {" cup cups tasse tassen ", VOLUME, .24}, {" gallon gallons gal ", VOLUME, 3.785411784},
        {" € euro euros eur dollar dollars usd chf franken ", MONEY, 1}, {" ¢ cent cents ct pence ", MONEY, .01},
        {" w watt watts ", POWER, 1}, {" kw kilowatt kilowatts ", POWER, 1000}, {" wh wattstunden ", POWER, 1.5}, {" kwh kilowattstunde kilowattstunden ", POWER, 1500}, {" kb ", DATA, 1e3}, {" mb megabyte megabytes ", DATA, 1e6}, {" gb gigabyte gigabytes ", DATA, 1e9}, {" tb ", DATA, 1e12},
        {" kbit ", DATA, 125}, {" mbit mbits ", DATA, 125000}, {" gbit ", DATA, 1.25e8}};
    return all;
}
inline const Unit *unit(const std::string &word) {
    if (word.empty() || word.find(' ') != std::string::npos) return nullptr;
    const std::string w = " " + word + " ";
    for (const auto &u : units()) if (std::strstr(u.names, w.c_str())) return &u;
    return nullptr;
}
inline bool one_of(const std::string &w, const char *list) { return !w.empty() && std::strstr(list, (" " + w + " ").c_str()) != nullptr; }
constexpr const char *MANY = " million millions mio billion billions bn trillion trillions mrd milliarde milliarden millionen thousand thousands tausend tsd hundred hundreds hundert dozen dutzend pair pairs paar k ";
constexpr const char *SMALL = " m g l h s t w ";          // single letters that may be a unit, and just as well a variable
constexpr const char *LINKS = " and or so then which is are was were for in on at to from by as that when if but because since thus therefore hence we you she he they it i has have had will would must can with without into after before while where a an the "
    "und oder also dann ist sind war waren für im am an auf zu zum zur aus bei dass wenn aber denn weil daher somit deshalb wir du sie er es man hat haben hatte wird werden mit ohne nach vor während wo bis der die das den dem des ein eine einen einer ";       // a sum may begin behind them
constexpr const char *BEGIN = " and so then that because since thus therefore hence if when but und also dann dass weil denn daher somit deshalb wenn aber ";       // and here also one that is told with "is"
constexpr const char *FILL = " each every apiece total all together altogether only just extra additional full whole jeweils insgesamt zusammen ";
constexpr const char *LABEL = " day step room option part case page number no nr chapter line type class group figure table year month week level version item problem question exercise task answer equation grade floor point stage phase round "
    "tag schritt raum zimmer teil fall seite nummer kapitel zeile klasse gruppe bild tabelle jahr monat woche stufe aufgabe frage antwort gleichung punkt runde ";       // "on day 1 * 2"
constexpr const char *WORKS = " half third quarter fourth fifth sixth eighth tenth double twice triple average mean median square root cube factor percentage fraction inverse logarithm log ln lg sin cos tan cot exp gcd lcm ggt kgv max min abs negative choose than "
    "hälfte drittel viertel fünftel achtel zehntel doppelte dreifache vierfache durchschnitt mittelwert quadrat wurzel als über ";       // they do something with the numbers behind them

constexpr const char *ENDS = " quad qquad approx simeq cong implies impliedby Rightarrow Longrightarrow rightarrow longrightarrow to iff Leftrightarrow because therefore leq geq le ge lt gt neq ne end begin newline hline tag mid ";       // LaTeX: the sum is over

// ------------------------------------------------------------------ reading a sum
enum Kind { NUM, PLUS, MINUS, TIMES, OVER, POW, OPEN, SHUT, ROOT, PERCENT, FACTORIAL, OF, WORD, PER, STOP, BAD };
struct Token { Kind kind = STOP; Number n; std::string word; bool gap = false, tight = false, shown = false; };       // gap: a blank stood in front; tight: no blank on either side; shown: the question says this number

struct Lexer {
    const std::string &s; char point; std::vector<Token> out; std::vector<char> braces; bool gap = false, latex = false, text = false; int depth = 0;        // braces: 'o' a bracket, 't' words, ' ' nothing
    Lexer(const std::string &line, char p) : s(line), point(p) { for (size_t i = 0; i + 1 < s.size(); ++i) latex = latex || (s[i] == '\\' && ascii_letter(s[i + 1])); }
    void add(Kind k, std::string word = {}) { Token t; t.kind = k; t.word = std::move(word); t.gap = gap; out.push_back(std::move(t)); gap = false; }
    bool value() const { return !out.empty() && (out.back().kind == NUM || out.back().kind == SHUT || out.back().kind == WORD || out.back().kind == PERCENT || out.back().kind == FACTORIAL); }       // may an operator follow here?
    size_t blanks(size_t i, size_t end) const { for (size_t n; i < end && (n = space(s, i)); i += n) {} return i; }
    bool number_next(size_t i, size_t end) const {            // does an operand begin at i?
        i = blanks(i, end); if (i >= end) return false;
        return digit(s[i]) || (s[i] == '.' && i + 1 < end && digit(s[i + 1])) || s[i] == '(' || s[i] == '\\' || s[i] == '$' || starts(s, i, "€") || starts(s, i, "£") || starts(s, i, "√") || starts(s, i, "π") || (s[i] == '-' && i + 1 < end && digit(s[i + 1]));
    }
    size_t brace(size_t i, size_t end) const { int d = 0; for (; i < end; ++i) { if (s[i] == '{') ++d; else if (s[i] == '}' && --d == 0) return i; } return std::string::npos; }
    void run(size_t i, const size_t end) {
        if (++depth > 6) { add(STOP); --depth; return; }
        while (i < end) {
            if (const size_t n = space(s, i)) { gap = true; i += n; continue; }
            const char c = s[i];
            const bool bare = c == '.' && i + 1 < end && digit(s[i + 1]) && (i == 0 || (!digit(s[i - 1]) && s[i - 1] != '.'));        // .4
            if (digit(c) || bare) {
                const size_t e = std::min(end, number_end(s, bare ? i + 1 : i)); Token t; t.kind = NUM; t.gap = gap; t.n = read_number((bare ? "0" : "") + s.substr(i, e - i), bare ? '.' : point);
                if (!t.n.ok || (e + 1 < end && s[e] == ':' && digit(s[e + 1]))) { add(BAD); i = e; continue; }        // 14:30 is a time
                gap = false; out.push_back(t); i = e; continue;
            }
            size_t n = 0; const int up = raised(s, i, n);
            if (c == '_' || (i + 2 < end && starts(s, i, "\xE2\x82") && static_cast<unsigned char>(s[i + 2]) >= 0x80 && static_cast<unsigned char>(s[i + 2]) <= 0x89)) { add(BAD); i += c == '_' ? 1 : 3; continue; }        // C_3^2, log₂(8)
            if (c == '|' && ((i > 0 && !space(s, i - 1)) || (i + 1 < end && !space(s, i + 1)))) { add(BAD); ++i; continue; }        // |4| * 1/2, not the line of a table
            if (static_cast<unsigned char>(c) >= 0xCE && static_cast<unsigned char>(c) <= 0xD3 && !starts(s, i, "π")) { add(BAD); i += width(s, i); continue; }        // λ
            if (starts(s, i, "\xE2\x81\xBF") || starts(s, i, "\xE2\x81\xBA") || starts(s, i, "\xE2\x81\xBB") || (starts(s, i, "\xE2\x88") && !starts(s, i, "√") && !starts(s, i, "−") && !starts(s, i, "∙"))) { add(BAD); i += 3; continue; }        // 2ⁿ, ∑
            if (up >= 0) {
                int v = 0, count = 0; while (i < end && (n = 0, true)) { const int d = raised(s, i, n); if (d < 0) break; v = v * 10 + d; i += n; if (++count > 3) break; }
                if (!out.empty() && out.back().kind == WORD) { out.back().word += static_cast<char>('0' + v % 10); continue; }        // m², cm³
                add(POW); Token t; t.kind = NUM; t.n.ok = true; t.n.value = v; out.push_back(t); continue;
            }
            if (const size_t l = letter(s, i)) { i = word(i, end, l); continue; }
            if (c == '\\') { i = command(i, end); continue; }
            i = sign(i, end);
        }
        --depth;
    }
    size_t word(size_t i, const size_t end, size_t l) {
        const size_t from = i; const bool glued = from > 0 && (digit(s[from - 1]) || s[from - 1] == ')');
        while (i < end && (l = letter(s, i))) i += l;
        const std::string w = lower(s.substr(from, i - from));
        if (i < end && digit(s[i]) && w != "x") { while (i < end && (digit(s[i]) || letter(s, i))) i += letter(s, i) ? letter(s, i) : 1; add(WORD, "?"); return i; }        // H2O, A4: a name
        auto skip = [&](const char *next) { const size_t j = blanks(i, end), n = std::strlen(next); if (starts(s, j, next) && !letter(s, j + n)) i = j + n; };
        const bool close = i < end && digit(s[i]); const size_t next = blanks(i, end);
        if (w == "a" && !(next > i && next < end && letter(s, next) && letter(s, next + letter(s, next)))) { add(WORD, w); return i; }        // A[1], 5 a - 3: a variable, not the article
        if (latex && !text && w.size() < 3 && w != "x" && !one_of(w, LINKS)) { add(WORD, "?"); return i; }        // 2s in a formula
        if (w == "x" && value() && number_next(i, end) && (glued ? close && digit(s[from - 1]) : !close)) { add(TIMES, "x"); out.back().tight = glued; }        // 3 x 4 and 3x4, not 3x -3
        else if (w == "plus") add(PLUS); else if (w == "minus") add(MINUS);
        else if (w == "times" || w == "mal") add(TIMES);
        else if (w == "multiplied") { skip("by"); add(TIMES); } else if (w == "multipliziert") { skip("mit"); add(TIMES); }
        else if (w == "divided") { skip("by"); add(OVER); } else if (w == "geteilt" || w == "dividiert") { skip("durch"); add(OVER); }
        else if (w == "durch" && value()) add(OVER);
        else if (w == "percent" || w == "prozent") add(PERCENT);
        else if (w == "of" || w == "von") {
            if (value() && out.back().kind != WORD) add(OF); else if (!out.empty() && out.back().kind == WORD && one_of(out.back().word, WORKS)) add(BAD); else add(STOP, w);
        }
        else if (one_of(w, " the der die das den dem des ") && !out.empty() && out.back().kind == OF) gap = true;
        else if (one_of(w, FILL)) gap = true;
        else if (w == "per" || w == "pro" || w == "je") add(PER);
        else if (w == "sqrt" && i < end && s[i] == '(') add(ROOT);
        else if (w == "than" || w == "als") add(BAD);
        else if (one_of(w, LINKS) && !(glued && w.size() == 1)) add(STOP, w);
        else add(WORD, w);
        if (!out.empty() && out.back().kind == WORD) out.back().tight = glued;
        return i;
    }
    size_t command(size_t i, const size_t end) {              // LaTeX
        const size_t from = i++;
        if (i >= end) { add(STOP); return i; }
        if (!ascii_letter(s[i])) {
            const char c = s[i++];
            if (c == ',' || c == ';' || c == '!' || c == ' ' || c == ':') gap = true;
            else if (c == '%') add(PERCENT); else if (c == '$') gap = true; else add(STOP);
            return i;
        }
        while (i < end && ascii_letter(s[i])) ++i;
        const std::string w = s.substr(from + 1, i - from - 1);
        if (w == "times" || w == "cdot" || w == "ast") add(TIMES); else if (w == "div") add(OVER); else if (w == "pi") pi();
        else if (w == "frac" || w == "dfrac" || w == "tfrac") {
            const size_t a = blanks(i, end), b = a < end && s[a] == '{' ? brace(a, end) : std::string::npos;
            const size_t c = b == std::string::npos ? b : blanks(b + 1, end), d = c != std::string::npos && c < end && s[c] == '{' ? brace(c, end) : std::string::npos;
            if (d == std::string::npos) { add(STOP); return i; }
            if (!out.empty() && out.back().kind == NUM && !gap) { add(BAD); return d + 1; }           // 2\\frac{1}{2}
            add(OPEN); add(OPEN); run(a + 1, b); add(SHUT); add(OVER); add(OPEN); run(c + 1, d); add(SHUT); add(SHUT); return d + 1;
        } else if (w == "sqrt") { if (i < end && s[i] == '[') add(BAD); else { add(ROOT); if (i < end && s[i] == '{') { add(OPEN); braces.push_back('o'); ++i; } } }
        else if (w == "text" || w == "mathrm" || w == "mathbf" || w == "textbf" || w == "mathit" || w == "boxed" || w == "operatorname") {
            gap = true; if (i < end && s[i] == '{') { const bool words = w != "boxed" && w != "mathbf"; braces.push_back(words ? 't' : ' '); text = text || words; ++i; }
        }
        else if (one_of(w, ENDS)) add(STOP);
        else if (w == "left" || w == "right" || w == "big" || w == "Big" || w == "bigl" || w == "bigr") gap = true;
        else add(BAD);                                         // \\ln, \\sum, \\binom, \\overline
        return i;
    }
    void pi() { Token t; t.kind = NUM; t.gap = gap; t.n.ok = true; t.n.value = 3.14159265358979323846264338327950288L; t.word = "pi"; gap = false; out.push_back(t); }
    size_t sign(size_t i, const size_t end) {
        const char c = s[i]; const size_t n = width(s, i); const std::string ch = s.substr(i, n);
        const bool before = i > 0 && !space(s, i - 1) && s[i - 1] != '\n', after = i + n < end && !space(s, i + n);
        auto op = [&](Kind k) { add(k); out.back().tight = before && after; return i + n; };
        if (c == '+') return op(PLUS);
        if (c == '-' || ch == "−" || ch == "–") {
            if (out.empty() && !after) { add(STOP, "-"); return i + n; }                                         // "- " at the start of a line is a bullet
            return op(MINUS);
        }
        if (c == '*') {
            const bool two = i + 1 < end && s[i + 1] == '*';
            if (two && before && i + 2 < end && digit(s[i + 2]) && value() && digit(s[i - 1])) { add(POW); return i + 2; }
            if (two) { gap = true; return i + 2; }                                                   // bold
            if (value()) return op(TIMES);
            if (!out.empty() && !after) { add(BAD); return i + 1; }                                   // a * 4: something in front that is no number
            gap = true; return i + 1;                                                                // italic, or a bullet
        }
        if (ch == "×" || ch == "·" || ch == "⋅" || ch == "∙" || ch == "•") { if (ch == "•" && !value()) { add(STOP); return i + n; } return op(TIMES); }
        if (ch == "÷") return op(OVER);
        if (c == '/') {
            if (i + 1 < end && s[i + 1] == '/') { add(STOP); return i + 2; }
            if (number_next(i + 1, end)) return op(OVER);
            add(PER); return i + 1;
        }
        if (c == ':') {
            if (!before && !after && value() && number_next(i + 1, end)) return op(OVER);              // 100 : 4
            add(STOP); return i + 1;
        }
        if ((c == '\'' || ch == "’" || ch == "′") && !out.empty() && before && (out.back().kind == WORD || (out.back().kind == STOP && letter(out.back().word, 0)))) {
            size_t j = i + n; while (j < end && letter(s, j)) j += letter(s, j);
            if (out.back().kind == WORD && (j == i + n || out.back().word == "?" || out.back().word.size() < 2)) { add(BAD); return j; }      // f'(2) = 7
            const std::string w = lower(s.substr(i + n, j - i - n)); if (w == "s" || w == "re" || w == "ll" || w == "ve" || w == "d" || w == "m" || w == "t") { add(STOP, w == "s" ? "is" : w); return j; }        // that's 24 × 35 = 840
        }
        if (c == '^') { add(POW); return i + 1; }
        if (c == '{') { const bool open = !out.empty() && out.back().kind == POW; if (open) add(OPEN); else gap = true; braces.push_back(open ? 'o' : ' '); return i + 1; }
        if (c == '}') {
            const char what = braces.empty() ? ' ' : braces.back(); if (!braces.empty()) braces.pop_back();
            if (what == 'o') add(SHUT); else gap = true;
            text = std::find(braces.begin(), braces.end(), 't') != braces.end(); return i + 1;
        }
        if (c == '(' || c == '[') { add(OPEN); return i + 1; }
        if (c == ')' || c == ']') {
            // "1) 25 × 3": the number of a point in a list
            if (c == ')' && !out.empty() && out.back().kind == NUM && (out.size() == 1 || out[out.size() - 2].kind == STOP)) { add(STOP); return i + 1; }
            add(SHUT); return i + 1;
        }
        if (c == '%') { add(PERCENT); return i + 1; }
        if (c == '!') { if (before && value() && out.back().kind != WORD) add(FACTORIAL); else add(STOP); return i + 1; }
        if (ch == "√") { add(ROOT); return i + n; }
        if (ch == "π") { pi(); return i + n; }
        if (ch == "€") { if (!out.empty() && out.back().kind == NUM) add(WORD, "€"); else gap = true; return i + n; }
        if (ch == "¢") { add(WORD, "¢"); return i + n; }
        if (c == '$' || ch == "£" || c == '&') { gap = true; return i + n; }
        if (ch == "°") {
            size_t j = i + n; while (j < end && letter(s, j)) j += letter(s, j);
            add(WORD, "°"); return j;
        }
        add(STOP, ch); return i + n;                                                                 // . , ; = ? " | < > …
    }
};

struct Value {
    bool ok = false, percent = false, percents = false, under = false, loose = false, of = false, cent = false, small = false, close = false, any_unit = false, mixed = false, summed = false;
    Real v = 0, slack = 0;                                    // percent: 20 %; percents: one of the numbers was one; under: below a fraction bar; close: "5m"
    std::map<double, int> dims[8];                            // for each family: size of the unit → how often it was multiplied (minus: divided)
    std::vector<std::string> things;                          // apples, shirts
};
inline bool clean(const Value &a) { for (const auto &d : a.dims) for (const auto &x : d) if (x.second) return false; return true; }
inline bool alike(const Value &a, const Value &b) {
    for (int f = 1; f < 8; ++f) {
        for (const auto &x : a.dims[f]) { const auto y = b.dims[f].find(x.first); if (x.second != (y == b.dims[f].end() ? 0 : y->second)) return false; }
        for (const auto &x : b.dims[f]) { const auto y = a.dims[f].find(x.first); if (x.second != (y == a.dims[f].end() ? 0 : y->second)) return false; }
    }
    return true;
}
inline std::string stem(std::string w) {                      // apples → appl, apple → appl
    for (const char *x : {"en", "es", "s", "n", "e"}) { const size_t k = std::strlen(x); if (w.size() > k + 2 && ends(w, w.size(), x)) { w.resize(w.size() - k); break; } }
    return w;
}

/** Works the value of the tokens from..to out. Every number may be a rounded one: `slack` says how far the value may lie from the exact one because of that. */
struct Parser {
    const std::vector<Token> *tokens = nullptr; size_t i = 0, end = 0; const std::vector<Real> *rounded = nullptr; const std::string *near = nullptr; char point = 0;
    int operators = 0, depth = 0; bool wide = false, binary = false, divided = false, tight_over = false, power_of = false, round = false, root = false, tail = false; Real last = 0; std::vector<Real> seen;      // wide: at least one operator with blanks, a word or a sign that is no hyphen
    Kind kind() const { return i < end ? (*tokens)[i].kind : STOP; }
    static Value bad() { return {}; }
    static void carry(Value &r, const Value &b) {
        r.percents = r.percents || b.percents; r.under = r.under || b.under; r.loose = r.loose || b.loose; r.of = r.of || b.of; r.cent = r.cent || b.cent; r.small = r.small || b.small; r.any_unit = r.any_unit || b.any_unit; r.mixed = r.mixed || b.mixed;
    }
    Value sum() {
        const bool top = ++depth == 1; if (depth > 24) return bad();
        Value a = product();
        while (a.ok && (kind() == PLUS || kind() == MINUS)) {
            const bool minus = kind() == MINUS; wide = wide || !(*tokens)[i].tight || !minus; binary = true; ++i; const int before = ++operators; Value b = product(); if (!b.ok) return bad();
            if (top) { tail = operators > before; last = b.v; }
            if (a.of || b.of) a.loose = true;                                                      // 10 % of the 400 + 1580
            if (b.percent && !a.percent) { a.v *= minus ? 1 - b.v : 1 + b.v; a.loose = a.percents = true; continue; }        // 100 + 19%
            if (a.percent != b.percent) return bad();
            if (!alike(a, b)) {
                if ((!clean(a) && !clean(b)) || a.cent || b.cent || a.small || b.small) return bad();        // 30 minutes + 1 hour, 2 + 50 cents, 5m + 3
                if (clean(a)) for (int f = 0; f < 8; ++f) a.dims[f] = b.dims[f];
            }
            if (a.things.empty()) a.things = b.things;                                              // 2 + 12 stickers
            else if (a.things != b.things && !b.things.empty()) { a.mixed = true; a.things.insert(a.things.end(), b.things.begin(), b.things.end()); }        // 2 apples + 3 pears
            a.v = minus ? a.v - b.v : a.v + b.v; a.slack += b.slack; carry(a, b); a.summed = true;
        }
        --depth; return a;
    }
    Value product() {
        Value a = power(); bool after_over = false;
        while (a.ok) {
            const Kind k = kind(), last = i > 0 ? (*tokens)[i - 1].kind : STOP; const bool over = k == OVER, times = k == TIMES || k == OF;
            if (k == OF && !a.percent && !(i >= 2 && (*tokens)[i - 2].kind == OVER)) return bad();
            const bool beside = !over && !times && (last == NUM || last == SHUT) && !(k == OPEN && (*tokens)[i].gap) && (k == OPEN || k == ROOT || (k == NUM && (*tokens)[i].word == "pi"));        // 5(3 + 2), 2π
            if (!over && !times && !beside) break;
            if (beside && after_over) return bad();                                                 // 15π / 6π
            after_over = over;
            if (over && !(*tokens)[i].tight && i + 3 < end && (*tokens)[i + 1].kind == NUM && (*tokens)[i + 2].kind == OVER && (*tokens)[i + 2].tight && (*tokens)[i + 3].kind == NUM) return bad();        // 25 / 1/3: which one first?
            if (over) { divided = true; tight_over = tight_over || (*tokens)[i].tight; }
            if (!beside) { wide = wide || !(*tokens)[i].tight; ++i; }
            ++operators; binary = true; Value b = power(); if (!b.ok || (over && b.v == 0)) return bad();
            if ((a.close != b.close) && !(a.any_unit && b.any_unit)) return bad();                  // 2h × 4: hours, or a variable?
            Value r = a; carry(r, b); r.of = r.of || k == OF; r.under = r.under || (over && b.percent); r.v = over ? a.v / b.v : a.v * b.v; r.percent = r.close = r.summed = false;
            r.slack = over ? std::fabs(a.slack / b.v) + std::fabs(a.v * b.slack / (b.v * b.v)) : std::fabs(a.slack * b.v) + std::fabs(b.slack * a.v);
            for (int f = 1; f < 8; ++f) for (const auto &x : b.dims[f]) r.dims[f][x.first] += over ? -x.second : x.second;
            r.things.insert(r.things.end(), b.things.begin(), b.things.end()); a = r;
        }
        return a;
    }
    Value power() {
        if (kind() == MINUS || kind() == PLUS) { const bool minus = kind() == MINUS; ++i; if (++depth > 24) return bad(); Value a = power(); --depth; if (minus) a.v = -a.v; return a; }
        Value a = atom();
        while (a.ok && kind() == POW) {
            ++i; ++operators; wide = binary = power_of = true; Value b;
            if (kind() == MINUS) { ++i; b = atom(); b.v = -b.v; } else b = atom();
            if (!b.ok || b.any_unit || b.v != std::floor(b.v) || std::fabs(b.v) > 64 || (a.v == 0 && b.v <= 0)) return bad();
            const Real base = a.v; a.v = std::pow(base, b.v); a.slack = std::fabs(b.v * std::pow(base, b.v - 1) * a.slack); a.percent = false;
            for (auto &d : a.dims) for (auto &x : d) x.second *= static_cast<int>(b.v);
        }
        return a;
    }
    /** Half a unit of the last place when this number is only the short form of a longer one. */
    Real rough(const Token &x) const {
        const Real half = .5L * std::pow(static_cast<Real>(10), -x.n.places), v = x.n.value;
        if (!x.word.empty()) return 0;
        for (const Real e : *rounded) if (std::fabs(e - v) < 1e-9L * std::max<Real>(1, v)) return half;
        if (!x.n.places || x.shown) return 0;
        if (x.n.places > 1) {
            for (const Real c : {3.14159265358979L, 2.71828182845905L, 1.4142135623731L, 1.73205080756888L}) if (v != c && std::fabs(v - c) <= half) return half;
            for (const int d : {3, 6}) { const Real c = std::floor(v * d + .5L) / d; if (std::fabs(v - c) > 1e-9L && std::fabs(v - c) <= half) return half; }        // 0.33 for a third
        }
        return shortened(*near, x.n, point) ? half : 0;
    }
    Value atom() {
        Value a;
        if (kind() == ROOT) {
            ++i; ++operators; wide = root = true; if (++depth > 24) return bad(); a = atom(); --depth; if (!a.ok || a.v < 0) return bad();
            const Real root = std::sqrt(a.v); a.slack = root > 0 ? a.slack / (2 * root) : 0; a.v = root; for (auto &d : a.dims) d.clear();
            return a;
        }
        if (kind() == OPEN) { ++i; a = sum(); if (!a.ok || kind() != SHUT) return bad(); ++i; }
        else if (kind() == NUM) { const Token &x = (*tokens)[i++]; a.ok = true; a.v = x.n.value; seen.push_back(a.v); a.slack = rough(x); round = round || x.word == "pi"; }
        else return bad();
        if (kind() == FACTORIAL) { ++i; ++operators; wide = true; if (a.v != std::floor(a.v) || a.v < 0 || a.v > 20) return bad(); Real f = 1; for (int k = 2; k <= static_cast<int>(a.v); ++k) f *= k; a.v = f; a.slack = 0; }
        if (kind() == PERCENT) { ++i; a.v /= 100; a.slack /= 100; a.percent = a.percents = true; }
        int direction = 1;
        for (int words = 0; kind() == WORD || kind() == PER; ++i) {
            if (kind() == PER) { direction = -1; if (i + 1 >= end || (*tokens)[i + 1].kind != WORD) return bad(); continue; }
            std::string w = (*tokens)[i].word; int e = 1; if (w.size() > 1 && (w.back() == '2' || w.back() == '3')) { e = w.back() - '0'; w.pop_back(); }
            if (++words > 4 || one_of(w, MANY) || one_of(w, WORKS)) return bad();
            const Unit *u = unit(w); const bool one = w.size() == 1;
            if (e == 1 && i + 1 < end && (*tokens)[i + 1].kind == POW) {
                if (!u || (u->family != LENGTH && w != "s") || i + 2 >= end || (*tokens)[i + 2].kind != NUM || ((*tokens)[i + 2].n.value != 2 && (*tokens)[i + 2].n.value != 3)) return bad();        // 4 W^2 = 100
                e = static_cast<int>((*tokens)[i + 2].n.value); i += 2;
            }
            if (!u && w.size() < 3 && w != "°") return bad();                                       // 5x, 6 ab
            if (u) { a.dims[u->family][u->size] += direction * e; if (u->family == MONEY && u->size < 1) a.cent = true; if (one && one_of(w, SMALL)) { a.small = true; if ((*tokens)[i].tight) a.close = true; } }
            else if (direction > 0) a.things.push_back(stem(w));
            a.any_unit = true;
        }
        return a;
    }
};

// ------------------------------------------------------------------ the number behind the equals sign
/** Is the number that begins at `at` the result of something? Returns the end of the sum in front of the equals sign, or npos. */
inline size_t sum_end(const std::string &s, size_t at, bool &about, bool &spoken) {
    about = spoken = false; size_t i = at;
    for (bool again = true; again && i > 0;) {
        again = false;
        static const char *const gaps[] = {" ", "\t", "\n", "\r", "\xC2\xA0", "\xE2\x80\xAF", "\xE2\x80\x89", "**", "*", "_", "\\$", "$", "€", "£", "\\,", "\\;", "\\!", "\\:", "\\quad", "\\boxed{", "\\mathbf{", "\\textbf{", "\\text{", "{", "&", "\\ "};
        for (const char *g : gaps) if (ends(s, i, g)) { i -= std::strlen(g); again = true; break; }
        if (again) continue;
        static const char *const words[] = {"approximately", "approx.", "approx", "about", "roughly", "around", "ca.", "circa", "etwa", "ungefähr", "rund", "nearly", "fast", "~", "exactly", "genau", "equal to", "gleich"};
        for (const char *w : words) if (ends(s, i, w) && !(ascii_letter(w[0]) && i > std::strlen(w) && (ascii_letter(s[i - std::strlen(w) - 1]) || s[i - std::strlen(w) - 1] == '\\'))) {
            i -= std::strlen(w); about = about || (std::strcmp(w, "exactly") != 0 && std::strcmp(w, "genau") != 0 && std::strcmp(w, "equal to") != 0 && std::strcmp(w, "gleich") != 0); again = true; break;
        }
    }
    if (ends(s, i, "=")) { --i; return i > 0 && std::strchr("=!<>:~", s[i - 1]) ? std::string::npos : i; }
    for (const char *w : {"≈", "≅", "≃", "\\approx", "\\simeq", "\\cong", "\\sim"}) if (ends(s, i, w)) { about = true; return i - std::strlen(w); }
    for (const char *w : {" is", " are", " equals", " gives", " makes", " ist", " sind", " ergibt", " ergeben", " macht", " gibt"}) if (ends(s, i, w)) { spoken = true; return i - std::strlen(w); }
    return std::string::npos;
}

struct Result { enum State { WAIT, SKIP, READY } state = SKIP; size_t end = 0; bool percent = false, cut = false, rest = false, bang = false, asked = false, glued = false; Real factor = 1; std::string word; };
/** What stands behind the number that began at `from`? WAIT: more text is needed. SKIP: it is a part of a longer sum. READY: the number is a result. */
inline Result behind(const std::string &s, size_t from, bool over) {
    Result r; r.end = number_end(s, from); size_t i = r.end; const size_t n = s.size();
    const auto skip = [&]() { r.state = Result::SKIP; return r; };
    const auto ready = [&]() { r.state = Result::READY; return r; };
    const auto more = [&]() { r.state = over || n - r.end > 60 ? Result::READY : Result::WAIT; return r; };
    const auto operand = [&](size_t j) { return digit(s[j]) || (s[j] == '.' && j + 1 < n && digit(s[j + 1])) || std::strchr("([$\\", s[j]) || starts(s, j, "€") || starts(s, j, "£") || starts(s, j, "√") || starts(s, j, "π"); };
    if (i >= n) return more();
    if ((s[i] == '.' || s[i] == ',') && i + 1 >= n) return more();                 // the end of the sentence, or decimals to come?
    if (starts(s, i, "...") || starts(s, i, "…")) { r.cut = true; return ready(); }
    if (s[i] == '.' && s[i + 1] == '.') { if (i + 2 >= n) return more(); r.cut = true; return ready(); }
    if (s[i] == ':' && i + 1 >= n) return more();
    if ((s[i] == '.' || s[i] == ',') && s[i + 1] == '\\') return skip();              // 1.\\overline{6}
    if (s[i] == '{' || s[i] == '\'' || (s[i] == ':' && digit(s[i + 1]))) return skip();             // 816{,}7 or 14:30
    if (s[i] == 'e' || s[i] == 'E') { if (i + 1 >= n) return more(); if (digit(s[i + 1]) || s[i + 1] == '-' || s[i + 1] == '+') return skip(); }        // 1.8e17
    size_t up = 0; if (raised(s, i, up) >= 0) return skip();
    if (s[i] == '!') { r.bang = true; return ready(); }
    if (starts(s, i, "\xE2\x81\xBF") || starts(s, i, "\xE2\x81\xBA") || starts(s, i, "\xE2\x81\xBB")) return skip();        // -2ⁿ
    bool first = true;
    for (int step = 0, words = 0; step < 24; ++step) {
        for (size_t b; i < n;) { if ((b = space(s, i))) i += b; else if (s[i] == '}' || s[i] == '{' || s[i] == '~') ++i; else break; }
        if (i >= n) return more();
        const char c = s[i]; const auto lead = static_cast<unsigned char>(c);
        if (lead >= 0xC0 && n - i < static_cast<size_t>(lead < 0xE0 ? 2 : lead < 0xF0 ? 3 : 4)) return more();
        const size_t w = width(s, i); const std::string ch = s.substr(i, w);
        if (c == '\\') {
            if (i + 1 >= n) return more();
            if (!ascii_letter(s[i + 1])) {
                if (std::strchr(",;! :$", s[i + 1])) { i += 2; continue; }
                if (s[i + 1] == '%') { r.percent = r.percent || first; first = false; i += 2; continue; }
                return ready();
            }
            size_t e = i + 1; while (e < n && ascii_letter(s[e])) ++e;
            if (e >= n && more().state == Result::WAIT) return r;
            const std::string name = s.substr(i + 1, e - i - 1);
            if (one_of(name, " text mathrm mathbf textbf mathit ")) { i = e; continue; }
            if (one_of(name, " ldots dots cdots dotsc ")) { r.cut = i == r.end; return ready(); }
            r.asked = one_of(name, " neq ne rightarrow Rightarrow implies ");
            return one_of(name, ENDS) || name == "right" ? ready() : skip();
        }
        if (c == '%') { r.percent = r.percent || first; first = false; ++i; continue; }
        if (!first && raised(s, i, up) >= 0) { i += up; continue; }                    // cm³
        if (c == '?' || ch == "≠" || ch == "→" || ch == "⇒") { r.asked = true; return ready(); }        // 1 + 9 = 16? No, 10 ≠ 16
        if (c == '*' && i + 1 >= n) return more();
        if (c == '*' && s[i + 1] == '*') { i += 2; continue; }
        if (c == '$') { ++i; continue; }
        if (c == '^') return skip();
        if (c == '+' || c == '-' || c == '*' || c == '/' || c == ':' || ch == "–" || ch == "−" || ch == "×" || ch == "÷" || ch == "·" || ch == "⋅" || ch == "∙" || ch == "•" || ch == "±") {        // a dash, "per week", or a sum that goes on?
            size_t j = i + w; for (size_t b; j < n && (b = space(s, j)); j += b) {}
            if (j >= n) return more();
            if (c == ':' && j == i + w) return ready();
            if (s[j] == '-' && j + 1 >= n && more().state == Result::WAIT) return r;
            if (operand(j) || (s[j] == '-' && !(c == '-' && j == i + 1))) return skip();
            if (!letter(s, j) || ch == "•") return ready();
            if (c == '/') {
                size_t k = j; while (k < n && letter(s, k)) k += letter(s, k);
                if (k >= n && more().state == Result::WAIT) return r;
                if (k - j < 3 && !unit(lower(s.substr(j, k - j)))) return skip();       // 10/EC
                i = j; first = false; continue;
            }
            if (c != '-' && ch != "–" && ch != "−" && c != ':') return skip();             // 30 + M
            const size_t k = j + letter(s, j); if (k >= n && more().state == Result::WAIT) return r;
            return letter(s, k) || lower(s.substr(j, k - j)) == "a" || lower(s.substr(j, k - j)) == "i" ? ready() : skip();        // a dash and a word, or - x
        }
        if (digit(c)) return first ? skip() : ready();                                // 3 3/4, 18 000
        if (ch == "√" || ch == "π") return skip();
        if (c == '(') {                                                                // 25 (π/2 - 1), 2 (mod 10), but also 75 (rounded)
            size_t j = i + 1; for (size_t b; j < n && (b = space(s, j)); j += b) {}
            if ((j + 4 > n) && more().state == Result::WAIT) return r;
            return i == r.end || j >= n || operand(j) || s[j] == '-' || lower(s.substr(j, 3)) == "mod" || (letter(s, j) && !letter(s, j + letter(s, j))) ? skip() : ready();
        }
        if (ch == "€" || ch == "£" || ch == "¢" || ch == "°") { if (first) r.word = ch; first = false; i += w; continue; }
        if (!letter(s, i)) return ready();
        const bool glued = i == r.end; size_t e = i; for (size_t l; e < n && (l = letter(s, e)); e += l) {}
        if (e >= n && more().state == Result::WAIT) return r;
        const std::string word = lower(s.substr(i, e - i));
        if (word == "x" || one_of(word, " times mal plus minus divided geteilt durch multiplied multipliziert ") || (one_of(word, WORKS) && word.size() < 5)) return skip();
        if (word == "a") { size_t j = e; for (size_t b; j < n && (b = space(s, j)); j += b) {} if (j + 2 >= n && more().state == Result::WAIT) return r; if (j >= n || j == e || !letter(s, j) || !letter(s, j + letter(s, j))) return skip(); }        // 7 a - 3
        if (word == "to" || word == "bis") { size_t j = e; for (size_t b; j < n && (b = space(s, j)); j += b) {} if (j >= n && more().state == Result::WAIT) return r; if (j < n && (operand(j) || s[j] == '-')) return skip(); }        // from -86,200 to 259,400
        if (word.size() == 1 && !unit(word) && word != "a" && word != "i" && !(first && (word == "r" || word == "k"))) return skip();             // 2 y, 24/Y
        if (first) {
            if (glued && !unit(word) && !one_of(word, MANY)) return skip();           // 5A
            r.rest = one_of(word, " r rest remainder "); r.percent = r.percent || one_of(word, " percent prozent ");
            if (one_of(word, " thousand tausend tsd k ")) r.factor = 1e3L; else if (one_of(word, " million millions mio millionen ")) r.factor = 1e6L;
            else if (one_of(word, " billion billions bn mrd milliarde milliarden ")) r.factor = 1e9L; else if (one_of(word, " dozen dutzend ")) r.factor = 12; else if (one_of(word, " hundred hundert ")) r.factor = 100;
            r.word = word; r.glued = glued; first = false;
        }
        if (one_of(word, LINKS) || ++words > 4) return ready();
        i = e;                                                                        // "= 240 students - 224 students" goes on behind the word
    }
    return ready();
}

inline std::string grouped(const std::string &digits, char g) {
    if (!g || digits.size() < 4) return digits;
    std::string out; for (size_t i = 0; i < digits.size(); ++i) { if (i && (digits.size() - i) % 3 == 0) out += g == ' ' ? std::string("\xE2\x80\xAF") : std::string(1, g); out += digits[i]; }
    return out;
}
/** v with `places` decimals, rounded half up. */
inline std::string written(Real v, int places, char point, char group) {
    v = std::fabs(v); const Real scale = std::pow(static_cast<Real>(10), places), scaled = v * scale;
    Real whole = std::floor(scaled + .5L + scaled * 1e-15L); std::string digits;
    if (whole == 0) digits = "0"; else while (whole >= 1 && digits.size() < 40) { const Real next = std::floor(whole / 10); digits.insert(digits.begin(), static_cast<char>('0' + static_cast<int>(whole - next * 10))); whole = next; }
    while (static_cast<int>(digits.size()) <= places) digits.insert(digits.begin(), '0');
    const std::string head = digits.substr(0, digits.size() - static_cast<size_t>(places));
    return grouped(head, group) + (places ? std::string(1, point ? point : '.') + digits.substr(digits.size() - static_cast<size_t>(places)) : "");
}
inline int exact_places(Real v) {                     // decimals after which the value ends, or -1
    for (int d = 0; d <= 9; ++d) { const Real x = std::fabs(v) * std::pow(static_cast<Real>(10), d); if (std::fabs(x - std::floor(x + .5L)) <= std::max<Real>(1, x) * 1e-13L) return d; }
    return -1;
}

/** What is known about the numbers of one answer. */
struct Notes { std::vector<Real> rounded; int checked = 0, corrected = 0; bool ready = false, off = false; };

/** The sum that ends where the text ends. `usable` = everything in it is understood for certain. */
struct Sum { bool usable = false, after = false; std::vector<Token> t; size_t i = 0; Value v; Parser read{}; };
inline Sum find_sum(const std::string &line, bool torn, bool spoken, char p, const std::string &near, const std::string &question, const std::vector<Real> &rounded) {
    Sum x; Lexer lex(line, p); lex.run(0, line.size()); x.t = std::move(lex.out); auto &t = x.t;
    size_t first = t.size(); while (first > 0 && t[first - 1].kind != STOP && t[first - 1].kind != BAD) --first;
    if (first > 0) {                                                                               // the text between a stop and the equals sign
        const Token &s = t[first - 1]; const Kind k = first > 1 ? t[first - 2].kind : STOP;
        if (s.kind == BAD || k == PLUS || k == MINUS || k == TIMES || k == OVER || k == POW || k == OPEN || k == ROOT || k == OF) return x;        // 1 + 2 + ... + 100
        if (s.word == "," && k == NUM && t[first - 2].n.value < 1000 && !(first > 2 && t[first - 3].word == "=") && first < t.size() && t[first].kind == NUM && t[first].gap && t[first].n.value >= 100 && t[first].n.value < 1000 && !t[first].n.places) return x;        // 14, 400 / 80
    } else if (torn) return x;
    for (auto &y : t) if (y.kind == NUM) y.shown = shown(question, y.n.value, p);
    size_t i = first; auto &v = x.v;
    for (; i < t.size(); ++i) {
        const Kind k = t[i].kind; if (k != NUM && k != OPEN && k != ROOT && k != MINUS) continue;
        x.read = Parser{}; x.read.tokens = &t; x.read.i = i; x.read.end = t.size(); x.read.rounded = &rounded; x.read.near = &near; x.read.point = p; v = x.read.sum();
        if (v.ok && x.read.i == t.size()) break;
    }
    x.after = first > 0 && t[first - 1].word == "=";
    if (i > 0 && i < t.size() && (one_of(t[i - 1].word, " if whether ob falls unless require requires ") || (t[i].kind == OPEN && t[i - 1].kind == WORD && lex.latex && t[i - 1].word.size() < 4))) return x;        // let us see if 13 × 34 = 286; abc(1/999 - 1/1000)
    for (size_t j = i; j < t.size(); ++j) if (t[j].kind == TIMES && t[j].tight && t[j].word == "x" && names_x(near)) return x;
    x.i = i; if (i >= t.size() || !x.read.operators || !std::isfinite(v.v) || std::fabs(v.v) >= 1e15L) return x;
    if (i > first) {                                                                               // what stands directly in front must not belong to it
        const Token &s = t[i - 1];
        if (s.kind != WORD || s.word == "?" || (t[i].kind == OPEN && !t[i].gap) || (t[i].kind == MINUS && (!t[i].gap || t[i + 1].gap)) || (i > first + 1 && t[i - 2].kind == NUM) ||
            s.word.size() < 3 || spoken || one_of(s.word, LABEL) || one_of(s.word, WORKS)) return x;
    } else if (first > 0) {
        const Token &s = t[first - 1]; const bool word = !s.word.empty() && letter(s.word, 0);
        if (one_of(s.word, " and und ")) {
            if (spoken && first > 1 && t[first - 2].kind != STOP) return x;                        // the sum of 3 × 4 and 2 × 5 is 22
            for (size_t j = 0; j + 1 < first; ++j) if (one_of(t[j].word, " between zwischen sum difference product ratio summe differenz unterschied produkt ")) return x;
            if (first > 1 && t[first - 2].kind == NUM && i + 2 < t.size() && t[i].kind == NUM && t[i + 1].kind == OVER && t[i + 2].kind == NUM && t[i].n.value < t[i + 2].n.value) return x;        // 1 and 1/4 cups
        }
        if (spoken && word && !one_of(s.word, BEGIN)) return x;                                    // the price for 3 × 4 boxes is 24 euros
    }
    if (spoken && (!x.read.wide || !x.read.binary)) return x;                                      // "the 4x4 is", "9/11 is", "between √6 and √9 is"
    for (size_t j = i; j < t.size(); ++j) if (t[j].kind == NUM && t[j].n.unclear && !t[j].shown && !groups(near, p == ',' ? '.' : ',')) x.v.loose = true;        // 4.879 in a German text
    x.usable = true; return x;
}

/** The number from..r.end stands behind an equals sign. Returns what has to stand there instead (with its sign), or "" when it is right or nobody can say.
 *  `begin` is set to the place where the replacement starts: a minus in front of the number belongs to it. */
inline std::string right(const std::string &s, size_t from, const Result &r, const std::string &question, Notes &m, size_t &begin) {
    begin = from; const std::string own = s.substr(from, r.end - from); bool negative = false, dash = false;
    if (from > 0 && s[from - 1] == '-') { negative = true; begin = from - 1; } else if (ends(s, from, "−")) { negative = dash = true; begin = from - 3; }
    bool about = false, spoken = false; const size_t e = sum_end(s, begin, about, spoken);
    if (e == std::string::npos || e == 0) return "";
    if (spoken && one_of(r.word, " more less fewer greater smaller higher lower times larger bigger different of mehr weniger größer kleiner höher mal ")) return "";        // 5 + 3 is 2 more than 6
    // The sum in front of the sign: at most this line and 400 bytes back.
    size_t to = e; while (to > 0 && (space(s, to - 1) || s[to - 1] == '\n' || s[to - 1] == '&' || s[to - 1] == '\\')) --to;
    size_t a = to; while (a > 0 && to - a < 400 && s[a - 1] != '\n') --a;
    const bool torn = a > 0 && s[a - 1] != '\n'; while (a < to && (static_cast<unsigned char>(s[a]) & 0xC0) == 0x80) ++a;
    const size_t back = a > 1500 ? a - 1500 : 0; const std::string line = s.substr(a, to - a), near = s.substr(back, r.end - back) + "\n" + question;
    // Her decimal mark: the nearest text that shows one decides (she thinks in English and answers in German), then the language.
    const std::string close = s.substr(to > 500 ? to - 500 : 0, to > 500 ? 500 : to); char tone = tongue(close); if (!tone) tone = tongue(near); const bool english = tone != 'd';
    char p = decimal_mark(line + " = " + own, english); if (!p) p = decimal_mark(close, english); if (!p) p = decimal_mark(near, english);
    if (!p && tone) p = english ? '.' : ',';
    if (p == 'b') p = '\0';
    const Sum sum = find_sum(line, torn, spoken, p, near, question, m.rounded); if (!sum.usable) return "";
    ++m.checked;
    // ---- does her number fit?
    const Number w = read_number(own, p); if (!w.ok) return "";
    const auto fits = [&](const Number &x, Real target, Real slack) {
        const Real mine = (negative ? -x.value : x.value) * r.factor, step = std::pow(static_cast<Real>(10), -x.places) * r.factor; Real room = .5L * step, zeros = 1;
        if (!x.places) for (Real y = x.value; y >= 10 && std::fabs(std::fmod(y, 10)) < .5L && zeros < 1e9L; y /= 10) zeros *= 10;
        if (about || r.cut) room = x.places ? step : std::max(step, .5L * zeros); else if (zeros >= 1000) room = std::max(room, std::min(.5L * zeros, std::fabs(target) * 1e-4L));        // 7 × 38,571 = 270,000
        return std::fabs(mine - target) <= room * (1 + 1e-9L) + slack + std::fabs(target) * 1e-12L;
    };
    const auto ways = [&](const Value &v) { std::vector<Real> f{1}; if (r.percent || v.percents) f.push_back(100); if (v.under) f.push_back(.01L); return f; };
    const Value &v = sum.v; const auto &t = sum.t; const size_t i = sum.i;
    for (const Real f : ways(v)) if (fits(w, v.v * f, v.slack * f)) { if (about || std::fabs((negative ? -w.value : w.value) - v.v * f) > std::fabs(v.v) * 1e-12L) m.rounded.push_back(w.value); return ""; }
    // With the other decimal mark it may be right.
    for (const char q : {'.', ','}) if (q != p) {
        const Number x = read_number(own, q); if (!x.ok) continue;
        const Sum other = find_sum(line, torn, spoken, q, near, question, m.rounded); if (!other.usable) continue;
        for (const Real f : ways(other.v)) if (fits(x, other.v.v * f, other.v.slack * f) || fits(x, v.v * f, v.slack * f)) return "";
    }
    // ---- what the check does not understand stays
    const Unit *u = unit(r.word); const bool linked = r.word.empty() || one_of(r.word, LINKS) || one_of(r.word, " per pro je each ") || r.percent;
    if (v.loose || v.mixed || r.rest || r.factor != 1 || r.cut || r.bang || r.asked || (v.small && r.word.empty())) return "";
    if (s[to - 1] == '}' && s.find('{', e) < from) return "";                                      // {3 + 8, 1 + 8} = {11, 9}
    if (u && r.glued && r.word.size() == 1 && v.dims[u->family].empty()) return "";                 // 980 - 230 = 10t
    if (!sum.read.binary && std::fabs(w.value - std::fabs(v.v)) > .2L * std::fabs(v.v)) return "";   // "the exponent of 5 in 3! = 0", "√13 = 5, which is not true"
    if (sum.read.root && !about && !w.places && exact_places(v.v) != 0) return "";                  // 4 + 10√2 = 11: an equation
    if (((t[i].kind == MINUS && t[i + 1].gap) || (i > 0 && t[i - 1].kind == STOP && t[i - 1].word == "-")) && fits(w, -v.v, v.slack)) return "";                    // minus 0.1 × 15.1 = 1.51
    if (std::fabs(v.v) < 1e-6L || w.value == 0) return "";                                         // "= 0" is an equation
    if (sum.after && sum.read.tail && fits(w, sum.read.last, 0)) return "";                         // 1680 × 200 = 336,000 minus 1680 × 6 = 10,080
    if (one_of(r.word, " degrees degree grad ° ") && std::fabs(std::fmod(std::fabs(v.v - w.value), 360)) < 1e-9L) return "";        // 270 + 90 = 0 degrees
    size_t link = line.size();
    for (int k = 0; k < 4 && link && (link = line.rfind('=', link - 1)) != std::string::npos; ++k) {  // 263,000 × 263,000 = 263² × 100,000,000 = 69,169,000,000: the first part says the same
        const Sum other = find_sum(line.substr(0, link), torn, false, p, near, question, m.rounded); if (other.usable && other.read.binary && fits(w, other.v.v, other.v.slack)) return "";
    }
    if (sum.read.round && !about && !w.places) return "";                                          // π² = 1: an equation
    if (sum.read.divided && !w.places && !negative && std::fabs(w.value - v.v) < 1) return "";      // 17 / 3 = 5 whole ones
    if (r.end < s.size() && s[r.end] == '!' && w.value <= 20 && !w.places) { Real f = 1; for (int k = 2; k <= static_cast<int>(w.value); ++k) f *= k; if (std::fabs(f - v.v) < .5L) return ""; }        // 24 = 4!
    if (v.v < 0 && !negative) {                                                                    // 2020 - 2024 = 4 years, pages 5-7 = 3 pages
        const bool same = fits(w, -v.v, v.slack);
        for (size_t j = i; j < t.size(); ++j) if ((t[j].kind == MINUS && t[j].tight) || (same && t[j].kind == NUM && t[j].n.value >= 1000 && t[j].n.value <= 2100)) return "";
        if (same && u && u->family == TIME) return "";
    }
    if (u && u->family == TIME) {
        for (const Real round : {12.L, 24.L}) if (std::fabs(std::fabs(v.v - w.value) - round) < 1e-9L || std::fabs(std::fabs(v.v) + w.value - round) < 1e-9L) return "";
        if (v.v > 0 && std::floor(v.v) == w.value) return "";                                      // from 22 to 6: 8 hours; 2 hours 50 minutes
        if (sum.read.tight_over && sum.read.operators > 2 && v.dims[TIME].empty()) return "";      // 12/25 - 12/20 = 5 days
    }
    bool known = false; for (int f = 1; f < 8; ++f) { int kinds = 0; for (const auto &x : v.dims[f]) if (x.second) ++kinds; if (kinds > 1) return ""; if (kinds) known = true; }
    if (v.cent != (u && u->family == MONEY && u->size < 1) && !(!v.cent && w.value > .5L * std::fabs(v.v) && w.value < 2 * std::fabs(v.v))) return "";        // 2 × 0.75 = 150 cents, but 12 × 10 = 140 cents
    if (u && known && v.dims[u->family].empty()) return "";                                        // 5 km + 3 km = 40 minutes
    if (v.summed && !linked && ((known && !u) || (!v.things.empty() && stem(r.word) != v.things[0]))) return "";        // 3 shirts + 5 shirts = 160 euros
    if (v.summed && linked && !v.things.empty()) return "";
    if (spoken && !linked && !v.things.empty() && stem(r.word) != v.things.back()) return "";
    if (u) for (const auto &x : v.dims[u->family]) if (x.second && x.first != u->size) {            // minutes in front, hours behind
        const Real rate = std::pow(static_cast<Real>(x.first) / static_cast<Real>(u->size), x.second);
        if (fits(w, v.v * rate, v.slack * std::fabs(rate))) return "";
        if (std::none_of(sum.read.seen.begin(), sum.read.seen.end(), [&](Real y) { return std::fabs(y - rate) < 1e-6L * rate || std::fabs(y * rate - 1) < 1e-6L; })) return "";
    }
    if (sum.read.operators == 1 && v.any_unit && sum.read.divided && sum.read.tight_over && !r.word.empty() && !(u && known)) return "";        // 3/4 cup = 12 spoons
    const std::string all = lower(s.substr(a > 400 ? a - 400 : 0, r.end + 40 - (a > 400 ? a - 400 : 0)) + " " + question), wide = lower(near);
    for (const char *x : {"base ", "basis ", "base_", "base-"}) for (size_t q = 0; (q = all.find(x, q)) != std::string::npos; q += 5) if (q + std::strlen(x) < all.size() && digit(all[q + std::strlen(x)])) return "";        // in base 2
    const auto says = [](const std::string &where, std::initializer_list<const char *> words) { return std::any_of(words.begin(), words.end(), [&](const char *x) { return where.find(x) != std::string::npos; }); };
    for (const Real f : {1e3L, 1e6L, 1e9L}) if (w.value > .5L * std::fabs(v.v) * f && w.value < 2 * std::fabs(v.v) * f && std::fmod(w.value, f) == 0 && says(wide, {"thousand", "tausend", "million", "milli", "mio", "billion", "mrd", "tsd"})) return "";        // 5 thousand a day: 5 * 3 = 15,000
    // Another number system or an operation of its own: the sum may be right in its own way.
    if (says(all, {"binary", "gf(", "binär", "hexadec", "octal", "oktal", "modulo", "mod ", "mod}", "(odd)", "(even)", "parity", "(gerade", "(ungerade", "number base", "zahlensystem", "o'clock", "clock arith", "uhrzeit", "xor", "bitwise", "string", "concat"}) || says(lower(question), {"defined", "definiert", " operation", "verknüpfung"})) return "";
    if (!w.places && !v.slack && v.v > w.value && w.value >= 0 && v.v < 1e15L && std::floor(v.v) == v.v && (sum.read.power_of || says(all, {"remainder", "last digit", "last two", "last three", "rest ", "letzte"}))) {        // 2^33 = 592 when only the last digits count
        const Real f = std::pow(static_cast<Real>(10), static_cast<Real>(std::count_if(own.begin(), own.end(), digit))); if (std::fmod(v.v, f) == w.value) return "";
    }
    // Somebody else's sum, quoted: the question says the same number.
    for (size_t q = 0; (q = question.find(own, q)) != std::string::npos; ++q) { bool x, y; if ((!q || !digit(question[q - 1])) && !(q + own.size() < question.size() && digit(question[q + own.size()])) && sum_end(question, q, x, y) != std::string::npos) return ""; }
    // ---- the right number, written like hers
    const Real mine = std::max<Real>(w.value, 1e-9L); Real x = v.v; if (x != 0) for (const Real f : ways(v)) if (std::fabs(std::log(mine / std::fabs(v.v * f))) < std::fabs(std::log(mine / std::fabs(x)))) x = v.v * f;
    const int whole = exact_places(x); int places = w.places; char point = w.point, group = w.group;
    if (w.unclear) { if (std::fabs(x) >= 1000 && whole == 0) { group = w.point ? w.point : w.group; point = 0; places = 0; } else if (!w.point) { point = w.group; group = 0; places = 3; } }
    if (std::fabs(x) < 1 && whole > places && whole <= 4) places = whole;
    if (whole == 0) { if (places != 2) places = 0; }
    else if (places == 0) places = whole > 0 && whole <= 4 ? whole : 2;
    else if (whole > 0 && places > whole && places != 2) places = whole;
    while (places < 9 && std::fabs(x) > 0 && std::fabs(x) * std::pow(static_cast<Real>(10), places) < (w.places < 2 ? 99.5L : 9.95L) && places < (whole >= 0 ? whole : 9)) ++places;        // two or three digits that count
    if (places > 6 && whole < 0 && std::fabs(x) >= .001L) places = 4;
    if (p) point = p;
    if (!point) for (size_t j = i; j < t.size() && !point; ++j) if (t[j].kind == NUM && !t[j].n.unclear) point = t[j].n.point;
    if (!point) point = group == '.' ? ',' : '.';
    if (!group || group == point) { group = 0; for (size_t j = i; j < t.size() && !group; ++j) if (t[j].kind == NUM && t[j].n.group != point) group = t[j].n.group; }
    const std::string number = written(x, places, point, group);
    const auto digits = [](const std::string &y) { std::string d; for (char c : y) if (digit(c)) d += c; return d; };
    if (digits(number) == digits(own) && negative == (x < 0) && (w.unclear || !w.places)) return "";        // only the marks differ
    ++m.corrected; if (whole < 0 || whole > places) m.rounded.push_back(read_number(number, point).value);
    return (x < 0 && number.find_first_not_of("0.,") != std::string::npos ? dash || line.find("−") != std::string::npos ? std::string("−") : std::string("-") : std::string()) + number;
}

/** Inside a block of program code? */
inline bool in_code(const std::string &s) { size_t n = 0; for (size_t i = 0; (i = s.find("```", i)) != std::string::npos; i += 3) ++n; return n % 2; }

/** The first byte of a result that begins in the text from `fresh` on, or npos. */
inline size_t begins(const std::string &s, size_t fresh) {
    for (size_t i = fresh; i < s.size(); ++i) {
        if (!digit(s[i]) || (i > 0 && (digit(s[i - 1]) || s[i - 1] == '.' || s[i - 1] == ','))) continue;
        bool about, spoken; const size_t sign = i > 0 && s[i - 1] == '-' ? i - 1 : ends(s, i, "−") ? i - 3 : i;
        if (sum_end(s, sign, about, spoken) != std::string::npos) return i;
    }
    return std::string::npos;
}

/** Before an answer: a question with several "wrong" sums is a riddle with its own rules (2 + 3 = 10, 8 + 4 = 96), so nothing in the answer is checked. */
inline void prepare(Notes &m, const std::string &question) {
    if (m.ready) return;
    m.ready = true; Notes own; int wrong = 0; const std::string none;
    for (size_t at = 0; wrong < 2 && (at = begins(question, at)) != std::string::npos;) {
        const Result r = behind(question, at, true); size_t begin; if (r.state == Result::READY && !right(question, at, r, none, own, begin).empty()) ++wrong;
        at = std::max(r.end, at + 1);
    }
    m.off = wrong > 1;
}
}  // namespace reckon
