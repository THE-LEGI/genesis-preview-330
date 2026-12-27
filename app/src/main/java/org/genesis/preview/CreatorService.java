package org.genesis.preview;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** User-visible, non-sticky foreground session for explicitly approved local media work. */
public final class CreatorService extends Service {
    static final String APP="org.genesis.preview.creator.APP",RUN="org.genesis.preview.creator.RUN",STOP="org.genesis.preview.creator.STOP";
    static final String WIDGET="creator_widget", OPEN_RESULT="creator_result";
    private static final String CHANNEL="genesis_creator_session";
    private static final int NOTICE=27001;
    private static CreatorService live; // accessed only on main thread
    private static boolean appRequested, jobRequested;
    private static final java.util.Set<Integer> widgetRequests=new java.util.HashSet<>();
    private final CreatorSession session=new CreatorSession();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private AtomicBoolean cancellation;
    private boolean closing, running;private int doing=-1;
    private Runnable localCancellation;
    private Result result;
    private PowerManager.WakeLock wake;
    static final class Result {
        final int op;final String info;final File output;final boolean failed;
        Result(int op,String info,File output,boolean failed){this.op=op;this.info=info;this.output=output;this.failed=failed;}
    }
    static boolean start(Context c,int widget){
        boolean before=appRequested;appRequested=true;if(widget>0)widgetRequests.add(widget);
        boolean ok=launch(c,new Intent(c,CreatorService.class).setAction(APP).putExtra(WIDGET,widget));
        if(!ok){appRequested=before;widgetRequests.remove(widget);}return ok;
    }
    static boolean submit(Context c,int op,Uri uri,long seed){
        if(running()||hasResult())return false;
        boolean before=appRequested;appRequested=true;jobRequested=true;
        Intent i=new Intent(c,CreatorService.class).setAction(RUN).putExtra("op",op).putExtra("seed",seed);
        if(uri!=null)i.setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        boolean ok=launch(c,i);if(!ok){appRequested=before;jobRequested=false;}return ok;
    }
    private static boolean launch(Context c,Intent i){try{if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i);else c.startService(i);return true;}catch(RuntimeException e){return false;}}
    static boolean attachLocal(Runnable cancel){if(!active()||live.localCancellation!=null)return false;live.localCancellation=cancel;live.notice();return true;}
    static void detachLocal(Runnable cancel){if(live!=null&&live.localCancellation==cancel){live.localCancellation=null;live.notice();}}
    static boolean running(){return jobRequested||(live!=null&&live.running);}
    static boolean hasResult(){return live!=null&&live.result!=null;}
    static boolean active(){return live!=null&&!live.closing&&live.session.active();}
    static boolean widgetActive(int id){return active()&&live.session.widget(id);}
    /** The tool that works now or whose result waits; -1 when there is none. */
    static int op(){return live==null?-1:live.result!=null?live.result.op:live.running?live.doing:-1;}
    /** Hands the result over. From now on its file belongs to the one who asked, also when this session ends. */
    static Result take(){
        if(live==null||live.result==null)return null;Result r=live.result;live.result=null;live.notice();if(r.output==null)return r;
        File own=new File(live.getCacheDir(),"genesis-media-"+System.currentTimeMillis()+(NativeMedia.exportMime(r.op).startsWith("audio/")?".wav":".png"));return r.output.renameTo(own)?new Result(r.op,r.info,own,false):r;
    }
    static void closeApp(){appRequested=false;if(live!=null){live.cancelLocal();live.session.closeApp();live.reconcile();}}
    static void closeWidget(int id){widgetRequests.remove(id);if(live!=null){live.session.closeWidget(id);live.reconcile();}}
    static void stopAll(){appRequested=false;jobRequested=false;widgetRequests.clear();if(live!=null)live.end();}
    static void cancelJob(){jobRequested=false;if(live!=null&&live.cancellation!=null)live.cancellation.set(true);}
    @Override public void onCreate(){super.onCreate();live=this;File[] stale=directory().listFiles();if(stale!=null)for(File f:stale)if(f.isFile())f.delete();
        if(Build.VERSION.SDK_INT>=26){NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,Lang.t("Open in the background","Im Hintergrund offen"),NotificationManager.IMPORTANCE_LOW));}}
    private File directory(){File dir=new File(getCacheDir(),"creator-session");dir.mkdirs();return dir;}
    private Notification notification(){
        Intent open=new Intent(this,MainActivity.class).setAction("org.genesis.preview.creator.OPEN_RESULT").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(OPEN_RESULT,true);
        PendingIntent show=PendingIntent.getActivity(this,27001,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,27002,new Intent(this,CreatorService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);OneNotice.join(this,b);b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(this,R.drawable.genesis_face));
        return b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("Open in the background","Im Hintergrund offen"))
            .setContentText(running?Lang.t("I work on your file","Ich bearbeite deine Datei"):localCancellation!=null?Lang.t("I work on your question","Ich arbeite an deiner Frage"):result!=null?Lang.t("Your result is ready","Dein Ergebnis ist fertig"):Lang.t("Nothing to do right now","Gerade nichts zu tun"))
            .setContentIntent(show).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_SECRET)
            .addAction(R.drawable.ic_x,Lang.t("Close","Schließen"),stop).build();
    }
    private void notice(){if(!closing)try{OneNotice.post(this,OneNotice.SESSION,notification());}catch(RuntimeException ignored){}}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null||STOP.equals(intent.getAction())){end();return START_NOT_STICKY;}
        if(closing){stopSelf();return START_NOT_STICKY;}
        try{if(Build.VERSION.SDK_INT>=34)startForeground(OneNotice.ID,OneNotice.top(OneNotice.SESSION,notification()),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(OneNotice.ID,OneNotice.top(OneNotice.SESSION,notification()));}
        catch(RuntimeException e){end();return START_NOT_STICKY;}
        if(APP.equals(intent.getAction())){
            if(appRequested)session.openApp();int id=intent.getIntExtra(WIDGET,-1);
            if(id>0&&widgetRequests.remove(id)){
                android.appwidget.AppWidgetProviderInfo info=android.appwidget.AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
                if(info!=null&&new ComponentName(this,GenesisWidget.class).equals(info.provider))session.openWidget(id);
            }
        }else if(RUN.equals(intent.getAction())){
            if(appRequested)session.openApp();boolean approved=jobRequested;jobRequested=false;
            if(approved&&session.active())begin(intent.getIntExtra("op",-1),intent.getData(),intent.getLongExtra("seed",0));
        }
        else {end();return START_NOT_STICKY;}
        reconcile();return START_NOT_STICKY;
    }
    private void begin(int op,Uri uri,long seed){
        if(running||result!=null||op<0||op>=NativeMedia.LABELS.length||(!NativeMedia.generated(op)&&uri==null))return;
        running=true;doing=op;AtomicBoolean token=new AtomicBoolean();cancellation=token;
        final long deadline=SystemClock.elapsedRealtime()+10*60*1000L;
        java.util.function.BooleanSupplier cancelled=()->token.get()||SystemClock.elapsedRealtime()>=deadline||Thread.currentThread().isInterrupted();
        try{PowerManager pm=getSystemService(PowerManager.class);wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"GENESIS:Creator");wake.setReferenceCounted(false);wake.acquire(10*60*1000L);}catch(RuntimeException ignored){}
        final File dir=directory();
        worker.execute(()->{File in=null,out=null;String info;boolean keep=false,failed=false;
            try{
                if(!NativeMedia.generated(op)){in=File.createTempFile("input-",".tmp",dir);try(InputStream src=getContentResolver().openInputStream(uri);OutputStream dst=new FileOutputStream(in)){MediaFiles.copy(src,dst,MediaFiles.INPUT_LIMIT,cancelled);}}
                if(NativeMedia.exports(op))out=File.createTempFile("output-",".tmp",dir);
                info=NativeMedia.generated(op)?NativeMedia.generate(op,out,seed,cancelled):NativeMedia.run(op,in,out,cancelled);
                if(cancelled.getAsBoolean())throw new IOException("Cancelled or time limit reached.");keep=true;
            }catch(IOException|RuntimeException e){failed=true;info=String.valueOf(e.getMessage());DiagLog.add("media","tool "+op+" failed: "+info);}
            finally{if(in!=null)in.delete();if(out!=null&&!keep){out.delete();out=null;}}
            Result completed=new Result(op,info,out,failed);
            main.post(()->{if(closing||token!=cancellation||!session.active()){if(completed.output!=null)completed.output.delete();return;}running=false;cancellation=null;releaseWake();if(token.get()){if(completed.output!=null)completed.output.delete();}/* the owner has stopped it: nothing to report */else result=completed;notice();});
        });
    }
    private void releaseWake(){if(wake!=null){try{if(wake.isHeld())wake.release();}catch(RuntimeException ignored){}wake=null;}}
    private void reconcile(){if(!session.active())end();else{notice();GenesisWidget.updateAll(this);}}
    private void cancelLocal(){if(localCancellation!=null){localCancellation.run();localCancellation=null;}}
    private void end(){if(closing)return;closing=true;appRequested=false;jobRequested=false;widgetRequests.clear();session.stop();cancelLocal();if(cancellation!=null)cancellation.set(true);releaseWake();if(result!=null&&result.output!=null)result.output.delete();result=null;GenesisWidget.updateAll(this);stopForeground(true);OneNotice.clear(this,OneNotice.SESSION);stopSelf();}
    @Override public void onTaskRemoved(Intent rootIntent){appRequested=false;cancelLocal();session.closeApp();reconcile();super.onTaskRemoved(rootIntent);}
    @Override public void onDestroy(){OneNotice.clear(this,OneNotice.SESSION);closing=true;appRequested=false;jobRequested=false;widgetRequests.clear();session.stop();cancelLocal();if(cancellation!=null)cancellation.set(true);releaseWake();if(result!=null&&result.output!=null)result.output.delete();worker.shutdownNow();if(live==this)live=null;GenesisWidget.updateAll(this);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
