package org.genesis.preview;

public final class SessionGraceTest {
    private static int n;
    private static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;System.out.println("PASS "+label);}
    public static void main(String[] args){
        SessionGrace s=new SessionGrace();
        check(!s.resume(0),"initial foreground");
        s.background(100);check(!s.expired(100),"immediate background");
        check(!s.resume(119999),"quick return");
        check(!s.expired(300000),"no lock timer after return");
        s.background(300000);check(!s.expired(419999),"just before limit");
        check(s.expired(420000),"two-minute boundary");
        check(s.resume(600000),"expired even after process scheduling delay");
        check(!s.resume(600001),"expiry consumed once");
        s.background(700000);check(s.resume(699999),"clock anomaly fails closed");
        s.background(800000);check(!s.resume(800100),"another app switch");
        s.background(900000);s.background(1019999);
        check(s.expired(1020000),"repeated stop cannot extend grace");
        check(s.resume(1020000),"repeated stop still locks on return");
        System.out.println(n+" session timing checks passed");
    }
}
