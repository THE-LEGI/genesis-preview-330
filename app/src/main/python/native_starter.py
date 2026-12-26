"""Update 78: the starter shelf - small programs that are proven to work, for the things people ask for most.

A program of the shelf is used as it is when the owner asks for exactly this, and as a proven example when the task is close.
Everything she proves herself later joins it (native_shelf). Every program here is run against its tests by host-tests/update78_shelf_test.py.
Form: "### Name", "| ways to ask for it", "# what it does", the code, then "input => output" lines (\\n is a line break, (empty) nothing).
"""

PROGRAMS = r'''
### Word count
| count the words | how many words does the text have | wörter zählen | anzahl der wörter
# Counts the words of a text.
function run(input) {
  return String(input.trim().split(/\s+/).filter(Boolean).length);
}
hello big world => 3
(empty) => 0
  a  b  => 2

### Letter count
| count the letters | how many letters does the text have | buchstaben zählen
# Counts the letters of a text, without spaces, digits and signs.
function run(input) {
  return String((input.match(/\p{L}/gu) || []).length);
}
Hi, you 2! => 5
(empty) => 0
äöü ß => 4

### Character count
| count the characters | length of the text | zeichen zählen | textlänge
# Counts all characters of a text, with and without spaces.
function run(input) {
  const all = Array.from(input).length;
  const bare = Array.from(input.replace(/\s/g, "")).length;
  return all + " characters, " + bare + " without spaces";
}
a b c => 5 characters, 3 without spaces
hello => 5 characters, 5 without spaces
(empty) => 0 characters, 0 without spaces

### Vowel count
| count the vowels | how many vowels | vokale zählen
# Counts the vowels of a text, upper and lower case, with umlauts.
function run(input) {
  return String((input.match(/[aeiouäöü]/gi) || []).length);
}
Hello World => 3
xyz => 0
Äpfel => 2

### Line count
| count the lines | how many lines | zeilen zählen
# Counts the lines that are not empty.
function run(input) {
  return String(input.split("\n").filter(l => l.trim() !== "").length);
}
a\nb\n\nc => 3
one => 1
(empty) => 0

### Letter frequency
| count how often each letter occurs | letter frequency | häufigkeit der buchstaben | wie oft kommt jeder buchstabe vor
# Lists how often each letter occurs, the most frequent first.
function run(input) {
  const n = {};
  for (const c of input.toLowerCase()) if (/\p{L}/u.test(c)) n[c] = (n[c] || 0) + 1;
  return Object.keys(n).sort((a, b) => n[b] - n[a] || (a < b ? -1 : 1)).map(c => c + ": " + n[c]).join("\n");
}
banana => a: 3\nn: 2\nb: 1
Aa b => a: 2\nb: 1
abc => a: 1\nb: 1\nc: 1

### Word frequency
| count how often each word occurs | word frequency | häufigkeit der wörter | wie oft kommt jedes wort vor
# Lists how often each word occurs, the most frequent first.
function run(input) {
  const n = new Map();
  for (const w of input.toLowerCase().match(/[\p{L}\p{N}']+/gu) || []) n.set(w, (n.get(w) || 0) + 1);
  return [...n].sort((a, b) => b[1] - a[1] || (a[0] < b[0] ? -1 : 1)).map(x => x[0] + ": " + x[1]).join("\n");
}
the cat and the dog => the: 2\nand: 1\ncat: 1\ndog: 1
Yes yes no => yes: 2\nno: 1
one => one: 1

### Most frequent word
| find the most frequent word | most common word | häufigstes wort
# Returns the word that occurs most often; on a tie the first one in the text.
function run(input) {
  const words = input.toLowerCase().match(/[\p{L}\p{N}']+/gu) || [];
  let best = "", most = 0;
  for (const w of words) {
    const n = words.filter(x => x === w).length;
    if (n > most) { most = n; best = w; }
  }
  return best;
}
a b a c => a
red blue Blue red => red
one => one

### Longest word
| find the longest word | longest word | längstes wort
# Returns the longest word; on a tie the first one.
function run(input) {
  let best = "";
  for (const w of input.match(/[\p{L}\p{N}'-]+/gu) || []) if (w.length > best.length) best = w;
  return best;
}
I love programming daily => programming
ab cd => ab
one, three. => three

### Reverse text
| reverse the text | write the text backwards | text umdrehen | text rückwärts
# Writes a text backwards.
function run(input) {
  return Array.from(input).reverse().join("");
}
abc => cba
Hello you => uoy olleH
a => a

### Reverse words
| reverse the order of the words | words in reverse order | reihenfolge der wörter umdrehen
# Puts the words of a text in reverse order.
function run(input) {
  return input.trim().split(/\s+/).reverse().join(" ");
}
one two three => three two one
hello => hello
a  b => b a

### Palindrome check
| is the text a palindrome | palindrome check | ist es ein palindrom
# Says whether a text reads the same backwards. Spaces, signs and upper case do not count.
function run(input) {
  const t = input.toLowerCase().replace(/[^\p{L}\p{N}]/gu, "");
  return t === Array.from(t).reverse().join("") ? "yes" : "no";
}
Never odd or even => yes
A man a plan => no
Otto => yes

### Anagram check
| are two words anagrams | anagram check | sind die wörter anagramme
# Says whether two words (two lines, or two words in one line) use the same letters.
function run(input) {
  const p = input.trim().split(/\s*\n\s*|\s*,\s*|\s+/);
  const key = w => Array.from(w.toLowerCase()).sort().join("");
  return p.length === 2 && key(p[0]) === key(p[1]) ? "yes" : "no";
}
listen\nsilent => yes
apple pale => no
Dormitory, dirtyroom => yes

### Upper case
| turn the text into capital letters | convert to upper case | großbuchstaben
# Writes a text in capital letters.
function run(input) {
  return input.toUpperCase();
}
hello => HELLO
Ab 1 => AB 1
äu => ÄU

### Lower case
| turn the text into small letters | convert to lower case | kleinbuchstaben
# Writes a text in small letters.
function run(input) {
  return input.toLowerCase();
}
HELLO => hello
Ab 1 => ab 1
ÄU => äu

### Title case
| convert to title case | first letter of every word upper case | jedes wort groß schreiben
# Every word starts with a capital letter, the rest is small.
function run(input) {
  return input.toLowerCase().replace(/(^|[\s\-(])(\p{L})/gu, (m, a, b) => a + b.toUpperCase());
}
hello bIG world => Hello Big World
new-york city => New-York City
a => A

### Swap case
| swap upper and lower case | invert the case | groß und kleinschreibung tauschen
# Turns capital letters into small ones and the other way round.
function run(input) {
  return Array.from(input).map(c => c === c.toUpperCase() ? c.toLowerCase() : c.toUpperCase()).join("");
}
Hello => hELLO
aB1 => Ab1
x Y => X y

### Tidy spaces
| remove extra spaces | remove double spaces | trim the text | doppelte leerzeichen entfernen
# Removes spaces at the ends of lines and double spaces inside.
function run(input) {
  return input.split("\n").map(l => l.trim().replace(/[ \t]+/g, " ")).join("\n").trim();
}
a   b => a b
  hi   => hi
a  b \n  c => a b\nc

### Remove spaces
| remove all spaces | delete all spaces | alle leerzeichen entfernen
# Removes all spaces and line breaks.
function run(input) {
  return input.replace(/\s+/g, "");
}
a b c => abc
hi there => hithere
x => x

### Remove punctuation
| remove punctuation | remove all special characters | satzzeichen entfernen | sonderzeichen entfernen
# Keeps letters, digits and spaces.
function run(input) {
  return input.replace(/[^\p{L}\p{N}\s]/gu, "").replace(/ {2,}/g, " ").trim();
}
Hello, world! => Hello world
it's 5% => its 5
a - b => a b

### Remove digits
| remove all digits | remove the numbers from the text | ziffern entfernen | zahlen aus dem text entfernen
# Removes every digit and tidies the spaces that are left.
function run(input) {
  return input.replace(/\d+/g, "").replace(/ {2,}/g, " ").trim();
}
a1b2 => ab
room 12 b => room b
7 up => up

### Remove duplicate lines
| remove duplicate lines | keep the first of each line | doppelte zeilen entfernen
# Keeps every line only once, in the old order.
function run(input) {
  return [...new Set(input.split("\n"))].join("\n");
}
a\nb\na\nc\nb => a\nb\nc
x => x
1\n1 => 1

### Remove duplicate words
| remove duplicate words | keep every word once | doppelte wörter entfernen
# Keeps every word only once, in the old order.
function run(input) {
  const seen = new Set(), out = [];
  for (const w of input.trim().split(/\s+/)) if (!seen.has(w.toLowerCase())) { seen.add(w.toLowerCase()); out.push(w); }
  return out.join(" ");
}
a b a c => a b c
The the cat => The cat
one => one

### Sort lines
| sort the lines alphabetically | sort lines from a to z | zeilen alphabetisch sortieren
# Sorts the lines from A to Z.
function run(input) {
  return input.split("\n").sort((a, b) => a.localeCompare(b, "de", {sensitivity: "base", numeric: true})).join("\n");
}
pear\napple\nfig => apple\nfig\npear
b\nA\nc => A\nb\nc
x => x

### Sort words
| sort the words alphabetically | words in alphabetical order | wörter alphabetisch sortieren
# Sorts the words of a text from A to Z.
function run(input) {
  return input.trim().split(/\s+/).sort((a, b) => a.localeCompare(b, "de", {sensitivity: "base"})).join(" ");
}
pear apple fig => apple fig pear
b A c => A b c
x => x

### Sort lines by length
| sort the lines by length | shortest line first | zeilen nach länge sortieren
# Sorts the lines by their length, the shortest first.
function run(input) {
  return input.split("\n").map((l, i) => [l, i]).sort((a, b) => a[0].length - b[0].length || a[1] - b[1]).map(x => x[0]).join("\n");
}
ccc\na\nbb => a\nbb\nccc
ab\ncd => ab\ncd
x => x

### Sort numbers
| sort the numbers | numbers from small to large | zahlen sortieren
# Sorts numbers from small to large.
function run(input) {
  return (input.match(/-?\d+(?:\.\d+)?/g) || []).map(Number).sort((a, b) => a - b).join(" ");
}
3 1 2 => 1 2 3
10 -5 2.5 => -5 2.5 10
7 => 7

### Number the lines
| number the lines | add line numbers | zeilen nummerieren
# Puts a number in front of every line.
function run(input) {
  return input.split("\n").map((l, i) => (i + 1) + ". " + l).join("\n");
}
a\nb => 1. a\n2. b
x => 1. x
a\n\nb => 1. a\n2. \n3. b

### List to commas
| join the lines with commas | turn a list into a comma separated line | zeilen mit komma verbinden
# Turns lines into one line separated by commas.
function run(input) {
  return input.split("\n").map(l => l.trim()).filter(Boolean).join(", ");
}
a\nb\nc => a, b, c
x => x
a\n\nb => a, b

### Commas to list
| split a comma separated line into lines | comma separated text to lines | kommas in zeilen umwandeln
# Turns a line with commas into one entry per line.
function run(input) {
  return input.split(/[,;]/).map(l => l.trim()).filter(Boolean).join("\n");
}
a, b,c => a\nb\nc
x => x
a; b => a\nb

### Acronym
| make an acronym | first letters of the words | abkürzung aus den anfangsbuchstaben
# Takes the first letter of every word.
function run(input) {
  return (input.match(/[\p{L}\p{N}]+/gu) || []).map(w => w[0].toUpperCase()).join("");
}
portable network graphics => PNG
For your information => FYI
one => O

### Web address name
| make a slug | text for a web address | slug aus einem text
# Turns a title into the short form used in web addresses.
function run(input) {
  const t = {"ä": "ae", "ö": "oe", "ü": "ue", "ß": "ss"};
  return input.toLowerCase().replace(/[äöüß]/g, c => t[c]).normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "");
}
Hello World! => hello-world
Über uns => ueber-uns
Café 24 => cafe-24

### Camel case
| convert to camel case | snake case to camel case | in camelcase umwandeln
# Turns words or snake_case into camelCase.
function run(input) {
  const w = input.trim().split(/[\s_-]+/).filter(Boolean).map(x => x.toLowerCase());
  return w.map((x, i) => i ? x[0].toUpperCase() + x.slice(1) : x).join("");
}
hello big world => helloBigWorld
my_var_name => myVarName
one => one

### Snake case
| convert to snake case | camel case to snake case | in snake case umwandeln
# Turns words or camelCase into snake_case.
function run(input) {
  return input.trim().replace(/([a-z0-9])([A-Z])/g, "$1_$2").replace(/[\s-]+/g, "_").toLowerCase();
}
helloBigWorld => hello_big_world
Hello World => hello_world
one => one

### Shorten text
| shorten the text to 50 characters | cut the text after 50 characters | text auf 50 zeichen kürzen
# Cuts a text after 50 characters at the end of a word and adds three dots.
function run(input) {
  const t = input.trim();
  if (t.length <= 50) return t;
  const cut = t.slice(0, 50);
  return (/\s/.test(t[50]) || !cut.includes(" ") ? cut : cut.slice(0, cut.lastIndexOf(" "))).trim() + "...";
}
short text => short text
one two three four five six seven eight nine ten eleven twelve => one two three four five six seven eight nine ten...
aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa => aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa...

### Wrap text
| wrap the text at 40 characters | break long lines | text nach 40 zeichen umbrechen
# Breaks a text into lines of at most 40 characters without cutting words.
function run(input) {
  const out = [];
  for (const para of input.split("\n")) {
    let line = "";
    for (const w of para.split(/\s+/).filter(Boolean)) {
      if (line && (line + " " + w).length > 40) { out.push(line); line = w; } else line = line ? line + " " + w : w;
    }
    out.push(line);
  }
  return out.join("\n");
}
short => short
the quick brown fox jumps over the lazy dog again => the quick brown fox jumps over the lazy\ndog again
a\nb => a\nb

### Caesar cipher
| caesar cipher | shift the letters by 3 | encrypt with a caesar cipher | cäsar verschlüsselung
# Shifts every letter. First line: how far (minus shifts back). Then the text. Without a number it shifts by 3.
function run(input) {
  const m = /^\s*(-?\d+)\s*\n([\s\S]*)$/.exec(input);
  const k = m ? Number(m[1]) : 3, text = m ? m[2] : input;
  return text.replace(/[a-z]/gi, c => {
    const b = c < "a" ? 65 : 97;
    return String.fromCharCode((((c.charCodeAt(0) - b + k) % 26) + 26) % 26 + b);
  });
}
3\nabc xyz => def abc
-3\ndef abc => abc xyz
Hello => Khoor

### ROT13
| rot13 | encode with rot13
# Shifts every letter by 13. Used twice it gives the text back.
function run(input) {
  return input.replace(/[a-z]/gi, c => String.fromCharCode(c.charCodeAt(0) + (c.toLowerCase() < "n" ? 13 : -13)));
}
Hello => Uryyb
Uryyb => Hello
abc nop => nop abc

### Morse code
| text to morse code | convert to morse | text in morsezeichen umwandeln
# Writes a text in Morse code; words are separated by a slash.
function run(input) {
  const m = {a: ".-", b: "-...", c: "-.-.", d: "-..", e: ".", f: "..-.", g: "--.", h: "....", i: "..", j: ".---", k: "-.-", l: ".-..", m: "--", n: "-.", o: "---", p: ".--.", q: "--.-", r: ".-.", s: "...", t: "-", u: "..-", v: "...-", w: ".--", x: "-..-", y: "-.--", z: "--..",
    0: "-----", 1: ".----", 2: "..---", 3: "...--", 4: "....-", 5: ".....", 6: "-....", 7: "--...", 8: "---..", 9: "----."};
  return input.toLowerCase().trim().split(/\s+/).map(w => Array.from(w).map(c => m[c]).filter(Boolean).join(" ")).join(" / ");
}
SOS => ... --- ...
hi you => .... .. / -.-- --- ..-
a1 => .- .----

### Read Morse code
| morse code to text | decode morse code | morsezeichen in text umwandeln
# Turns Morse code back into a text.
function run(input) {
  const code = ".- -... -.-. -.. . ..-. --. .... .. .--- -.- .-.. -- -. --- .--. --.- .-. ... - ..- ...- .-- -..- -.-- --.. ----- .---- ..--- ...-- ....- ..... -.... --... ---.. ----.".split(" ");
  const sign = "abcdefghijklmnopqrstuvwxyz0123456789";
  return input.trim().split(/\s*\/\s*/).map(w => w.split(/\s+/).map(c => { const i = code.indexOf(c); return i < 0 ? "?" : sign[i]; }).join("")).join(" ");
}
... --- ... => sos
.... .. / -.-- --- ..- => hi you
.- .---- => a1

### Text to binary
| text to binary | convert text into zeros and ones | text in binär umwandeln
# Writes every character as eight zeros and ones.
function run(input) {
  return Array.from(input).map(c => c.codePointAt(0).toString(2).padStart(8, "0")).join(" ");
}
A => 01000001
Hi => 01001000 01101001
1 => 00110001

### Binary to text
| binary to text | zeros and ones to text | binär in text umwandeln
# Turns groups of zeros and ones back into a text.
function run(input) {
  return input.trim().split(/\s+/).filter(b => /^[01]+$/.test(b)).map(b => String.fromCodePoint(parseInt(b, 2))).join("");
}
01000001 => A
01001000 01101001 => Hi
00110001 => 1

### Find numbers
| extract all numbers from the text | list the numbers in the text | zahlen aus dem text herausholen
# Lists all numbers of a text.
function run(input) {
  return (input.match(/-?\d+(?:[.,]\d+)?/g) || []).join("\n") || "nothing found";
}
3 apples and 12 pears => 3\n12
costs 4.50 or 5,20 => 4.50\n5,20
none => nothing found

### Add up numbers
| add up all numbers in the text | sum of the numbers | alle zahlen im text addieren | summe der zahlen
# Adds up all numbers of a text.
function run(input) {
  const sum = (input.match(/-?\d+(?:\.\d+)?/g) || []).reduce((a, x) => a + Number(x), 0);
  return String(Math.round(sum * 1e9) / 1e9);
}
3 apples and 4 pears, 10 total => 17
1.5 2.25 => 3.75
none => 0

### Find e-mail addresses
| extract all email addresses | find the e-mail addresses | e-mail-adressen herausholen
# Lists every e-mail address of a text once.
function run(input) {
  return [...new Set(input.match(/[\w.+-]+@[\w-]+(?:\.[\w-]+)+/g) || [])].join("\n") || "nothing found";
}
write to a@b.com or c.d@e.org. => a@b.com\nc.d@e.org
a@b.com a@b.com => a@b.com
none => nothing found

### Find links
| extract all links | find the web addresses | links aus dem text herausholen
# Lists every web address of a text once.
function run(input) {
  return [...new Set((input.match(/https?:\/\/[^\s<>"')\]]+/g) || []).map(u => u.replace(/[.,;:!?]+$/, "")))].join("\n") || "nothing found";
}
see https://a.com/x and http://b.org. => https://a.com/x\nhttp://b.org
https://a.com https://a.com => https://a.com
none => nothing found

### Find hashtags
| extract all hashtags | list the hashtags | hashtags herausholen
# Lists every hashtag of a text once.
function run(input) {
  return [...new Set(input.match(/#[\p{L}\p{N}_]+/gu) || [])].join("\n") || "nothing found";
}
nice #sun and #sea => #sun\n#sea
#a #a => #a
none => nothing found

### Average
| average of the numbers | mean of the numbers | durchschnitt der zahlen | mittelwert
# The average of all numbers, with at most two decimals.
function run(input) {
  const n = (input.match(/-?\d+(?:\.\d+)?/g) || []).map(Number);
  return n.length ? String(Math.round(n.reduce((a, x) => a + x, 0) / n.length * 100) / 100) : "no numbers";
}
1 2 3 4 => 2.5
10 => 10
1 1 2 => 1.33

### Median
| median of the numbers | middle value of the numbers | median der zahlen
# The value in the middle of the sorted numbers.
function run(input) {
  const n = (input.match(/-?\d+(?:\.\d+)?/g) || []).map(Number).sort((a, b) => a - b), m = n.length >> 1;
  return n.length ? String(n.length % 2 ? n[m] : (n[m - 1] + n[m]) / 2) : "no numbers";
}
3 1 2 => 2
4 1 2 3 => 2.5
7 => 7

### Smallest and largest number
| smallest and largest number | minimum and maximum | kleinste und größte zahl
# Finds the smallest and the largest number.
function run(input) {
  const n = (input.match(/-?\d+(?:\.\d+)?/g) || []).map(Number);
  return n.length ? "smallest " + Math.min(...n) + ", largest " + Math.max(...n) : "no numbers";
}
3 1 2 => smallest 1, largest 3
-5 10.5 => smallest -5, largest 10.5
7 => smallest 7, largest 7

### Prime check
| is the number prime | prime number check | ist die zahl eine primzahl
# Says whether a number is prime.
function run(input) {
  const n = Number(input.trim());
  if (!Number.isInteger(n) || n < 2) return "no";
  for (let i = 2; i * i <= n; i++) if (n % i === 0) return "no";
  return "yes";
}
7 => yes
9 => no
1 => no

### Prime numbers up to a limit
| list all prime numbers up to a number | prime numbers up to 100 | alle primzahlen bis zu einer zahl
# Lists all prime numbers up to the given number.
function run(input) {
  const n = Math.min(100000, Number(input.trim())), out = [];
  for (let i = 2; i <= n; i++) {
    let prime = true;
    for (const p of out) { if (p * p > i) break; if (i % p === 0) { prime = false; break; } }
    if (prime) out.push(i);
  }
  return out.join(" ");
}
10 => 2 3 5 7
2 => 2
20 => 2 3 5 7 11 13 17 19

### Prime factors
| prime factors of a number | factorise a number | primfaktoren einer zahl
# Splits a number into its prime factors.
function run(input) {
  let n = Number(input.trim()); const out = [];
  for (let i = 2; i * i <= n; i++) while (n % i === 0) { out.push(i); n /= i; }
  if (n > 1) out.push(n);
  return out.join(" x ");
}
12 => 2 x 2 x 3
97 => 97
100 => 2 x 2 x 5 x 5

### Divisors
| all divisors of a number | list the divisors | alle teiler einer zahl
# Lists all divisors of a number.
function run(input) {
  const n = Math.abs(Number(input.trim())), low = [], high = [];
  for (let i = 1; i * i <= n; i++) if (n % i === 0) { low.push(i); if (i * i !== n) high.unshift(n / i); }
  return low.concat(high).join(" ");
}
12 => 1 2 3 4 6 12
9 => 1 3 9
1 => 1

### Greatest common divisor
| greatest common divisor | gcd of two numbers | größter gemeinsamer teiler | ggt
# The greatest common divisor of two or more numbers.
function run(input) {
  const g = (a, b) => b ? g(b, a % b) : a;
  return String((input.match(/\d+/g) || []).map(Number).reduce(g, 0));
}
12 18 => 6
7 5 => 1
8 12 20 => 4

### Least common multiple
| least common multiple | lcm of two numbers | kleinstes gemeinsames vielfaches | kgv
# The least common multiple of two or more numbers.
function run(input) {
  const g = (a, b) => b ? g(b, a % b) : a;
  return String((input.match(/\d+/g) || []).map(Number).reduce((a, b) => a / g(a, b) * b, 1));
}
4 6 => 12
3 5 => 15
2 3 4 => 12

### Factorial
| factorial of a number | fakultät einer zahl
# The factorial of a whole number, exact also for large ones.
function run(input) {
  const n = Number(input.trim());
  if (!Number.isInteger(n) || n < 0 || n > 500) return "a whole number from 0 to 500, please";
  let r = 1n;
  for (let i = 2n; i <= BigInt(n); i++) r *= i;
  return String(r);
}
5 => 120
0 => 1
20 => 2432902008176640000

### Fibonacci numbers
| the first fibonacci numbers | fibonacci sequence | fibonacci folge | die ersten fibonacci zahlen
# Lists the first n Fibonacci numbers, starting with 0.
function run(input) {
  const n = Math.min(300, Number(input.trim())), out = [];
  let a = 0n, b = 1n;
  for (let i = 0; i < n; i++) { out.push(a); [a, b] = [b, a + b]; }
  return out.join(" ");
}
8 => 0 1 1 2 3 5 8 13
1 => 0
2 => 0 1

### FizzBuzz
| fizzbuzz | fizz buzz up to a number
# Counts up to n; multiples of 3 become Fizz, of 5 Buzz, of both FizzBuzz.
function run(input) {
  const out = [];
  for (let i = 1; i <= Math.min(10000, Number(input.trim())); i++) out.push((i % 3 ? "" : "Fizz") + (i % 5 ? "" : "Buzz") || String(i));
  return out.join("\n");
}
5 => 1\n2\nFizz\n4\nBuzz
3 => 1\n2\nFizz
1 => 1

### Multiplication table
| multiplication table of a number | times table | einmaleins einer zahl
# Writes the times table of a number from 1 to 10.
function run(input) {
  const n = Number(input.trim().replace(",", ".")), out = [];
  for (let i = 1; i <= 10; i++) out.push(i + " x " + n + " = " + Math.round(i * n * 1e9) / 1e9);
  return out.join("\n");
}
7 => 1 x 7 = 7\n2 x 7 = 14\n3 x 7 = 21\n4 x 7 = 28\n5 x 7 = 35\n6 x 7 = 42\n7 x 7 = 49\n8 x 7 = 56\n9 x 7 = 63\n10 x 7 = 70
1 => 1 x 1 = 1\n2 x 1 = 2\n3 x 1 = 3\n4 x 1 = 4\n5 x 1 = 5\n6 x 1 = 6\n7 x 1 = 7\n8 x 1 = 8\n9 x 1 = 9\n10 x 1 = 10

### Digit sum
| sum of the digits | digit sum | quersumme
# Adds up the digits of a number.
function run(input) {
  return String((input.match(/\d/g) || []).reduce((a, d) => a + Number(d), 0));
}
345 => 12
7 => 7
1005 => 6

### Number to Roman numerals
| convert a number to roman numerals | number to roman | zahl in römische zahl umwandeln
# Writes a number from 1 to 3999 in Roman numerals.
function run(input) {
  let n = Number(input.trim()), out = "";
  if (!Number.isInteger(n) || n < 1 || n > 3999) return "a whole number from 1 to 3999, please";
  const v = [1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1], s = ["M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"];
  v.forEach((x, i) => { while (n >= x) { out += s[i]; n -= x; } });
  return out;
}
4 => IV
1994 => MCMXCIV
2026 => MMXXVI

### Roman numerals to number
| convert roman numerals to a number | roman to number | römische zahl in zahl umwandeln
# Reads a Roman numeral.
function run(input) {
  const v = {I: 1, V: 5, X: 10, L: 50, C: 100, D: 500, M: 1000}, t = input.trim().toUpperCase();
  let sum = 0;
  for (let i = 0; i < t.length; i++) sum += v[t[i]] < (v[t[i + 1]] || 0) ? -v[t[i]] : v[t[i]];
  return String(sum);
}
IV => 4
MCMXCIV => 1994
mmxxvi => 2026

### Decimal to binary
| convert a decimal number to binary | number to binary | dezimalzahl in binärzahl umwandeln
# Writes a whole number in the binary system.
function run(input) {
  return Number(input.trim()).toString(2);
}
5 => 101
255 => 11111111
0 => 0

### Binary to decimal
| convert a binary number to decimal | binary to number | binärzahl in dezimalzahl umwandeln
# Reads a binary number.
function run(input) {
  return String(parseInt(input.trim(), 2));
}
101 => 5
11111111 => 255
0 => 0

### Decimal to hexadecimal
| convert a decimal number to hexadecimal | number to hex | dezimalzahl in hexadezimal umwandeln
# Writes a whole number in the hexadecimal system.
function run(input) {
  return Number(input.trim()).toString(16).toUpperCase();
}
255 => FF
16 => 10
0 => 0

### Hexadecimal to decimal
| convert a hexadecimal number to decimal | hex to number | hexadezimal in dezimalzahl umwandeln
# Reads a hexadecimal number.
function run(input) {
  return String(parseInt(input.trim().replace(/^(?:0x|#)/i, ""), 16));
}
FF => 255
0x10 => 16
0 => 0

### Colour code to RGB
| hex colour to rgb | convert a hex color code to rgb | farbcode in rgb umwandeln
# Turns a colour code like #FF8800 into red, green and blue.
function run(input) {
  let h = input.trim().replace(/^#/, "");
  if (h.length === 3) h = Array.from(h).map(c => c + c).join("");
  return [0, 2, 4].map(i => parseInt(h.slice(i, i + 2), 16)).join(", ");
}
#FF8800 => 255, 136, 0
000000 => 0, 0, 0
#fff => 255, 255, 255

### Percentage of a number
| percentage of a number | how much is a percentage | prozent einer zahl ausrechnen
# Works out "20 % of 50". The first number is the percentage, the second the whole.
function run(input) {
  const [p, n] = (input.replace(/,/g, ".").match(/-?\d+(?:\.\d+)?/g) || []).map(Number);
  return String(Math.round(p * n) / 100);
}
20 % of 50 => 10
7.5 200 => 15
100 3 => 3

### Percentage change
| percentage change between two numbers | percent increase | prozentuale veränderung
# How many percent the second number is above or below the first.
function run(input) {
  const [a, b] = (input.replace(/,/g, ".").match(/-?\d+(?:\.\d+)?/g) || []).map(Number);
  const c = Math.round((b - a) / Math.abs(a) * 1000) / 10;
  return (c > 0 ? "+" : "") + c + " %";
}
50 60 => +20 %
200 150 => -25 %
10 10 => 0 %

### Discount
| price after a discount | discount calculator | preis nach rabatt
# First number: price, second: discount in percent. Gives the new price and what is saved.
function run(input) {
  const [p, d] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  const off = Math.round(p * d) / 100;
  return "new price " + (p - off).toFixed(2) + ", saved " + off.toFixed(2);
}
80 25 => new price 60.00, saved 20.00
19.99 10 => new price 17.99, saved 2.00
100 0 => new price 100.00, saved 0.00

### Net to gross
| add vat to a price | net to gross | mehrwertsteuer aufschlagen | netto in brutto
# First number: net price, second: VAT in percent (19 without one).
function run(input) {
  const [n, v = 19] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  const tax = Math.round(n * v) / 100;
  return "gross " + (n + tax).toFixed(2) + ", VAT " + tax.toFixed(2);
}
100 => gross 119.00, VAT 19.00
50 7 => gross 53.50, VAT 3.50
200 20 => gross 240.00, VAT 40.00

### Gross to net
| take vat out of a price | gross to net | mehrwertsteuer herausrechnen | brutto in netto
# First number: gross price, second: VAT in percent (19 without one).
function run(input) {
  const [g, v = 19] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  const net = Math.round(g / (1 + v / 100) * 100) / 100;
  return "net " + net.toFixed(2) + ", VAT " + (g - net).toFixed(2);
}
119 => net 100.00, VAT 19.00
53.5 7 => net 50.00, VAT 3.50
240 20 => net 200.00, VAT 40.00

### Tip and split
| tip calculator | split the bill with tip | trinkgeld ausrechnen | rechnung teilen
# Bill, tip in percent, number of people. Gives the total and the share of each person.
function run(input) {
  const [b, t = 10, p = 1] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  const total = Math.round(b * (100 + t)) / 100;
  return "total " + total.toFixed(2) + ", each " + (Math.ceil(total / p * 100 - 1e-6) / 100).toFixed(2);
}
50 10 2 => total 55.00, each 27.50
100 0 3 => total 100.00, each 33.34
20 => total 22.00, each 22.00

### Compound interest
| compound interest | savings with interest | zinseszins ausrechnen
# Start amount, interest per year in percent, years. Gives the amount at the end.
function run(input) {
  const [a, p, y] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  return (a * Math.pow(1 + p / 100, y)).toFixed(2);
}
1000 5 10 => 1628.89
100 10 1 => 110.00
500 0 3 => 500.00

### Loan rate
| monthly rate of a loan | loan calculator | monatliche rate eines kredits
# Loan amount, interest per year in percent, months. Gives the monthly rate and what the loan costs.
function run(input) {
  const [a, p, m] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  const i = p / 1200, r = i ? a * i / (1 - Math.pow(1 + i, -m)) : a / m;
  return "monthly " + r.toFixed(2) + ", interest in total " + (r * m - a).toFixed(2);
}
10000 6 12 => monthly 860.66, interest in total 327.97
1200 0 12 => monthly 100.00, interest in total 0.00
5000 5 24 => monthly 219.36, interest in total 264.57

### Body mass index
| body mass index | bmi calculator | bmi berechnen
# Weight in kg, height in m or cm. Gives the BMI with one decimal.
function run(input) {
  let [w, h] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  if (h > 3) h /= 100;
  return (w / (h * h)).toFixed(1);
}
70 1.75 => 22.9
80 180 => 24.7
60 1,65 => 22.0

### Fuel consumption
| fuel consumption per 100 km | average fuel consumption | spritverbrauch berechnen
# Kilometres, litres and, if known, the price per litre.
function run(input) {
  const [k, l, p] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  return (l / k * 100).toFixed(1) + " l per 100 km" + (p ? ", cost " + (l * p).toFixed(2) : "");
}
500 35 => 7.0 l per 100 km
400 30 1.80 => 7.5 l per 100 km, cost 54.00
100 6.5 => 6.5 l per 100 km

### Celsius to Fahrenheit
| convert celsius to fahrenheit | celsius in fahrenheit umrechnen
# Turns degrees Celsius into Fahrenheit, with one decimal.
function run(input) {
  return (parseFloat(input.replace(",", ".")) * 9 / 5 + 32).toFixed(1);
}
100 => 212.0
0 => 32.0
-40 => -40.0

### Fahrenheit to Celsius
| convert fahrenheit to celsius | fahrenheit in celsius umrechnen
# Turns degrees Fahrenheit into Celsius, with one decimal.
function run(input) {
  return ((parseFloat(input.replace(",", ".")) - 32) * 5 / 9).toFixed(1);
}
212 => 100.0
32 => 0.0
-40 => -40.0

### Kilometres to miles
| convert kilometres to miles | kilometers to miles | kilometer in meilen umrechnen
# Turns kilometres into miles, with two decimals.
function run(input) {
  return (parseFloat(input.replace(",", ".")) * 0.621371192).toFixed(2);
}
10 => 6.21
1 => 0.62
42.195 => 26.22

### Miles to kilometres
| convert miles to kilometres | miles to kilometers | meilen in kilometer umrechnen
# Turns miles into kilometres, with two decimals.
function run(input) {
  return (parseFloat(input.replace(",", ".")) * 1.609344).toFixed(2);
}
1 => 1.61
10 => 16.09
26.2 => 42.16

### Kilograms to pounds
| convert kilograms to pounds | kg to lbs | kilogramm in pfund lbs umrechnen
# Turns kilograms into pounds (lb), with two decimals.
function run(input) {
  return (parseFloat(input.replace(",", ".")) * 2.20462262).toFixed(2);
}
1 => 2.20
70 => 154.32
0 => 0.00

### Pounds to kilograms
| convert pounds to kilograms | lbs to kg | pfund lbs in kilogramm umrechnen
# Turns pounds (lb) into kilograms, with two decimals.
function run(input) {
  return (parseFloat(input.replace(",", ".")) * 0.45359237).toFixed(2);
}
1 => 0.45
150 => 68.04
0 => 0.00

### Centimetres to inches
| convert centimetres to inches | cm to inch | zentimeter in zoll umrechnen
# Turns centimetres into inches, with two decimals.
function run(input) {
  return (parseFloat(input.replace(",", ".")) / 2.54).toFixed(2);
}
2.54 => 1.00
100 => 39.37
0 => 0.00

### Inches to centimetres
| convert inches to centimetres | inch to cm | zoll in zentimeter umrechnen
# Turns inches into centimetres, with two decimals.
function run(input) {
  return (parseFloat(input.replace(",", ".")) * 2.54).toFixed(2);
}
1 => 2.54
27 => 68.58
0 => 0.00

### Kilometres per hour to metres per second
| convert km/h to m/s | kilometres per hour to metres per second | km/h in m/s umrechnen
# Turns km/h into m/s, with two decimals.
function run(input) {
  return (parseFloat(input.replace(",", ".")) / 3.6).toFixed(2);
}
36 => 10.00
100 => 27.78
0 => 0.00

### Seconds to time
| convert seconds to hours minutes and seconds | seconds to time | sekunden in stunden und minuten umrechnen
# Turns seconds into h:mm:ss.
function run(input) {
  const s = Math.round(parseFloat(input));
  return Math.floor(s / 3600) + ":" + String(Math.floor(s / 60) % 60).padStart(2, "0") + ":" + String(s % 60).padStart(2, "0");
}
3661 => 1:01:01
59 => 0:00:59
7200 => 2:00:00

### Minutes to hours
| convert minutes to hours and minutes | minutes to hours | minuten in stunden umrechnen
# Turns minutes into hours and minutes.
function run(input) {
  const m = Math.round(parseFloat(input));
  return Math.floor(m / 60) + " h " + (m % 60) + " min";
}
135 => 2 h 15 min
60 => 1 h 0 min
45 => 0 h 45 min

### Add up times
| add up times | sum of hours and minutes | uhrzeiten addieren | arbeitszeiten zusammenrechnen
# Adds up times like 1:30 and 2:45, one or more per line.
function run(input) {
  let m = 0;
  for (const t of input.match(/\d+:\d{2}/g) || []) { const [h, x] = t.split(":").map(Number); m += h * 60 + x; }
  return Math.floor(m / 60) + ":" + String(m % 60).padStart(2, "0");
}
1:30 2:45 => 4:15
0:50\n0:20 => 1:10
8:00 => 8:00

### Time between two clock times
| time between two times | how long from one time to another | zeit zwischen zwei uhrzeiten
# Start and end like 22:30 and 6:15. An earlier end is taken as the next day.
function run(input) {
  const [a, b] = (input.match(/\d{1,2}:\d{2}/g) || []).map(t => { const [h, m] = t.split(":").map(Number); return h * 60 + m; });
  const d = (b - a + 1440) % 1440;
  return Math.floor(d / 60) + ":" + String(d % 60).padStart(2, "0");
}
8:00 16:30 => 8:30
22:30 6:15 => 7:45
12:00 12:00 => 0:00

### 24-hour to 12-hour clock
| convert 24 hour time to 12 hour time | 24h to am pm | uhrzeit in am pm umwandeln
# Turns 15:30 into 3:30 PM.
function run(input) {
  const [h, m] = input.trim().split(":").map(Number);
  return (h % 12 || 12) + ":" + String(m).padStart(2, "0") + (h < 12 ? " AM" : " PM");
}
15:30 => 3:30 PM
0:05 => 12:05 AM
12:00 => 12:00 PM

### Leap year
| is the year a leap year | leap year check | ist das jahr ein schaltjahr
# Says whether a year is a leap year.
function run(input) {
  const y = Number(input.trim());
  return y % 4 === 0 && y % 100 !== 0 || y % 400 === 0 ? "yes" : "no";
}
2024 => yes
1900 => no
2000 => yes

### Days between two dates
| days between two dates | how many days from one date to another | tage zwischen zwei daten
# Counts the days between two dates. Works with 2024-12-31 and 31.12.2024.
function run(input) {
  const d = [];
  for (const m of input.matchAll(/(\d{4})-(\d{1,2})-(\d{1,2})|(\d{1,2})\.(\d{1,2})\.(\d{4})/g)) d.push(m[1] ? Date.UTC(m[1], m[2] - 1, m[3]) : Date.UTC(m[6], m[5] - 1, m[4]));
  return d.length === 2 ? String(Math.abs(Math.round((d[1] - d[0]) / 86400000))) : "two dates, please";
}
2024-02-28 2024-03-01 => 2
31.12.2024\n01.01.2025 => 1
2024-01-01 2024-01-01 => 0

### Weekday of a date
| weekday of a date | what day of the week is a date | wochentag eines datums
# Names the weekday of a date like 2026-12-26 or 26.12.2026.
function run(input) {
  const m = /(\d{4})-(\d{1,2})-(\d{1,2})|(\d{1,2})\.(\d{1,2})\.(\d{4})/.exec(input);
  if (!m) return "a date like 2026-12-26, please";
  const d = new Date(m[1] ? Date.UTC(m[1], m[2] - 1, m[3]) : Date.UTC(m[6], m[5] - 1, m[4]));
  return ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"][d.getUTCDay()];
}
2026-12-26 => Saturday
01.01.2024 => Monday
2000-01-01 => Saturday

### Add days to a date
| add days to a date | date in a number of days | tage zu einem datum addieren
# A date and a number of days (minus goes back). Gives the new date.
function run(input) {
  const m = /(\d{4})-(\d{1,2})-(\d{1,2})\s+([+-]?\d+)/.exec(input) || (x => x && [x[0], x[3], x[2], x[1], x[4]])(/(\d{1,2})\.(\d{1,2})\.(\d{4})\s+([+-]?\d+)/.exec(input));
  if (!m) return "a date and a number of days, please";
  return new Date(Date.UTC(m[1], m[2] - 1, Number(m[3]) + Number(m[4]))).toISOString().slice(0, 10);
}
2024-02-28 2 => 2024-03-01
31.12.2024 1 => 2025-01-01
2024-03-01 -1 => 2024-02-29

### Age on a date
| age from the date of birth | how old is someone | alter aus dem geburtsdatum
# Date of birth and another date. Gives the age in full years on that date.
function run(input) {
  const d = [];
  for (const m of input.matchAll(/(\d{4})-(\d{1,2})-(\d{1,2})|(\d{1,2})\.(\d{1,2})\.(\d{4})/g)) d.push((m[1] ? [m[1], m[2], m[3]] : [m[6], m[5], m[4]]).map(Number));
  if (d.length !== 2) return "two dates, please";
  const [b, t] = d;
  return String(t[0] - b[0] - (t[1] < b[1] || t[1] === b[1] && t[2] < b[2] ? 1 : 0));
}
2000-05-10 2024-05-09 => 23
10.05.2000 10.05.2024 => 24
1990-12-31 2026-12-26 => 35

### Date to other form
| convert the date format | german date to iso date | datumsformat umwandeln
# Turns 31.12.2024 into 2024-12-31 and the other way round, everywhere in a text.
function run(input) {
  const two = x => String(x).padStart(2, "0");
  return input.replace(/(\d{4})-(\d{1,2})-(\d{1,2})|(\d{1,2})\.(\d{1,2})\.(\d{4})/g, (m, y, a, b, d, e, f) => y ? two(b) + "." + two(a) + "." + y : f + "-" + two(e) + "-" + two(d));
}
31.12.2024 => 2024-12-31
2024-12-31 => 31.12.2024
from 1.2.2024 on => from 2024-02-01 on

### E-mail check
| is it a valid email address | check an email address | e-mail-adresse prüfen
# Says whether a text has the form of an e-mail address.
function run(input) {
  return /^[\w.+-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)*\.[a-z]{2,}$/i.test(input.trim()) && !/\.\.|^\.|\.@/.test(input.trim()) ? "yes" : "no";
}
a.b@c.com => yes
a@b => no
a..b@c.com => no

### IBAN check
| is the iban valid | check an iban | iban prüfen
# Checks the check digits of an IBAN.
function run(input) {
  const t = input.replace(/\s/g, "").toUpperCase();
  if (!/^[A-Z]{2}\d{2}[A-Z0-9]{11,30}$/.test(t)) return "no";
  const digits = (t.slice(4) + t.slice(0, 4)).replace(/[A-Z]/g, c => String(c.charCodeAt(0) - 55));
  let r = 0;
  for (const d of digits) r = (r * 10 + Number(d)) % 97;
  return r === 1 ? "yes" : "no";
}
DE89 3704 0044 0532 0130 00 => yes
DE89 3704 0044 0532 0130 01 => no
hello => no

### Password strength
| check how strong a password is | password strength | passwortstärke prüfen
# Rates a password by length and kinds of characters.
function run(input) {
  const kinds = [/[a-z]/, /[A-Z]/, /\d/, /[^A-Za-z0-9]/].filter(r => r.test(input)).length;
  const p = (input.length >= 8 ? 1 : 0) + (input.length >= 12 ? 1 : 0) + (kinds >= 3 ? 1 : 0) + (kinds === 4 ? 1 : 0);
  return ["very weak", "weak", "medium", "strong", "very strong"][input.length < 8 ? 0 : p];
}
abc => very weak
abcdefgh => weak
Abcdef12! => strong

### Table from CSV
| turn csv into a table | csv to table | csv in eine tabelle umwandeln
# Lines up the columns of comma or semicolon separated lines.
function run(input) {
  const rows = input.trim().split("\n").map(l => l.split(l.includes(";") ? ";" : ",").map(c => c.trim()));
  const w = rows.reduce((a, r) => { r.forEach((c, i) => a[i] = Math.max(a[i] || 0, c.length)); return a; }, []);
  return rows.map(r => r.map((c, i) => i < r.length - 1 ? c.padEnd(w[i]) : c).join(" | ")).join("\n");
}
name,age\nAnna,9\nBo,12 => name | age\nAnna | 9\nBo   | 12
a;b => a | b
x => x

### Markdown table from CSV
| csv to markdown table | make a markdown table | markdown tabelle aus csv
# Turns comma or semicolon separated lines into a Markdown table.
function run(input) {
  const rows = input.trim().split("\n").map(l => "| " + l.split(l.includes(";") ? ";" : ",").map(c => c.trim()).join(" | ") + " |");
  rows.splice(1, 0, "|" + " --- |".repeat(rows[0].split(" | ").length));
  return rows.join("\n");
}
a,b\n1,2 => | a | b |\n| --- | --- |\n| 1 | 2 |
x => | x |\n| --- |
a;b => | a | b |\n| --- | --- |

### Tidy JSON
| format json | pretty print json | json schön formatieren
# Writes JSON with line breaks and indents, or says what is wrong with it.
function run(input) {
  try { return JSON.stringify(JSON.parse(input), null, 2); } catch (e) { return "not valid JSON"; }
}
{"a":1} => {\n  "a": 1\n}
[1,2] => [\n  1,\n  2\n]
{a => not valid JSON

### Split names
| split full names into first and last name | first and last name | vorname und nachname trennen
# Writes "Last name, First name" for every line.
function run(input) {
  return input.split("\n").map(l => { const p = l.trim().split(/\s+/); return p.length > 1 ? p[p.length - 1] + ", " + p.slice(0, -1).join(" ") : l.trim(); }).join("\n");
}
Anna Maria Berg => Berg, Anna Maria
Bo Lee\nAda => Lee, Bo\nAda
Eva Klein => Klein, Eva

### Difference of two lists
| compare two lists | what is missing in the second list | zwei listen vergleichen
# Two lists, separated by an empty line. Says what stands only in one of them.
function run(input) {
  const [a = [], b = []] = input.split(/\n\s*\n/).map(p => p.split("\n").map(x => x.trim()).filter(Boolean));
  const only = (x, y) => x.filter(i => !y.includes(i)).join(", ") || "nothing";
  return "only in the first: " + only(a, b) + "\nonly in the second: " + only(b, a);
}
a\nb\n\nb\nc => only in the first: a\nonly in the second: c
a\n\na => only in the first: nothing\nonly in the second: nothing
x\ny\n\nx => only in the first: y\nonly in the second: nothing

### Edit distance
| how similar are two words | levenshtein distance | wie ähnlich sind zwei wörter
# Counts how many letters must be changed, added or removed to turn the first line into the second.
function run(input) {
  const [a, b = ""] = input.split("\n").map(x => x.trim());
  let row = Array.from({length: b.length + 1}, (x, i) => i);
  for (let i = 1; i <= a.length; i++) {
    const next = [i];
    for (let j = 1; j <= b.length; j++) next[j] = Math.min(next[j - 1] + 1, row[j] + 1, row[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    row = next;
  }
  return String(row[b.length]);
}
kitten\nsitting => 3
abc\nabc => 0
house\nmouse => 1

### Calculator
| calculator | work out a calculation | taschenrechner | rechenausdruck ausrechnen
# Works out + - * / ^ and brackets, for example 2 + 3 * (4 - 1).
function run(input) {
  const t = input.replace(/,/g, ".").replace(/[×x]/g, "*").replace(/[÷:]/g, "/").replace(/\s/g, "");
  let i = 0;
  const sum = () => { let v = product(); while (t[i] === "+" || t[i] === "-") v = t[i++] === "+" ? v + product() : v - product(); return v; };
  const product = () => { let v = sign(); while (t[i] === "*" || t[i] === "/") v = t[i++] === "*" ? v * sign() : v / sign(); return v; };
  const sign = () => { if (t[i] === "-") { i++; return -sign(); } const b = atom(); if (t[i] === "^") { i++; return Math.pow(b, sign()); } return b; };
  const atom = () => {
    if (t[i] === "(") { i++; const v = sum(); if (t[i++] !== ")") throw new Error("a bracket is missing"); return v; }
    const m = /^\d+(?:\.\d+)?/.exec(t.slice(i));
    if (!m) throw new Error("I cannot read this at: " + t.slice(i, i + 8));
    i += m[0].length; return Number(m[0]);
  };
  const v = sum();
  if (i < t.length) throw new Error("I cannot read this at: " + t.slice(i, i + 8));
  return Number.isFinite(v) ? String(Math.round(v * 1e10) / 1e10) : "not possible";
}
2 + 3 * (4 - 1) => 11
10 / 4 => 2.5
-2^2 + 1 => -3

### Average grade
| average grade | grade point average | notendurchschnitt
# The average of all grades, with one decimal.
function run(input) {
  const n = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  return n.length ? (n.reduce((a, x) => a + x, 0) / n.length).toFixed(1) : "no grades";
}
1 2 3 => 2.0
1,5 2,5 => 2.0
2 3 3 => 2.7

### Area of a circle
| area of a circle | circle area and circumference | fläche eines kreises | kreisfläche
# From the radius: area and circumference with two decimals.
function run(input) {
  const r = parseFloat(input.replace(",", "."));
  return "area " + (Math.PI * r * r).toFixed(2) + ", circumference " + (2 * Math.PI * r).toFixed(2);
}
1 => area 3.14, circumference 6.28
5 => area 78.54, circumference 31.42
0 => area 0.00, circumference 0.00

### Third side of a triangle
| hypotenuse of a triangle | pythagoras | hypotenuse berechnen
# From the two short sides of a right triangle: the long side with two decimals.
function run(input) {
  const [a, b] = (input.replace(/,/g, ".").match(/\d+(?:\.\d+)?/g) || []).map(Number);
  return Math.hypot(a, b).toFixed(2);
}
3 4 => 5.00
1 1 => 1.41
5 12 => 13.00

### Number in words
| write a number in words | number to english words | zahl in englischen worten
# Writes a whole number up to 999,999 in English words.
function run(input) {
  const n = Number(input.trim());
  if (!Number.isInteger(n) || n < 0 || n > 999999) return "a whole number from 0 to 999999, please";
  const one = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" ");
  const ten = "x x twenty thirty forty fifty sixty seventy eighty ninety".split(" ");
  const small = k => k < 20 ? one[k] : k < 100 ? ten[Math.floor(k / 10)] + (k % 10 ? "-" + one[k % 10] : "") : one[Math.floor(k / 100)] + " hundred" + (k % 100 ? " " + small(k % 100) : "");
  return n < 1000 ? small(n) : small(Math.floor(n / 1000)) + " thousand" + (n % 1000 ? " " + small(n % 1000) : "");
}
42 => forty-two
105 => one hundred five
1999 => one thousand nine hundred ninety-nine

### Rock paper scissors
| who wins rock paper scissors | rock paper scissors | schere stein papier
# Two choices: says who wins.
function run(input) {
  const [a, b] = input.toLowerCase().match(/rock|paper|scissors/g) || [], beats = {rock: "scissors", paper: "rock", scissors: "paper"};
  return !b ? "two choices, please" : a === b ? "draw" : beats[a] === b ? "first wins" : "second wins";
}
rock scissors => first wins
rock paper => second wins
paper paper => draw

### Vote count
| count the votes | who got the most votes | stimmen zählen
# One vote per line. Lists the votes of everyone, the winner first.
function run(input) {
  const n = new Map();
  for (const v of input.split("\n").map(x => x.trim()).filter(Boolean)) n.set(v, (n.get(v) || 0) + 1);
  return [...n].sort((a, b) => b[1] - a[1]).map(x => x[0] + ": " + x[1]).join("\n");
}
Anna\nBo\nAnna => Anna: 2\nBo: 1
x => x: 1
a\nb\nb => b: 2\na: 1
'''


def programs():
    """[{'name','ask':[…],'about','code','tests':[{'input','expect'}]}], read from the text above."""
    import native_workshop as workshop
    out = []
    for block in PROGRAMS.strip().split('\n### '):
        head, _, rest = block.lstrip('# ').partition('\n')
        lines = rest.strip().split('\n'); last = max(i for i, l in enumerate(lines) if l == '}')
        ask = [a.strip() for a in lines[0].lstrip('| ').split('|')]
        out.append({'name': head.strip(), 'ask': ask, 'about': lines[1].lstrip('# ').strip(), 'code': '\n'.join(lines[2:last + 1]), 'tests': workshop.examples('\n'.join(lines[last + 1:]))})
    return out
