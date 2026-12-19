package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

public class JellySeaModel {
    private final SharedPreferences prefs;
    public JellySeaModel(Context context){prefs=context.getSharedPreferences("jelly_knowledge",Context.MODE_PRIVATE);}

    public String reply(String input){
        String q=input==null?"":input.trim().toLowerCase(Locale.ROOT);
        if(q.isEmpty())return "Напиши что-нибудь 🙂";
        if(has(q,"привет","здравствуй","хай","hello","hi","доброе утро","добрый вечер"))return "Привет! 🪼 Рад тебя видеть. Что сегодня обсудим?";
        if(has(q,"как дела","как ты"))return "Всё стабильно! Я работаю локально и могу использовать сохранённые справочные статьи. А у тебя как?";
        if(has(q,"кто ты","твоё имя","твое имя","что ты такое"))return "Я Jelly Sea (1) — экспериментальный офлайн-помощник в JellyAI. Пока я не большая языковая модель: мои ответы строятся на правилах и локальной базе знаний.";
        if(has(q,"что умеешь","твои возможности","помощь","help"))return "Я могу поддерживать простой диалог, искать подходящую тему в локальной справочной базе и отвечать без интернета по уже загруженным материалам. История каждого чата сохраняется отдельно.";
        if(has(q,"спасибо","благодарю"))return "Пожалуйста! 💙";
        if(has(q,"пока","до свидания","увидимся"))return "До встречи! 🪼";
        if(has(q,"ты умный","ты тупой","насколько ты умный"))return "Пока я заметно проще Claude и ChatGPT. Моя база знаний расширяется, но это не обучение параметров большой нейросети.";
        if(has(q,"без интернета","офлайн","offline"))return "Да. Диалог и уже загруженные статьи доступны офлайн. Для пополнения базы нужен интернет.";
        String knowledge=findKnowledge(q);
        if(knowledge!=null)return knowledge;
        if(q.endsWith("?"))return "Я пока не нашёл в своей базе подходящую информацию. Попробуй уточнить вопрос или спросить о другой теме. По мере синхронизации база будет расширяться.";
        return "Я пока не знаю, как ответить на это. Можешь задать вопрос по теме науки, космоса, истории, технологий или природы — если статья уже загружена, я найду её в своей базе.";
    }

    private String findKnowledge(String q){
        String[][] topics={
            {"искусственный интеллект","нейросет","машинное обучение","ии","ai","Artificial intelligence"},
            {"космос","планет","солнечн","галактик","звезд","space"},
            {"компьютер","процессор","интернет","программ","java","python","computer"},
            {"история","древний рим","египет","средневеков","history"},
            {"океан","море","акул","кит","океан","ocean"},
            {"энергия","электричеств","физик","energy"},
            {"животн","собак","кошка","биолог","animal"},
            {"чехия","прага","чешск","czech"}
        };
        String[] keys={"ai","space","computer","history","ocean","energy","biology","czech"};
        String[] labels={"Искусственный интеллект","Космос","Компьютеры и технологии","История","Океан","Энергия и физика","Животные и биология","Чехия"};
        for(int i=0;i<topics.length;i++){
            boolean match=false;for(String word:topics[i])if(q.contains(word.toLowerCase(Locale.ROOT))){match=true;break;}
            if(match){String article=prefs.getString("wiki_"+keys[i],"");if(!article.isEmpty())return "Из моей локальной базы — "+labels[i]+":\n\n"+article;}
        }
        return null;
    }
    private boolean has(String q,String... words){for(String w:words)if(q.contains(w))return true;return false;}
}
