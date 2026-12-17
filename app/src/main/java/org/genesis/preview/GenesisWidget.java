package org.genesis.preview;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;

/** Home screen entry point. Opening requires normal owner authentication. */
public final class GenesisWidget extends AppWidgetProvider {
    private static final String CLOSE="org.genesis.preview.widget.CLOSE";
    static void updateAll(Context c){try{AppWidgetManager m=AppWidgetManager.getInstance(c);int[] ids=m.getAppWidgetIds(new ComponentName(c,GenesisWidget.class));for(int id:ids)update(c,m,id);}catch(RuntimeException ignored){}}
    private static void update(Context c,AppWidgetManager m,int id){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.genesis_widget);
        v.setTextViewText(R.id.widget_state,CreatorService.widgetActive(id)?"Last state: open":"Session closed");
        Intent open=new Intent(c,MainActivity.class).setAction("org.genesis.preview.widget.OPEN").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(CreatorService.WIDGET,id);
        Intent close=new Intent(c,GenesisWidget.class).setAction(CLOSE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        v.setOnClickPendingIntent(R.id.widget_open,PendingIntent.getActivity(c,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        v.setOnClickPendingIntent(R.id.widget_close,PendingIntent.getBroadcast(c,id,close,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));m.updateAppWidget(id,v);
    }
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)update(c,m,id);}
    @Override public void onDeleted(Context c,int[] ids){for(int id:ids)CreatorService.closeWidget(id);super.onDeleted(c,ids);}
    @Override public void onReceive(Context c,Intent i){if(CLOSE.equals(i.getAction())){int id=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);if(id>0)CreatorService.closeWidget(id);updateAll(c);return;}super.onReceive(c,i);}
}
