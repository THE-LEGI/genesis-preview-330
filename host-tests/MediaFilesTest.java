package org.genesis.preview;
import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
public class MediaFilesTest {
 static int n=0;
 static void ok(boolean b,String s){if(!b)throw new AssertionError(s);System.out.println("PASS "+s);n++;}
 interface Attempt{void go()throws Exception;}
 static void reject(Attempt a,String s)throws Exception{boolean thrown=false;try{a.go();}catch(IOException e){thrown=true;}ok(thrown,s);}
 static void le16(DataOutputStream w,int v)throws Exception{w.writeByte(v);w.writeByte(v>>8);}
 static void le32(DataOutputStream w,int v)throws Exception{le16(w,v);le16(w,v>>16);}
 static void fixture(File file,int frames,int channels,int amplitude)throws Exception{int bytes=frames*channels*2;try(DataOutputStream w=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))){w.writeBytes("RIFF");le32(w,36+bytes);w.writeBytes("WAVEfmt ");le32(w,16);le16(w,1);le16(w,channels);le32(w,8000);le32(w,8000*channels*2);le16(w,channels*2);le16(w,16);w.writeBytes("data");le32(w,bytes);for(int i=0;i<frames*channels;i++)le16(w,(i%2==0?amplitude:-amplitude));}}
 static int sample(RandomAccessFile r)throws Exception{return (short)(r.readUnsignedByte()|(r.readUnsignedByte()<<8));}
 public static void main(String[] args)throws Exception{
  Path root=Files.createTempDirectory("media-tests");File in=root.resolve("in.wav").toFile(),out=root.resolve("out.wav").toFile();
  try{
   ok(Arrays.equals(MediaFiles.fit(2000,1000,1600),new int[]{1600,800}),"landscape fit");ok(Arrays.equals(MediaFiles.fit(1000,2000,1600),new int[]{800,1600}),"portrait fit");ok(Arrays.equals(MediaFiles.fit(12,8,1600),new int[]{12,8}),"no unnecessary upscale");ok(MediaFiles.sample(4000,3000)==2,"large image sample");reject(()->MediaFiles.sample(30000,30000),"reject huge image");reject(()->MediaFiles.fit(0,1,1600),"invalid dimensions");
   ByteArrayOutputStream copy=new ByteArrayOutputStream();MediaFiles.copy(new ByteArrayInputStream(new byte[]{1,2,3}),copy,3,()->false);ok(Arrays.equals(copy.toByteArray(),new byte[]{1,2,3}),"exact bounded copy");reject(()->MediaFiles.copy(new ByteArrayInputStream(new byte[8]),new ByteArrayOutputStream(),7,()->false),"copy cap");reject(()->MediaFiles.copy(new ByteArrayInputStream(new byte[8]),new ByteArrayOutputStream(),8,()->true),"copy cancellation");reject(()->MediaFiles.copy(new ByteArrayInputStream(new byte[0]),new ByteArrayOutputStream(),8,()->false),"empty file rejected");
   fixture(in,8000*12,2,1000);byte[] original=Files.readAllBytes(in.toPath());MediaFiles.editWav(in,out,true,()->false);
   try(RandomAccessFile r=new RandomAccessFile(out,"r")){MediaFiles.Wav a=MediaFiles.readWav(r);ok(a.channels==2&&a.rate==8000&&a.frames()==96000,"normalized header and frame count");r.seek(a.offset);ok(sample(r)==31128&&sample(r)==-31128,"actual normalized samples");}
   MediaFiles.editWav(in,out,false,()->false);try(RandomAccessFile r=new RandomAccessFile(out,"r")){MediaFiles.Wav a=MediaFiles.readWav(r);ok(a.frames()==80000,"trim exact 10 seconds");r.seek(a.offset);ok(sample(r)==1000&&sample(r)==-1000,"trim sample fidelity");}
   ok(Arrays.equals(original,Files.readAllBytes(in.toPath())),"original unchanged");reject(()->MediaFiles.editWav(in,in,true,()->false),"same destination rejected");ok(Arrays.equals(original,Files.readAllBytes(in.toPath())),"same-file guard preserves original");
   fixture(in,16,1,0);MediaFiles.editWav(in,out,true,()->false);try(RandomAccessFile r=new RandomAccessFile(out,"r")){MediaFiles.Wav a=MediaFiles.readWav(r);r.seek(a.offset);ok(sample(r)==0&&a.frames()==16,"silence remains silence");}
   fixture(in,16,1,32767);MediaFiles.editWav(in,out,true,()->false);try(RandomAccessFile r=new RandomAccessFile(out,"r")){MediaFiles.Wav a=MediaFiles.readWav(r);r.seek(a.offset);ok(sample(r)==31128,"no clipping at high amplitude");}
   reject(()->MediaFiles.editWav(in,out,true,()->true),"normalization cancel");ok(!out.exists(),"failed output removed");
   try(RandomAccessFile r=new RandomAccessFile(in,"rw")){r.setLength(r.length()-1);}reject(()->MediaFiles.editWav(in,out,false,()->false),"truncated WAV rejected");
   fixture(in,16,1,100);try(RandomAccessFile r=new RandomAccessFile(in,"rw")){r.seek(20);r.writeByte(3);}reject(()->MediaFiles.editWav(in,out,false,()->false),"non-PCM rejected");
   fixture(in,8000*12,2,1000);original=Files.readAllBytes(in.toPath());
   ok(MediaFiles.wavStats(in,()->false).contains("2 channels")&&MediaFiles.wavStats(in,()->false).contains("Peak: 3.05%"),"WAV actual signal statistics");
   MediaFiles.transformWav(in,out,0,()->false);try(RandomAccessFile r=new RandomAccessFile(out,"r")){MediaFiles.Wav a=MediaFiles.readWav(r);ok(a.frames()==80000,"last ten seconds");}
   MediaFiles.transformWav(in,out,1,()->false);try(RandomAccessFile r=new RandomAccessFile(out,"r")){MediaFiles.Wav a=MediaFiles.readWav(r);r.seek(a.offset);ok(sample(r)==0&&sample(r)==0,"fade-in starts at zero");r.seek(a.offset+7999*4);ok(sample(r)==1000&&sample(r)==-1000,"fade-in reaches full amplitude");}
   MediaFiles.transformWav(in,out,2,()->false);try(RandomAccessFile r=new RandomAccessFile(out,"r")){MediaFiles.Wav a=MediaFiles.readWav(r);r.seek(a.offset+a.bytes-4);ok(sample(r)==0&&sample(r)==0,"fade-out ends at zero");}
   MediaFiles.transformWav(in,out,3,()->false);try(RandomAccessFile r=new RandomAccessFile(out,"r")){MediaFiles.Wav a=MediaFiles.readWav(r);r.seek(a.offset);ok(a.channels==1&&a.frames()==96000&&sample(r)==0,"stereo downmix correct header and samples");}
   ok(Arrays.equals(original,Files.readAllBytes(in.toPath())),"all transformations preserve original");
   reject(()->MediaFiles.transformWav(in,in,3,()->false),"transform same source blocked");
   reject(()->MediaFiles.transformWav(in,out,3,()->true),"transform cancellation");ok(!out.exists(),"cancelled transform output deleted");
   reject(()->MediaFiles.wavStats(in,()->true),"signal analysis cancellation");
   fixture(in,16,1,32767);ok(MediaFiles.wavStats(in,()->false).contains("Full-scale samples: 8"),"full-scale sample count");
   ok(MediaFiles.imageStats(new int[]{0xffff0000,0x0000ff00},2,1,()->false).contains("#FF0000"),"transparent pixels excluded from mean color");
   ok(MediaFiles.imageStats(new int[]{0x00000000},1,1,()->false).contains("fully transparent"),"transparent image does not invent color");
   ok(MediaFiles.wavStats(in,()->false).contains("inspect clipping")&&MediaFiles.wavStats(in,()->false).contains("Near-zero samples"),"reference signal quality indicators");
   String bw=MediaFiles.imageStats(new int[]{0xff000000,0xffffffff},2,1,()->false);
   ok(bw.contains("#808080")&&bw.contains("50.0%")&&bw.contains("Dark area: 50.0% · Bright area: 50.0%"),"black white metrics");
   ok(MediaFiles.imageStats(new int[]{0x80ff0000,0xff0000ff},2,1,()->false).contains("#5500AA"),"alpha-weighted color");
   reject(()->MediaFiles.imageStats(new int[]{1},2,1,()->false),"mismatched pixel count rejected");
   reject(()->MediaFiles.imageStats(new int[]{1},257,1,()->false),"image sample bounded");
   reject(()->MediaFiles.imageStats(new int[]{1},1,1,()->true),"image analysis cancellation");
   System.out.println(n+" checks passed");
  }finally{try(java.util.stream.Stream<Path> paths=Files.walk(root)){paths.sorted(java.util.Comparator.reverseOrder()).forEach(p->{try{Files.delete(p);}catch(IOException ignored){}});}}
 }
}
