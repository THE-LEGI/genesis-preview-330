package org.genesis.preview;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;

/**
 * Gen on the home screen. Opening requires normal owner authentication. Update 78: her name opens Gen as before, below it are the three things one
 * wants quickly: ask, speak, create. The line under her name says only that she works, waits or is open, never on what: everybody can see a home screen.
 */
public final class GenesisWidget extends AppWidgetProvider {
    private static final String CLOSE="org.genesis.preview.widget.CLOSE";
    static void updateAll(Context c){try{AppWidgetManager m=AppWidgetManager.getInstance(c);int[] ids=m.getAppWidgetIds(new ComponentName(c,GenesisWidget.class));for(int id:ids)update(c,m,id);}catch(RuntimeException ignored){}}
    private static void update(Context c,AppWidgetManager m,int id){
        if(Build.VERSION.SDK_INT<31){m.updateAppWidget(id,views(c,id,1));return;}
        // Android takes the largest that fits: a flat widget has room for one line about her, a normal one for two.
        java.util.Map<android.util.SizeF,RemoteViews> sizes=new java.util.HashMap<>();sizes.put(new android.util.SizeF(180,100),views(c,id,1));sizes.put(new android.util.SizeF(180,140),views(c,id,2));m.updateAppWidget(id,new RemoteViews(sizes));
    }
    static RemoteViews views(Context c,int id,int lines){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.genesis_widget);boolean open=CreatorService.widgetActive(id);
        String state=open?Lang.t("Open in the background","Im Hintergrund offen"):SelfWork.state(c)==SelfWork.OFF?"":SelfWork.stateLine(c);
        v.setTextViewText(R.id.widget_state,state);v.setInt(R.id.widget_state,"setMaxLines",lines);v.setViewVisibility(R.id.widget_state,state.isEmpty()||!room(lines,c.getResources().getConfiguration().fontScale)?View.GONE:View.VISIBLE);v.setViewVisibility(R.id.widget_close,open?View.VISIBLE:View.GONE);
        v.setContentDescription(R.id.widget_open,Lang.t("Open Gen","Gen öffnen")+(state.isEmpty()?"":". "+state));v.setContentDescription(R.id.widget_close,Lang.t("Close the open session","Offene Sitzung schließen"));
        Intent show=new Intent(c,MainActivity.class).setAction("org.genesis.preview.widget.OPEN").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(CreatorService.WIDGET,id);
        Intent close=new Intent(c,GenesisWidget.class).setAction(CLOSE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        v.setOnClickPendingIntent(R.id.widget_open,PendingIntent.getActivity(c,id,show,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        v.setOnClickPendingIntent(R.id.widget_close,PendingIntent.getBroadcast(c,id,close,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        key(c,v,R.id.widget_ask,R.id.widget_ask_name,Lang.t("Ask","Fragen"),Places.ASK);key(c,v,R.id.widget_speak,R.id.widget_speak_name,Lang.t("Speak","Sprechen"),Places.SPEAK);key(c,v,R.id.widget_create,R.id.widget_create_name,Lang.t("Create","Erstellen"),Places.CREATE);
        return v;
    }
    /** On a flat widget with large letters the three keys need the height of the line about her; the screen reader still says it. */
    static boolean room(int lines,float letters){return lines>1||letters<=1.15f;}
    private static void key(Context c,RemoteViews v,int key,int name,String text,String place){v.setTextViewText(name,text);v.setContentDescription(key,text);v.setOnClickPendingIntent(key,Places.open(c,place));}
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)update(c,m,id);}
    @Override public void onDeleted(Context c,int[] ids){for(int id:ids)CreatorService.closeWidget(id);super.onDeleted(c,ids);}
    @Override public void onReceive(Context c,Intent i){if(CLOSE.equals(i.getAction())){int id=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);if(id>0)CreatorService.closeWidget(id);updateAll(c);return;}super.onReceive(c,i);}
}
