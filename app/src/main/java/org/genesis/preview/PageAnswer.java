package org.genesis.preview;

import org.json.JSONObject;

/** Update 78: answers that rest on pages. She writes, the check reads; when she gave a thing the figure of another thing she looks at the pages once more.
    Also the way from a question of the chat to a book on the memory card. Nothing of Android is needed here, so a test runs every path. */
final class PageAnswer{
    private PageAnswer(){}
    /** What the chat gives. */
    interface Host{
        /** The Python core. */
        JSONObject call(String command,JSONObject data)throws Exception;
        /** Her answer to this prompt: {"answer"} with what the chat shows about the model, or {"error"}. form: a form the engine holds her to, or "". */
        JSONObject write(String prompt,String form)throws Exception;
        /** A few words, quickly, that the owner does not see. */
        String words(String prompt)throws Exception;
        /** The owner pressed Stop. */
        boolean stopped();
    }

    /** What the check says about her answer to a prompt with pages. When she mixed something up she gets the same pages once more, with the mistake in plain words; the
        second answer counts, whatever it is. local: her first answer; it takes over what the chat shows about the second one. */
    static JSONObject checked(Host h,String text,String topic,String prompt,String form,JSONObject local)throws Exception{
        final JSONObject ask=new JSONObject().put("text",text).put("topic",topic);
        JSONObject seen=h.call("research_synthesis",new JSONObject(ask.toString()).put("answer",local.optString("answer")));
        final String again=seen.optString("again");
        if(again.isEmpty())return seen;
        String answer=local.optString("answer");
        if(!h.stopped()&&!local.optBoolean("stopped")){
            JSONObject second;
            try{second=h.write(prompt+"\n\n"+again,form);}
            catch(IllegalStateException failed){if(h.stopped())throw failed;second=new JSONObject().put("error",String.valueOf(failed.getMessage()));}
            if(!second.has("error")&&!second.optString("answer").trim().isEmpty()){
                answer=second.optString("answer");
                for(java.util.Iterator<String> keys=second.keys();keys.hasNext();){String key=keys.next();local.put(key,second.get(key));}
            }
        }
        return h.call("research_synthesis",new JSONObject(ask.toString()).put("answer",answer).put("second",true));
    }

    /** A question of the chat answered from a book, or null: no question for a book, no page fits, or the book does not say it. Then she answers as she did without books. */
    static JSONObject book(Host h,String text)throws Exception{
        JSONObject plan=h.call("book_answer",new JSONObject().put("text",text));
        if(plan.has("titles_prompt")&&!h.stopped()){
            // No title fits well. She may name articles; the pages prove or refuse it.
            String names;
            try{names=h.words(plan.getString("titles_prompt"));}
            catch(IllegalStateException failed){if(h.stopped())throw failed;names="";}
            plan=h.call("book_answer",new JSONObject().put("text",text).put("titles",names==null?"":names));
        }
        if(plan.has("error")||h.stopped())return null;
        // A dictionary says it itself: exact, at once, without the model.
        if(!plan.has("synthesis_prompt"))return plan.has("answer")?new JSONObject().put("answer",plan.getString("answer")).put("origin",plan.optString("origin")):null;
        final String prompt=plan.getString("synthesis_prompt"),form=plan.optString("grammar"),origin=plan.optString("origin");
        final JSONObject passages=new JSONObject().put("answer",plan.optString("answer")).put("origin",origin);
        JSONObject local;
        try{local=h.write(prompt,form);}
        catch(IllegalStateException failed){if(h.stopped())throw failed;local=new JSONObject().put("error",String.valueOf(failed.getMessage()));}
        // Without a model, or when it cannot run right now, the book still speaks: its best passages are the answer.
        if(local.has("error"))return h.stopped()?local:passages.put("problem",local.optString("error"));
        if(local.optBoolean("needs_model")||local.optString("answer").trim().isEmpty())return passages;
        final JSONObject seen=checked(h,text,plan.optString("topic"),prompt,form,local);
        if(seen.optBoolean("nothing"))return null;
        if(seen.has("error")||seen.optString("answer").trim().isEmpty())return passages;       // nothing of what she wrote stands in the book
        // A new object without the marks of the model: the chat keeps it as an answer from the book, not as one from her memory.
        final JSONObject told=new JSONObject().put("answer",seen.getString("answer")).put("origin",origin+" · written by the local model, checked against the book");
        if(local.optBoolean("stopped"))told.put("stopped",true);
        if(seen.has("problem"))told.put("problem",seen.getString("problem"));
        return told;
    }
}
