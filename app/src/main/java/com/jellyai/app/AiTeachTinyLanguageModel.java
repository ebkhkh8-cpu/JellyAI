package com.jellyai.app;

import android.content.Context;
import java.io.*;
import java.util.*;

/**
 * Tiny from-scratch CBOW/softmax language-model training POC.
 *
 * This is genuine gradient-based training (cross-entropy + SGD), but it is
 * intentionally small and is NOT a ChatGPT-class Transformer. It learns local
 * word-context statistics from the bundled public-domain-style teaching
 * examples only, plus dialogue examples explicitly opted into by the user.
 */
public final class AiTeachTinyLanguageModel {
    private static final int DIM = 24;
    private static final int MAX_VOCAB = 192;
    private static final String CHECKPOINT = "aiteach/checkpoints/tiny-lm-v1.bin";
    private static final String[] CORPUS = {
        "привет я jellyai давай поговорим",
        "здравствуй рад начать разговор",
        "как дела у меня всё хорошо спасибо",
        "что такое нейронная сеть нейронная сеть учится находить закономерности в данных",
        "искусственный интеллект обрабатывает текст и находит связи между словами",
        "я могу объяснять понятия отвечать на вопросы и помогать с программированием",
        "программирование это создание инструкций для компьютера",
        "python java html css javascript используются для создания программ и сайтов",
        "html задаёт структуру страницы css отвечает за оформление javascript добавляет интерактивность",
        "переменная хранит значение функция выполняет набор инструкций",
        "алгоритм это последовательность шагов для решения задачи",
        "если ответ неизвестен лучше честно сказать об этом и уточнить вопрос",
        "обучение нейронной сети изменяет веса с помощью градиентного спуска",
        "ошибка модели измеряется функцией потерь",
        "данные для обучения должны быть качественными и разнообразными",
        "модель должна проверяться на примерах которые не использовались при обучении",
        "солнце это звезда в центре солнечной системы",
        "земля вращается вокруг солнца а луна вокруг земли",
        "вода состоит из молекул водорода и кислорода",
        "чехия находится в центральной европе столица чехии прага",
        "спасибо пожалуйста чем ещё могу помочь",
        "можешь уточнить что именно ты имеешь в виду",
        "давай разберём задачу по шагам",
        "сначала определим цель затем выберем подход и проверим результат",
        "код нужно читать проверять и исправлять ошибки",
        "калькулятор выполняет арифметические операции сложение вычитание умножение деление",
        "документ можно сохранить в файл и открыть позже",
        "изображение состоит из пикселей каждый пиксель хранит цвет",
        "кот это домашнее животное кошки любят играть и отдыхать",
        "мем сочетает изображение и короткий текст чтобы передать шутку",
        "hello i am jellyai let's talk",
        "a neural network learns patterns by updating its weights",
        "a function is a reusable block of code",
        "good code is readable tested and maintainable",
        "ask a clear question and provide useful context",
        "the model should not invent facts when it is uncertain"
    };

    private AiTeachTinyLanguageModel() {}

    public static final class TrainingResult {
        public final long steps;
        public final double averageLoss;
        public final int vocabSize;
        TrainingResult(long steps, double averageLoss, int vocabSize) {
            this.steps = steps; this.averageLoss = averageLoss; this.vocabSize = vocabSize;
        }
    }

    public static TrainingResult train(Context context, int epochs) throws IOException { return train(context, epochs, new String[0]); }

    public static TrainingResult train(Context context, int epochs, String[] extraExamples) throws IOException {
        File root = new File(context.getFilesDir(), "aiteach/checkpoints");
        if (!root.exists() && !root.mkdirs()) throw new IOException("Cannot create checkpoint folder");
        List<List<String>> sentences = new ArrayList<>();
        Map<String,Integer> counts = new HashMap<>();
        for (String line : CORPUS) {
            List<String> tokens = tokenize(line);
            if (tokens.size() < 3) continue;
            sentences.add(tokens);
            for (String token : tokens) counts.put(token, counts.getOrDefault(token, 0) + 1);
        }
        // Include opt-in AiTeach examples in the vocabulary before training, rather than mapping
        // every new dialogue/grammar/image word to <unk>.
        if (extraExamples != null) {
            for (String example : extraExamples) {
                List<String> tokens = tokenize(example == null ? "" : example);
                if (tokens.size() < 2) continue;
                sentences.add(tokens);
                for (String token : tokens) counts.put(token, counts.getOrDefault(token, 0) + 1);
            }
        }

        List<String> vocab = new ArrayList<>(counts.keySet());
        vocab.sort((a,b) -> {
            int byCount = Integer.compare(counts.get(b), counts.get(a));
            return byCount != 0 ? byCount : a.compareTo(b);
        });
        if (vocab.size() > MAX_VOCAB - 1) vocab = new ArrayList<>(vocab.subList(0, MAX_VOCAB - 1));
        vocab.add(0, "<unk>");
        Map<String,Integer> ids = new HashMap<>();
        for (int i=0;i<vocab.size();i++) ids.put(vocab.get(i), i);

        int n = vocab.size();
        float[] input = new float[n * DIM];
        float[] output = new float[n * DIM];
        float[] bias = new float[n];
        File checkpoint = new File(context.getFilesDir(), CHECKPOINT);
        boolean resumed = load(checkpoint, vocab, input, output, bias);
        if (!resumed) {
            Random random = new Random(7331L);
            for (int i=0;i<input.length;i++) input[i] = (random.nextFloat()-0.5f)*0.08f;
            for (int i=0;i<output.length;i++) output[i] = (random.nextFloat()-0.5f)*0.08f;
        }

        double lossSum = 0;
        long steps = 0;
        float[] hidden = new float[DIM];
        float[] gradHidden = new float[DIM];
        float[] probs = new float[n];
        int[] contextIds = new int[2];
        final float learningRate = 0.035f;

        for (int epoch=0; epoch<Math.max(1, epochs); epoch++) {
            for (List<String> sentence : sentences) {
                int[] seq = new int[sentence.size()];
                for (int i=0;i<seq.length;i++) seq[i] = ids.getOrDefault(sentence.get(i), 0);
                for (int pos=1; pos<seq.length; pos++) {
                    int count = 0;
                    if (pos-1 >= 0) contextIds[count++] = seq[pos-1];
                    if (pos-2 >= 0) contextIds[count++] = seq[pos-2];
                    Arrays.fill(hidden, 0f);
                    for (int c=0;c<count;c++) {
                        int base=contextIds[c]*DIM;
                        for(int d=0;d<DIM;d++) hidden[d] += input[base+d]/count;
                    }

                    float maxLogit = -Float.MAX_VALUE;
                    int target=seq[pos];
                    for(int v=0;v<n;v++) {
                        int base=v*DIM;
                        float logit=bias[v];
                        for(int d=0;d<DIM;d++) logit += output[base+d]*hidden[d];
                        probs[v]=logit;
                        if(logit>maxLogit) maxLogit=logit;
                    }
                    double denom=0;
                    for(int v=0;v<n;v++){ probs[v]=(float)Math.exp(probs[v]-maxLogit); denom+=probs[v]; }
                    float targetProb=0;
                    for(int v=0;v<n;v++){ probs[v]/=(float)denom; if(v==target)targetProb=probs[v]; }
                    lossSum += -Math.log(Math.max(1e-9f,targetProb));
                    Arrays.fill(gradHidden,0f);

                    for(int v=0;v<n;v++) {
                        float grad=probs[v]-(v==target?1f:0f);
                        int base=v*DIM;
                        for(int d=0;d<DIM;d++) {
                            gradHidden[d] += grad*output[base+d];
                            output[base+d] -= learningRate*grad*hidden[d];
                        }
                        bias[v] -= learningRate*grad;
                    }
                    for(int c=0;c<count;c++) {
                        int base=contextIds[c]*DIM;
                        for(int d=0;d<DIM;d++) input[base+d] -= learningRate*gradHidden[d]/count;
                    }
                    steps++;
                }
            }
        }
        save(checkpoint, vocab, input, output, bias);
        return new TrainingResult(steps, steps==0?0:lossSum/steps, n);
    }

    private static List<String> tokenize(String text) {
        String[] parts = text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim().split("\\s+");
        List<String> out = new ArrayList<>();
        for(String p:parts) if(!p.isEmpty()) out.add(p);
        return out;
    }

    private static boolean load(File file, List<String> vocab, float[] input, float[] output, float[] bias) {
        if(!file.isFile()) return false;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if(in.readInt()!=1) return false;
            int oldN=in.readInt();
            if(oldN<1 || oldN>10000 || in.readInt()!=DIM) return false;
            List<String> oldVocab=new ArrayList<>();
            for(int i=0;i<oldN;i++) oldVocab.add(in.readUTF());
            float[] oldInput=new float[oldN*DIM], oldOutput=new float[oldN*DIM], oldBias=new float[oldN];
            for(int i=0;i<oldInput.length;i++) oldInput[i]=in.readFloat();
            for(int i=0;i<oldOutput.length;i++) oldOutput[i]=in.readFloat();
            for(int i=0;i<oldBias.length;i++) oldBias[i]=in.readFloat();
            Map<String,Integer> newIds=new HashMap<>();
            for(int i=0;i<vocab.size();i++) newIds.put(vocab.get(i),i);
            int copied=0;
            for(int old=0;old<oldVocab.size();old++){
                Integer now=newIds.get(oldVocab.get(old));
                if(now==null) continue;
                System.arraycopy(oldInput,old*DIM,input,now*DIM,DIM);
                System.arraycopy(oldOutput,old*DIM,output,now*DIM,DIM);
                bias[now]=oldBias[old];copied++;
            }
            return copied>0;
        } catch(Exception ignored) { return false; }
    }

    private static void save(File file, List<String> vocab, float[] input, float[] output, float[] bias) throws IOException {
        File temp=new File(file.getParentFile(), file.getName()+".tmp");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))) {
            out.writeInt(1); out.writeInt(vocab.size()); out.writeInt(DIM);
            for(String token:vocab) out.writeUTF(token);
            for(float v:input) out.writeFloat(v);
            for(float v:output) out.writeFloat(v);
            for(float v:bias) out.writeFloat(v);
            out.flush();
        }
        if(file.exists() && !file.delete()) throw new IOException("Cannot replace checkpoint");
        if(!temp.renameTo(file)) throw new IOException("Cannot commit checkpoint");
    }
}
