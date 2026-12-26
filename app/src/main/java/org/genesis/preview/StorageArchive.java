package org.genesis.preview;

import android.content.Context;
import android.content.ContentResolver;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Dedicated user-selected local removable folder; no broad permission, credentials or automatic uploads. Update 78: her newest copies go there too, because such a folder stays when the app is uninstalled. */
final class StorageArchive {
    private static final String PROVIDER="com.android.externalstorage.documents";
    private static final String PREF="genesis-storage-v1", KEY="tree";
    private static final int FLAGS=android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private static String volumeId(Uri tree)throws IOException{
        if(tree==null||!"content".equals(tree.getScheme())||!PROVIDER.equals(tree.getAuthority())||!DocumentsContract.isTreeUri(tree))throw new IOException("Select a dedicated local SD-card folder, not a cloud provider.");
        String id=DocumentsContract.getTreeDocumentId(tree);int i=id.indexOf(':');String volume=i>0?id.substring(0,i):"";
        if(!StoragePolicy.folderId(id,volume)||"primary".equalsIgnoreCase(volume)||"home".equalsIgnoreCase(volume))throw new IOException("Select a subfolder on removable storage, not its root or Android folder.");return volume;
    }
    private static File volumePath(Context c,String volume)throws IOException{
        StorageManager sm=(StorageManager)c.getSystemService(Context.STORAGE_SERVICE);
        for(File f:c.getExternalFilesDirs(null)){
            if(f==null)continue;StorageVolume v=sm==null?null:sm.getStorageVolume(f);
            if(v!=null&&v.isRemovable()&&volume.equalsIgnoreCase(v.getUuid())&&Environment.MEDIA_MOUNTED.equals(v.getState())&&f.isDirectory())return f;
        }
        throw new IOException("Removable storage is missing, read-only or unavailable. Reinsert the card and retry.");
    }
    private static Uri root(Uri tree){return DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));}
    private static void validate(Context c,Uri tree,boolean persisted)throws IOException{
        volumePath(c,volumeId(tree));ContentResolver cr=c.getContentResolver();
        if(persisted){boolean found=false;for(UriPermission p:cr.getPersistedUriPermissions())if(tree.equals(p.getUri())&&p.isReadPermission()&&p.isWritePermission())found=true;if(!found)throw new IOException("Folder permission lost. Choose the SD-card folder again.");}
        try(Cursor cur=cr.query(root(tree),new String[]{DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_FLAGS},null,null,null)){
            if(cur==null||!cur.moveToFirst()||!DocumentsContract.Document.MIME_TYPE_DIR.equals(cur.getString(0))||(cur.getInt(1)&DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE)==0)throw new IOException("Folder is not writable. Choose a different SD-card folder.");
        }
    }
    /** The owner has chosen a folder. Whether it can be reached right now, {@link #trouble} says. */
    static boolean chosen(Context c){return !c.getSharedPreferences(PREF,0).getString(KEY,"").isEmpty();}
    /** The folder the way the owner knows it, for example "Backups/Gen"; empty when none was chosen. */
    static String name(Context c){
        String saved=c.getSharedPreferences(PREF,0).getString(KEY,"");if(saved.isEmpty())return "";
        try{String id=DocumentsContract.getTreeDocumentId(Uri.parse(saved));return id.substring(id.indexOf(':')+1);}catch(RuntimeException e){return "";}
    }
    /** Why the chosen folder cannot be used right now; empty when all is well or none was chosen. */
    static String trouble(Context c){if(!chosen(c))return "";try{selected(c);return "";}catch(IOException|RuntimeException e){return e instanceof IOException&&e.getMessage()!=null?e.getMessage():"Folder permission lost. Choose the SD-card folder again.";}}
    static Uri selected(Context c)throws IOException{
        String saved=c.getSharedPreferences(PREF,0).getString(KEY,"");if(saved.isEmpty())throw new IOException("No SD-card folder selected. Choose a dedicated folder first.");
        Uri tree=Uri.parse(saved);validate(c,tree,true);return tree;
    }
    static void select(Context c,Uri tree,int granted)throws IOException{
        if((granted&FLAGS)!=FLAGS)throw new IOException("Read and write folder permission required.");validate(c,tree,false);
        ContentResolver cr=c.getContentResolver();String old=c.getSharedPreferences(PREF,0).getString(KEY,"");
        cr.takePersistableUriPermission(tree,FLAGS);
        try{validate(c,tree,true);if(!c.getSharedPreferences(PREF,0).edit().putString(KEY,tree.toString()).commit())throw new IOException("Could not save folder selection.");}
        catch(IOException|RuntimeException e){if(!old.equals(tree.toString()))try{cr.releasePersistableUriPermission(tree,FLAGS);}catch(RuntimeException ignored){}throw e;}
        if(!old.isEmpty()&&!old.equals(tree.toString()))try{cr.releasePersistableUriPermission(Uri.parse(old),FLAGS);}catch(RuntimeException ignored){}
    }
    static void disconnect(Context c)throws IOException{
        String old=c.getSharedPreferences(PREF,0).getString(KEY,"");if(!old.isEmpty())try{c.getContentResolver().releasePersistableUriPermission(Uri.parse(old),FLAGS);}catch(SecurityException ignored){}
        if(!c.getSharedPreferences(PREF,0).edit().remove(KEY).commit())throw new IOException("Could not clear folder selection.");
    }
    static String report(Context c){
        StringBuilder text=new StringBuilder("Internal app storage: "+gb(c.getFilesDir().getUsableSpace())+" free.\nActive vault and inference model stay internal.");
        StorageManager sm=(StorageManager)c.getSystemService(Context.STORAGE_SERVICE);int n=0;
        for(File f:c.getExternalFilesDirs(null))try{if(f==null)continue;StorageVolume v=sm==null?null:sm.getStorageVolume(f);if(v==null||!v.isRemovable())continue;n++;StatFs stat=new StatFs(f.getAbsolutePath());text.append("\nRemovable volume ").append(n).append(": ").append(gb(stat.getAvailableBytes())).append(" free / ").append(gb(stat.getTotalBytes())).append(" total · ").append(v.getState());}catch(RuntimeException ignored){}
        if(n==0)text.append("\nNo accessible removable volume detected.");
        try{Uri tree=selected(c);text.append("\nSelected archive folder: ").append(DocumentsContract.getTreeDocumentId(tree)).append("\nReserve: 512 MiB. No uploads. I delete only my own older copies there.");}catch(IOException|RuntimeException e){text.append("\nArchive folder not ready. Choose or reconnect it.");}
        return text.toString();
    }
    static String inventory(Context c,BooleanSupplier cancelled)throws IOException{
        Uri tree=selected(c);ContentResolver cr=c.getContentResolver();Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        StringBuilder text=new StringBuilder("Selected SD archive · direct children only (not a content integrity check).\n");
        int files=0,partial=0,folders=0,unknown=0,seen=0;long bytes=0;
        try(Cursor cur=cr.query(children,new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE},null,null,null)){
            if(cur==null)throw new IOException("Archive listing unavailable.");
            while(seen<500&&cur.moveToNext()){
                if(cancelled.getAsBoolean())throw new IOException("Archive listing cancelled.");seen++;
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(cur.getString(1))){folders++;continue;}
                files++;String name=cur.getString(0);if(name!=null&&name.endsWith(".part"))partial++;
                long size=cur.isNull(2)?-1:cur.getLong(2);if(size<0||Long.MAX_VALUE-bytes<size)unknown++;else bytes+=size;
                if(files<=40)text.append("\n").append(StoragePolicy.safeName(name)).append(" · ").append(size<0?"unknown size":gb(size)).append(name!=null&&name.endsWith(".part")?" · incomplete":"");
            }
        }
        return "Files inspected: "+files+" · folders: "+folders+" · known size: "+gb(bytes)+" · unknown sizes: "+unknown+" · partial files: "+partial+(seen==500?" · listing capped at 500 entries":"")+"\n"+text+(files>40?"\nOnly first 40 filenames shown.":"");
    }
    private static String gb(long bytes){return String.format(java.util.Locale.ROOT,"%.2f GB",bytes/1_000_000_000.0);}
    static String displayName(Context c,Uri source){try(Cursor cur=c.getContentResolver().query(source,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(cur!=null&&cur.moveToFirst()&&!cur.isNull(0))return StoragePolicy.safeName(cur.getString(0));}catch(RuntimeException ignored){}return "resource";}
    static long size(Context c,Uri source){try(Cursor cur=c.getContentResolver().query(source,new String[]{OpenableColumns.SIZE},null,null,null)){if(cur!=null&&cur.moveToFirst()&&!cur.isNull(0))return cur.getLong(0);}catch(RuntimeException ignored){}return -1;}
    static String archive(Context c,InputStream source,long size,String name,boolean vault,BooleanSupplier cancelled)throws IOException{
        String token=UUID.randomUUID().toString().substring(0,8);
        return put(c,source,size,vault?StoragePolicy.VAULT_LIMIT:StoragePolicy.RESOURCE_LIMIT,cancelled,w->"GENESIS-"+token+"-"+w.digest.substring(0,16)+(vault?".gvault":"-"+StoragePolicy.safeName(name)));
    }
    /** Update 78: the newest copy of her memory also goes into the owner's folder. The {@code keep} newest copies of hers stay there; other files are never touched. */
    static void keep(Context c,File copy,int keep,BooleanSupplier cancelled)throws IOException{
        if(!StoragePolicy.ownCopy(copy.getName()))throw new IOException("File unavailable.");
        if(!names(c).containsKey(copy.getName()))try(InputStream in=new FileInputStream(copy)){put(c,in,copy.length(),StoragePolicy.VAULT_LIMIT,cancelled,w->copy.getName());}
        java.util.Map<String,Uri> there=names(c);for(String old:StoragePolicy.older(there.keySet(),keep))try{DocumentsContract.deleteDocument(c.getContentResolver(),there.get(old));}catch(IOException|RuntimeException ignored){/* the next copy tries again */}
    }
    /** The files that lie directly in the chosen folder. */
    private static java.util.Map<String,Uri> names(Context c)throws IOException{
        Uri tree=selected(c);java.util.Map<String,Uri> all=new java.util.LinkedHashMap<>();
        try(Cursor cur=c.getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree)),new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_DOCUMENT_ID},null,null,null)){
            while(cur!=null&&cur.moveToNext())if(!cur.isNull(0)&&!cur.isNull(1))all.put(cur.getString(0),DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(1)));
        }
        return all;
    }
    /** Writes one file into the chosen folder, reads it back twice and gives it its last name only then. Returns that name, the size and the checksum. */
    private static String put(Context c,InputStream source,long size,long limit,BooleanSupplier cancelled,java.util.function.Function<StoragePolicy.Result,String> name)throws IOException{
        Uri tree=selected(c);File volume=volumePath(c,volumeId(tree));ContentResolver cr=c.getContentResolver();
        long free=new StatFs(volume.getAbsolutePath()).getAvailableBytes();if(free<=StoragePolicy.RESERVE||(size>=0&&!StoragePolicy.fits(size,free,limit)))throw new IOException("Insufficient space, empty file or file too large.");
        if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
        Uri part=DocumentsContract.createDocument(cr,root(tree),"application/octet-stream","GENESIS-"+UUID.randomUUID()+".part");if(part==null)throw new IOException("Cannot create archive file.");
        Uri current=part;boolean published=false;
        try{
            StoragePolicy.Result written;
            try(OutputStream out=cr.openOutputStream(part,"w")){if(out==null)throw new IOException("Cannot write archive.");written=StoragePolicy.transfer(source,out,limit,cancelled,()->{try{return new StatFs(volume.getAbsolutePath()).getAvailableBytes()>StoragePolicy.RESERVE+8L*1024*1024;}catch(RuntimeException e){return false;}});}
            if(size>=0&&size!=written.size)throw new IOException("Source size changed during transfer.");
            try(InputStream check=cr.openInputStream(part)){StoragePolicy.Result read=StoragePolicy.transfer(check,null,written.size,cancelled,()->true);if(!written.matches(read))throw new IOException("Archive verification failed.");}
            if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
            if(new StatFs(volume.getAbsolutePath()).getAvailableBytes()<StoragePolicy.RESERVE)throw new IOException("Storage reserve reached.");
            // Avoid extension collisions and distinguish partial transfers. Original never moved.
            String last=name.apply(written);Uri renamed=DocumentsContract.renameDocument(cr,part,last);if(renamed==null)throw new IOException("Archive finalization unavailable.");current=renamed;
            try(InputStream check=cr.openInputStream(renamed)){if(!written.matches(StoragePolicy.transfer(check,null,written.size,cancelled,()->true)))throw new IOException("Final archive verification failed.");}
            published=true;return last+"\nBytes: "+written.size+"\nSHA-256: "+written.digest;
        }finally{if(!published)try{DocumentsContract.deleteDocument(cr,current);}catch(Exception ignored){}}
    }
}
