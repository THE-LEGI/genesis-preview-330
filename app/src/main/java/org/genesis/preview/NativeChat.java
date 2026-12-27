package org.genesis.preview;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
final class NativeChat {
    static final boolean AVAILABLE;
    static { boolean ok; try {System.loadLibrary("genesis_native"); ok=true;} catch(LinkageError e){ok=false;} AVAILABLE=ok; }
    /** stage 0 prepare, 1 prompt (tokens = prompt tokens), 2 preview, 3..7 final (see GenerationPolicy.finish).
     *  reused: the model weights were already loaded. cachedTokens: prompt tokens reused from the previous turn's KV memory. */
    interface Progress { void onProgress(byte[] text,int stage,int tokens,long millis,boolean reused,int cachedTokens); }
    static native void resetCancel();
    static native void cancel();
    /** Update 78: an answer form (GBNF grammar) for the next generate call only; null or empty clears it. */
    private static native void setGrammar(byte[] grammar);
    /** How many answers were written inside a grammar since the app started (for tests and the diagnosis log). */
    static native int grammarRuns();
    /** Like ask, but the answer must follow the grammar. When the engine cannot use the grammar the answer is free text, as before. */
    static String askForm(String path,String prompt,String system,int threads,int batchThreads,GenerationPolicy policy,int kvBudgetMb,String grammar,Progress progress){
        return askForm(path,prompt,new String[0],system,threads,batchThreads,policy,kvBudgetMb,grammar,progress);
    }
    /** The same with the messages before it: question, answer, question, answer … */
    static synchronized String askForm(String path,String prompt,String[] history,String system,int threads,int batchThreads,GenerationPolicy policy,int kvBudgetMb,String grammar,Progress progress){
        if(!AVAILABLE)throw new IllegalStateException("Native engine unavailable.");
        setGrammar(grammar==null||grammar.isEmpty()?null:grammar.getBytes(StandardCharsets.UTF_8));
        try{return ask(path,prompt,history,system,threads,batchThreads,policy,kvBudgetMb,progress);}finally{setGrammar(null);}
    }
    /** Update 78: settings for the next answer only. seed 0 = a different answer every time, otherwise the same seed gives the same answer.
     *  gentle = work of her own in the background: threads that sleep while they wait, and weights that stay in the file (less memory, slower reading). */
    private static native void setNext(int seed,boolean gentle);
    static void next(int seed,boolean gentle){if(AVAILABLE)setNext(seed,gentle);}
    /** Update 78: how sure the engine was of the words of its last answer: average log probability, spread of the first word (0 = no doubt),
     *  lowest word, average lead over the second choice, number of words; then average, lowest word and number of words of the first sentence only.
     *  null without an answer. Read it right after the answer. */
    static native float[] sureness();
    /** Update 78: what the engine did for its last answer: words copied from the question, words tried for copying, how often the whole vocabulary was
     *  checked against the answer form, the kind of conversation memory (0 = 16 bits, 1 = keys with 8, 2 = keys and values with 8), words of the fixed
     *  beginning read from its file, results of sums that were corrected while she wrote (reckon.h). */
    static native int[] lastWork();
    static native void release();
    /** Frees only the embedding model; the chat model and its conversation cache stay loaded. */
    static native void releaseEmbedding();
    /** Tokens currently held in the persistent conversation context (0 after release). */
    static native int cachedTokens();
    /** Size of the persistent conversation context in tokens (0 when none is allocated). */
    static native int contextTokens();
    private static native boolean isCached(byte[] path);
    private static native byte[] generate(byte[] path,byte[] prompt,byte[][] history,byte[] system,int fixedBytes,int threads,int batchThreads,int maxTokens,int seconds,float temperature,int thinkBudget,int kvBudgetMb,Progress progress);
    private static native float[] embed(byte[] path,byte[] text,int threads);
    static final String DEFAULT_SYSTEM="You are GENESIS, a helpful assistant. Do not invent tool results.";
    static final int DEFAULT_KV_MB=256;
    /** Update 78: the chat's system text begins the same way at every start of the app (who she is, her rules, the version). Behind it stand her own
     *  notes, which change. The engine keeps what it read of that beginning in a file beside the model; her notes and the owner's words never get there.
     *  Returns the length of the beginning in bytes, 0 for every other text. */
    static final String CHAT_SYSTEM="You are GENESIS, speaking in the first person through the active language model",OWN_NOTES=" Your own character notes, written by you";
    static int fixedBytes(String system){
        if(!system.startsWith(CHAT_SYSTEM))return 0;
        int end=system.indexOf(OWN_NOTES);
        return (end<0?system:system.substring(0,end)).getBytes(StandardCharsets.UTF_8).length;
    }
    static boolean cached(String path){return AVAILABLE&&isCached(path.getBytes(StandardCharsets.UTF_8));}
    static String ask(String path,String prompt,int threads){return ask(path,prompt,new String[0],threads,threads,null);}
    static String ask(String path,String prompt,String[] history,int threads,int batchThreads,Progress progress) {
        return ask(path,prompt,history,threads,batchThreads,GenerationPolicy.forText(prompt,false),progress);
    }
    static String ask(String path,String prompt,String[] history,int threads,int batchThreads,GenerationPolicy policy,Progress progress) {
        return ask(path,prompt,history,DEFAULT_SYSTEM,threads,batchThreads,policy,DEFAULT_KV_MB,progress);
    }
    /** Returns the raw model output, which may contain a leading reasoning block; see Reasoning.answer. */
    static String ask(String path,String prompt,String[] history,String system,int threads,int batchThreads,GenerationPolicy policy,int kvBudgetMb,Progress progress) {
        if(!AVAILABLE)throw new IllegalStateException("Native engine unavailable.");
        if(!ModelCatalog.thinks(new java.io.File(path).length()))policy=policy.direct();
        byte[][] previous=new byte[history.length][];
        for(int i=0;i<history.length;i++)previous[i]=history[i].getBytes(StandardCharsets.UTF_8);
        return partialText(generate(path.getBytes(StandardCharsets.UTF_8),prompt.getBytes(StandardCharsets.UTF_8),previous,system.getBytes(StandardCharsets.UTF_8),
            fixedBytes(system),threads,batchThreads,policy.tokens,policy.seconds,policy.temperature,policy.thinkBudget,kvBudgetMb,progress));
    }
    /** L2-normalized sentence embedding from a GGUF embedding model (mean/CLS pooling). */
    static float[] embedding(String path,String text,int threads){
        if(!AVAILABLE)throw new IllegalStateException("Native engine unavailable.");
        float[] v=embed(path.getBytes(StandardCharsets.UTF_8),text.getBytes(StandardCharsets.UTF_8),threads);
        if(v==null||v.length==0)throw new IllegalStateException("Embedding failed.");
        return v;
    }
    // A token can end halfway through a UTF-8 character. Do not display a replacement glyph for an incomplete suffix.
    static String partialText(byte[] text){
        CharBuffer out=CharBuffer.allocate(text.length);
        StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE).decode(ByteBuffer.wrap(text),out,false);
        out.flip();return out.toString();
    }
    private NativeChat(){}
}

/** Separates a model's reasoning block ("<think>…</think>") from its answer. Host-testable. */
final class Reasoning {
    static final String OPEN="<think>", CLOSE="</think>";
    final String thinking, answer;
    final boolean open;   // reasoning has started but not finished
    private Reasoning(String thinking,String answer,boolean open){this.thinking=thinking;this.answer=answer;this.open=open;}
    static Reasoning split(String text){
        if(text==null)return new Reasoning("","",false);
        int o=text.indexOf(OPEN),c=text.indexOf(CLOSE);
        if(o>=0&&(c<0||o<c)){
            String before=text.substring(0,o);
            if(c<0)return new Reasoning(text.substring(o+OPEN.length()).trim(),before.trim(),true);
            return new Reasoning(text.substring(o+OPEN.length(),c).trim(),(before+text.substring(c+CLOSE.length())).trim(),false);
        }
        // Closing tag without an opening tag: the template opened the block, so everything before it is reasoning.
        if(c>=0)return new Reasoning(text.substring(0,c).trim(),text.substring(c+CLOSE.length()).trim(),false);
        return new Reasoning("",text,false);
    }
    /** What a live preview shows: the answer so far, without a half-received tag. */
    static String preview(String text){Reasoning r=split(text);return r.open?r.answer:trimPartialTag(r.answer);}
    /** Streaming text may end in the first characters of a tag ("<thi"); do not show them. */
    static String trimPartialTag(String text){
        for(String tag:new String[]{OPEN,CLOSE})for(int n=Math.min(tag.length()-1,text.length());n>0;n--)
            if(text.endsWith(tag.substring(0,n)))return text.substring(0,text.length()-n);
        return text;
    }
    static String answer(String text){return split(text).answer;}
}
