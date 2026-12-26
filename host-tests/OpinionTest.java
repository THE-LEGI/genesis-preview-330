package org.genesis.preview;
import java.util.*;
import java.util.function.*;
import org.json.*;
/** Update 78: a second opinion in the open window: her head decides, the hands carry out, Stop ends it, and a new message of the owner never waits for a guest. */
public class OpinionTest {
  static int count=0;
  static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;System.out.println("PASS "+name);}
  /** Her head: a list of answers, one after the other; keeps what it was asked. */
  static final class Core implements Opinion.Core {
    final Deque<JSONObject> says=new ArrayDeque<>();final List<JSONObject> asked=new ArrayList<>();
    Core(String... all){for(String s:all)says.add(new JSONObject(s));}
    @Override public JSONObject ask(String command,JSONObject data){if(!command.equals("opinion"))throw new AssertionError(command);asked.add(new JSONObject(data.toString()));return says.isEmpty()?new JSONObject():says.poll();}
    String ops(){StringBuilder b=new StringBuilder();for(JSONObject a:asked)b.append(b.length()==0?"":" ").append(a.optString("op"));return b.toString();}
  }
  /** The hands: what each model says, or how it fails ("!memory"). */
  static final class Fake implements Hands {
    final Map<String,String> says=new HashMap<>();final List<String> steps=new ArrayList<>();Runnable during;int looked,stops;boolean owner;
    @Override public JSONObject can(){looked++;return new JSONObject().put("ask",true).put("guests",new JSONArray().put(new JSONObject().put("id","g")));}
    @Override public Answer ask(JSONObject s)throws Failed{String who=s.optString("guest");steps.add(who+":"+s.optString("prompt"));if(during!=null)during.run();String t=says.get(who);if(t.startsWith("!"))throw new Failed(t.substring(1),"");Answer a=new Answer();a.text=t;a.millis=1200;a.tokens=7;return a;}
    @Override public JSONArray web(List<String> q,int n){throw new AssertionError("no web");}
    @Override public JSONArray run(String h,List<String> i){throw new AssertionError("no program");}
    @Override public JSONArray runLang(String l,String c,List<String> i){throw new AssertionError("no program");}
    @Override public JSONArray open(String h){throw new AssertionError("no app");}
    @Override public void ready(boolean forOwner){owner=forOwner;}
    @Override public void stop(){stops++;}
  }
  static final String TEAM="{\"wants\":\"team\"}",MINE="{\"op\":\"ask\",\"id\":1,\"prompt\":\"q\",\"line\":\"anew\"}",GUEST="{\"op\":\"ask\",\"id\":2,\"prompt\":\"q\",\"who\":\"guest\",\"guest\":\"g\",\"line\":\"Asking G\"}",
    DONE="{\"op\":\"done\",\"end\":\"agree\",\"answer\":\"Yes.\",\"origin\":\"Team · G\"}",LATER="{\"op\":\"done\",\"end\":\"later\",\"answer\":\"Later.\",\"origin\":\"Team\"}";
  public static void main(String[] args)throws Exception{
    List<String> lines=new ArrayList<>();BooleanSupplier no=()->false;
    // Ordinary words cost nothing: her head looks at them once, nobody asks which guests are here.
    Core c=new Core("{\"wants\":\"\"}");Fake h=new Fake();
    check(new Opinion(c,h,no,lines::add).words("How late is it?")==null&&c.ops().equals("asked")&&h.looked==0&&h.steps.isEmpty()&&!Opinion.running(),"ordinary words stay with the chat");
    check(new Opinion(c,h,no,lines::add).words("x".repeat(2001))==null&&c.asked.size()==1,"a long text is not even looked at");
    // One step after the other.
    c=new Core(TEAM,MINE,GUEST,DONE);h=new Fake();h.says.put("","1926");h.says.put("g","1926");boolean[] ran={false};h.during=()->ran[0]|=Opinion.running();
    JSONObject r=new Opinion(c,h,no,lines::add).words("Ask the others");
    check(r.optString("answer").equals("Yes.")&&c.ops().equals("asked begin took took")&&h.steps.equals(List.of(":q","g:q"))&&h.owner&&ran[0]&&!Opinion.running(),"first she herself, then the guest, then the end");
    JSONObject took=c.asked.get(2);check(took.optInt("id")==1&&took.optString("text").equals("1926")&&took.optInt("millis")==1200&&took.optInt("tokens")==7&&!took.has("failed")&&c.asked.get(1).optJSONObject("can").optBoolean("ask"),"her head gets what came out, and at the start what the phone can do");
    check(lines.equals(List.of("anew","Asking G","")),"the owner sees what goes on, and nothing stays behind");
    // The guest cannot: her head decides how it goes on. She cannot: then it is over, with a plain sentence.
    c=new Core(TEAM,GUEST,DONE);h=new Fake();h.says.put("g","!memory");r=new Opinion(c,h,no,x->{}).words("Ask the others");
    check(r.optString("answer").equals("Yes.")&&c.asked.get(2).optString("failed").equals("memory"),"a guest without room is told to her head");
    for(String why:new String[]{"memory","no_model","time","stopped","error"}){c=new Core(TEAM,MINE);h=new Fake();h.says.put("","!"+why);r=new Opinion(c,h,no,x->{}).words("Ask the others");check(!r.has("error")&&r.optString("answer").length()>25&&r.optString("origin").equals("Team")&&c.ops().equals("asked begin forget"),"her own model fails ("+why+"): "+r.optString("answer"));}
    // Stop.
    c=new Core(TEAM,MINE,GUEST,DONE);h=new Fake();h.says.put("","!stopped");boolean[] stop={false};h.during=()->stop[0]=true;r=new Opinion(c,h,()->stop[0],x->{}).words("Ask the others");
    check(r.optString("error").equals("Cancelled.")&&c.ops().equals("asked begin forget"),"Stop ends it, and nothing of it is kept");
    c=new Core(TEAM,MINE,GUEST,DONE);h=new Fake();h.says.put("","1926");h.during=Opinion::stop;r=new Opinion(c,h,no,x->{}).words("Ask the others");
    check(r.optString("error").equals("Cancelled.")&&h.stops==1&&c.ops().equals("asked begin forget"),"also between two steps");
    // A new message goes first.
    c=new Core(TEAM,MINE,LATER);h=new Fake();h.says.put("","!stopped");boolean[] gave={false};h.during=()->gave[0]=Opinion.giveWay();r=new Opinion(c,h,no,x->{}).words("Ask the others");
    check(gave[0]&&h.stops==1&&r.optString("answer").equals("Later.")&&c.ops().equals("asked begin later")&&!c.asked.get(2).has("text"),"a new message of the owner: the step ends, the rest comes later");
    c=new Core(TEAM,MINE,LATER);h=new Fake();h.says.put("","1926");h.during=Opinion::giveWay;new Opinion(c,h,no,x->{}).words("Ask the others");
    check(c.asked.get(2).optString("text").equals("1926")&&c.asked.get(2).optInt("id")==1,"an answer that is there already is not thrown away");
    check(!Opinion.giveWay(),"when nothing runs there is nothing to give way");Opinion.stop();
    // Nothing to check, and a fault of her head.
    c=new Core(TEAM,"{\"op\":\"no\"}");check(new Opinion(c,new Fake(),no,x->{}).words("Are you sure?")==null,"nothing to check: the chat answers");
    c=new Core("{\"op\":\"no\"}");r=new Opinion(c,new Fake(),no,x->{}).about("Hello","Hello!");check(!r.optString("answer").isEmpty()&&c.asked.get(0).optString("question").equals("Hello")&&c.asked.get(0).optString("answer").equals("Hello!"),"the button always gets an answer");
    c=new Core(TEAM,"{\"error\":\"This opinion is not there any more.\"}");check(new Opinion(c,new Fake(),no,x->{}).words("Are you sure?").has("error")&&!Opinion.running(),"a fault of her head is passed on");
    System.out.println(count+" opinion checks passed");
  }
}
