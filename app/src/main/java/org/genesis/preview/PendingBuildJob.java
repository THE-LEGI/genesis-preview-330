package org.genesis.preview;
import android.app.job.*;
import android.content.*;
import android.os.Build;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** Monitor only the owner-approved source commit. A failed build never triggers a new commit. */
public final class PendingBuildJob extends JobService {
    private static final int ID=39001;
    private AtomicBoolean stop;
    static boolean active(Context c){long t=BuildSubmit.pending(c),since=BuildSubmit.since(c);return t>0&&since>0&&System.currentTimeMillis()-since<24L*60*60*1000&&RemoteUpdates.connected(c);}
    static void schedule(Context c){JobScheduler js=c.getSystemService(JobScheduler.class);if(js==null)throw new IllegalStateException("Scheduler unavailable.");if(!active(c)){js.cancel(ID);return;}JobInfo.Builder b=new JobInfo.Builder(ID,new ComponentName(c,PendingBuildJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(120000).setPersisted(true);if(Build.VERSION.SDK_INT>=26)b.setRequiresBatteryNotLow(true);if(js.schedule(b.build())!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Scheduler failed.");}
    static void ensure(Context c){try{long target=BuildSubmit.pending(c);if(target>0&&UpdateInstaller.code(c.getPackageManager().getPackageInfo(c.getPackageName(),0))>=target){BuildSubmit.prefs(c).edit().remove("target_code").apply();BuildSubmit.status(c,Lang.t("Submitted update installed.","Das übergebene Update ist installiert."),false);}}catch(Exception ignored){}JobScheduler js=c.getSystemService(JobScheduler.class);if(js!=null&&active(c)&&js.getPendingJob(ID)==null)schedule(c);}
    @Override public boolean onStartJob(JobParameters p){if(!active(this))return false;AtomicBoolean signal=new AtomicBoolean();stop=signal;new Thread(()->{
        boolean again=true;long target=BuildSubmit.pending(this);String commit=BuildSubmit.prefs(this).getString("commit","");java.util.function.BooleanSupplier cancelled=()->signal.get()||!RemoteUpdates.connected(this)||BuildSubmit.pending(this)!=target||!commit.equals(BuildSubmit.prefs(this).getString("commit",""));
        try{
            long installed=UpdateInstaller.code(getPackageManager().getPackageInfo(getPackageName(),0));
            if(installed>=target){BuildSubmit.prefs(this).edit().remove("target_code").apply();BuildSubmit.status(this,Lang.t("Submitted update installed.","Das übergebene Update ist installiert."),false);again=false;}
            else{
                JSONObject run=null;try{run=RemoteUpdates.buildProgress(this,cancelled);}catch(Exception e){if(!cancelled.getAsBoolean())AutomaticUpdateJob.notify(this,"actions-unavailable-"+commit,Lang.t("GENESIS build status unavailable","Stand des GENESIS-Builds nicht abrufbar"),Lang.t("Check Actions access for the saved GitHub credentials. Signed release checks remain available.","Prüfe, ob dein gespeicherter GitHub-Zugang die Actions lesen darf. Fertige Versionen finde ich trotzdem."),true,false);}
                if(cancelled.getAsBoolean())return;
                if(run!=null&&run.optBoolean("problem")){
                    String msg=run.optString("answer",Lang.t("GitHub reported a failed build.","GitHub meldet einen fehlgeschlagenen Build."));BuildSubmit.status(this,msg,true);
                    AutomaticUpdateJob.notify(this,"failure-"+commit+"-"+run.optLong("run")+"-"+run.optInt("attempt"),Lang.t("GENESIS GitHub build failed","GENESIS-Build auf GitHub fehlgeschlagen"),msg,true,false);
                    // A manually rerun workflow can still succeed. Poll without making source changes.
                }else if(AutomaticUpdatePolicy.canCheckRelease(run!=null,false,run==null?"":run.optString("state"),run==null?"":run.optString("conclusion"))){
                    RemoteUpdates.Info i=RemoteUpdates.check(this,false,cancelled,s->{});
                    if(i.newer&&i.code==target){android.net.ConnectivityManager cm=getSystemService(android.net.ConnectivityManager.class);
                        if(!i.ready&&BuildSubmit.download(this)&&cm!=null&&!cm.isActiveNetworkMetered())i=RemoteUpdates.check(this,true,()->cancelled.getAsBoolean()||cm.isActiveNetworkMetered(),s->{});
                        if(cancelled.getAsBoolean())return;
                        BuildSubmit.status(this,i.ready?Lang.t("Submitted release verified and ready to install.","Die neue Version ist geprüft und bereit zum Installieren."):Lang.t("Submitted release published. Download on Wi-Fi or use Update Center.","Die neue Version ist da. Lade sie im WLAN oder im Update-Center."),false);
                        AutomaticUpdateJob.notify(this,(i.ready?"ready-":"published-")+commit,i.ready?Lang.t("GENESIS update ready","GENESIS-Update bereit"):Lang.t("GENESIS build passed","GENESIS-Build fertig"),i.ready?Lang.t("Tap to install the verified update.","Tippe, um das geprüfte Update zu installieren."):Lang.t("Signed release published. Waiting for unmetered download or manual download.","Die signierte Version ist da. Ich lade sie im WLAN, oder du lädst sie selbst."),false,i.ready);
                        again=!i.ready&&BuildSubmit.download(this);
                    }
                }else if(run!=null){BuildSubmit.status(this,run.optString("answer",Lang.t("Waiting for GitHub.","Ich warte auf GitHub.")),false);}
            }
        }catch(Exception e){if(!cancelled.getAsBoolean()){BuildSubmit.status(this,Lang.t("Exact signed release not yet verified. GENESIS will check again within the monitoring window. Review Update Center for details.","Die signierte Version ist noch nicht geprüft. Ich sehe später noch einmal nach. Mehr steht im Update-Center."),true);}}
        finally{if(!signal.get()){jobFinished(p,false);if(again){if(active(this))try{schedule(this);}catch(RuntimeException ignored){}else if(BuildSubmit.pending(this)==target&&target>0)AutomaticUpdateJob.notify(this,"expired-"+commit,Lang.t("GENESIS build monitoring ended","Ich beobachte den GENESIS-Build nicht mehr"),Lang.t("Check the GitHub run or Update Center. No automatic retry or installation was performed.","Sieh auf GitHub oder im Update-Center nach. Ich habe nichts wiederholt und nichts installiert."),true,false);}}}
    },"genesis-build-monitor").start();return true;}
    @Override public boolean onStopJob(JobParameters p){if(stop!=null)stop.set(true);return active(this);}
}
