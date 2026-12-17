package org.genesis.preview;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class UpdateFilesTest {
    static int checks;
    static void yes(boolean condition,String name){if(!condition)throw new AssertionError(name);checks++;}
    interface Job{void run()throws Exception;}
    static void fails(Job j,String name)throws Exception{try{j.run();throw new AssertionError(name);}catch(IOException expected){checks++;}}
    static byte[] zip(Map<String,byte[]> entries)throws Exception{ByteArrayOutputStream data=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(data)){for(var e:entries.entrySet()){z.putNextEntry(new ZipEntry(e.getKey()));z.write(e.getValue());z.closeEntry();}}return data.toByteArray();}
    static File stage(byte[] data,File dir)throws Exception{return UpdateFiles.stage(new ByteArrayInputStream(data),dir,()->false);}
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("genesis-update-test").toFile();
        try{
            byte[] apk=zip(Map.of("AndroidManifest.xml",new byte[]{1,2},"classes.dex",new byte[]{3,4}));
            File raw=stage(apk,dir);yes(Arrays.equals(apk,Files.readAllBytes(raw.toPath())),"raw unchanged");yes(raw.getName().matches(UpdateFiles.APK_PATTERN),"private name");
            String hash=UpdateFiles.digest(raw);yes(hash.matches("[a-f0-9]{64}"),"sha format");
            File extracted=stage(zip(Map.of("GENESIS.apk",apk,"SHA256SUMS.txt",(hash+"  GENESIS.apk\n").getBytes())),dir);yes(Arrays.equals(apk,Files.readAllBytes(extracted.toPath())),"zip exact");
            yes(Arrays.equals(apk,Files.readAllBytes(stage(zip(Map.of("GENESIS.apk",apk)),dir).toPath())),"zip without checksum");
            fails(()->stage(zip(Map.of("GENESIS.apk",apk,"SHA256SUMS.txt",("0".repeat(64)+"  GENESIS.apk\n").getBytes())),dir),"checksum mismatch");
            fails(()->stage(zip(Map.of("GENESIS.apk",apk,"SHA256SUMS.txt",(hash+"  other.apk\n").getBytes())),dir),"checksum entry missing");
            fails(()->stage(zip(Map.of("a.apk",apk,"b.apk",apk)),dir),"multiple apks");
            fails(()->stage(zip(Map.of("../x.apk",apk)),dir),"traversal");
            fails(()->stage(zip(Map.of("docs/a.apk",apk)),dir),"nested path");
            fails(()->stage(zip(Map.of("a.apk",new byte[]{1})),dir),"invalid apk");
            fails(()->stage(new byte[]{1,2,3},dir),"invalid zip");
            fails(()->stage(new byte[0],dir),"empty");
            fails(()->UpdateFiles.stage(new ByteArrayInputStream(apk),dir,()->true),"cancelled");
            File small=new File(dir,"limit-test");fails(()->UpdateFiles.copy(new ByteArrayInputStream(new byte[8]),small,4,()->false),"bounded copy");small.delete();
            Set<String> a=Set.of("signerA"),b=Set.of("signerB");
            yes(UpdateFiles.identityError("genesis","genesis",33005,33006,a,a)==null,"valid upgrade");
            yes(UpdateFiles.identityError("genesis","other",33005,33006,a,a)!=null,"wrong package");
            yes(UpdateFiles.identityError("genesis","genesis",33005,33005,a,a)!=null,"same version");
            yes(UpdateFiles.identityError("genesis","genesis",33005,33004,a,a)!=null,"downgrade");
            yes(UpdateFiles.identityError("genesis","genesis",33005,33006,a,b)!=null,"wrong signer");
            yes(UpdateFiles.identityError("genesis","genesis",33005,33006,a,Set.of())!=null,"unsigned");
            yes(UpdateFiles.identityError("genesis","genesis",33005,33006,a,Set.of("signerA","signerB"))!=null,"extra signer");
            yes(Arrays.stream(dir.listFiles()).noneMatch(f->f.getName().endsWith(".part")),"no staging leaks");
            yes(UpdateFiles.privateApk(dir,raw.getName()).equals(raw),"only staged regular APK shared");
            fails(()->UpdateFiles.privateApk(dir,"../outside.apk"),"invalid share path");
            fails(()->UpdateFiles.privateApk(dir,"update-missing.apk"),"missing share target");
            File link=new File(dir,"update-link.apk");Files.createSymbolicLink(link.toPath(),raw.toPath());
            try{fails(()->UpdateFiles.privateApk(dir,link.getName()),"symlink share denied");}finally{link.delete();}
            fails(()->UpdateFiles.stage(new InputStream(){public int read(){return 0;}public int read(byte[] b,int off,int len){return 0;}},dir,()->false),"non-progressing input rejected");
            // Construct a duplicate-name archive by renaming equal-length names in both ZIP headers.
            byte[] ambiguous=zip(Map.of("a.apk",apk,"b.apk",apk));
            for(int i=0;i<ambiguous.length-4;i++)if(ambiguous[i]=='b'&&ambiguous[i+1]=='.'&&ambiguous[i+2]=='a'&&ambiguous[i+3]=='p'&&ambiguous[i+4]=='k')ambiguous[i]='a';
            fails(()->stage(ambiguous,dir),"duplicate artifact name rejected");
            byte[] duplicateDex=zip(Map.of("AndroidManifest.xml",new byte[]{1},"classes.dex",new byte[]{2},"classez.dex",new byte[]{3}));
            for(int i=0;i<duplicateDex.length-10;i++)if(new String(duplicateDex,i,11,java.nio.charset.StandardCharsets.US_ASCII).equals("classez.dex"))duplicateDex[i+6]='s';
            fails(()->stage(duplicateDex,dir),"duplicate primary DEX rejected");
            int before=dir.listFiles().length;yes(before==3,"rejected files removed");
            UpdateFiles.cleanup(dir,true);yes(dir.listFiles().length==0,"cleanup");
            System.out.println("UpdateFiles: "+checks+" checks passed");
        }finally{for(File f:dir.listFiles())f.delete();dir.delete();}
    }
}
