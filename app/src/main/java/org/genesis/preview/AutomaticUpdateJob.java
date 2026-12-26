package org.genesis.preview;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Explicit owner-authorized SAF inbox. Never scans arbitrary Downloads or executes a file locally. */
public final class AutomaticUpdateJob extends JobService {
    private static final int PERIODIC=90001, IMMEDIATE=90002, NOTICE=90003;
    private static final AtomicBoolean RUNNING=new AtomicBoolean();
    private AtomicBoolean stop; private volatile int activeJobId=-1;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("automatic_source_inbox",Context.MODE_PRIVATE);}
    static boolean enabled(Context c){
        if(!prefs(c).getBoolean("enabled",false)||!BuildSubmit.connected(c)||!RemoteUpdates.connected(c))return false;
        try(InputStream in=new FileInputStream(new File(new File(c.getFilesDir(),"genesis-preview"),"app-access-mode"))){return "device-only-actions-v2\n".equals(BuildPackage.text(BuildPackage.read(in,64)));}catch(Exception e){return false;}
    }
    static boolean hasFolderGrant(Context c,Uri tree){
        if(tree==null||!DocumentsContract.isTreeUri(tree)||!"com.android.externalstorage.documents".equals(tree.getAuthority()))return false;
        try{for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions())if(grant.isReadPermission()&&tree.equals(grant.getUri()))return true;}catch(RuntimeException ignored){}
        return false;
    }
    static String folderAccess(Context c){
        String saved=prefs(c).getString("tree","");if(saved.isEmpty())return "not configured";
        return hasFolderGrant(c,Uri.parse(saved))?"persistent read grant present; see scan result for actual access":"read grant missing; reauthorize the same folder";
    }
    private static String safeScanFailure(String stage,Exception e){
        String kind=e instanceof SecurityException?Lang.t("permission denied","keine Berechtigung"):e instanceof FileNotFoundException?Lang.t("folder or file unavailable","Ordner oder Datei nicht erreichbar"):e instanceof IOException?Lang.t("storage or update read failed","Speicher oder Update ließ sich nicht lesen"):e instanceof IllegalArgumentException?Lang.t("invalid storage provider response","ungültige Antwort vom Speicher"):Lang.t("unexpected ","unerwartet: ")+e.getClass().getSimpleName();
        return stageName(stage)+" · "+kind+Lang.t(". No automatic retry of an uncertain source submission.",". Eine unsichere Übergabe wiederhole ich nicht von allein.");
    }
    /** The stages have English names, because they are also part of the key that keeps a notice from coming twice. */
    private static String stageName(String stage){
        switch(stage){
            case "Read installed version":return Lang.t(stage,"Installierte Version lesen");
            case "Verify folder permission":return Lang.t(stage,"Ordner-Berechtigung prüfen");
            case "List folder contents":return Lang.t(stage,"Ordner auflisten");
            case "Read update file":return Lang.t(stage,"Update-Datei lesen");
            case "Verify development and repository state":return Lang.t(stage,"Stand der Entwicklung prüfen");
            case "Submit verified update":return Lang.t(stage,"Geprüftes Update übergeben");
            default:return stage;
        }
    }
    private static void folderProbe(Context c,Uri tree)throws IOException{
        if(!hasFolderGrant(c,tree))throw new SecurityException("Persistent read grant missing");
        Uri folder=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        try(Cursor cur=c.getContentResolver().query(folder,new String[]{DocumentsContract.Document.COLUMN_MIME_TYPE},null,null,null)){
            if(cur==null||!cur.moveToFirst())throw new FileNotFoundException("Selected folder unavailable");
            if(!DocumentsContract.Document.MIME_TYPE_DIR.equals(cur.getString(0)))throw new IOException("Selected document is not a folder");
        }
    }
    static boolean notificationsAllowed(Context c){
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return false;
        NotificationManager nm=c.getSystemService(NotificationManager.class);if(nm==null||!nm.areNotificationsEnabled())return false;
        if(Build.VERSION.SDK_INT>=26){NotificationChannel channel=nm.getNotificationChannel("genesis_updates");if(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;}
        return true;
    }
    static String lastScan(Context c){long t=prefs(c).getLong("last_scan",0);return t<=0?"Not yet scanned":new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT).format(new Date(t))+" · "+prefs(c).getString("scan_result","Scan finished");}
    private static void scanResult(Context c,String result){prefs(c).edit().putLong("last_scan",System.currentTimeMillis()).putString("scan_result",result).apply();}
    static String state(Context c){return prefs(c).getString("state","Automatic update folder not configured.");}
    static boolean problem(Context c){return prefs(c).getBoolean("problem",false);}
    static String history(Context c){return prefs(c).getString("history","No update notifications yet.");}
    static boolean unread(Context c){return prefs(c).getBoolean("unread",false);}
    static void read(Context c){prefs(c).edit().putBoolean("unread",false).apply();}
    static void notify(Context c,String key,String title,String message,boolean error,boolean install){
        synchronized(AutomaticUpdateJob.class){
            SharedPreferences p=prefs(c);Set<String> seen=new HashSet<>(p.getStringSet("notices",Collections.emptySet()));if(seen.contains(key))return;if(seen.size()>=80)seen.clear();seen.add(key);
            String line=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT).format(new Date())+" · "+title+"\n"+message+"\n\n";
            String log=line+p.getString("history","");if(log.length()>9000)log=log.substring(0,9000);
            p.edit().putStringSet("notices",seen).putString("state",title+" · "+message).putString("history",log).putBoolean("problem",error).putBoolean("unread",true).apply();
        }
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        NotificationManager nm=c.getSystemService(NotificationManager.class);if(nm==null)return;
        String channel="genesis_updates";if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(channel,Lang.t("GENESIS updates","GENESIS-Updates"),NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi=Places.update(c,install);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,channel):new Notification.Builder(c);OneNotice.join(c,b);b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(c,R.drawable.genesis_face));
        try{nm.notify(NOTICE,b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(title).setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setContentIntent(pi).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build());}catch(RuntimeException ignored){}
    }
    static void configure(Context c,Uri tree,int flags)throws IOException{
        if(!BuildSubmit.connected(c)||!RemoteUpdates.connected(c))throw new IOException("Connect source and release access first.");
        try(InputStream mode=new FileInputStream(new File(new File(c.getFilesDir(),"genesis-preview"),"app-access-mode"))){if(!"device-only-actions-v2\n".equals(BuildPackage.text(BuildPackage.read(mode,64))))throw new IOException("Convenience mode is required for automatic submission.");}
        if(!DocumentsContract.isTreeUri(tree)||!"com.android.externalstorage.documents".equals(tree.getAuthority()))throw new IOException("Choose a dedicated local device folder.");
        String id=DocumentsContract.getTreeDocumentId(tree);
        if(!AutomaticUpdatePolicy.folderName(id))throw new IOException("Create or select a folder named GENESIS Updates. Do not select the whole Downloads folder.");
        if((flags&Intent.FLAG_GRANT_READ_URI_PERMISSION)==0)throw new IOException("Folder read permission was not granted.");
        c.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        String old=prefs(c).getString("tree","");
        if(!hasFolderGrant(c,tree))throw new IOException("Android did not retain the read permission. Select the same folder again.");
        if(!prefs(c).edit().putString("tree",tree.toString()).putBoolean("enabled",true).putString("state","Watching GENESIS Updates. Only place trusted source updates here.").putBoolean("problem",false).commit())throw new IOException("Could not save folder settings.");
        if(!old.isEmpty()&&!old.equals(tree.toString()))try{c.getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
        ensure(c);scanNow(c);
    }
    static void resetBlocked(Context c,BooleanSupplier stop)throws Exception{
        // Clear only after a read-only check shows no version advancement; a later submission still checks every old blob.
        BuildSubmit.verifyInstalledBase(c,stop);if(stop.getAsBoolean())throw new IOException("Recovery cancelled.");
        if(!prefs(c).edit().putBoolean("uncertain",false).putString("state","Recovery check passed. The previous file remains blocked. Place the corrected update in the folder.").putBoolean("problem",false).commit())throw new IOException("Could not save recovery state.");
    }
    static void confirmRecovery(Context c,String digest){if(digest.equals(prefs(c).getString("blocked","")))prefs(c).edit().putBoolean("uncertain",false).apply();}
    static void disable(Context c){String old=prefs(c).getString("tree","");prefs(c).edit().putBoolean("enabled",false).remove("tree").putString("state","Automatic folder submission disabled.").apply();JobScheduler js=c.getSystemService(JobScheduler.class);if(js!=null){js.cancel(PERIODIC);js.cancel(IMMEDIATE);}if(!old.isEmpty())try{c.getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}}
    static void ensure(Context c){JobScheduler js=c.getSystemService(JobScheduler.class);if(js==null||!enabled(c))return;if(js.getPendingJob(PERIODIC)==null&&js.schedule(new JobInfo.Builder(PERIODIC,new ComponentName(c,AutomaticUpdateJob.class)).setPeriodic(15*60*1000L).setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Android could not schedule the update folder.");}
    static void scanNow(Context c){JobScheduler js=c.getSystemService(JobScheduler.class);if(!enabled(c))return;if(js==null)throw new IllegalStateException("Update scheduler unavailable.");if(js.getPendingJob(IMMEDIATE)==null&&js.schedule(new JobInfo.Builder(IMMEDIATE,new ComponentName(c,AutomaticUpdateJob.class)).setMinimumLatency(1000).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Update scan could not be scheduled.");}
    @Override public boolean onStartJob(JobParameters p){if(!enabled(this)||!RUNNING.compareAndSet(false,true))return false;AtomicBoolean s=new AtomicBoolean();stop=s;activeJobId=p.getJobId();String treeAtStart=prefs(this).getString("tree","");new Thread(()->{String[] stage={"Read installed version"};BooleanSupplier cancelled=()->s.get()||!enabled(this)||!treeAtStart.equals(prefs(this).getString("tree",""));try{scan(this,cancelled,treeAtStart,stage);}catch(Exception e){if(!cancelled.getAsBoolean()){String reason=safeScanFailure(stage[0],e);scanResult(this,reason);notify(this,"folder-error-"+stage[0]+"-"+e.getClass().getSimpleName(),Lang.t("GENESIS update scan stopped","GENESIS-Update-Suche gestoppt"),reason,true,false);}}finally{activeJobId=-1;RUNNING.set(false);if(!s.get())jobFinished(p,false);}},"genesis-update-inbox").start();return true;}
    @Override public boolean onStopJob(JobParameters p){if(activeJobId==p.getJobId()&&stop!=null)stop.set(true);return false;}
    private static void scan(Context c,BooleanSupplier stop,String treeAtStart,String[] stage)throws Exception{
        long installed=UpdateInstaller.code(c.getPackageManager().getPackageInfo(c.getPackageName(),0));
        if(stop.getAsBoolean())return;if(BuildSubmit.pending(c)>installed){scanResult(c,"Existing build pending; no new submission");return;}
        try{FreeWorker.monitorTracked(c,installed,stop);}catch(Exception ignored){/* no unsupported failure inference */}
        if(prefs(c).getBoolean("uncertain",false)){scanResult(c,"Submission recovery required; no new submission");notify(c,"uncertain-"+prefs(c).getString("blocked",""),Lang.t("GENESIS update needs recovery","GENESIS-Update braucht deine Hilfe"),Lang.t("Reimport the same trusted file manually to verify repository state before automatic submission can continue.","Importiere dieselbe Datei noch einmal von Hand. Dann prüfe ich den Stand auf GitHub, und die automatische Übergabe geht weiter."),true,false);return;}
        stage[0]="Verify folder permission";Uri tree=Uri.parse(treeAtStart);folderProbe(c,tree);if(stop.getAsBoolean())return;stage[0]="List folder contents";Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        BuildPackage chosen=null;int eligible=0,seen=0,fresh=0,incompatible=0,blocked=0,invalid=0,unreadable=0,unsigned=0;
        java.security.PublicKey signer=UpdateInstaller.signerKey(c);
        String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED,DocumentsContract.Document.COLUMN_MIME_TYPE};
        try(Cursor cur=c.getContentResolver().query(children,cols,null,null,null)){
            if(cur==null)throw new IOException("Folder inaccessible.");while(cur.moveToNext()){
                if(stop.getAsBoolean())return;if(++seen>128){notify(c,"folder-many",Lang.t("GENESIS update folder needs attention","Im GENESIS-Update-Ordner ist zu viel"),Lang.t("Keep fewer than 128 files in the dedicated update folder.","Lass weniger als 128 Dateien im Update-Ordner."),true,false);return;}
                String name=cur.getString(1);if(DocumentsContract.Document.MIME_TYPE_DIR.equals(cur.getString(4))||name==null||!name.toLowerCase(Locale.ROOT).endsWith(".gupdate"))continue;
                long size=cur.isNull(2)?-1:cur.getLong(2),modified=cur.isNull(3)?0:cur.getLong(3);if(modified>0&&System.currentTimeMillis()-modified<20000){fresh++;continue;}
                if(!AutomaticUpdatePolicy.readableCandidate(size,BuildPackage.LIMIT+BuildPackage.SIG_MAX+12,modified,System.currentTimeMillis())){invalid++;continue;}
                stage[0]="Read update file";try(InputStream in=c.getContentResolver().openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0)))){
                    BuildPackage pack=BuildPackage.parse(in);
                    // Update 30: the folder submits only packages signed with this app's own release key.
                    if(!pack.verify(signer)){unsigned++;continue;}
                    long base=ReleasePolicy.code("v"+pack.base),target=ReleasePolicy.code("v"+pack.target);
                    if(!AutomaticUpdatePolicy.compatible(installed,base,target,pack.digest,prefs(c).getString("blocked",""))){
                        if(base==installed&&target>installed&&pack.digest.equals(prefs(c).getString("blocked","")))blocked++;else incompatible++;continue;
                    }
                    if(chosen==null){chosen=pack;eligible=1;}else if(!chosen.digest.equals(pack.digest))eligible=2;
                }catch(FileNotFoundException|SecurityException e){unreadable++;}catch(IOException|IllegalArgumentException e){invalid++;}
                stage[0]="List folder contents";
            }
        }
        scanResult(c,AutomaticUpdatePolicy.scanSummary(eligible,fresh,incompatible,blocked,invalid)+(unreadable>0?" · "+unreadable+" update file(s) unreadable; check storage permission":"")+(unsigned>0?" · "+unsigned+" unsigned or wrongly signed file(s) ignored":""));
        if(unsigned>0&&eligible==0)notify(c,"folder-unsigned-"+installed,Lang.t("GENESIS update not signed","GENESIS-Update nicht signiert"),Lang.t("The update folder only accepts packages signed with the GENESIS release key. Import an unsigned file manually to review its source changes.","Der Update-Ordner nimmt nur Pakete an, die mit dem GENESIS-Release-Schlüssel signiert sind. Importiere eine unsignierte Datei manuell, um ihre Änderungen zu prüfen."),true,false);
        if(unreadable>0){notify(c,"folder-unreadable-"+installed,Lang.t("GENESIS update files unavailable","GENESIS-Update-Dateien nicht erreichbar"),Lang.t("One or more update files could not be opened. Check the folder permission and storage connection. No new source submitted.","Mindestens eine Update-Datei ließ sich nicht öffnen. Prüfe die Ordner-Berechtigung und den Speicher. Es wurde nichts übergeben."),true,false);return;}
        if(eligible>1){notify(c,"folder-conflict-"+installed,Lang.t("GENESIS update choice required","Mehrere GENESIS-Updates gefunden"),Lang.t("More than one compatible update found. Keep only the update you intend to install in the folder.","Im Ordner liegt mehr als ein passendes Update. Lass nur das eine darin, das du installieren willst."),true,false);return;}
        if(fresh>0){scanResult(c,"New file still settling; will scan again before selecting an update");return;}
        if(chosen==null){if(invalid>0)notify(c,"folder-invalid-"+installed,Lang.t("GENESIS update file incomplete or invalid","GENESIS-Update-Datei unvollständig oder ungültig"),Lang.t("Check the download. No source was submitted.","Prüfe den Download. Es wurde nichts übergeben."),true,false);return;}
        stage[0]="Verify development and repository state";synchronized(FreeWorker.class){
        if(stop.getAsBoolean())return;
        if(FreeWorker.blocksFolderSubmission(c,stop)||BuildSubmit.pending(c)>installed){scanResult(c,"Compatible update found; another development or build is pending");return;}
        // Persist before the potentially irreversible mutation; never retry an uncertain commit automatically.
        if(!prefs(c).edit().putString("blocked",chosen.digest).putBoolean("uncertain",true).commit())throw new IOException("Cannot persist submission guard.");
        notify(c,"detected-"+chosen.digest,Lang.t("GENESIS update detected","GENESIS-Update gefunden"),Lang.t("Verifying and preparing version ","Ich prüfe und bereite vor: Version ")+chosen.target+".",false,false);
        stage[0]="Submit verified update";try{BuildSubmit.submit(c,chosen,true,stop);prefs(c).edit().putBoolean("uncertain",false).apply();scanResult(c,"Build submitted for version "+chosen.target);notify(c,"submitted-"+chosen.digest,Lang.t("GENESIS build submitted","GENESIS-Build gestartet"),Lang.t("Version "+chosen.target+" is being built on GitHub.","Version "+chosen.target+" wird auf GitHub gebaut."),false,false);}
        catch(Exception e){String reason=AutomaticUpdatePolicy.submissionReason(e.getMessage());scanResult(c,reason+" · recovery required");notify(c,"blocked-"+chosen.digest,Lang.t("GENESIS update preparation stopped","GENESIS-Update-Vorbereitung gestoppt"),reason+Lang.t(". Inspect Update Center and GitHub before retrying the same file manually.",". Sieh im Update-Center und auf GitHub nach, bevor du dieselbe Datei von Hand noch einmal versuchst."),true,false);}
        }
    }
}
