package org.genesis.preview;
import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
public final class CreatorSessionTest {
    private static int n;
    private static void ok(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS "+label);n++;}
    public static void main(String[] args)throws Exception{
        CreatorSession session=new CreatorSession();
        ok(!session.active(),"no session without open owner");
        session.openWidget(-1);ok(!session.active(),"invalid widget not activated");
        session.openApp();ok(session.active(),"app opens session");
        session.openApp();ok(session.active(),"duplicate app open idempotent");
        session.closeApp();ok(!session.active(),"last app owner closes session");
        session.openApp();session.openWidget(3);session.closeApp();ok(session.active()&&session.widget(3),"widget retains session after task removed");
        session.openWidget(5);session.closeWidget(3);ok(session.active()&&!session.widget(3)&&session.widget(5),"one remaining widget keeps session");
        session.openApp();session.closeWidget(5);ok(session.active(),"app remains active after last widget closes");
        session.closeApp();ok(!session.active(),"all owners closed");
        session.openApp();session.openWidget(3);session.stop();ok(!session.active()&&!session.widget(3),"explicit stop clears all owners");
        int[] first=CreativeMedia.artwork(123,64,()->false),second=CreativeMedia.artwork(123,64,()->false),third=CreativeMedia.artwork(124,64,()->false);
        ok(first.length==4096,"artwork has expected pixel count");ok(Arrays.equals(first,second),"same seed reproduces artwork");ok(!Arrays.equals(first,third),"different seed changes artwork");
        ok(Arrays.stream(first).allMatch(p->(p>>>24)==255),"artwork opaque");ok(Arrays.stream(first).distinct().count()>100,"artwork contains varied pixels");
        boolean rejected=false;try{CreativeMedia.artwork(1,1025,()->false);}catch(IOException e){rejected=true;}ok(rejected,"oversize artwork rejected");
        rejected=false;try{CreativeMedia.artwork(1,64,()->true);}catch(IOException e){rejected=true;}ok(rejected,"artwork cancellation");
        File a=File.createTempFile("creator-test-",".wav"),b=File.createTempFile("creator-test-",".wav");
        try{
            CreativeMedia.ambient(a,123,()->false);CreativeMedia.ambient(b,123,()->false);ok(Arrays.equals(Files.readAllBytes(a.toPath()),Files.readAllBytes(b.toPath())),"deterministic original audio");
            try(RandomAccessFile r=new RandomAccessFile(a,"r")){MediaFiles.Wav wav=MediaFiles.readWav(r);ok(wav.rate==22050&&wav.channels==1&&wav.frames()==176400,"valid eight-second PCM16 WAV");}
            String stats=MediaFiles.wavStats(a,()->false);ok(stats.contains("Full-scale samples: 0")&&!stats.contains("silent audio"),"non-silent output without clipping");
            CreativeMedia.ambient(b,124,()->false);ok(!Arrays.equals(Files.readAllBytes(a.toPath()),Files.readAllBytes(b.toPath())),"different audio seed changes samples");
            rejected=false;try{CreativeMedia.ambient(b,1,()->true);}catch(IOException e){rejected=true;}ok(rejected&&!b.exists(),"cancelled audio removes partial output");
        }finally{a.delete();b.delete();}
        rejected=false;try{MediaFiles.copy(new InputStream(){public int read(){return 0;}public int read(byte[] b){return 0;}},new ByteArrayOutputStream(),100,()->false);}catch(IOException e){rejected=true;}ok(rejected,"stalled media stream fails closed");
        System.out.println(n+" creator/session checks passed");
    }
}
