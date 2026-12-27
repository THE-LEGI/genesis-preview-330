package org.genesis.preview;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.json.*;
/** Update 78: the reader of the model library, against a made-up library on this computer. */
public class HubTest {
  static int count=0;
  static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;System.out.println("PASS "+name);}
  static final String SHA="0123456789abcdef0123456789abcdef01234567",FILE="/ibm-granite/granite-9.1-3b-GGUF/resolve/"+SHA+"/granite-9.1-3b-Q4_K_M.gguf",OID="ab".repeat(32);
  public static void main(String[] args)throws Exception{
    String list="/api/models?author=ibm-granite&filter=gguf&sort=createdAt&direction=-1&limit=40&expand%5B%5D=createdAt&expand%5B%5D=sha&expand%5B%5D=gguf&expand%5B%5D=cardData&expand%5B%5D=gated&expand%5B%5D=pipeline_tag";
    for(String good:new String[]{"/api/organizations/ibm-granite/overview",list,"/api/models/ibm-granite/granite-9.1-3b-GGUF/tree/"+SHA+"?recursive=true","/api/models/ibm-granite/granite-9.1-3b-GGUF/scan","head "+FILE,"first "+FILE,"first /a/b/resolve/"+SHA+"/dir/x.gguf"})check(Hub.allowed(good),"allowed: "+good.substring(0,Math.min(60,good.length())));
    for(String bad:new String[]{"","/","/api/whoami-v2","/api/models","/api/models?search=my+name","/api/models?author=a&filter=gguf&sort=createdAt&direction=-1&limit=400&expand%5B%5D=sha","/api/models/a/b","/api/models/a/b/tree/main?recursive=true","/api/models/../b/scan","/api/organizations/a/overview?x=1","/api/organizations/a/../../login/overview",
      "head /a/b/resolve/main/x.gguf","head /a/b/resolve/"+SHA+"/x.bin","head /a/b/resolve/"+SHA+"/../x.gguf","first //evil.example/b/resolve/"+SHA+"/x.gguf","first https://evil.example/a/b/resolve/"+SHA+"/x.gguf","get "+FILE,FILE,"/api/organizations/"+"a".repeat(700)+"/overview","/api/organizations/a b/overview","/api/organizations/a\n/overview"})
      check(!Hub.allowed(bad),"refused: "+bad.replace('\n','|').substring(0,Math.min(60,bad.length())));
    check(!Hub.allowed(null),"nothing is refused, too");
    check(Hub.pause("47",null)==47&&Hub.pause(null,"\"api\";r=0;t=180")==180&&Hub.pause(null,null)==300&&Hub.pause("Wed, 21 Oct 2026 07:28:00 GMT","\"api\";r=0;t=12")==12,"the library says how long the pause is");

    List<String> seen=Collections.synchronizedList(new ArrayList<>());AtomicInteger code=new AtomicInteger(200);byte[] weights=new byte[300000];new Random(78).nextBytes(weights);AtomicBoolean ranges=new AtomicBoolean(true);
    HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
    server.createContext("/",ex->{
      String path=ex.getRequestURI().toString();seen.add(ex.getRequestMethod()+" "+path+" "+ex.getRequestHeaders().getFirst("Range")+" "+ex.getRequestHeaders().getFirst("Cookie"));
      ex.getResponseHeaders().add("Set-Cookie","id=1");
      if(code.get()!=200){ex.getResponseHeaders().set("Retry-After","47");byte[] b="{\"error\":\"slow down\"}".getBytes();ex.sendResponseHeaders(code.get(),b.length);ex.getResponseBody().write(b);ex.close();return;}
      if(path.contains("/resolve/")&&!path.startsWith("/there")){ex.getResponseHeaders().set("X-Linked-Size","1810000000");ex.getResponseHeaders().set("X-Linked-ETag","\""+OID+"\"");ex.getResponseHeaders().set("X-Repo-Commit",SHA);ex.getResponseHeaders().set("Location","/there"+path);ex.sendResponseHeaders(302,-1);ex.close();return;}
      if(path.startsWith("/there")){String r=ex.getRequestHeaders().getFirst("Range");boolean part=ranges.get()&&r!=null;int n=part?Integer.parseInt(r.substring(r.indexOf('-')+1))+1:weights.length;ex.sendResponseHeaders(part?206:200,n);try(OutputStream o=ex.getResponseBody()){o.write(weights,0,n);}catch(IOException ignored){}return;}
      byte[] b=path.contains("/scan")?new byte[Hub.LONGEST+5000]:path.contains("tree")?"[{\"path\":\"über.gguf\"}]".getBytes("UTF-8"):"{\"_id\":\"6624\"}".getBytes();ex.sendResponseHeaders(200,b.length);try(OutputStream o=ex.getResponseBody()){o.write(b);}catch(IOException ignored){}
    });
    server.start();
    try{
      String home="http://127.0.0.1:"+server.getAddress().getPort();
      Hub.Opener opener=(uri,method,range,follow)->{
        check(uri.toString().startsWith("https://huggingface.co/"),"the one fixed place: "+uri.getPath());URI u=URI.create(uri.toString().replace(Hub.HOST,home));
        for(;;){HttpURLConnection h=(HttpURLConnection)u.toURL().openConnection(Proxy.NO_PROXY);h.setRequestMethod(method);h.setInstanceFollowRedirects(false);h.setReadTimeout(5000);if(!range.isEmpty())h.setRequestProperty("Range",range);if(!follow||h.getResponseCode()!=302)return h;u=u.resolve(h.getHeaderField("Location"));h.disconnect();}
      };
      JSONArray a=Hub.read(opener,List.of("/api/organizations/ibm-granite/overview","/api/models/ibm-granite/granite-9.1-3b-GGUF/tree/"+SHA+"?recursive=true"),()->false);
      check(a.length()==2&&a.getJSONObject(0).getInt("status")==200&&new JSONObject(a.getJSONObject(0).getString("text")).getString("_id").equals("6624")&&a.getJSONObject(1).getString("text").contains("über")&&a.getJSONObject(1).getString("query").contains("/tree/"),"every call has its answer");
      a=Hub.read(opener,List.of("head "+FILE,"first "+FILE),()->false);JSONObject head=a.getJSONObject(0),first=a.getJSONObject(1);
      check(head.getInt("status")==302&&head.getLong("size")==1810000000L&&head.getString("sha").equals(OID)&&head.getString("commit").equals(SHA)&&head.getString("text").isEmpty(),"size, SHA-256 and version of a file, without opening it");
      check(seen.get(2).startsWith("HEAD ")&&seen.stream().noneMatch(s->s.startsWith("HEAD /there")),"the other address is not opened for that");
      check(first.getInt("status")==206&&first.getString("text").equals(ModelStore.hex(Arrays.copyOf(weights,Hub.FIRST))),"the first 64 KB");
      ranges.set(false);check(Hub.read(opener,List.of("first "+FILE),()->false).getJSONObject(0).getString("text").length()==2*Hub.FIRST,"a server that knows no ranges: she reads no further than 64 KB");
      check(Hub.read(opener,List.of("/api/models/ibm-granite/granite-9.1-3b-GGUF/scan"),()->false).getJSONObject(0).getInt("status")==-2,"an answer without end is not read");
      int before=seen.size();a=Hub.read(opener,List.of("/login","/api/whoami-v2","head "+FILE),()->false);check(a.getJSONObject(0).getInt("status")==-1&&a.getJSONObject(1).getInt("status")==-1&&a.getJSONObject(2).getInt("status")==302&&seen.size()==before+1,"what is not allowed is never opened");
      before=seen.size();a=Hub.read(opener,List.of("head "+FILE,"head "+FILE),()->true);check(a.length()==2&&a.getJSONObject(1).getInt("status")==0&&seen.size()==before,"Stop ends it at once");
      code.set(429);before=seen.size();a=Hub.read(opener,List.of("head "+FILE,"/api/organizations/a/overview","/api/organizations/b/overview"),()->false);
      check(a.getJSONObject(0).getInt("status")==429&&a.getJSONObject(0).getInt("wait")==47&&a.getJSONObject(1).getInt("status")==0&&seen.size()==before+1,"the library wants a pause: no further call");
      code.set(404);check(Hub.read(opener,List.of("/api/organizations/a/overview"),()->false).getJSONObject(0).getInt("status")==404,"an account that is not there");
      check(seen.stream().allMatch(s->s.endsWith(" null")),"no cookie goes back");
      check(Hub.read((u,m,r,f)->{throw new IOException("offline");},List.of("/api/organizations/a/overview"),()->false).getJSONObject(0).getInt("status")==0,"no network is an answer without a number");
    }finally{server.stop(0);}
    try{Hub.web(URI.create("https://evil.example/x"),"GET","",false);check(false,"another place");}catch(IOException e){check(e.getMessage().contains("Unexpected"),"the real way opens no other place");}
    JSONObject f=new JSONObject().put("id","granite-9.1-3b-abababab").put("label","Granite 9.1 3B").put("repo","ibm-granite/granite-9.1-3b-GGUF").put("rev",SHA).put("file","granite-9.1-3b-Q4_K_M.gguf").put("sha",OID).put("license","Apache-2.0").put("family","granite").put("size",1810000000L);
    GuestStore.Guest g=Hub.guest(f);check(g!=null&&g.name().equals("Granite 9.1 3B")&&ModelDownload.allowedStart(URI.create("https://huggingface.co/"+g.repo+"/resolve/"+g.revision+"/"+g.file)),"a find can be loaded like a guest of the list");
    Object[][] bad={{"id","../x"},{"id",""},{"label",""},{"repo","evil"},{"repo","a/b/c"},{"rev","main"},{"file","../../x.gguf"},{"file","x.gguf?download=1"},{"file","x.bin"},{"sha","ab"},{"license","other"},{"size",2700000001L},{"size",1000L},{"size",-5L}};
    for(Object[] b:bad)check(Hub.guest(new JSONObject(f.toString()).put((String)b[0],b[1]))==null,"no guest with "+b[0]+" = "+b[1]);
    System.out.println("Hub: "+count+" checks passed");
  }
}
