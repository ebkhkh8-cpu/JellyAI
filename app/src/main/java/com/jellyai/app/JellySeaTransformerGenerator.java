package com.jellyai.app;

import android.content.Context;
import ai.onnxruntime.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Offline 19.51M-parameter causal Transformer used by chat and JellyCode. */
public final class JellySeaTransformerGenerator {
    public interface ProgressListener { void onProgress(String status,String detail); }
    private final Context context;
    private final String modelId;
    private final String modeId;
    private volatile String lastError="Генерация ещё не запускалась.";
    private static final int MAX_CONTEXT=512, MAX_NEW=192;
    public JellySeaTransformerGenerator(Context c){this(c,"sea_transformer","");}
    public JellySeaTransformerGenerator(Context c,String selectedModelId,String selectedModeId){
        context=c.getApplicationContext();
        modelId=selectedModelId==null||selectedModelId.isEmpty()?"sea_transformer":selectedModelId;
        modeId=selectedModeId==null?"":selectedModeId;
    }
    public String getLastError(){return lastError;}
    public String generate(String prompt){return generate(prompt,"medium","",null);}
    public String generateCode(String prompt){return generateCode(prompt,"",null);}
    public String generateCode(String prompt,String history,ProgressListener listener){return run(prompt,true,"medium",history,listener);}
    public String generate(String prompt,String effort,String history,ProgressListener listener){return run(prompt,false,effort,history,listener);}
    public String generateWithKnowledge(String prompt,String effort,String history,String knowledge,ProgressListener listener){
        return run(prompt,false,effort,history,knowledge,listener);
    }

    private void report(ProgressListener l,String s,String d){if(l!=null)l.onProgress(s,d);}
    private String run(String prompt,boolean code,String effort,String history,ProgressListener listener){
        return run(prompt,code,effort,history,"",listener);
    }
    private String run(String prompt,boolean code,String effort,String history,String knowledge,ProgressListener listener){
        lastError="";
        if(prompt==null||prompt.trim().isEmpty()){lastError="Пустой запрос.";return null;}
        OrtSession session=null;OrtSession.SessionOptions options=null;
        try{
            report(listener,"Загружаю Sea Transformer","Открываю локальную ONNX-модель и BPE-токенизатор.");
            File model;
            JSONObject selectedConfig=JmodRuntime.modelConfig(context,modelId);
            if(!"sea_transformer".equals(modelId)){
                model=JmodRuntime.modelFile(context,modelId);
                if(model==null)throw new IOException("Выбранная JMOD-модель отключена, повреждена или не найдена.");
            }else{
                model=copyAsset("models/jelly_sea.onnx","jelly_sea.onnx");
            }
            String tokenizerJson=readAsset("models/tokenizer.json");
            ByteLevelBpeTokenizer tokenizer=new ByteLevelBpeTokenizer(tokenizerJson);
            StringBuilder chat=new StringBuilder();
            if(history!=null&&!history.trim().isEmpty()){
                for(String line:history.split("\n")){
                    String item=line.trim();
                    if(item.startsWith("Пользователь:")){
                        String body=item.substring("Пользователь:".length()).trim();
                        if(!body.isEmpty())chat.append("<|user|> ").append(body).append(" <|end|>\n");
                    }else if(item.startsWith("Ассистент:")){
                        String body=item.substring("Ассистент:".length()).trim();
                        if(!body.isEmpty())chat.append("<|assistant|> ").append(body).append(" <|end|>\n");
                    }
                }
            }
            String modePrefix=JmodRuntime.modePromptPrefix(context,modeId);
            String knowledgePrefix=(knowledge==null||knowledge.trim().isEmpty())?"":"Справочные фрагменты из локального кэша Wikipedia. Используй их только если они прямо относятся к вопросу. Если ответа в них нет, не выдумывай факт.\n"+knowledge.trim()+"\n\n";
            String userPrompt=(modePrefix.isEmpty()?"":modePrefix+"\n")+knowledgePrefix+(code?"Режим: обсуждение программирования. Ты компактная модель. Не выдумывай несуществующие результаты. Если не знаешь ответ, честно скажи об этом и задай уточняющий вопрос. Запрос: ":"")+prompt.trim();
            String prefix=chat.toString()+"<|user|> "+userPrompt+" <|end|>\n<|assistant|>";
            int contextLimit=selectedConfig==null?MAX_CONTEXT:selectedConfig.optInt("maxContext",MAX_CONTEXT);
            contextLimit=Math.max(16,Math.min(MAX_CONTEXT,contextLimit));
            int[] encoded=tokenizer.encode(prefix);
            if(encoded.length==0){lastError="Токенизатор не смог обработать запрос.";return null;}
            ArrayList<Integer> ids=new ArrayList<>();
            for(int i=Math.max(0,encoded.length-contextLimit);i<encoded.length;i++)ids.add(encoded[i]);
            OrtEnvironment env=OrtEnvironment.getEnvironment();options=new OrtSession.SessionOptions();
            options.setIntraOpNumThreads(Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors())));
            options.setInterOpNumThreads(1);
            session=env.createSession(model.getAbsolutePath(),options);
            ArrayList<Integer> output=new ArrayList<>();Random random=new Random();
            int limit="fast".equals(effort)?128:MAX_NEW;
            if(selectedConfig!=null)limit=Math.min(limit,selectedConfig.optInt("maxNewTokens",MAX_NEW));
            limit=Math.min(limit,JmodRuntime.modeMaxNewTokens(context,modeId,limit));
            limit=Math.max(16,Math.min(MAX_NEW,limit));
            for(int step=0;step<limit;step++){
                long[] input=new long[ids.size()];for(int i=0;i<input.length;i++)input[i]=ids.get(i);
                float[][][] logits;
                try(OnnxTensor tensor=OnnxTensor.createTensor(env,LongBuffer.wrap(input),new long[]{1,input.length});
                    OrtSession.Result result=session.run(Collections.singletonMap("input_ids",tensor))){
                    logits=(float[][][])result.get(0).getValue();
                }
                float[] nextLogits=logits[0][logits[0].length-1];
                int next=sample(nextLogits,random,output,tokenizer);
                if(next==tokenizer.endId())break;
                output.add(next);ids.add(next);
                if(ids.size()>contextLimit)ids.remove(0);
                if(output.size()>=24&&hasRepeatedTail(output,6,2))break;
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
    private int sample(float[] logits,Random random,List<Integer> generated,ByteLevelBpeTokenizer tokenizer){
        final int topK=Math.min(32,logits.length);
        final float temperature=0.72f;
        final float repetitionPenalty=1.12f;
        final double topP=0.92d;
        int[] ix=new int[topK];
        float[] val=new float[topK];
        Arrays.fill(ix,-1);
        Arrays.fill(val,Float.NEGATIVE_INFINITY);

        // Penalize only generated text, not the user's prompt/history.
        HashSet<Integer> repeated=new HashSet<>();
        for(int j=Math.max(0,generated.size()-64);j<generated.size();j++)repeated.add(generated.get(j));
        int tailA=generated.size()>1?generated.get(generated.size()-2):-1;
        int tailB=generated.size()>0?generated.get(generated.size()-1):-1;

        for(int i=0;i<logits.length;i++){
            if(i==tokenizer.padId()||i==tokenizer.userId()||i==tokenizer.assistantId()||tokenizer.isNonTextToken(i))continue;
            float score=logits[i];
            if(Float.isNaN(score)||Float.isInfinite(score))continue;
            if(repeated.contains(i))score=score>=0f?score/repetitionPenalty:score*repetitionPenalty;
            score/=temperature;

            // Block an already-generated trigram, but do not penalize ordinary
            // words merely because they appeared in the conversation prompt.
            if(tailA>=0&&tailB>=0){
                boolean repeatedTrigram=false;
                for(int j=0;j+2<generated.size()-1;j++){
                    if(generated.get(j)==tailA&&generated.get(j+1)==tailB&&generated.get(j+2)==i){
                        repeatedTrigram=true;break;
                    }
                }
                if(repeatedTrigram)continue;
            }
            for(int p=0;p<topK;p++)if(score>val[p]){
                for(int z=topK-1;z>p;z--){val[z]=val[z-1];ix[z]=ix[z-1];}
                val[p]=score;ix[p]=i;break;
            }
        }
        if(ix[0]<0)return tokenizer.endId();

        double max=val[0],sum=0d;
        double[] weights=new double[topK];
        for(int i=0;i<topK;i++){
            weights[i]=ix[i]<0?0d:Math.exp(val[i]-max);
            sum+=weights[i];
        }
        if(!(sum>0d)||Double.isInfinite(sum)||Double.isNaN(sum))return ix[0];

        // Nucleus sampling over the sorted top-K candidates.
        int kept=0;
        double cumulative=0d;
        for(int i=0;i<topK&&ix[i]>=0;i++){
            cumulative+=weights[i];
            kept++;
            if(cumulative/sum>=topP)break;
        }
        double pick=random.nextDouble()*cumulative;
        for(int i=0;i<kept;i++){
            pick-=weights[i];
            if(pick<=0d)return ix[i];
        }
        return ix[0];
    }
    private boolean hasRepeatedTail(List<Integer> ids,int n,int minimumEarlier){
        if(ids.size()<n*2)return false;
        int start=ids.size()-n,found=0;
        for(int i=0;i+n<=start;i++){
            boolean same=true;
            for(int j=0;j<n;j++)if(!ids.get(i+j).equals(ids.get(start+j))){same=false;break;}
            if(same&&++found>=minimumEarlier)return true;
        }
        return false;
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
