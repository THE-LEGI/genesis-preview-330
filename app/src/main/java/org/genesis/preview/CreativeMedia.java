package org.genesis.preview;

import java.io.*;
import java.util.function.BooleanSupplier;

/** Original procedural artwork and synthesized ambient audio. No model or internet. */
final class CreativeMedia {
    static final int SIDE=1024, RATE=22050, SECONDS=8;
    static int[] artwork(long seed,int side,BooleanSupplier cancelled)throws IOException{
        if(side<32||side>SIDE)throw new IOException("Invalid artwork dimensions.");
        java.util.Random random=new java.util.Random(seed);double shift=random.nextDouble()*6.283185307,tilt=random.nextDouble()*2-1;
        int[] pixels=new int[side*side];
        for(int y=0;y<side;y++){
            if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
            for(int x=0;x<side;x++){
                double u=(2.0*x-side)/side,v=(2.0*y-side)/side, r=Math.sqrt(u*u+v*v), a=Math.atan2(v,u);
                double glow=Math.exp(-2*r*r),rings=.5+.5*Math.cos(23*r+3*Math.sin(a*4+shift)+shift),wave=.5+.5*Math.sin(7*u+6*v*tilt+shift);
                int red=clamp(12+90*glow+82*rings*glow+30*wave), green=clamp(9+48*glow+56*wave*glow), blue=clamp(31+110*glow+70*rings*glow);
                pixels[y*side+x]=0xff000000|(red<<16)|(green<<8)|blue;
            }
        }return pixels;
    }
    private static int clamp(double x){return Math.max(0,Math.min(255,(int)Math.round(x)));}
    private static void le16(DataOutputStream w,int n)throws IOException{w.writeByte(n);w.writeByte(n>>>8);}
    private static void le32(DataOutputStream w,int n)throws IOException{le16(w,n);le16(w,n>>>16);}
    static void ambient(File out,long seed,BooleanSupplier cancelled)throws IOException{
        int frames=RATE*SECONDS,bytes=frames*2;double base=110+Math.floorMod(seed,81L),pi=2*Math.PI;
        try(DataOutputStream w=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(out)))){
            w.writeBytes("RIFF");le32(w,36+bytes);w.writeBytes("WAVEfmt ");le32(w,16);le16(w,1);le16(w,1);le32(w,RATE);le32(w,RATE*2);le16(w,2);le16(w,16);w.writeBytes("data");le32(w,bytes);
            for(int i=0;i<frames;i++){
                if((i&1023)==0&&cancelled.getAsBoolean())throw new IOException("Cancelled.");
                double t=i/(double)RATE,env=Math.min(1,Math.min(t,SECONDS-t)/1.5),mod=.7+.3*Math.sin(pi*.19*t);
                double sample=env*mod*(.35*Math.sin(pi*base*t)+.18*Math.sin(pi*base*1.5*t)+.10*Math.sin(pi*base*2.013*t));
                le16(w,(int)Math.round(sample*32767));
            }
            if(cancelled.getAsBoolean())throw new IOException("Cancelled.");
        }catch(IOException|RuntimeException e){out.delete();throw e;}
    }
}
