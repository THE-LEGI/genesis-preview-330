package org.genesis.preview;
public class GenerationPolicyTest {
    private static int n;
    private static void check(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS "+what);n++;}
    private static void policy(String text,boolean cont,int tokens,int seconds){GenerationPolicy p=GenerationPolicy.forText(text,cont);check(p.tokens==tokens&&p.seconds==seconds,text.substring(0,Math.min(50,text.length()))+" budget");}
    public static void main(String[] args){
        policy("Explain gravity",false,512,480);
        policy("Say hello in one short sentence.",false,96,150);
        policy("Explain gravity in detail: a detailed answer",false,1024,720);
        policy("Schritt für Schritt",false,1024,720);
        policy("Bitte kurz erklären",false,96,150);
        policy("x".repeat(701),false,1024,720);
        policy("Continue answer",true,512,480);
        policy("A detailed story in one sentence",false,96,150);
        String[] want={"eos","length","timeout","decode","output"};
        for(int i=0;i<want.length;i++)check(GenerationPolicy.finish(i+3).equals(want[i]),"finish "+want[i]);
        try{GenerationPolicy.finish(2);throw new AssertionError("non-final stage accepted");}catch(IllegalArgumentException expected){check(true,"non-final stage rejected");}
        check(java.util.Arrays.equals(GenerationPolicy.threads(8,false,false,false),new int[]{4,4}),"normal resource profile (Update 78: reading with four threads as well)");
        check(java.util.Arrays.equals(GenerationPolicy.threads(8,true,false,false),new int[]{2,2}),"battery saver profile");
        check(java.util.Arrays.equals(GenerationPolicy.threads(8,false,true,false),new int[]{2,2}),"thermal profile");
        check(java.util.Arrays.equals(GenerationPolicy.threads(8,false,false,true),new int[]{3,4}),"low RAM profile");
        check(java.util.Arrays.equals(GenerationPolicy.threads(0,true,true,true),new int[]{1,1}),"minimum threads");
        String[] h={"q1","a1","q2","a2","q3","a3"};
        check(GenerationPolicy.trimHistory(h,false).length==6,"normal context retained");
        check(java.util.Arrays.equals(GenerationPolicy.trimHistory(h,true),new String[]{"q2","a2","q3","a3"}),"constrained context preserves pairs");
        check(GenerationPolicy.validProfile("balanced")&&!GenerationPolicy.validProfile("invalid")&&!GenerationPolicy.validProfile(null),"profile validation");
        check(GenerationPolicy.forProfile("long detailed story",false,"compact",false).tokens==128,"compact response budget");
        check(GenerationPolicy.forProfile("long detailed story",false,"battery",false).seconds==180,"battery deadline");
        check(GenerationPolicy.forProfile("explain gravity",false,"detailed",false).tokens==768,"detailed preference");
        check(GenerationPolicy.forProfile("explain gravity",false,"detailed",true).tokens==256,"device constraint overrides preference");
        check(GenerationPolicy.forProfile("one sentence",false,"detailed",false).tokens==96,"explicit short request wins");
        check(GenerationPolicy.forProfile("continue",true,"detailed",false).tokens==512,"continuation budget stable");
        check(java.util.Arrays.equals(GenerationPolicy.trimCharacters(h,4),new String[]{"q3","a3"}),"character budget preserves recent pairs");
        check(GenerationPolicy.trimCharacters(h,1).length==0,"character budget drops oversized pair");
        check(GenerationPolicy.trimCharacters(h,12).length==6,"character budget retains exact fit");
        check("de".equals(VoicePolicy.language("Hallo, wie geht es dir? Ich möchte mit dir sprechen.","en")),"German text selected");
        check("en".equals(VoicePolicy.language("Hello, how are you today? I would like to talk with you.","de")),"English text selected");
        check("de".equals(VoicePolicy.language("42", "de")),"ambiguous text respects last language");
        check("en".equals(VoicePolicy.language(null,"invalid")),"safe language fallback");
        check(VoicePolicy.languageValid("auto")&&VoicePolicy.languageValid("en")&&VoicePolicy.languageValid("de")&&!VoicePolicy.languageValid("fr"),"voice language preferences bounded");
        check(VoicePolicy.bounded(900,60,150)==150&&VoicePolicy.bounded(-9,0,100)==0&&VoicePolicy.bounded(100,70,150)==100,"voice controls clamped");
        check(VoicePolicy.voiceAllowed(false,false,"de","de")&&!VoicePolicy.voiceAllowed(true,false,"de","de")&&!VoicePolicy.voiceAllowed(false,true,"de","de")&&!VoicePolicy.voiceAllowed(false,false,"en","de"),"offline language and installation gate");
        check(VoicePolicy.canAutoRead(true,true,false,false,"","answer"),"auto read explicit complete current response");
        check(!VoicePolicy.canAutoRead(false,true,false,false,"","answer")&&!VoicePolicy.canAutoRead(true,false,false,false,"","answer"),"auto read requires session consent and current unlocked state");
        check(!VoicePolicy.canAutoRead(true,true,true,false,"","answer")&&!VoicePolicy.canAutoRead(true,true,false,true,"","answer")&&!VoicePolicy.canAutoRead(true,true,false,false,"flagged","answer"),"auto read excludes incomplete excerpted and flagged answers");
        String speech="Hello. This is a sentence! "+"a".repeat(2000)+" 😀 end. Another sentence.";
        java.util.List<String> segments=VoicePolicy.chunks(speech,127);
        check(String.join("",segments).equals(speech),"long answer speech chunks retain text");
        check(segments.stream().allMatch(x->x.length()<=127&&!Character.isHighSurrogate(x.charAt(x.length()-1))&&!Character.isLowSurrogate(x.charAt(0))),"bounded chunks preserve surrogate pairs");
        check(String.join("",VoicePolicy.chunks("1234😀5678",5)).equals("1234😀5678"),"forced boundary does not split emoji");
        check(VoicePolicy.chunks("First sentence. Second sentence.",20).get(0).equals("First sentence."),"sentence boundary preferred");
        try{VoicePolicy.chunks("a".repeat(VoicePolicy.MAX_TEXT+1),1000);throw new AssertionError("oversized speech accepted");}catch(IllegalArgumentException expected){check(true,"oversized speech fails closed");}
        try{VoicePolicy.chunks("  ",1000);throw new AssertionError("empty speech accepted");}catch(IllegalArgumentException expected){check(true,"empty speech fails closed");}
        try{VoicePolicy.chunks("😀",1);throw new AssertionError("unsafe boundary accepted");}catch(IllegalArgumentException expected){check(true,"unsafe chunk limit rejected");}
        check("en-US".equals(VoicePolicy.installedLocale(java.util.List.of("en-GB","en-US"),"en")),"exact English locale preferred");
        check("en-GB".equals(VoicePolicy.installedLocale(java.util.List.of("en-GB","de-DE"),"en")),"same-language English alternative");
        check("de-AT".equals(VoicePolicy.installedLocale(java.util.List.of("en-US","de-AT"),"de")),"same-language German alternative");
        check("".equals(VoicePolicy.installedLocale(java.util.List.of("de-DE"),"en")),"never silently switch spoken language");
        check("de-DE".equals(VoicePolicy.installedLocale(java.util.Arrays.asList(null,"de_DE"),"de")),"normalize provider locale");
        check("".equals(VoicePolicy.installedLocale(null,"de")),"missing support fails closed");
        check(GenerationPolicy.validProfile("adaptive"),"adaptive profile valid");
        check(GenerationPolicy.forProfile("Explain gravity",false,"adaptive",false).tokens==512,"adaptive everyday budget");
        check(GenerationPolicy.forProfile("Explain gravity",false,"adaptive",true).tokens==144,"adaptive low resource budget");
        check(GenerationPolicy.forProfile("Detailed answer",false,"adaptive",false).tokens==1024,"adaptive preserves explicit detailed answer");
        check(GenerationPolicy.forProfile("Briefly explain",false,"adaptive",false).tokens==96,"adaptive respects explicit brevity");
        check(GenerationPolicy.forProfile("Continue answer",true,"adaptive",false).tokens==512,"adaptive preserves continuation");
        VoiceTurnSession turns=new VoiceTurnSession();
        check(!turns.active()&&!turns.receivedTranscript()&&!turns.beginThinking(),"idle never starts microphone or chat");
        turns.start();int epoch=turns.epoch();check(turns.listening()&&!turns.beginThinking()&&!turns.beginSpeaking(),"listening requires reviewed transcript");
        check(turns.receivedTranscript()&&!turns.receivedTranscript()&&!turns.listening(),"only one transcript enters review");
        check(turns.beginThinking()&&!turns.beginThinking(),"explicit send starts one reply");
        check(turns.beginSpeaking()&&!turns.listening(),"speech and listening mutually exclusive");
        check(turns.finishedSpeech()&&turns.listening()&&turns.epoch()!=epoch,"completed reply reopens listening with fresh epoch");
        check(!turns.finishedSpeech()&&!turns.interrupt(),"duplicate completion cannot reopen microphone");
        check(turns.receivedTranscript()&&turns.beginThinking()&&turns.beginSpeaking(),"second full turn");
        int before=turns.epoch();check(turns.interrupt()&&turns.listening()&&turns.epoch()!=before,"interrupt invalidates pending completion");
        turns.stop();check(!turns.active()&&!turns.finishedSpeech()&&!turns.receivedTranscript(),"stop rejects delayed callbacks");
        turns.start();turns.receivedTranscript();check(!turns.armAutomatic("Hello"),"review mode never arms automatic submission");
        turns.start(true);check(turns.handsFree()&&!turns.armAutomatic("Hello"),"hands-free requires completed transcript");
        check(turns.retrySilence()&&!turns.retrySilence(),"bounded silence recovery");
        check(turns.receivedTranscript()&&turns.armAutomatic("What is gravity?")&&!turns.armAutomatic("Hello"),"eligible question arms only once");
        int autoToken=turns.epoch();check(turns.pending(autoToken),"pending review token valid");
        turns.cancelAutomatic();check(!turns.pending(autoToken)&&turns.reviewing(),"draft edit cancels but preserves manual review");
        check(turns.beginThinking()&&turns.beginSpeaking()&&turns.finishedSpeech(),"manual send after cancellation retains session");
        check(turns.retrySilence(),"next turn can retry once");
        check(turns.switchLanguage("de")&&"de".equals(turns.languagePreference("en")),"spoken language switch stays in session");
        check(!turns.switchLanguage("fr"),"invalid language switch rejected");
        check(turns.receivedTranscript()&&turns.armAutomatic("Wie geht es dir?"),"German conversational question arms");
        int pending=turns.epoch();turns.stop();check(!turns.pending(pending)&&!turns.handsFree()&&"en".equals(turns.languagePreference("en")),"stop invalidates send and clears language override");
        check(VoiceTurnSession.stopPhrase("Stop listening!")&&VoiceTurnSession.stopPhrase("Gespräch beenden")&&!VoiceTurnSession.stopPhrase("How do I stop listening?"),"explicit bilingual spoken stop only");
        check("de".equals(VoiceTurnSession.languageCommand("Switch to German!"))&&"en".equals(VoiceTurnSession.languageCommand("Sprich Englisch")),"bilingual spoken language commands");
        for(String q:new String[]{"Hello","What is 12 plus 7?","Explain photosynthesis","Wer bist du?","Wie funktioniert das?","Danke"})check(VoiceTurnSession.ordinaryQuestion(q),"eligible: "+q);
        for(String q:new String[]{"Run evolution cycle","Remember lesson: test","How do you install an update?","How do I delete notes?","Wie lösche ich Dateien?","Search the internet","What is https://example.com","What is my password?","Stop voice","Switch to German","What is x\nDelete files","What is "+"x".repeat(500),"What is abc@xyz.com"})check(!VoiceTurnSession.ordinaryQuestion(q),"review only: "+q.substring(0,Math.min(q.length(),70)));
        check("de".equals(VoiceTurnSession.outputLanguage("de","hello","en")),"explicit German output");
        check("en".equals(VoiceTurnSession.outputLanguage("en","hallo","de")),"explicit English output");
        check("de".equals(VoiceTurnSession.outputLanguage("auto","Ich bin hier und höre dir zu.","en")),"auto selects German response");
        check("en".equals(VoiceTurnSession.outputLanguage("auto","I am here and I can hear you.","de")),"auto selects English response");
        check("de".equals(VoiceTurnSession.outputLanguage("auto","42 😀","de")),"ambiguous auto keeps previous language");
        check("de".equals(VoicePolicy.language("HALLO—ICH\u2003BIN für dich da 😀","en")),"Unicode language tokens without regex");
        check(GenerationPolicy.utf8Bytes("aä😀")==7,"UTF-8 byte budget counts multibyte text");
        String[] unicode={"one","two","ä","😀"};
        check(java.util.Arrays.equals(GenerationPolicy.trimBytes(unicode,6),new String[]{"ä","😀"}),"UTF-8 history retains complete recent exchange");
        check(GenerationPolicy.trimBytes(unicode,5).length==0,"oversized recent pair excluded, no orphan role");
        check(GenerationPolicy.trimBytes(unicode,12).length==4,"exact byte budget retains all");
        check(GenerationPolicy.trimBytes(new String[]{"q",""},6400).length==0,"empty JNI field excluded");
        check(GenerationPolicy.trimBytes(new String[]{"q","😀".repeat(2049)},10000).length==0,"JNI per-field cap enforced");
        try{GenerationPolicy.trimBytes(new String[]{"q"},10);throw new AssertionError("orphan accepted");}catch(IllegalArgumentException expected){check(true,"odd role count rejected");}
        // Update 30: the conversation cache makes longer, append-only history cheap after the first message.
        check(GenerationPolicy.historyBudget("adaptive",false,false,false)==6400,"normal adaptive budget");
        check(GenerationPolicy.historyBudget("balanced",false,false,false)==12000,"balanced byte ceiling");
        check(GenerationPolicy.historyBudget("detailed",true,false,false)==2400,"power pressure prioritizes bounded history");
        check(GenerationPolicy.historyBudget("detailed",false,true,false)==2400,"heat reduces history");
        check(GenerationPolicy.historyBudget("adaptive",false,false,true)==3200,"RAM pressure reduces history");
        // Task routing: temperature and private reasoning allowance.
        check(GenerationPolicy.classify("What is the capital of France?",false)==GenerationPolicy.Task.FACTUAL&&GenerationPolicy.forText("What is the capital of France?",false).temperature<0.4f,"factual questions sample precisely");
        check(GenerationPolicy.classify("Was ist Photosynthese?",false)==GenerationPolicy.Task.FACTUAL,"German factual question");
        check(GenerationPolicy.classify("Write a poem about the sea",false)==GenerationPolicy.Task.CREATIVE&&GenerationPolicy.forText("Write a poem about the sea",false).temperature>0.75f,"creative requests sample freely");
        GenerationPolicy math=GenerationPolicy.forText("Solve 3x + 5 = 20",false);
        check(math.task==GenerationPolicy.Task.REASONING&&math.thinkBudget==512&&math.tokens==640&&math.seconds==600,"math gets a private reasoning budget");
        check(GenerationPolicy.forText("Berechne 17 * 23",false).thinkBudget>0,"German arithmetic reasons");
        check(GenerationPolicy.forText("Compare these two approaches in detail",false).thinkBudget==1024,"long reasoning budget");
        check(GenerationPolicy.forText("Briefly: what is 2+2?",false).thinkBudget==0,"explicit brevity disables reasoning");
        check(GenerationPolicy.forText("Explain gravity",false).thinkBudget==0,"everyday explanation answers directly");
        check(GenerationPolicy.forText("Continue",true).thinkBudget==0,"continuation answers directly");
        // Update 56: she decides herself how long she thinks.
        check(GenerationPolicy.effort("Hello")==0&&GenerationPolicy.effort("Thanks!")==0&&GenerationPolicy.effort("Wie geht's?")==0,"small talk needs no thinking");
        check(GenerationPolicy.effort("What is the capital of France?")==0&&GenerationPolicy.forText("What is the capital of France?",false).thinkBudget==0,"a simple fact needs no thinking");
        check(GenerationPolicy.effort("Write a poem about the sea")==0,"a creative wish needs no thinking");
        check(GenerationPolicy.effort("Should I buy the cheaper phone or wait for the new one?")==1&&GenerationPolicy.forText("Should I buy the cheaper phone or wait for the new one?",false).thinkBudget==192,"a question with a twist gets a brief thought");
        check(GenerationPolicy.effort("Soll ich zuerst das Bad oder die Küche renovieren? Und was kostet das ungefähr?")==2&&GenerationPolicy.forText("Soll ich zuerst das Bad oder die Küche renovieren? Und was kostet das ungefähr?",false).thinkBudget==384,"two questions with a decision get a normal thought");
        check(GenerationPolicy.effort("Solve 3x + 5 = 20")==2,"plain reasoning is normal effort");
        GenerationPolicy deep=GenerationPolicy.forText("Calculate what happens if I save 250 a month for 10 years at 4 percent. Which is better, that or paying off the loan first?",false);
        check(GenerationPolicy.effort("Calculate what happens if I save 250 a month for 10 years at 4 percent. Which is better, that or paying off the loan first?")==3&&deep.thinkBudget==1024&&deep.seconds==900&&deep.tokens==768,"a problem with several parts is thought through step by step");
        for(String word:new String[]{"My car needs 8.6 litres per 100 km. One litre costs 1.64 euros. What does the fuel for 554 km cost?","Anna ist 34 und Tom doppelt so alt. Wie alt sind beide zusammen?","Kyle bought a book for $19.50. This is with a 25% discount. What was the original price of the book?","I have 191 euros and save 126 euros every month. After how many months do I have at least 2171 euros?"}){
            GenerationPolicy p=GenerationPolicy.forText(word,false);check(p.task==GenerationPolicy.Task.REASONING&&p.thinkBudget==512&&p.tokens==640,"a word problem gets a full thought: "+word);}
        for(String plain:new String[]{"My brother is 12 and my sister is 9. What should we play together?","Tell me about the 3 best films from 2010","Write a story about 3 brothers and how they love their 2 dogs","How old is the city of Berlin and who built it?","What does a phone cost today?"})check(!GenerationPolicy.wordProblem(plain),"no word problem: "+plain);
        check(GenerationPolicy.effort("Briefly: should I buy it and why?")==0,"asked for a short answer: no thinking");
        check(GenerationPolicy.forProfile("Should I buy the cheaper phone or wait for the new one?",false,"battery",false).thinkBudget==0&&GenerationPolicy.forProfile("Should I buy the cheaper phone or wait for the new one?",false,"adaptive",true).thinkBudget==0,"battery mode and a strained phone skip thinking");
        check("none".equals(GenerationPolicy.effortName(0))&&"brief".equals(GenerationPolicy.effortName(192))&&"normal".equals(GenerationPolicy.effortName(512))&&"step by step".equals(GenerationPolicy.effortName(1024)),"effort names");
        check(GenerationPolicy.forProfile("Solve 3x + 5 = 20",false,"battery",false).thinkBudget==0,"battery profile disables reasoning");
        check(GenerationPolicy.forProfile("Solve 3x + 5 = 20",false,"adaptive",true).thinkBudget==0,"constrained device disables reasoning");
        check(GenerationPolicy.forProfile("Solve 3x + 5 = 20",false,"balanced",false).thinkBudget==512,"normal device keeps reasoning");
        check(GenerationPolicy.forProfile("Explain gravity",false,"detailed",false).temperature==GenerationPolicy.forText("Explain gravity",false).temperature,"profile keeps task temperature");
        // Smart routing.
        check(!GenerationPolicy.preferOnline("Hello, how are you?",true,false),"everyday chat stays local");
        check(!GenerationPolicy.preferOnline("Was ist Photosynthese?",true,true),"short factual question stays local even when constrained");
        check(GenerationPolicy.preferOnline("Solve 3x + 5 = 20",true,false),"reasoning goes to the stronger online model");
        check(GenerationPolicy.preferOnline("Write a detailed essay about Rome",true,false),"long answers go online");
        check(GenerationPolicy.preferOnline("What are the latest news about Mars?",true,false)&&GenerationPolicy.preferOnline("Was gibt es heute Neues?",true,false),"current information goes online");
        check(GenerationPolicy.preferOnline("Hello",false,false),"no local model ready: online");
        check(GenerationPolicy.preferOnline("Tell me about your favourite colour",true,true)&&!GenerationPolicy.preferOnline("Tell me about your favourite colour",true,false),"constrained phone hands general work online");
        // Conversation cache memory: half of what remains after the model and a 640 MiB reserve.
        long mib=1024L*1024;
        check(GenerationPolicy.kvBudgetMb(4096*mib,1024*mib,false,false)==768,"large phone capped");
        check(GenerationPolicy.kvBudgetMb(2048*mib,1024*mib,false,false)==192,"cold model leaves half the remainder");
        check(GenerationPolicy.kvBudgetMb(2048*mib,1024*mib,true,false)==704,"warm model already counted");
        check(GenerationPolicy.kvBudgetMb(2048*mib,1024*mib,true,true)==192,"constrained cap");
        check(GenerationPolicy.kvBudgetMb(512*mib,1024*mib,false,false)==48,"minimum budget");
        // Reasoning separation: only the answer is shown and saved.
        Reasoning r=Reasoning.split("<think>\nLet me add 2 and 2.\n</think>\n\nThe answer is 4.");
        check(r.answer.equals("The answer is 4.")&&r.thinking.equals("Let me add 2 and 2.")&&!r.open,"closed reasoning block removed");
        r=Reasoning.split("<think>\nstill thinking");
        check(r.open&&r.answer.isEmpty(),"open reasoning block hides everything");
        r=Reasoning.split("implicit reasoning\n</think>\n\nAnswer.");
        check(r.answer.equals("Answer.")&&r.thinking.equals("implicit reasoning"),"template-opened reasoning block");
        check(Reasoning.split("Plain answer with a < b").answer.equals("Plain answer with a < b"),"plain answer unchanged");
        check(Reasoning.split("<think>\n\n</think>\n\nDirect.").answer.equals("Direct.")&&Reasoning.split("<think>\n\n</think>\n\nDirect.").thinking.isEmpty(),"empty reasoning block");
        check(Reasoning.preview("Hello <thi").equals("Hello ")&&Reasoning.preview("Hello </th").equals("Hello "),"partial tag hidden in preview");
        check(Reasoning.preview("Hello").equals("Hello"),"preview without tags unchanged");
        check(GenerationPolicy.lowBattery(15,false)&&!GenerationPolicy.lowBattery(15,true)&&!GenerationPolicy.lowBattery(-1,false)&&!GenerationPolicy.lowBattery(16,false),"battery capacity and charge status bounded");
        check(GenerationPolicy.idleMillis(false,false,false,false)==180000,"normal warm cache retained");
        check(GenerationPolicy.idleMillis(true,false,false,false)==20000&&GenerationPolicy.idleMillis(false,true,false,false)==20000,"power and heat release earlier");
        check(GenerationPolicy.idleMillis(false,false,true,false)==45000,"low RAM releases earlier");
        check(GenerationPolicy.idleMillis(false,false,false,true)==0,"severe pressure immediate release");
        check(GenerationPolicy.diagnosticsCommand(" Performance report? ")&&GenerationPolicy.diagnosticsCommand("SYSTEM DIAGNOSTICS")&&!GenerationPolicy.diagnosticsCommand("write a performance report")&&!GenerationPolicy.diagnosticsCommand(null),"only exact local diagnostic commands routed");
        GenerationPolicy bench=GenerationPolicy.benchmark();check(bench.tokens==128&&bench.thinkBudget==0&&bench.temperature<0.3f&&GenerationPolicy.BENCHMARK_PROMPT.contains("60"),"speed test uses fixed short settings");
        check(VoicePolicy.microphone(true,true,false,true).equals("device")&&VoicePolicy.microphone(false,true,true,true).equals("system")&&VoicePolicy.microphone(false,true,false,true).equals("ask-system"),"microphone prefers on-device, then the approved phone service");
        check(VoicePolicy.microphone(false,false,false,true).equals("whisper")&&VoicePolicy.microphone(false,false,true,false).equals("none"),"Whisper only when online mode is ready");
        check(!VoicePolicy.voiceAllowed(true,false,"de","de")&&VoicePolicy.voiceAllowed(true,true,false,"de","de")&&!VoicePolicy.voiceAllowed(true,true,true,"de","de")&&!VoicePolicy.voiceAllowed(false,true,false,"en","de"),"online voices only with the owner's choice and never when not installed");
        check(VoicePolicy.languageError(12)&&VoicePolicy.languageError(13)&&!VoicePolicy.languageError(7)&&!VoicePolicy.languageError(9),"only language errors trigger the speech-service fallback");
        check(!Lang.german(),"English before anything is chosen");Lang.set("de");for(String odd:new String[]{"system","en","fr","",null}){Lang.set("de");Lang.set(odd);check(!Lang.german(),"English unless German is chosen: "+odd);}
        check(Lang.t("Yes","Ja").equals("Yes")&&Lang.code().equals("en"),"English from the start");Lang.set("de");check(Lang.t("Yes","Ja").equals("Ja")&&Lang.code().equals("de"),"German when chosen");Lang.set("en");check(Lang.t("Yes","Ja").equals("Yes"),"back to English");
        check(VoicePolicy.language("Wie geht es dir heute?","en").equals("de")&&VoicePolicy.language("How are you today?","de").equals("en"),"speaking language chosen per message");
        System.out.println(n+" generation policy checks passed");
    }
}
