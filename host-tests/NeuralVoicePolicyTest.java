package org.genesis.preview;
public class NeuralVoicePolicyTest {
    static int n;
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);n++;System.out.println("PASS "+name);}
    public static void main(String[] args){
        String chosen="english::genesis-01";
        check(NeuralVoicePolicy.idValid(chosen),"stable explicit ID");
        check(NeuralVoicePolicy.idValid("german-24l::genesis_2"),"German ID");
        for(String invalid:new String[]{null,"","en-us-default","english::","::voice","english::voice::other","english::x/y","english:: x","a".repeat(241)})check(!NeuralVoicePolicy.idValid(invalid),"reject invalid ID");
        check(NeuralVoicePolicy.approved(chosen,chosen),"matching approval");
        check(!NeuralVoicePolicy.approved(chosen,"english::other"),"changed voice not approved");
        check(!NeuralVoicePolicy.approved("",""),"empty approval invalid");
        check(NeuralVoicePolicy.certificate().length==32,"SHA256 digest length");
        check(NeuralVoicePolicy.ready(true,true,true,chosen,chosen,false),"accepted profile allowed");
        check(!NeuralVoicePolicy.ready(false,true,true,chosen,chosen,false),"wrong signature rejected");
        check(!NeuralVoicePolicy.ready(true,false,true,chosen,chosen,false),"wrong default rejected");
        check(!NeuralVoicePolicy.ready(true,true,false,chosen,chosen,false),"missing rights rejected");
        check(!NeuralVoicePolicy.ready(true,true,true,chosen,"",false),"unaccepted voice rejected");
        check(NeuralVoicePolicy.ready(true,true,true,chosen,"",true),"authorized audition before acceptance");
        check(!NeuralVoicePolicy.ready(true,true,false,chosen,"",true),"audition still requires consent");
        check(!NeuralVoicePolicy.ready(true,true,true,"","",true),"audition needs explicit voice");
        for(String lang:new String[]{"en","de"}){java.util.HashSet<String> samples=new java.util.HashSet<>();for(int i=0;i<4;i++){String s=NeuralVoicePolicy.preview(lang,i);check(s.length()>30&&s.length()<500&&samples.add(s),"distinct audition "+lang+" "+i);}}
        System.out.println(n+" neural voice policy checks passed");
    }
}
