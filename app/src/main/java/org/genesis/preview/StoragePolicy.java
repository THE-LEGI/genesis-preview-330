package org.genesis.preview;

import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Streaming transfer policy. No paths, provider access, or plaintext vault operations. */
final class StoragePolicy {
    static final long RESERVE=512L*1024*1024;
    static final long RESOURCE_LIMIT=16L*1024*1024*1024;
    /** Update 78: copies of her memory are written and read in pieces, so they may be larger than the 32 MB of before. What limits them is the free space. */
    static final long VAULT_LIMIT=RESOURCE_LIMIT;
    static boolean fits(long bytes,long free,long limit){return bytes>0&&bytes<=limit&&free>=RESERVE&&bytes<=free-RESERVE;}
    static boolean folderId(String id,String volume){
        if(id==null||volume==null||!volume.matches("[A-Za-z0-9-]{1,80}"))return false;
        int colon=id.indexOf(':');if(colon<1||!volume.equalsIgnoreCase(id.substring(0,colon)))return false;
        String path=id.substring(colon+1);if(path.isEmpty()||path.length()>512||path.indexOf(':')>=0||path.indexOf('\\')>=0)return false;
        for(String part:path.split("/",-1))if(part.isEmpty()||part.equals(".")||part.equals("..")||part.chars().anyMatch(c->c<32||c==127))return false;
        return !path.equalsIgnoreCase("Android")&&!path.toLowerCase(Locale.ROOT).startsWith("android/");
    }
    static String safeName(String name){
        String s=name==null?"resource":name.replaceAll("[^A-Za-z0-9._-]","_");
        s=s.replaceFirst("^[._-]+","");if(s.isEmpty())s="resource";
        if(s.length()>80)s=s.substring(0,80);
        return s;
    }
    /** Update 78: a copy of her memory that she has written herself. In a folder of the owner only such files may ever be tidied away. */
    static boolean ownCopy(String name){return name!=null&&name.matches("gen-\\d{8}-\\d{6}-[0-9a-f]{6}\\.gvault");}
    /** Her own copies that are not among the {@code keep} newest. Their names begin with the time, so the order of the names is the order of the copies. */
    static java.util.List<String> older(java.util.Collection<String> names,int keep){
        java.util.List<String> own=new java.util.ArrayList<>();for(String n:names)if(ownCopy(n)&&!own.contains(n))own.add(n);
        own.sort(java.util.Comparator.reverseOrder());return own.size()<=keep?new java.util.ArrayList<>():new java.util.ArrayList<>(own.subList(Math.max(0,keep),own.size()));
    }
    static String hex(byte[] bytes){StringBuilder s=new StringBuilder(bytes.length*2);for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    static final class Result {
        final long size;final String digest;
        Result(long size,String digest){this.size=size;this.digest=digest;}
        boolean matches(Result other){return other!=null&&size==other.size&&digest.equals(other.digest);}
    }
    static Result transfer(InputStream in,OutputStream out,long limit,BooleanSupplier cancelled,BooleanSupplier space)throws IOException{
        if(in==null||limit<=0)throw new IOException("File unavailable.");
        MessageDigest hash;try{hash=MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new IOException("Hash unavailable.",e);}
        byte[] buffer=new byte[128*1024];long total=0,nextCheck=0;int n,empty=0;
        while(true){
            if(cancelled.getAsBoolean())throw new IOException("Transfer cancelled.");
            n=in.read(buffer);if(n<0)break;if(n==0){if(++empty>32)throw new IOException("Read stalled.");continue;}empty=0;
            if(n>limit-total)throw new IOException("File exceeds transfer limit.");
            if(total>=nextCheck){if(!space.getAsBoolean())throw new IOException("Storage reserve reached or card unavailable.");nextCheck=total+8L*1024*1024;}
            if(out!=null)out.write(buffer,0,n);hash.update(buffer,0,n);total+=n;
        }
        if(cancelled.getAsBoolean())throw new IOException("Transfer cancelled.");if(total==0)throw new IOException("Empty file.");
        if(out!=null)out.flush();return new Result(total,hex(hash.digest()));
    }
    /** Brings a copy the owner has picked into the app. It stops before the phone is full (a wrong file may be a whole film) and leaves nothing half behind. */
    static void bring(InputStream in,File target,BooleanSupplier cancelled)throws IOException{
        boolean whole=false;
        try(FileOutputStream out=new FileOutputStream(target)){transfer(in,out,VAULT_LIMIT,cancelled,()->target.getAbsoluteFile().getParentFile().getUsableSpace()>RESERVE);out.getFD().sync();whole=true;}
        finally{if(!whole)target.delete();}
    }
}
