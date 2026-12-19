package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.DecimalFormat;
import java.util.Locale;

public class JellySeaModel {
    private final SharedPreferences prefs;
    public JellySeaModel(Context context){
        prefs=context.getSharedPreferences("jelly_knowledge",Context.MODE_PRIVATE);
    }

    public String reply(String input){
        String original=input==null?"":input.trim();
        String q=original.toLowerCase(Locale.ROOT).replace("ё","е");
        if(q.isEmpty())return "Напиши вопрос или сообщение — я попробую помочь.";
        
        Double result=calculateFromText(q);
        if(result!=null)return "Получилось: "+format(result)+"\n\nЯ вычислил это локально, без интернета.";
        
        if(has(q,"привет","здравствуй","хай","hello","hi","доброе утро","добрый вечер","добрый день"))
            return "Привет! 🪼 Что хочешь узнать или придумать?";
        if(has(q,"как дела","как ты","как поживаешь"))
            return "Работаю стабильно 🙂 Я могу отвечать на простые вопросы, считать примеры и искать сведения в загруженной базе. Что обсудим?";
        if(has(q,"кто ты","твоё имя","твое имя","что ты такое"))
            return "Я JellyAI Ocean (1) — экспериментальный помощник. Работаю локально: использую правила, вычисления и сохранённые справочные статьи. Я пока не большая нейросеть вроде Claude.";
        if(has(q,"что умеешь","твои возможности","помощь","help"))
            return "Сейчас я умею:\n• поддерживать простой диалог;\n• решать обычные арифметические примеры;\n• отвечать на базовые вопросы;\n• искать темы в локальных статьях;\n• работать с уже загруженными материалами без интернета.\n\nРаспознавание основных объектов на фотографиях доступно. Полноценная языковая модель и понимание сложного контекста пока не подключены.";
        if(has(q,"спасибо","благодарю"))return "Пожалуйста! Рад помочь 💙";
        if(has(q,"пока","до свидания","увидимся"))return "До встречи! 🪼";
        if(has(q,"ты умный","ты тупой","насколько ты умный"))
            return "Я пока ограниченный экспериментальный помощник. Могу считать и находить сохранённые сведения, но не умею рассуждать на уровне Claude или ChatGPT.";
        if(has(q,"без интернета","офлайн","offline"))
            return "Чат, вычисления и уже загруженные статьи работают офлайн. Для загрузки новых материалов нужен интернет.";
        if(has(q,"подробнее","расскажи больше","объясни это","почему так"))
            return followUp(q);
        
        String knowledge=findKnowledge(q);
        if(knowledge!=null){prefs.edit().putString("last_answer",knowledge).apply();return knowledge;}
        
        String quick=quickAnswer(q);
        if(quick!=null){prefs.edit().putString("last_answer",quick).apply();return quick;}
        
        if(q.endsWith("?")||q.startsWith("почему")||q.startsWith("как ")||q.startsWith("что такое"))
            return "Я пока не нашёл надёжный ответ на этот вопрос в своей локальной базе. Попробуй переформулировать его или спросить о космосе, технологиях, истории, природе и Чехии. Я не буду выдумывать факт, если не знаю ответа.";
        return "Понял. Можешь задать конкретный вопрос — например, попросить решить пример или объяснить тему. Пока мои знания ограничены локальными правилами и загруженными статьями.";
    }

    private String followUp(String q){
        String previous=prefs.getString("last_answer","");
        if(previous.isEmpty())return "Пока нечего уточнять. Сначала задай вопрос по теме.";
        if(q.contains("почему"))return "В предыдущем ответе я упомянул:\n\n"+previous+"\n\nЧтобы объяснить причину точнее, задай вопрос о конкретной части.";
        return "Вот информация из предыдущего ответа ещё раз:\n\n"+previous+"\n\nПока я не умею самостоятельно расширять объяснение так, как большая языковая модель.";
    }

    private String quickAnswer(String q){
        if(q.contains("сколько дней")&&q.contains("недел"))return "В одной неделе 7 дней.";
        if(q.contains("сколько минут")&&q.contains("час"))return "В одном часе 60 минут.";
        if(q.contains("сколько секунд")&&q.contains("минут"))return "В одной минуте 60 секунд.";
        if(q.contains("столица чехии")||q.contains("столица чехии"))return "Столица Чехии — Прага.";
        if(q.contains("столица франции"))return "Столица Франции — Париж.";
        if(q.contains("сколько планет"))return "В Солнечной системе 8 планет.";
        if(q.contains("самая большая планета"))return "Самая большая планета Солнечной системы — Юпитер.";
        if(q.contains("что такое ии")||q.contains("что такое искусственный интеллект"))
            return "Искусственный интеллект (ИИ) — область информатики, в которой создают системы, способные выполнять задачи, обычно требующие человеческих интеллектуальных навыков: например, распознавать речь, находить закономерности и генерировать текст.";
        if(q.contains("что такое нейросеть"))
            return "Нейросеть — вычислительная модель из связанных искусственных нейронов. Она настраивает числовые параметры на примерах, чтобы находить закономерности и выполнять заданную задачу.";
        if(q.contains("что такое java"))
            return "Java — язык программирования общего назначения. Java-код обычно компилируется в байткод, который выполняется виртуальной машиной Java (JVM).";
        if(q.contains("что такое python"))
            return "Python — высокоуровневый язык программирования, известный простым синтаксисом и широкой экосистемой библиотек.";
        return null;
    }

    private String findKnowledge(String q){
        String[][] topics={
            {"искусственный интеллект","нейросет","машинное обучение","ии","ai"},
            {"космос","планет","солнечн","галактик","звезд","space"},
            {"компьютер","процессор","интернет","программ","java","python","computer"},
            {"история","древний рим","египет","средневеков","history"},
            {"океан","море","акул","кит","ocean"},
            {"энергия","электричеств","физик","energy"},
            {"животн","собак","кошка","биолог","animal"},
            {"чехия","прага","чешск","czech"}
        };
        String[] keys={"ai","space","computer","history","ocean","energy","biology","czech"};
        String[] labels={"Искусственный интеллект","Космос","Компьютеры и технологии","История","Океан","Энергия и физика","Животные и биология","Чехия"};
        for(int i=0;i<topics.length;i++){
            for(String word:topics[i]){
                if(q.contains(word)){
                    String article=prefs.getString("wiki_"+keys[i],"");
                    if(!article.isEmpty()){
                        String answer="Из моей локальной базы — "+labels[i]+":\n\n"+article;
                        prefs.edit().putString("last_answer",answer).apply();
                        return answer;
                    }
                    break;
                }
            }
        }
        return null;
    }

    private Double calculateFromText(String q){
        String expression=q.toLowerCase(Locale.ROOT).replace("ё","е")
            .replace("сколько будет","").replace("посчитай","").replace("вычисли","")
            .replace("чему равно","").replace("равно","").replace("корень квадратный из","корень из").trim();
        if(expression.contains("="))expression=expression.substring(0,expression.indexOf("=")).trim();
        expression=expression.replace("корень из","sqrt(").replace("√","sqrt(");
        if(expression.startsWith("sqrt(")&&!expression.endsWith(")"))expression+=")";
        expression=expression.replace('×','*').replace('·','*').replace('÷','/').replace(',','.');
        if(!expression.matches("[0-9+\\-*/^()., %a-z]+"))return null;
        try{
            Parser parser=new Parser(expression);
            double value=parser.parse();
            if(Double.isNaN(value)||Double.isInfinite(value))return null;
            return value;
        }catch(Exception e){return null;}
    }

    private String format(double value){
        if(Math.abs(value-Math.rint(value))<0.000000001)return String.valueOf((long)Math.rint(value));
        return new DecimalFormat("0.########").format(value);
    }

    private boolean has(String q,String... words){
        for(String word:words)if(q.contains(word))return true;
        return false;
    }

    private static class Parser{
        private final String s;private int pos=-1;private int ch;
        Parser(String s){this.s=s;next();}
        void next(){ch=++pos<s.length()?s.charAt(pos):-1;}
        boolean eat(int c){while(ch==' ')next();if(ch==c){next();return true;}return false;}
        double parse(){double x=expression();while(ch==' ')next();if(ch!=-1)throw new IllegalArgumentException();return x;}
        double expression(){double x=term();for(;;){if(eat('+'))x+=term();else if(eat('-'))x-=term();else return x;}}
        double term(){double x=power();for(;;){if(eat('*'))x*=power();else if(eat('/')){double d=power();if(d==0)throw new ArithmeticException();x/=d;}else if(eat('%'))x%=power();else return x;}}
        double power(){double x=factor();if(eat('^'))x=Math.pow(x,power());return x;}
        double factor(){
            while(ch==' ')next();
            if(eat('+'))return factor();
            if(eat('-'))return -factor();
            if(s.startsWith("sqrt",pos)){
                pos+=3;next();
                if(!eat('('))throw new IllegalArgumentException();
                double v=expression();if(!eat(')')||v<0)throw new IllegalArgumentException();
                return Math.sqrt(v);
            }
            int start=pos;
            if(eat('(')){double v=expression();if(!eat(')'))throw new IllegalArgumentException();return v;}
            while((ch>='0'&&ch<='9')||ch=='.')next();
            if(start==pos)throw new IllegalArgumentException();
            return Double.parseDouble(s.substring(start,pos));
        }
    }
}
