package org.genesis.preview;

import android.content.*;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;

/** Private release access; never shares chat, model, owner password or token with asset hosts. */
final class RemoteUpdates {
    static final String READY="update-online.apk";
    private static final String KEY="genesis_release_reader_v1";
    private static final ReentrantLock LOCK=new ReentrantLock();
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("release_center",Context.MODE_PRIVATE);}
    static File dir(Context c){return new File(c.getFilesDir(),"release-center");}
    static File ready(Context c){return new File(dir(c),READY);}
    static boolean connected(Context c){return prefs(c).contains("credential");}
    static boolean auto(Context c){return connected(c)&&prefs(c).getBoolean("auto",false);}
    static boolean autoDownload(Context c){return auto(c)&&prefs(c).getBoolean("download",false);}
    static String status(Context c){return prefs(c).getString("status","No update check yet.");}
    static String notes(Context c){return prefs(c).getString("notes","Check for updates first.");}
    static boolean problem(Context c){return prefs(c).getBoolean("problem",false);}
    private static void state(Context c,String s,boolean error){prefs(c).edit().putString("status",s).putBoolean("problem",error).putLong("checked",System.currentTimeMillis()).apply();}
    private static SecretKey key(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(KEY))return (SecretKey)ks.getKey(KEY,null);
        if(!create)throw new IOException("Release credential unavailable. Reconnect GitHub.");
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());return kg.generateKey();
    }
    private static String token(Context c)throws Exception{
        String saved=prefs(c).getString("credential",null);if(saved==null)throw new IOException("Connect your private GitHub repository first.");
        try{String[] a=saved.split(":",-1);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(a[0],Base64.NO_WRAP)));return ReleasePolicy.validateToken(new String(cipher.doFinal(Base64.decode(a[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));}
        catch(Exception e){throw new IOException("Stored GitHub credential unavailable. Reconnect GitHub.");}
    }
    static void configure(Context c,String t,BooleanSupplier cancelled)throws Exception{
        ReleasePolicy.validateToken(t);enter();try{
            // Validate repository access before replacing a working credential.
            release(t,cancelled);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));
            String sealed=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(t.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
            if(cancelled.getAsBoolean())throw new IOException("Update setup cancelled.");
            if(!prefs(c).edit().putString("credential",sealed).commit())throw new IOException("Could not save update credential.");
            state(c,"GitHub connected. Check for updates.",false);
        }finally{LOCK.unlock();}
    }
    static void settings(Context c,boolean check,boolean download)throws IOException{
        if(!connected(c))throw new IOException("Connect GitHub first.");
        if(!prefs(c).edit().putBoolean("auto",check).putBoolean("download",check&&download).commit())throw new IOException("Could not save update settings.");
        try{UpdateJob.schedule(c);}catch(RuntimeException e){prefs(c).edit().putBoolean("auto",false).putBoolean("download",false).apply();throw new IOException("Android could not schedule automatic checks.");}
    }
    static void disconnect(Context c)throws Exception{
        enter();try{AutomaticUpdateJob.disable(c);
            if(!prefs(c).edit().clear().commit())throw new IOException("Could not remove credential.");
            try{UpdateJob.schedule(c);}catch(RuntimeException ignored){}ready(c).delete();new File(dir(c),"download.part").delete();new File(dir(c),"candidate.apk").delete();
            KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(KEY);
        }finally{LOCK.unlock();}
    }
    private static void enter()throws IOException{if(!LOCK.tryLock())throw new IOException("An update operation is already running. Try again shortly.");}
    private static HttpsURLConnection open(String path,String token,String accept,BooleanSupplier cancelled)throws IOException{
        URI u=URI.create(path);boolean first=true;
        for(int i=0;i<5;i++){
            if(cancelled.getAsBoolean())throw new IOException("Update cancelled.");
            if(first?!ReleasePolicy.credentialHost(u):!ReleasePolicy.redirectAllowed(u))throw new IOException("Unexpected GitHub download destination.");
            HttpsURLConnection h=(HttpsURLConnection)u.toURL().openConnection();
            h.setInstanceFollowRedirects(false);h.setConnectTimeout(15000);h.setReadTimeout(20000);
            h.setRequestProperty("User-Agent","GENESIS-Release-Center");h.setRequestProperty("Accept",accept);
            h.setRequestProperty("Accept-Encoding","identity");
            if(first){h.setRequestProperty("Authorization","Bearer "+token);h.setRequestProperty("X-GitHub-Api-Version","2022-11-28");}
            int code;try{code=h.getResponseCode();}catch(IOException e){h.disconnect();throw new IOException("GitHub connection failed. Check internet access.");}
            if(code==200)return h;
            if(code==301||code==302||code==303||code==307||code==308){String next=h.getHeaderField("Location");h.disconnect();if(next==null)throw new IOException("GitHub download redirect missing.");try{u=u.resolve(next);}catch(IllegalArgumentException e){throw new IOException("Invalid GitHub download redirect.");}first=false;continue;}
            h.disconnect();if(code==401)throw new IOException("GitHub authentication failed (HTTP 401). Replace the expired or invalid read-only token.");
            if(code==403||code==429)throw new IOException("GitHub denied or rate-limited the request (HTTP "+code+"). Check token permissions or retry later.");
            if(code==404)throw new IOException("GitHub release not found (HTTP 404). Verify that a tested release is published and the token has repository access.");
            throw new IOException("GitHub update request failed (HTTP "+code+"). Try again later.");
        }throw new IOException("Too many download redirects.");
    }
    private static JSONObject release(String t,BooleanSupplier cancelled)throws Exception{
        HttpsURLConnection h=open(ReleasePolicy.API+"/latest",t,"application/vnd.github+json",cancelled);
        try(InputStream in=h.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;long start=SystemClock.elapsedRealtime();while((n=in.read(b))!=-1){if(cancelled.getAsBoolean()||SystemClock.elapsedRealtime()-start>60000||out.size()+n>1024*1024)throw new IOException("Release metadata unavailable or too large.");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));
        }finally{h.disconnect();}
    }
    // Optional read-only Actions metadata. No logs, redirects, write permission or model access.
    private static JSONObject actions(String path,String t,BooleanSupplier cancelled)throws Exception{
        if(cancelled.getAsBoolean()||!ReleasePolicy.actionsHost(URI.create(path)))throw new IOException("Build status request cancelled or invalid.");
        HttpsURLConnection h=(HttpsURLConnection)new URL(path).openConnection();
        h.setInstanceFollowRedirects(false);h.setConnectTimeout(15000);h.setReadTimeout(20000);
        h.setRequestProperty("Authorization","Bearer "+t);h.setRequestProperty("Accept","application/vnd.github+json");h.setRequestProperty("X-GitHub-Api-Version","2022-11-28");h.setRequestProperty("User-Agent","GENESIS-Build-Status");
        try{
            int code=h.getResponseCode();if(code==403||code==404)throw new IOException("Build details unavailable (HTTP "+code+"). Optionally grant Actions: Read-only to the release token. Release checks still work without it.");
            if(code==401)throw new IOException("Release token authentication failed. Reconnect GitHub.");
            if(code!=200)throw new IOException("Build status HTTP "+code+". Check GitHub or retry.");
            try(InputStream in=h.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;long start=SystemClock.elapsedRealtime();
                while((n=in.read(b))!=-1){if(cancelled.getAsBoolean()||out.size()+n>1024*1024||SystemClock.elapsedRealtime()-start>45000)throw new IOException("Build details interrupted or too large.");out.write(b,0,n);}
                return new JSONObject(out.toString("UTF-8"));
            }
        }finally{h.disconnect();}
    }
    private static String safeStep(String text){String clean=text.replaceAll("[\\p{Cntrl}]", " ");return clean.substring(0,Math.min(clean.length(),120));}
    static JSONObject buildProgress(Context c,BooleanSupplier cancelled)throws Exception{
        String commit=BuildSubmit.prefs(c).getString("commit","");String t=token(c);
        JSONObject response;
        try{response=actions(ReleasePolicy.buildRuns(commit),t,cancelled);}catch(IOException e){if(!FreeWorker.enabled(c)||cancelled.getAsBoolean())throw e;t=FreeWorker.monitorToken(c);response=actions(ReleasePolicy.buildRuns(commit),t,cancelled);}
        JSONArray runs=response.optJSONArray("workflow_runs");
        JSONObject run=null;long best=-1;
        if(runs==null)throw new IOException("GitHub returned no workflow-run list.");
        for(int i=0;i<Math.min(5,runs.length());i++){JSONObject r=runs.optJSONObject(i);if(r!=null&&commit.equals(r.optString("head_sha"))&&"main".equals(r.optString("head_branch"))&&r.optLong("id")>best){run=r;best=r.optLong("id");}}
        if(run==null)return new JSONObject().put("answer","No workflow run recorded for this submitted commit yet. Check releases or retry status later.").put("problem",false);
        String state=run.optString("status"),conclusion=run.optString("conclusion");
        String message=ReleasePolicy.buildState(state,conclusion)+"\nCommit: "+commit.substring(0,12)+"\nRun #"+best;
        if("in_progress".equals(state)||ReleasePolicy.buildFailed(state,conclusion)){
            try{JSONArray jobs=actions(ReleasePolicy.buildJobs(best),t,cancelled).optJSONArray("jobs");
                int shown=0;boolean failed=ReleasePolicy.buildFailed(state,conclusion);
                if(jobs!=null)for(int j=0;j<Math.min(jobs.length(),20)&&shown<5;j++){
                    JSONObject job=jobs.optJSONObject(j);JSONArray steps=job==null?null:job.optJSONArray("steps");if(steps==null)continue;
                    for(int i=0;i<Math.min(steps.length(),50)&&shown<5;i++){JSONObject step=steps.optJSONObject(i);if(step==null)continue;
                        String st=step.optString("status"),co=step.optString("conclusion");
                        if((!failed&&"in_progress".equals(st))||(failed&&("failure".equals(co)||"timed_out".equals(co)||"cancelled".equals(co)))){message+="\n"+(failed?"Stopped step: ":"Running step: ")+safeStep(step.optString("name"));shown++;}}
                }
            }catch(Exception e){if(cancelled.getAsBoolean())throw e;message+="\nStep details unavailable. Check GitHub Actions for the log.";}
        }
        if(cancelled.getAsBoolean())throw new IOException("Build status cancelled.");
        return new JSONObject().put("answer",message).put("problem",ReleasePolicy.buildFailed(state,conclusion)).put("state",state).put("conclusion",conclusion).put("run",best).put("attempt",run.optInt("run_attempt",1));
    }
    // Explicit, foreground, read-only repository commands. The credential never enters the AI bridge.
    private static final String REPOSITORY="https://api.github.com/repos/THE-LEGI/genesis-preview-330";
    static boolean readableSource(String path){
        if(!BuildPackage.allowed(path))return false;
        return path.equals("README.md")||path.equals("RELEASE_NOTES.md")||path.equals("app/build.gradle")||path.equals("build.gradle")||path.equals("settings.gradle")||
            (path.startsWith("app/src/main/")||path.startsWith("host-tests/"))&&path.matches(".*\\.(java|kt|py|xml|md|cpp|h|c|gradle|txt)$");
    }
    private static JSONObject repositoryGet(String path,String credential,BooleanSupplier cancelled)throws Exception{
        if(cancelled.getAsBoolean())throw new IOException("Repository request cancelled.");
        if(!path.equals("/git/trees/main?recursive=1")&&!(path.startsWith("/contents/")&&path.endsWith("?ref=main")&&readableSource(path.substring(10,path.length()-9))))throw new IOException("Unsupported repository path.");
        HttpsURLConnection h=(HttpsURLConnection)new URL(REPOSITORY+path).openConnection();
        h.setInstanceFollowRedirects(false);h.setConnectTimeout(15000);h.setReadTimeout(20000);
        h.setRequestMethod("GET");h.setRequestProperty("Authorization","Bearer "+credential);h.setRequestProperty("Accept","application/vnd.github+json");h.setRequestProperty("X-GitHub-Api-Version","2022-11-28");h.setRequestProperty("User-Agent","GENESIS-Repository-Reader");
        try{
            int code=h.getResponseCode();if(code!=200)throw new IOException("Repository read failed (HTTP "+code+"). Check read-only Contents permission or repository path.");
            try(InputStream in=h.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;long start=SystemClock.elapsedRealtime();
                while((n=in.read(b))!=-1){if(cancelled.getAsBoolean()||out.size()+n>1024*1024||SystemClock.elapsedRealtime()-start>45000)throw new IOException("Repository response interrupted or too large.");out.write(b,0,n);}
                return new JSONObject(out.toString("UTF-8"));
            }
        }finally{h.disconnect();}
    }
    static JSONObject repositoryRead(Context c,String path,boolean listing,BooleanSupplier cancelled)throws Exception{
        if(!listing&&!readableSource(path))throw new IOException("Choose a supported source path, for example app/build.gradle. No private device files or secret configuration paths.");
        String credential=token(c);
        if(listing){
            JSONObject response=repositoryGet("/git/trees/main?recursive=1",credential,cancelled);JSONArray entries=response.optJSONArray("tree");
            if(entries==null)throw new IOException("Repository tree unavailable.");
            StringBuilder result=new StringBuilder("GitHub main branch · allowed source files (read-only)\n");int shown=0;
            for(int i=0;i<entries.length()&&shown<100;i++){JSONObject item=entries.optJSONObject(i);if(item==null)continue;String name=item.optString("path");if(!"blob".equals(item.optString("type"))||!"100644".equals(item.optString("mode"))||!readableSource(name))continue;
                if(result.length()+name.length()>5300)break;result.append(name).append('\n');shown++;}
            if(response.optBoolean("truncated")||shown>=100)result.append("\nListing limited. Request a specific known path.");
            if(cancelled.getAsBoolean())throw new IOException("Repository request cancelled.");
            return new JSONObject().put("answer",result.toString());
        }
        JSONObject response=repositoryGet("/contents/"+path+"?ref=main",credential,cancelled);
        if(!"file".equals(response.optString("type"))||!path.equals(response.optString("path"))||!"base64".equals(response.optString("encoding"))||response.optLong("size",-1)<0||response.optLong("size",-1)>512*1024)throw new IOException("Source file not available as a bounded text response.");
        byte[] bytes=Base64.decode(response.getString("content"),Base64.DEFAULT);String sha=response.optString("sha");
        if(bytes.length!=response.optLong("size")||!BuildPackage.oid(sha)||!BuildPackage.blob(bytes).equals(sha))throw new IOException("Source blob verification failed.");
        String code=BuildPackage.text(bytes);if(cancelled.getAsBoolean())throw new IOException("Repository request cancelled.");
        boolean truncated=code.length()>5400;String shown=truncated?code.substring(0,5400):code;
        return new JSONObject().put("answer","GitHub main · "+path+"\nVerified Git blob: "+sha+"\n\n"+shown+(truncated?"\n\n[Preview truncated; full source not included.]":""));
    }
    static File prepareInstall(Context c,File cache,BooleanSupplier cancelled)throws Exception{
        enter();File target=null;boolean success=false;
        try{File f=ready(c);String hash=prefs(c).getString("ready_hash","");long code=prefs(c).getLong("ready_code",-1);
            if(code<=0||!f.isFile()||!hash.matches("[a-f0-9]{64}")||!hash.equals(UpdateFiles.digest(f)))throw new IOException("Verified download unavailable or changed. Download again.");
            String version=UpdateInstaller.validate(c,f,code);
            long current=UpdateInstaller.code(c.getPackageManager().getPackageInfo(c.getPackageName(),0)), pending=BuildSubmit.pending(c);
            if(pending>current){if(code!=pending)throw new IOException("Ready APK is not the submitted version.");BuildSubmit.verifyReleaseTag(c,code,version,cancelled);}
            if(!cache.isDirectory()&&!cache.mkdirs())throw new IOException("Cannot prepare installer cache.");
            if(cache.getUsableSpace()<f.length()+16L*1024*1024)throw new IOException("Not enough storage to prepare installer.");
            target=File.createTempFile("update-",".apk",cache);try(InputStream in=new FileInputStream(f)){UpdateFiles.copy(in,target,UpdateFiles.LIMIT,cancelled);}
            if(!hash.equals(UpdateFiles.digest(target))||!version.equals(UpdateInstaller.validate(c,target,code))||cancelled.getAsBoolean())throw new IOException("Installer preparation failed. Retry.");
            success=true;return target;
        }finally{if(!success&&target!=null)target.delete();LOCK.unlock();}
    }
    static final class Info {
        final String version,notes,hash; final long code,id,size; final boolean newer,ready;
        Info(String v,String n,String h,long c,long i,long s,boolean up,boolean r){version=v;notes=n;hash=h;code=c;id=i;size=s;newer=up;ready=r;}
    }
    static Info check(Context c,boolean download,BooleanSupplier cancelled,Consumer<String> progress)throws Exception{
        enter();try{
            new File(dir(c),"download.part").delete();new File(dir(c),"candidate.apk").delete();
            String t=token(c);JSONObject j=release(t,cancelled);
            if(j.optBoolean("draft",true)||j.optBoolean("prerelease",true))throw new IOException("No stable tested release available.");
            String tag=j.optString("tag_name"),v=tag.startsWith("v")?tag.substring(1):tag;long code=ReleasePolicy.code(tag);
            long current=UpdateInstaller.code(c.getPackageManager().getPackageInfo(c.getPackageName(),0));
            long pending=BuildSubmit.pending(c);if(pending>current&&!AutomaticUpdatePolicy.approvedRelease(current,pending,code))throw new IOException("Waiting for the exact submitted release; other versions will not be downloaded.");
            if(pending>current)BuildSubmit.verifyReleaseTag(c,code,v,cancelled);
            String notes=j.optString("body","");if(notes.length()>4000)notes=notes.substring(0,4000)+"…";
            prefs(c).edit().putString("notes",notes.isEmpty()?"No release notes supplied.":notes).apply();
            if(code<=current){ready(c).delete();prefs(c).edit().remove("ready_hash").apply();state(c,"GENESIS is up to date (installed version is current or newer).",false);return new Info(v,notes,"",code,0,0,false,false);}
            JSONArray assets=j.optJSONArray("assets");JSONObject asset=null;String name=ReleasePolicy.apkName(tag);
            if(assets!=null)for(int i=0;i<assets.length();i++){JSONObject a=assets.optJSONObject(i);if(a!=null&&name.equals(a.optString("name"))){if(asset!=null)throw new IOException("Duplicate release APK.");asset=a;}}
            if(asset==null||!"uploaded".equals(asset.optString("state")))throw new IOException("Tested release APK is missing.");
            long id=asset.optLong("id"),size=asset.optLong("size");ReleasePolicy.validateSize(size);if(id<=0)throw new IOException("Invalid release asset.");String hash=ReleasePolicy.digest(asset.optString("digest"));
            File file=ready(c);boolean good=false;
            if(file.isFile()&&file.length()==size&&hash.equals(UpdateFiles.digest(file)))try{good=v.equals(UpdateInstaller.validate(c,file,code));}catch(IOException ignored){}
            if(!good){file.delete();prefs(c).edit().remove("ready_hash").apply();}
            if(download&&!good){download(c,t,id,size,hash,v,code,cancelled,progress);good=true;}
            if(good&&!prefs(c).edit().putString("ready_hash",hash).putLong("ready_code",code).commit())throw new IOException("Cannot save verified download metadata.");
            state(c,good?"GENESIS "+v+" ready to install.":"GENESIS "+v+" available.",false);
            return new Info(v,notes,hash,code,id,size,true,good);
        }catch(Exception e){if(!cancelled.getAsBoolean())state(c,e instanceof IOException?e.getMessage():"Update check failed. Check connection and release settings.",true);throw e;}finally{LOCK.unlock();}
    }
    private static void download(Context c,String token,long id,long size,String hash,String version,long code,BooleanSupplier cancelled,Consumer<String> progress)throws Exception{
        File dir=dir(c);if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create release folder.");
        File part=new File(dir,"download.part");part.delete();if(dir.getUsableSpace()<size+32L*1024*1024)throw new IOException("Not enough storage for update. Free some space.");
        HttpsURLConnection h=open(ReleasePolicy.API+"/assets/"+id,token,"application/octet-stream",cancelled);
        try{
            long declared=h.getContentLengthLong();if(declared>=0&&declared!=size)throw new IOException("Release download size mismatch.");
            long total=0,start=SystemClock.elapsedRealtime();int last=-1;
            try(InputStream in=h.getInputStream();FileOutputStream out=new FileOutputStream(part)){
                byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(cancelled.getAsBoolean()||SystemClock.elapsedRealtime()-start>600000)throw new IOException("Download interrupted. Try again to restart.");total+=n;if(total>size)throw new IOException("Release download exceeds declared size.");out.write(b,0,n);int pct=(int)(total*100/size);if(pct/5!=last){last=pct/5;progress.accept("Downloading update · "+pct+"%");}}out.getFD().sync();
            }
            if(total!=size||!hash.equals(UpdateFiles.digest(part)))throw new IOException("Downloaded APK checksum or size does not match.");
            // Android's parser expects an APK extension. Only expose after the package/signature/version check.
            File candidate=new File(dir,"candidate.apk");candidate.delete();if(!part.renameTo(candidate))throw new IOException("Cannot stage downloaded update.");
            try{if(!version.equals(UpdateInstaller.validate(c,candidate,code)))throw new IOException("Release version does not match APK.");if(cancelled.getAsBoolean())throw new IOException("Update cancelled.");if(!candidate.renameTo(ready(c)))throw new IOException("Cannot save verified update.");}finally{candidate.delete();}
        }finally{h.disconnect();part.delete();}
    }
}
