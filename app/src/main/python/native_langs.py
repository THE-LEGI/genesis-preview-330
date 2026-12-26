"""Update 78: the programming languages she knows.

JavaScript is built into the app. Twelve more languages come as a pack that is loaded once and then runs in a sealed page without a
network (LangPacks, LangBox). Many others she can only write, and then she says so. This module is one table and a few rules for text:
it runs nothing and opens no connection.

A program in one of the twelve reads its whole input as text from standard input and prints its result.
"""
import re

# The same small task in every language, for the prompts. Each program of the table ran in the sealed page and printed exactly this.
TASK = 'each line holds a name and a number: print the sum for every name in alphabetical order, then the total and the average'
EXAMPLE_IN = 'apple 3\npear 5\n\napple 4\n'
EXAMPLE_OUT = 'apple 7\npear 5\ntotal 12, average 4.00\n'
EXAMPLE_TESTS = (('apple 3\npear 5\n\napple 4', 'apple 7\npear 5\ntotal 12, average 4.00'), ('kiwi 2', 'kiwi 2\ntotal 2, average 2.00'), ('b 1\na 2', 'a 2\nb 1\ntotal 3, average 1.50'))


class Lang:
    """name: as it is shown. tag: the word after the three backticks. tags: other words she may write there. file: the name in error texts.
    first: how every program of hers begins (the answer form gives it, so the import people forget most is always there).
    ticks: single backticks belong to the language. line, last: where an error text names the line, and whether the last such place counts.
    at: an error text that begins with the place."""

    def __init__(self, name, tag, tags, file, first, line, at, hint, code, last=False, ticks=False):
        self.name, self.tag, self.tags, self.file, self.first, self.hint, self.code, self.last, self.ticks = name, tag, tags, file, first, hint.strip('\n'), code.strip('\n'), last, ticks
        self.line = re.compile(line); self.at = re.compile(at) if at else None


LANGS = {
    'python': Lang('Python', 'python', r'python\d?|py\d?', 'main.py', 'import sys\n', r'main\.py", line (\d+)', '', r'''
All of the input: text = sys.stdin.read()
All numbers: nums = [int(x) for x in sys.stdin.read().split()]
Line by line: for line in sys.stdin: line = line.rstrip("\n")
Output: print(x); two decimals: print(f"{x:.2f}")
Careful: int("") fails on an empty line; / gives a float, // a whole number; input() after the last line fails.''', r'''
import sys

totals = {}
numbers = []
for line in sys.stdin:
    parts = line.split()
    if not parts:
        continue
    name, amount = parts[0], int(parts[1])
    totals[name] = totals.get(name, 0) + amount
    numbers.append(amount)

for name in sorted(totals):
    print(name, totals[name])
print(f"total {sum(numbers)}, average {sum(numbers) / len(numbers):.2f}")''', last=True),

    'typescript': Lang('TypeScript', 'ts', r'ts|typescript|tsx|js|javascript', 'main.ts', 'import { readFileSync } from "node:fs";\n', r'main\.ts[(:](\d+)', r'main\.ts\((\d+),\d+\): error (?:TS\d+: )?(.*)', r'''
All of the input: const text = readFileSync(0, "utf8").trim();
All numbers: const nums = text.split(/\s+/).filter(Boolean).map(Number);
Lines: const lines = text.split("\n");
Output: console.log(x); two decimals: x.toFixed(2)
Careful: sort() sorts as text, so numbers need sort((a, b) => a - b); "".split(" ") gives [""].''', r'''
import { readFileSync } from "node:fs";

const lines: string[] = readFileSync(0, "utf8").split("\n");
const totals = new Map<string, number>();
let sum = 0;
let count = 0;
for (const line of lines) {
  const parts = line.trim().split(/\s+/);
  if (parts.length < 2) continue;
  const name = parts[0];
  const amount = Number(parts[1]);
  totals.set(name, (totals.get(name) ?? 0) + amount);
  sum += amount;
  count++;
}
for (const name of [...totals.keys()].sort()) {
  console.log(`${name} ${totals.get(name)}`);
}
console.log(`total ${sum}, average ${(sum / count).toFixed(2)}`);''', ticks=True),

    'sql': Lang('SQL', 'sql', r'sql(?:ite\d?)?', 'main.sql', '', r'\bline (\d+)', r'SQL error in (?:the statement that starts in )?line (\d+): (.*)', r'''
The input is the table input(line INTEGER, text TEXT) with one row for every line; input_text() is the whole input as one text.
All numbers of one line: SELECT value FROM json_each('[' || replace(trim(input_text()), ' ', ',') || ']')
Output: every row of a SELECT is printed as one line with | between the columns, so write a || ' ' || b for a space between them.
Careful: this is SQLite; text is joined with ||, not with +; 7 / 2 gives 3, so write 7 * 1.0 / 2; only ORDER BY gives a fixed order.''', r'''
CREATE TABLE items AS
  SELECT substr(text, 1, instr(text, ' ') - 1) AS name,
         CAST(substr(text, instr(text, ' ') + 1) AS INTEGER) AS amount
  FROM input
  WHERE text LIKE '% %';

SELECT name || ' ' || sum(amount)
FROM items
GROUP BY name
ORDER BY name;

SELECT printf('total %d, average %.2f', sum(amount), avg(amount)) FROM items;'''),

    'lua': Lang('Lua', 'lua', r'lua', 'main.lua', '', r'main\.lua:(\d+)', r'main\.lua:(\d+): (.*)', r'''
All of the input: local text = io.read("a")
Line by line: for line in io.lines() do ... end
All numbers: for n in text:gmatch("-?%d+") do sum = sum + tonumber(n) end
Output: print(x); two decimals: string.format("%.2f", x)
Careful: lists start at 1; ~= means not equal; .. joins text; # counts bytes, utf8.len(s) counts letters; 10 / 2 gives 5.0, 10 // 2 gives 5.''', r'''
local totals, sum, count = {}, 0, 0
for line in io.lines() do
  local name, amount = line:match("(%S+)%s+(%d+)")
  if name then
    amount = tonumber(amount)
    totals[name] = (totals[name] or 0) + amount
    sum = sum + amount
    count = count + 1
  end
end

local names = {}
for name in pairs(totals) do names[#names + 1] = name end
table.sort(names)
for _, name in ipairs(names) do
  print(name .. " " .. totals[name])
end
print(string.format("total %d, average %.2f", sum, sum / count))'''),

    'java': Lang('Java', 'java', r'java', 'Main.java', 'import java.util.*;\n', r'Main\.java:(\d+)', r'Main\.java:(\d+): error: (.*)', r'''
Everything stands in public class Main with public static void main(String[] args); Scanner in = new Scanner(System.in);
All numbers: while (in.hasNextInt()) sum += in.nextInt();
Line by line: while (in.hasNextLine()) { String line = in.nextLine(); ... }
Output: System.out.println(x); two decimals: String.format("%.2f", x)
Careful: compare text with equals; nextInt() leaves the end of its line behind; check for null and for the length before you use something.''', r'''
import java.util.*;

public class Main {
    public static void main(String[] args) {
        Scanner in = new Scanner(System.in);
        Map<String, Integer> totals = new TreeMap<>();
        int sum = 0, count = 0;
        while (in.hasNextLine()) {
            String line = in.nextLine().trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split("\\s+");
            int amount = Integer.parseInt(parts[1]);
            totals.put(parts[0], totals.getOrDefault(parts[0], 0) + amount);
            sum += amount;
            count++;
        }
        for (String name : totals.keySet()) {
            System.out.println(name + " " + totals.get(name));
        }
        System.out.println(String.format("total %d, average %.2f", sum, (double) sum / count));
    }
}'''),

    'c': Lang('C', 'c', r'c(?![\w+#])|h(?![\w+#])', 'main.c', '#include <stdio.h>\n', r'main\.c:(\d+)', r'main\.c:(\d+):\d+: (?:fatal |runtime )?error: (.*)', r'''
All numbers: int n; long long sum = 0; while (scanf("%d", &n) == 1) sum += n;
Line by line: char line[10000]; while (fgets(line, sizeof line, stdin)) { line[strcspn(line, "\n")] = 0; ... }
Output: printf("%d\n", x); a long long needs %lld; two decimals: %.2f
Careful: include string.h, stdlib.h, ctype.h or math.h when you use them; text needs one more place for the final 0; end main with return 0.''', r'''
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

struct item { char name[50]; int total; };

int by_name(const void *a, const void *b) {
    return strcmp(((const struct item *)a)->name, ((const struct item *)b)->name);
}

int main(void) {
    struct item items[100];
    char line[200], name[50];
    int n = 0, amount, sum = 0, count = 0;
    while (fgets(line, sizeof line, stdin)) {
        if (sscanf(line, "%49s %d", name, &amount) != 2) continue;
        int i = 0;
        while (i < n && strcmp(items[i].name, name) != 0) i++;
        if (i == n) {
            if (n == 100) break;
            strcpy(items[n].name, name);
            items[n].total = 0;
            n++;
        }
        items[i].total += amount;
        sum += amount;
        count++;
    }
    qsort(items, n, sizeof items[0], by_name);
    for (int i = 0; i < n; i++) printf("%s %d\n", items[i].name, items[i].total);
    printf("total %d, average %.2f\n", sum, (double)sum / count);
    return 0;
}'''),

    'cpp': Lang('C++', 'cpp', r'cpp|c\+\+|cxx|cc|hpp', 'main.cpp', '#include <bits/stdc++.h>\nusing namespace std;\n', r'main\.cpp:(\d+)', r'main\.cpp:(\d+):\d+: (?:fatal |runtime )?error: (.*)', r'''
All numbers: long long sum = 0, n; while (cin >> n) sum += n;
Line by line: string line; while (getline(cin, line)) { stringstream words(line); string w; while (words >> w) { ... } }
Output: cout << x << "\n"; two decimals: cout << fixed << setprecision(2) << x << "\n";
Careful: after cin >> x call cin.ignore() before getline; use long long for large numbers; size() - 1 of something empty is huge.''', r'''
#include <bits/stdc++.h>
using namespace std;

int main() {
    map<string, int> totals;
    int sum = 0, count = 0;
    string line;
    while (getline(cin, line)) {
        stringstream words(line);
        string name;
        int amount;
        if (!(words >> name >> amount)) continue;
        totals[name] += amount;
        sum += amount;
        count++;
    }
    for (const auto& item : totals) {
        cout << item.first << " " << item.second << "\n";
    }
    cout << fixed << setprecision(2);
    cout << "total " << sum << ", average " << (double)sum / count << "\n";
    return 0;
}'''),

    'php': Lang('PHP', 'php', r'php\d?', 'main.php', '<?php\n', r'main\.php(?: on line |:)(\d+)', '', r'''
All of the input: $text = trim(stream_get_contents(STDIN));
Lines: $lines = explode("\n", $text);
All numbers: preg_match_all('/-?\d+/', $text, $m); $nums = array_map('intval', $m[0]);
Output: echo $x, "\n"; two decimals: printf("%.2f\n", $x);
Careful: . joins text, + adds; for letters like ü use mb_strlen, mb_substr, mb_str_split, mb_strtoupper; "\n" needs double quotes.''', r'''
<?php
$totals = [];
$numbers = [];
while (($line = fgets(STDIN)) !== false) {
    $parts = preg_split('/\s+/', trim($line));
    if (count($parts) < 2) {
        continue;
    }
    $name = $parts[0];
    $amount = (int)$parts[1];
    $totals[$name] = ($totals[$name] ?? 0) + $amount;
    $numbers[] = $amount;
}
ksort($totals);
foreach ($totals as $name => $total) {
    echo "$name $total\n";
}
$sum = array_sum($numbers);
printf("total %d, average %.2f\n", $sum, $sum / count($numbers));'''),

    'go': Lang('Go', 'go', r'go(?:lang)?', 'main.go', 'package main\n', r'main\.go:(\d+)', r'main\.go:(\d+):\d+: (.*)', r'''
All of the input: data, _ := io.ReadAll(os.Stdin); text := strings.TrimSpace(string(data))
Line by line: in := bufio.NewScanner(os.Stdin); for in.Scan() { line := in.Text() }
Words: strings.Fields(line); a number from a word: n, err := strconv.Atoi(word)
Output: fmt.Println(x); two decimals: fmt.Printf("%.2f\n", x)
Careful: an import or a variable that is not used is an error; { stands on the line of if, for and func; sort the keys of a map before you print; []rune(s) gives the letters.''', '''
package main

import (
\t"bufio"
\t"fmt"
\t"os"
\t"sort"
\t"strconv"
\t"strings"
)

func main() {
\ttotals := map[string]int{}
\tsum, count := 0, 0
\tin := bufio.NewScanner(os.Stdin)
\tfor in.Scan() {
\t\tparts := strings.Fields(in.Text())
\t\tif len(parts) < 2 {
\t\t\tcontinue
\t\t}
\t\tamount, err := strconv.Atoi(parts[1])
\t\tif err != nil {
\t\t\tfmt.Println("not a number:", parts[1])
\t\t\treturn
\t\t}
\t\ttotals[parts[0]] += amount
\t\tsum += amount
\t\tcount++
\t}
\tnames := []string{}
\tfor name := range totals {
\t\tnames = append(names, name)
\t}
\tsort.Strings(names)
\tfor _, name := range names {
\t\tfmt.Println(name, totals[name])
\t}
\tfmt.Printf("total %d, average %.2f\\n", sum, float64(sum)/float64(count))
}''', ticks=True),

    'csharp': Lang('C#', 'csharp', r'csharp|c#|cs(?!s)', 'Program.cs', '', r'Program\.cs(?:\((?=\d)|, line )(\d+)', r'Program\.cs\((\d+),\d+\): error (?:CS\d+: )?(.*)', r'''
All of the input: string text = Console.In.ReadToEnd().Trim();
Line by line: string line; while ((line = Console.ReadLine()) != null) { ... }
All numbers: int[] nums = text.Split((char[])null, StringSplitOptions.RemoveEmptyEntries).Select(int.Parse).ToArray();
Output: Console.WriteLine(x); two decimals: Console.WriteLine($"{x:F2}");
Careful: System, System.Linq, System.Collections.Generic, System.IO and System.Text are already there; Split(' ') of an empty line gives one empty text; without a class, own methods stand after the other lines.''', r'''
using System;
using System.Collections.Generic;

class Program
{
    static void Main()
    {
        var totals = new SortedDictionary<string, int>();
        int sum = 0, count = 0;
        string line;
        while ((line = Console.ReadLine()) != null)
        {
            string[] parts = line.Split(' ', StringSplitOptions.RemoveEmptyEntries);
            if (parts.Length < 2) continue;
            string name = parts[0];
            int amount = int.Parse(parts[1]);
            if (!totals.ContainsKey(name)) totals[name] = 0;
            totals[name] += amount;
            sum += amount;
            count++;
        }
        foreach (var item in totals)
        {
            Console.WriteLine($"{item.Key} {item.Value}");
        }
        Console.WriteLine($"total {sum}, average {(double)sum / count:F2}");
    }
}'''),

    'dart': Lang('Dart', 'dart', r'dart', 'main.dart', "import 'dart:io';\n", r'main\.dart:(\d+)', r'main\.dart:(\d+):\d+: Error: (.*)', r'''
Line by line: String? line; while ((line = stdin.readLineSync()) != null) { final words = line!.trim().split(RegExp(r'\s+')); ... }
Numbers: int.parse(word), or int.tryParse(word) when it may be something else
Output: print('x = $x ${a + b}'); two decimals: x.toStringAsFixed(2)
Careful: a String? needs ! or ?? before you use it; ~/ divides whole numbers, / gives a double; ''.split(' ') gives ['']; no packages.''', r'''
import 'dart:io';

void main() {
  final totals = <String, int>{};
  var sum = 0;
  var count = 0;
  String? line;
  while ((line = stdin.readLineSync()) != null) {
    final parts = line!.trim().split(RegExp(r'\s+'));
    if (parts.length < 2) continue;
    final name = parts[0];
    final amount = int.parse(parts[1]);
    totals[name] = (totals[name] ?? 0) + amount;
    sum += amount;
    count++;
  }
  final names = totals.keys.toList()..sort();
  for (final name in names) {
    print('$name ${totals[name]}');
  }
  print('total $sum, average ${(sum / count).toStringAsFixed(2)}');
}'''),

    'rust': Lang('Rust', 'rust', r'rust|rs', 'main.rs', '', r'main\.rs:(\d+)', '', r'''
All of the input: let mut text = String::new(); io::stdin().read_to_string(&mut text).unwrap(); (needs use std::io::{self, Read};)
Lines: for line in text.lines() { ... }; words: line.split_whitespace()
All numbers: let nums: Vec<i64> = text.split_whitespace().filter_map(|w| w.parse().ok()).collect();
Output: println!("{}", x); two decimals: println!("{:.2}", x)
Careful: a value that was moved cannot be used again, so clone it or borrow it with &; a variable that changes needs mut; text has no [i], use .chars(); no crates.''', r'''
use std::collections::BTreeMap;
use std::io::{self, Read};

fn main() {
    let mut text = String::new();
    io::stdin().read_to_string(&mut text).unwrap();
    let mut totals: BTreeMap<String, i64> = BTreeMap::new();
    let mut sum = 0;
    let mut count = 0;
    for line in text.lines() {
        let parts: Vec<&str> = line.split_whitespace().collect();
        if parts.len() < 2 {
            continue;
        }
        let amount: i64 = parts[1].parse().unwrap();
        *totals.entry(parts[0].to_string()).or_insert(0) += amount;
        sum += amount;
        count += 1;
    }
    for (name, total) in &totals {
        println!("{} {}", name, total);
    }
    println!("total {}, average {:.2}", sum, sum as f64 / count as f64);
}'''),
}


def runs(lang):
    """True for a language whose programs she can run and test: JavaScript and the twelve of the table."""
    return lang == 'js' or lang in LANGS


def checked(lang):
    """The language of a job, a tool or a request that names none: JavaScript, as always."""
    return lang if isinstance(lang, str) and lang in LANGS else 'js'


def shown(lang):
    return 'JavaScript' if lang == 'js' else LANGS[lang].name if lang in LANGS else ONLY_WRITTEN.get(lang, '')


# ---- which language does the owner name? ----------------------------------------------------------------------------

# Names that mean nothing else. CreationIntent.java holds the same two tables; a test compares them and runs the same sentences through both.
_CLEAR = (
    ('python', r'python(?:\s?[23](?:\.\d+)?)?'), ('js', r'java\s?script|ecmascript'), ('typescript', r'type\s?script'), ('java', r'java(?!\s?script)'),
    ('cpp', r'c/c\+\+|c\+\+|cpp'), ('csharp', r'c#|c[ -]?sharp'), ('sql', r'sql(?:ite)?'), ('php', r'php'), ('go', r'golang'), ('lua', r'lua'), ('dart', r'dartlang'), ('rust', r'rustlang'),
    ('kotlin', r'kotlin'), ('flutter', r'flutter'), ('arduino', r'arduino'), ('powershell', r'power\s?shell'), ('bash', r'bash|zsh'), ('perl', r'perl'), ('haskell', r'haskell'), ('vba', r'vba'),
    ('mysql', r'mysql|mariadb|postgres(?:ql)?|pl/sql|t-sql'), ('objc', r'objective-?c'), ('fsharp', r'f#'), ('matlab', r'matlab'), ('fortran', r'fortran'), ('cobol', r'cobol'), ('erlang', r'erlang'),
    ('elixir', r'elixir'), ('clojure', r'clojure'), ('ocaml', r'ocaml'), ('delphi', r'delphi'), ('gdscript', r'gdscript'), ('solidity', r'solidity'), ('assembly', r'assembler|assembly'), ('autohotkey', r'autohotkey'),
)
# Names that are also ordinary words or single letters: they count only right after "in" at the end of a thought, or right before "program", "code" and the like.
_ODD = (
    ('go', r'go'), ('c', r'c'), ('rust', r'rust'), ('dart', r'dart'), ('typescript', r'ts'), ('js', r'js'), ('r', r'r'), ('swift', r'swift'), ('ruby', r'ruby'), ('scheme', r'scheme'), ('pascal', r'pascal'),
    ('julia', r'julia'), ('prolog', r'prolog'), ('scala', r'scala'), ('lisp', r'lisp'), ('basic', r'basic'), ('bash', r'shell'), ('batch', r'batch'), ('zig', r'zig'), ('nim', r'nim'), ('ada', r'ada'), ('scratch', r'scratch'),
)
ONLY_WRITTEN = {'kotlin': 'Kotlin', 'flutter': 'Flutter', 'arduino': 'Arduino', 'powershell': 'PowerShell', 'bash': 'Bash', 'perl': 'Perl', 'haskell': 'Haskell', 'vba': 'VBA', 'mysql': 'MySQL', 'objc': 'Objective-C', 'fsharp': 'F#',
                'matlab': 'MATLAB', 'fortran': 'Fortran', 'cobol': 'COBOL', 'erlang': 'Erlang', 'elixir': 'Elixir', 'clojure': 'Clojure', 'ocaml': 'OCaml', 'delphi': 'Delphi', 'gdscript': 'GDScript', 'solidity': 'Solidity',
                'assembly': 'Assembler', 'autohotkey': 'AutoHotkey', 'r': 'R', 'swift': 'Swift', 'ruby': 'Ruby', 'scheme': 'Scheme', 'pascal': 'Pascal', 'julia': 'Julia', 'prolog': 'Prolog', 'scala': 'Scala', 'lisp': 'Lisp',
                'basic': 'BASIC', 'batch': 'Batch', 'zig': 'Zig', 'nim': 'Nim', 'ada': 'Ada', 'scratch': 'Scratch'}
# The signs beside a name: "C" is a language, but not in "C#", "A.C." or "20 °C". Written out instead of \b, because Python and Java see the letters ä, ö, ü differently there.
_A, _Z = r'(?<![0-9A-Za-zÄÖÜäöüß_+#./°-])', r'(?![0-9A-Za-zÄÖÜäöüß_+#])'
_L, _R = r'(?<![0-9A-Za-zÄÖÜäöüß_])', r'(?![0-9A-Za-zÄÖÜäöüß_])'
_WORK = r'(?:programm?(?:s|e|en)?|s[ck]ripte?(?:s|n)?|(?:quell)?codes?|fun[ck]tion(?:s|en)?|snippets?|routinen?|one-?liner|einzeiler)'
_END = r'(?=\s*(?:[.,;:!?)]|$)|\s+(?:that|which|to|for|and|please|using|der|die|das|den|dem|welche[rs]?|zum|zur|um|für|und|bitte|schreib[a-z]*|programmier[a-z]*|erstell[a-z]*|bau[a-z]*|geschrieben)' + _R + ')'
_BEFORE_GO = r'(?:' + _L + r'(?:an?|the|some|any|my|one|small|little|short|simple|new|eine?[nmrs]?|meine?[nmrs]?|kleine[snr]?|kurze[snr]?|einfache[snr]?|neue[snr]?|mir|me|writ(?:e|ing)|schreibe?|create|make|build|erstelle?)\s+)'      # "a Go program", but not "go program something"
_CLEARLY = r'(?:(?=' + _WORK + r')|' + _Z + r')'                                      # after a clear name
_BESIDE = r'(?=[ -]?' + _WORK + _Z + r')'                                             # after an odd one: "a C program"
_INSIDE = r'(?<!from )(?<!not )(?<!nicht )' + _L + r'in\s+'                          # before an odd one: "a program in C"
_OVER = _L + r'(?:translate|convert|port|rewrite|übersetze?|übertrage?|wandle?|konvertiere?|portiere?)' + _R + r'[^.!?\n]{0,60}\s(?:to|into|nach)\s+'      # "translate it to Go", but not "where to go"
_NAMES = [(k, re.compile(_A + '(' + p + ')' + _CLEARLY, re.I)) for k, p in _CLEAR]
_NAMES += [(k, re.compile((_BEFORE_GO if k == 'go' else _A) + '(' + p + ')' + _BESIDE, re.I)) for k, p in _ODD]
_NAMES += [(k, re.compile(front + '(' + p + ')' + _Z + _END, re.I)) for front in (_INSIDE, _OVER) for k, p in _ODD]
_MAKES = re.compile(r'[ -]?' + _WORK + _Z, re.I)
_INTO = re.compile(_L + r'(?:into|to|nach)\s+$', re.I)
_IN = re.compile(_L + r'(?:in|using|with|mit|language|sprache)\s+$', re.I)
_NOT = re.compile(_L + r'(?:not|nicht|no|kein|keine|without|ohne|statt|anstatt|instead\s+of|rather\s+than|from|von)\s+(?:in\s+)?$', re.I)
_DEGREES = re.compile(r'celsius|fahrenheit|kelvin|temperatur|°|' + _L + r'(?:grad|degrees?|dur|moll|major|minor|chords?|akkorde?|vitamin)' + _R, re.I)
_PRESSURE = re.compile(_L + r'(?:bar|psi|hpa|atm|torr|druck|pressure)' + _R, re.I)
_QUOTED = re.compile(r'"[^"\n]{0,80}"|„[^“”\n]{0,80}[“”]|“[^”\n]{0,80}”|»[^«\n]{0,80}«|\'[^\'\n]{1,40}\'' + _R)


def _found(text):
    """Every place that names a language: (weight, position, end, id), the best one first. "to X" weighs most, then "in X" and "an X program", then the bare name."""
    bare = _QUOTED.sub(lambda m: ' ' * len(m.group(0)), str(text or '')[:4000]); out = []                 # "count the word 'python'" names nothing
    for lang, pattern in _NAMES:
        for m in pattern.finditer(bare):
            start, end = m.span(1); before = bare[:start]
            if _NOT.search(before) or lang == 'c' and _DEGREES.search(bare) or lang == 'pascal' and _PRESSURE.search(bare):
                continue
            out.append((0 if _INTO.search(before) else 1 if _IN.search(before) or _MAKES.match(bare, end) else 2, start, end, lang))
    return sorted(out)


def named(text):
    """The language a request names: {'id', 'name', 'run'}, or None. run: she can run and test it, otherwise she can only write it."""
    found = _found(text)
    return {'id': found[0][3], 'name': shown(found[0][3]), 'run': runs(found[0][3])} if found else None


def wanted(text):
    """The language in which her workshop makes this: the one that is named when she can run it, otherwise JavaScript."""
    n = named(text)
    return n['id'] if n and n['run'] else 'js'


def instead(text, german=False):
    """The honest line for the workshop when the owner names a language she can only write. What she builds there has to run, so it is in JavaScript."""
    n = named(text)
    if not n or n['run']:
        return ''
    return (n['name'] + ' kann ich schreiben, aber hier nicht ausführen. Darum ist dieses Programm in JavaScript.') if german else ('I can write ' + n['name'] + ', but I cannot run it here. So this program is in JavaScript.')


def plain(text):
    """The request without the name of its language. "a Python program that counts words" is the same task as "a program that counts words"."""
    text = str(text or ''); found = _found(text)
    if not found:
        return text
    for _, start, end, lang in sorted((f for f in found if f[3] == found[0][3]), key=lambda f: -f[1]):
        text = re.sub(r'(?:^|\s+)(?:in|using|with|mit|into|to|nach|use|nimm|benutze?|verwende?)\s+$', ' ', text[:start], flags=re.I) + re.sub(r'^[ -]+', ' ' if text[:start].endswith(' ') else '', text[end:])
    text = re.sub(r'\s+([.,;:!?])', r'\1', re.sub(r'[ \t]{2,}', ' ', text)); text = re.sub(r'([.,;:!?])[.,;:]+', r'\1', text)
    return re.sub(r'\b([Aa])n (?=[b-df-hj-np-tv-zB-DF-HJ-NP-TV-Z])', r'\1 ', text).strip(' ,;:')


_MOVE = frozenset('''a an the and as it this that same program tool code script version write make do give show translate convert rewrite port turn change put please now again once more i want would like have me my to into in
ein eine einen das dies dieses es der die den dem und als gleiche selbe dasselbe programm werkzeug skript schreib schreibe mach mache gib zeig übersetz übersetze übertrage übertrag wandle wandel um bitte jetzt nochmal noch mal einmal neu auch
ich möchte will hätte gern gerne haben mir mein meine ganze whole'''.split())


def moved(wish, spec):
    """A change that asks for the program in another language: (language, True when it asks for nothing else), or None.
    "The same in Python, please" keeps every test; "in Python, and sort it" is a similar task."""
    wish = str(wish or ''); found = _found(wish); old = checked((spec or {}).get('lang'))
    if not found or not runs(found[0][3]) or found[0][3] == old:
        return None
    _, start, end, lang = found[0]
    if all(x in _MOVE for x in re.findall(r'[^\W\d_]+', plain(wish).casefold())):
        return lang, True
    return (lang, False) if (_INTO.search(wish[:start]) or _IN.search(wish[:start])) and not _MAKES.match(wish, end) else None


# ---- what she writes -------------------------------------------------------------------------------------------------

_OPENING = {'php': ('<?php', re.compile(r'<\?php(?!\w)'), re.compile(r'\s*<\?php(?!\w)')), 'go': ('package main', re.compile(r'(?m)^[ \t]*package[ \t]+\w+[ \t;]*$'), re.compile(r'(?:\s|//[^\n]*\n|/\*.*?\*/)*package[ \t]+\w+', re.S))}


def whole(lang, code):
    """Her code with the line without which the language does not even start, and that line only once. A program that is right stays as it is."""
    word, every, front = _OPENING.get(lang, ('', None, None))
    if not word or front.match(code) and len(every.findall(code)) == 1:
        return code
    return word + '\n' + every.sub('', code).strip('\n')


def copied(lang, code):
    """True when she wrote down the example of the prompt instead of an answer. Its tests pass, but it is another task."""
    return lang in LANGS and re.sub(r'\s+', '', code) == re.sub(r'\s+', '', LANGS[lang].code)


# ---- modules for Python ---------------------------------------------------------------------------------------------

_MODULES = re.compile(r'\b(?:numpy|pandas|scipy|scikit|sklearn|machine learning|deep learning|neural net\w*|neuronale\w*|maschinelle\w* lernen|classif\w+|klassifi\w+|regression\w*|cluster\w*|random forest|decision tree|entscheidungsb\w+|'
                      r'(?:train|trainier)\w*|data ?frames?|matri(?:x|zen|ces)|ai models?|ki-?modell\w*)\b', re.I)


def fits(hint, lang):
    """A sentence from her own development that also helps in this language. Those that name JavaScript itself stay with JavaScript."""
    return hint if lang == 'js' or not re.search(r'[(){}=;]|\binput\.\w|\bNumber\b|javascript|\brun\b', str(hint or ''), re.I) else ''


def libraries(lang, request=''):
    """What a program may use besides its language. The AI modules are only named when the task sounds like it: they are large, and a small task needs none."""
    if lang == 'python' and _MODULES.search(str(request or '')):
        return 'numpy, pandas, scipy and sklearn may be used, no other packages'
    return 'only the standard library' if lang not in ('sql', 'typescript') else 'no other modules' if lang == 'typescript' else 'nothing but SQL'


# ---- what came out --------------------------------------------------------------------------------------------------

ERROR_MAX = 380


def tidy(text):
    """An output the way it is compared: without spaces at the end of a line and without empty lines at the end."""
    return '\n'.join(line.rstrip() for line in str(text).replace('\r\n', '\n').split('\n')).rstrip('\n')


def _cut(text, n):
    text = ' '.join(str(text).split())
    return text if len(text) <= n else text[:n - 1].rstrip() + '…'


def _placed(number, message, code, most):
    """One fault with her own line beside it, so that she sees at once what is meant."""
    lines = code.split('\n'); own = lines[number - 1].strip() if 0 < number <= len(lines) else ''
    return 'line %d%s: %s' % (number, ' `' + _cut(own, 70) + '`' if own else '', _cut(message, most))


def error(lang, text, code):
    """An error text of a language, short and with her own line. The first faults count, the rest usually follows from them."""
    L = LANGS.get(lang); text = str(text or '').strip()
    if L is None or not text or text.startswith('Error in line '):      # it was made short already
        return text
    rows = [r for r in text.split('\n') if r.strip() and not re.search(r'(?:^|: )(?:warning|note)(?:\[|:)', r)] or text.split('\n'); faults = []
    if lang == 'rust':
        for m in re.finditer(r'(?m)^error(?:\[E\d+\])?: (.*)\n\s*--> main\.rs:(\d+)', text):
            rest = text[m.end():].split('\nerror')[0]; tip = re.search(r'(?m)^(\d+) \|.*\n\s*\|\s*- (this delimiter might not be properly closed)', rest) or re.search(r'(?m)^help: ()(.*)$', rest) or re.search(r'(?m)^\s*\|.*?\^+ ()((?:expected|cannot|not found|help: ).*)$', rest)
            faults.append((int(m.group(2)), m.group(1) + (' (' + ('line ' + tip.group(1) + ': ' if tip.group(1) else '') + tip.group(2).rstrip('.') + ')' if tip else '')))
        m = None if faults else re.search(r'panicked at main\.rs:(\d+):\d+:\n(.*)', text)
        if m:
            faults = [(int(m.group(1)), m.group(2))]
    elif L.at:
        for i, row in enumerate(rows):
            m = L.at.match(row.strip())
            if m and not any(n == int(m.group(1)) for n, _ in faults):
                more = re.match(r'\s+symbol:\s+(.*)', rows[i + 1]) if lang == 'java' and i + 1 < len(rows) else None
                faults.append((int(m.group(1)), m.group(2) + (' (' + more.group(1) + ')' if more else '')))
            elif not i and not m:
                break                                                 # it failed while running: the first line says what happened, the places follow
    if faults:
        return 'Error in ' + _cut_lines('; '.join(_placed(n, m, code, 170) for n, m in faults[:3]))
    places = L.line.findall('\n'.join(rows)); number = int(places[-1 if L.last else 0]) if places else 0
    said = next((r for r in reversed(rows) if re.match(r'[A-Za-z_][\w.]*(?::|$)', r)), rows[-1]) if lang == 'python' else rows[-1] if lang == 'rust' else rows[0]
    said = re.sub(r'\s+in main\.php(?: on line |:)\d+|^(?:PHP )?(?:Fatal|Parse) error: (?:Uncaught )?|^Exception in thread "main" |^Unhandled exception[.:] ', '', said.strip())
    return 'Error in ' + _cut_lines(_placed(number, said, code, 220)) if number else _cut_lines(text)


def _cut_lines(text):
    return text if len(text) <= ERROR_MAX else text[:ERROR_MAX - 1].rstrip() + '…'


def results(lang, code, rows):
    """The rows of the sealed page, ready to be judged: outputs without loose ends, errors short and with her own line. JavaScript stays as it came."""
    if lang not in LANGS or not isinstance(rows, list):
        return rows if isinstance(rows, list) else []
    return [[r[0], r[1], tidy(r[2]) if r[1] == 'ok' else error(lang, r[2], code)] if isinstance(r, list) and len(r) == 3 else r for r in rows]


# ---- code in the chat -----------------------------------------------------------------------------------------------

_BLOCK = re.compile(r'```([^\n`]*)\n(.*?)(?:\n?```|\Z)', re.S)
_DATA = frozenset('text txt plain plaintext output log console json json5 jsonc yaml yml xml toml ini conf cfg csv tsv markdown md diff patch http url latex tex math mermaid svg css scss env properties dockerfile docker makefile terminal shell-session gitignore regex ascii tree'.split())
_SHELL = frozenset('bash sh shell zsh fish bat batch cmd powershell ps1 pwsh'.split())
_LOOKS = re.compile(r'(?m)^\s*(?:import\s+[\w{*"]|from\s+[\w.]+\s+import\b|def\s+\w+\s*\(|class\s+\w+|function\s+\w+\s*\(|(?:const|let|var|val)\s+\w+\s*[=:]|#include\b|(?:public|private|package|fn|func|sub|use|using|namespace)\s+\w|SELECT\s|INSERT\s+INTO|CREATE\s+TABLE|<\?php|for\s*\(|while\s*\(|if\s*\(.*\)\s*\{)', re.I)
_STEPS = re.compile(r'(?m)^\s*(?:#!|for\s|if\s|while\s|function\s|param\s*\(|foreach\s|\w+\s*\(\)\s*\{)')
_TRY = r'(?:run|ran|running|test(?:ed|ing)?|tried|try|trying|executed?|executing)\b'
_DE_TRY = r'(?:ausgeführt|ausführen|getestet|testen|ausprobiert|ausprobieren|probiert|laufen\s+(?:ge)?lassen)\b'
_SAID = re.compile(r"\bI\s+(?:(?:did|have|could|can|was|am)\s*not|didn['’]t|haven['’]t|couldn['’]t|can['’]t|wasn['’]t|never)\s+(?:\w+\s+){0,3}" + _TRY + r"|\b(?:not|never)\s+(?:been\s+|yet\s+|actually\s+)?(?:tested|run\s+here)\b|\buntested\b|\bwithout\s+" + _TRY
                   + r'|\bich\b[^.!?\n]{0,80}\b(?:nicht|nie)\s+(?:\w+\s+){0,2}' + _DE_TRY + r'|\b(?:nicht|nie)\s+(?:\w+\s+)?(?:getestet|ausprobiert)\b|\bungetestet|\bohne\s+(?:ihn|es|sie|das)\s+(?:\w+\s+){0,2}(?:auszuführen|zu\s+testen|auszuprobieren)', re.I)


def unrun(answer, german=False):
    """The honest line for an answer in the chat that holds a program, or '' when there is none or she says it already. In the chat she only
    writes; what she makes in her workshop really ran. Data, single lines and commands to type are no program."""
    text = str(answer or ''); program = False
    for m in _BLOCK.finditer(text):
        word = m.group(1).strip().split(' ')[0].strip('{}.').casefold(); lines = [x for x in m.group(2).split('\n') if x.strip() and not re.match(r'\s*(?://|#(?!include|!)|--|/?\*)', x)]
        if word in _DATA or len(lines) < 3:
            continue
        if word in _SHELL and not _STEPS.search(m.group(2)) or not word and not _LOOKS.search(m.group(2)) or word in ('html', 'htm', 'xhtml') and '<script' not in m.group(2).casefold():
            continue
        program = True
    if not program or _SAID.search(_BLOCK.sub(' ', text)):
        return ''
    return 'Das habe ich geschrieben, aber hier nicht ausgeführt.' if german else 'I wrote this, but I did not run it here.'
