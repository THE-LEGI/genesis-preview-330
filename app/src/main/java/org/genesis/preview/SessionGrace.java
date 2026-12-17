package org.genesis.preview;

/** Main-thread session timing. elapsedRealtime includes sleep and is independent of wall clock. */
final class SessionGrace {
    static final long GRACE_MS=120_000L;
    private long backgroundAt=-1;
    void background(long now){if(backgroundAt<0||now<backgroundAt)backgroundAt=now;}
    boolean expired(long now){return backgroundAt>=0 && (now<backgroundAt || now-backgroundAt>=GRACE_MS);}
    boolean resume(long now){boolean result=expired(now);backgroundAt=-1;return result;}
}
