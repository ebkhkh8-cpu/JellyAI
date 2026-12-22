package com.jellyai.app;

import android.content.Context;
import ai.onnxruntime.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Offline 10.5M-parameter causal Transformer used by chat and JellyCode. */
public final class JellySeaTransformerGenerator {
    public interface ProgressListener { void onProgress(String status,String detail); }
    private final Context context;
    private volatile String lastError="Генерация ещё не запускалась.";
    private static final int MAX_CONTEXT=256, MAX_NEW=240;
    public JellySeaTransformerGenerator(Context c){context=c.getApplicationContext();}
    public String getLastError(){return lastError;}
    public String generate(String prompt){return generate(prompt,"medium","",null);}
    public String generateCode(String prompt){return generateCode(prompt,"",null);}
    public String generateCode(String prompt,String history,ProgressListener listener){return run(prompt,true,"medium",history,listener);}
    public String generate(String prompt,String effort,String history,ProgressListener listener){return run(prompt,false,effort,history,listener);}

    private void report(ProgressListener l,String s,String d){if(l!=null)l.onProgress(s,d);}
    private String run(String prompt,boolean code,String effort,String history,ProgressListener listener){
        lastError="";
        if(prompt==null||prompt.trim().isEmpty()){lastError="Пустой запрос.";return null;}
        OrtSession session=null;OrtSession.SessionOptions options=null;
        try{
            report(listener,"Загружаю Sea Transformer","Открываю локальную ONNX-модель и BPE-токенизатор.");
            File model=copyAsset("models/jelly_sea.onnx","jelly_sea.onnx");
            String tokenizerJson=readAsset("models/tokenizer.json");
            ByteLevelBpeTokenizer tokenizer=new ByteLevelBpeTokenizer(tokenizerJson);
            String normalizedHistory=history==null?"":history.trim().replace("Пользователь:","<|user|> ").replace("Ассистент:","<|assistant|> ");
            normalizedHistory=normalizedHistory.replace("\n<|assistant|>"," <|end|>\n<|assistant|>").replace("\n<|user|>"," <|end|>\n<|user|>");
            String userPrompt=(code?"Режим: обсуждение программирования. Ты компактная модель и пока не умеешь надёжно писать целые программы. Не выдумывай код; вежливо объясни ограничение и предложи обсудить идею. Запрос: ":"")+prompt.trim();
            String prefix=(normalizedHistory.isEmpty()?"":normalizedHistory+" <|end|>\n")+
                "<|user|> "+userPrompt+" <|end|>\n<|assistant|>";
            int[] encoded=tokenizer.encode(prefix);
            if(encoded.length==0){lastError="Токенизатор не смог обработать запрос.";return null;}
            ArrayList<Integer> ids=new ArrayList<>();
            for(int i=Math.max(0,encoded.length-MAX_CONTEXT);i<encoded.length;i++)ids.add(encoded[i]);
            OrtEnvironment env=OrtEnvironment.getEnvironment();options=new OrtSession.SessionOptions();
            options.setIntraOpNumThreads(Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors())));
            options.setInterOpNumThreads(1);
            session=env.createSession(model.getAbsolutePath(),options);
            ArrayList<Integer> output=new ArrayList<>();Random random=new Random();
            int limit="ultra".equals(effort)?MAX_NEW:("fast".equals(effort)?96:MAX_NEW);
            for(int step=0;step<limit;step++){
                long[] input=new long[ids.size()];for(int i=0;i<input.length;i++)input[i]=ids.get(i);
                float[][][] logits;
                try(OnnxTensor tensor=OnnxTensor.createTensor(env,LongBuffer.wrap(input),new long[]{1,input.length});
                    OrtSession.Result result=session.run(Collections.singletonMap("input_ids",tensor))){
                    logits=(float[][][])result.get(0).getValue();
                }
                float[] nextLogits=logits[0][logits[0].length-1];
                int next=sample(nextLogits,random,ids,tokenizer);
                if(next==tokenizer.endId())break;
                output.add(next);ids.add(next);
                if(ids.size()>MAX_CONTEXT)ids.remove(0);
                if(step%24==23)report(listener,"Генерирую ответ","Создано токенов: "+(step+1));
            }
            String answer=tokenizer.decode(output).trim();
            answer=answer.replace("<|assistant|>","").replace("<|user|>","").trim();
            if(answer.isEmpty()){lastError="Модель вернула пустой ответ.";return null;}
            report(listener,"Ответ готов","Sea Transformer завершила генерацию локально на устройстве.");
            return answer;
        }catch(Exception e){lastError=e.getClass().getSimpleName()+": "+(e.getMessage()==null?"ошибка модели":e.getMessage());return null;}
        finally{try{if(session!=null)session.close();}catch(Exception ignored){}try{if(options!=null)options.close();}catch(Exception ignored){}}
    }
    private int sample(float[] logits,Random random,List<Integer> recent,ByteLevelBpeTokenizer tokenizer){
        int k=8;int[] ix=new int[k];float[] val=new float[k];Arrays.fill(ix,-1);Arrays.fill(val,Float.NEGATIVE_INFINITY);
        for(int i=0;i<logits.length;i++){
            float score=logits[i]/0.85f;
            int repeat=0;
            for(int j=Math.max(0,recent.size()-64);j<recent.size();j++)if(recent.get(j)==i)repeat++;
            if(repeat>0)score=score>0?score/1.18f:score*1.18f;
            if(i==tokenizer.padId()||i==tokenizer.userId()||i==tokenizer.assistantId())score=Float.NEGATIVE_INFINITY;
            for(int p=0;p<k;p++)if(score>val[p]){for(int z=k-1;z>p;z--){val[z]=val[z-1];ix[z]=ix[z-1];}val[p]=score;ix[p]=i;break;}
        }
        double max=val[0],sum=0;double[] weights=new double[k];
        for(int i=0;i<k;i++){weights[i]=ix[i]<0?0:Math.exp((val[i]-max));sum+=weights[i];}
        double pick=random.nextDouble()*sum;for(int i=0;i<k;i++){pick-=weights[i];if(pick<=0&&ix[i]>=0)return ix[i];}
        return Math.max(0,ix[0]);
    }
    private String readAsset(String name)throws Exception{
        try(InputStream in=context.getAssets().open(name);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toString("UTF-8");
        }
    }
    private File copyAsset(String name,String targetName)throws Exception{
        File target=new File(context.getFilesDir(),targetName);
        if(target.exists()&&target.length()>1000000)return target;
        try(InputStream in=context.getAssets().open(name);FileOutputStream out=new FileOutputStream(target)){
            byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.flush();
        }
        if(target.length()<1000000)throw new IOException("ONNX-модель слишком маленькая или повреждена.");
        return target;
    }
}
