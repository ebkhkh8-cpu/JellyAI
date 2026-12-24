package com.jellyai.desktop;

import ai.onnxruntime.*;
import java.nio.LongBuffer;
import java.nio.file.*;
import java.util.*;

final class DesktopModel {
    private final Path root;
    DesktopModel(Path root){this.root=root;}
    String generate(String prompt) throws Exception {
        Path model=root.resolve("models/jelly_sea.onnx"), tok=root.resolve("models/tokenizer.json");
        if(!Files.isRegularFile(model)||!Files.isRegularFile(tok))throw new IllegalStateException("Не найдена локальная модель. Установите пакет с папкой models.");
        ByteLevelBpeTokenizer tokenizer=new ByteLevelBpeTokenizer(Files.readString(tok));
        int[] encoded=tokenizer.encode("<|user|> "+prompt+" <|end|>\n<|assistant|>");
        ArrayList<Integer> ids=new ArrayList<>();for(int x:encoded)ids.add(x);
        ArrayList<Integer> out=new ArrayList<>();Random random=new Random();
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions();OrtSession session=env.createSession(model.toString(),options)){
            for(int step=0;step<192;step++){
                int start=Math.max(0,ids.size()-512),len=ids.size()-start;long[] input=new long[len];
                for(int i=0;i<len;i++)input[i]=ids.get(start+i);
                float[][][] logits;
                try(OnnxTensor tensor=OnnxTensor.createTensor(env,LongBuffer.wrap(input),new long[]{1,len});OrtSession.Result result=session.run(Collections.singletonMap("input_ids",tensor))){
                    logits=(float[][][])result.get(0).getValue();
                }
                float[] row=logits[0][logits[0].length-1];int best=0;for(int i=1;i<row.length;i++)if(row[i]>row[best])best=i;
                if(best==tokenizer.endId())break;out.add(best);ids.add(best);
            }
        }
        String answer=tokenizer.decode(out).trim();if(answer.isEmpty())throw new IllegalStateException("Модель вернула пустой ответ.");return answer;
    }
}