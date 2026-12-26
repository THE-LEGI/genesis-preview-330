package org.genesis.preview;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;

/** Fixed GitHub Actions worker client. No repository write, release submission, or billing endpoint. */
final class FreeWorker {
    private static final String ROOT=BuildSubmit.ROOT, WORKFLOW="/actions/workflows/genesis-free-development.yml", KEY="genesis_actions_worker_v1";
    private static final int ZIP_LIMIT=10*1024*1024, MAX_CALLS=6;
    private static final Set<String> STAGES=new HashSet<>(Arrays.asList("baseline","planning","development","testing","repair","packaging","preflight"));
    private static String sealTask(String task)throws Exception{Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.ENCRYPT_MODE,secret(false));return Base64.encodeToString(x.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(x.doFinal(task.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);}
    private static String lastTask(Context c)throws Exception{try{String[] a=prefs(c).getString("sealed_task","").split(":",-1);Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.DECRYPT_MODE,secret(false),new GCMParameterSpec(128,Base64.decode(a[0],Base64.NO_WRAP)));return BuildPackage.text(x.doFinal(Base64.decode(a[1],Base64.NO_WRAP)));}catch(Exception e){throw new IOException("No recoverable task. Submit Develop: followed by the objective.");}}
    static String pinnedHead(Context c){return prefs(c).getString("head","");}
    static void verifyPinned(Context c,String expected,BooleanSupplier stop)throws Exception{if(!enabled(c))throw new IOException("Development connection is disabled.");if(!BuildPackage.oid(expected)||!expected.equals(request("/git/ref/heads/main",token(c),null,stop).getJSONObject("object").getString("sha")))throw new IOException("Repository advanced after candidate testing. Discard stale candidate and submit a new task.");}
    static synchronized String retry(Context c,String base,BooleanSupplier stop)throws Exception{if(!enabled(c))throw new IOException("Connect the worker first.");JSONObject prior=run(c,token(c),stop);if(prior==null||!"completed".equals(prior.optString("status"))||"success".equals(prior.optString("conclusion")))throw new IOException("Retry requires a completed unsuccessful job. Check Development status.");if(!base.equals(prefs(c).getString("base","")))throw new IOException("Installed version changed. Submit the task again against the new version.");return start(c,lastTask(c),base,stop);}
    static synchronized String discard(Context c,BooleanSupplier stop)throws Exception{if(!enabled(c))throw new IOException("Connect the worker first.");JSONObject prior=run(c,token(c),stop);if(prior==null||!"completed".equals(prior.optString("status"))||!"success".equals(prior.optString("conclusion")))throw new IOException("Only a completed successful candidate can be discarded. Active tasks must be cancelled first.");running(stop);prefs(c).edit().putBoolean("discarded",true).apply();return "Candidate marked discarded locally. No repository changes or installation performed.";}
    static String history(Context c){try{JSONArray a=new JSONArray(prefs(c).getString("history","[]"));if(a.length()==0)return "No completed development records saved on this device yet.";StringBuilder b=new StringBuilder("Development history · local evidence only");for(int i=a.length()-1;i>=0;i--){JSONObject row=a.getJSONObject(i);b.append("\n#").append(row.optLong("run")).append(" · ").append(row.optString("state")).append(" · ").append(row.optString("stage")).append(" · model calls ").append(row.optInt("calls",-1)).append(" · isolated checks ").append(row.optInt("checks",-1));}return b.toString();}catch(Exception e){return "Development history unavailable.";}}
    private static void remember(Context c,long id,int attempt,String state,JSONObject evidence){try{SharedPreferences p=prefs(c);JSONArray old=new JSONArray(p.getString("history","[]")),a=new JSONArray();for(int i=Math.max(0,old.length()-11);i<old.length();i++){JSONObject row=old.optJSONObject(i);if(row!=null&&(row.optLong("run")!=id||row.optInt("attempt")!=attempt))a.put(row);}a.put(new JSONObject().put("run",id).put("attempt",attempt).put("state",state).put("stage",evidence.optString("stage","unknown")).put("calls",evidence.optInt("model_calls",-1)).put("checks",evidence.optInt("isolated_checks",-1)));p.edit().putString("history",a.toString()).apply();}catch(JSONException ignored){}}
    private static String safeReport(String text){if(text==null||text.length()>2000||text.matches("(?is).*(gsk_[A-Za-z0-9_-]{10,}|ghp_[A-Za-z0-9]{10,}|github_pat_[A-Za-z0-9_]{10,}).*"))return "Detailed report withheld; inspect the trusted GitHub run.";return text.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]","");}
    private static JSONObject metrics(JSONObject raw)throws JSONException{String stage=raw.optString("stage","preflight");if(!STAGES.contains(stage))stage="unknown";int calls=raw.optInt("model_calls",-1),checks=raw.optInt("isolated_checks",-1),generated=raw.optInt("generated_checks",0),repairs=raw.optInt("repair_attempts",0);if(calls<0||calls>MAX_CALLS||checks< -1||checks>3||generated<0||generated>15||repairs<0||repairs>1)throw new JSONException("Invalid development evidence");return new JSONObject().put("stage",stage).put("model_calls",calls).put("isolated_checks",checks).put("generated_checks",generated).put("repair_attempts",repairs).put("report",safeReport(raw.optString("report","")));}
    private static String metricText(JSONObject evidence){int calls=evidence.optInt("model_calls",-1),checks=evidence.optInt("isolated_checks",-1);return "\nStage: "+evidence.optString("stage","unknown")+(calls>=0?" · Groq calls "+calls+" of "+MAX_CALLS:"")+(checks>=0?" · Isolated checks "+checks:"")+"\n"+evidence.optString("report","");}

    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("free_actions_worker",Context.MODE_PRIVATE);}
    static boolean configured(Context c){return prefs(c).contains("sealed");}
    static boolean enabled(Context c){return configured(c)&&prefs(c).getBoolean("enabled",false);}
    static void disable(Context c){prefs(c).edit().putBoolean("enabled",false).commit();}
    static void remove(Context c)throws Exception{if(!prefs(c).edit().clear().commit())throw new IOException("Cannot clear worker settings.");KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(KEY);}
    private static SecretKey secret(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(ks.containsAlias(KEY))return (SecretKey)ks.getKey(KEY,null);
        if(!create)throw new IOException("Worker credential missing. Reconnect.");
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");kg.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());return kg.generateKey();
    }
    static String monitorToken(Context c)throws Exception{return token(c);}
    static synchronized void monitorTracked(Context c,long installed,BooleanSupplier stop)throws Exception{
        if(!enabled(c)||!prefs(c).contains("id")||prefs(c).getBoolean("discarded",false)||ReleasePolicy.code("v"+prefs(c).getString("base",""))!=installed)return;
        JSONObject r=run(c,token(c),stop);if(r==null||!"completed".equals(r.optString("status"))||stop.getAsBoolean())return;
        String key="dev-"+r.optLong("id")+"-"+r.optInt("run_attempt",1);boolean ok="success".equals(r.optString("conclusion"));
        AutomaticUpdateJob.notify(c,key,ok?Lang.t("GENESIS development candidate ready","GENESIS-Entwicklung: Vorschlag fertig"):Lang.t("GENESIS development failed","GENESIS-Entwicklung fehlgeschlagen"),ok?Lang.t("Open GENESIS and send Development status to review the candidate. No source was submitted automatically.","Öffne GENESIS und schreib „Development status“, um den Vorschlag anzusehen. Es wurde nichts von allein übergeben."):Lang.t("GitHub reported an unsuccessful development run. Use Development status for the report. No automatic retry.","GitHub meldet einen Lauf ohne Erfolg. Den Bericht bekommst du mit „Development status“. Ich wiederhole nichts von allein."),!ok,false);
    }
    static synchronized boolean blocksFolderSubmission(Context c,BooleanSupplier stop)throws Exception{
        if(!enabled(c)||!prefs(c).contains("id"))return false;
        if(prefs(c).getBoolean("discarded",false))return false;
        JSONObject r=run(c,token(c),stop);if(r==null||!"completed".equals(r.optString("status")))return true;
        long installed=UpdateInstaller.code(c.getPackageManager().getPackageInfo(c.getPackageName(),0));
        return "success".equals(r.optString("conclusion"))&&ReleasePolicy.code("v"+prefs(c).getString("base",""))>=installed;
    }
    private static String token(Context c)throws Exception{
        try{String[] a=prefs(c).getString("sealed","").split(":",-1);Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.DECRYPT_MODE,secret(false),new GCMParameterSpec(128,Base64.decode(a[0],Base64.NO_WRAP)));return ReleasePolicy.validateToken(new String(x.doFinal(Base64.decode(a[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));}catch(Exception e){throw new IOException("Actions credential unavailable. Reconnect.");}
    }
    private static void running(BooleanSupplier stop)throws IOException{if(stop.getAsBoolean())throw new IOException("Worker request interrupted. An accepted GitHub job may continue; check its status.");}
    private static HttpsURLConnection connect(String url,String credential,String method)throws Exception{
        HttpsURLConnection h=(HttpsURLConnection)new URL(url).openConnection();h.setInstanceFollowRedirects(false);h.setConnectTimeout(15000);h.setReadTimeout(30000);h.setRequestMethod(method);h.setRequestProperty("User-Agent","GENESIS-Free-Worker");
        if(credential!=null){h.setRequestProperty("Authorization","Bearer "+credential);h.setRequestProperty("Accept","application/vnd.github+json");h.setRequestProperty("X-GitHub-Api-Version","2022-11-28");}return h;
    }
    private static byte[] read(InputStream stream,int max,BooleanSupplier stop)throws Exception{try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[16384];int n;long started=android.os.SystemClock.elapsedRealtime();while((n=in.read(b))!=-1){running(stop);if(out.size()+n>max||android.os.SystemClock.elapsedRealtime()-started>90000)throw new IOException("Worker response too large or slow.");out.write(b,0,n);}return out.toByteArray();}}
    private static boolean allowed(String p){return p.equals("")||p.equals("/git/ref/heads/main")||p.equals(WORKFLOW)||p.equals(WORKFLOW+"/dispatches")||p.equals(WORKFLOW+"/runs?branch=main&event=workflow_dispatch&per_page=50")||p.matches("/actions/runs/[1-9][0-9]{0,18}(/cancel|/artifacts\\?per_page=30)?");}
    private static JSONObject request(String path,String credential,JSONObject body,BooleanSupplier stop)throws Exception{
        running(stop);if(!allowed(path))throw new IOException("Unsupported worker request.");
        HttpsURLConnection h=connect(ROOT+path,credential,body==null?"GET":"POST");
        try{if(body!=null){byte[] b=body.toString().getBytes(StandardCharsets.UTF_8);if(b.length>12000)throw new IOException("Worker request too large.");h.setDoOutput(true);h.setRequestProperty("Content-Type","application/json");h.setFixedLengthStreamingMode(b.length);try(OutputStream out=h.getOutputStream()){out.write(b);}}
            int code=h.getResponseCode();if(code==204||code==202){running(stop);return new JSONObject();}if(code!=200)throw new IOException(githubError(h,code));
            return new JSONObject(BuildPackage.text(read(h.getInputStream(),2*1024*1024,stop)));
        }finally{h.disconnect();}
    }
    private static long headerNumber(String raw){try{return raw!=null&&raw.matches("[0-9]{1,12}")?Long.parseLong(raw):-1;}catch(NumberFormatException e){return -1;}}
    private static String githubError(HttpsURLConnection h,int code){
        long now=System.currentTimeMillis()/1000L,retry=headerNumber(h.getHeaderField("Retry-After")),reset=headerNumber(h.getHeaderField("X-RateLimit-Reset"));
        boolean exhausted="0".equals(h.getHeaderField("X-RateLimit-Remaining"));
        if(code==429||(code==403&&(exhausted||retry>=0))){
            long until=retry>=0&&retry<=604800?now+Math.max(1,retry):0;if(exhausted&&reset>now&&reset<=now+604800)until=Math.max(until,reset);
            return "GitHub API rate limit (HTTP "+code+"). "+(until>0?"Retry after "+localTime(until)+".":"Retry time unavailable; check GitHub limits.")+" No automatic retry.";
        }
        return "GitHub Actions HTTP "+code+". Check workflow, Actions write permission, quota and billing settings. No automatic retry.";
    }
    static void configure(Context c,String credential,BooleanSupplier stop)throws Exception{
        String t=ReleasePolicy.validateToken(credential);JSONObject repo=request("",t,null,stop);if(!BuildSubmit.REPO.equalsIgnoreCase(repo.optString("full_name"))||!repo.optBoolean("private"))throw new IOException("Expected private repository not found.");
        JSONObject workflow=request(WORKFLOW,t,null,stop);if(!"active".equals(workflow.optString("state"))||!".github/workflows/genesis-free-development.yml".equals(workflow.optString("path")))throw new IOException("Install and enable the supplied workflow on main first.");
        running(stop);Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.ENCRYPT_MODE,secret(true));String sealed=Base64.encodeToString(x.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(x.doFinal(t.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
        if(!prefs(c).edit().putString("sealed",sealed).putBoolean("enabled",true).commit())throw new IOException("Could not save worker credential.");
    }
    private static JSONObject run(Context c,String t,BooleanSupplier stop)throws Exception{
        SharedPreferences p=prefs(c);String id=p.getString("id",""),head=p.getString("head","");if(!id.matches("[a-f0-9]{32}")||!BuildPackage.oid(head))return null;
        long stored=p.getLong("run",0);JSONObject found=null;
        if(stored>0)found=request("/actions/runs/"+stored,t,null,stop);
        else{JSONArray rows=request(WORKFLOW+"/runs?branch=main&event=workflow_dispatch&per_page=50",t,null,stop).optJSONArray("workflow_runs");if(rows==null)throw new IOException("Missing worker run list.");for(int i=0;i<rows.length();i++){JSONObject a=rows.optJSONObject(i);if(a!=null&&("GENESIS free "+id).equals(a.optString("display_title"))&&head.equals(a.optString("head_sha"))){if(found!=null)throw new IOException("Multiple matching worker runs. Inspect GitHub before proceeding.");found=a;}}}
        if(found==null)return null;
        long number=found.optLong("id",-1);if(number<=0||!head.equals(found.optString("head_sha"))||!"main".equals(found.optString("head_branch"))||!"workflow_dispatch".equals(found.optString("event"))||!("GENESIS free "+id).equals(found.optString("display_title")))throw new IOException("Worker run identity mismatch.");
        p.edit().putLong("run",number).apply();return found;
    }
    static synchronized String start(Context c,String task,String base,BooleanSupplier stop)throws Exception{
        if(!enabled(c))throw new IOException("Connect the GitHub Actions worker first.");if(task.trim().length()<1||task.length()>1800)throw new IOException("Enter a development task of 1–1800 characters.");if(task.matches("(?is).*(gsk_[A-Za-z0-9_-]{10,}|ghp_[A-Za-z0-9]{10,}|github_pat_[A-Za-z0-9_]{10,}).*"))throw new IOException("Do not include credentials in a development task.");
        if(BuildSubmit.pending(c)>UpdateInstaller.code(c.getPackageManager().getPackageInfo(c.getPackageName(),0)))throw new IOException("Finish the pending source build first.");
        if(AutomaticUpdateJob.prefs(c).getBoolean("uncertain",false))throw new IOException("Resolve the unconfirmed automatic source submission before starting development.");
        if(!base.matches("[1-9][0-9]?\\.(0|[1-9][0-9]?)\\.(0|[1-9][0-9]?)"))throw new IOException("Invalid installed version.");
        String t=token(c);SharedPreferences p=prefs(c);if(p.contains("id")){JSONObject prior=run(c,t,stop);if(prior==null||!"completed".equals(prior.optString("status")))throw new IOException("A previous dispatch may still be active. Check Development status first.");
            if("success".equals(prior.optString("conclusion"))&&base.equals(p.getString("base",""))&&!p.getBoolean("discarded",false))throw new IOException("A candidate is already available. Fetch development update or Discard development candidate before starting another job.");
            JSONObject evidence=failureEvidence(c,t,prior,stop);
            running(stop);long until=evidence==null?0:evidence.optLong("quota_retry_at",0);
            if(until>System.currentTimeMillis()/1000L)throw new IOException(quotaText(evidence));
        }
        String head=request("/git/ref/heads/main",t,null,stop).getJSONObject("object").getString("sha");if(!BuildPackage.oid(head))throw new IOException("Invalid main commit.");
        String id=UUID.randomUUID().toString().replace("-","");running(stop);
        if(!p.edit().putString("id",id).putString("head",head).putString("base",base).putString("sealed_task",sealTask(task)).putBoolean("discarded",false).remove("run").remove("day").remove("count").remove("failure_evidence").remove("failure_run").commit())throw new IOException("Unable to persist dispatch identity.");
        JSONObject inputs=new JSONObject().put("job_id",id).put("task",task.trim()).put("base",base).put("base_commit",head);
        try{request(WORKFLOW+"/dispatches",t,new JSONObject().put("ref","main").put("inputs",inputs),stop);}catch(Exception e){throw new IOException("Dispatch not confirmed. Check GitHub Actions before retrying. "+e.getMessage());}
        return "Development task accepted by GitHub. It may continue after GENESIS closes. Use Development status or Fetch development update. No production source changed.";
    }
    static boolean candidateForVersion(Context c,String installed){return installed.equals(prefs(c).getString("base",""));}
    static String status(Context c,boolean cancel,BooleanSupplier stop)throws Exception{
        if(!enabled(c))throw new IOException("Connect the GitHub Actions worker first.");String t=token(c);JSONObject run=run(c,t,stop);if(run==null)return "No matching worker run visible yet. If a dispatch failed, check GitHub Actions; do not retry blindly.";
        String state=run.optString("status"),conclusion=run.optString("conclusion");long id=run.getLong("id");
        if(cancel&&!"completed".equals(state)){request("/actions/runs/"+id+"/cancel",t,new JSONObject(),stop);return "Cancellation requested for run #"+id+". Check status again.";}
        String detail="";
        if("completed".equals(state)&&!"success".equals(conclusion)){
            JSONObject evidence=failureEvidence(c,t,run,stop);running(stop);
            if(evidence==null)detail="\nDetailed worker report unavailable. Open the GitHub run; no account-wide quota estimate available.";
            else {
                int calls=evidence.optInt("model_calls",-1);
                detail=metricText(evidence);
                if(evidence.optBoolean("quota_blocked"))detail+="\n"+quotaText(evidence);
                else if(calls==0)detail+="\nStopped before model usage; inspect GitHub for the setup reason.";
                else detail+="\nNo provider quota rejection reported; inspect GitHub for the failure reason.";
            }
        }
        return "GitHub development run #"+id+" · "+state+("completed".equals(state)?" · "+conclusion:"")+"\nhttps://github.com/"+BuildSubmit.REPO+"/actions/runs/"+id+"\n"+("success".equals(conclusion)?(prefs(c).getBoolean("discarded",false)?"Candidate discarded locally.":"Candidate available for retrieval and review."):"No verified release produced by this status check.")+detail;
    }
    private static byte[] artifact(long id,String t,BooleanSupplier stop)throws Exception{
        running(stop);if(id<=0)throw new IOException("Invalid artifact ID.");HttpsURLConnection h=connect(ROOT+"/actions/artifacts/"+id+"/zip",t,"GET");String redirect;
        try{int code=h.getResponseCode();if(code!=302&&code!=303&&code!=307)throw new IOException("Artifact download HTTP "+code+". Check artifact availability.");redirect=h.getHeaderField("Location");}finally{h.disconnect();}
        if(redirect==null)throw new IOException("Missing artifact download address.");URI u=new URI(redirect);String host=u.getHost();if(!"https".equals(u.getScheme())||u.getUserInfo()!=null||u.getFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443)||host==null||!(host.endsWith(".blob.core.windows.net")||host.endsWith(".actions.githubusercontent.com")||host.endsWith(".githubusercontent.com")))throw new IOException("Unrecognized artifact storage host; download manually through GitHub.");
        // Signed storage URL only; never forward the GitHub token or follow another redirect.
        HttpsURLConnection storage=connect(redirect,null,"GET");try{if(storage.getResponseCode()!=200)throw new IOException("Artifact storage unavailable.");return read(storage.getInputStream(),ZIP_LIMIT,stop);}finally{storage.disconnect();}
    }
    private static String localTime(long epochSeconds){return java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT).format(new Date(epochSeconds*1000L));}
    private static String quotaText(JSONObject r){
        long until=r.optLong("quota_retry_at",0);boolean known=r.optBoolean("quota_reset_known");
        String timing=until>System.currentTimeMillis()/1000L?(known?"Provider retry time: ":"Conservative retry time (not a verified reset): ")+localTime(until)+".":"Retry interval elapsed; provider may still reject requests.";
        return "Groq quota or rate limit reached. "+timing+" Check Groq Limits if still blocked. No automatic retry or paid fallback.";
    }
    private static JSONObject failureEvidence(Context c,String t,JSONObject run,BooleanSupplier stop)throws Exception{
        if(!"completed".equals(run.optString("status"))||"success".equals(run.optString("conclusion")))return null;
        SharedPreferences p=prefs(c);String id=p.getString("id",""),head=p.getString("head","");
        String stamp=run.getLong("id")+":"+run.optInt("run_attempt",1);
        if(stamp.equals(p.getString("failure_run",""))){try{return new JSONObject(p.getString("failure_evidence",""));}catch(JSONException ignored){}}
        try{
            JSONArray rows=request("/actions/runs/"+run.getLong("id")+"/artifacts?per_page=30",t,null,stop).optJSONArray("artifacts");JSONObject chosen=null;
            if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject a=rows.optJSONObject(i);if(a!=null&&("genesis-free-"+id).equals(a.optString("name"))&&!a.optBoolean("expired",true)){if(chosen!=null)return null;chosen=a;}}
            if(chosen==null||chosen.optLong("size_in_bytes",-1)<=0||chosen.optLong("size_in_bytes")>65536)return null;
            byte[] zip=artifact(chosen.getLong("id"),t,stop);if(zip.length>65536)return null;
            String digest=chosen.optString("digest");if(!digest.isEmpty()&&!digest.equals("sha256:"+BuildPackage.hex(BuildPackage.hash("SHA-256",zip))))return null;
            byte[] report;try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(zip))){ZipEntry e=in.getNextEntry();if(e==null||e.isDirectory()||!"report.json".equals(e.getName()))return null;ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){running(stop);if(out.size()+n>32768)return null;out.write(buf,0,n);}report=out.toByteArray();if(in.getNextEntry()!=null)return null;}
            JSONObject raw=new JSONObject(BuildPackage.text(report));if(!id.equals(raw.optString("id"))||!head.equals(raw.optString("base_commit"))||!"failed".equals(raw.optString("state")))return null;
            int calls=raw.optInt("model_calls",-1);if(calls<0||calls>MAX_CALLS)return null;
            boolean blocked=raw.optBoolean("quota_blocked",false);long until=raw.optLong("quota_retry_at",0),now=System.currentTimeMillis()/1000L;
            if(blocked&&(calls==0||until<=0||until>now+7*86400L+2))return null;
            JSONObject safe=metrics(raw).put("quota_blocked",blocked).put("quota_retry_at",blocked?until:0).put("quota_reset_known",blocked&&raw.optBoolean("quota_reset_known",false));
            running(stop);p.edit().putString("failure_run",stamp).putString("failure_evidence",safe.toString()).apply();remember(c,run.getLong("id"),run.optInt("run_attempt",1),"failed",safe);return safe;
        }catch(Exception e){running(stop);return null;}
    }
    static BuildPackage fetch(Context c,String installed,BooleanSupplier stop)throws Exception{
        if(!enabled(c))throw new IOException("Connect the GitHub Actions worker first.");if(prefs(c).getBoolean("discarded",false))throw new IOException("Candidate was discarded locally.");if(!installed.equals(prefs(c).getString("base","")))throw new IOException("This candidate belongs to a different installed version. Submit a new development task.");String t=token(c);JSONObject run=run(c,t,stop);if(run==null||!"completed".equals(run.optString("status"))||!"success".equals(run.optString("conclusion")))throw new IOException("Worker has not completed successfully. Check its run report.");
        SharedPreferences p=prefs(c);long runId=run.getLong("id");String id=p.getString("id",""),head=p.getString("head","");verifyPinned(c,head,stop);JSONArray rows=request("/actions/runs/"+runId+"/artifacts?per_page=30",t,null,stop).optJSONArray("artifacts");JSONObject chosen=null;
        if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject a=rows.optJSONObject(i);if(a!=null&&("genesis-free-"+id).equals(a.optString("name"))&&!a.optBoolean("expired",true)){if(chosen!=null)throw new IOException("Multiple candidate artifacts.");chosen=a;}}
        if(chosen==null||chosen.optLong("size_in_bytes",-1)<=0||chosen.optLong("size_in_bytes")>ZIP_LIMIT)throw new IOException("Candidate artifact absent or too large.");
        byte[] zip=artifact(chosen.getLong("id"),t,stop);String digest=chosen.optString("digest");if(!digest.isEmpty()&&!digest.equals("sha256:"+BuildPackage.hex(BuildPackage.hash("SHA-256",zip))))throw new IOException("Artifact checksum mismatch.");
        byte[] candidate=null,report=null;int entries=0;try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(zip))){ZipEntry e;while((e=in.getNextEntry())!=null){running(stop);if(++entries>2||e.isDirectory())throw new IOException("Unexpected artifact content.");ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;int max="report.json".equals(e.getName())?32768:BuildPackage.LIMIT;while((n=in.read(b))!=-1){running(stop);if(out.size()+n>max)throw new IOException("Expanded artifact too large.");out.write(b,0,n);}if("candidate.gupdate".equals(e.getName())&&candidate==null)candidate=out.toByteArray();else if("report.json".equals(e.getName())&&report==null)report=out.toByteArray();else throw new IOException("Unexpected or duplicate artifact entry.");}}
        if(candidate==null||report==null)throw new IOException("Missing candidate or report.");JSONObject r=new JSONObject(BuildPackage.text(report));if(!id.equals(r.optString("id"))||!head.equals(r.optString("base_commit"))||!installed.equals(r.optString("base"))||!"ready".equals(r.optString("state"))||candidate.length!=r.optLong("size")||!BuildPackage.hex(BuildPackage.hash("SHA-256",candidate)).equals(r.optString("sha256")))throw new IOException("Candidate report or checksum mismatch.");
        BuildPackage pack=BuildPackage.parse(new ByteArrayInputStream(candidate));if(!installed.equals(pack.base)||!pack.target.equals(r.optString("target")))throw new IOException("Candidate base/target mismatch.");
        Set<String> allowed=new HashSet<>(Arrays.asList("app/build.gradle","RELEASE_NOTES.md","app/src/main/python/genesis_core.py","app/src/main/python/native_intents.py","app/src/main/python/native_workspace.py","app/src/main/python/native_research.py","app/src/main/python/native_lab.py","app/src/main/python/native_evolution.py","app/src/main/java/org/genesis/preview/GenerationPolicy.java","app/src/main/java/org/genesis/preview/MediaFiles.java","app/src/main/java/org/genesis/preview/StoragePolicy.java"));
        for(BuildPackage.Change change:pack.changes)if(!allowed.contains(change.path)||change.data==null||"-".equals(change.old))throw new IOException("Candidate contains a protected or unexpected source change.");
        if(pack.changes.size()<4||pack.changes.size()>6||!pack.target.equals(installed.substring(0,installed.lastIndexOf('.')+1)+(Integer.parseInt(installed.substring(installed.lastIndexOf('.')+1))+1)))throw new IOException("Expected one to three bounded module edits plus version metadata.");
        boolean core=false,gradle=false,notes=false;
        for(BuildPackage.Change change:pack.changes){
            String content=BuildPackage.text(change.data),previous=null;
            if(change.path.equals("app/src/main/python/genesis_core.py")){core=true;String n="VERSION='"+pack.target+"'";if(content.indexOf(n)<0||content.indexOf(n)!=content.lastIndexOf(n))throw new IOException("Unexpected core version change.");previous=content.replace(n,"VERSION='"+pack.base+"'");}
            else if(change.path.equals("app/build.gradle")){gradle=true;previous=content.replaceFirst("(?m)^(\\s*versionName\\s+)'"+java.util.regex.Pattern.quote(pack.target)+"'\\s*$","$1'"+pack.base+"'").replaceFirst("(?m)^(\\s*versionCode\\s+)"+ReleasePolicy.code("v"+pack.target)+"\\s*$","$1"+ReleasePolicy.code("v"+pack.base));}
            else if(change.path.equals("RELEASE_NOTES.md")){notes=true;String marker="\n\n# GENESIS "+pack.target+" — worker candidate\n\n";int pos=content.lastIndexOf(marker);if(pos<0)throw new IOException("Unexpected release notes change.");previous=content.substring(0,pos);}
            if(previous!=null&&!BuildPackage.blob(previous.getBytes(StandardCharsets.UTF_8)).equals(change.old))throw new IOException("Candidate changed protected metadata beyond the expected version or notes.");
        }
        if(!core||!gradle||!notes)throw new IOException("Candidate version metadata missing.");
        JSONObject evidence=metrics(r);if(evidence.optInt("isolated_checks",0)<2||!"packaging".equals(evidence.optString("stage")))throw new IOException("Candidate lacks baseline and candidate test evidence.");running(stop);remember(c,runId,run.optInt("run_attempt",1),"ready",evidence);return pack;
    }
}
