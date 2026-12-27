package org.genesis.preview;

import java.io.*;
import java.util.function.BooleanSupplier;

/** Bounded copies and PCM16 WAV processing; no Android dependencies. */
final class MediaFiles {
    static final long INPUT_LIMIT=256L*1024*1024;// about 25 minutes of music as a WAV file
    static final long OUTPUT_LIMIT=256L*1024*1024;
    static final int MAX_SIDE=1600;
    static void copy(InputStream in,OutputStream out,long limit,BooleanSupplier cancelled)throws IOException {
        if(in==null||out==null)throw new IOException("File unavailable.");
        byte[] buf=new byte[32768];long total=0;int n;
        while((n=in.read(buf))!=-1){if(cancelled.getAsBoolean())throw new IOException("Cancelled.");if(n==0)throw new IOException("File stream made no progress.");total+=n;if(total>limit)throw new IOException("File exceeds allowed size ("+limit+" bytes).");out.write(buf,0,n);}
        if(cancelled.getAsBoolean())throw new IOException("Cancelled.");if(total==0)throw new IOException("Empty file.");
    }
    static int[] fit(int width,int height,int max)throws IOException {
        if(width<1||height<1||max<1)throw new IOException("Invalid dimensions.");
        double scale=Math.min(1.0,(double)max/Math.max(width,height));
        return new int[]{Math.max(1,(int)Math.round(width*scale)),Math.max(1,(int)Math.round(height*scale))};
    }
    static int sample(int w,int h)throws IOException{
        if(w<=0||h<=0||w>20000||h>20000||(long)w*h>80000000L)throw new IOException("Image dimensions exceed limits.");
        int s=1;while((long)Math.ceil(w/(double)s)*Math.ceil(h/(double)s)>4000000L||Math.max(w,h)/(double)s>2400)s*=2;return s;
    }
    /** Bounded downsampled ARGB image statistics. Transparent pixels do not bias color. */
    static String imageStats(int[] pixels,int w,int h,BooleanSupplier cancelled)throws IOException{
        if(pixels==null||w<1||h<1||w>256||h>256||(long)w*h!=pixels.length)throw new IOException("Invalid image sample.");
        long alpha=0,red=0,green=0,blue=0,light=0,dark=0,bright=0,transparent=0;
        for(int i=0;i<pixels.length;i++){
            if((i&1023)==0&&cancelled.getAsBoolean())throw new IOException("Cancelled.");
            int c=pixels[i],a=c>>>24,r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;
            if(a<255)transparent++;
            if(a==0)continue;
            int y=(2126*r+7152*g+722*b+5000)/10000;
            alpha+=a;red+=(long)r*a;green+=(long)g*a;blue+=(long)b*a;light+=(long)y*a;
            if(y<51)dark+=a;if(y>204)bright+=a;
        }
        if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
        if(alpha==0)return "Sample: fully transparent. No visible color statistics.";
        return String.format(java.util.Locale.ROOT,"Sample: %d × %d pixels\nAlpha-weighted average color: #%02X%02X%02X\nApproximate brightness: %.1f%%\nDark area: %.1f%% · Bright area: %.1f%%\nPixels with transparency: %.1f%%\nPixel statistics only; no object, person or scene recognition.",w,h,Math.round((double)red/alpha),Math.round((double)green/alpha),Math.round((double)blue/alpha),100.0*light/(255.0*alpha),100.0*dark/alpha,100.0*bright/alpha,100.0*transparent/pixels.length);
    }
    private static int u16(RandomAccessFile r)throws IOException{return r.readUnsignedByte()|(r.readUnsignedByte()<<8);}
    private static int u16(DataInputStream r)throws IOException{return r.readUnsignedByte()|(r.readUnsignedByte()<<8);}
    private static DataInputStream samples(File input,long offset)throws IOException{FileInputStream f=new FileInputStream(input);try{f.getChannel().position(offset);return new DataInputStream(new BufferedInputStream(f,65536));}catch(IOException e){f.close();throw e;}}
    private static long u32(RandomAccessFile r)throws IOException{return (long)u16(r)|((long)u16(r)<<16);}
    private static void w16(DataOutputStream w,int n)throws IOException{w.writeByte(n);w.writeByte(n>>>8);}
    private static void w32(DataOutputStream w,long n)throws IOException{w16(w,(int)n);w16(w,(int)(n>>>16));}
    private static String tag(RandomAccessFile r)throws IOException{byte[] b=new byte[4];r.readFully(b);return new String(b,java.nio.charset.StandardCharsets.US_ASCII);}
    static final class Wav {
        int channels,rate;long offset,bytes;
        long frames(){return bytes/(2*channels);}
    }
    static Wav readWav(RandomAccessFile r)throws IOException{
        if(r.length()<44||r.length()>INPUT_LIMIT)throw new IOException("Invalid WAV size.");
        r.seek(0);if(!tag(r).equals("RIFF"))throw new IOException("Use PCM16 WAV audio.");long end=u32(r)+8;
        if(end!=r.length()||!tag(r).equals("WAVE"))throw new IOException("Invalid WAV header.");
        Wav a=new Wav();boolean fmt=false,data=false;int chunks=0;
        while(r.getFilePointer()+8<=end){if(++chunks>1024)throw new IOException("Too many WAV chunks.");String name=tag(r);long size=u32(r),start=r.getFilePointer(),next=start+size+(size&1);
            if(next>end)throw new IOException("Truncated WAV chunk.");
            if(name.equals("fmt ")){if(fmt||size<16||u16(r)!=1)throw new IOException("Use uncompressed PCM16 WAV.");a.channels=u16(r);long rate=u32(r),byteRate=u32(r);int align=u16(r),bits=u16(r);if((a.channels!=1&&a.channels!=2)||rate<8000||rate>96000||bits!=16||align!=2*a.channels||byteRate!=rate*align)throw new IOException("Unsupported WAV format.");a.rate=(int)rate;fmt=true;}
            if(name.equals("data")){if(data)throw new IOException("Multiple audio chunks unsupported.");a.offset=start;a.bytes=size;data=true;}
            r.seek(next);
        }
        if(r.getFilePointer()!=end||!fmt||!data||a.bytes==0||a.bytes%(2*a.channels)!=0)throw new IOException("Invalid audio data.");return a;
    }
    static String editWav(File input,File output,boolean normalize,BooleanSupplier cancelled)throws IOException{
        if(input.getCanonicalFile().equals(output.getCanonicalFile()))throw new IOException("Source and output must differ.");
        try(RandomAccessFile r=new RandomAccessFile(input,"r")){
            Wav a=readWav(r);long frames=normalize?a.frames():Math.min(a.frames(),10L*a.rate);long samples=frames*a.channels,bytes=samples*2;
            if(bytes+44>OUTPUT_LIMIT)throw new IOException("Output too large.");int peak=0;
            if(normalize){try(DataInputStream pcm=samples(input,a.offset)){for(long i=0;i<samples;i++){if((i&4095)==0&&cancelled.getAsBoolean())throw new IOException("Cancelled.");peak=Math.max(peak,Math.abs((int)(short)u16(pcm)));}}}
            double gain=normalize&&peak>0?31128.0/peak:1.0;
            try(DataOutputStream w=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(output),65536));DataInputStream pcm=samples(input,a.offset)){
                w.writeBytes("RIFF");w32(w,36+bytes);w.writeBytes("WAVEfmt ");w32(w,16);w16(w,1);w16(w,a.channels);w32(w,a.rate);w32(w,(long)a.rate*a.channels*2);w16(w,a.channels*2);w16(w,16);w.writeBytes("data");w32(w,bytes);
                for(long i=0;i<samples;i++){if((i&4095)==0&&cancelled.getAsBoolean())throw new IOException("Cancelled.");int val=(short)u16(pcm);w16(w,(int)Math.max(-32768,Math.min(32767,Math.round(val*gain))));}
            }
            if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
            return String.format(java.util.Locale.ROOT,"WAV · %.1f s · %d Hz · %s",(double)frames/a.rate,a.rate,normalize?"peak normalized":"first 10 seconds");
        }catch(IOException|RuntimeException e){output.delete();throw e;}
    }
    /** Read-only PCM16 signal statistics. Peak and RMS are measured, not perceived loudness. */
    static String wavStats(File input,BooleanSupplier cancelled)throws IOException{
        try(RandomAccessFile r=new RandomAccessFile(input,"r")){
            Wav a=readWav(r);long count=a.frames()*a.channels,clipped=0,zeros=0,quiet=0,dc=0;double sum=0;int peak=0;
            try(DataInputStream pcm=samples(input,a.offset)){for(long i=0;i<count;i++){
                if((i&4095)==0&&cancelled.getAsBoolean())throw new IOException("Cancelled.");
                int value=(short)u16(pcm);peak=Math.max(peak,Math.abs(value));sum+=(double)value*value;if(value==-32768||value==32767)clipped++;if(value==0)zeros++;if(Math.abs(value)<328)quiet++;dc+=value;
            }}
            if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
            double rms=Math.sqrt(sum/count)/32768.0;
            return String.format(java.util.Locale.ROOT,"PCM16 WAV · %.2f s · %d Hz · %d channels\nPeak: %.2f%% · RMS: %.2f%% of full scale\nFull-scale samples: %d · Zero samples: %d\nNear-zero samples (<1%% amplitude): %.1f%% · DC offset: %.3f%%\n%s\nSignal metrics only; not a voice identity or intelligibility score.",(double)a.frames()/a.rate,a.rate,a.channels,100.0*peak/32768.0,100*rms,clipped,zeros,100.0*quiet/count,100.0*dc/(32768.0*count),clipped>0?"Reference check: full-scale samples detected; inspect clipping before use.":peak==0?"Reference check: silent audio.":"Reference check: no full-scale samples detected; this does not certify recording quality.");
        }
    }
    /** Explicit local transformations; input remains untouched. */
    static String transformWav(File input,File output,int mode,BooleanSupplier cancelled)throws IOException{
        if(mode<0||mode>3||output==null||input.getCanonicalFile().equals(output.getCanonicalFile()))throw new IOException("Invalid audio transformation.");
        try(RandomAccessFile r=new RandomAccessFile(input,"r")){
            Wav a=readWav(r);long total=a.frames(),frames=mode==0?Math.min(total,10L*a.rate):total;
            long first=mode==0?total-frames:0;int channels=mode==3?1:a.channels;long bytes=frames*channels*2;
            if(bytes+44>OUTPUT_LIMIT)throw new IOException("Output too large.");
            long fade=Math.min((long)a.rate,frames); // up to one second; short clips fade over their full length
            try(DataOutputStream w=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(output),65536));DataInputStream pcm=samples(input,a.offset+first*a.channels*2L)){
                w.writeBytes("RIFF");w32(w,36+bytes);w.writeBytes("WAVEfmt ");w32(w,16);w16(w,1);w16(w,channels);w32(w,a.rate);w32(w,(long)a.rate*channels*2);w16(w,channels*2);w16(w,16);w.writeBytes("data");w32(w,bytes);
                for(long i=0;i<frames;i++){
                    if((i&2047)==0&&cancelled.getAsBoolean())throw new IOException("Cancelled.");
                    int left=(short)u16(pcm),right=a.channels==2?(short)u16(pcm):left;
                    if(mode==3){w16(w,(left+right)/2);continue;}
                    double gain=mode==1?Math.min(1.0,(double)i/Math.max(1,fade-1)):mode==2?Math.min(1.0,(double)(frames-1-i)/Math.max(1,fade-1)):1.0;
                    w16(w,(int)Math.round(left*gain));if(channels==2)w16(w,(int)Math.round(right*gain));
                }
            }
            if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
            return String.format(java.util.Locale.ROOT,"WAV · %.2f s · %d Hz · %s",(double)frames/a.rate,a.rate,new String[]{"last 10 seconds","fade in","fade out","mono"}[mode]);
        }catch(IOException|RuntimeException e){output.delete();throw e;}
    }

}
