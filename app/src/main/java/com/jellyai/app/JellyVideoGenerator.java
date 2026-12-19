package com.jellyai.app;

import android.graphics.Bitmap;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import java.io.File;
import java.nio.ByteBuffer;

/** Local raster animation encoded to MP4 with Android's H.264 codec. */
public final class JellyVideoGenerator {
    private static final int W=320,H=320,FPS=12,FRAMES=48;
    private JellyVideoGenerator(){}
    private static final class State { int track=-1; boolean started=false; }

    public static void generate(File output,String prompt)throws Exception{
        MediaCodec encoder=null;MediaMuxer muxer=null;State state=new State();
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        try{
            MediaFormat format=MediaFormat.createVideoFormat("video/avc",W,H);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar);
            format.setInteger(MediaFormat.KEY_BIT_RATE,1100000);
            format.setInteger(MediaFormat.KEY_FRAME_RATE,FPS);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
            encoder=MediaCodec.createEncoderByType("video/avc");
            encoder.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);encoder.start();
            muxer=new MediaMuxer(output.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            for(int frame=0;frame<FRAMES;frame++){
                Bitmap bitmap=JellyArtGenerator.generateFrame(prompt,frame);
                byte[] bytes=toNV12(bitmap);bitmap.recycle();
                int input=encoder.dequeueInputBuffer(10000);
                while(input<0)input=encoder.dequeueInputBuffer(10000);
                ByteBuffer buffer=encoder.getInputBuffer(input);buffer.clear();buffer.put(bytes);
                encoder.queueInputBuffer(input,0,bytes.length,frame*1000000L/FPS,0);
                drain(encoder,muxer,info,state,false);
            }
            int input=encoder.dequeueInputBuffer(10000);
            while(input<0)input=encoder.dequeueInputBuffer(10000);
            encoder.queueInputBuffer(input,0,0,FRAMES*1000000L/FPS,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            drain(encoder,muxer,info,state,true);
            if(!state.started)throw new IllegalStateException("Encoder did not start muxer");
        }finally{
            if(encoder!=null){try{encoder.stop();}catch(Exception ignored){}try{encoder.release();}catch(Exception ignored){}}
            if(muxer!=null){try{if(state.started)muxer.stop();}catch(Exception ignored){}try{muxer.release();}catch(Exception ignored){}}
        }
    }

    private static void drain(MediaCodec encoder,MediaMuxer muxer,MediaCodec.BufferInfo info,State state,boolean end){
        boolean eos=false;
        while(!eos){
            int out=encoder.dequeueOutputBuffer(info,end?10000:0);
            if(out==MediaCodec.INFO_TRY_AGAIN_LATER){if(!end)break;continue;}
            if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                if(!state.started){state.track=muxer.addTrack(encoder.getOutputFormat());muxer.start();state.started=true;}
            }else if(out>=0){
                ByteBuffer data=encoder.getOutputBuffer(out);
                if(data!=null&&info.size>0&&state.started&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                    data.position(info.offset);data.limit(info.offset+info.size);muxer.writeSampleData(state.track,data,info);
                }
                eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                encoder.releaseOutputBuffer(out,false);
            }
        }
    }

    private static byte[] toNV12(Bitmap bitmap){
        Bitmap scaled=Bitmap.createScaledBitmap(bitmap,W,H,true);
        int[] pixels=new int[W*H];scaled.getPixels(pixels,0,W,0,0,W,H);
        if(scaled!=bitmap)scaled.recycle();
        byte[] out=new byte[W*H*3/2];int yi=0,uv=W*H;
        for(int row=0;row<H;row++)for(int col=0;col<W;col++){
            int c=pixels[row*W+col],r=(c>>16)&255,g=(c>>8)&255,b=c&255;
            int y=((66*r+129*g+25*b+128)>>8)+16;out[yi++]=(byte)Math.max(0,Math.min(255,y));
            if((row&1)==0&&(col&1)==0){
                int u=((-38*r-74*g+112*b+128)>>8)+128,v=((112*r-94*g-18*b+128)>>8)+128;
                out[uv++]=(byte)Math.max(0,Math.min(255,u));out[uv++]=(byte)Math.max(0,Math.min(255,v));
            }
        }
        return out;
    }
}
