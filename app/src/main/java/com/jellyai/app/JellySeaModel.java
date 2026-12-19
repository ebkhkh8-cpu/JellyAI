package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.DecimalFormat;
import java.util.Locale;
import java.net.*;
import java.io.*;
import org.json.*;

public class JellySeaModel {
    private final SharedPreferences prefs;
    public JellySeaModel(Context c){prefs=c.getSharedPreferences("jelly_knowledge",Context.MODE_PRIVATE);}

    public String reply(String input){
        String original=input==null?"":input.trim(),q=norm(original);
        if(q.isEmpty())return "Напиши вопрос — я попробую разобраться.";
        Double n=calc(q);if(n!=null)return original+" = "+fmt(n)+"\n\nПосчитано локально.";
        if(has(q,"привет","здравствуй","доброе утро","добрый вечер","хай","hello","hi"))return "Привет! Я JellyAI Ocean (1). Чем займёмся?";
        if(has(q,"кто ты","как тебя зовут","твое имя","твоё имя","расскажи о себе","что ты умеешь","твои возможности"))
            return "Я JellyAI Ocean (1) — экспериментальный ИИ-помощник в этом приложении. Сейчас я умею вести историю чатов, решать простые примеры, распознавать основные объекты на изображениях и искать справочную информацию в интернете, когда не знаю ответа. Я не Claude и пока не являюсь большой языковой моделью: мои ответы строятся на локальной логике и найденных источниках.";
        if(has(q,"как дела","как ты","как поживаешь"))return "Работаю стабильно 🙂 Готов помочь с вопросом.";
        if(has(q,"спасибо","благодарю"))return "Пожалуйста!";
        if(isCzech(q)){prefs.edit().putString("pending_topic","czech").apply();return czech();}
        if(generic(q)){
            String pending=prefs.getString("pending_topic","");
            if("czech".equals(pending))return czech();
            String last=prefs.getString("last_answer","");
            return last.isEmpty()?"Могу рассказать интересный факт: у осьминога три сердца. Назови тему, и я попробую объяснить её подробнее.":"Могу продолжить предыдущую тему:\n\n"+last;
        }
        String quick=quick(q);if(quick!=null){prefs.edit().putString("last_answer",quick).apply();return quick;}
        String topic=topic(q);
        if(topic!=null){
            prefs.edit().putString("pending_topic",topic).apply();
            String art=prefs.getString("wiki_"+topic,"");
            if(!art.isEmpty()&&!english(art)){String ans="Вот что я знаю про "+name(topic)+":\n\n"+art;prefs.edit().putString("last_answer",ans).apply();return ans;}
            if("space".equals(topic))return "Космос — всё пространство за пределами Земли: звёзды, планеты, галактики, газ и пыль. Что именно интересует — планеты, чёрные дыры или Вселенная?";
            if("ai".equals(topic))return "Искусственный интеллект — область информатики, в которой создают системы, выполняющие задачи, обычно требующие человеческого мышления: понимание языка, распознавание изображений и поиск закономерностей.";
        }
        if(isQuestion(q))return null;
        return "Я пока не понял, что именно ты имеешь в виду. Можешь сформулировать вопрос чуть подробнее?";
    }

    public boolean needsOnlineSearch(String input){
        String q=norm(input);
        if(q.isEmpty()||has(q,"привет","здравствуй","хай","спасибо","кто ты","как дела"))return false;
        return reply(input)==null;
    }

    public String searchOnline(String query){
        HttpURLConnection c=null;
        try{
            String api="https://ru.wikipedia.org/w/api.php?action=query&list=search&srsearch="+URLEncoder.encode(query,"UTF-8")+"&format=json&utf8=1&srlimit=1";
            c=(HttpURLConnection)new URL(api).openConnection();
            c.setConnectTimeout(6000);c.setReadTimeout(7000);
            c.setRequestProperty("User-Agent","JellyAI-Ocean/1.2 (Android educational app)");
            if(c.getResponseCode()!=200)return null;
            String json=read(c.getInputStream());
            JSONArray hits=new JSONObject(json).getJSONObject("query").getJSONArray("search");
            if(hits.length()==0)return null;
            String title=hits.getJSONObject(0).optString("title","");
            c.disconnect();c=null;
            String url="https://ru.wikipedia.org/api/rest_v1/page/summary/"+URLEncoder.encode(title.replace(' ','_'),"UTF-8");
            c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(6000);c.setReadTimeout(7000);
            c.setRequestProperty("User-Agent","JellyAI-Ocean/1.2 (Android educational app)");
            if(c.getResponseCode()!=200)return null;
            JSONObject page=new JSONObject(read(c.getInputStream()));
            String extract=page.optString("extract","");
            if(extract.isEmpty())return null;
            prefs.edit().putString("last_answer",extract).putString("last_search_title",title).apply();
            return "Нашла справочную информацию: "+title+"\n\n"+extract+"\n\nИсточник: Русская Википедия.";
        }catch(Exception e){return null;}
        finally{if(c!=null)c.disconnect();}
    }
    private String read(InputStream in)throws Exception{
        StringBuilder b=new StringBuilder();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(in,"UTF-8"))){String line;while((line=r.readLine())!=null)b.append(line);}
        return b.toString();
    }

    private String czech(){
        String s="Чехия (официально — Чешская Республика) — государство в Центральной Европе. Столица — Прага, государственный язык — чешский, валюта — чешская крона. Чехия не имеет выхода к морю и граничит с Германией, Польшей, Австрией и Словакией. Страна известна историческими городами, замками, университетами и промышленностью. Крупные города: Прага, Брно, Острава и Пльзень.";
        prefs.edit().putString("last_answer",s).putString("pending_topic","czech").apply();return s;
    }
    private String norm(String s){return s.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[^\\p{L}\\p{N}+*/^().,% -]"," ").replaceAll("\\s+"," ").trim();}
    private boolean has(String q,String... a){for(String s:a)if(q.contains(s))return true;return false;}
    private boolean isCzech(String q){return has(q,"чех","чешск","czech","прага","чешская республика")||fuzzy(q,"чезия")||fuzzy(q,"чехия");}
    private boolean fuzzy(String q,String w){for(String x:q.split(" "))if(Math.abs(x.length()-w.length())<=1&&dist(x,w)<=1)return true;return false;}
    private int dist(String a,String b){int[] p=new int[b.length()+1],c=new int[b.length()+1];for(int j=0;j<=b.length();j++)p[j]=j;for(int i=1;i<=a.length();i++){c[0]=i;for(int j=1;j<=b.length();j++)c[j]=Math.min(Math.min(c[j-1]+1,p[j]+1),p[j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1));int[] t=p;p=c;c=t;}return p[b.length()];}
    private boolean generic(String q){return has(q,"что угодно","любое","сам выбери","расскажи что-нибудь","расскажи что нибудь","давай любое","неважно","все равно");}
    private boolean isQuestion(String q){return q.contains("?")||has(q,"что такое","кто такой","кто такая","почему","зачем","как ","сколько","когда","где ","расскажи","объясни","найди","какой","какая","какие");}
    private String topic(String q){if(has(q,"космос","планет","галактик","звезд","астроном"))return "space";if(has(q,"нейросет","машинное обучение","искусственный интеллект"," ии "))return "ai";if(has(q,"компьютер","процессор","программ","интернет","java","python"))return "computer";if(has(q,"истори","рим","египет","средневек"))return "history";if(has(q,"океан","море","акул","кит"))return "ocean";if(has(q,"животн","собак","кошка","биолог"))return "biology";if(has(q,"энерг","электричеств","физик"))return "energy";return null;}
    private String name(String t){switch(t){case "space":return "космос";case "ai":return "искусственный интеллект";case "computer":return "компьютеры";case "history":return "историю";case "ocean":return "океан";case "biology":return "биологию";case "energy":return "энергию";default:return t;}}
    private String quick(String q){if(q.contains("сколько дней")&&q.contains("недел"))return "В одной неделе 7 дней.";if(q.contains("сколько минут")&&q.contains("час"))return "В одном часе 60 минут.";if(q.contains("сколько секунд")&&q.contains("минут"))return "В одной минуте 60 секунд.";if(has(q,"столица чехии","столица чех"))return "Столица Чехии — Прага.";if(q.contains("столица франции"))return "Столица Франции — Париж.";if(q.contains("сколько планет"))return "В Солнечной системе 8 планет.";if(q.contains("самая большая планета"))return "Самая большая планета Солнечной системы — Юпитер.";return null;}
    private boolean english(String s){int a=0,b=0;for(char c:s.toCharArray()){if(c>='a'&&c<='z'||c>='A'&&c<='Z')a++;if(c>='а'&&c<='я'||c>='А'&&c<='Я')b++;}return a>b;}
    private Double calc(String q){String x=q.replace("сколько будет","").replace("посчитай","").replace("вычисли","").replace("чему равно","").trim();if(x.contains("="))x=x.substring(0,x.indexOf("=")).trim();x=x.replace('×','*').replace('·','*').replace('÷','/').replace(',','.');if(!x.matches("[0-9+\\-*/^()., %]+"))return null;try{Parser p=new Parser(x);double v=p.parse();return Double.isNaN(v)||Double.isInfinite(v)?null:v;}catch(Exception e){return null;}}
    private String fmt(double v){if(Math.abs(v-Math.rint(v))<1e-9)return String.valueOf((long)Math.rint(v));return new DecimalFormat("0.########").format(v);}
    private static class Parser{
        final String s;int pos=-1,ch;Parser(String s){this.s=s;next();}void next(){ch=++pos<s.length()?s.charAt(pos):-1;}boolean eat(int c){while(ch==' ')next();if(ch==c){next();return true;}return false;}
        double parse(){double x=expr();while(ch==' ')next();if(ch!=-1)throw new IllegalArgumentException();return x;}
        double expr(){double x=term();for(;;){if(eat('+'))x+=term();else if(eat('-'))x-=term();else return x;}}
        double term(){double x=power();for(;;){if(eat('*'))x*=power();else if(eat('/')){double d=power();if(d==0)throw new ArithmeticException();x/=d;}else if(eat('%'))x%=power();else return x;}}
        double power(){double x=factor();if(eat('^'))x=Math.pow(x,power());return x;}
        double factor(){while(ch==' ')next();if(eat('+'))return factor();if(eat('-'))return -factor();int st=pos;if(eat('(')){double v=expr();if(!eat(')'))throw new IllegalArgumentException();return v;}while((ch>='0'&&ch<='9')||ch=='.')next();if(st==pos)throw new IllegalArgumentException();return Double.parseDouble(s.substring(st,pos));}
    }
}
