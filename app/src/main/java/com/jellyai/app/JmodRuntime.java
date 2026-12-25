package com.jellyai.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;

/** Runtime for safe, data-only JMOD appearance contributions. */
public final class JmodRuntime {
    private JmodRuntime() {}

    public static JSONObject activeTheme(Context context) {
        return activeContribution(context, "theme");
    }

    public static JSONObject activeUiLayout(Context context) {
        return activeContribution(context, "ui_layout");
    }

    private static JSONObject activeContribution(Context context, String wantedType) {
        File root = new File(context.getFilesDir(), "mods");
        File[] mods = root.listFiles(File::isDirectory);
        if (mods == null) return null;
        Arrays.sort(mods, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File mod : mods) {
            if (mod.getName().endsWith(".installing") ||
                    !context.getSharedPreferences("jelly_settings", 0)
                            .getBoolean("jmod_enabled_" + mod.getName(), true)) continue;
            File manifestFile = new File(mod, "manifest.json");
            if (!manifestFile.isFile()) continue;
            try {
                byte[] bytes = Files.readAllBytes(manifestFile.toPath());
                if (bytes.length == 0 || bytes.length > 256 * 1024) continue;
                JSONObject manifest = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                if (!JmodPackageValidator.FORMAT.equals(manifest.optString("format"))) continue;
                JSONArray contributions = manifest.optJSONArray("contributions");
                if (contributions == null) continue;
                for (int i = 0; i < contributions.length(); i++) {
                    JSONObject item = contributions.optJSONObject(i);
                    if (item == null || !wantedType.equals(item.optString("type"))) continue;
                    String config = item.optString("config", "");
                    if (config.isEmpty()) continue;
                    File configFile = new File(mod, config);
                    String base = mod.getCanonicalPath() + File.separator;
                    if (!configFile.getCanonicalPath().startsWith(base) || !configFile.isFile()) continue;
                    if (configFile.length() > 64 * 1024) continue;
                    byte[] configBytes = Files.readAllBytes(configFile.toPath());
                    JSONObject data = new JSONObject(new String(configBytes, StandardCharsets.UTF_8));
                    data.put("_modId", manifest.optString("id"));
                    data.put("_displayName", item.optString("displayName", manifest.optString("name")));
                    return data;
                }
            } catch (Exception ignored) {
                // Invalid or unsupported contribution data is ignored.
            }
        }
        return null;
    }

    public static int color(JSONObject config, String key, int fallback) {
        if (config == null) return fallback;
        String raw = config.optString(key, "").trim();
        if (!raw.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) return fallback;
        try {
            long parsed = Long.parseLong(raw.substring(1), 16);
            if (raw.length() == 7) parsed |= 0xff000000L;
            return (int) parsed;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    public static String text(JSONObject config, String key, String fallback) {
        if (config == null) return fallback;
        String value = config.optString(key, fallback);
        if (value == null || value.trim().isEmpty() || value.length() > 100) return fallback;
        return value;
    }
}
