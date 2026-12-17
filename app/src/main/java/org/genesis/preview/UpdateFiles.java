package org.genesis.preview;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;
import java.security.MessageDigest;

/** Bounded local-only APK or single-APK GitHub artifact ZIP staging. */
final class UpdateFiles {
    static final long LIMIT = 256L * 1024 * 1024;
    static final String APK_PATTERN = "update-[A-Za-z0-9_-]+\\.apk";
    private UpdateFiles() {}
    static void copy(InputStream in, File out, long limit, BooleanSupplier cancelled) throws IOException {
        if(in==null)throw new IOException("Cannot open update file.");
        long nbytes=0;
        try(FileOutputStream dst=new FileOutputStream(out)){
            byte[] buf=new byte[65536];int n;
            while((n=in.read(buf))!=-1){
                if(cancelled.getAsBoolean())throw new IOException("Update cancelled.");
                if(n==0)throw new IOException("Update stream made no progress.");
                nbytes+=n;if(nbytes>limit)throw new IOException("Update file exceeds 256 MB.");
                dst.write(buf,0,n);
            }
            if(nbytes==0)throw new IOException("Empty update file.");
            dst.getFD().sync();
        }
    }
    static File stage(InputStream input, File dir, BooleanSupplier cancelled) throws IOException {
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create update folder.");
        File source=File.createTempFile("incoming-",".part",dir), target=null;
        boolean ok=false;
        try {
            copy(input,source,LIMIT,cancelled);
            target=File.createTempFile("update-",".apk",dir);
            try(ZipFile zip=new ZipFile(source)){
                if(zip.getEntry("AndroidManifest.xml")!=null && zip.getEntry("classes.dex")!=null){
                    try(InputStream in=new FileInputStream(source)){copy(in,target,LIMIT,cancelled);}
                }else{
                    ZipEntry apk=null, sums=null;
                    Enumeration<? extends ZipEntry> entries=zip.entries();int count=0;Set<String> seen=new HashSet<>();
                    while(entries.hasMoreElements()){
                        ZipEntry e=entries.nextElement();if(++count>128)throw new IOException("Unexpected artifact contents.");
                        String name=e.getName();
                        if(!seen.add(name))throw new IOException("Duplicate artifact entry.");
                        if(e.isDirectory())continue;
                        if(name.endsWith(".apk")){
                            if(apk!=null||!name.matches("[A-Za-z0-9_.-]+\\.apk"))throw new IOException("Choose a ZIP containing one APK at its top level.");
                            apk=e;
                        }else if(name.equals("SHA256SUMS.txt")){if(sums!=null)throw new IOException("Duplicate checksum file.");sums=e;}
                    }
                    if(apk==null||apk.getSize()>LIMIT)throw new IOException("No supported APK in this ZIP.");
                    try(InputStream in=zip.getInputStream(apk)){copy(in,target,LIMIT,cancelled);}
                    if(sums!=null){
                        String manifest;
                        try(InputStream in=zip.getInputStream(sums);ByteArrayOutputStream buf=new ByteArrayOutputStream()){
                            byte[] b=new byte[1024];int n;while((n=in.read(b))!=-1){if(buf.size()+n>4096)throw new IOException("Invalid checksum file.");buf.write(b,0,n);}manifest=buf.toString("UTF-8");
                        }
                        String expected=null;
                        for(String line:manifest.split("\\r?\\n")){
                            String[] parts=line.trim().split("\\s+",2);
                            if(parts.length==2&&(parts[1].equals(apk.getName())||parts[1].equals("*"+apk.getName()))){if(expected!=null||!parts[0].matches("[0-9a-fA-F]{64}"))throw new IOException("Invalid APK checksum.");expected=parts[0];}
                        }
                        if(expected==null||!expected.equalsIgnoreCase(digest(target)))throw new IOException("APK checksum does not match.");
                    }
                }
            } catch(ZipException e){throw new IOException("Choose an APK or a valid build ZIP.");}
            if(cancelled.getAsBoolean())throw new IOException("Update cancelled.");
            try(ZipFile apk=new ZipFile(target)){
                int manifests=0,dex=0;
                Enumeration<? extends ZipEntry> entries=apk.entries();
                while(entries.hasMoreElements()){
                    ZipEntry e=entries.nextElement();
                    if(e.getName().equals("AndroidManifest.xml")){if(e.isDirectory())throw new IOException("Invalid manifest entry.");manifests++;}
                    if(e.getName().equals("classes.dex")){if(e.isDirectory())throw new IOException("Invalid DEX entry.");dex++;}
                }
                if(manifests!=1||dex!=1)throw new IOException("Invalid or ambiguous APK contents.");
            }
            ok=true;return target;
        }finally{source.delete();if(!ok&&target!=null)target.delete();}
    }
    static File privateApk(File dir,String name)throws IOException {
        if(name==null||!name.matches(APK_PATTERN))throw new IOException("Invalid staged APK name.");
        File f=new File(dir,name);
        if(!new File(dir.getCanonicalFile(),name).equals(f.getCanonicalFile())||!f.isFile())throw new IOException("Invalid staged APK path.");
        return f;
    }
    static String digest(File file)throws IOException {
        try{MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}StringBuilder hex=new StringBuilder();for(byte b:md.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));return hex.toString();}
        catch(java.security.NoSuchAlgorithmException e){throw new IOException("Cannot check APK checksum.",e);}
    }
    static String identityError(String installedPackage,String candidatePackage,long current,long next,Set<String> installedSigners,Set<String> candidateSigners){
        if(!Objects.equals(installedPackage,candidatePackage))return "This APK is not a GENESIS update.";
        if(next<=current)return "This version is already installed or older.";
        if(installedSigners==null||candidateSigners==null||installedSigners.isEmpty()||!installedSigners.equals(candidateSigners))return "Signing key differs. Do not uninstall GENESIS with saved data.";
        return null;
    }
    static void cleanup(File dir, boolean all){File[] files=dir.listFiles();if(files==null)return;long now=System.currentTimeMillis();for(File f:files)if(f.isFile()&&(f.getName().matches(APK_PATTERN)||f.getName().matches("incoming-[A-Za-z0-9_-]+\\.part"))&&(all||now-f.lastModified()>86400000L))f.delete();}
}
