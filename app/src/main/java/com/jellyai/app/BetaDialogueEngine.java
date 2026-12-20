package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Locale;

/**
 * Offline conversation fallback for JellyAI while the trainable DialogAI model
 * is being prepared. This is intentionally a small rule-based beta, not a neural
 * language model and it does not call an external AI service.
 */
public final class BetaDialogueEngine {
    private final SharedPreferences memory;

    public BetaDialogueEngine(Context context) {
        memory = context.getSharedPreferences("jelly_dialog_beta", Context.MODE_PRIVATE);
    }

    public String reply(String input, JSONArray history) {
        String raw = input == null ? "" : input.trim();
        String q = normalize(raw);
        if (q.isEmpty()) return "Напиши сообщение — продолжим разговор.";

        String previousUser = memory.getString("last_user", "");
        String previousAnswer = memory.getString("last_answer", "");
        boolean en = isEnglish(raw);
        String answer;

        if (contains(q, "привет", "здравствуй", "доброе утро", "добрый вечер", "хай", "hello", "hi", "hey")) {
            answer = en ? "Hi! I'm JellyAI Sea 1.0 (резервный режим). What would you like to talk about?" :
                    "Привет! Я JellyAI Sea 1.0 (резервный режим). О чём поговорим?";
        } else if (contains(q, "как дела", "как ты", "как поживаешь", "how are you")) {
            answer = en ? "I'm working normally and ready to chat. What are you thinking about?" :
                    "Всё работает 🙂 Готова поговорить. Что у тебя нового?";
        } else if (contains(q, "кто ты", "как тебя зовут", "что ты умеешь", "who are you", "what can you do")) {
            answer = "Я JellyAI Sea 1.0 (резервный режим) — ранний локальный режим разговоров. Сейчас я использую простую встроенную логику, память последних реплик и базовые знания. Обученные диалоговые веса ещё не подключены.";
        } else if (contains(q, "спасибо", "благодарю", "thanks", "thank you")) {
            answer = en ? "You're welcome! What else can I help with?" : "Пожалуйста! Что ещё обсудим?";
        } else if (contains(q, "расскажи подробнее", "подробнее", "продолжай", "объясни дальше", "tell me more", "go on")) {
            answer = previousAnswer.isEmpty()
                    ? "Конечно. Напиши тему, и я попробую раскрыть её подробнее."
                    : "Продолжу предыдущую мысль:\n\n" + previousAnswer;
        } else if (contains(q, "почему", "зачем", "why")) {
            answer = explainFollowUp(previousUser, en);
        } else if (contains(q, "что такое", "объясни", "расскажи про", "расскажи о", "what is", "explain")) {
            answer = explainTopic(q, en);
        } else if (contains(q, "как приготовить", "как готовить", "рецепт", "how to cook", "how to make")) {
            answer = en
                    ? "I can help with a recipe. Which dish do you mean, and are there any ingredients you want to use?"
                    : "Помогу с рецептом! Какое именно блюдо хочешь приготовить? Если напишешь название или ингредиенты, подберу подходящий вариант.";
        } else if (contains(q, "пока", "до свидания", "bye", "goodbye")) {
            answer = en ? "See you! You can continue this chat whenever you like." : "Пока! Можем продолжить разговор в любое время.";
        } else if (contains(q, "да", "ага", "угу", "yes", "yeah") && previousAnswer.isEmpty()) {
            answer = "Поняла. Расскажи чуть подробнее, что именно имеешь в виду.";
        } else {
            answer = generalReply(raw, q, previousUser, en, history);
        }

        memory.edit().putString("last_user", raw).putString("last_answer", answer).apply();
        return answer;
    }

    private String generalReply(String raw, String q, String previousUser, boolean en, JSONArray history) {
        if (contains(q, "космос", "планет", "галактик", "звезд", "space", "planet")) {
            return en
                    ? "Space contains stars, planets, galaxies, gas and dust. A planet orbits a star; our Solar System has eight planets."
                    : "Космос — это пространство, в котором находятся звёзды, планеты, галактики, газ и пыль. Планеты обращаются вокруг звёзд; в нашей Солнечной системе их восемь.";
        }
        if (contains(q, "нейросет", "искусственный интеллект", "ии ", " ai ", "machine learning")) {
            return en
                    ? "An AI system is software that performs tasks such as recognizing patterns, processing language or classifying images. Different systems learn in different ways."
                    : "Нейросеть — вычислительная система, которая учится находить закономерности на примерах. Языковые модели обрабатывают текст, а другие модели могут распознавать изображения или звук.";
        }
        if (contains(q, "чехия", "чехии", "прага", "czechia", "czech republic")) {
            return "Чехия — страна в Центральной Европе. Её столица — Прага, официальная валюта — чешская крона, а государственный язык — чешский.";
        }
        if (contains(q, "программ", "python", "java", "код", "programming")) {
            return en
                    ? "Programming is the process of describing instructions a computer can execute. Python is often used for beginner projects, automation and data work; Java is common in Android development."
                    : "Программирование — это создание инструкций для компьютера. Python часто используют для первых проектов, автоматизации и анализа данных, а Java — в том числе для Android-приложений.";
        }
        if (contains(q, "придумай", "сочини", "напиши", "создай")) {
            return en
                    ? "I can help draft that. Tell me the topic, length and style you want."
                    : "Могу помочь это придумать или написать. Уточни тему и желаемый стиль — например, коротко, смешно, подробно или официально.";
        }
        if (q.endsWith("?") || contains(q, "как ", "когда", "где ", "сколько", "кто ", "which", "when", "where", "how", "why")) {
            return en
                    ? "I don't have a reliable built-in answer to that yet. I'm in an early offline beta, so I won't invent facts. Add a little context or rephrase the question and I'll try another approach."
                    : "Я пока не знаю надёжного ответа на этот вопрос. Это ранняя офлайн-бета, поэтому я не буду выдумывать факты. Добавь контекст или переформулируй вопрос — попробую разобрать его иначе.";
        }
        return en
                ? "I understand. Tell me a little more so I can respond usefully."
                : "Поняла тебя. Расскажи немного подробнее — так я смогу ответить по делу.";
    }

    private String explainTopic(String q, boolean en) {
        if (contains(q, "гравитац", "gravity")) return en
                ? "Gravity is the attraction between objects with mass. It keeps planets in orbit and makes objects fall toward Earth."
                : "Гравитация — взаимодействие, из-за которого тела с массой притягиваются друг к другу. Она удерживает планеты на орбитах и заставляет предметы падать на Землю.";
        if (contains(q, "фотосинтез", "photosynthesis")) return en
                ? "Photosynthesis is how plants use light energy to turn water and carbon dioxide into sugars, releasing oxygen."
                : "Фотосинтез — процесс, при котором растения используют энергию света, воду и углекислый газ для образования сахаров. При этом выделяется кислород.";
        if (contains(q, "интернет", "internet")) return en
                ? "The Internet is a worldwide network of connected networks. Devices exchange data using agreed protocols such as TCP/IP."
                : "Интернет — глобальная сеть соединённых между собой сетей. Устройства обмениваются данными по общим правилам, например TCP/IP.";
        return en
                ? "I can explain this, but I need the exact term or subject. What should I explain?"
                : "Я попробую объяснить. Напиши точный термин или тему, которую нужно разобрать.";
    }

    private String explainFollowUp(String previousUser, boolean en) {
        String p = normalize(previousUser);
        if (contains(p, "гравитац", "gravity")) return en
                ? "Massive objects curve spacetime; in everyday situations we describe the effect as gravitational attraction."
                : "Потому что тела с массой взаимодействуют гравитационно. В повседневных условиях это проявляется как притяжение предметов к Земле.";
        if (contains(p, "фотосинтез", "photosynthesis")) return en
                ? "Plants need the process to store light energy in chemical form, which they use to grow and maintain their cells."
                : "Потому что растениям нужно запасать энергию света в химической форме. Она помогает им расти и поддерживать работу клеток.";
        return en
                ? "Which part of your previous question do you mean? I don't want to guess."
                : "Уточни, пожалуйста, к чему относится «почему» — я не хочу угадывать и отвечать не на ту тему.";
    }

    private String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replace('ё', 'е').trim().replaceAll("\\s+", " ");
    }

    private boolean isEnglish(String s) {
        int latin = 0, cyr = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) latin++;
            if ((c >= 'а' && c <= 'я') || (c >= 'А' && c <= 'Я')) cyr++;
        }
        return latin > cyr;
    }

    private boolean contains(String s, String... words) {
        for (String word : words) if (s.contains(word)) return true;
        return false;
    }
}
