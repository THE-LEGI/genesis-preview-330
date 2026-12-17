package org.genesis.preview;
import java.nio.charset.StandardCharsets;
public class NativeChatProgressTest {
    private static int n;
    private static void check(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS "+what);n++;}
    public static void main(String[] args){
        byte[] all="Aä😀字".getBytes(StandardCharsets.UTF_8);
        String[] want={"","A","A","Aä","Aä","Aä","Aä","Aä😀","Aä😀","Aä😀","Aä😀字"};
        for(int i=0;i<=all.length;i++)check(NativeChat.partialText(java.util.Arrays.copyOf(all,i)).equals(want[i]),"UTF-8 prefix "+i);
        check(NativeChat.partialText(new byte[]{(byte)0xff,'a'}).equals("�a"),"invalid byte does not break rendering");
        System.out.println(n+" streaming text checks passed");
    }
}
