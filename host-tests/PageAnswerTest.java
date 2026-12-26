package org.genesis.preview;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.json.JSONObject;

/** Update 78: an answer from pages, its check and the second look; a question answered from a book. The core and the model are played by scripts. */
public final class PageAnswerTest {
    private static int passed;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); passed++; }

    /** Answers in the order of the script, and writes down what it was asked. */
    private static final class Play implements PageAnswer.Host {
        final Deque<JSONObject> core = new ArrayDeque<>(), model = new ArrayDeque<>();
        final List<String> asked = new ArrayList<>(), prompts = new ArrayList<>();
        final List<JSONObject> data = new ArrayList<>();
        String names = "Mars"; boolean stop, broken; int stopAfterPrompts = 99;
        Play core(String json) { core.add(new JSONObject(json)); return this; }
        Play model(String json) { model.add(new JSONObject(json)); return this; }
        public JSONObject call(String command, JSONObject d) { asked.add(command); data.add(d); return core.remove(); }
        public JSONObject write(String prompt, String form) {
            prompts.add(prompt + "|" + form);
            if (prompts.size() >= stopAfterPrompts) stop = true;
            if (broken) throw new IllegalStateException("Too hot.");
            return model.remove();
        }
        public String words(String prompt) { prompts.add(prompt); if (broken) throw new IllegalStateException("Too hot."); return names; }
        public boolean stopped() { return stop; }
    }

    private static final String PLAN = "{'wanted':true,'synthesis_prompt':'P','grammar':'','topic':'book: X','origin':'O','answer':'Passages'}";

    public static void main(String[] args) throws Exception {
        second(); book(); troubles();
        System.out.println("PageAnswerTest: " + passed + " checks passed");
    }

    private static void second() throws Exception {
        Play p = new Play().core("{'answer':'fine','cited':[1]}");
        JSONObject local = new JSONObject("{'answer':'A','runtime':1}");
        JSONObject r = PageAnswer.checked(p, "q", "t", "P", "", local);
        check("fine".equals(r.optString("answer")) && p.prompts.isEmpty() && !p.data.get(0).has("second"), "a good answer needs no second look");

        p = new Play().core("{'again':'You mixed up two towers.'}").core("{'answer':'right'}").model("{'answer':'B','runtime':2}");
        local = new JSONObject("{'answer':'A','runtime':1,'model_name':'Q'}");
        r = PageAnswer.checked(p, "q", "t", "P", "G", local);
        check("right".equals(r.optString("answer")) && p.prompts.get(0).equals("P\n\nYou mixed up two towers.|G"), "she sees the same pages again and her mistake");
        check(p.data.get(1).optBoolean("second") && "B".equals(p.data.get(1).optString("answer")), "the second answer is checked as the second");
        check(local.optInt("runtime") == 2 && "Q".equals(local.optString("model_name")), "what the chat shows about the model belongs to the second answer");

        p = new Play().core("{'again':'x'}").core("{'answer':'what is left'}").model("{'error':'Not enough available RAM'}");
        r = PageAnswer.checked(p, "q", "t", "P", "", new JSONObject("{'answer':'A'}"));
        check("what is left".equals(r.optString("answer")) && "A".equals(p.data.get(1).optString("answer")) && p.data.get(1).optBoolean("second"), "without a second answer the first one is cleaned");

        p = new Play().core("{'again':'x'}").core("{'answer':'what is left'}"); p.broken = true;
        r = PageAnswer.checked(p, "q", "t", "P", "", new JSONObject("{'answer':'A'}"));
        check("what is left".equals(r.optString("answer")), "the engine gives up: the first answer is cleaned");

        p = new Play().core("{'again':'x'}").core("{'answer':'what is left'}");
        r = PageAnswer.checked(p, "q", "t", "P", "", new JSONObject("{'answer':'A','stopped':true}"));
        check("what is left".equals(r.optString("answer")) && p.prompts.isEmpty(), "after Stop she writes nothing more");
    }

    private static void book() throws Exception {
        Play p = new Play().core("{'wanted':false}");
        check(PageAnswer.book(p, "How are you?") == null && p.prompts.isEmpty(), "small talk is no question for a book");
        p = new Play().core("{'wanted':true}");
        check(PageAnswer.book(p, "q") == null && p.asked.size() == 1, "no page fits");
        p = new Play().core("{'error':'Unlock.'}");
        check(PageAnswer.book(p, "q") == null, "an error of the core: she answers as before, and that way tells the error");

        p = new Play().core(PLAN).core("{'answer':'330 m [1]\\n\\nSources: …','cited':[1]}").model("{'answer':'330 m [1]','native_model':true,'model_name':'Q'}");
        JSONObject r = PageAnswer.book(p, "How tall?");
        check(r.optString("answer").startsWith("330 m [1]") && !r.has("native_model") && r.optString("origin").equals("O · written by the local model, checked against the book"), "an answer from a book with its source, kept as that and not as one from her memory");
        check(p.asked.toString().equals("[book_answer, research_synthesis]") && "book: X".equals(p.data.get(1).optString("topic")) && "How tall?".equals(p.data.get(1).optString("text")), "the check gets the same question");

        p = new Play().core("{'wanted':true,'titles_prompt':'T'}").core(PLAN).core("{'answer':'Mars [1]'}").model("{'answer':'Mars [1]'}");
        r = PageAnswer.book(p, "The red planet?");
        check(r != null && "Mars".equals(p.data.get(1).optString("titles")) && p.prompts.get(0).equals("T"), "she proposes titles, the book proves them");
        p = new Play().core("{'wanted':true,'titles_prompt':'T'}").core("{'wanted':true}");
        check(PageAnswer.book(p, "q") == null && p.asked.size() == 2, "her titles lead nowhere: asked once, not more");

        p = new Play().core("{'wanted':true,'answer':'apple','origin':'dictionary'}");
        r = PageAnswer.book(p, "q");
        check("apple".equals(r.optString("answer")) && "dictionary".equals(r.optString("origin")) && p.prompts.isEmpty(), "a dictionary answers at once, without the model");
        p = new Play().core(PLAN).core("{'nothing':true}").model("{'answer':'The pages do not say it.'}");
        check(PageAnswer.book(p, "q") == null, "the book does not say it: she answers as before");
        p = new Play().core(PLAN).core("{'again':'x'}").core("{'nothing':true}").model("{'answer':'512 m [1]'}").model("{'answer':'The pages do not say it.'}");
        check(PageAnswer.book(p, "q") == null && p.prompts.size() == 2, "also after the second look");
    }

    private static void troubles() throws Exception {
        Play p = new Play().core(PLAN).model("{'error':'Not enough available RAM for this model.'}");
        JSONObject r = PageAnswer.book(p, "q");
        check("Passages".equals(r.optString("answer")) && r.optString("problem").startsWith("Not enough") && "O".equals(r.optString("origin")), "the model cannot run: the passages of the book are the answer");
        p = new Play().core(PLAN); p.broken = true;
        check("Passages".equals(PageAnswer.book(p, "q").optString("answer")), "too hot: the same");
        p = new Play().core(PLAN).model("{'needs_model':true,'answer':'Install a model.'}");
        r = PageAnswer.book(p, "q");
        check("Passages".equals(r.optString("answer")) && !r.has("problem") && !r.optBoolean("needs_model"), "no model at all: the same, without a complaint");
        p = new Play().core(PLAN).core("{'error':'Empty summary.'}").model("{'answer':'512 m [1]'}");
        check("Passages".equals(PageAnswer.book(p, "q").optString("answer")), "nothing she wrote stands in the book: the passages speak for themselves");
        p = new Play().core("{'wanted':true,'titles_prompt':'T'}").core(PLAN).core("{'answer':'x [1]'}").model("{'answer':'x [1]'}"); p.names = null;
        check(PageAnswer.book(p, "q") != null && "".equals(p.data.get(1).optString("titles")), "no words from her: the book is asked without them");
        p = new Play().core("{'wanted':true,'titles_prompt':'T'}"); p.stop = true;
        check(PageAnswer.book(p, "q") == null && p.prompts.isEmpty(), "after Stop nothing starts");
        p = new Play().core(PLAN).model("{'error':'Cancelled.'}"); p.stopAfterPrompts = 1;
        check("Cancelled.".equals(PageAnswer.book(p, "q").optString("error")), "stopped while she writes: no passages are pushed in");
    }
}
