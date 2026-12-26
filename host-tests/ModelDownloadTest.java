package org.genesis.preview;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.concurrent.atomic.*;
public class ModelDownloadTest {
  static int count=0;
  static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;System.out.println("PASS "+name);}
  interface Run {void go()throws Exception;}
  static String failure(Run r){try{r.go();return null;}catch(Exception e){return String.valueOf(e.getMessage());}}
  public static void main(String[] args)throws Exception{
    check(ModelDownload.allowedStart(URI.create("https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/abc/Qwen3-4B-Q4_K_M.gguf")),"Hugging Face resolve URL allowed");
    check(!ModelDownload.allowedStart(URI.create("http://huggingface.co/a/resolve/b/c.gguf"))&&!ModelDownload.allowedStart(URI.create("https://evil.example/a/resolve/b/c.gguf"))&&!ModelDownload.allowedStart(URI.create("https://user@huggingface.co/a/resolve/b/c.gguf"))&&!ModelDownload.allowedStart(URI.create("https://huggingface.co/a/blob/b/c.gguf"))&&!ModelDownload.allowedStart(URI.create("https://huggingface.co:8443/a/resolve/b/c.gguf")),"other start URLs refused");
    check(ModelDownload.allowedRedirect(URI.create("https://cas-bridge.xethub.hf.co/x?sig=1"))&&ModelDownload.allowedRedirect(URI.create("https://cdn-lfs-us-1.hf.co/repos/x"))&&ModelDownload.allowedRedirect(URI.create("https://cdn-lfs.huggingface.co/x")),"Hugging Face CDN redirects allowed");
    check(!ModelDownload.allowedRedirect(URI.create("https://evilhf.co/x"))&&!ModelDownload.allowedRedirect(URI.create("http://cdn-lfs.hf.co/x"))&&!ModelDownload.allowedRedirect(URI.create("https://hf.co.evil.example/x")),"look-alike redirects refused");
    check(ModelDownload.contentRangeStart("bytes 100-1999/2000",100,2000)==100&&ModelDownload.contentRangeStart("bytes 100-1998/2000",100,2000)==-1&&ModelDownload.contentRangeStart("bytes 0-1999/2000",100,2000)==-1&&ModelDownload.contentRangeStart("bytes */2000",100,2000)==-1&&ModelDownload.contentRangeStart(null,1,2)==-1,"content range parsing strict");
    byte[] model=new byte[3*1024*1024+17];new java.util.Random(30).nextBytes(model);
    String sha=ModelStore.hex(MessageDigest.getInstance("SHA-256").digest(model));
    AtomicBoolean ignoreRange=new AtomicBoolean(false);AtomicInteger requests=new AtomicInteger();AtomicReference<String> lastRange=new AtomicReference<>();
    AtomicInteger cutAfter=new AtomicInteger(-1);
    HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
    server.createContext("/m",ex->{requests.incrementAndGet();String range=ex.getRequestHeaders().getFirst("Range");lastRange.set(range);
      int from=0;if(range!=null&&!ignoreRange.get())from=Integer.parseInt(range.substring(6,range.length()-1));
      if(from>=model.length){ex.sendResponseHeaders(416,-1);ex.close();return;}
      int limit=cutAfter.get();boolean cut=limit>0;   // a cut connection ends the body early (chunked, no length)
      if(from>0){ex.getResponseHeaders().set("Content-Range","bytes "+from+"-"+(model.length-1)+"/"+model.length);ex.sendResponseHeaders(206,cut?0:model.length-from);}
      else ex.sendResponseHeaders(200,cut?0:model.length);
      try(OutputStream o=ex.getResponseBody()){int end=cut?Math.min(model.length,from+limit):model.length;o.write(model,from,end-from);}catch(IOException ignored){}
    });
    server.start();
    try{
      URI url=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/m");
      ModelDownload.Opener plain=(u,from)->{HttpURLConnection h=(HttpURLConnection)u.toURL().openConnection(Proxy.NO_PROXY);h.setReadTimeout(5000);if(from>0)h.setRequestProperty("Range","bytes="+from+"-");return h;};
      Path dir=Files.createTempDirectory("model-download-test");File part=dir.resolve("download-chat.part").toFile();
      long[] reported={0};
      String got=ModelDownload.fetch(plain,url,part,model.length,sha,()->false,(d,t)->reported[0]=d);
      check(got.equals(sha)&&part.length()==model.length&&reported[0]==model.length,"full download verified");
      byte[] half=java.util.Arrays.copyOf(model,1234567);Files.write(part.toPath(),half);requests.set(0);
      check(ModelDownload.fetch(plain,url,part,model.length,sha,()->false,null).equals(sha)&&"bytes=1234567-".equals(lastRange.get())&&requests.get()==1,"partial download resumes with a range request");
      check(java.util.Arrays.equals(Files.readAllBytes(part.toPath()),model),"resumed file identical");
      Files.write(part.toPath(),half);ignoreRange.set(true);
      check(ModelDownload.fetch(plain,url,part,model.length,sha,()->false,null).equals(sha),"server without range support restarts cleanly");
      ignoreRange.set(false);
      Files.write(part.toPath(),model);requests.set(0);
      check(ModelDownload.fetch(plain,url,part,model.length,sha,()->false,null).equals(sha)&&requests.get()==0,"complete file verified without network");
      byte[] wrong=model.clone();wrong[5]^=1;Files.write(part.toPath(),wrong);
      String e=failure(()->ModelDownload.fetch(plain,url,part,model.length,sha,()->false,null));
      check(e!=null&&e.contains("Checksum")&&!part.exists(),"corrupt data discarded");
      part.delete();
      e=failure(()->ModelDownload.fetch(plain,url,part,model.length,"0".repeat(64),()->false,null));
      check(e!=null&&e.contains("Checksum")&&!part.exists(),"wrong checksum discarded");
      e=failure(()->ModelDownload.fetch(plain,url,part,model.length+5,sha,()->false,null));
      check(e!=null&&e.contains("size")&&!part.exists(),"size mismatch refused");
      Files.write(part.toPath(),java.util.Arrays.copyOf(model,model.length+10));
      check(ModelDownload.fetch(plain,url,part,model.length,sha,()->false,null).equals(sha),"oversized partial file replaced");
      part.delete();cutAfter.set(1000000);
      e=failure(()->ModelDownload.fetch(plain,url,part,model.length,sha,()->false,null));
      check(e!=null&&part.isFile()&&part.length()>0&&part.length()<model.length,"interrupted transfer keeps its progress");
      cutAfter.set(-1);
      check(ModelDownload.fetch(plain,url,part,model.length,sha,()->false,null).equals(sha),"interrupted transfer completes later");
      part.delete();AtomicInteger polls=new AtomicInteger();
      e=failure(()->ModelDownload.fetch(plain,url,part,model.length,sha,()->polls.incrementAndGet()>3,null));
      check(e!=null&&e.contains("paused"),"stop pauses the download");
      check(failure(()->ModelDownload.fetch(plain,url,part,model.length,"ABC",()->false,null))!=null&&failure(()->ModelDownload.fetch(plain,url,part,10,sha,()->false,null))!=null,"invalid catalog entries refused");
      // Update 78: a load that nobody watches waits and goes on by itself
      final java.util.List<Integer> rests=new java.util.ArrayList<>();final AtomicInteger shutFor=new AtomicInteger();final AtomicBoolean stop=new AtomicBoolean();
      ModelDownload.Way way=new ModelDownload.Way(){public boolean stopped(){return stop.get();}public boolean closed(){return shutFor.get()>0&&shutFor.decrementAndGet()>=0;}public void rest(int seconds){rests.add(seconds);}};
      part.delete();requests.set(0);cutAfter.set(1000000);
      check(ModelDownload.patiently(way,plain,url,part,model.length,sha,ModelStore.MAX_BYTES,null).equals(sha)&&requests.get()==4&&rests.equals(java.util.List.of(0,6)),"a line that breaks off three times: it goes on where it was, and after progress it does not wait longer and longer "+rests);
      cutAfter.set(-1);part.delete();rests.clear();shutFor.set(2);
      check(ModelDownload.patiently(way,plain,url,part,model.length,sha,ModelStore.MAX_BYTES,null).equals(sha)&&rests.size()>=2&&rests.stream().allMatch(x->x==0),"while the way is closed it only waits; that is no failed try "+rests);
      part.delete();rests.clear();final ModelDownload.Opener dead=(u,from)->{throw new ModelDownload.Broken("nobody there");};
      e=failure(()->ModelDownload.patiently(way,dead,url,part,model.length,sha,ModelStore.MAX_BYTES,null));
      check(e!=null&&rests.equals(java.util.List.of(0,6,12,24,48,60,60)),"tries that bring nothing come slower and end after six "+rests);
      part.delete();rests.clear();e=failure(()->ModelDownload.patiently(way,plain,url,part,model.length,"0".repeat(64),ModelStore.MAX_BYTES,null));
      check(e!=null&&e.contains("Checksum")&&rests.size()==1&&!part.exists(),"a wrong file is not loaded again and again");
      part.delete();stop.set(true);rests.clear();e=failure(()->ModelDownload.patiently(way,plain,url,part,model.length,sha,ModelStore.MAX_BYTES,null));
      check(e!=null&&e.contains("paused")&&rests.size()==1,"the owner's stop ends it at once");
      File slotDir=dir.toFile();check(!ModelStore.downloadPart(slotDir,"one").equals(ModelStore.downloadPart(slotDir,"two")),"every model has its own part file, so the bytes of two models never mix");
      File good=ModelStore.downloadPart(slotDir,"memory-model");
      byte[] gguf=new byte[4096];java.nio.ByteBuffer.wrap(gguf).order(java.nio.ByteOrder.LITTLE_ENDIAN).put(new byte[]{'G','G','U','F'}).putInt(3).putLong(1).putLong(1);Files.write(good.toPath(),gguf);
      ModelStore.publish(slotDir,ModelStore.EMBED,good,()->false,f->{},false);
      check(ModelStore.slot(slotDir,ModelStore.EMBED).isFile()&&!good.exists()&&!ModelStore.slot(slotDir).exists(),"verified download published to the embedding slot only");
      Files.write(good.toPath(),gguf);
      check(failure(()->ModelStore.publish(slotDir,ModelStore.EMBED,good,()->false,f->{},false))!=null,"existing model kept unless replacing");
      Files.write(good.toPath(),new byte[4096]);
      check(failure(()->ModelStore.publish(slotDir,ModelStore.EMBED,good,()->false,f->{},true))!=null,"non-GGUF file never published");
      Files.write(good.toPath(),gguf);
      check(failure(()->ModelStore.publish(slotDir,ModelStore.EMBED,good,()->false,f->{throw new IOException("Unsupported model.");},true))!=null&&ModelStore.slot(slotDir,ModelStore.EMBED).isFile(),"validator failure keeps the old model");
      check(failure(()->ModelStore.slot(slotDir,"other"))!=null,"unknown slot refused");
    }finally{server.stop(0);}
    String h="a".repeat(64),r="b".repeat(40);
    java.util.List<ModelCatalog.Entry> list=java.util.List.of(
      new ModelCatalog.Entry("small","chat","Small","Org/Small-GGUF",r,"small.gguf",700L<<20,h,3000,true,"Apache-2.0","",""),
      new ModelCatalog.Entry("mid","chat","Mid","Org/Mid-GGUF",r,"mid.gguf",1800L<<20,h,5500,true,"Apache-2.0","",""),
      new ModelCatalog.Entry("big","chat","Big","Org/Big-GGUF",r,"big.gguf",2500L<<20,h,7500,true,"Apache-2.0","",""),
      new ModelCatalog.Entry("emb","embed","Emb","Org/Emb-GGUF",r,"emb.gguf",600L<<20,h,3000,false,"Apache-2.0","",""));
    ModelCatalog.validate(list);
    ModelCatalog.validate(ModelCatalog.ENTRIES);
    check(ModelCatalog.forSlot(ModelCatalog.ENTRIES,"chat").size()==4&&ModelCatalog.forSlot(ModelCatalog.ENTRIES,"embed").size()==1,"shipped catalog: four chat models and one memory model, all valid");
    check(!ModelCatalog.thinks(2497281120L)&&ModelCatalog.thinks(2497280256L)&&ModelCatalog.thinks(12345),"Update 78: the new large model never thinks; the old one and an unknown file decide by their own template");
    check(ModelCatalog.recommended(ModelCatalog.ENTRIES,"chat",4000).id.equals("qwen3-0.6b-q8")&&ModelCatalog.recommended(ModelCatalog.ENTRIES,"chat",12000).id.equals("qwen3-4b-2507-q4km")&&ModelCatalog.find(ModelCatalog.ENTRIES,"qwen3-4b-q4km")!=null&&ModelCatalog.recommended(ModelCatalog.ENTRIES,"chat",2048)==null,"shipped catalog recommends by phone RAM");
    check(ModelCatalog.recommended(list,"chat",3800).id.equals("small")&&ModelCatalog.recommended(list,"chat",5800).id.equals("mid")&&ModelCatalog.recommended(list,"chat",11500).id.equals("big"),"recommendation follows phone RAM");
    check(ModelCatalog.recommended(list,"chat",2000)==null&&ModelCatalog.recommended(list,"embed",8000).id.equals("emb"),"no recommendation when nothing fits; slots separate");
    check(ModelCatalog.forSlot(list,"chat").size()==3&&ModelCatalog.find(list,"mid").file.equals("mid.gguf")&&ModelCatalog.find(list,"x")==null,"catalog lookup");
    check(list.get(2).url().toString().equals("https://huggingface.co/Org/Big-GGUF/resolve/"+r+"/big.gguf")&&list.get(1).sizeText().equals("1.9 GB")&&list.get(3).sizeText().equals("629 MB"),"pinned URL and size text");
    check(failure(()->ModelCatalog.validate(java.util.List.of(new ModelCatalog.Entry("x","chat","X","Org/X",r,"x.gguf",1L<<20,"short",3000,false,"","",""))))!=null,"catalog without a real checksum refused");
    check(failure(()->ModelCatalog.validate(java.util.List.of(new ModelCatalog.Entry("x","chat","X","Org/X","main","x.gguf",1L<<20,h,3000,false,"","",""))))!=null,"catalog must pin a commit");
    check(failure(()->ModelCatalog.validate(java.util.List.of(list.get(0),list.get(0))))!=null,"duplicate ids refused");
    ModelCatalog.validate(ModelCatalog.ENTRIES);check(true,"shipped catalog valid ("+ModelCatalog.ENTRIES.size()+" entries)");
    System.out.println(count+" model download checks passed");
  }
}
