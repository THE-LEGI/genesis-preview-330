package org.genesis.preview;

import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import java.io.*;
import java.util.function.BooleanSupplier;

/** Android platform codecs, not neural image/video generation. */
final class NativeMedia {
    static final String[] LABELS={"Image: resize","Image: rotate 90°","Image: grayscale","Video: information","Video: export middle frame","Audio: information","WAV: normalize volume","WAV: first 10 seconds","Image: dimensions & format","Image: mirror horizontally","Image: mirror vertically","Image: rotate 180°","Image: thumbnail (512 px)","WAV: peak & RMS analysis","WAV: last 10 seconds","WAV: fade in","WAV: fade out","WAV: convert to mono","Image: local color & brightness analysis","Create: abstract artwork","Create: ambient audio","Image: center square crop","Image: invert colors"};
    static boolean imageOp(int op){return op<3||(op>=8&&op<=12)||op==18||op==21||op==22;}
    static String mime(int op){return imageOp(op)?"image/*":op<5?"video/*":"audio/*";}
    static boolean generated(int op){return op==19||op==20;}
    static boolean exports(int op){return generated(op)||op==21||op==22|| op<3||op==4||op==6||op==7||(op>=9&&op<=12)||(op>=14&&op<=17);}
    static String exportMime(int op){return op==20||op==6||op==7||(op>=14&&op<=17)?"audio/wav":"image/png";}
    static String exportName(int op){return exportMime(op).equals("audio/wav")?"GENESIS-audio.wav":"GENESIS-image.png";}
    static String run(int op,File input,File output,BooleanSupplier cancelled)throws IOException{
        if(op<0||op>=LABELS.length||input.length()<=0||input.length()>MediaFiles.INPUT_LIMIT)throw new IOException("Invalid media input.");
        if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
        if(op==6||op==7)return MediaFiles.editWav(input,output,op==6,cancelled);
        if(op==13)return MediaFiles.wavStats(input,cancelled);
        if(op>=14&&op<=17)return MediaFiles.transformWav(input,output,op-14,cancelled);
        if(imageOp(op))return image(op,input,output,cancelled);
        return inspect(op,input,output,cancelled);
    }
    static String generate(int op,File output,long seed,BooleanSupplier cancelled)throws IOException{
        if(op==20){CreativeMedia.ambient(output,seed,cancelled);return "Original synthesized ambient audio · 8 s · PCM16 WAV · seed "+seed;}
        if(op!=19)throw new IOException("Unknown creation preset.");
        int side=CreativeMedia.SIDE;int[] pixels=CreativeMedia.artwork(seed,side,cancelled);
        Bitmap b=Bitmap.createBitmap(pixels,side,side,Bitmap.Config.ARGB_8888);
        try{return png(b,output,cancelled)+" · procedural abstract artwork · seed "+seed;}finally{b.recycle();}
    }
    private static String png(Bitmap b,File output,BooleanSupplier cancelled)throws IOException{
        if(b==null||cancelled.getAsBoolean())throw new IOException("No decoded image or cancelled.");
        try(FileOutputStream out=new FileOutputStream(output)){if(!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG export failed.");}
        if(cancelled.getAsBoolean()||output.length()==0||output.length()>MediaFiles.OUTPUT_LIMIT)throw new IOException("Output invalid or cancelled.");
        return "PNG · "+b.getWidth()+" × "+b.getHeight();
    }
    private static String image(int op,File input,File output,BooleanSupplier cancelled)throws IOException{
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeFile(input.getAbsolutePath(),opts);
        final int way=Upright.way(input),w=Upright.lies(way)?opts.outHeight:opts.outWidth,h=Upright.lies(way)?opts.outWidth:opts.outHeight;opts.inSampleSize=MediaFiles.sample(w,h);if(op==8)return "Image · "+w+" × "+h+" · "+(opts.outMimeType==null?"unknown format":opts.outMimeType)+" · "+input.length()+" bytes";opts.inJustDecodeBounds=false;opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap b=Upright.turn(BitmapFactory.decodeFile(input.getAbsolutePath(),opts),way),scaled=null,result=null;
        if(b==null)throw new IOException("Unsupported image.");
        try{if(op==18){int[] d=MediaFiles.fit(b.getWidth(),b.getHeight(),256);scaled=Bitmap.createScaledBitmap(b,d[0],d[1],true);int[] pixels=new int[d[0]*d[1]];scaled.getPixels(pixels,0,d[0],0,0,d[0],d[1]);return "Original: "+w+" × "+h+"\n"+MediaFiles.imageStats(pixels,d[0],d[1],cancelled);}
            int[] d=MediaFiles.fit(b.getWidth(),b.getHeight(),op==12?512:MediaFiles.MAX_SIDE);scaled=Bitmap.createScaledBitmap(b,d[0],d[1],true);result=scaled;
            if(op==1||op==11||op==9||op==10){Matrix m=new Matrix();if(op==9)m.postScale(-1,1);else if(op==10)m.postScale(1,-1);else m.postRotate(op==11?180:90);result=Bitmap.createBitmap(scaled,0,0,scaled.getWidth(),scaled.getHeight(),m,true);}
            if(op==21){int side=Math.min(scaled.getWidth(),scaled.getHeight());result=Bitmap.createBitmap(scaled,(scaled.getWidth()-side)/2,(scaled.getHeight()-side)/2,side,side);}
            if(op==22){result=Bitmap.createBitmap(scaled.getWidth(),scaled.getHeight(),Bitmap.Config.ARGB_8888);ColorMatrix cm=new ColorMatrix(new float[]{-1,0,0,0,255,0,-1,0,0,255,0,0,-1,0,255,0,0,0,1,0});Paint p=new Paint(Paint.FILTER_BITMAP_FLAG);p.setColorFilter(new ColorMatrixColorFilter(cm));new Canvas(result).drawBitmap(scaled,0,0,p);}
            if(op==2){result=Bitmap.createBitmap(scaled.getWidth(),scaled.getHeight(),Bitmap.Config.ARGB_8888);ColorMatrix cm=new ColorMatrix();cm.setSaturation(0);Paint p=new Paint(Paint.FILTER_BITMAP_FLAG);p.setColorFilter(new ColorMatrixColorFilter(cm));new Canvas(result).drawBitmap(scaled,0,0,p);}
            return png(result,output,cancelled);
        }finally{if(result!=null&&result!=scaled&&result!=b)result.recycle();if(scaled!=null&&scaled!=b)scaled.recycle();b.recycle();}
    }
    private static long number(String s){try{return Long.parseLong(s);}catch(Exception e){return -1;}}
    private static String inspect(int op,File input,File output,BooleanSupplier cancelled)throws IOException{
        MediaMetadataRetriever r=new MediaMetadataRetriever();Bitmap frame=null;
        try{r.setDataSource(input.getAbsolutePath());long ms=number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));long w=number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)),h=number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));boolean audio="yes".equalsIgnoreCase(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));boolean video="yes".equalsIgnoreCase(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO));
            if(ms<=0||ms>3600000||((op==3||op==4)&&!video)||(op==5&&!audio))throw new IOException("Unsupported media or duration over one hour.");
            String info=String.format(java.util.Locale.ROOT,"%.1f s · %s%s",ms/1000.0,video?w+" × "+h:"Audio",audio&&video?" · audio track":"");
            if(op!=4)return info;
            if(w<=0||h<=0||w>4096||h>4096||w*h>8294400)throw new IOException("Video dimensions exceed frame limit.");
            long rotation=number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            int[] d=MediaFiles.fit((int)(rotation==90||rotation==270?h:w),(int)(rotation==90||rotation==270?w:h),MediaFiles.MAX_SIDE);
            if(Build.VERSION.SDK_INT>=27)frame=r.getScaledFrameAtTime(ms*500L,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,d[0],d[1]);
            else {if(w*h>2073600)throw new IOException("Large frame extraction requires Android 8.1+.");frame=r.getFrameAtTime(ms*500L,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);}
            if(frame==null)throw new IOException("No video frame decoded.");
            int[] f=MediaFiles.fit(frame.getWidth(),frame.getHeight(),MediaFiles.MAX_SIDE);Bitmap scaled=Bitmap.createScaledBitmap(frame,f[0],f[1],true);try{return png(scaled,output,cancelled)+" · nearest keyframe to midpoint";}finally{if(scaled!=frame)scaled.recycle();}
        }catch(RuntimeException e){throw new IOException("Android could not decode this media.",e);}finally{if(frame!=null)frame.recycle();try{r.release();}catch(Exception ignored){}}
    }
}
