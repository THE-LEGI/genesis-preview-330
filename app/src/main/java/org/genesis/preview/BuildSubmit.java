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
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;

/** Separate owner-confirmed source submission. Does not use release credentials or execute source. */
final class BuildSubmit {
    static final String REPO="THE-LEGI/genesis-preview-330", ROOT="https://api.github.com/repos/"+REPO;
    private static final String KEY="genesis_source_writer_v1";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("source_updates",Context.MODE_PRIVATE);}
    static boolean connected(Context c){return prefs(c).contains("writer");}
    static long pending(Context c){return prefs(c).getLong("target_code",0);}
    static String status(Context c){return prefs(c).getString("status","No source file was sent yet.");}
    static boolean download(Context c){return prefs(c).getBoolean("download",false);}
    static long since(Context c){return prefs(c).getLong("since",0);}
    static boolean problem(Context c){return prefs(c).getBoolean("problem",false);}
    static void status(Context c,String s,boolean error){prefs(c).edit().putString("status",s).putBoolean("problem",error).apply();}
    private static SecretKey key(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(KEY))return (SecretKey)ks.getKey(KEY,null);
        if(!create)throw new IOException("I cannot open the key for the build access. Connect it again.");
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());return kg.generateKey();
    }
    private static String token(Context c)throws Exception{
        try{String[] a=prefs(c).getString("writer","").split(":",-1);Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(a[0],Base64.NO_WRAP)));return ReleasePolicy.validateToken(new String(x.doFinal(Base64.decode(a[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));}catch(Exception e){throw new IOException("I cannot open the key for the build access. Connect it again.");}
    }
    static void configure(Context c,String t,BooleanSupplier stop)throws Exception{
        ReleasePolicy.validateToken(t);JSONObject repo=request(ROOT,t,null,stop);if(!REPO.equalsIgnoreCase(repo.optString("full_name")))throw new IOException("This key does not lead to the repository of Gen.");
        // A read probe cannot prove write scope. The first atomic submission validates write access.
        if(stop.getAsBoolean())throw new IOException("Setup cancelled.");Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.ENCRYPT_MODE,key(true));String sealed=Base64.encodeToString(x.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(x.doFinal(t.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
        if(!prefs(c).edit().putString("writer",sealed).commit())throw new IOException("I could not save the key.");
    }
    static void disconnect(Context c)throws Exception{AutomaticUpdateJob.disable(c);if(!prefs(c).edit().remove("writer").commit())throw new IOException("I could not remove the key.");KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(KEY);}
    private static JSONObject request(String url,String t,JSONObject body,BooleanSupplier stop)throws Exception{
        if(stop.getAsBoolean())throw new IOException("Build submission cancelled before request.");
        // URLs are constants or contain only validated Git object IDs. Never follow redirects.
        if(!(url.equals(ROOT)||(url.equals(ROOT+"/git/ref/heads/main")||url.matches(java.util.regex.Pattern.quote(ROOT)+"/git/ref/tags/v[1-9][0-9]{0,2}\\.[0-9]{1,2}\\.[0-9]{1,2}")||url.matches(java.util.regex.Pattern.quote(ROOT)+"/git/tags/[a-f0-9]{40}"))||url.matches(java.util.regex.Pattern.quote(ROOT)+"/git/(commits/[a-f0-9]{40}|blobs/[a-f0-9]{40}|trees/[a-f0-9]{40}\\?recursive=1)")||url.equals("https://api.github.com/graphql")))throw new IOException("Invalid build request destination.");
        HttpsURLConnection h=(HttpsURLConnection)new URL(url).openConnection();h.setInstanceFollowRedirects(false);h.setConnectTimeout(15000);h.setReadTimeout(30000);h.setRequestProperty("Authorization","Bearer "+t);h.setRequestProperty("Accept","application/vnd.github+json");h.setRequestProperty("X-GitHub-Api-Version","2022-11-28");h.setRequestProperty("User-Agent","GENESIS-Source-Updates");
        try{if(body!=null){byte[] b=body.toString().getBytes(StandardCharsets.UTF_8);if(b.length>12*1024*1024)throw new IOException("Build request too large.");h.setRequestMethod("POST");h.setDoOutput(true);h.setRequestProperty("Content-Type","application/json");h.setFixedLengthStreamingMode(b.length);try(OutputStream out=h.getOutputStream()){out.write(b);}}
            int code=h.getResponseCode();if(code!=200){throw new IOException("GitHub build request HTTP "+code+". Check source-token permissions, repository access or rate limits.");}
            try(InputStream in=h.getInputStream()){return new JSONObject(BuildPackage.text(BuildPackage.read(in,8*1024*1024)));}
        }finally{h.disconnect();}
    }
    static synchronized void verifyInstalledBase(Context c,BooleanSupplier stop)throws Exception{
        String t=token(c);String head=request(ROOT+"/git/ref/heads/main",t,null,stop).getJSONObject("object").getString("sha");if(!BuildPackage.oid(head))throw new IOException("Invalid repository head.");
        String tree=request(ROOT+"/git/commits/"+head,t,null,stop).getJSONObject("tree").getString("sha");if(!BuildPackage.oid(tree))throw new IOException("Invalid source tree.");
        JSONObject response=request(ROOT+"/git/trees/"+tree+"?recursive=1",t,null,stop);if(response.optBoolean("truncated",true))throw new IOException("Incomplete repository tree.");
        JSONArray entries=response.getJSONArray("tree");String sha="";for(int i=0;i<entries.length();i++){JSONObject e=entries.getJSONObject(i);if("app/build.gradle".equals(e.optString("path"))&&"blob".equals(e.optString("type"))&&"100644".equals(e.optString("mode")))sha=e.optString("sha");}
        if(!BuildPackage.oid(sha))throw new IOException("Repository version unavailable.");JSONObject blob=request(ROOT+"/git/blobs/"+sha,t,null,stop);if(!"base64".equals(blob.optString("encoding")))throw new IOException("Unexpected source encoding.");byte[] data=Base64.decode(blob.getString("content"),Base64.DEFAULT);if(!sha.equals(BuildPackage.blob(data)))throw new IOException("Source version checksum mismatch.");
        String installed=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;BuildPackage.validateGradle(BuildPackage.text(data),installed);
        if(pending(c)>ReleasePolicy.code("v"+installed)||stop.getAsBoolean())throw new IOException("A source build is still pending. Resolve it first.");
    }
    static void verifyReleaseTag(Context c,long code,String version,BooleanSupplier stop)throws Exception{
        String commit=prefs(c).getString("commit","");if(pending(c)!=code||!BuildPackage.oid(commit)||ReleasePolicy.code("v"+version)!=code)throw new IOException("No matching approved build.");
        String t=token(c);JSONObject obj=request(ROOT+"/git/ref/tags/v"+version,t,null,stop).getJSONObject("object");
        for(int i=0;i<3&&"tag".equals(obj.optString("type"));i++){String sha=obj.optString("sha");if(!BuildPackage.oid(sha))throw new IOException("Invalid tag object.");obj=request(ROOT+"/git/tags/"+sha,t,null,stop).getJSONObject("object");}
        if(!"commit".equals(obj.optString("type"))||!AutomaticUpdatePolicy.matchCommit(commit,obj.optString("sha")))throw new IOException("Published release tag does not match the approved source commit.");
    }
    static synchronized String submit(Context c,BuildPackage pack,boolean autoDownload,BooleanSupplier stop)throws Exception{
        long wanted=ReleasePolicy.code("v"+pack.target),installed=UpdateInstaller.code(c.getPackageManager().getPackageInfo(c.getPackageName(),0));
        if(pending(c)>installed&&pending(c)!=wanted){
            // Explicit owner-approved repair may supersede a confirmed failed build, never an active one.
            if(ReleasePolicy.code("v"+pack.base)!=pending(c)||!RemoteUpdates.buildProgress(c,stop).optBoolean("problem"))throw new IOException("Another source build is pending. Finish or resolve it first.");
        }
        String t=token(c);JSONObject ref=request(ROOT+"/git/ref/heads/main",t,null,stop);String head=ref.getJSONObject("object").getString("sha");if(!BuildPackage.oid(head))throw new IOException("Invalid branch head.");
        String tree=request(ROOT+"/git/commits/"+head,t,null,stop).getJSONObject("tree").getString("sha");if(!BuildPackage.oid(tree))throw new IOException("Invalid source tree.");
        JSONObject response=request(ROOT+"/git/trees/"+tree+"?recursive=1",t,null,stop);if(response.optBoolean("truncated",true))throw new IOException("Repository tree is incomplete.");
        JSONArray entries=response.getJSONArray("tree");Map<String,String> actual=new HashMap<>();for(int i=0;i<entries.length();i++){JSONObject e=entries.getJSONObject(i);String type=e.getString("type"),mode=e.getString("mode"),sha=e.getString("sha");if(!BuildPackage.oid(sha))throw new IOException("Invalid source entry.");actual.put(e.getString("path"),type.equals("tree")?"tree":type.equals("blob")&&mode.equals("100644")?sha:"unsupported");}
        int result=pack.compare(actual);String commit=head;
        String gradle=actual.get("app/build.gradle");if(!BuildPackage.oid(gradle))throw new IOException("Base version file missing.");
        JSONObject blob=request(ROOT+"/git/blobs/"+gradle,t,null,stop);if(!"base64".equals(blob.optString("encoding")))throw new IOException("Unexpected source encoding.");byte[] gradleBytes=Base64.decode(blob.getString("content"),Base64.DEFAULT);if(!gradle.equals(BuildPackage.blob(gradleBytes)))throw new IOException("Remote source checksum mismatch.");BuildPackage.validateGradle(BuildPackage.text(gradleBytes),result==0?pack.base:pack.target);
        if(result==0){
            JSONArray additions=new JSONArray(),deletions=new JSONArray();for(BuildPackage.Change change:pack.changes){JSONObject entry=new JSONObject().put("path",change.path);if(change.data==null)deletions.put(entry);else additions.put(entry.put("contents",Base64.encodeToString(change.data,Base64.NO_WRAP)));}
            JSONObject input=new JSONObject().put("branch",new JSONObject().put("repositoryNameWithOwner",REPO).put("branchName","main")).put("expectedHeadOid",head).put("message",new JSONObject().put("headline","GENESIS "+pack.target+" owner-approved source update")).put("fileChanges",new JSONObject().put("additions",additions).put("deletions",deletions));
            JSONObject body=new JSONObject().put("query","mutation($input: CreateCommitOnBranchInput!) { createCommitOnBranch(input: $input) { commit { oid } } }").put("variables",new JSONObject().put("input",input));
            if(stop.getAsBoolean())throw new IOException("Build submission cancelled before commit.");
            // Atomic expected-head mutation. A lost response may mean it succeeded; never retry automatically.
            try{JSONObject r=request("https://api.github.com/graphql",t,body,stop);if(r.has("errors"))throw new IOException("GitHub rejected the commit. Check Contents write permission and branch restrictions; reimport to verify source state.");commit=r.getJSONObject("data").getJSONObject("createCommitOnBranch").getJSONObject("commit").getString("oid");if(!BuildPackage.oid(commit))throw new IOException("Invalid commit confirmation.");}
            catch(Exception e){throw new IOException("Commit not confirmed. It may have been submitted. Reimport the same file to safely check; verify write permission and branch restrictions.");}
        }
        long code=ReleasePolicy.code("v"+pack.target);if(result==1&&pending(c)==code&&commit.equals(prefs(c).getString("commit",""))){
            // Reimport of the exact accepted package is a status check, not a new build.
            if(autoDownload&&!download(c))prefs(c).edit().putBoolean("download",true).apply();
            try{PendingBuildJob.ensure(c);}catch(RuntimeException ignored){}AutomaticUpdateJob.confirmRecovery(c,pack.digest);return commit;
        }
        if(!prefs(c).edit().putLong("target_code",code).putString("target",pack.target).putString("commit",commit).putBoolean("download",autoDownload).putLong("since",System.currentTimeMillis()).putString("status",Lang.t("The source of version ","Der Quelltext von Version ")+pack.target+Lang.t(" is on GitHub. I wait for the tested version."," ist auf GitHub. Ich warte auf die getestete Version.")).putBoolean("problem",false).commit())throw new IOException("Source submitted but local tracking could not be saved. Check releases manually.");
        try{PendingBuildJob.schedule(c);}catch(Exception e){status(c,"The source file is on GitHub, but Android lets me not watch the build. Look for updates yourself later.",true);}AutomaticUpdateJob.confirmRecovery(c,pack.digest);return commit;
    }
}
