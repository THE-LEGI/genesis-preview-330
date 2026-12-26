package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Keeps one owner-started answer or research job alive while GENESIS is not on screen.
 * It is always visible as a notification with a Stop action, starts only while the app is open,
 * and ends as soon as the job ends. It never starts work by itself.
 */
public final class WorkService extends Service {
    static final String RUN="org.genesis.preview.work.RUN",STOP="org.genesis.preview.work.STOP";
    private static final String CHANNEL="genesis_background_work";
    private static final int NOTICE=27101;
    /** Longest job this service may hold the processor awake for; generation itself is limited to 15 minutes. */
    static final long WAKE_LIMIT_MS=20L*60*1000;
    private static volatile Runnable cancel;
    private static volatile boolean wanted;
    private static WorkService live; // main thread only
    private boolean foreground;
    private PowerManager.WakeLock wake;

    /** Called on the main thread while the app is visible. Returns false when Android refuses the service. */
    static boolean begin(Context c,Runnable onStop){
        cancel=onStop;wanted=true;
        try{Intent i=new Intent(c,WorkService.class).setAction(RUN);if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i);else c.startService(i);return true;}
        catch(RuntimeException e){wanted=false;cancel=null;return false;}
    }
    private static volatile Runnable also;
    /** Update 78: her ears need the service, perhaps together with an answer. It ends when neither needs it any more. */
    static boolean join(Context c,Runnable onStop){
        also=onStop;WorkService s=live;if(s!=null&&s.foreground)return true;
        try{Intent i=new Intent(c,WorkService.class).setAction(RUN);if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i);else c.startService(i);return true;}
        catch(RuntimeException e){also=null;return false;}
    }
    static void leave(Context c){also=null;if(wanted)return;note="";permille=-1;WorkService s=live;if(s!=null&&s.foreground)s.finish();}
    static void end(Context c){
        wanted=false;cancel=null;note="";permille=-1;if(also!=null)return;
        // Never stopService() here: Android ends the app if a service requested with startForegroundService()
        // is stopped before it went to the foreground (a quick answer finishes within milliseconds).
        // A service that has not started yet sees wanted=false in onStartCommand and ends itself.
        WorkService s=live;if(s!=null&&s.foreground)s.finish();
    }
    static boolean wanted(){return wanted;}
    private static volatile String note="";
    private static volatile int permille=-1;private static volatile long progressShown;
    /** Update 53: a loading bar in the notification while she downloads or moves something. permille 0..1000, below 0 takes the bar away. Never content. */
    static void progress(Context c,String line,int value){
        int v=value<0?-1:Math.min(1000,value);long now=android.os.SystemClock.elapsedRealtime();
        boolean same=v==permille&&(line==null?"":line).equals(note);note=line==null?"":line;permille=v;
        WorkService s=live;if(s==null||!s.foreground||same)return;
        if(v>=0&&v<1000&&now-progressShown<700)return;// Android drops updates that come too fast
        progressShown=now;
        try{OneNotice.post(c,OneNotice.WORK,s.notification());if(s.wake!=null)s.wake.acquire(WAKE_LIMIT_MS);}catch(RuntimeException ignored){}
    }
    /** Update 45: a short progress line such as "Task 2 of 5". Never content. Also renews the time the processor may stay awake. */
    static void note(Context c,String line){
        note=line==null?"":line;permille=-1;WorkService s=live;if(s==null||!s.foreground)return;
        try{NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm!=null)OneNotice.post(c,OneNotice.WORK,s.notification());if(s.wake!=null)s.wake.acquire(WAKE_LIMIT_MS);}catch(RuntimeException ignored){}
    }
    private static final String DONE_CHANNEL="genesis_done";private static final int DONE_NOTICE=27103;
    /** Update 44: work that finished while GENESIS was not on screen is announced once. The notification never shows the question or the answer. */
    static void done(Context c){
        try{
            if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
            NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm==null)return;
            if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(DONE_CHANNEL,Lang.t("GENESIS is finished","GENESIS ist fertig"),NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent show=Places.open(c,Places.CHAT);
            Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,DONE_CHANNEL):new Notification.Builder(c);OneNotice.join(c,b);b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(c,R.drawable.genesis_face));
            nm.notify(DONE_NOTICE,b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("GENESIS is finished","GENESIS ist fertig")).setContentText(Lang.t("Your request is done. Tap to open.","Deine Anfrage ist fertig. Tippen zum Öffnen.")).setContentIntent(show).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build());
        }catch(RuntimeException ignored){}
    }
    static void clearDone(Context c){try{NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm!=null)nm.cancel(DONE_NOTICE);}catch(RuntimeException ignored){}}

    @Override public void onCreate(){
        super.onCreate();live=this;
        if(Build.VERSION.SDK_INT>=26){NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)nm.createNotificationChannel(new NotificationChannel(CHANNEL,Lang.t("GENESIS is working","GENESIS arbeitet"),NotificationManager.IMPORTANCE_LOW));}
    }
    private Notification notification(){
        PendingIntent show=Places.open(this,Places.CHAT);
        PendingIntent stop=PendingIntent.getService(this,NOTICE+1,new Intent(this,WorkService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);OneNotice.join(this,b);b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(this,R.drawable.genesis_face));
        // The notification never shows the question or the answer.
        return b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("GENESIS is working","GENESIS arbeitet"))
            .setContentText(note.isEmpty()?Lang.t("Finishing your request in the background. Tap to open.","Deine Anfrage wird im Hintergrund fertiggestellt. Tippen zum Öffnen."):note)
            .setContentIntent(show).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(R.drawable.ic_x,Lang.t("Stop","Stopp"),stop).setProgress(permille>=0?1000:0,Math.max(0,permille),false).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        // Android requires startForeground after startForegroundService, also when the job is already over.
        try{if(Build.VERSION.SDK_INT>=34)startForeground(OneNotice.ID,OneNotice.top(OneNotice.WORK,notification()),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(OneNotice.ID,OneNotice.top(OneNotice.WORK,notification()));}
        catch(RuntimeException e){finish();return START_NOT_STICKY;}
        foreground=true;
        if(intent==null||STOP.equals(intent.getAction())){Runnable c=cancel,e=also;also=null;if(c!=null)c.run();if(e!=null)e.run();finish();return START_NOT_STICKY;}
        if(!wanted&&also==null){finish();return START_NOT_STICKY;}
        if(wake==null)try{
            PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
            if(pm!=null){wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"genesis:work");wake.setReferenceCounted(false);wake.acquire(WAKE_LIMIT_MS);}
        }catch(RuntimeException ignored){wake=null;}
        return START_NOT_STICKY;
    }
    private void finish(){
        releaseWake();foreground=false;
        try{if(Build.VERSION.SDK_INT>=24)stopForeground(STOP_FOREGROUND_REMOVE);else stopForeground(true);}catch(RuntimeException ignored){}
        OneNotice.clear(this,OneNotice.WORK);
        stopSelf();
    }
    private void releaseWake(){if(wake!=null){try{if(wake.isHeld())wake.release();}catch(RuntimeException ignored){}wake=null;}}
    @Override public void onDestroy(){OneNotice.clear(this,OneNotice.WORK);releaseWake();if(live==this)live=null;super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
