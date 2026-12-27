package org.genesis.preview;
import java.util.Locale;
import java.util.regex.Pattern;
final class GenerationPolicy {
    private static final Pattern LONG=Pattern.compile("\\b(detailed|in detail|in depth|step by step|comprehensive|long answer|essay|story|ausführlich|detailliert|schritt für schritt|geschichte)\\b");
    private static final Pattern SHORT=Pattern.compile("\\b(short answer|briefly|one sentence|one short sentence|in one sentence|kurz|ein satz|einem satz)\\b");
    // Problems where a short private reasoning phase measurably improves small models: math, logic, code, planning.
    private static final Pattern REASON=Pattern.compile("(\\b(calculate|compute|solve|prove|proof|derive|equation|integral|derivative|probability|puzzle|riddle|logic|algorithm|debug|code|compare|trade-?offs?|pros and cons|strategy|optimi[sz]e|analy[sz]e|why does|why is|why do|how many|berechne|rechne|löse|beweise|beweis|gleichung|wahrscheinlichkeit|rätsel|logik|algorithmus|vergleiche|vor- und nachteile|strategie|optimiere|analysiere|warum ist|warum sind|wie viele)\\b)|\\d\\s*[-+*/^×÷=]\\s*\\d");
    private static final Pattern CREATIVE=Pattern.compile("\\b(story|poem|poetry|song|lyrics|joke|brainstorm|ideas|imagine|creative|slogan|names for|geschichte|gedicht|lied|witz|ideen|stell dir vor|kreativ)\\b");
    private static final Pattern FACTUAL=Pattern.compile("^(what is|what are|who is|who was|who were|when did|when was|where is|define|definition of|translate|was ist|was sind|wer ist|wer war|wann war|wann wurde|wo ist|definiere|übersetze)\\b");
    enum Task { SHORT, FACTUAL, REASONING, CREATIVE, GENERAL, CONTINUATION }
    // Update 56: signs that a message has several parts or asks for a judgement, beyond the plain reasoning words.
    private static final Pattern PARTS=Pattern.compile("\\b(first|second|third|and then|after that|afterwards|step \\d|in which order|plan|schedule|budget|decide|decision|should i|which is better|which one|better option|recommend|what would happen|what happens if|explain why|difference between|versus|vs\\.?|if .{3,80} then|zuerst|zweitens|danach|anschließend|in welcher reihenfolge|zeitplan|entscheiden|entscheidung|soll ich|was ist besser|welche[rs]? ist besser|empfiehl|empfehlen|was wäre wenn|was passiert wenn|erkläre warum|unterschied zwischen|wenn .{3,80} dann)\\b");
    private static final Pattern SMALL_TALK=Pattern.compile("^(hi|hello|hey|hallo|thanks|thank you|danke|ok|okay|good morning|good night|guten morgen|gute nacht|how are you|wie geht'?s( dir)?|wie geht es dir)[ .!?]*$");
    private static final Pattern NUMBER=Pattern.compile("\\d+(?:[.,]\\d+)?");
    /** Update 78: a word problem asks for an amount and gives at least two. Measured with the 1.7B model, old engine: 512 tokens of private reasoning 22 of 24 right, 192 tokens 17 of 24. */
    private static final Pattern AMOUNT=Pattern.compile("\\b(how (?:much|many|long|far|old|tall|fast|heavy|big|large|high|deep|wide|expensive|often|soon)|what (?:is|was|are|were|will be|would be) (?:the|her|his|their|my|our|your|its) (?:new |old |original |regular |full |usual |final |total |average |combined |remaining )*(?:total|average|sum|difference|price|cost|costs|profit|loss|number|amount|speed|share|change|weight|age|area|length|distance|balance|bill|salary|ratio)|what (?:percentage|percent|fraction)|what (?:does|do|will|would) .{1,60} (?:cost|pay|weigh|earn)|in total|altogether|wie ?(?:viele?n?|lange|weit|alt|hoch|schnell|schwer|gro(?:ß|ss)|teuer|oft|tief|breit|lang)|was (?:kostet|kosten|zahl(?:e|t|en)|bezahl(?:e|t|en)|verdien(?:e|t|en)|wieg(?:t|en))|wie lautet|insgesamt|im durchschnitt|welcher (?:anteil|preis|betrag))\\b");
    private static final Pattern GIVEN=Pattern.compile("\\d+(?:[.,:/]\\d+)*|\\b(?:two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|twenty|thirty|fifty|hundred|dozen|twice|double|triple|half|third|quarter|zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|elf|zwölf|zwanzig|dreißig|fünfzig|hundert|dutzend|doppelt|halb|halbe|hälfte|drittel|viertel|\\w+mal so)\\b");
    static boolean wordProblem(String text){
        String key=text.toLowerCase(Locale.ROOT);if(key.length()<40||!AMOUNT.matcher(key).find())return false;
        java.util.regex.Matcher m=GIVEN.matcher(key);int given=0;while(m.find()&&given<2)given++;
        return given>=2;
    }
    static final int EFFORT_NONE=0,EFFORT_LIGHT=1,EFFORT_NORMAL=2,EFFORT_DEEP=3;
    /** Update 56: how hard a message is, 0 to 3. From this she decides herself how long she thinks before she answers:
     *  not at all for small talk and simple facts, briefly for a question with a twist, fully for reasoning,
     *  and step by step for problems with several parts. Counted from plain signs in the text, never from who asks. */
    static int effort(String text){
        if(text==null)return EFFORT_NONE;
        String key=text.toLowerCase(Locale.ROOT).trim();
        if(key.isEmpty()||SHORT.matcher(key).find()||SMALL_TALK.matcher(key).matches())return EFFORT_NONE;
        boolean reason=REASON.matcher(key).find();int points=reason?2:0;
        if(PARTS.matcher(key).find())points++;
        int questions=0;for(int i=0;i<key.length();i++)if(key.charAt(i)=='?')questions++;
        if(questions>=2)points++;
        java.util.regex.Matcher m=NUMBER.matcher(key);int numbers=0;while(m.find()&&numbers<4)numbers++;
        if(numbers>=3&&key.length()>80)points++;
        if(key.contains("```")||key.contains("\n    ")||key.contains("};"))points++;
        // Length alone is no sign of difficulty; a long message with another sign is.
        if(points>0&&key.length()>280)points++;
        // A plain creative wish or a simple fact question gains nothing from thinking first.
        if(!reason&&points<=1&&(CREATIVE.matcher(key).find()||FACTUAL.matcher(key).find()&&key.length()<160))return EFFORT_NONE;
        return Math.min(EFFORT_DEEP,points);
    }
    static String effortName(int thinkBudget){return thinkBudget<=0?"none":thinkBudget<=256?"brief":thinkBudget<=512?"normal":"step by step";}
    final int tokens, seconds, thinkBudget;
    final float temperature;
    final Task task;
    private GenerationPolicy(int tokens,int seconds,Task task,float temperature,int thinkBudget){this.tokens=tokens;this.seconds=seconds;this.task=task;this.temperature=temperature;this.thinkBudget=thinkBudget;}
    private GenerationPolicy with(int tokens,int seconds,int thinkBudget){return new GenerationPolicy(tokens,seconds,task,temperature,thinkBudget);}
    /** Update 78: for a model that never thinks before it answers. It writes its way into the answer instead, so the answer gets that room as well. */
    GenerationPolicy direct(){return thinkBudget<0?this:with(Math.min(2048,tokens+thinkBudget),seconds,-1);}
    /** Update 78: the temperature and the private reasoning that measured best for this kind of prompt. The room for the answer stays; reasoning gets the time it needs. */
    GenerationPolicy way(double temperature,int think){
        final int budget=Math.max(0,Math.min(4096,think));
        return new GenerationPolicy(tokens,budget>0?Math.max(seconds,840):seconds,task,Double.isNaN(temperature)?this.temperature:(float)Math.max(0,Math.min(1.5,temperature)),budget);
    }
    static Task classify(String text,boolean continuation){
        if(continuation)return Task.CONTINUATION;
        String key=text.toLowerCase(Locale.ROOT).trim();
        if(SHORT.matcher(key).find())return Task.SHORT;
        if(REASON.matcher(key).find())return Task.REASONING;
        if(CREATIVE.matcher(key).find())return Task.CREATIVE;
        if(wordProblem(key))return Task.REASONING;
        if(FACTUAL.matcher(key).find())return Task.FACTUAL;
        return Task.GENERAL;
    }
    /** Fixed settings for the speed test so results are comparable between models and phones. */
    /** Update 31 creations (documents, game and video plans, tools): long output, moderate creativity, no private reasoning. */
    static GenerationPolicy creation(int tokens,int seconds){return new GenerationPolicy(Math.max(128,Math.min(2048,tokens)),Math.max(60,Math.min(1200,seconds)),Task.CREATIVE,0.6f,0);}
    /** Update 78, her own work: her head decides about room, time, temperature and private reasoning for every step; here only the limits of the engine hold. */
    static GenerationPolicy work(int tokens,int seconds,float temperature,int think){return new GenerationPolicy(Math.max(16,Math.min(2048,tokens)),Math.max(30,Math.min(1200,seconds)),Task.GENERAL,Float.isNaN(temperature)?0.6f:Math.max(0f,Math.min(1.5f,temperature)),Math.max(0,Math.min(4096,think)));}
    static GenerationPolicy benchmark(){return new GenerationPolicy(128,180,Task.GENERAL,0.2f,0);}
    // Measured on Qwen3-0.6B: fills all 128 tokens; a comma list let small models stop after ~18 tokens.
    static final String BENCHMARK_PROMPT="Write the numbers from 1 to 60 as words, one per line, without skipping any.";
    static GenerationPolicy forText(String text,boolean continuation){
        String key=text.toLowerCase(Locale.ROOT);
        Task task=classify(text,continuation);
        // Temperature per task: facts and arithmetic need precision; stories need variety.
        float temp=task==Task.FACTUAL?0.3f:task==Task.CREATIVE?0.8f:task==Task.REASONING?0.6f:0.7f;
        // Update 38: twice the room for answers. The model still stops by itself when it is done; this is only the ceiling.
        if(continuation)return new GenerationPolicy(512,480,task,temp,0);
        if(task==Task.SHORT)return new GenerationPolicy(96,150,task,temp,0);
        boolean long_=LONG.matcher(key).find()||key.length()>700;
        // Reasoning tokens are private and come on top of the answer budget; the time limit grows with them.
        int effort=effort(text);
        if(task==Task.REASONING){
            // Several parts on top of the reasoning words: she works through it step by step, with more room and time.
            boolean deep=long_||effort>=EFFORT_DEEP&&!wordProblem(key);      // a word problem needs a clear way, not a longer one
            return new GenerationPolicy(long_?1024:deep?768:640,deep?900:600,task,temp,deep?1024:512);
        }
        // Update 56: no reasoning word, but the message has a twist or several parts: a short thought before the answer.
        int think=effort>=EFFORT_DEEP?512:effort>=EFFORT_NORMAL?384:effort==EFFORT_LIGHT&&task==Task.GENERAL?192:0;
        if(long_)return new GenerationPolicy(1024,think>0?840:720,task,temp,think);
        return new GenerationPolicy(512,think>0?600:480,task,temp,think);
    }
    static boolean validProfile(String mode){return "adaptive".equals(mode)||"balanced".equals(mode)||"compact".equals(mode)||"detailed".equals(mode)||"battery".equals(mode);}
    static GenerationPolicy forProfile(String text,boolean continuation,String mode,boolean constrained){
        GenerationPolicy base=forText(text,continuation);
        // Reasoning costs time and energy: off when the phone is constrained or the owner chose compact/battery.
        if("compact".equals(mode)||"battery".equals(mode))return base.with(Math.min(base.tokens,128),Math.min(base.seconds,180),0);
        if(constrained&&base.thinkBudget>0)base=base.with(Math.min(base.tokens,256),Math.min(base.seconds,300),0);
        if("adaptive".equals(mode)&&!continuation&&base.tokens==512&&constrained)return base.with(144,180,0);
        // A hot phone or one short of memory keeps the earlier, smaller ceilings.
        if(constrained&&base.tokens>=512)base=base.with(base.tokens/2,base.tokens>=1024?480:300,0);
        // Explicit brief request and constrained device take priority. Detailed is a preference, not unlimited generation.
        if("detailed".equals(mode)&&!constrained&&base.tokens==512&&!continuation)return base.with(768,600,base.thinkBudget);
        return base;
    }
    private static final Pattern CURRENT=Pattern.compile("\\b(latest|current|today|tonight|this week|news|recent|aktuell(?:e|en|er)?|heute|neueste[nrs]?|nachrichten|diese woche)\\b");
    /** Smart routing (owner opt-in): exact tools always run first; then the local model unless the
     *  message is hard (reasoning, long), needs current information, no local model is ready, or the
     *  phone is constrained and the answer would be long. */
    static boolean preferOnline(String text,boolean localReady,boolean constrained){
        if(!localReady)return true;
        String key=text.toLowerCase(Locale.ROOT);
        Task task=classify(text,false);
        if(task==Task.REASONING||LONG.matcher(key).find()||key.length()>700)return true;
        if(CURRENT.matcher(key).find())return true;
        return constrained&&task!=Task.SHORT&&task!=Task.FACTUAL;
    }
    /** Memory for the persistent conversation (KV) cache, in MiB: half of what remains after the model and a safety reserve. */
    static int kvBudgetMb(long availableBytes,long modelBytes,boolean warm,boolean constrained){
        long free=availableBytes-(warm?0:Math.max(0,modelBytes))-640L*1024*1024;
        long mb=free/2/(1024*1024);
        return (int)Math.max(48,Math.min(constrained?192:768,mb));
    }
    /** Threads for writing and for reading. Update 78: reading with four as well: on a phone with four fast and four slow cores, six are slower
     *  (each word waits for the slowest core) and warm it up more. */
    static int[] threads(int cpu,boolean powerSave,boolean moderateHeat,boolean lowAvailable){
        int cores=Math.max(1,cpu),gen=Math.min(cores,4),batch=Math.min(cores,4);
        if(powerSave||moderateHeat){gen=Math.min(gen,2);batch=Math.min(batch,2);}
        else if(lowAvailable)gen=Math.min(gen,3);
        return new int[]{gen,batch};
    }
    static String[] trimHistory(String[] history,boolean constrained){
        if(!constrained||history.length<=4)return history;
        // Keep complete recent exchanges, never an orphan assistant message.
        return java.util.Arrays.copyOfRange(history,history.length-4,history.length);
    }
    static String[] trimCharacters(String[] history,int budget){
        if(history.length%2!=0||budget<1)throw new IllegalArgumentException("Invalid history budget");
        int start=history.length,used=0;
        // Keep only whole recent exchanges, never truncate a role or mix conversations.
        for(int i=history.length-2;i>=0;i-=2){long next=(long)used+history[i].length()+history[i+1].length();if(next>budget)break;used=(int)next;start=i;}
        return java.util.Arrays.copyOfRange(history,start,history.length);
    }
    // Byte-aware JNI budget: UTF-8 bytes, not Java UTF-16 code units. Retain complete turns.
    static int utf8Bytes(String text){return text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;}
    static String[] trimBytes(String[] history,int budget){
        if(history.length%2!=0||budget<0)throw new IllegalArgumentException("Invalid history budget");
        int start=history.length,used=0;
        for(int i=history.length-2;i>=0;i-=2){
            int q=utf8Bytes(history[i]),a=utf8Bytes(history[i+1]);
            if(q==0||a==0||q>8192||a>8192||(long)used+q+a>budget)break;
            used+=q+a;start=i;
        }
        return java.util.Arrays.copyOfRange(history,start,history.length);
    }
    // UTF-8 bytes of conversation history. With the persistent conversation cache only the newest exchange
    // is read again per message, so longer (append-only) history costs time once, after a cold start.
    static int historyBudget(String mode,boolean saving,boolean hot,boolean constrained){
        if(saving||hot||"battery".equals(mode))return 2400;
        if(constrained||"compact".equals(mode))return 3200;
        return "adaptive".equals(mode)?6400:12000;
    }
    static boolean lowBattery(int percent,boolean charging){return !charging&&percent>=0&&percent<=15;}
    static long idleMillis(boolean saving,boolean hot,boolean constrained,boolean severe){
        if(severe)return 0;
        if(saving||hot)return 20000;
        if(constrained)return 45000;
        return 180000;      // Update 75: three idle minutes, the owner's choice (before: two)
    }
    static boolean diagnosticsCommand(String text){
        if(text==null)return false;
        String key=text.trim().toLowerCase(Locale.ROOT);
        if(key.endsWith("?"))key=key.substring(0,key.length()-1).trim();
        return key.equals("performance report")||key.equals("show performance diagnostics")||key.equals("system diagnostics")||key.equals("show diagnostics")||key.equals("diagnose genesis")||key.equals("systemdiagnose");
    }
    static String finish(int stage){switch(stage){case 3:return "eos";case 4:return "length";case 5:return "timeout";case 6:return "decode";case 7:return "output";default:throw new IllegalArgumentException("Invalid final stage");}}
}

/** Host-testable voice bounds. Language selection is a heuristic, not language identification. */
final class VoicePolicy {
    static final int MAX_TEXT=24000;
    static final int MAX_DICTATION=2000;
    private static final java.util.Set<String> DE=new java.util.HashSet<>(java.util.Arrays.asList("ich","du","der","die","das","und","ist","sind","ein","eine","nicht","mit","für","bitte","kann","hallo","danke","wie","was","wir","dir","mein","dein","genau","heute","auch","dass","von","auf","wird","werden","können","möchte","habe","hat","sehr","gut","jetzt","diese","dieser","oder","wenn"));
    private static final java.util.Set<String> EN=new java.util.HashSet<>(java.util.Arrays.asList("i","you","the","and","is","are","a","an","not","with","for","please","can","hello","thanks","how","what","we","your","my","today","also","that","from","will","would","have","has","very","good","now","this","these","or","when","of","to","in","it"));
    static String language(String text,String fallback){
        String safe="de".equals(fallback)?"de":"en";if(text==null)return safe;
        int de=0,en=0;String s=text.toLowerCase(Locale.ROOT);
        // Unicode code-point tokenization avoids Android/JVM regex differences.
        StringBuilder word=new StringBuilder();
        for(int i=0;i<=s.length();){int cp=i==s.length()?-1:s.codePointAt(i);
            if(cp>=0&&Character.isLetter(cp))word.appendCodePoint(cp);
            else if(word.length()>0){String w=word.toString();if(DE.contains(w))de++;if(EN.contains(w))en++;
                if(w.indexOf('ä')>=0||w.indexOf('ö')>=0||w.indexOf('ü')>=0||w.indexOf('ß')>=0)de+=2;word.setLength(0);}
            if(cp<0)break;i+=Character.charCount(cp);
        }
        return de>en?"de":en>de?"en":safe;
    }
    static String installedLocale(java.util.List<String> tags,String lang){
        String wanted="de".equals(lang)?"de-DE":"en-US";
        if(tags==null)return "";
        for(String tag:tags)if(tag!=null&&wanted.equalsIgnoreCase(tag.replace('_','-')))return tag.replace('_','-');
        for(String tag:tags)if(tag!=null&&lang.equals(java.util.Locale.forLanguageTag(tag.replace('_','-')).getLanguage()))return tag.replace('_','-');
        return "";
    }
    static boolean languageValid(String s){return "auto".equals(s)||"en".equals(s)||"de".equals(s);}
    static int bounded(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
    static boolean voiceAllowed(boolean network,boolean missing,String actual,String wanted){return voiceAllowed(network,false,missing,actual,wanted);}
    /** Network voices only with the owner's standing choice; never a voice whose data is not installed. */
    static boolean voiceAllowed(boolean network,boolean networkAllowed,boolean missing,String actual,String wanted){return (!network||networkAllowed)&&!missing&&wanted!=null&&wanted.equals(actual);}
    /** Recognizer errors where the on-device language is missing, so the phone's speech service may help. */
    static boolean languageError(int code){return code==11||code==12||code==13;}   // SERVER_DISCONNECTED, LANGUAGE_NOT_SUPPORTED, LANGUAGE_UNAVAILABLE
    /** Microphone choice: "device", "system", "ask-system" (needs consent first), "whisper" or "none". */
    static String microphone(boolean onDevice,boolean system,boolean systemApproved,boolean whisperReady){
        if(onDevice)return "device";
        if(system)return systemApproved?"system":"ask-system";
        return whisperReady?"whisper":"none";
    }
    static boolean canAutoRead(boolean enabled,boolean current,boolean incomplete,boolean excerpt,String problem,String text){return enabled&&current&&!incomplete&&!excerpt&&(problem==null||problem.isEmpty())&&text!=null&&!text.trim().isEmpty()&&text.length()<=MAX_TEXT;}
    /** Update 32: voice replies are written to be heard, which makes any voice sound more human. */
    static String spokenGuide(String lang){
        boolean de="de".equals(lang);
        return "This reply will be spoken aloud in "+(de?"German":"English")+", not read. Talk like a person in a relaxed conversation: "
            +"answer first, then at most a few short sentences; one idea per sentence; use contractions"+(de?"":" (I'm, you're, it's, don't)")+"; "
            +"no lists, headings, markdown, emojis, links or code; write numbers the way you would say them; "
            +"end with a natural question only when it helps. Do not claim to execute actions or use tools.";
    }
    static java.util.List<String> chunks(String text,int limit){
        if(text==null||text.length()>MAX_TEXT||limit<2||text.trim().isEmpty())throw new IllegalArgumentException("Invalid speech text or limit");
        java.util.List<String> out=new java.util.ArrayList<>();int pos=0;
        while(pos<text.length()){
            int end=Math.min(text.length(),pos+limit);
            if(end<text.length()){
                int floor=pos+Math.max(1,limit/2),sentence=-1,space=-1;
                for(int i=end;i>floor;i--){char prev=text.charAt(i-1);if(Character.isWhitespace(prev)&&space<0)space=i;if(".!?;\n".indexOf(prev)>=0&&(i==text.length()||Character.isWhitespace(text.charAt(i)))){sentence=i;break;}}
                if(sentence>pos)end=sentence;else if(space>pos)end=space;
                if(end<text.length()&&Character.isHighSurrogate(text.charAt(end-1))&&Character.isLowSurrogate(text.charAt(end)))end--;
            }
            if(end<=pos)throw new IllegalArgumentException("Speech boundary invalid");
            String part=text.substring(pos,end);if(!part.trim().isEmpty())out.add(part);pos=end;
        }
        if(out.isEmpty())throw new IllegalArgumentException("No speech text");return out;
    }
}

/** Explicit reference-voice routing. Stable external IDs are not evidence of cloning quality. */
final class NeuralVoicePolicy {
    static final String ENGINE="org.pockettts.android.engine";
    static final String CERT="5b5cdfd15cb04c3d777add21e2915f55ae2b7e70493d8fed079f1ac696095b78";
    static final String RELEASE="https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine/releases/tag/v0.5.9";
    static final String PACKS="https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine#language-packs";
    static boolean idValid(String id){return id!=null&&id.length()<=240&&id.matches("[A-Za-z0-9._-]+::[A-Za-z0-9._-]+");}
    static boolean approved(String chosen,String approved){return idValid(chosen)&&chosen.equals(approved);}
    static boolean ready(boolean signed,boolean defaultEngine,boolean consent,String chosen,String approved,boolean preview){return signed&&defaultEngine&&consent&&idValid(chosen)&&(preview||approved(chosen,approved));}
    static byte[] certificate(){byte[] out=new byte[32];for(int i=0;i<out.length;i++)out[i]=(byte)Integer.parseInt(CERT.substring(i*2,i*2+2),16);return out;}
    static String preview(String lang,int sample){
        if("de".equals(lang))return new String[]{"Hallo. Ich bin Genesis. Schön, dass du da bist. Wie war dein Tag?", "Wirklich? Das ist wunderbar! Ich würde gerne mehr darüber erfahren. Aber zuerst: Was denkst du?", "Heute ist es ruhig. Ich nehme mir einen Moment Zeit, um darüber nachzudenken. Wir müssen nichts überstürzen.", "Am 14. Dezember um 20 Uhr 48 waren es 23,5 Grad. 4 ist keine Primzahl. Kannst du mich klar verstehen?"}[Math.max(0,Math.min(3,sample))];
        return new String[]{"Hello. I am Genesis. It is good to hear from you. How was your day?", "Really? That is wonderful! I would love to hear more. But first, what do you think?", "It is quiet today. I need a moment to think about that. There is no need to rush.", "On December 14 at 8:48 p.m., the temperature was 23.5 degrees. Four is not a prime number. Can you hear me clearly?"}[Math.max(0,Math.min(3,sample))];
    }
}

/** Foreground conversation state. No microphone or chat submission is performed by this class. */
final class VoiceTurnSession {
    private enum Phase { IDLE, LISTEN, REVIEW, THINK, SPEAK }
    private Phase phase=Phase.IDLE;
    private int epoch;
    private boolean handsFree, pending, retriedSilence;
    private String sessionLanguage="";
    static final long REVIEW_MS=3000, SILENCE_RETRY_MS=900;
    int epoch(){return epoch;}
    boolean active(){return phase!=Phase.IDLE;}
    boolean listening(){return phase==Phase.LISTEN;}
    boolean thinking(){return phase==Phase.THINK;}
    boolean speaking(){return phase==Phase.SPEAK;}
    boolean reviewing(){return phase==Phase.REVIEW;}
    boolean handsFree(){return active()&&handsFree;}
    void start(){start(false);}
    void start(boolean automatic){epoch++;phase=Phase.LISTEN;handsFree=automatic;pending=false;retriedSilence=false;sessionLanguage="";}
    void stop(){epoch++;phase=Phase.IDLE;handsFree=false;pending=false;retriedSilence=false;sessionLanguage="";}
    boolean receivedTranscript(){if(phase!=Phase.LISTEN)return false;phase=Phase.REVIEW;pending=false;retriedSilence=false;return true;}
    boolean armAutomatic(String text){if(!handsFree()||!reviewing()||pending||!ordinaryQuestion(text))return false;pending=true;return true;}
    boolean pending(int token){return pending&&reviewing()&&handsFree()&&epoch==token;}
    void cancelAutomatic(){if(pending){pending=false;epoch++;}}
    boolean beginThinking(){if(phase!=Phase.REVIEW)return false;pending=false;phase=Phase.THINK;return true;}
    boolean beginSpeaking(){if(phase!=Phase.THINK)return false;phase=Phase.SPEAK;return true;}
    boolean finishedSpeech(){if(phase!=Phase.SPEAK)return false;epoch++;phase=Phase.LISTEN;retriedSilence=false;return true;}
    boolean interrupt(){if(phase!=Phase.SPEAK)return false;epoch++;phase=Phase.LISTEN;retriedSilence=false;return true;}
    boolean retrySilence(){if(!handsFree()||!listening()||retriedSilence)return false;retriedSilence=true;epoch++;return true;}
    private static String key(String text){return text==null?"":text.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[.!?]+$","").trim();}
    String languagePreference(String fallback){return active()&&!sessionLanguage.isEmpty()?sessionLanguage:fallback;}
    boolean switchLanguage(String lang){if(!listening()||!("en".equals(lang)||"de".equals(lang)))return false;sessionLanguage=lang;epoch++;retriedSilence=false;return true;}
    static String languageCommand(String text){String k=key(text);if(java.util.Arrays.asList("switch to german","speak german","wechsel zu deutsch","sprich deutsch").contains(k))return "de";if(java.util.Arrays.asList("switch to english","speak english","wechsel zu englisch","sprich englisch").contains(k))return "en";return "";}
    static boolean stopPhrase(String text){String k=key(text);return java.util.Arrays.asList("stop voice","stop listening","end conversation","stop conversation","gespräch beenden","hör auf zuzuhören","stopp sprache","sprache stoppen").contains(k);}
    // Conservative convenience filter, NOT an authorization boundary. The automatic route
    // never calls the command dispatcher and never invokes network or development tools.
    static boolean ordinaryQuestion(String text){
        if(text==null||text.length()>500||text.indexOf(':')>=0||text.indexOf('\n')>=0||text.indexOf('\r')>=0)return false;
        String k=key(text);if(k.isEmpty()||stopPhrase(k)||!languageCommand(k).isEmpty())return false;
        for(int i=0;i<k.length();i++){char c=k.charAt(i);if(Character.isISOControl(c)||c=='/'||c=='\\'||c=='@'||c=='<'||c=='>'||c=='`'||c=='{'||c=='}')return false;}
        String words=" "+k.replaceAll("[^\\p{L}\\p{N}]+"," ")+" ";
        for(String w:new String[]{"delete","remove","install","update","execute","run","send","upload","download","remember","save","forget","password","token","credentials","research","search","open","change","enable","disable","repair","approve","submit","deploy","backup","restore","lösche","löschen","installiere","installieren","aktualisiere","aktualisieren","sende","speichere","speichern","merke","vergiss","passwort","suche","recherchiere","öffne","ändere","aktiviere","deaktiviere","repariere","genehmige","sicherung"})if(words.contains(" "+w+" "))return false;
        if(java.util.Arrays.asList("hello","hi","hey","hello genesis","hi genesis","hey genesis","hallo","hallo genesis","guten tag","thanks","thank you","danke","good morning","guten morgen").contains(k))return true;
        for(String prefix:new String[]{"what ","why ","how ","who ","when ","where ","which ","is ","are ","do you think ","tell me about ","explain ","calculate ","solve ","was ","warum ","wie ","wer ","wann ","wo ","welche ","welcher ","welches ","ist ","sind ","erkläre ","berechne "})if(k.startsWith(prefix)&&k.length()>prefix.length())return true;
        return false;
    }
    static String outputLanguage(String preference,String answer,String previous){
        if("en".equals(preference)||"de".equals(preference))return preference;
        return VoicePolicy.language(answer,previous);
    }
}
