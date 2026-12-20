package com.jellyai.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * Safe, declarative JellyAI mod loader.
 * Mods are data-only manifests: no Java, scripts, reflection, shell, network or prompt overrides.
 * Unknown fields and capabilities are rejected. The host app implements each capability itself.
 */
public final class SafeModManager {
    public static final String FORMAT = "jellyai.mod.v1";
    public static final String CAP_EXPORT_CODE_FILE = "jcode.export_file";
    public static final String CAP_ULTRA_PLANNER = "jellyai.ultra.planner";
    public static final String CAP_INF_THINKING = "jellyai.infthinking.review";
    private static final int MAX_BYTES = 256 * 1024;
    private static final Set<String> ROOT_KEYS = new HashSet<>(Arrays.asList(
            "format", "id", "name", "version", "description", "capabilities"
    ));
    private static final Set<String> ALLOWED_CAPABILITIES = new HashSet<>(Arrays.asList(
            CAP_EXPORT_CODE_FILE,
            CAP_ULTRA_PLANNER,
            CAP_INF_THINKING
    ));

    private SafeModManager() {}

    public static JSONObject validate(File file) throws Exception {
        if (file == null || !file.isFile()) throw new Exception("Файл мода не найден");
        if (file.length() <= 0 || file.length() > MAX_BYTES) throw new Exception("Размер .jmod должен быть от 1 байта до 256 КБ");
        byte[] bytes;
        try (InputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > MAX_BYTES) throw new Exception("Мод слишком большой");
                out.write(buffer, 0, n);
            }
            bytes = out.toByteArray();
        }
        String raw = new String(bytes, StandardCharsets.UTF_8);
        JSONObject manifest;
        try { manifest = new JSONObject(raw); }
        catch (Exception e) { throw new Exception("Мод должен быть корректным JSON-манифестом"); }

        Iterator<String> keys = manifest.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!ROOT_KEYS.contains(key)) throw new Exception("Запрещённое или неизвестное поле: " + key);
        }
        if (!FORMAT.equals(manifest.optString("format"))) throw new Exception("Неизвестный формат мода");
        String id = manifest.optString("id", "");
        if (!id.matches("[a-z0-9][a-z0-9._-]{2,47}")) throw new Exception("Некорректный ID мода");
        requireText(manifest, "name", 48);
        requireText(manifest, "version", 16);
        requireText(manifest, "description", 240);

        JSONArray caps = manifest.optJSONArray("capabilities");
        if (caps == null || caps.length() == 0 || caps.length() > 8) throw new Exception("У мода нет допустимых возможностей");
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < caps.length(); i++) {
            String capability = caps.optString(i, "");
            if (!ALLOWED_CAPABILITIES.contains(capability)) {
                throw new Exception("Возможность не разрешена: " + capability);
            }
            if (!seen.add(capability)) throw new Exception("Повторяющаяся возможность: " + capability);
        }
        return manifest;
    }

    private static void requireText(JSONObject object, String key, int max) throws Exception {
        String value = object.optString(key, "").trim();
        if (value.isEmpty() || value.length() > max) throw new Exception("Некорректное поле: " + key);
    }

    public static boolean isCapabilityEnabled(Context context, String capability) {
        if (!ALLOWED_CAPABILITIES.contains(capability)) return false;
        File dir = new File(context.getFilesDir(), "mods");
        File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".jmod"));
        if (files == null) return false;
        for (File file : files) {
            try {
                JSONArray caps = validate(file).optJSONArray("capabilities");
                if (caps == null) continue;
                for (int i = 0; i < caps.length(); i++) {
                    if (capability.equals(caps.optString(i))) return true;
                }
            } catch (Exception ignored) {
                // Invalid mods are never loaded.
            }
        }
        return false;
    }
}
