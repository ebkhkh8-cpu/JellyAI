package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.UUID;

/** Opt-in, on-device AiTeach dataset collector for dialogue, grammar and image-label examples. */
public final class AiTeachConversationBridge {
    private static final String PREFS = "aiteach_pending";
    private static final String KEY = "examples";
    private AiTeachConversationBridge() {}

    public static void record(Context context, String question, String answer) {
        add(context, "dialogue", question, answer, null);
    }

    public static void recordGrammarCorrection(Context context, String original, String corrected) {
        add(context, "grammar", original, corrected, null);
    }

    /** Copies a user-selected image into app-private storage and pairs it with on-device labels. */
    public static void recordImageLabels(Context context, Uri source, String labels) {
        if (!isEnabled(context) || source == null || clean(labels).isEmpty()) return;
        File saved = null;
        try {
            File dir = new File(context.getFilesDir(), "aiteach/images");
            if (!dir.exists() && !dir.mkdirs()) return;
            saved = new File(dir, UUID.randomUUID().toString() + ".img");
            try (InputStream in = context.getContentResolver().openInputStream(source);
                 FileOutputStream out = new FileOutputStream(saved)) {
                if (in == null) return;
                byte[] buffer = new byte[8192]; int n; long total = 0;
                while ((n = in.read(buffer)) != -1) {
                    total += n;
                    if (total > 8L * 1024 * 1024) { out.close(); saved.delete(); return; }
                    out.write(buffer, 0, n);
                }
            }
            add(context, "image", "изображение", "На изображении: " + clean(labels), saved.getAbsolutePath());
        } catch (Exception ignored) { if (saved != null) saved.delete(); }
    }

    private static boolean isEnabled(Context context) {
        return context.getSharedPreferences("jelly_settings", 0).getBoolean("aiteach_learn_from_chat", false);
    }

    private static synchronized void add(Context context, String type, String input, String target, String imagePath) {
        if (!isEnabled(context)) return;
        String in = clean(input), out = clean(target);
        if (in.isEmpty() || out.isEmpty()) return;
        SharedPreferences store = context.getSharedPreferences(PREFS, 0);
        JSONArray items;
        try { items = new JSONArray(store.getString(KEY, "[]")); } catch (Exception e) { items = new JSONArray(); }
        try {
            JSONObject item = new JSONObject(); item.put("type", type); item.put("input", in); item.put("target", out);
            item.put("text", type.equals("grammar")
                ? "исправление грамматики исходный текст " + in + " правильный вариант " + out
                : type.equals("image") ? "изображение содержит " + out : in + " " + out);
            if (imagePath != null) item.put("image_file", imagePath);
            items.put(item);
            while (items.length() > 100) {
                JSONObject removed = items.optJSONObject(0);
                if (removed != null && removed.has("image_file")) { File old = new File(removed.optString("image_file", "")); if (old.isFile()) old.delete(); }
                JSONArray trimmed = new JSONArray();
                for (int i = items.length() - 100; i < items.length(); i++) trimmed.put(items.get(i));
                items = trimmed;
            }
            store.edit().putString(KEY, items.toString()).apply();
            SharedPreferences archive = context.getSharedPreferences("aiteach_dataset", 0);
            JSONArray all;
            try { all = new JSONArray(archive.getString(KEY, "[]")); } catch (Exception e) { all = new JSONArray(); }
            all.put(new JSONObject(item.toString()));
            while (all.length() > 1000) {
                JSONArray trimmed = new JSONArray();
                for (int i = all.length() - 1000; i < all.length(); i++) trimmed.put(all.get(i));
                all = trimmed;
            }
            archive.edit().putString(KEY, all.toString()).apply();
            schedule(context);
        } catch (Exception ignored) {}
    }

    private static void schedule(Context context) {
        Constraints constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).setRequiresBatteryNotLow(true).build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(AiTeachBootstrapWorker.class).setConstraints(constraints).addTag("aiteach-training").build();
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniqueWork("aiteach-dialogue-training", ExistingWorkPolicy.KEEP, request);
    }

    static synchronized String[] pending(Context context) {
        try {
            JSONArray items = new JSONArray(context.getSharedPreferences(PREFS, 0).getString(KEY, "[]"));
            String[] out = new String[items.length()];
            for (int i = 0; i < items.length(); i++) { JSONObject item = items.optJSONObject(i); out[i] = item == null ? "" : item.optString("text", ""); }
            return out;
        } catch (Exception e) { return new String[0]; }
    }

    static synchronized void clearPending(Context context) { context.getSharedPreferences(PREFS, 0).edit().putString(KEY, "[]").apply(); }

    public static synchronized void clearAll(Context context) {
        clearPending(context);
        context.getSharedPreferences("aiteach_dataset", 0).edit().clear().apply();
        File images = new File(context.getFilesDir(), "aiteach/images"); File[] files = images.listFiles();
        if (files != null) for (File file : files) if (file.isFile()) file.delete();
        context.getSharedPreferences("aiteach_state", 0).edit().clear().apply();
        deleteTree(new File(context.getFilesDir(), "aiteach/checkpoints"));
    }

    static synchronized JSONArray dataset(Context context) {
        try { return new JSONArray(context.getSharedPreferences("aiteach_dataset", 0).getString(KEY, "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return; File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child); file.delete();
    }

    private static String clean(String value) {
        if (value == null) return ""; String s = value.replaceAll("\\s+", " ").trim();
        return s.length() > 1200 ? s.substring(0, 1200) : s;
    }
}