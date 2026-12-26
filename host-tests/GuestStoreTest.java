package org.genesis.preview;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
/** Update 78: guests in the model store: taken in only when every byte is right, checked again before the engine gets them, and exchanged with the leader without losing anything. */
public class GuestStoreTest {
  static int count=0;
  static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);count++;System.out.println("PASS "+name);}
  interface Run {void go()throws Exception;}
  static String failure(Run r){try{r.go();return null;}catch(Exception e){return String.valueOf(e.getMessage());}}
  static byte[] model(int seed,int size){byte[] b=new byte[size];new Random(seed).nextBytes(b);ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).put(new byte[]{'G','G','U','F'}).putInt(3).putLong(1).putLong(1);return b;}
  static String sha(byte[] b)throws Exception{return ModelStore.hex(MessageDigest.getInstance("SHA-256").digest(b));}
  static GuestStore.Guest guest(String id,byte[] b,long added)throws Exception{GuestStore.Guest g=new GuestStore.Guest();g.id=id;g.label="Größe = \"3 B\": "+id;g.repo="Org/Model-GGUF";g.revision="a".repeat(40);g.file="m.gguf";g.sha256=sha(b);g.size=b.length;g.license="Apache-2.0";g.arch="granite";g.family="granite";g.added=added;return g;}
  static byte[] read(File f)throws IOException{return Files.readAllBytes(f.toPath());}
  static void in(File dir,File folder,GuestStore.Guest g,byte[] b)throws Exception{folder.mkdirs();Files.write(GuestStore.part(folder,g.id).toPath(),b);GuestStore.admit(dir,folder,g,()->false,f->{});}
  static void clean(File f){File[] l=f.listFiles();if(l!=null)for(File x:l)clean(x);f.delete();}
  public static void main(String[] args)throws Exception{
    File root=Files.createTempDirectory("guest-store-test").toFile(),dir=new File(root,"private"),card=new File(root,"card/guests"),phone=new File(root,"phone/guests");dir.mkdirs();List<File> places=List.of(card,phone);
    try{
      // The guests of the list: another place than the chat model, never offered as one.
      for(ModelCatalog.Entry e:ModelCatalog.forSlot(ModelCatalog.ENTRIES,ModelStore.GUEST)){GuestStore.Guest g=GuestStore.of(e);check(GuestStore.goodId(g.id)&&g.size==e.size&&g.sha256.equals(e.sha256)&&g.license.equals("Apache-2.0"),"a guest of the list: "+e.id);}
      check(!ModelCatalog.forSlot(ModelCatalog.ENTRIES,ModelStore.GUEST).isEmpty()&&ModelCatalog.forSlot(ModelCatalog.ENTRIES,ModelStore.CHAT).stream().noneMatch(e->e.slot.equals(ModelStore.GUEST))&&failure(()->ModelStore.slot(dir,ModelStore.GUEST))!=null,"guests are no chat model and have no single file");
      for(String bad:new String[]{"","A","../x","a/b","a..b","-x","x".repeat(70),null})check(!GuestStore.goodId(bad)&&failure(()->GuestStore.weights(card,bad))!=null,"no such name: "+bad);

      byte[] a=model(1,5000),b=model(2,7000),lead=model(3,9000);GuestStore.Guest g=guest("one-3b",a,10),h=guest("two-3b",b,5);
      card.mkdirs();Files.write(GuestStore.part(card,g.id).toPath(),Arrays.copyOf(a,4000));
      check(failure(()->GuestStore.admit(dir,card,g,()->false,f->{}))!=null&&GuestStore.all(dir).isEmpty(),"half a file is no guest");
      Files.write(GuestStore.part(card,g.id).toPath(),a);
      check("no".equals(failure(()->GuestStore.admit(dir,card,g,()->false,f->{throw new IOException("no");})))&&GuestStore.all(dir).isEmpty()&&GuestStore.find(g,places)==null&&GuestStore.part(card,g.id).isFile(),"what the check of its head refuses is no guest; the loaded file stays for another look");
      check(failure(()->GuestStore.admit(dir,card,g,()->true,f->{}))!=null&&GuestStore.find(g,places)==null,"Stop before the last moment takes nothing in");
      in(dir,card,g,a);in(dir,phone,h,b);
      GuestStore.Guest back=GuestStore.one(dir,"one-3b");
      check(back!=null&&back.label.equals(g.label)&&back.size==5000&&back.sha256.equals(g.sha256)&&back.repo.equals(g.repo)&&back.arch.equals("granite")&&back.added==10&&back.seen!=0&&!back.broken,"what is known about a guest is kept word for word");
      check(GuestStore.all(dir).size()==2&&GuestStore.all(dir).get(0).id.equals("two-3b"),"two guests, the oldest first");
      check(GuestStore.find(back,places).equals(GuestStore.weights(card,g.id))&&GuestStore.find(GuestStore.one(dir,"two-3b"),places).getParentFile().equals(phone)&&!GuestStore.part(card,g.id).exists(),"each is found where it lies");
      check(ModelStore.slot(dir).exists()==false&&dir.list().length==2,"in the private folder lies only what is known about them");

      // Before the engine gets a file from the card, every byte is looked at.
      File w=GuestStore.weights(card,g.id);
      check(GuestStore.sound(dir,back,w,true,()->false)&&GuestStore.sound(dir,back,w,false,()->false),"an untouched file is fine");
      long time=w.lastModified();byte[] bad=a.clone();bad[4321]^=1;Files.write(w.toPath(),bad);w.setLastModified(time);
      check(GuestStore.sound(dir,GuestStore.one(dir,g.id),w,false,()->false),"size and time alone would not notice it");
      check(!GuestStore.sound(dir,GuestStore.one(dir,g.id),w,true,()->false)&&GuestStore.one(dir,g.id).broken&&w.isFile(),"one changed bit on the card is found; the file is not used any more and nothing is deleted");
      check(!GuestStore.sound(dir,GuestStore.one(dir,g.id),w,false,()->false),"it stays unused until it is loaded again");
      Files.write(w.toPath(),a);in(dir,card,guest("one-3b",a,10),a);check(!GuestStore.one(dir,g.id).broken&&GuestStore.sound(dir,GuestStore.one(dir,g.id),w,true,()->false),"loaded again it is fine");
      w.setLastModified(w.lastModified()-7200_000L);
      check(GuestStore.sound(dir,GuestStore.one(dir,g.id),w,false,()->false)&&GuestStore.one(dir,g.id).seen==w.lastModified(),"a card that shows another time (summer time) costs one look at all bytes, not the guest");
      check(failure(()->GuestStore.sound(dir,GuestStore.one(dir,g.id),w,true,()->true))!=null&&!GuestStore.one(dir,g.id).broken,"Stop in the middle of the look leaves everything as it was");

      // The owner puts a card in later: the whole folder moves there.
      File before=new File(root,"later/phone"),after=new File(root,"later/card");GuestStore.Guest m=guest("move-3b",a,1);in(dir,new File(before,"guests"),m,a);StorageMove.moveAll(before,after,new String[]{"guests"},()->false,null);
      List<File> now=List.of(new File(after,"guests"),new File(before,"guests"));File there=GuestStore.find(GuestStore.one(dir,"move-3b"),now);
      check(there!=null&&there.getParentFile().equals(now.get(0))&&!GuestStore.weights(now.get(1),"move-3b").exists()&&GuestStore.sound(dir,GuestStore.one(dir,"move-3b"),there,true,()->false),"a guest that lay on the phone is found on the new card and is fine there");
      GuestStore.remove(dir,"move-3b",now);check(GuestStore.one(dir,"move-3b")==null&&!there.exists(),"and is gone again");

      // A guest becomes the leader, and back.
      Files.write(ModelStore.slot(dir).toPath(),lead);for(String s:ModelStore.STARTS)Files.write(new File(dir,s).toPath(),new byte[5]);
      GuestStore.Guest old=guest("leader-4b",lead,1);long[] seen={0,0};
      GuestStore.Guest wrong=guest("leader-4b",a,1);
      check(String.valueOf(failure(()->GuestStore.lead(dir,card,GuestStore.one(dir,g.id),w,wrong,false,()->false,(d,t)->{}))).contains("damaged")&&Arrays.equals(read(ModelStore.slot(dir)),lead)&&!GuestStore.weights(card,"leader-4b").exists(),"a leader whose file is damaged is not kept as a good one, and nothing changes");
      check(failure(()->GuestStore.lead(dir,card,GuestStore.one(dir,g.id),w,old,false,()->seen[0]++>0,(d,t)->{}))!=null&&Arrays.equals(read(ModelStore.slot(dir)),lead),"Stop while the models are exchanged: the old leader still leads");
      Files.write(w.toPath(),bad);
      check(String.valueOf(failure(()->GuestStore.lead(dir,card,GuestStore.one(dir,g.id),w,old,false,()->false,(d,t)->{}))).contains("Checksum")&&Arrays.equals(read(ModelStore.slot(dir)),lead),"a guest whose file changed never gets to the place of the leader");
      Files.write(w.toPath(),a);seen[0]=0;
      GuestStore.lead(dir,card,GuestStore.one(dir,g.id),w,old,false,()->false,(d,t)->{seen[0]=d;seen[1]=t;});
      check(Arrays.equals(read(ModelStore.slot(dir)),a)&&Arrays.equals(read(GuestStore.weights(card,"leader-4b")),lead)&&w.isFile(),"the guest leads, the old leader lies whole among the guests");
      check(seen[0]==seen[1]&&seen[1]==5000,"the numbers of the bar are real: the old leader was copied before already, so only the new one counts");
      check(Arrays.stream(ModelStore.STARTS).noneMatch(s->new File(dir,s).exists())&&GuestStore.one(dir,"leader-4b").sha256.equals(sha(lead)),"what the engine kept for the old leader is gone, what is known about it stays");
      GuestStore.lead(dir,card,GuestStore.one(dir,"leader-4b"),GuestStore.weights(card,"leader-4b"),GuestStore.one(dir,g.id),false,()->false,(d,t)->{});
      check(Arrays.equals(read(ModelStore.slot(dir)),lead)&&Arrays.equals(read(w),a),"one step back: the old leader leads again");
      // On a phone without a card nothing lies there twice.
      File hw=GuestStore.weights(phone,"two-3b");GuestStore.lead(dir,phone,GuestStore.one(dir,"two-3b"),hw,GuestStore.one(dir,"leader-4b"),true,()->false,(d,t)->{});
      check(Arrays.equals(read(ModelStore.slot(dir)),b)&&!hw.exists()&&Arrays.equals(read(GuestStore.weights(phone,"leader-4b")),lead)&&GuestStore.one(dir,"two-3b")!=null,"without a card the new leader is not kept a second time");
      GuestStore.lead(dir,phone,GuestStore.one(dir,"leader-4b"),GuestStore.weights(phone,"leader-4b"),GuestStore.one(dir,"two-3b"),true,()->false,(d,t)->{});
      check(Arrays.equals(read(ModelStore.slot(dir)),lead)&&Arrays.equals(read(hw),b),"and the way back brings its file back among the guests");

      Files.write(GuestStore.part(card,g.id).toPath(),new byte[9]);
      check(GuestStore.remove(dir,g.id,places)&&!w.exists()&&!GuestStore.part(card,g.id).exists()&&GuestStore.one(dir,g.id)==null&&GuestStore.one(dir,"two-3b")!=null&&ModelStore.slot(dir).isFile(),"the owner removes a guest: its file, a half loaded one and what is known about it; everybody else stays");
      Files.write(new File(dir,"guest-odd.txt").toPath(),"id=other\nsize=5000\n".getBytes());check(GuestStore.all(dir).stream().noneMatch(x->x.id.equals("other")),"a note that does not fit its name is not believed");
    }finally{clean(root);}
    System.out.println(count+" guest store checks passed");
  }
}
