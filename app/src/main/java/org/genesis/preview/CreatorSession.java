package org.genesis.preview;

import java.util.HashSet;
import java.util.Set;

/** Main-thread session ownership. Widget presence alone never starts a session. */
final class CreatorSession {
    private boolean app;
    private final Set<Integer> widgets=new HashSet<>();
    void openApp(){app=true;}
    void closeApp(){app=false;}
    void openWidget(int id){if(id>0)widgets.add(id);}
    void closeWidget(int id){widgets.remove(id);}
    void stop(){app=false;widgets.clear();}
    boolean active(){return app||!widgets.isEmpty();}
    boolean widget(int id){return widgets.contains(id);}
}
