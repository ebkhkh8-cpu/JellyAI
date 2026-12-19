package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class KnowledgeSyncWorker extends Worker {
    public KnowledgeSyncWorker(@NonNull Context context, @NonNull WorkerParameters params) { super(context, params); }

    @NonNull @Override public Result doWork() {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("https://en.wikipedia.org/api/rest_v1/page/summary/Artificial_intelligence");
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("User-Agent", "JellyAI/1.0 (Android app)");
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
            }
            String extract = new JSONObject(body.toString()).optString("extract", "");
            if (!extract.isEmpty()) {
                SharedPreferences prefs = getApplicationContext().getSharedPreferences("jelly_knowledge", Context.MODE_PRIVATE);
                prefs.edit().putString("wiki_ai", extract).apply();
            }
            return Result.success();
        } catch (Exception e) {
            return Result.retry();
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
