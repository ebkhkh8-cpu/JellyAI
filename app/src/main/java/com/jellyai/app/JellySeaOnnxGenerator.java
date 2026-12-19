package com.jellyai.app;

import ai.onnxruntime.*;
import android.graphics.Bitmap;
import java.io.File;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.*;

public final class JellySeaOnnxGenerator {
    private static final int SIZE=64, PATCH_DIM=192, TOKENS=32;
    private JellySeaOnnxGenerator(){}
    private static long[] tokenize(String prompt){
        long[] out=new long[TOKENS];
        String clean=prompt==null?"":prompt.toLowerCase(Locale.ROOT).trim();\n        String[] words=clean.isEmpty()?new String[0]:clean.split("\\s+");
        for(int w=0;w<Math.min(words.length,TOKENS);w++){
            long hash=0;int index=0;
            for(int cp:words[w].codePoints().toArray())hash+=(long)(++index)*cp;
            out[w]=1+(hash%4095);
        }
        return out;
    }
    public static Bitmap generate(File modelFile,String prompt)throws Exception{
        if(modelFile==null||!modelFile.isFile()||modelFile.length()<1024)
            throw new IllegalArgumentException("Файл модели JellySea не найден или повреждён.");
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options=new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors())));
        options.setInterOpNumThreads(1);
        OrtSession session=null;
        try{
            session=env.createSession(modelFile.getAbsolutePath(),options);
            long[] text=tokenize(prompt);
            float[][] patches=new float[64][PATCH_DIM];
            Random random=new Random();
            for(int i=0;i<64;i++){
                int length=i+1;
                float[] sequence=new float[length*PATCH_DIM];
                for(int p=0;p<i;p++)System.arraycopy(patches[p],0,sequence,p*PATCH_DIM,PATCH_DIM);
                try( OnnxTensor patchTensor=OnnxTensor.createTensor(env,FloatBuffer.wrap(sequence),new long[]{1,length,PATCH_DIM});
                     OnnxTensor tokenTensor=OnnxTensor.createTensor(env,LongBuffer.wrap(text),new long[]{1,TOKENS});
                     OrtSession.Result result=session.run(new HashMap<String,OnnxTensor>(){{put("target_patches",patchTensor);put("tokens",tokenTensor);}})){
                    float[][][] predicted=(float[][][])result.get(0).getValue();
                    float[] next=predicted[0][length-1];
                    for(int j=0;j<PATCH_DIM;j++)patches[i][j]=Math.max(-1f,Math.min(1f,next[j]+(float)random.nextGaussian()*0.10f));
                }
            }
            int[] pixels=new int[SIZE*SIZE];
            for(int py=0;py<8;py++)for(int px=0;px<8;px++){
                float[] patch=patches[py*8+px];
                for(int c=0;c<3;c++)for(int y=0;y<8;y++)for(int x=0;x<8;x++){
                    int value=Math.max(0,Math.min(255,Math.round((patch[c*64+y*8+x]*0.5f+0.5f)*255f)));
                    int at=(py*8+y)*SIZE+(px*8+x);
                    if(c==0)pixels[at]=0xff000000|(value<<16);
                    else if(c==1)pixels[at]=(pixels[at]&0xffff0000)|(value<<8);
                    else pixels[at]=(pixels[at]&0xffffff00)|value;
                }
            }
            Bitmap bitmap=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
            bitmap.setPixels(pixels,0,SIZE,0,0,SIZE,SIZE);
            return bitmap;
        }finally{if(session!=null)session.close();options.close();}
    }
}