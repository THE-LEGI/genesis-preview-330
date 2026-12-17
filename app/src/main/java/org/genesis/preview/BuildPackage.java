package org.genesis.preview;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;

/** Bounded, data-only source package. No local execution, paths or shell commands. */
final class BuildPackage {
    static final int LIMIT=8*1024*1024, FILE_LIMIT=2*1024*1024;
    static final String MAGIC="GENESIS-GUPDATE-1";
    static final class Change {
        final String path, old, next; final byte[] data;
        Change(String p,String o,byte[] d)throws IOException{path=p;old=o;data=d;next=d==null?"-":blob(d);}
    }
    final String base,target,notes,digest; final List<Change> changes;
    /** Update 30: optional signature by the app's own release key, appended after the package. */
    static final byte[] SIG_MAGIC="GSIG-v1\0".getBytes(StandardCharsets.US_ASCII);
    static final int SIG_MAX=1024;
    private final byte[] signature,signedBytes;
    private BuildPackage(String b,String t,String n,String h,List<Change> c,byte[] sig,byte[] signed){base=b;target=t;notes=n;digest=h;changes=Collections.unmodifiableList(c);signature=sig;signedBytes=signed;}
    boolean signed(){return signature!=null;}
    /** True only if the package carries a valid signature by this key (RSA or EC, SHA-256). */
    boolean verify(java.security.PublicKey key){
        if(signature==null||key==null)return false;
        String alg="EC".equals(key.getAlgorithm())?"SHA256withECDSA":"RSA".equals(key.getAlgorithm())?"SHA256withRSA":null;if(alg==null)return false;
        try{java.security.Signature v=java.security.Signature.getInstance(alg);v.initVerify(key);v.update(signedBytes);return v.verify(signature);}catch(Exception e){return false;}
    }
    static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    static byte[] hash(String alg,byte[] data)throws IOException{try{return MessageDigest.getInstance(alg).digest(data);}catch(Exception e){throw new IOException("Checksum unavailable.");}}
    static String blob(byte[] data)throws IOException{try{MessageDigest d=MessageDigest.getInstance("SHA-1");d.update(("blob "+data.length+"\0").getBytes(StandardCharsets.US_ASCII));return hex(d.digest(data));}catch(Exception e){throw new IOException("Git checksum unavailable.");}}
    static boolean oid(String s){return s!=null&&s.matches("[a-f0-9]{40}");}
    static boolean allowed(String p){
        if(p==null||p.length()>240||!p.matches("[A-Za-z0-9_][A-Za-z0-9_./-]*")||p.endsWith("/"))return false;
        for(String c:p.split("/",-1))if(c.isEmpty()||c.startsWith(".")||c.equals("build")||c.equals("__pycache__"))return false;
        return p.equals("README.md")||p.equals("RELEASE_NOTES.md")||p.equals("app/build.gradle")||p.equals("build.gradle")||p.equals("gradle.properties")||p.equals("settings.gradle")||p.startsWith("app/src/main/")||p.startsWith("host-tests/");
    }
    static String text(byte[] b)throws IOException{try{return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString();}catch(Exception e){throw new IOException("Invalid UTF-8 in update package.");}}
    static byte[] read(InputStream in,int max)throws IOException{if(in==null)throw new IOException("Update file unavailable.");ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1){if(n==0)throw new IOException("Update stream made no progress.");if(o.size()+n>max)throw new IOException("Update file exceeds size limit.");o.write(b,0,n);}return o.toByteArray();}
    private static String field(DataInputStream d,int max)throws IOException{int n=d.readInt();if(n<0||n>max||n>d.available())throw new IOException("Invalid update field size.");byte[] b=new byte[n];d.readFully(b);return text(b);}
    static BuildPackage parse(InputStream in)throws IOException{return parse(read(in,LIMIT+SIG_MAX+12));}
    static BuildPackage parse(byte[] file)throws IOException{
        byte[] sig=null,all=file;int size=file.length;
        if(size>76&&Arrays.equals(Arrays.copyOfRange(file,size-12,size-4),SIG_MAGIC)){
            int len=java.nio.ByteBuffer.wrap(file,size-4,4).getInt();
            if(len<64||len>SIG_MAX||len>size-12-64)throw new IOException("Invalid update signature block.");
            sig=Arrays.copyOfRange(file,size-12-len,size-12);all=Arrays.copyOf(file,size-12-len);
        }
        if(all.length>LIMIT)throw new IOException("Update file too large.");
        if(all.length<64)throw new IOException("Incomplete update file.");
        byte[] body=Arrays.copyOf(all,all.length-32),sum=hash("SHA-256",body);
        if(!MessageDigest.isEqual(sum,Arrays.copyOfRange(all,body.length,all.length)))throw new IOException("Update file checksum mismatch.");
        try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(body))){
            if(!MAGIC.equals(field(d,64)))throw new IOException("Unsupported GENESIS source update format.");
            String base=field(d,24),target=field(d,24),notes=field(d,8192);
            if(ReleasePolicy.code("v"+target)<=ReleasePolicy.code("v"+base))throw new IOException("Update must increase version.");
            int count=d.readInt();if(count<2||count>120)throw new IOException("Invalid update file count.");
            List<Change> changes=new ArrayList<>();Set<String> seen=new HashSet<>();boolean gradle=false,release=false;
            for(int i=0;i<count;i++){
                String p=field(d,240),old=field(d,40);if(!allowed(p)||!seen.add(p)||(!old.equals("-")&&!oid(old)))throw new IOException("Invalid or unsupported source path in package.");
                int n=d.readInt();if(n< -1||n>FILE_LIMIT||n>d.available()||(n==-1&&old.equals("-")))throw new IOException("Invalid source file size.");
                byte[] data=null;if(n>=0){data=new byte[n];d.readFully(data);}
                if(p.equals("app/build.gradle")){if(data==null||old.equals("-"))throw new IOException("Missing base Android version.");validateGradle(text(data),target);gradle=true;}
                if(p.equals("RELEASE_NOTES.md")){if(data==null||data.length==0)throw new IOException("Missing release notes.");release=true;}
                changes.add(new Change(p,old,data));
            }
            for(String p:seen)for(int i=p.indexOf('/');i>=0;i=p.indexOf('/',i+1))if(seen.contains(p.substring(0,i)))throw new IOException("Conflicting source paths.");
            if(!gradle||!release||d.available()!=0)throw new IOException("Incomplete version update or trailing data.");
            return new BuildPackage(base,target,notes,hex(sum),changes,sig,sig==null?null:all);
        }catch(EOFException e){throw new IOException("Truncated update file.");}
    }
    static void validateGradle(String s,String version)throws IOException{
        long code=ReleasePolicy.code("v"+version);
        Matcher a=Pattern.compile("(?m)^\\s*versionName\\s+'([^']+)'\\s*$").matcher(s),b=Pattern.compile("(?m)^\\s*versionCode\\s+([0-9]+)\\s*$").matcher(s);
        if(!a.find()||!version.equals(a.group(1))||a.find()||!b.find()||!Long.toString(code).equals(b.group(1))||b.find())throw new IOException("Android version metadata does not match package.");
    }
    /** 0 = base matches; 1 = exact proposed changes already present; otherwise fail closed. */
    int compare(Map<String,String> tree)throws IOException{
        boolean baseOk=true,nextOk=true;for(Change c:changes){String actual=tree.getOrDefault(c.path,"-");baseOk&=actual.equals(c.old);nextOk&=actual.equals(c.next);for(int i=c.path.indexOf('/');i>=0;i=c.path.indexOf('/',i+1)){String ancestor=tree.get(c.path.substring(0,i));if(ancestor!=null&&!ancestor.equals("tree"))throw new IOException("Source parent is not a directory.");}}
        if(nextOk)return 1;if(baseOk)return 0;throw new IOException("Repository source differs from this update's expected base. Obtain a matching update file.");
    }
    String summary(){StringBuilder s=new StringBuilder("From "+base+" to "+target+"\n\n"+notes+"\n\n"+changes.size()+" source changes:\n");for(Change c:changes)s.append(c.data==null?"Delete ":c.old.equals("-")?"Add ":"Change ").append(c.path).append('\n');return s.append("\nPackage SHA-256: ").append(digest).toString();}
}
