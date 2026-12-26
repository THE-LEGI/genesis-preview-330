package org.genesis.preview;
import java.io.IOException;
/** Pure gates shared by folder watcher and release preparation. */
final class AutomaticUpdatePolicy {
    static boolean compatible(long installed,long base,long target,String digest,String blocked){return installed>0&&base==installed&&target>installed&&!digest.equals(blocked);}
    static boolean approvedRelease(long installed,long pending,long offered){return offered>installed&&(pending<=installed||offered==pending);}
    // A missing run status is not a failed build; only an exact signed release may then be checked.
    static boolean canCheckRelease(boolean known,boolean failed,String state,String conclusion){return !failed&&(!known||state==null||state.isEmpty()||("completed".equals(state)&&"success".equals(conclusion)));}
    static boolean matchCommit(String expected,String actual){return expected!=null&&expected.matches("[a-f0-9]{40}")&&expected.equals(actual);}
    static boolean folderName(String id){if(id==null)return false;String name=id.substring(Math.max(id.lastIndexOf('/'),id.lastIndexOf(':'))+1);return name.equalsIgnoreCase("GENESIS Updates");}
    static String scanSummary(int eligible,int fresh,int incompatible,int blocked,int invalid){
        if(eligible>1)return "Multiple compatible updates";
        if(eligible==1)return "Compatible update detected";
        String message="No compatible new update found";
        if(fresh>0)message+=" · "+fresh+" recent file(s); scan again after copying finishes";
        if(incompatible>0)message+=" · "+incompatible+" old or incompatible file(s)";
        if(blocked>0)message+=" · "+blocked+" previously blocked file(s)";
        if(invalid>0)message+=" · "+invalid+" invalid or incomplete file(s)";
        return message;
    }
    // A provider may omit size. The package parser still enforces the hard byte limit and SHA-256.
    static boolean readableCandidate(long bytes,long max,long modified,long now){return bytes==-1?(modified<=0||modified<=now-20000):completeFile(bytes,max,modified,now);}
    static String submissionReason(String message){
        if(message!=null){if(message.startsWith("Repository source differs"))return Lang.t("Repository base mismatch","Das Update passt nicht zum Stand auf GitHub");if(message.startsWith("Another source build is pending"))return Lang.t("Another source build is pending","Ein anderer Build läuft noch");if(message.startsWith("GitHub build request HTTP 403"))return Lang.t("GitHub denied source access (HTTP 403)","GitHub hat den Zugriff verweigert (HTTP 403)");if(message.startsWith("GitHub build request HTTP 429"))return Lang.t("GitHub rate limit (HTTP 429)","GitHub nimmt gerade keine weiteren Anfragen an (HTTP 429)");}
        return Lang.t("Submission not confirmed","Die Übergabe wurde nicht bestätigt");
    }
    static boolean completeFile(long bytes,long max,long modified,long now){return bytes>0&&bytes<=max&&(modified<=0||modified<=now-20000);}
}
