package org.genesis.preview;
public final class ChatLayoutPolicyTest {
    private static int n;
    private static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;System.out.println("PASS "+label);}
    public static void main(String[] args){
        check(!ChatLayoutPolicy.showControls(false,false,640),"locked screen never shows controls");
        check(!ChatLayoutPolicy.showControls(false,true,300),"locked keyboard never shows controls");
        check(!ChatLayoutPolicy.showControls(true,true,600),"IME hides controls on tall screens");
        check(!ChatLayoutPolicy.showControls(true,false,0),"unmeasured layout compact");
        check(!ChatLayoutPolicy.showControls(true,false,371),"captured compact emulator viewport");
        check(!ChatLayoutPolicy.showControls(true,false,419),"compact boundary");
        check(ChatLayoutPolicy.showControls(true,false,420),"expanded boundary");
        check(ChatLayoutPolicy.showControls(true,false,600),"normal viewport restores controls");
        check(!ChatLayoutPolicy.showControls(true,false,600,300,260),"panel never squeezes the conversation below its minimum");
        check(!ChatLayoutPolicy.showControls(true,false,600,0,0),"unmeasured panel stays hidden");
        check(!ChatLayoutPolicy.showControls(true,true,900,700,260),"keyboard still hides the panel");
        check(ChatLayoutPolicy.showControls(true,false,820,560,260),"tall phone keeps the panel and the conversation");
        check(ChatLayoutPolicy.showControls(true,false,700,480,260),"exact minimum boundary");
        check(!ChatLayoutPolicy.showControls(true,false,700,479,260),"one below the minimum");
        System.out.println(n+" layout policy checks passed");
    }
}
