package com.jellyai.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private LinearLayout messages;
    private EditText input;
    private JellySeaModel model;
    private boolean light = false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        model = new JellySeaModel(this);
        scheduleSync();
        render();
        addMessage("Jelly Sea (1)", "Привет! Я JellyAI 🪼\nЯ работаю локально. Пока это ранний прототип, а не модель уровня Claude.");
    }

    private void scheduleSync() {
        Constraints constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(KnowledgeSyncWorker.class, 12, TimeUnit.HOURS).setConstraints(constraints).build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("jelly_wiki_sync", ExistingPeriodicWorkPolicy.KEEP, request);
    }

    private void render() {
        int bg = light ? Color.rgb(245,247,250) : Color.rgb(19,22,29);
        int fg = light ? Color.rgb(25,29,38) : Color.WHITE;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(16, 16, 16, 12);
        root.setBackgroundColor(bg);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("🪼 JellyAI");
        title.setTextColor(fg);
        title.setTextSize(23);
        title.setTypeface(null, 1);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button theme = new Button(this);
        theme.setText(light ? "Тёмная" : "Светлая");
        theme.setOnClickListener(v -> { light = !light; render(); });
        header.addView(theme);
        root.addView(header);

        TextView modelName = new TextView(this);
        modelName.setText("Модель: Jelly Sea (1)  •  локальный прототип");
        modelName.setTextColor(fg);
        modelName.setPadding(0, 10, 0, 10);
        root.addView(modelName);

        ScrollView scroll = new ScrollView(this);
        messages = new LinearLayout(this);
        messages.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(messages);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout composer = new LinearLayout(this);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Написать Jelly Sea...");
        input.setTextColor(fg);
        input.setHintTextColor(light ? 0xff777777 : 0xffaaaaaa);
        composer.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        Button send = new Button(this);
        send.setText("➤");
        send.setOnClickListener(v -> sendMessage());
        composer.addView(send);
        root.addView(composer);
        setContentView(root);
    }

    private void sendMessage() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        addMessage("Ты", text);
        input.setText("");
        addMessage("Jelly Sea", model.reply(text));
    }

    private void addMessage(String who, String body) {
        if (messages == null) return;
        TextView bubble = new TextView(this);
        bubble.setText(who + "\n" + body);
        bubble.setTextColor(light ? 0xff20242c : Color.WHITE);
        bubble.setTextSize(15);
        bubble.setPadding(14, 12, 14, 12);
        bubble.setBackgroundColor(light ? 0xffe4eaf2 : 0xff292f3b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 6, 0, 6);
        messages.addView(bubble, lp);
    }
}
