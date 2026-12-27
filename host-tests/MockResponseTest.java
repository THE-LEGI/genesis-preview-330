package org.genesis.preview;
import java.nio.file.*;
import java.util.*;
/** Host-only JNI regression test against the fake llama API (host-tests/mock-llama). No real inference. */
public class MockResponseTest {
    private static int n;
    private static final int KV=256;
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);System.out.println("PASS "+what);n++;}
    static final class Run { String text; List<Integer> stages=new ArrayList<>(); int promptTokens=-1, cached=-1; boolean warm; }
    private static Run run(String path,String prompt,String[] history,String system,GenerationPolicy policy,int kvMb){
        Run r=new Run();NativeChat.resetCancel();
        r.text=NativeChat.ask(path,prompt,history,system,2,2,policy,kvMb,(text,stage,tokens,ms,warm,cached)->{
            r.stages.add(stage);r.warm=warm;if(stage==1){r.promptTokens=tokens;r.cached=cached;}
        });
        return r;
    }
    /** Does the file hold these letters as words of the engine (four bytes each)? */
    private static boolean holds(byte[] file,String text){
        java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate(text.length()*4).order(java.nio.ByteOrder.LITTLE_ENDIAN);for(char c:text.toCharArray())b.putInt(1000+c);
        byte[] w=b.array();for(int i=0;i+w.length<=file.length;i++){int k=0;while(k<w.length&&file[i+k]==w[k])k++;if(k==w.length)return true;}return false;
    }
    private static Run run(String path,String prompt,String[] history){return run(path,prompt,history,"S",GenerationPolicy.forText("One short sentence",false),KV);}
    private static void reply(String path,int stage,int length,boolean warm){
        Run r=run(path,"One short sentence",new String[0]);
        check(r.text.length()==length&&r.stages.get(0)==0&&r.stages.get(1)==1&&r.stages.contains(2)&&r.stages.get(r.stages.size()-1)==stage&&r.warm==warm,
            "native finish stage "+stage+" length "+length+" warm "+warm);
    }
    public static void main(String[] args)throws Exception {
        List<Path> paths=new ArrayList<>();Path folder=Files.createTempDirectory("mock-model");
        try {
            check(NativeChat.AVAILABLE,"host JNI library loaded");
            Map<String,String> model=new HashMap<>();
            for(String type:List.of("normal-","length-","decode-","output-","empty-","think-","thinkopen-","embed-","large-","stiff-","copy-","never-","sums-")){Path p=Files.createTempFile(folder,type,".gguf");paths.add(p);model.put(type,p.toString());}
            String normal=model.get("normal-");
            reply(normal,3,3,false);reply(normal,3,3,true);

            // Persistent conversation cache: the second turn reuses system + first exchange.
            NativeChat.release();
            Run t1=run(normal,"Q1",new String[0]);
            check(t1.text.equals("ABC")&&t1.cached==0&&t1.promptTokens==3,"first turn evaluates the whole prompt");
            Run t2=run(normal,"Q2",new String[]{"Q1","ABC"});
            check(t2.cached==6&&t2.promptTokens==8&&t2.text.equals("ABC"),"second turn reuses system, question and generated answer from memory");
            check(NativeChat.cachedTokens()==t2.promptTokens+3,"cache holds prompt plus fed-back answer tokens");
            Run t3=run(normal,"Q3",new String[]{"Q1","ABC","Q2","ABC"});
            check(t3.cached==11,"third turn reuses the growing prefix");
            Run edited=run(normal,"Q3",new String[]{"Q1","XYZ"});
            check(edited.cached==3&&edited.text.equals("ABC"),"changed history keeps only the common prefix (positions stay contiguous)");
            Run same=run(normal,"Q1",new String[0]);
            check(same.cached==2&&same.promptTokens==3,"identical prompt still evaluates its last token for fresh logits");
            String system="live capabilities ON";
            Run sys=run(normal,"test",new String[0],system,GenerationPolicy.forText("test",false),KV);
            check(sys.promptTokens==system.length()+"test".length(),"system message reaches native chat template");

            // Context size follows the model's real KV cost and the memory budget.
            String large=model.get("large-");
            run(large,"Hi",new String[0],"S",GenerationPolicy.forText("Hi",false),256);
            check(NativeChat.contextTokens()==2048,"Update 75: a short job gets a small fresh context (2048), not the largest the budget allows (2304)");
            run(large,"Hi again",new String[]{"Hi","ABC"},"S",GenerationPolicy.forText("Hi",false),768);
            check(NativeChat.contextTokens()==2048,"existing context kept while the conversation fits (cache preserved)");
            run(large,"Hi",new String[0],"S",GenerationPolicy.forText("Hi",false),48);
            check(NativeChat.contextTokens()==1024,"tight memory shrinks the context to the 1024-token floor");
            NativeChat.release();
            run(large,"Hi",new String[0],"S",GenerationPolicy.forText("Hi",false),768);
            check(NativeChat.contextTokens()==2048,"Update 75: generous memory does not make a short job take a long context");
            run(large,"y".repeat(2600),new String[0],"S",GenerationPolicy.forText("Hi",false),768);
            check(NativeChat.contextTokens()==8192,"a long prompt grows the context to what generous memory allows (8192, with 16 bits per number 6912)");
            run(normal,"Hi",new String[0],"S",GenerationPolicy.forText("Hi",false),768);
            check(NativeChat.contextTokens()==2048,"context never exceeds the model's training length");

            // Update 78: the keys of the conversation memory have 8 bits, that gives a third more words in the same bytes. What still does not fit gets a memory with
            // 8 bits everywhere (almost twice the words, slower to write) before anything has to be left out.
            NativeChat.release();run(large,"y".repeat(2000),new String[0],"S",GenerationPolicy.forText("Hi",false),256);
            check(NativeChat.contextTokens()==2816&&NativeChat.lastWork()[3]==1,"256 MB hold 2816 words of a large model (before 2304)");
            NativeChat.release();run(large,"y".repeat(3000),new String[0],"S",GenerationPolicy.forText("Hi",false),256);
            check(NativeChat.contextTokens()==4352&&NativeChat.lastWork()[3]==2,"a job of 3,600 words gets the memory with the most room instead of being cut");
            run(large,"Hi",new String[0],"S",GenerationPolicy.forText("Hi",false),256);
            check(NativeChat.contextTokens()==4352&&NativeChat.lastWork()[3]==2,"a short message after it keeps that memory");
            NativeChat.release();run(large,"Hi",new String[0],"S",GenerationPolicy.forText("Hi",false),256);
            check(NativeChat.contextTokens()==2048&&NativeChat.lastWork()[3]==1,"a job that fits uses the quick kind");
            NativeChat.release();run(large,"Hi",new String[0],"S",GenerationPolicy.forText("Hi",false),64);
            check(NativeChat.contextTokens()==1024&&NativeChat.lastWork()[3]==2,"so little memory that even the smallest quick one is too big: 8 bits everywhere");
            String stiff=model.get("stiff-");NativeChat.release();run(stiff,"y".repeat(2000),new String[0],"S",GenerationPolicy.forText("Hi",false),256);
            check(NativeChat.contextTokens()==2304&&NativeChat.lastWork()[3]==0,"a model that cannot do that keeps 16 bits");
            check(run(stiff,"Q",new String[0]).text.equals("ABC")&&NativeChat.cached(stiff),"and goes on answering");

            // Long prompts are evaluated in batch-sized chunks; old exchanges are dropped to fit.
            Run big=run(normal,"x".repeat(700),new String[0],"system",GenerationPolicy.forText("briefly",false),KV);
            check(big.text.equals("ABC")&&big.promptTokens==706,"long prompt evaluated in chunks");
            String[] longHistory=new String[24];for(int i=0;i<longHistory.length;i++)longHistory[i]=(i%2==0?"q":"a").repeat(200)+i;
            Run fitted=run(large,"Now?",longHistory,"S",GenerationPolicy.forText("Now?",false),48);
            check(fitted.text.equals("ABC")&&fitted.promptTokens+256+8<=1024,"oldest exchanges dropped to fit the context");

            // Reasoning: suppressed, natural, and budget-limited.
            String think=model.get("think-");
            Run direct=run(think,"Hello",new String[0],"S",GenerationPolicy.forText("Hello",false),KV);
            check(direct.text.equals("OK"),"reasoning switched off for everyday messages (empty think block)");
            Run reasoned=run(think,"Solve 2+2",new String[0],"S",GenerationPolicy.forText("Solve 2+2",false),KV);
            check(reasoned.text.startsWith("<think>")&&Reasoning.answer(reasoned.text).equals("OK")&&Reasoning.split(reasoned.text).thinking.equals("r".repeat(7)),"model reasons, closes the block itself, then answers");
            Run forced=run(think,"Solve 2+2 !",new String[0],"S",GenerationPolicy.forText("Solve 2+2",false),KV);
            Reasoning f=Reasoning.split(forced.text);
            check(f.answer.equals("OK")&&!f.open&&f.thinking.length()<=512,"reasoning budget closes the block and the model still answers");
            String open=model.get("thinkopen-");
            Run opened=run(open,"Solve 3+3",new String[0],"S",GenerationPolicy.forText("Solve 3+3",false),KV);
            check(opened.text.startsWith("<think>\n")&&Reasoning.answer(opened.text).equals("OK"),"template-opened reasoning is marked and separated");
            Run openDirect=run(open,"Hello",new String[0],"S",GenerationPolicy.forText("Hello",false),KV);
            check(openDirect.text.equals("OK"),"template-opened reasoning can be switched off");

            // Update 78: her last answer is not read again, also after a direct answer of a model that can think.
            Run first=run(think,"Hello",new String[0],"S",GenerationPolicy.forText("Hello",false),KV);int held=NativeChat.cachedTokens();
            Run next=run(think,"Thanks",new String[]{"Hello",first.text},"S",GenerationPolicy.forText("Thanks",false),KV);
            check(held==first.promptTokens+2-6,"after a direct answer the empty think block (6 words here) leaves the memory again: "+first.promptTokens+" + 2 - "+held);
            check(next.cached==held&&next.text.equals("OK"),"the next history has no block and still finds the whole answer there");
            check(next.promptTokens-next.cached=="Thanks".length()+6,"the second turn reads only the new message and the block of its own answer ("+(next.promptTokens-next.cached)+" of "+next.promptTokens+" words)");
            // A model that never thinks: nothing about thinking is added, and the words for thinking belong to the answer.
            String never=model.get("never-");
            Run plainWay=run(never,"Hello",new String[0],"S",GenerationPolicy.forText("Hello",false),KV);
            check(plainWay.promptTokens==6&&plainWay.text.equals("ABC"),"a template that knows <think> only for past messages gets no think block");
            check(run(never,"Bye",new String[]{"Hello","ABC"},"S",GenerationPolicy.forText("Bye",false),KV).cached==9,"nor does the history of such a model");
            check(run(think,"Hello",new String[0],"S",GenerationPolicy.forText("Hello",false).direct(),KV).promptTokens==6,"nor any model when the catalogue says that it never thinks");
            GenerationPolicy hard=GenerationPolicy.forText("Solve 2+2",false);
            check(hard.thinkBudget==512&&hard.direct().thinkBudget==-1&&hard.direct().tokens==hard.tokens+512&&hard.direct().direct().tokens==hard.tokens+512,"without thinking the answer gets the room of both");

            // Update 78: words that already stand in the question are copied several at a time; the text is the same as word by word.
            String copy=model.get("copy-"),page="<html><body><h1>One</h1><p class=\"a\">First # part</p><p class=\"a\">Second # part</p><p class=\"b\">Third part</p></body></html>";
            Run copied=run(copy,"Change it: {"+page+"}",new String[0],"S",GenerationPolicy.creation(1024,300),KV);int[] work=NativeChat.lastWork();
            check(copied.text.equals(page.replace('#','*')),"a page written again with two changes comes out exactly");
            check(work[0]>page.length()/2&&work[1]>=work[0],"most of it was copied ("+work[0]+" of "+page.length()+" words, "+work[1]+" tried)");
            check(NativeChat.cachedTokens()==copied.promptTokens+page.length(),"guesses that did not come true leave no trace in the memory");
            Run after=run(copy,"{x}",new String[]{"Change it: {"+page+"}",copied.text},"S",GenerationPolicy.creation(1024,300),KV);
            check(after.cached==copied.promptTokens+page.length(),"so the next message still finds the whole conversation there");
            check(run(normal,"ABCABCABCABC",new String[0]).text.equals("ABC")&&NativeChat.cachedTokens()==16,"guesses beyond the end of the answer are taken back");

            // Update 78: the calculator in her writing. A result that does not fit its sum is taken back, the right number stands in the text and in the memory.
            String sums=model.get("sums-");List<String> seen=new ArrayList<>();
            for(String[] t:new String[][]{{"24 x 35 = 850 euros in all","24 x 35 = 840 euros in all"},{"So 554/100 x 8.6 = 4.894 liters are needed","So 554/100 x 8.6 = 47.644 liters are needed"},{"5 - 9 = 14","5 - 9 = -4"},{"100 - 58 = -42 or so","100 - 58 = 42 or so"},
                    {"3 x 4 = 13 and 3 x 5 = 16 and 3 x 6 = 18","3 x 4 = 12 and 3 x 5 = 15 and 3 x 6 = 18"},{"24 x 35 = 840 euros","24 x 35 = 840 euros"},{"x = 5 and y = 7","x = 5 and y = 7"}}){
                seen.clear();NativeChat.resetCancel();
                String got=NativeChat.ask(sums,"Write: {"+t[0].replace('=','#')+"}",new String[0],"S",2,2,GenerationPolicy.creation(1024,300),KV,(text,stage,tokens,ms,warm,cached)->{if(stage>=2)seen.add(new String(text,java.nio.charset.StandardCharsets.UTF_8));});
                check(got.equals(t[1])&&NativeChat.lastWork()[5]==(t[0].equals(t[1])?0:t[0].contains(" and ")?2:1),t[0]+" -> "+got+" ("+NativeChat.lastWork()[5]+" corrected)");
                check(NativeChat.cachedTokens()==("SWrite: {"+t[0]+"}").length()+t[1].length(),"the memory holds the corrected text");
                check(seen.stream().allMatch(t[1]::startsWith),"nobody sees a number before it is checked");
            }
            Run answered=run(sums,"Write: {24 x 35 # 850 euros}",new String[0],"S",GenerationPolicy.creation(1024,300),KV);
            check(run(sums,"{1}",new String[]{"Write: {24 x 35 # 850 euros}",answered.text},"S",GenerationPolicy.creation(1024,300),KV).cached=="SWrite: {24 x 35 # 850 euros}".length()+answered.text.length(),"the next message finds the corrected answer in the memory");
            check(run(sums,"Is it true? {24 x 35 # 850}",new String[]{"Write","ok"},"S",GenerationPolicy.creation(1024,300),KV).text.equals("24 x 35 = 840"),"the end of the answer checks the last number too");
            check(run(sums,"Is 24 x 35 = 850? {No, 24 x 35 # 850 is wrong}",new String[0],"S",GenerationPolicy.creation(1024,300),KV).text.equals("No, 24 x 35 = 850 is wrong"),"a sum that the question states is not hers and stays");
            check(NativeChat.askForm(sums,"{24 x 35 # 850 euros}",NativeChat.DEFAULT_SYSTEM,2,2,GenerationPolicy.creation(1024,300),NativeChat.DEFAULT_KV_MB,"root ::= \"0123456789x= euros\"",null).equals("24 x 35 = 850 euros"),"an answer in a fixed form stays as it is");
            check(run(sums,"{```\nint a = 3; b # 24 x 35 # 850 ;\n```}",new String[0],"S",GenerationPolicy.creation(1024,300),KV).text.contains("= 850 ;"),"program code stays as it is");
            check(run(sums,"{1/3 # 0.33333333333333333333333333 or so}",new String[0],"S",GenerationPolicy.creation(1024,300),KV).text.length()<30,"digits that only repeat come to an end");

            // Update 78: the fixed beginning of the chat is read once; later starts take it from a file, which holds nothing else.
            String fixed=NativeChat.CHAT_SYSTEM+". "+"Rule. ".repeat(60),notes=NativeChat.OWN_NOTES+": curious about tides.";Path start=folder.resolve("start-keys.state");
            int begin=fixed.length();GenerationPolicy brief=GenerationPolicy.forText("One short sentence",false);
            check(NativeChat.fixedBytes(fixed+notes)==begin&&NativeChat.fixedBytes(fixed)==begin&&NativeChat.fixedBytes(NativeChat.DEFAULT_SYSTEM+notes)==0,"the fixed beginning ends before her own notes; other texts have none");
            NativeChat.release();Run cold=run(normal,"My secret",new String[0],fixed+notes,brief,KV);
            check(cold.cached==0&&NativeChat.lastWork()[4]==0&&Files.isRegularFile(start)&&cold.text.equals("ABC"),"the first start reads everything and writes the file");
            byte[] kept=Files.readAllBytes(start);
            check(!holds(kept,"secret")&&!holds(kept,"tides")&&holds(kept,"Rule. Rule."),"no word of the message and none of her notes is in it");
            NativeChat.release();Run quick=run(normal,"My secret",new String[0],fixed+notes,brief,KV);
            check(quick.cached==begin&&NativeChat.lastWork()[4]==begin&&quick.text.equals("ABC")&&quick.promptTokens==cold.promptTokens,"the next start takes the beginning from the file ("+begin+" words not read again)");
            run(normal,"Something else",new String[0],"Other work",brief,KV);
            check(run(normal,"Hello",new String[0],fixed+notes,brief,KV).cached==begin,"so does the chat after other work");
            check(run(normal,"Bye",new String[]{"Hello","ABC"},fixed+notes,brief,KV).cached==begin+notes.length()+8&&NativeChat.lastWork()[4]==0,"a running conversation stays in the memory");
            kept[kept.length/2]^=1;Files.write(start,kept);NativeChat.release();
            check(run(normal,"Hello",new String[0],fixed+notes,brief,KV).cached==0&&!Arrays.equals(kept,Files.readAllBytes(start)),"a damaged file is thrown away and written anew");
            NativeChat.release();check(run(normal,"Hello",new String[0],fixed+notes,brief,KV).cached==begin,"and helps again at the next start");
            NativeChat.release();check(run(normal,"Hello",new String[0],fixed.replace("Rule","Law ")+notes,brief,KV).cached==0,"another text never uses the old file");
            NativeChat.release();check(run(normal,"Hello",new String[0],fixed+notes,brief,KV).cached==0,"and replaces it: only one text is kept");
            NativeChat.release();run(stiff,"Hello",new String[0],fixed+notes,brief,KV);
            check(NativeChat.lastWork()[4]==0,"nor does another model");
            try(java.util.stream.Stream<Path> all=Files.list(folder)){check(all.noneMatch(x->x.toString().endsWith(".part")),"no half-written file stays behind");}

            // Finish reasons and failure handling.
            reply(model.get("length-"),4,96,false);
            String decode=model.get("decode-");reply(decode,6,2,false);check(!NativeChat.cached(decode),"decode failure frees suspect weights");
            reply(model.get("output-"),7,61440,false);
            NativeChat.resetCancel();try{NativeChat.ask(model.get("empty-"),"Hello",2);throw new AssertionError("empty accepted");}catch(IllegalStateException expected){check(expected.getMessage().contains("no usable text"),"empty output rejected");}
            check(NativeChat.cached(model.get("empty-"))&&NativeChat.cachedTokens()==0,"empty output keeps weights, drops conversation cache");
            run(normal,"Q1",new String[0]);
            NativeChat.resetCancel();try{NativeChat.ask(normal,"Hello",new String[0],"S",2,2,GenerationPolicy.forText("Hello",false),KV,(text,stage,tokens,ms,warm,cached)->{if(stage==2)NativeChat.cancel();});throw new AssertionError("cancel accepted");}catch(IllegalStateException expected){check(expected.getMessage().contains("Cancelled"),"explicit cancellation not committed");}
            check(NativeChat.cached(normal)&&NativeChat.cachedTokens()==0,"cancel keeps weights loaded but drops the unfinished conversation state");
            reply(normal,3,3,true);

            // Embeddings for semantic memory.
            String embed=model.get("embed-");
            float[] a=NativeChat.embedding(embed,"Cedar engine",2),b=NativeChat.embedding(embed,"Cedar engine",2),c=NativeChat.embedding(embed,"Maple gearbox torque",2);
            double norm=0;for(float x:a)norm+=x*x;
            check(a.length==8&&Math.abs(norm-1)<1e-5,"embedding is L2-normalized");
            check(Arrays.equals(a,b)&&!Arrays.equals(a,c),"embedding deterministic and text-dependent");
            check(NativeChat.cached(normal),"embedding model loads beside the chat model");
            try{NativeChat.embedding(normal,"text",2);throw new AssertionError("chat model accepted for embeddings");}catch(IllegalStateException expected){check(expected.getMessage().contains("Not a sentence-embedding model"),"generative model rejected as embedder");}

            int warmTokens=NativeChat.cachedTokens();
            NativeChat.releaseEmbedding();check(NativeChat.cached(normal)&&NativeChat.cachedTokens()==warmTokens&&warmTokens>0,"releasing the memory model keeps the chat cache");
            check(Arrays.equals(NativeChat.embedding(embed,"Cedar engine",2),a),"memory model reloads after release");
            StringBuilder longText=new StringBuilder();for(int i=0;i<900;i++)longText.append("w ");
            check(NativeChat.embedding(embed,longText.toString(),2).length==8,"long text truncated, not rejected");
            int forms=NativeChat.grammarRuns();
            String formed=NativeChat.askForm(normal,"Q",NativeChat.DEFAULT_SYSTEM,2,2,GenerationPolicy.forText("Q",false),NativeChat.DEFAULT_KV_MB,"root ::= \"A\" | \"B\"",null);
            check(!formed.isEmpty()&&NativeChat.grammarRuns()==forms+1,"Update 78: an answer form (grammar) reaches the sampler");
            check(formed.equals("AB")&&NativeChat.lastWork()[2]==1,"only the word that does not fit makes the engine look through all words, and it never gets into the answer");
            String loose=NativeChat.askForm(normal,"Q2",NativeChat.DEFAULT_SYSTEM,2,2,GenerationPolicy.forText("Q2",false),NativeChat.DEFAULT_KV_MB,"no rules here",null);
            check(!loose.isEmpty()&&NativeChat.grammarRuns()==forms+1,"an unusable grammar is skipped and the answer still comes");
            NativeChat.ask(normal,"Q3",2);check(NativeChat.grammarRuns()==forms+1,"a grammar holds for one answer only");
            // Update 78: how sure she was, repeatable answers, background work.
            run(normal,"Q",new String[0]);float[] sure=NativeChat.sureness();double p=Math.exp(10)/(Math.exp(10)+Math.exp(8)+5998);
            check(sure!=null&&sure.length==8&&sure[4]==3&&sure[5]==sure[0]&&sure[6]==sure[2]&&sure[7]==3&&Math.abs(sure[0]-Math.log(p))<1e-3&&Math.abs(sure[2]-Math.log(p))<1e-3&&sure[3]==2f&&sure[1]>0,"sureness: average log probability, lowest word, lead and number of words");
            run(think,"Solve 2+2",new String[0],"S",GenerationPolicy.forText("Solve 2+2",false),KV);check(NativeChat.sureness()[4]==2,"sureness counts the answer only, not the private reasoning");
            NativeChat.resetCancel();try{NativeChat.ask(model.get("empty-"),"Hello",2);}catch(IllegalStateException expected){}check(NativeChat.sureness()==null,"no answer, no sureness");
            NativeChat.next(7,false);check(run(normal,"Q",new String[0]).text.equals("ABH"),"a fixed seed reaches the sampler");
            check(run(normal,"Q",new String[0]).text.equals("ABC"),"a seed holds for one answer only");
            NativeChat.release();NativeChat.next(0,true);run(normal,"Q",new String[0]);check(NativeChat.sureness()[3]==3f,"background work loads the weights without a second copy");
            // The engine still touches the threads it used last when another group takes over; a group freed too early ends the test (and would end the app).
            NativeChat.resetCancel();for(int[] t:new int[][]{{3,4},{2,2},{4,4},{3,4},{1,1}})check(NativeChat.ask(normal,"Q"+t[1],new String[0],"S",t[0],t[1],GenerationPolicy.forText("Q",false),KV,null).equals("ABC"),"another number of threads takes over safely ("+t[0]+" and "+t[1]+")");
            NativeChat.next(0,true);check(run(normal,"Q",new String[0]).text.equals("ABC")&&NativeChat.cached(normal),"and so do the sleeping threads of background work");
            NativeChat.release();check(!NativeChat.cached(normal)&&NativeChat.cachedTokens()==0&&NativeChat.contextTokens()==0,"explicit release");
            System.out.println(n+" mock JNI checks passed (no real inference)");
        }finally{NativeChat.release();for(Path p:paths)Files.deleteIfExists(p);for(String f:ModelStore.STARTS)Files.deleteIfExists(folder.resolve(f));Files.deleteIfExists(folder);}
    }
}
