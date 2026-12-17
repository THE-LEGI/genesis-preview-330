package org.genesis.preview;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class BuildPackageTest {
 static int n;
 static void ok(boolean b,String m){if(!b)throw new AssertionError(m);n++;System.out.println("PASS "+m);}
 static void field(DataOutputStream d,String s)throws IOException{byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);}
 static void change(DataOutputStream d,String p,String old,byte[] b)throws IOException{field(d,p);field(d,old);d.writeInt(b==null?-1:b.length);if(b!=null)d.write(b);}
 static byte[] gradle(String v,int c){return ("android {\n versionName '"+v+"'\n versionCode "+c+"\n}\n").getBytes(StandardCharsets.UTF_8);}
 static String old="0123456789012345678901234567890123456789";
 static byte[] make(String base,String target,String p,boolean duplicate,boolean badVersion)throws Exception{
  ByteArrayOutputStream o=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(o);field(d,BuildPackage.MAGIC);field(d,base);field(d,target);field(d,"Test package");d.writeInt(3);change(d,"app/build.gradle",old,gradle(target,badVersion?1:(int)ReleasePolicy.code("v"+target)));change(d,"RELEASE_NOTES.md",old,"release".getBytes());change(d,duplicate?"RELEASE_NOTES.md":p,"-",new byte[]{1,2,3});d.flush();byte[] b=o.toByteArray();o.write(BuildPackage.hash("SHA-256",b));return o.toByteArray();
 }
 interface Op{void run()throws Exception;}
 static void fail(Op r,String m)throws Exception{boolean failed=false;try{r.run();}catch(IOException e){failed=true;}ok(failed,m);}
 static BuildPackage parse(byte[] b)throws IOException{return BuildPackage.parse(new ByteArrayInputStream(b));}
 static byte[] sign(byte[] pkg,java.security.PrivateKey key,String alg)throws Exception{
  java.security.Signature s=java.security.Signature.getInstance(alg.equals("RSA")?"SHA256withRSA":"SHA256withECDSA");s.initSign(key);s.update(pkg);byte[] sig=s.sign();
  ByteArrayOutputStream o=new ByteArrayOutputStream();o.write(pkg);o.write(sig);o.write(BuildPackage.SIG_MAGIC);new DataOutputStream(o).writeInt(sig.length);return o.toByteArray();
 }
 public static void main(String[] args)throws Exception{
  if(args.length==2&&args[0].equals("--sample")){java.nio.file.Files.write(java.nio.file.Paths.get(args[1]),make("3.90.0","4.0.0","app/src/main/python/example.py",false,false));return;}
  byte[] bytes=make("3.90.0","4.0.0","app/src/main/python/example.py",false,false);BuildPackage p=parse(bytes);ok(p.target.equals("4.0.0")&&p.changes.size()==3,"valid package");
  ok(BuildPackage.blob("test\n".getBytes()).equals("9daeafb9864cf43055ae93beb0afd6c7d144bfa4"),"git blob hash");
  Map<String,String> tree=new HashMap<>();tree.put("app","tree");tree.put("app/build.gradle",old);tree.put("RELEASE_NOTES.md",old);ok(p.compare(tree)==0,"base matches");tree.put("app/build.gradle","wrong");fail(()->p.compare(tree),"stale base rejected");for(BuildPackage.Change c:p.changes)tree.put(c.path,c.next);ok(p.compare(tree)==1,"already submitted idempotence");tree.put("app","unsupported");fail(()->p.compare(tree),"symlink parent rejected");
  byte[] bad=bytes.clone();bad[12]^=1;fail(()->parse(bad),"checksum detects damage");fail(()->parse(Arrays.copyOf(bytes,bytes.length-1)),"truncation rejected");fail(()->parse(make("4.0.0","3.90.0","app/src/main/x",false,false)),"downgrade rejected");fail(()->parse(make("3.90.0","4.0.0","app/src/main/x",false,true)),"version mismatch rejected");fail(()->parse(make("3.90.0","4.0.0","app/src/main/x",true,false)),"duplicate path rejected");
  for(String s:new String[]{".github/workflows/android-build.yml","scripts/sign-preview.sh","app/src/main/../../key","app/src/main//bad","/etc/passwd","app/src/main/.git/config","app/src/main/build/x","app/src/main\\bad"})fail(()->parse(make("3.90.0","4.0.0",s,false,false)),"blocked "+s);
  fail(()->parse(new byte[BuildPackage.LIMIT+1]),"size limit");
  fail(()->BuildPackage.parse(new InputStream(){public int read(){return 0;}public int read(byte[] b,int off,int len){return 0;}}),"non-progressing package stream rejected");
  // Update 30: signatures by the app's release key (RSA or EC).
  for(String alg:new String[]{"RSA","EC"}){
   java.security.KeyPairGenerator g=java.security.KeyPairGenerator.getInstance(alg);g.initialize(alg.equals("RSA")?2048:256);java.security.KeyPair k=g.generateKeyPair(),other=g.generateKeyPair();
   byte[] signedFile=sign(bytes,k.getPrivate(),alg);BuildPackage sp=parse(signedFile);
   ok(sp.signed()&&sp.verify(k.getPublic())&&sp.digest.equals(p.digest)&&sp.changes.size()==3,alg+" signed package verifies; content identical");
   ok(!sp.verify(other.getPublic())&&!p.verify(k.getPublic())&&!p.signed(),alg+" wrong key and unsigned packages refused");
   byte[] badSig=signedFile.clone();badSig[bytes.length+5]^=1;ok(!parse(badSig).verify(k.getPublic()),alg+" altered signature refused");
   byte[] badBody=signedFile.clone();badBody[40]^=1;fail(()->parse(badBody),alg+" altered content refused");
  }
  byte[] fake=Arrays.copyOf(bytes,bytes.length+12);System.arraycopy(BuildPackage.SIG_MAGIC,0,fake,bytes.length,8);fake[fake.length-1]=(byte)5;fail(()->parse(fake),"malformed signature block refused");
  if(args.length>2){byte[] file=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[1]));java.security.PublicKey key;try(InputStream c=new FileInputStream(args[2])){key=java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(c).getPublicKey();}
   ok(parse(file).verify(key),"sign-gupdate.sh output verifies against the certificate");}
  if(args.length>0&&!args[0].isEmpty()){BuildPackage actual=BuildPackage.parse(new FileInputStream(args[0]));ok(actual.changes.size()>1,"generator interoperability");System.out.println(actual.summary());}
  System.out.println(n+" build package checks passed");
 }
}
