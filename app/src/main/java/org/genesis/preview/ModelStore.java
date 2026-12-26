package org.genesis.preview;
import java.io.*;
import java.nio.*;
import java.security.MessageDigest;
import java.util.function.BooleanSupplier;

/** Fixed private model slot, never runs imported files as executables. */
final class ModelStore {
    static final long MAX_BYTES=3L*1024*1024*1024, RESERVE=256L*1024*1024, RAM_RESERVE=768L*1024*1024;
    static final String CHAT="chat", EMBED="embed", GUEST="guest";
    static File slot(File dir){return new File(dir,"local.gguf");}
    /** chat: the conversation model; embed: the optional semantic-memory model (Update 30). Guests (Update 78) are several files with a place of their own: GuestStore. */
    static File slot(File dir,String slot){
        if(CHAT.equals(slot))return slot(dir);
        if(EMBED.equals(slot))return new File(dir,"embed.gguf");
        throw new IllegalArgumentException("Unknown model slot.");
    }
    /** Update 78: the files in which the engine keeps what it read of the fixed beginning of the chat (native_chat.cpp, StartFile). They belong to one
     *  chat model and go with it. */
    static final String[] STARTS={"start-keys.state","start-both.state","start-wide.state"};
    private static void dropStarts(File dir){for(String n:STARTS)new File(dir,n).delete();}
    /** Removes the chat model and what the engine kept for it. False when the model file could not be deleted. */
    static synchronized boolean remove(File dir){dropStarts(dir);return slot(dir).delete();}
    /** Update 78: what is there of a model that is being loaded. Every model has a file of its own, so half of one is never taken for the beginning of another. */
    static File downloadPart(File dir,String id){if(!id.matches("[a-z0-9][a-z0-9._-]{0,60}"))throw new IllegalArgumentException("Unknown model.");return new File(dir,"download-"+id+".part");}
    static boolean fitsRam(long model,long available){return model>0 && available>RAM_RESERVE && model<=available-RAM_RESERVE;}
    static void validateHeader(byte[] h)throws IOException{
        if(h.length!=24 || h[0]!='G'||h[1]!='G'||h[2]!='U'||h[3]!='F')throw new IOException("Not a GGUF file.");
        ByteBuffer b=ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        int v=b.getInt(4);long tensors=b.getLong(8),kv=b.getLong(16);
        if((v!=2&&v!=3)||tensors<=0||tensors>200000||kv<=0||kv>200000)throw new IOException("Unsupported GGUF header.");
    }
    /** The same for a file. */
    static void checkHeader(File f)throws IOException{
        byte[] header=new byte[24];
        try(InputStream in=new FileInputStream(f)){int pos=0;while(pos<24){int n=in.read(header,pos,24-pos);if(n<0)throw new EOFException("Incomplete model header.");pos+=n;}}
        validateHeader(header);
    }
    /** SHA-256 of a whole file. */
    static String sha256(File f,BooleanSupplier cancelled)throws IOException{
        MessageDigest digest;try{digest=MessageDigest.getInstance("SHA-256");}catch(java.security.GeneralSecurityException e){throw new IOException("SHA-256 unavailable.");}
        try(InputStream in=new FileInputStream(f)){byte[] buf=new byte[1<<20];int n;while((n=in.read(buf))!=-1){if(cancelled.getAsBoolean())throw new IOException("Cancelled.");digest.update(buf,0,n);}}
        return hex(digest.digest());
    }
    static String hex(byte[] bytes){StringBuilder b=new StringBuilder();for(byte v:bytes)b.append(String.format(java.util.Locale.ROOT,"%02x",v&255));return b.toString();}
    interface Validator { void validate(File file)throws Exception; }
    static synchronized String install(File dir,InputStream in,long advertised,BooleanSupplier cancelled,Validator validator)throws Exception{
        return install(dir,in,advertised,cancelled,validator,false);
    }
    static synchronized String install(File dir,InputStream in,long advertised,BooleanSupplier cancelled,Validator validator,boolean replace)throws Exception{
        return install(dir,CHAT,in,advertised,cancelled,validator,replace);
    }
    static synchronized String install(File dir,String slotName,InputStream in,long advertised,BooleanSupplier cancelled,Validator validator,boolean replace)throws Exception{
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create model folder.");
        File target=slot(dir,slotName);
        if(target.exists()&&(!replace||!target.isFile()||!target.getCanonicalFile().equals(new File(dir.getCanonicalFile(),target.getName()))))throw new IOException("Existing model cannot be replaced.");
        if(advertised>MAX_BYTES || (advertised>0 && advertised>dir.getUsableSpace()-RESERVE))throw new IOException("Model is too large or storage is insufficient.");
        File[] stale=dir.listFiles((d,n)->n.startsWith("import-")&&n.endsWith(".part"));
        if(stale!=null)for(File f:stale)if(f.isFile())f.delete();
        File tmp=File.createTempFile("import-",".part",dir);
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            byte[] header=new byte[24];int pos=0,stuck=0;
            while(pos<header.length){if(cancelled.getAsBoolean())throw new IOException("Import cancelled.");int got=in.read(header,pos,header.length-pos);if(got<0)throw new EOFException("Incomplete model header.");if(got==0){if(++stuck>=8)throw new IOException("Model stream stalled.");}else{pos+=got;stuck=0;}}validateHeader(header);
            long total=header.length;byte[] buf=new byte[256*1024];
            try(FileOutputStream out=new FileOutputStream(tmp)){
                out.write(header);digest.update(header);int n,stalls=0;
                while((n=in.read(buf))!=-1){
                    if(cancelled.getAsBoolean())throw new IOException("Import cancelled.");
                    if(n==0){if(++stalls>=8)throw new IOException("Model stream stalled.");continue;}stalls=0;total+=n;
                    if(total>MAX_BYTES||dir.getUsableSpace()<RESERVE+n)throw new IOException("Model is too large or storage is insufficient.");
                    out.write(buf,0,n);digest.update(buf,0,n);
                }
                if(total<1024 || (advertised>=0 && total!=advertised))throw new IOException("Incomplete model file.");
                out.getFD().sync();
            }
            if(cancelled.getAsBoolean())throw new IOException("Import cancelled.");
            validator.validate(tmp);
            if(cancelled.getAsBoolean())throw new IOException("Import cancelled.");
            if((!replace&&target.exists())||!tmp.renameTo(target))throw new IOException("Could not publish model.");
            if(CHAT.equals(slotName))dropStarts(dir);
            return hex(digest.digest());
        }finally{if(tmp.exists())tmp.delete();}
    }
    /** Publish a fully downloaded and checksum-verified file into a slot (same folder, atomic rename). */
    static synchronized void publish(File dir,String slotName,File part,BooleanSupplier cancelled,Validator validator,boolean replace)throws Exception{
        File target=slot(dir,slotName);
        if(!part.isFile()||!part.getCanonicalFile().getParentFile().equals(dir.getCanonicalFile()))throw new IOException("Download is not in the model folder.");
        if(part.length()<1024||part.length()>MAX_BYTES)throw new IOException("Model size is not supported.");
        checkHeader(part);
        if(target.exists()&&(!replace||!target.isFile()))throw new IOException("Existing model cannot be replaced.");
        if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
        validator.validate(part);
        if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
        if((!replace&&target.exists())||!part.renameTo(target))throw new IOException("Could not publish model.");
        if(CHAT.equals(slotName))dropStarts(dir);
    }
    private ModelStore(){}
}
