package com.jellyai.app;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/** Shared recurrent byte-level Sea 1.0 inference for chat and JellyCode. */
public final class JellySeaTextGenerator {
    private static final int MAX_NEW_BYTES = 192;
    private static final int MAX_PROMPT_BYTES = 96;
    private final Context context;
    private volatile String lastError = "Генерация ещё не запускалась.";

    private static final class StepOutput {
        final float[] logits;
        final float[] hidden;
        StepOutput(float[] logits, float[] hidden) {
            this.logits = logits;
            this.hidden = hidden;
        }
    }

    public String getLastError() { return lastError; }

    public JellySeaTextGenerator(Context context) {
        this.context = context.getApplicationContext();
    }

    public String generate(String prompt) {
        return generateInternal(prompt, false);
    }

    public String generateCode(String prompt) {
        return generateInternal(prompt, true);
    }

    private String generateInternal(String prompt, boolean codeMode) {
        lastError = "";
        if (prompt == null || prompt.trim().isEmpty()) {
            lastError = "Пустой запрос.";
            return null;
        }
        try {
            int hiddenSize = readHiddenSize();
            File modelFile = copyModelFromAssets();
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            try (OrtSession.SessionOptions options = new OrtSession.SessionOptions();
                 OrtSession session = env.createSession(modelFile.getAbsolutePath(), options)) {
                String prefix = codeMode
                    ? "Пользователь: Напиши код по запросу: " + prompt.trim() + "\nАссистент:"
                    : "Пользователь: " + prompt.trim() + "\nАссистент:";
                byte[] promptBytes = prefix.getBytes(StandardCharsets.UTF_8);
                int start = Math.max(0, promptBytes.length - MAX_PROMPT_BYTES);
                float[] hidden = new float[hiddenSize];
                float[] logits = null;

                // Prefill the GRU state one byte at a time.
                for (int i = start; i < promptBytes.length; i++) {
                    StepOutput step = runStep(env, session, promptBytes[i] & 0xff, hidden, hiddenSize);
                    hidden = step.hidden;
                    logits = step.logits;
                }
                if (logits == null) {
                    lastError = "Не удалось подготовить вход модели.";
                    return null;
                }

                ByteArrayOutputStream generated = new ByteArrayOutputStream();
                boolean previousNewline = false;
                for (int index = 0; index < MAX_NEW_BYTES; index++) {
                    int next = argmax(logits);
                    if (next == 0) break;
                    if (next == 10 && !codeMode) break;
                    if (next == 10 && previousNewline) break;
                    generated.write(next);
                    previousNewline = next == 10;
                    StepOutput step = runStep(env, session, next, hidden, hiddenSize);
                    hidden = step.hidden;
                    logits = step.logits;
                }
                if (generated.size() == 0) {
                    lastError = "Модель сразу выдала стоп-символ или пустой результат.";
                    return null;
                }

                String decoded;
                try {
                    decoded = StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(generated.toByteArray())).toString();
                } catch (CharacterCodingException badUtf8) {
                    lastError = "Модель сгенерировала некорректную последовательность UTF-8 (" + generated.size() + " байт).";
                    return null;
                }

                decoded = decoded.replace('\u0000', ' ');
                decoded = codeMode
                    ? decoded.replace("\r", "").trim()
                    : decoded.replaceAll("\\s+", " ").trim();

                if (codeMode ? decoded.length() < 8 : !isUsable(decoded)) {
                    lastError = "Выход модели слишком короткий или повреждённый (" + decoded.length() + " символов).";
                    return null;
                }
                return decoded;
            }
        } catch (Exception error) {
            String message = error.getMessage();
            lastError = error.getClass().getSimpleName()
                + (message == null || message.trim().isEmpty() ? "" : ": " + message);
            return null;
        }
    }

    private StepOutput runStep(OrtEnvironment env, OrtSession session, int token,
                               float[] hidden, int hiddenSize) throws Exception {
        try (OnnxTensor tokenTensor = OnnxTensor.createTensor(
                 env, LongBuffer.wrap(new long[]{token}), new long[]{1, 1});
             OnnxTensor hiddenTensor = OnnxTensor.createTensor(
                 env, FloatBuffer.wrap(hidden), new long[]{1, 1, hiddenSize})) {
            Map<String, OnnxTensor> inputs = new HashMap<>();
            inputs.put("token", tokenTensor);
            inputs.put("hidden", hiddenTensor);
            try (OrtSession.Result result = session.run(inputs)) {
                float[][] logits = (float[][]) result.get(0).getValue();
                float[][][] nextHidden = (float[][][]) result.get(1).getValue();
                return new StepOutput(logits[0], nextHidden[0][0]);
            }
        }
    }

    private int argmax(float[] values) {
        int best = 0;
        for (int i = 1; i < values.length; i++) {
            if (values[i] > values[best]) best = i;
        }
        return best;
    }

    private int readHiddenSize() throws Exception {
        try (InputStream in = context.getAssets().open("models/sea_model_latest.pt.json");
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return new JSONObject(out.toString("UTF-8")).getInt("hidden_size");
        }
    }

    private File copyModelFromAssets() throws Exception {
        File target = new File(context.getCacheDir(), "sea_model_latest.onnx");
        try (InputStream in = context.getAssets().open("models/sea_model_latest.onnx");
             FileOutputStream out = new FileOutputStream(target, false)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            out.flush();
        }
        return target;
    }

    private boolean isUsable(String text) {
        if (text.length() < 18 || text.length() > 400) return false;
        String[] words = text.split("\\s+");
        if (words.length < 3) return false;
        int useful = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c) || Character.isWhitespace(c)
                    || ",.!?:;—-()«»\"'".indexOf(c) >= 0) useful++;
        }
        return useful >= text.length() * 0.78;
    }
}
