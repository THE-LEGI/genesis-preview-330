package org.genesis.preview;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import java.io.*;
import java.util.*;

final class UpdateInstaller {
    private UpdateInstaller(){}
    static long code(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    static Set<String> signers(PackageInfo p){
        Signature[] sig=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
        Set<String> result=new HashSet<>();if(sig!=null)for(Signature s:sig)result.add(s.toCharsString());return result;
    }
    /** Public key of this app's single signing certificate; signed source packages must match it. */
    static java.security.PublicKey signerKey(Context context)throws IOException{
        try{
            int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
            PackageInfo p=context.getPackageManager().getPackageInfo(context.getPackageName(),flags);
            Signature[] sig=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
            if(sig==null||sig.length!=1)throw new IOException("App signing certificate unavailable.");
            return java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(sig[0].toByteArray())).getPublicKey();
        }catch(PackageManager.NameNotFoundException|java.security.cert.CertificateException e){throw new IOException("App signing certificate unavailable.");}
    }
    static String validate(Context context,File file)throws IOException{return validate(context,file,-1);}
    static String validate(Context context,File file,long expectedCode)throws IOException{
        try{
            PackageManager pm=context.getPackageManager();
            int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
            PackageInfo installed=pm.getPackageInfo(context.getPackageName(),flags), incoming=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
            if(incoming==null)throw new IOException("Android could not read this APK.");
            if(expectedCode>=0&&code(incoming)!=expectedCode)throw new IOException("APK version code does not match release.");
            String reason=UpdateFiles.identityError(installed.packageName,incoming.packageName,code(installed),code(incoming),signers(installed),signers(incoming));
            if(reason!=null)throw new IOException(reason);
            return incoming.versionName==null?Long.toString(code(incoming)):incoming.versionName;
        }catch(PackageManager.NameNotFoundException e){throw new IOException("Installed app identity unavailable.",e);}
    }
}
