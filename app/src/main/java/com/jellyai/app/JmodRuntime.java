package com.jellyai.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;

/** Data-only JMOD runtime. Community packages never execute code. */
public final class JmodRuntime {
    private JmodRuntime() {}
    public static JSONObject activeTheme(Context c) { return selectedContribution(c, "theme", "active_jmod_theme"); }
    public static JSONObject activeUiLayout(Context c) { return selectedContribution(c, "ui_layout", "active_jmod_ui"); }
    public static JSONArray availableThemes(Context c) { return contributions(c, "theme"); }
    public static JSONArray availableUiLayouts(Context c) { return contributions(c, "ui_layout"); }

    private static boolean enabled(Context c, File mod) {
        return !mod.getName().endsWith(".installing") &&
            c.getSharedPreferences("jelly_settings", 0).getBoolean("jmod_enabled_" + mod.getName(), true);
    }
    private static JSONArray contributions(Context c, String... types) {
        JSONArray out = new JSONArray();
        File root = new File(c.getFilesDir(), "mods");
        File[] mods = root.listFiles(File::isDirectory);
        if (mods == null) return out;
        Arrays.sort(mods, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File mod : mods) {
            if (!enabled(c, mod)) continue;
            try {
                File mf = new File(mod, "manifest.json");
                if (!mf.isFile() || mf.length() <= 0 || mf.length() > 256 * 1024) continue;
                JSONObject manifest = new JSONObject(new String(Files.readAllBytes(mf.toPath()), StandardCharsets.UTF_8));
                if (!JmodPackageValidator.FORMAT.equals(manifest.optString("format"))) continue;
                JSONArray items = manifest.optJSONArray("contributions");
                if (items == null) continue;
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item == null || !matches(item.optString("type"), types)) continue;
                    String config = item.optString("config", "");
                    if (config.isEmpty()) continue;
                    File cf = safeFile(mod, config);
                    if (cf == null || !cf.isFile() || cf.length() > 64 * 1024) continue;
                    JSONObject data = new JSONObject(new String(Files.readAllBytes(cf.toPath()), StandardCharsets.UTF_8));
                    data.put("_modId", manifest.optString("id"));
                    data.put("_contributionId", item.optString("id"));
                    data.put("_modelId", manifest.optString("id") + ":" + item.optString("id"));
                    data.put("_modeId", manifest.optString("id") + ":" + item.optString("id"));
                    data.put("_type", item.optString("type"));
                    data.put("_displayName", item.optString("displayName", manifest.optString("name")));
                    data.put("_modDirectory", mod.getName());
                    out.put(data);
                }
            } catch (Exception ignored) { }
        }
        return out;
    }
    private static boolean matches(String value, String[] values) {
        for (String item : values) if (item.equals(value)) return true;
        return false;
    }
    private static File safeFile(File root, String relative) {
        try {
            if (relative == null || relative.isEmpty() || relative.startsWith("/") || relative.indexOf('\\') >= 0) return null;
            File file = new File(root, relative);
            String base = root.getCanonicalPath() + File.separator;
            return file.getCanonicalPath().startsWith(base) ? file : null;
        } catch (Exception ignored) { return null; }
    }
    private static JSONObject selectedContribution(Context c, String type, String preference) {
        JSONArray all = contributions(c, type);
        String selected = c.getSharedPreferences("jelly_settings", 0).getString(preference, "");
        if (!selected.isEmpty()) {
            for (int i = 0; i < all.length(); i++) {
                JSONObject item = all.optJSONObject(i);
                if (item != null && selected.equals(item.optString("_modId") + ":" + item.optString("_contributionId"))) return item;
            }
        }
        return null;
    }
    public static JSONArray availableModels(Context c) { return contributions(c, "onnx_model", "model_provider"); }
    public static JSONArray availableModes(Context c) { return contributions(c, "mode_profile"); }
    public static File modelFile(Context c, String modelId) {
        if (modelId == null || modelId.isEmpty() || "sea_transformer".equals(modelId)) return null;
        JSONObject model = modelConfig(c, modelId);
        if (model == null) return null;
        File root = new File(new File(c.getFilesDir(), "mods"), model.optString("_modDirectory"));
        File file = safeFile(root, model.optString("modelFile", ""));
        return file != null && file.isFile() && file.length() >= 1024 * 1024 && file.length() <= 128L * 1024 * 1024 ? file : null;
    }
    public static JSONObject modelConfig(Context c, String modelId) {
        JSONArray models = availableModels(c);
        for (int i = 0; i < models.length(); i++) {
            JSONObject item = models.optJSONObject(i);
            if (item != null && modelId != null && modelId.equals(item.optString("_modelId"))) return item;
        }
        return null;
    }
    public static String modelDisplayName(Context c, String modelId) {
        JSONObject model = modelConfig(c, modelId);
        return model == null ? "JellyAI Sea 1.0" : text(model, "displayName", model.optString("_displayName", "Модель JMOD"));
    }
    public static JSONObject modeConfig(Context c, String modeId) {
        JSONArray modes = availableModes(c);
        for (int i = 0; i < modes.length(); i++) {
            JSONObject item = modes.optJSONObject(i);
            if (item != null && modeId != null && modeId.equals(item.optString("_modeId"))) return item;
        }
        return null;
    }
    public static String modePromptPrefix(Context c, String modeId) {
        JSONObject mode = modeConfig(c, modeId);
        if (mode == null) return "";
        String style = mode.optString("style", "neutral");
        if ("concise".equals(style)) return "Стиль ответа: кратко и по существу.";
        if ("creative".equals(style)) return "Стиль ответа: творческий, предлагай оригинальные безопасные идеи.";
        if ("study".equals(style)) return "Стиль ответа: учебный, объясняй последовательно и приводи понятные примеры.";
        if ("formal".equals(style)) return "Стиль ответа: нейтральный деловой язык.";
        if ("code".equals(style)) return "Стиль ответа: помогай с программированием, поясняй решения и ограничения.";
        if ("brainstorm".equals(style)) return "Стиль ответа: предложи несколько разных безопасных вариантов и сравни их.";
        if ("direct".equals(style)) return "Стиль ответа: говори прямо и естественно, без канцелярита, шаблонных вступлений и лишних нравоучений. Мат и разговорная лексика допустимы, если уместны. Не выдумывай факты.";
        if ("security_research".equals(style)) return "Стиль ответа: отвечай как технический учебный материал по кибербезопасности. Разбирай принципы работы угроз, индикаторы компрометации, обнаружение, анализ журналов, безопасные лабораторные симуляции и меры защиты. Не превращай объяснение в инструкции по созданию вредоносного ПО или атаке на чужие системы.";
        return "";
    }
    public static int modeMaxNewTokens(Context c, String modeId, int fallback) {
        JSONObject mode = modeConfig(c, modeId);
        if (mode == null) return fallback;
        int value = mode.optInt("maxNewTokens", fallback);
        return value >= 16 && value <= 384 ? value : fallback;
    }
    public static String modeDisplayName(Context c, String modeId) {
        JSONObject mode = modeConfig(c, modeId);
        return mode == null ? "Стандартный" : text(mode, "displayName", mode.optString("_displayName", "Режим JMOD"));
    }
    public static int integer(JSONObject config, String key, int fallback, int min, int max) {
        if (config == null) return fallback;
        int value = config.optInt(key, fallback);
        return value < min || value > max ? fallback : value;
    }
    public static int color(JSONObject config, String key, int fallback) {
        if (config == null) return fallback;
        String raw = config.optString(key, "").trim();
        if (!raw.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) return fallback;
        try {
            long parsed = Long.parseLong(raw.substring(1), 16);
            if (raw.length() == 7) parsed |= 0xff000000L;
            return (int) parsed;
        } catch (Exception ignored) { return fallback; }
    }
    public static String text(JSONObject config, String key, String fallback) {
        if (config == null) return fallback;
        String value = config.optString(key, fallback);
        if (value == null || value.trim().isEmpty() || value.length() > 100) return fallback;
        return value;
    }
}
