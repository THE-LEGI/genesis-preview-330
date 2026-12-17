package org.genesis.preview;
import java.net.URI;
public class ReleasePolicyTest {
 static int n=0;static void check(boolean b){if(!b)throw new AssertionError("check "+(n+1));n++;}
 interface Attempt{void run()throws Exception;}
 static void rejects(Attempt a){boolean rejected=false;try{a.run();}catch(Exception e){rejected=true;}check(rejected);}
 public static void main(String[] args)throws Exception{
  check(ReleasePolicy.code("v3.70.0")==37000);check(ReleasePolicy.code("v3.80.1")==38001);check(ReleasePolicy.code("v4.0.0")==40000);
  for(String s:new String[]{"v03.70.0","v3.070.0","v3.70.00","v3.100.0","v3.70.0-rc","3.70.0","v0.0.0","v3.70.-1","v9999.0.0",""})rejects(()->ReleasePolicy.code(s));
  check(ReleasePolicy.apkName("v3.70.0").equals("GENESIS_3.70.0_debug.apk"));rejects(()->ReleasePolicy.apkName("bad"));
  check(ReleasePolicy.credentialHost(URI.create(ReleasePolicy.API+"/latest")));check(ReleasePolicy.credentialHost(URI.create(ReleasePolicy.API+"/assets/10")));
  for(String s:new String[]{"http://api.github.com/repos/THE-LEGI/genesis-preview-330/releases/latest","https://api.github.com.evil.com/repos/THE-LEGI/genesis-preview-330/releases/latest","https://api.github.com/repos/other/repo/releases/latest","https://api.github.com:444/repos/THE-LEGI/genesis-preview-330/releases/latest","https://user@api.github.com/repos/THE-LEGI/genesis-preview-330/releases/latest","https://api.github.com/repos/THE-LEGI/genesis-preview-330/releases/latest?x=1","https://api.github.com/repos/THE-LEGI/genesis-preview-330/releases/assets/0","https://api.github.com/repos/THE-LEGI/genesis-preview-330/releases/latest#frag"})check(!ReleasePolicy.credentialHost(URI.create(s)));
  check(ReleasePolicy.redirectAllowed(URI.create("https://release-assets.githubusercontent.com/x?signature=123")));check(ReleasePolicy.redirectAllowed(URI.create("https://objects.githubusercontent.com/x")));
  for(String s:new String[]{"https://evil.com/x","http://release-assets.githubusercontent.com/x","https://release-assets.githubusercontent.com.evil.com/x","https://api.github.com/x","https://user@objects.githubusercontent.com/x","https://objects.githubusercontent.com:444/x"})check(!ReleasePolicy.redirectAllowed(URI.create(s)));
  String d="a".repeat(64);check(ReleasePolicy.digest("sha256:"+d).equals(d));check(ReleasePolicy.digest("sha256:"+d.toUpperCase()).equals(d));rejects(()->ReleasePolicy.digest("sha256:abc"));rejects(()->ReleasePolicy.digest(null));rejects(()->ReleasePolicy.digest("sha512:"+d));
  ReleasePolicy.validateSize(ReleasePolicy.LIMIT);check(true);rejects(()->ReleasePolicy.validateSize(0));rejects(()->ReleasePolicy.validateSize(-1));rejects(()->ReleasePolicy.validateSize(ReleasePolicy.LIMIT+1));
  check(ReleasePolicy.validateToken("github_pat_"+"a".repeat(30)).startsWith("github_pat_"));rejects(()->ReleasePolicy.validateToken("ghp_"+"a".repeat(40)));rejects(()->ReleasePolicy.validateToken("github_pat_\n"+"a".repeat(30)));rejects(()->ReleasePolicy.validateToken(null));
  String commit="a".repeat(40);check(ReleasePolicy.actionsHost(URI.create(ReleasePolicy.buildRuns(commit))));check(ReleasePolicy.actionsHost(URI.create(ReleasePolicy.buildJobs(123))));
  rejects(()->ReleasePolicy.buildRuns("../secrets"));rejects(()->ReleasePolicy.buildJobs(0));
  for(String u:new String[]{ReleasePolicy.ACTIONS+"runs/1/logs",ReleasePolicy.ACTIONS+"runs/1/jobs?per_page=20&token=x",ReleasePolicy.buildRuns(commit)+"#x",ReleasePolicy.buildRuns(commit).replace("api.github.com","evil.example"),ReleasePolicy.buildRuns(commit).replace("THE-LEGI","other")})check(!ReleasePolicy.actionsHost(URI.create(u)));
  check(ReleasePolicy.buildState("in_progress","").contains("running"));check(ReleasePolicy.buildState("queued","").contains("waiting"));check(ReleasePolicy.buildState("completed","success").contains("passed"));check(ReleasePolicy.buildFailed("completed","failure"));check(ReleasePolicy.buildFailed("completed","cancelled"));check(!ReleasePolicy.buildFailed("completed","success"));check(!ReleasePolicy.buildFailed("in_progress",""));
  System.out.println(n+" release policy checks passed");
 }
}
