package com.jellyai.app;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.json.JSONObject;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/** Shared recurrent byte-level Sea 1.0 inference for chat and JellyCode. */
public final class JellySeaTextGenerator {
    private static final int MAX_NEW_BYTES = 640;
    private static final int MAX_PROMPT_BYTES = 384;
    private static final byte[] END_MARKER = "\n<|end|>".getBytes(StandardCharsets.UTF_8);
    private static final byte[] NEXT_USER = "\nПользователь:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] NEXT_ASSISTANT = "\nАссистент:".getBytes(StandardCharsets.UTF_8);
    private final Context context;
    private volatile String lastError = "Генерация ещё не запускалась.";

    private static final class StepOutput {
        final float[] logits;
        final float[] hidden;
        StepOutput(float[] logits,float[] hidden){this.logits=logits;this.hidden=hidden;}
    }

    public interface ProgressListener { void onProgress(String status, String detail); }
    public String getLastError(){return lastError;}
    public JellySeaTextGenerator(Context context){this.context=context.getApplicationContext();}
    public String generate(String prompt){return generate(prompt,"medium");}
    public String generate(String prompt,String effort){return generate(prompt,effort,"",null);}
    public String generate(String prompt,String effort,String conversationContext,ProgressListener listener){
        return "deep".equals(effort)?generateDeep(prompt,false,effort,conversationContext,listener)
            :generateInternal(prompt,false,effort,conversationContext,listener);
    }
    public String generateCode(String prompt){return generateInternal(prompt,true,"medium","",null);}
    public String generateCode(String prompt,String conversationContext,ProgressListener listener){
        String effort=context.getSharedPreferences("jelly_settings",0).getString("reasoning_level","medium");
        return "deep".equals(effort)?generateDeep(prompt,true,effort,conversationContext,listener)
            :generateInternal(prompt,true,effort,conversationContext,listener);
    }

    private String generateDeep(String prompt,boolean codeMode,String effort,String history,ProgressListener listener){
        report(listener,"Первый проход","Формирую первоначальный вариант ответа.");
        String first=generateInternal(prompt,codeMode,effort,history,listener);
        if(first==null)return null;
        report(listener,"Дополнительная проверка","Повторно генерирую вариант и сравниваю, какой лучше связан с исходным вопросом.");
        String second=generateInternal(prompt,codeMode,effort,history,listener);
        if(second==null)return first;
        return relevanceScore(prompt,second)>relevanceScore(prompt,first)?second:first;
    }

    private int relevanceScore(String prompt,String answer){
        String[] words=prompt.toLowerCase(java.util.Locale.ROOT).replace('ё','е').split("[^а-яa-z0-9]+");
        String text=answer.toLowerCase(java.util.Locale.ROOT).replace('ё','е');
        int score=0;
        for(String word:words){
            if(word.length()<4||word.matches("что|когда|почему|зачем|какой|какая|какие|расскажи|объясни|можешь|сделай|напиши|такое|будет|мне|тебе|это|есть|для|про|как"))continue;
            if(text.contains(word))score+=3;
            else if(word.length()>5&&text.contains(word.substring(0,word.length()-2)))score++;
        }
        if(answer.length()<12)score-=2;
        return score;
    }

    private void report(ProgressListener listener,String status,String detail){if(listener!=null)listener.onProgress(status,detail);}
    private String generateInternal(String prompt,boolean codeMode,String effort,String conversationContext,ProgressListener listener){
        lastError="";
        if(prompt==null||prompt.trim().isEmpty()){lastError="Пустой запрос.";return null;}
        try{
            report(listener,"Подготавливаю модель","Загружаю локальные веса JellyAI Sea и параметры генерации.");
            int hiddenSize=readHiddenSize();
            File modelFile=copyModelFromAssets();
            OrtEnvironment env=OrtEnvironment.getEnvironment();
            try(OrtSession.SessionOptions options=new OrtSession.SessionOptions();
                OrtSession session=env.createSession(modelFile.getAbsolutePath(),options)){
                String cleanPrompt=prompt.trim();
                String history=conversationContext==null?"":conversationContext.trim();
                report(listener,"Анализирую запрос","Текущий запрос: «"+cleanPrompt+"». Проверяю последние сообщения диалога.");
                String modePrefix=codeMode?"Режим: программирование\n":"";
                String prefix=(history.isEmpty()?"":history+"\n")+modePrefix+"Пользователь: "+cleanPrompt+"\nАссистент:";
                byte[] promptBytes=prefix.getBytes(StandardCharsets.UTF_8);
                int start=Math.max(0,promptBytes.length-MAX_PROMPT_BYTES);
                float[] hidden=new float[hiddenSize];
                float[] logits=null;
                report(listener,"Учитываю контекст","Передаю текст запроса и доступную историю в локальную модель.");
                for(int i=start;i<promptBytes.length;i++){
                    StepOutput step=runStep(env,session,promptBytes[i]&0xff,hidden,hiddenSize);
                    hidden=step.hidden;logits=step.logits;
                }
                if(logits==null){lastError="Не удалось подготовить вход модели.";return null;}

                report(listener,"Формирую ответ","Sea генерирует продолжение текста на основе своих обученных весов.");
                ByteArrayOutputStream generated=new ByteArrayOutputStream();
                Random random=new Random();
                int outputLimit="ultra".equals(effort)?MAX_NEW_BYTES:("strong".equals(effort)||"inf".equals(effort)||"deep".equals(effort)||"max".equals(effort)?480:320);
                for(int index=0;index<outputLimit;index++){
                    int next=sampleTopK(logits,generated,random);
                    if(next==0)break;
                    generated.write(next);
                    if(index>0&&index%96==0)report(listener,"Продолжаю генерацию","Сформировано примерно "+generated.size()+" байт текста; проверяю маркер завершения.");
                    byte[] current=generated.toByteArray();
                    if(endsWith(current,END_MARKER)||endsWith(current,NEXT_USER)||endsWith(current,NEXT_ASSISTANT))break;
                    StepOutput step=runStep(env,session,next,hidden,hiddenSize);
                    hidden=step.hidden;logits=step.logits;
                }
                String decoded=StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.IGNORE)
                    .onUnmappableCharacter(CodingErrorAction.IGNORE)
                    .decode(ByteBuffer.wrap(generated.toByteArray())).toString();
                decoded=cleanResponse(decoded);
                report(listener,"Проверяю ответ","Убираю служебные маркеры и проверяю, что ответ не пустой.");
                if("inf".equals(effort)&&(decoded.contains("\nПользователь:")||decoded.contains("\nАссистент:")||decoded.startsWith(cleanPrompt))){
                    lastError="INF проверка обнаружила утечку служебного текста. Ответ отклонён.";
                    return null;
                }
                if(decoded.isEmpty()){lastError="Модель не сформировала ответ. Попробуй переформулировать запрос.";return null;}
                report(listener,"Ответ готов","Генерация завершена. Ответ передан в чат.");
                return decoded;
            }
        }catch(Exception error){
            String message=error.getMessage();
            lastError=error.getClass().getSimpleName()+(message==null||message.trim().isEmpty()?"":": "+message);
            return null;
        }
    }

    private String cleanResponse(String value){
        String text=value.replace('\u0000',' ').replace("\r","").trim();
        int end=text.indexOf("\n<|end|>");
        if(end>=0)text=text.substring(0,end).trim();
        int user=text.indexOf("\nПользователь:");
        if(user>=0)text=text.substring(0,user).trim();
        int assistant=text.indexOf("\nАссистент:");
        if(assistant>=0)text=text.substring(0,assistant).trim();
        while(text.startsWith("Ассистент:"))text=text.substring("Ассистент:".length()).trim();
        if(text.startsWith("Пользователь:"))text=text.substring("Пользователь:".length()).trim();
        return text;
    }

    private boolean endsWith(byte[] data,byte[] suffix){
        if(data.length<suffix.length)return false;
        int offset=data.length-suffix.length;
        for(int i=0;i<suffix.length;i++)if(data[offset+i]!=suffix[i])return false;
        return true;
    }

    private int sampleTopK(float[] logits,ByteArrayOutputStream generated,Random random){
        final int topK=("deep".equals(context.getSharedPreferences("jelly_settings",0).getString("reasoning_level","medium")))?2:3;
        final double temperature=topK==2?0.68:0.82;
        int[] indexes=new int[topK];
        double[] values=new double[topK];
        for(int i=0;i<topK;i++){indexes[i]=-1;values[i]=Double.NEGATIVE_INFINITY;}
        for(int token=1;token<logits.length;token++){
            double score=logits[token]/temperature;
            byte[] recent=generated.toByteArray();
            int repeats=0;
            for(int j=Math.max(0,recent.length-24);j<recent.length;j++)if((recent[j]&0xff)==token)repeats++;
            if(repeats>=3)score-=0.55*(repeats-2);
            for(int slot=0;slot<topK;slot++){
                if(score>values[slot]){
                    for(int move=topK-1;move>slot;move--){values[move]=values[move-1];indexes[move]=indexes[move-1];}
                    values[slot]=score;indexes[slot]=token;break;
                }
            }
        }
        double max=values[0],sum=0;
        double[] weights=new double[topK];
        for(int i=0;i<topK;i++){weights[i]=indexes[i]<0?0:Math.exp(values[i]-max);sum+=weights[i];}
        double pick=random.nextDouble()*sum;
        for(int i=0;i<topK;i++){pick-=weights[i];if(pick<=0&&indexes[i]>=0)return indexes[i];}
        return indexes[0]>0?indexes[0]:0;
    }

    private StepOutput runStep(OrtEnvironment env,OrtSession session,int token,float[] hidden,int hiddenSize)throws Exception{
        try(OnnxTensor tokenTensor=OnnxTensor.createTensor(env,LongBuffer.wrap(new long[]{token}),new long[]{1,1});
            OnnxTensor hiddenTensor=OnnxTensor.createTensor(env,FloatBuffer.wrap(hidden),new long[]{1,1,hiddenSize})){
            Map<String,OnnxTensor> inputs=new HashMap<>();
            inputs.put("token",tokenTensor);inputs.put("hidden",hiddenTensor);
            try(OrtSession.Result result=session.run(inputs)){
                float[][] logits=(float[][])result.get(0).getValue();
                float[][][] nextHidden=(float[][][])result.get(1).getValue();
                return new StepOutput(logits[0],nextHidden[0][0]);
            }
        }
    }

    private int readHiddenSize()throws Exception{
        try(InputStream in=context.getAssets().open("models/sea_model_latest.pt.json");
            ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[4096];int count;
            while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
            return new JSONObject(out.toString("UTF-8")).getInt("hidden_size");
        }
    }

    private File copyModelFromAssets()throws Exception{
        File target=new File(context.getCacheDir(),"sea_model_latest.onnx");
        try(InputStream in=context.getAssets().open("models/sea_model_latest.onnx");
            FileOutputStream out=new FileOutputStream(target,false)){
            byte[] buffer=new byte[8192];int read;
            while((read=in.read(buffer))!=-1)out.write(buffer,0,read);
            out.flush();
        }
        return target;
    }
}
