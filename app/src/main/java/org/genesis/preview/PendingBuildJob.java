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
    static void ensure(Context c){try{long target=BuildSubmit.pending(c);if(target>0&&UpdateInstaller.code(c.getPackageManager().getPackageInfo(c.getPackageName(),0))>=target){BuildSubmit.prefs(c).edit().remove("target_code").apply();BuildSubmit.status(c,"Submitted update installed.",false);}}catch(Exception ignored){}JobScheduler js=c.getSystemService(JobScheduler.class);if(js!=null&&active(c)&&js.getPendingJob(ID)==null)schedule(c);}
    @Override public boolean onStartJob(JobParameters p){if(!active(this))return false;AtomicBoolean signal=new AtomicBoolean();stop=signal;new Thread(()->{
        boolean again=true;long target=BuildSubmit.pending(this);String commit=BuildSubmit.prefs(this).getString("commit","");java.util.function.BooleanSupplier cancelled=()->signal.get()||!RemoteUpdates.connected(this)||BuildSubmit.pending(this)!=target||!commit.equals(BuildSubmit.prefs(this).getString("commit",""));
        try{
            long installed=UpdateInstaller.code(getPackageManager().getPackageInfo(getPackageName(),0));
            if(installed>=target){BuildSubmit.prefs(this).edit().remove("target_code").apply();BuildSubmit.status(this,"Submitted update installed.",false);again=false;}
            else{
                JSONObject run=null;try{run=RemoteUpdates.buildProgress(this,cancelled);}catch(Exception e){if(!cancelled.getAsBoolean())AutomaticUpdateJob.notify(this,"actions-unavailable-"+commit,"GENESIS build status unavailable","Check Actions access for the saved GitHub credentials. Signed release checks remain available.",true,false);}
                if(cancelled.getAsBoolean())return;
                if(run!=null&&run.optBoolean("problem")){
                    String msg=run.optString("answer","GitHub reported a failed build.");BuildSubmit.status(this,msg,true);
                    AutomaticUpdateJob.notify(this,"failure-"+commit+"-"+run.optLong("run")+"-"+run.optInt("attempt"),"GENESIS GitHub build failed",msg,true,false);
                    // A manually rerun workflow can still succeed. Poll without making source changes.
                }else if(AutomaticUpdatePolicy.canCheckRelease(run!=null,false,run==null?"":run.optString("state"),run==null?"":run.optString("conclusion"))){
                    RemoteUpdates.Info i=RemoteUpdates.check(this,false,cancelled,s->{});
                    if(i.newer&&i.code==target){android.net.ConnectivityManager cm=getSystemService(android.net.ConnectivityManager.class);
                        if(!i.ready&&BuildSubmit.download(this)&&cm!=null&&!cm.isActiveNetworkMetered())i=RemoteUpdates.check(this,true,()->cancelled.getAsBoolean()||cm.isActiveNetworkMetered(),s->{});
                        if(cancelled.getAsBoolean())return;
                        BuildSubmit.status(this,i.ready?"Submitted release verified and ready to install.":"Submitted release published. Download on Wi-Fi or use Update Center.",false);
                        AutomaticUpdateJob.notify(this,(i.ready?"ready-":"published-")+commit,i.ready?"GENESIS update ready":"GENESIS build passed",i.ready?"Tap to install the verified update.":"Signed release published. Waiting for unmetered download or manual download.",false,i.ready);
                        again=!i.ready&&BuildSubmit.download(this);
                    }
                }else if(run!=null){BuildSubmit.status(this,run.optString("answer","Waiting for GitHub."),false);}
            }
        }catch(Exception e){if(!cancelled.getAsBoolean()){BuildSubmit.status(this,"Exact signed release not yet verified. GENESIS will check again within the monitoring window. Review Update Center for details.",true);}}
        finally{if(!signal.get()){jobFinished(p,false);if(again){if(active(this))try{schedule(this);}catch(RuntimeException ignored){}else if(BuildSubmit.pending(this)==target&&target>0)AutomaticUpdateJob.notify(this,"expired-"+commit,"GENESIS build monitoring ended","Check the GitHub run or Update Center. No automatic retry or installation was performed.",true,false);}}}
    },"genesis-build-monitor").start();return true;}
    @Override public boolean onStopJob(JobParameters p){if(stop!=null)stop.set(true);return active(this);}
}
