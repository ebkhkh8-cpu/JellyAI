package com.jellyai.app;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.LongBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * Local byte-level GRU inference for JellyAI Sea 1.0.
 * The tiny experimental model is used only when the deterministic reply layer
 * has no answer; callers can fall back if generated text is not usable.
 */
public final class JellySeaTextGenerator {
    private static final int CONTEXT = 96;
    private static final int MAX_NEW_BYTES = 128;
    private final Context context;

    public JellySeaTextGenerator(Context context) {
        this.context = context.getApplicationContext();
    }

    public String generate(String prompt) {
        if (prompt == null || prompt.trim().isEmpty()) return null;
        try {
            File modelFile = copyModelFromAssets();
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            try (OrtSession.SessionOptions options = new OrtSession.SessionOptions();
                 OrtSession session = env.createSession(modelFile.getAbsolutePath(), options)) {
                byte[] promptBytes = (prompt.trim() + "\n").getBytes(StandardCharsets.UTF_8);
                ArrayList<Long> tokens = new ArrayList<>();
                int start = Math.max(0, promptBytes.length - CONTEXT);
                for (int i = start; i < promptBytes.length; i++) {
                    tokens.add((long) (promptBytes[i] & 0xff));
                }
                ByteArrayOutputStream generated = new ByteArrayOutputStream();
                String inputName = session.getInputNames().iterator().next();

                for (int step = 0; step < MAX_NEW_BYTES; step++) {
                    long[] input = new long[tokens.size()];
                    for (int i = 0; i < tokens.size(); i++) input[i] = tokens.get(i);
                    try (OnnxTensor tensor = OnnxTensor.createTensor(
                            env, LongBuffer.wrap(input), new long[]{1, input.length});
                         OrtSession.Result result = session.run(Collections.singletonMap(inputName, tensor))) {
                        float[][][] logits = (float[][][]) result.get(0).getValue();
                        float[] last = logits[0][logits[0].length - 1];
                        int next = 0;
                        for (int i = 1; i < last.length; i++) if (last[i] > last[next]) next = i;
                        if (next == 10 || next == 0) break;
                        generated.write(next);
                        tokens.add((long) next);
                        if (tokens.size() > CONTEXT) tokens.remove(0);
                    }
                }
                if (generated.size() == 0) return null;
                String decoded;
                try {
                    decoded = StandardCharsets.UTF_8.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(generated.toByteArray())).toString();
                } catch (CharacterCodingException badUtf8) {
                    return null;
                }
                decoded = decoded.replace('\u0000', ' ').replaceAll("\\s+", " ").trim();
                if (!isUsable(decoded)) return null;
                return decoded;
            }
        } catch (Exception ignored) {
            return null;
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
            if (Character.isLetter(c) || Character.isWhitespace(c) ||
                    ",.!?:;—-()«»\"'".indexOf(c) >= 0) useful++;
        }
        return useful >= text.length() * 0.78;
    }
}
