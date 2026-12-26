package org.genesis.preview;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.Build;
import java.util.concurrent.atomic.AtomicBoolean;

/** Opt-in periodic, unmetered download; no silent installs, no access to the AI vault. */
public final class UpdateJob extends JobService {
    private static final int ID=37001, NOTICE=37002;
    private AtomicBoolean stop;
    static void ensureScheduled(Context c){JobScheduler js=c.getSystemService(JobScheduler.class);if(js!=null&&RemoteUpdates.auto(c)&&js.getPendingJob(ID)==null)schedule(c);}
    static void schedule(Context c){
        JobScheduler js=c.getSystemService(JobScheduler.class);if(js==null)throw new IllegalStateException("Job scheduler unavailable.");js.cancel(ID);
        if(!RemoteUpdates.auto(c))return;
        JobInfo.Builder builder=new JobInfo.Builder(ID,new ComponentName(c,UpdateJob.class)).setRequiredNetworkType(RemoteUpdates.autoDownload(c)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY).setPeriodic(24L*60*60*1000).setPersisted(true);
        if(Build.VERSION.SDK_INT>=26)builder.setRequiresBatteryNotLow(true);
        if(js.schedule(builder.build())!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Job schedule failed.");
    }
    @Override public boolean onStartJob(JobParameters p){
        if(!RemoteUpdates.auto(this))return false;
        AtomicBoolean signal=new AtomicBoolean();stop=signal;
        final boolean download=RemoteUpdates.autoDownload(this);
        new Thread(()->{
            try{RemoteUpdates.Info info=RemoteUpdates.check(this,download,()->signal.get()||!RemoteUpdates.auto(this)||(download&&(!RemoteUpdates.autoDownload(this)||isMetered())),s->{});if(info.newer&&!signal.get()&&RemoteUpdates.auto(this))notice(info);}
            catch(Exception e){/* Status is stored for the next owner visit; no credentials in logs. */}
            finally{if(!signal.get())jobFinished(p,false);}
        },"genesis-release-check").start();return true;
    }
    @Override public boolean onStopJob(JobParameters p){if(stop!=null)stop.set(true);return RemoteUpdates.auto(this);}
    private boolean isMetered(){android.net.ConnectivityManager cm=getSystemService(android.net.ConnectivityManager.class);return cm==null||cm.isActiveNetworkMetered();}
    private void notice(RemoteUpdates.Info i){
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        NotificationManager nm=getSystemService(NotificationManager.class);if(nm==null)return;
        String channel="genesis_updates";if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(channel,Lang.t("GENESIS updates","GENESIS-Updates"),NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi=Places.update(this,i.ready);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,channel):new Notification.Builder(this);OneNotice.join(this,b);b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(this,R.drawable.genesis_face));
        android.content.SharedPreferences prefs=getSharedPreferences("release_center",MODE_PRIVATE);String marker=i.version+":"+i.ready;if(marker.equals(prefs.getString("notified","")))return;
        nm.notify(NOTICE,b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("GENESIS update available","GENESIS-Update verfügbar")).setContentText(i.ready?Lang.t("Tap to install the verified update.","Tippe, um das geprüfte Update zu installieren."):Lang.t("Tap to see what is new and to load it.","Tippe, um zu sehen, was neu ist, und es zu laden.")).setContentIntent(pi).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build());prefs.edit().putString("notified",marker).apply();
    }
}
