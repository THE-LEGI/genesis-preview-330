package org.genesis.preview;

import java.io.IOException;
import java.net.URI;
import java.util.regex.*;

/** Pure release/redirect policy. No caller-supplied repository or credential destinations. */
final class ReleasePolicy {
    static final String API="https://api.github.com/repos/THE-LEGI/genesis-preview-330/releases";
    static final long LIMIT=256L*1024*1024;
    static long code(String tag)throws IOException{
        Matcher m=Pattern.compile("v([1-9][0-9]{0,2})\\.(0|[1-9][0-9]?)\\.(0|[1-9][0-9]?)").matcher(tag);
        if(!m.matches())throw new IOException("Unsupported release version.");
        return Long.parseLong(m.group(1))*10000+Long.parseLong(m.group(2))*100+Long.parseLong(m.group(3));
    }
    static String apkName(String tag)throws IOException{code(tag);return "GENESIS_"+tag.substring(1)+"_debug.apk";}
    static String digest(String value)throws IOException{
        if(value==null||!value.matches("sha256:[a-fA-F0-9]{64}"))throw new IOException("Release checksum missing or invalid.");
        return value.substring(7).toLowerCase(java.util.Locale.ROOT);
    }
    static boolean credentialHost(URI u){return safe(u)&&"api.github.com".equalsIgnoreCase(u.getHost())&&u.getRawQuery()==null&&u.getRawPath()!=null&&u.getRawPath().matches("/repos/THE-LEGI/genesis-preview-330/releases/(latest|assets/[1-9][0-9]*)");}
    static final String ACTIONS="https://api.github.com/repos/THE-LEGI/genesis-preview-330/actions/";
    static String buildRuns(String commit)throws IOException{
        if(commit==null||!commit.matches("[a-f0-9]{40}"))throw new IOException("No submitted build commit available.");
        return ACTIONS+"workflows/android-build.yml/runs?head_sha="+commit+"&per_page=5";
    }
    static String buildJobs(long id)throws IOException{
        if(id<=0)throw new IOException("Invalid build run.");
        return ACTIONS+"runs/"+id+"/jobs?per_page=20";
    }
    static boolean actionsHost(URI u){
        if(!safe(u)||!"api.github.com".equalsIgnoreCase(u.getHost())||u.getRawPath()==null||u.getRawQuery()==null)return false;
        String base="/repos/THE-LEGI/genesis-preview-330/actions/";
        return (u.getRawPath().equals(base+"workflows/android-build.yml/runs")&&u.getRawQuery().matches("head_sha=[a-f0-9]{40}&per_page=5"))||
            (u.getRawPath().matches(base+"runs/[1-9][0-9]*/jobs")&&u.getRawQuery().equals("per_page=20"));
    }
    static String buildState(String status,String conclusion){
        if("completed".equals(status)){
            if("success".equals(conclusion))return "The build passed. Now I can look for the new version.";
            if("failure".equals(conclusion))return "The build failed. The step that failed stands below.";
            if("cancelled".equals(conclusion))return "The build was cancelled.";
            if("timed_out".equals(conclusion))return "The build timed out.";
            if("skipped".equals(conclusion))return "GitHub skipped the build.";
            return "The build ended, but GitHub does not say that it passed.";
        }
        if("in_progress".equals(status))return "The build is running.";
        if("queued".equals(status)||"requested".equals(status)||"waiting".equals(status)||"pending".equals(status))return "The build is waiting for GitHub.";
        return "I do not know this answer of GitHub. Please look there.";
    }
    static boolean buildFailed(String status,String conclusion){return "completed".equals(status)&&!"success".equals(conclusion);}
    private static boolean safe(URI u){return "https".equalsIgnoreCase(u.getScheme())&&u.getUserInfo()==null&&u.getFragment()==null&&(u.getPort()==-1||u.getPort()==443);}
    static boolean redirectAllowed(URI u){return safe(u)&&("release-assets.githubusercontent.com".equalsIgnoreCase(u.getHost())||"objects.githubusercontent.com".equalsIgnoreCase(u.getHost()));}
    static String validateToken(String t)throws IOException{
        if(t==null||!t.matches("github_pat_[A-Za-z0-9_]{20,250}"))throw new IOException("Enter a GitHub fine-grained personal access token.");return t;
    }
    static void validateSize(long n)throws IOException{if(n<=0||n>LIMIT)throw new IOException("Release APK exceeds supported size or is empty.");}
}
