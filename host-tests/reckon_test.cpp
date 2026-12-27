// The calculator in her writing (app/src/main/cpp/reckon.h) without a model: sums it must repair, and sums it must leave alone.
#include "../app/src/main/cpp/reckon.h"
#include <iostream>
#include <string>
static int passed = 0, failed = 0;
/** Writes `text` letter by letter, as the engine does it with words, and repairs every wrong result on the way. */
static std::string write(const std::string &text, const std::string &question, reckon::Notes &m) {
    using namespace reckon; prepare(m, question); if (m.off) return text; std::string out; size_t number = std::string::npos;
    for (size_t i = 0; i <= text.size();) {
        const bool over = i == text.size(); const size_t n = over ? 0 : width(text, i); const size_t fresh = out.size(); out += text.substr(i, n); i += n ? n : 1;
        if (number == std::string::npos && !over && !in_code(out)) number = begins(out, fresh);
        if (number == std::string::npos) continue;
        const Result r = behind(out, number, over); if (r.state == Result::WAIT) continue;
        if (r.state == Result::READY) { size_t begin; const std::string x = right(out, number, r, question, m, begin); if (!x.empty()) { out = out.substr(0, begin) + x + out.substr(r.end); } }
        number = std::string::npos;
    }
    return out;
}
static void is(const std::string &text, const std::string &want, const std::string &question = "") {
    reckon::Notes m; const std::string got = write(text, question, m);
    if (got == want) { ++passed; return; }
    ++failed; std::cout << "FAIL " << text << "\n  got  " << got << "\n  want " << want << "\n";
}
static void same(const std::string &text, const std::string &question = "") { is(text, text, question); }
int main() {
    // ---- the wrong answers that were the reason
    is("24,89 \\, \\text{Euro} \\times 35 = 870,15 \\, \\text{Euro}", "24,89 \\, \\text{Euro} \\times 35 = 871,15 \\, \\text{Euro}", "Ich verdiene 24,89 Euro in der Stunde und arbeite 35 Stunden in der Woche.");
    is("25.13 \\, \\text{euros/hour} \\times 32.5 \\, \\text{hours/week} = 816.025 \\, \\text{euros/week}", "25.13 \\, \\text{euros/hour} \\times 32.5 \\, \\text{hours/week} = 816.725 \\, \\text{euros/week}", "I earn 25.13 euros an hour and work 32.5 hours a week.");
    is("$$\n126x \\geq 2171 - 191 = 2080\n$$", "$$\n126x \\geq 2171 - 191 = 1980\n$$", "I have 191 euros. After how many months do I have 2171 euros?");
    is("4188 \\, \\text{kWh} \\times 0,37 \\, \\text{Euro/kWh} = 1548,56 \\, \\text{Euro}", "4188 \\, \\text{kWh} \\times 0,37 \\, \\text{Euro/kWh} = 1549,56 \\, \\text{Euro}", "4188 kWh, 0,37 Euro, 13,63 Euro");
    is("\\frac{554}{100} \\times 8.6 = 4.894 \\text{ liters}", "\\frac{554}{100} \\times 8.6 = 47.644 \\text{ liters}", "8.6 litres per 100 km. 554 km");
    is("775 km × (1 Liter / 15,873 km) ≈ 4,879 Liter", "775 km × (1 Liter / 15,873 km) ≈ 48,825 Liter", "Mein Auto braucht 6,3 Liter auf 100 km. Ein Liter kostet 1,64 Euro. Was kostet der Sprit für 775 km?");
    // ---- plain sums, both ways to write numbers
    is("5 + 3 = 9.", "5 + 3 = 8.");  is("17 × 23 = 401", "17 × 23 = 391"); is("17 x 23 = 401.", "17 x 23 = 391."); is("2 * 3 * 4 = 25", "2 * 3 * 4 = 24"); is("100 / 8 = 11", "100 / 8 = 12.5"); is("100 ÷ 8 = 13,5 Euro", "100 ÷ 8 = 12,5 Euro");
    is("7 × 24 × 60 = 10,800 minutes", "7 × 24 × 60 = 10,080 minutes"); is("1.250,50 + 2.000,25 = 3.350,75 €", "1.250,50 + 2.000,25 = 3.250,75 €"); is("1,250.50 + 2,000.25 = 3,350.75", "1,250.50 + 2,000.25 = 3,250.75");
    is("= 5 + 3 = **9** apples", "= 5 + 3 = **8** apples"); is("5 plus 3 is 9.", "5 plus 3 is 8."); is("12 mal 12 ist 124.", "12 mal 12 ist 144."); is("15% of 230 is 35.5.", "15% of 230 is 34.5."); is("20 % von 350 = 75", "20 % von 350 = 70");
    is("(3 + 4) × 2 = 11", "(3 + 4) × 2 = 14"); is("3 + 4 × 2 = 14", "3 + 4 × 2 = 11"); is("5² + 3² = 36", "5² + 3² = 34"); is("2^10 = 1000", "2^10 = 1024"); is("√144 = 14", "√144 = 12"); is("√50 ≈ 7.7", "√50 ≈ 7.07"); is("\\sqrt{50} \\approx 7.17", "\\sqrt{50} \\approx 7.07");
    is("10 - 12 = 2", "10 - 12 = -2"); is("10 − 12 = −3", "10 − 12 = −2"); is("−5 + 3 = 2", "−5 + 3 = −2"); is("3 - 5 = -3", "3 - 5 = -2"); is("5! = 125.", "5! = 120.");
    is("1. 25 × 3 = 85", "1. 25 × 3 = 75"); is("2) 25 × 3 = 85", "2) 25 × 3 = 75"); is("- 25 × 3 = 85", "- 25 × 3 = 75"); is("* 25 × 3 = 85", "* 25 × 3 = 75"); is("Step 2: 25 × 3 = 85", "Step 2: 25 × 3 = 75"); is("So the total is 25 × 3 = 85 euros.", "So the total is 25 × 3 = 75 euros.");
    is("π × 5² ≈ 79.54 cm²", "π × 5² ≈ 78.54 cm²"); is("126*10=1260, 126*5=640, so 1260+630=1890", "126*10=1260, 126*5=630, so 1260+630=1890"); is("1549.56 euros + 163.56 euros = 1712.12 euros", "1549.56 euros + 163.56 euros = 1713.12 euros");
    is("340 km ÷ 120 km/h = 2.38 hours", "340 km ÷ 120 km/h = 2.83 hours"); is("3 kg × 2.40 euros/kg = 7.40 euros", "3 kg × 2.40 euros/kg = 7.20 euros"); is("$25.13 × 32.5 = $816.03", "$25.13 × 32.5 = $816.73", "25.13 and 32.5"); is("€5 + €3 = €9", "€5 + €3 = €8");
    is("5.54 × 8.6 = 46.644, then", "5.54 × 8.6 = 47.644, then", "5.54 8.6"); is("1000 × (1 + 0.05)^10 = 1728.89", "1000 × (1 + 0.05)^10 = 1628.89", "1000 0.05"); is("100 : 4 = 24", "100 : 4 = 25"); is("8 / 2 = 5", "8 / 2 = 4"); is("0.1 + 0.2 = 0.4", "0.1 + 0.2 = 0.3");
    is("3 + 4 = 8 and 5 × 5 = 26", "3 + 4 = 7 and 5 × 5 = 25"); is("9 × 7 = 64\n8 × 7 = 56\n", "9 × 7 = 63\n8 × 7 = 56\n"); is("250 × 0.15 = 35.5", "250 × 0.15 = 37.5"); is("25 ÷ 80 = 32.25%", "25 ÷ 80 = 31.25%"); is("19.99 × 3 = 59.79", "19.99 × 3 = 59.97");
    is("12 ÷ 7 = 1.8", "12 ÷ 7 = 1.71"); is("2 hours × 60 minutes/hour = 110 minutes", "2 hours × 60 minutes/hour = 120 minutes"); is("2.5 hours × 60 = 140 minutes", "2.5 hours × 60 = 150 minutes"); is("Total: 12 + 15 + 18 + 22 = 77", "Total: 12 + 15 + 18 + 22 = 67");
    is("150.00 + 25.50 = 176.50", "150.00 + 25.50 = 175.50"); is("44.10 - 0.10 = 43.00", "44.10 - 0.10 = 44.00"); is("1/3 + 1/3 = 0.76", "1/3 + 1/3 = 0.67"); is("0.05 × 0.03 = 0.02", "0.05 × 0.03 = 0.0015"); is("999 × 999 = 998,991", "999 × 999 = 998,001");
    // ---- right ones, and right in another way
    for (const char *t : {"5 + 3 = 8", "100/7 = 14.29", "100/7 ≈ 14.3", "100/7 ≈ 14", "100 / 7 = 14.2857…", "2/3 = 0.666...", "2/3 ≈ 0.66", "7 × 24 × 60 = 10,080", "7 × 24 × 60 = 10.080", "1/2 = 50%", "3/4 = 75 percent", "1/2 = 2/4", "12 × 15 = 12 × 10 + 12 × 5 = 120 + 60 = 180",
        "554/100 × 8.6 = 5.54 × 8.6 = 47.644", "17 ÷ 5 = 3 R 2", "19 ÷ 5 = 3 remainder 4", "19 / 5 = 3 Rest 4", "30 minutes × 3 = 1.5 hours", "30 min × 3 = 1 hour 30 minutes", "0.5 hours × 60 = 30 minutes", "250 g × 4 = 1 kg", "30 cents × 5 = 1.50 euros", "30 cents × 5 = $1.50", "$0.30 × 5 = 150 cents",
        "2000 W × 5 h = 10 kWh", "1500 × 2000 = 3 million", "100 + 19% = 119", "100 - 20% = 80", "50% + 20% = 70%", "15% × 200 = 30", "10^-3 = 0.001", "(−3)² = 9", "2 × (3 + 4) = 14", "5(3 + 2) = 25", "120 km/h × 30 minutes = 60 km", "8 km + 500 m = 8.5 km", "30 minutes + 1 hour = 90 minutes",
        "That are 47.644 litres, about 47.64. And 47.64 × 1.64 = 78.14", "3/4 cup = 12 tablespoons", "3/4 cup = 180 ml", "1/2 hour = 30 minutes", "10 / 3 = 3 1/3", "15 / 4 = 3 3/4", "4 × 4 = 16.", "100 m / 9.58 s = 10.44 m/s", "100 m / 9.58 s = 37.58 km/h", "554 × 1.64 ≈ 900", "47,960 ≈ 48,000", "20 × 2,399 ≈ 48,000"}) same(t);
    // ---- no sums, or sums with something in them that only she knows
    for (const char *t : {"3x - 3 = 12", "2x + 5 = 11", "5m + 3 = 18", "2h × 4 = 24", "x = 5", "2x × 3x = 6x²", "a + 3 = 12", "f(3) + 2 = 12", "sin(30) = 0.5", "sin(30) × 2 = 1", "log(100) + 1 = 3", "14:30 + 2:45 = 17:15", "9-17 = 8 hours", "Pages 5-7 = 3 pages", "7 + 5 = 2 (mod 10)", "In base 8: 7 + 5 = 14",
        "binary: 1010 + 0110 = 10000", "1 + 2 + ... + 100 = 5050", "1 + 2 + … + 100 = 5050", "10 choose 3 = 120", "17 % 5 = 2", "17 // 5 = 3", "\"1\" + \"1\" = \"11\"", "The 9/11 is 20 years ago", "24/7 is 3 words", "A 4x4 is 1 kind of car", "1920x1080 is 2 megapixels", "COVID-19 is 1 of them", "12/24 is 1 day", "2 H2 + O2 = 2 H2O",
        "C(5,2) = 10", "3 dozen × 2 = 72 eggs", "1.2.3 + 1 = 4", "0171 + 5 = 3", "12.05.2024 - 1 = 11", "5 x = 20", "if (a == 5 * 3) b = 2", "5 * 3 == 16", "5 * 3 != 16", "x >= 5 * 3 = 2 + 1", "2 + 50 cents = 2.50", "E = 2 × (3×10^8)^2 = 1.8e17", "E = 2 × (3×10^8)^2 = 1.8 × 10^17", "2 + 3 = 5x", "1 + 1 = 3 × 1", "n! / 2 = 12", "3 + 5y = 18", "6 ab + 3 = 12"}) same(t);
    for (const char *t : {"So, 8/3 = 24/Y.", "3*30 = 30 + M trees.", "38 -32 = 32 + x – 32", "22 - 16 = 16 - x", "50 € × (1 − 0.20) = 50 € × 0.80 = 40 €", "It loses 5 thousand dollars a day, so 5 * 3 = $15,000.", "3x -3 = 12", "2h + 3h = 20", "2 apples + 3 bananas = 11 euros", "2 shirts + 5 = 45", "3 apples + 5 apples = 16 euros", "12/25 - 12/20 = 5 days", "31.12. - 28.11. = 33 days",
        "From 22 to 6: 22 - 6 = 8 hours", "2020 - 2024 = 4 years", "The price for 3 × 4 boxes is 24 euros", "3 more than 5 + 2 = 10", "half of 30 + 5 = 20", "twice 5 + 3 = 16", "on day 1 * 2 = 20 pages", "1 and 1/4 cup + 1/4 cup = 1.5 cups", "1/4 cup + 1 and 1/4 cup = 1.5 cups", "17/3 = 5 loads", "25 / 1/3 = 75", "14, 400 / 80 = 180 pages",
        "5 + 3 is 2 more than 6", "24 hours in a day - 4 hours cleaning = 20 hours", "10% of the $400 + $1580 = $1980", "4 W^2 = 100", "(2/3)* original amount = 192", "18+6*t=48", "4 pounds - 6 ounces = 58 ounces", "2\\frac{1}{2} + 1 = 3.5", "9 / 21 * 100% = 42.857", "1.2 x 100% = 120 inches", ".8 + . 84 + .82 = 2.46", "600 x 30 = 18 000 watts", "2x(3 + 1) = 8"}) same(t);
    for (const char *t : {"\\(\\mathrm{C}_3^2 = 3\\)", "log₂(4^8) = 8 log₂(4)", "\\ln(2^{18}) = 18 \\ln 2", "\\frac{5}{3} + \\frac{24}{5} \\approx 1.\\overline{6} + 4.8", "(1 - 0)/(0 - 4) = 1/-4", "20(1) + 4 = 4! ", "S = 2^15 = 32,768.", "2^12 = 4,096", "15 \\div 9 = 1.666\\ldots", "7 * 38,571 = 270,000 miles", "0.6 \\pi^2 - \\pi + 0.4 = 0",
        "A = 25 ( π/2 - 1 ) = 25 ( π/2 - 1 )", "The last three digits: 2^33 = 592", "(0.0001)^4 = 0.0000000000000001", "(0.0001)^4 = 0.00000000000001", "between √6 and √9 is approximately 0.551", "The sum of 3 × 4 and 2 × 5 is 22.", "The difference between 5 × 3 and 4 × 2 = 7", "90/40 = 10/EC", "b (3 + 2) = 10"}) same(t);
    for (const char *t : {"Check 1² + 3² = 4² → 1 + 9 = 16 → 10 ≠ 16", "Is it a triple? 5 + 8 = 1? No, 13 ≠ 1", "This gives \\( \\sqrt{13} = 5 \\), which is not true", "Exponent of 5 in 3! = 0.", "A[7][7]=0", "17000 * [(1.3)^2 - 1] = 17000 * [1.69 - 1]", "λ + 2λ - 1 - 8 = 0", "a\\sqrt{2} = 4", "B = {0 - 3, 2*0 - 1, 0² + 1} = {-3, -1, 1}",
        "The range is (-86,400 + 200) to (259,200 + 200) = -86,200 to 259,400.", "24 cm³ : 75 marbles = 72 cm³ : x marbles", "Triples: 1+1+3=5,1+3+3=7,1+1+3=5", "1+1+0=0 (even), 1+1+1=1 (odd)", "Area: |4| * 1/2 = 2", "a * (-2)^4 = -2", "22(1) = 3!", "15π / 6π = 2.5 laps", "-a² + 5 a - 1 - 5 = 0", "7' = a * 7 - 3 = 7 a - 3", "2ⁿ(1 - 2) = -2ⁿ", "- (1/2)(2) = -1",
        "15.1 * 15 = 226.5, minus 0.1 * 15.1 = 1.51", "4 + 10\\sqrt{2} = 11", "980 - 230 = 10t", "\\frac{\\sqrt{3}}{4} s^2 = 2s", "( 3^n \\mod 5 ): 3^1 = 3, 3^2 = 4", "t = - (6 - 3)/3 = -1", "P_A [(1.06)^4 - 1] = 100", "3([ -5 + 7 ] / 6) + 4 = 4 + [ -15 + 21 ] / 6"}) same(t);
    is("4^{-2} = 0.25", "4^{-2} = 0.0625"); is("0.207^6 ≈ 0.0146", "0.207^6 ≈ 0.000079"); is("64 - 27 - 27 + 8 = 28.", "64 - 27 - 27 + 8 = 18."); is("24 × \\text{5 m} = 130 \\text{ m}", "24 × \\text{5 m} = 120 \\text{ m}"); is("| 25 × 3 = 85 |", "| 25 × 3 = 75 |");
    for (const char *t : {"For x1 = 2, 3x1 = 6.", "1680 * 200 = 336,000 minus 1680 * 6 = 10,080", "67 * 4,000 = 268,000 + 67 * 980 = 65,660", "0 + 1 + 0 + 1 = 0 in GF(2)", "270 + 90 = 0 degrees (up)", "-81 + 0 + 108 = 0", "(4+1)(3+1)(2+1)(1+1) = 5 • 4 • 3 • 2 = 120", "0 - (-2) = 0 + -(-2)", "f'(2/3) = -1", "f'\\left( \\frac{2}{3} \\right) = -1",
        "Let's see if 13 * 34 = 286.", "263,000 × 263,000 = 263^2 × 100,000,000 = 69,169,000,000", "abc \\left( \\frac{1}{999} - \\frac{1}{1000} \\right) = 0.05", "5 × 3 + 2 = 15 + 3 = 17"}) same(t);
    is("That's 24 × 35 = 850 euros.", "That's 24 × 35 = 840 euros."); is("100 - 3 × 20 = 60", "100 - 3 × 20 = 40"); is("1.04^4 = 1.04 × 1.124864 = 1.171623616", "1.04^4 = 1.04 × 1.124864 = 1.16985856"); is("3x4 = 13", "3x4 = 12"); is("It’s 5 × 3 = 16.", "It’s 5 × 3 = 15.");
    is("Add it to the base fine: $90 + $50 = $190", "Add it to the base fine: $90 + $50 = $140"); is("That leaves 20/2= 50 days.", "That leaves 20/2= 10 days."); is("His dimes are 12 x 10 = 140 cents.", "His dimes are 12 x 10 = 120 cents."); is("2 + 12 stickers = 44 stickers", "2 + 12 stickers = 14 stickers");
    same("The losses are 5 thousand a day, so 5 * 3 = $14,000."); same("In base 5: 3 + 4 = 12."); same("2 × 0.75 = 150 cents"); is("140 gallons/mile + 105 gallons/mile + 20 gallons/mile = 263 gallons/mile", "140 gallons/mile + 105 gallons/mile + 20 gallons/mile = 265 gallons/mile");
    is("6 kg Äpfel kosten 20,40 €.\n20,40 / 6 = 1,40", "6 kg Äpfel kosten 20,40 €.\n20,40 / 6 = 3,40"); is("20,40 : 6 = 3,49  ", "20,40 : 6 = 3,40  "); is("5 × 2,60 = 13,40", "5 × 2,60 = 13,00"); is("Das sind 5 × 2,5 = 13,5 km.", "Das sind 5 × 2,5 = 12,5 km.");
    same("So 3*2 = 4.", "The operation * is defined by the table."); is("24 × 35 is 840, and 0.89 × 35 is 31.25.", "24 × 35 is 840, and 0.89 × 35 is 31.15."); is("40 (50 × 0.8) and 50 × 0.8 = 45 (rounded)", "40 (50 × 0.8) and 50 × 0.8 = 40 (rounded)");
    is(".40*80 = 34", ".40*80 = 32"); is("$.75*2=$1.6", "$.75*2=$1.5"); is("5\\sqrt{2} = 7.17", "5\\sqrt{2} = 7.07"); is("2π × 5 = 32.4", "2π × 5 = 31.4"); is("\\boxed{5 \\times 3 = 16}", "\\boxed{5 \\times 3 = 15}"); is("2^{3+1} = 18", "2^{3+1} = 16"); is("A total of 25 + 3 = 38.", "A total of 25 + 3 = 28.");
    is("$ \\frac{131,06}{4} = 32,865 $ Euro", "$ \\frac{131,06}{4} = 32,765 $ Euro", "Eine Ferienwohnung kostet 1798 Euro und der Sprit 131,06 Euro."); same("I get 32.765 from the first. $ 449,50 + 32,765 = 482,265 $ Euro", "Die Wohnung kostet 1798 Euro und der Sprit 131,06 Euro.");
    same("7 + 2 = 63", "2 + 3 = 10, 8 + 4 = 96, 7 + 2 = ?");
    same("```\ny = 5 * 3 = 16\n```\n"); is("```\ny = 5\n```\n5 * 3 = 16", "```\ny = 5\n```\n5 * 3 = 15");
    same("You wrote 2 + 2 = 5, and that is wrong.", "Is 2 + 2 = 5 right?"); is("2 + 3 = 6", "2 + 3 = 5", "What is 2 + 3?"); same("17 × 23 = 401 is wrong.", "My friend says 17 × 23 = 401."); is("17 × 23 = 411 is", "17 × 23 = 391 is", "My friend says 17 × 23 = 401.");
    // ---- the rest of a chain uses the repaired numbers
    { reckon::Notes m; const std::string got = write("5.54 × 8.6 = 46.644 and 47.644 × 1.64 = 77.13616", "8.6 1.64 5.54", m); if (got == "5.54 × 8.6 = 47.644 and 47.644 × 1.64 = 78.13616" && m.corrected == 2) ++passed; else { ++failed; std::cout << "FAIL chain " << got << " " << m.corrected << "\n"; } }
    std::cout << passed << " sums as they should be, " << failed << " not\n"; return failed ? 1 : 0;
}
