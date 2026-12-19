package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

public class JellySeaModel {
    private final SharedPreferences prefs;
    public JellySeaModel(Context context) {
        prefs = context.getSharedPreferences("jelly_knowledge", Context.MODE_PRIVATE);
    }
    public String reply(String input) {
        String q = input == null ? "" : input.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return "Напиши что-нибудь 🙂";
        if (q.matches(".*\\b(привет|здравствуй|хай|hello|hi)\\b.*")) return "Привет! Я Jelly Sea (1) 🪼";
        if (q.contains("как дела")) return "У меня всё хорошо! Чем займёмся?";
        if (q.contains("кто ты") || q.contains("твоё имя")) return "Я Jelly Sea (1) — экспериментальная локальная модель JellyAI.";
        if (q.contains("спасибо")) return "Пожалуйста! 💙";
        String knowledge = prefs.getString("wiki_ai", "");
        if (!knowledge.isEmpty() && (q.contains("ии") || q.contains("искусствен") || q.contains("ai") || q.contains("интеллект"))) {
            return "Вот что я знаю из локальной базы:\n" + knowledge;
        }
        return "Я пока маленькая экспериментальная модель и не знаю, как ответить. Попробуй спросить про искусственный интеллект или поздороваться.";
    }
}
