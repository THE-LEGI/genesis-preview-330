package org.genesis.preview;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.Arrays;
public class ModelStoreTest {
  static int count=0;
  static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;System.out.println("PASS "+name);}
  interface Run {void go()throws Exception;}
  static boolean fails(Run r){try{r.go();return false;}catch(Exception e){return true;}}
  static String install(File d,byte[] a,long size)throws Exception{return ModelStore.install(d,new ByteArrayInputStream(a),size,()->false,f->{});}
  public static void main(String[] args)throws Exception{
    Path temp=Files.createTempDirectory("model-store-test");File d=temp.toFile();
    try{
      byte[] valid=new byte[2048];ByteBuffer.wrap(valid).order(ByteOrder.LITTLE_ENDIAN).put(new byte[]{'G','G','U','F'}).putInt(3).putLong(1).putLong(1);
      check(fails(()->install(d,new byte[100],100)),"invalid magic rejected");
      byte[] bad=valid.clone();bad[4]=1;check(fails(()->install(d,bad,bad.length)),"unsupported version rejected");
      check(fails(()->install(d,valid,ModelStore.MAX_BYTES+1)),"advertised oversized file rejected");
      check(fails(()->install(d,valid,valid.length+10)),"truncated advertised size rejected");
      check(fails(()->ModelStore.install(d,new ByteArrayInputStream(valid),valid.length,()->true,f->{})),"cancelled copy rejected");
      check(fails(()->ModelStore.install(d,new ByteArrayInputStream(valid),valid.length,()->false,f->{throw new IOException("invalid metadata");})),"validator rejects before publish");
      check(!ModelStore.slot(d).exists()&&d.list().length==0,"failure leaves no model or partial file");
      new File(d,"import-stale.part").createNewFile();
      String hash=install(d,valid,valid.length);check(hash.equals(ModelStore.hex(MessageDigest.getInstance("SHA-256").digest(valid))),"copy computes SHA-256");
      check(Arrays.equals(valid,Files.readAllBytes(ModelStore.slot(d).toPath())),"published bytes identical");
      check(d.list().length==1,"stale partial removed");
      check(fails(()->install(d,valid,valid.length)),"existing model cannot be overwritten");
      byte[] replacement=valid.clone();replacement[100]=42;
      check(fails(()->ModelStore.install(d,new ByteArrayInputStream(replacement),replacement.length,()->false,f->{throw new IOException("invalid metadata");},true)),"failed replacement rejected");
      check(Arrays.equals(valid,Files.readAllBytes(ModelStore.slot(d).toPath())),"old model retained after validation failure");
      check(fails(()->ModelStore.install(d,new ByteArrayInputStream(replacement),replacement.length,()->true,f->{},true)),"cancelled replacement rejected");
      check(Arrays.equals(valid,Files.readAllBytes(ModelStore.slot(d).toPath())),"old model retained after cancellation");
      check(fails(()->ModelStore.install(d,new InputStream(){public int read(){return 0;}public int read(byte[] b,int o,int l){return 0;}},-1,()->false,f->{},true)),"stalled header rejected");
      check(fails(()->ModelStore.install(d,new ByteArrayInputStream(replacement),replacement.length+1,()->false,f->{},true)),"truncated replacement rejected");
      check(Arrays.equals(valid,Files.readAllBytes(ModelStore.slot(d).toPath())),"old model retained after truncated copy");
      String next=ModelStore.install(d,new ByteArrayInputStream(replacement),replacement.length,()->false,f->{check(Arrays.equals(valid,Files.readAllBytes(ModelStore.slot(d).toPath())),"old model remains during validation");},true);
      check(next.equals(ModelStore.hex(MessageDigest.getInstance("SHA-256").digest(replacement))),"replacement digest matches");
      check(Arrays.equals(replacement,Files.readAllBytes(ModelStore.slot(d).toPath()))&&d.list().length==1,"validated replacement published; no partial files");
      for(String s:ModelStore.STARTS)Files.write(d.toPath().resolve(s),new byte[9]);
      ModelStore.install(d,new ByteArrayInputStream(valid),valid.length,()->false,f->{},true);
      check(d.list().length==1&&Arrays.equals(valid,Files.readAllBytes(ModelStore.slot(d).toPath())),"Update 78: what the engine kept for the old model goes with it");
      for(String s:ModelStore.STARTS)Files.write(d.toPath().resolve(s),new byte[9]);
      check(ModelStore.remove(d)&&d.list().length==0&&!ModelStore.remove(d),"removing the model removes it as well");
      check(ModelStore.fitsRam(1024,ModelStore.RAM_RESERVE+1024)&&!ModelStore.fitsRam(1025,ModelStore.RAM_RESERVE+1024),"RAM threshold boundary");
      check(!ModelStore.fitsRam(0,Long.MAX_VALUE)&&!ModelStore.fitsRam(1,0),"invalid RAM/model sizes rejected");
      check(!NativeChat.AVAILABLE&&fails(()->NativeChat.ask("local.gguf","Hello",2)),"missing native library fails cleanly on host");
    }finally{for(File f:d.listFiles())f.delete();d.delete();}
    System.out.println(count+" Java checks passed");
  }
}
