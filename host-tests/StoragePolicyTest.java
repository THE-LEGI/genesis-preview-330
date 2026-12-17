package org.genesis.preview;
import java.io.*;
import java.util.Arrays;
public class StoragePolicyTest {
 static int n;
 static void ok(boolean b){if(!b)throw new AssertionError("check "+(n+1));n++;}
 interface Attempt{void run()throws Exception;}
 static void rejects(Attempt a)throws Exception{boolean failed=false;try{a.run();}catch(IOException e){failed=true;}ok(failed);}
 public static void main(String[] args)throws Exception{
  long r=StoragePolicy.RESERVE,l=StoragePolicy.RESOURCE_LIMIT;
  ok(StoragePolicy.fits(l,l+r,l));ok(!StoragePolicy.fits(l,l+r-1,l));ok(!StoragePolicy.fits(l+1,Long.MAX_VALUE,l));ok(!StoragePolicy.fits(0,Long.MAX_VALUE,l));ok(!StoragePolicy.fits(1,r,l));ok(!StoragePolicy.fits(1,-1,l));
  ok(StoragePolicy.folderId("AB12-3456:GENESIS","AB12-3456"));ok(StoragePolicy.folderId("AB12-3456:GENESIS/backup","ab12-3456"));
  for(String id:new String[]{"AB12-3456:","AB12-3456:../test","AB12-3456:a/./b","AB12-3456:Android/data","AB12-3456:a//b","AB12-3456:a/","AB12-3456:a\\b","AB12-3456:a:b","primary:GENESIS","AB12-3456:\n","AB12-3456:/root","AB12-3456:Android"})ok(!StoragePolicy.folderId(id,"AB12-3456"));
  ok(StoragePolicy.safeName("../file.gguf").equals("file.gguf"));ok(StoragePolicy.safeName(null).equals("resource"));ok(StoragePolicy.safeName("a".repeat(100)).length()==80);ok(StoragePolicy.safeName("a/b\\c").equals("a_b_c"));
  byte[] a="abc".getBytes(java.nio.charset.StandardCharsets.UTF_8);ByteArrayOutputStream out=new ByteArrayOutputStream();
  StoragePolicy.Result h=StoragePolicy.transfer(new ByteArrayInputStream(a),out,3,()->false,()->true);
  ok(h.size==3&&h.digest.equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));ok(Arrays.equals(a,out.toByteArray()));
  ok(h.matches(StoragePolicy.transfer(new ByteArrayInputStream(a),null,3,()->false,()->true)));
  ok(!h.matches(StoragePolicy.transfer(new ByteArrayInputStream(new byte[]{1,2,3}),null,3,()->false,()->true)));
  rejects(()->StoragePolicy.transfer(new ByteArrayInputStream(a),null,2,()->false,()->true));rejects(()->StoragePolicy.transfer(new ByteArrayInputStream(a),null,3,()->true,()->true));rejects(()->StoragePolicy.transfer(new ByteArrayInputStream(a),null,3,()->false,()->false));rejects(()->StoragePolicy.transfer(new ByteArrayInputStream(new byte[0]),null,3,()->false,()->true));rejects(()->StoragePolicy.transfer(null,null,3,()->false,()->true));
  InputStream stall=new InputStream(){public int read(){return 0;}public int read(byte[] b){return 0;}};rejects(()->StoragePolicy.transfer(stall,null,3,()->false,()->true));
  byte[] chunk=new byte[9*1024*1024];int[] calls={0};rejects(()->StoragePolicy.transfer(new ByteArrayInputStream(chunk),null,chunk.length,()->false,()->++calls[0]<2));ok(calls[0]==2);
  rejects(()->StoragePolicy.transfer(new ByteArrayInputStream(a),new OutputStream(){public void write(int b)throws IOException{throw new IOException("disk removed");}},3,()->false,()->true));
  System.out.println(n+" storage policy checks passed");
 }
}
