package org.genesis.preview;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 78: her hands. Her head (Python) says what the next small step is; the hands do exactly that and give back what came
 * out. They know nothing about studies, projects or tests. Every call blocks until its step is over, and ends soon after stop().
 */
interface Hands {
    /** A step that gave nothing. why is one of: stopped, memory, no_model, time, network, pack, error. The message is short and never holds content; for pack it is the language. */
    final class Failed extends Exception {
        final String why;
        Failed(String why, String detail) { super(detail == null ? "" : detail); this.why = why; }
    }

    /** What the model wrote. finish: how it ended (eos, length, timeout …). sure: see NativeChat.sureness, or null. */
    final class Answer { String text = "", finish = ""; long millis; int tokens; float[] sure; }

    /** The name of the chat model that is or would be used, the same as in the chat; empty without one. What she learns about herself is kept per model. */
    default String model() { return ""; }
    /** Which kinds of steps are possible right now: {"ask":…,"web":…,"run":…,"langs":[…],"guests":[…],"leader":{…}}. langs: the languages besides JavaScript that are on the phone or that she may load by herself now. guests, leader: the models of her team, see Guests.facts. */
    JSONObject can();
    /** One answer of the local model. step: prompt, system, history (question, answer, …, the oldest first), grammar, tokens, seconds, temperature, seed, think. With "who":"guest" and "guest":id a guest of her team answers; Failed("no_model"): it is not here, or its file is damaged. */
    Answer ask(JSONObject step) throws Failed;
    /** Searches and reads public pages as text: [{title, url, text, query}, …]. perQuery 0: the queries are calls to the library of open models, see Hub.read. */
    JSONArray web(List<String> queries, int perQuery) throws Failed;
    /** Sends each input once through a program of hers in a sealed page: [[input, "ok" or "error", output], …]. */
    JSONArray run(String html, List<String> inputs) throws Failed;
    /** The same for a program in another language. Failed("pack"): that language is not on the phone, and loading it is up to the owner. */
    JSONArray runLang(String lang, String code, List<String> inputs) throws Failed;
    /** Opens an app of hers once in a sealed page and returns the faults it showed. */
    JSONArray open(String html) throws Failed;
    /** Called right before each step: an earlier stop() no longer counts. owner: the owner waits for this one, so it may be as fast as in the chat. */
    void ready(boolean owner);
    /** Ends the running step soon; it then throws Failed("stopped"). Called from other threads and must not block. */
    void stop();
    /** Where a line goes that says what takes so long, such as loading a language; an empty one when that is over. */
    default void telling(java.util.function.Consumer<String> to) {}
    /** Where the number of words written so far goes, while the model writes for someone who watches. Called often and from the thread of the step. */
    default void counting(java.util.function.IntConsumer to) {}
    /** True when these hands belong to the open window of Gen, false in the background. */
    default boolean windowOpen() { return false; }
}
