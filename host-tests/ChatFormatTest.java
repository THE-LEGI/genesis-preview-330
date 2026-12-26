package org.genesis.preview;
import java.util.*;
public final class ChatFormatTest {
 static int n;
 static void ok(boolean b,String m){if(!b)throw new AssertionError(m);n++;System.out.println("PASS "+m);}
 static String marked(ChatFormat.Styled s,int kind){StringBuilder b=new StringBuilder();for(int[] x:s.spans)if(x[2]==kind){if(b.length()>0)b.append('|');b.append(s.text,x[0],x[1]);}return b.toString();}
 public static void main(String[] a){
  List<ChatFormat.Block> b=ChatFormat.blocks("Hier ist der Code:\n```python\nprint('hi')\n  x = 1\n```\nFertig.");
  ok(b.size()==3&&!b.get(0).code&&b.get(1).code&&!b.get(2).code,"text, code, text");
  ok(b.get(1).text.equals("print('hi')\n  x = 1")&&b.get(1).language.equals("python"),"code kept exactly, language read");
  ok(b.get(0).text.equals("Hier ist der Code:")&&b.get(2).text.equals("Fertig."),"surrounding text trimmed");
  List<ChatFormat.Block> cut=ChatFormat.blocks("Start\n```js\nlet a=1;");
  ok(cut.size()==2&&cut.get(1).code&&cut.get(1).text.equals("let a=1;"),"cut-off code block still shown as code");
  ok(ChatFormat.blocks("```bash; rm -rf /\nls\n```").get(0).language.equals("bashrm-rf"),"language label sanitised");
  ok(ChatFormat.blocks("").size()==1&&ChatFormat.blocks(null).get(0).text.isEmpty(),"empty answer safe");
  ok(ChatFormat.blocks("Nur Text.\nZweite Zeile.").size()==1,"plain answer is one block");
  StringBuilder many=new StringBuilder();for(int i=0;i<200;i++)many.append("```\nx\n```\n");
  ok(ChatFormat.blocks(many.toString()).size()<=ChatFormat.MAX_BLOCKS,"block count bounded");
  ChatFormat.Styled s=ChatFormat.inline("# Titel\n- erster **wichtiger** Punkt\n  - eingerückt\n2) zweiter mit `code`\nNormal [1]");
  ok(s.text.equals("Titel\n• erster wichtiger Punkt\n    ◦ eingerückt\n2. zweiter mit code\nNormal [1]"),"markers removed, lists normalised, citations untouched");
  ok(marked(s,ChatFormat.HEADING).equals("Titel")&&marked(s,ChatFormat.BOLD).equals("wichtiger")&&marked(s,ChatFormat.CODE).equals("code"),"heading, bold, inline code");
  ok(marked(s,ChatFormat.BULLET).equals("• erster wichtiger Punkt|    ◦ eingerückt")&&marked(s,ChatFormat.NUMBER).equals("2. zweiter mit code"),"list lines");
  for(int[] x:s.spans)ok(x[0]>=0&&x[1]<=s.text.length()&&x[0]<=x[1],"span in range "+x[0]+"-"+x[1]);
  ChatFormat.Styled odd=ChatFormat.inline("2 * 3 = 6, a**b and `open and #hashtag and -5");
  ok(odd.text.equals("2 * 3 = 6, a**b and `open and #hashtag and -5")&&odd.spans.isEmpty(),"maths and unmatched markers shown as typed");
  ok(ChatFormat.inline("<b>x</b> [link](http://evil)").text.equals("<b>x</b> [link](http://evil)"),"no HTML or links created");
  // Update 51: what the owner saw as raw signs in a real answer.
  ChatFormat.Styled real=ChatFormat.inline("### Installation Costs in Germany\n1. **Air-source heat pumps**: These are *very* common.\n---\n## Big\n- **Government incentives**: yes");
  ok(real.text.equals("Installation Costs in Germany\n1. Air-source heat pumps: These are very common.\n────────────\nBig\n• Government incentives: yes"),"no raw #, * or --- left: "+real.text.replace("\n","|"));
  ok(marked(real,ChatFormat.SUBHEADING).equals("Installation Costs in Germany")&&marked(real,ChatFormat.HEADING).equals("Big")&&marked(real,ChatFormat.BOLD).equals("Air-source heat pumps|Government incentives")&&marked(real,ChatFormat.ITALIC).equals("very")&&marked(real,ChatFormat.RULE).equals("────────────"),"small and large headings, bold, italic, dividing line");
  for(String keep:new String[]{"5*3 and 4*2","*args and *kwargs","a * b * c","rate: 3* stars","**open bold","*open italic"})ok(ChatFormat.inline(keep).text.equals(keep)&&ChatFormat.inline(keep).spans.isEmpty(),"stays as typed: "+keep);
  ChatFormat.Styled mix=ChatFormat.inline("**bold with *inner* word** and *one* more");
  ok(mix.text.equals("bold with inner word and one more")&&marked(mix,ChatFormat.ITALIC).equals("inner|one"),"italic inside bold");
  ok(ChatFormat.inline("**Air-so").text.equals("**Air-so")&&ChatFormat.inline("### Install").text.equals("Install"),"a half-written answer is safe to format while she writes");
  // Simple LaTeX from small models (outputs seen from Qwen3-0.6B)
  ok(ChatFormat.plainMath("Converting: $ \\frac{45}{60} = 0.75 $ hours.").equals("Converting: 45/60 = 0.75 hours."),"fraction as text");
  ok(ChatFormat.plainMath("$ \\text{Fläche} = \\text{Länge} \\times \\text{Breite} $").equals("Fläche = Länge × Breite"),"text and times");
  ok(ChatFormat.plainMath("$$ \\text{Fläche} = 7 \\, \\text{cm} \\times 4 \\, \\text{cm} = 28 \\, \\text{cm}^2 $$").equals("Fläche = 7 cm × 4 cm = 28 cm²"),"display math with units and squares");
  ok(ChatFormat.plainMath("speed is $ 80 \\, \\text{km/h} $.").equals("speed is 80 km/h."),"units");
  ok(ChatFormat.plainMath("It costs $5 and $10 today.").equals("It costs $5 and $10 today."),"prices untouched");
  ok(ChatFormat.plainMath("\\( x^2 + 1 \\) and \\[ \\left( a \\le b \\right) \\]").equals("x² + 1 and ( a ≤ b )"),"inline/display brackets, left/right");
  ok(ChatFormat.plainMath("$\\frac{\\sqrt{2}}{2} \\approx 0.71$").equals("(√(2))/(2) ≈ 0.71"),"nested commands");
  ok(ChatFormat.plainMath("Kein Mathe hier.").equals("Kein Mathe hier.")&&ChatFormat.plainMath(null)==null,"plain text unchanged");
  // Update 78: a command is its whole name; before, "\\rightarrow" was read as "\\right" + "arrow"
  String[][] math={{"$A \\rightarrow B$","A → B"},{"$A \\Rightarrow B \\Leftrightarrow C$","A ⇒ B ⇔ C"},{"$x \\leftarrow y$","x ← y"},{"$\\leftrightarrow$","↔"},{"$\\left\\{ 1, 2 \\right\\}$","{ 1, 2 }"},
   {"$90^\\circ + 45^{\\circ} = 135\\,^\\circ\\text{C}$","90° + 45° = 135 °C"},{"$2\\sin\\theta \\cdot \\cos(x)$","2 sin θ · cos(x)"},{"$6.022 \\times 10^{23}$","6.022 × 10²³"},{"$10^23 \\text{ and } 10^{-3}$","10²³ and 10⁻³"},
   {"$H_2O = \\text{Wasser}$","H₂O = Wasser"},{"$2^{n+1} = 2 \\cdot 2^n$","2^(n+1) = 2 · 2^n"},{"$x_{max} \\geq x_{i+1}$","x_max ≥ x_(i+1)"},{"$x^2.5 = y$","x^2.5 = y"},{"$e^{\\frac{x}{2}}$","e^(x/2)"},{"$\\foobar{x} = 1$","\\foobarx = 1"},{"$\\le \\leq \\ldots \\top$","≤ ≤ … \\top"},{"$50\\% = 0.5$","50% = 0.5"},
   {"$\\text{Länge}\\times\\text{Breite}$","Länge×Breite"},{"$v = \\frac{\\text{m}}{\\text{s}}$","v = m/s"},{"$20\\,\\text{cm}^3$","20 cm³"}};
  for(String[] c:math)ok(ChatFormat.plainMath(c[0]).equals(c[1]),c[0]+" -> "+ChatFormat.plainMath(c[0]));
  // Interface language
  Lang.set(Lang.GERMAN);ok(Lang.ui("How can I help?").equals("Wie kann ich helfen?")&&Lang.ui("Unlock").equals("Entsperren"),"German labels when German is chosen");
  ok(Lang.ui("Some chat text").equals("Some chat text"),"unknown text unchanged");
  CharSequence[] items=Lang.ui(new CharSequence[]{"Web allowed","Unlock"});ok(items[0].equals("Web erlaubt")&&items[1].equals("Entsperren"),"menu items translated");
  Lang.set("system");ok(Lang.ui("How can I help?").equals("How can I help?")&&Lang.ui("Password protection").equals("Password protection"),"English without a choice, also after the old setting like the phone (emulator checks)");
  Lang.set(Lang.GERMAN);ok(Lang.ui("Password protection").equals("Passwortschutz"),"German chosen in settings");
  Lang.set(Lang.ENGLISH);ok(Lang.ui("Password protection").equals("Password protection"),"English chosen in settings");
  for(Map.Entry<String,String> e:UiGerman.TEXT.entrySet())if(e.getValue().isEmpty()||e.getKey().isEmpty())throw new AssertionError("empty translation "+e.getKey());
  try{
   StringBuilder all=new StringBuilder();try(java.util.stream.Stream<java.nio.file.Path> files=java.nio.file.Files.list(java.nio.file.Paths.get("app/src/main/java/org/genesis/preview"))){for(java.nio.file.Path f:(Iterable<java.nio.file.Path>)files::iterator)if(f.toString().endsWith(".java")&&!f.endsWith("UiGerman.java"))all.append(new String(java.nio.file.Files.readAllBytes(f),java.nio.charset.StandardCharsets.UTF_8));}
   for(String key:UiGerman.TEXT.keySet())ok(all.indexOf("\""+key.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n")+"\"")>=0,"no German words for a text that is gone: "+key);
   String src=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/java/org/genesis/preview/MainActivity.java")),java.nio.charset.StandardCharsets.UTF_8);
   for(String menu:new String[]{"private void memoryMenu()"}){
    int at=src.indexOf(menu);ok(at>=0,"found "+menu);String list=src.substring(src.indexOf("new String[]{",at),src.indexOf("}",src.indexOf("new String[]{",at)));
    java.util.regex.Matcher m=java.util.regex.Pattern.compile("\"([^\"]+)\"").matcher(list);
    while(m.find()){String label=m.group(1);if(label.endsWith("· ")||label.equals("an")||label.equals("aus")||label.equals("on")||label.equals("off"))continue;ok(UiGerman.TEXT.containsKey(label),menu+" item has German text: "+label);}
   }
  }catch(java.io.IOException e){throw new AssertionError("MainActivity source unreadable");}
  System.out.println(n+" chat format and language checks passed");
 }
}
