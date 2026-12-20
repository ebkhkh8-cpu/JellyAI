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

    public String reply(String input){return reply(input,"sea2");}

    public String reply(String input,String modelId){
        String original=input==null?"":input.trim(),q=norm(original);
        if(q.isEmpty())return "Напиши, что у тебя на уме. Я попробую помочь.";
        boolean en=isEnglishInput(original);
        if(has(q,"попкорн","popcorn"))return popcorn(en);
        String cooking=recipeReply(original,q,en);
        if(cooking!=null){prefs.edit().putString("last_answer",cooking).apply();return cooking;}
        Double n=calc(q);if(n!=null)return en?"The result is "+fmt(n)+".":"Получилось: "+fmt(n)+".";
        if(has(q,"привет","здравствуй","доброе утро","добрый вечер","хай","hello","hi"))return en?"Hi! What would you like help with?":"Привет! Что хочешь узнать?";
        if(identityIntent(q)||has(q,"как тебя зовут","твое имя","твоё имя","расскажи о себе","что ты умеешь","твои возможности","who are you","what are you")){
            String label="dialog_beta".equals(modelId)?"JellyAI DialogAI Beta":("sea2".equals(modelId)?"JellyAI Sea 2.0":("ocean1".equals(modelId)?"JellyAI Ocean (1)":"Jelly Sea (1)"));
            return "Я "+label+" — экспериментальный помощник JellyAI. Могу отвечать на вопросы, помогать с простыми задачами и искать справочную информацию, когда не знаю ответа. Мои возможности зависят от подключённых компонентов, поэтому я пока не языковая модель уровня Claude.";
        }
        if(has(q,"как дела","как ты","как поживаешь"))return en?"I'm ready to help. What are you working on?":"Готова помочь. Что обсудим?";
        if(has(q,"спасибо","благодарю","thanks","thank you"))return en?"You're welcome!":"Всегда пожалуйста!";
        String poem=poemReply(q);
        if(poem!=null){prefs.edit().putString("last_answer",poem).apply();return poem;}
        if(isCzech(q)){prefs.edit().putString("pending_topic","czech").apply();return czech();}
        if(generic(q)){
            String pending=prefs.getString("pending_topic","");
            if("czech".equals(pending))return czech();
            String last=prefs.getString("last_answer","");
            return last.isEmpty()?"Давай! Могу начать с интересного факта: у осьминога три сердца, а кровь у него голубоватая. Хочешь ещё факт или выберем тему?":"Конечно. Мы до этого говорили вот о чём:\n\n"+last;
        }
        String quick=quick(q);if(quick!=null){prefs.edit().putString("last_answer",quick).apply();return quick;}
        String topic=topic(q);
        if(topic!=null){
            prefs.edit().putString("pending_topic",topic).apply();
            String art=prefs.getString("wiki_"+topic,"");
            if(!art.isEmpty()&&!english(art)){String ans="Вот что удалось найти про "+name(topic)+":\n\n"+art;prefs.edit().putString("last_answer",ans).apply();return ans;}
            if("space".equals(topic))return "Космос — огромное пространство за пределами Земли. В нём находятся звёзды, планеты, галактики, туманности и многое другое. Самая интересная часть — то, что мы до сих пор не знаем, насколько велика Вселенная.";
            if("ai".equals(topic))return "Искусственный интеллект — программы, которые умеют выполнять задачи вроде анализа текста, распознавания изображений и поиска закономерностей. Современные языковые модели учатся находить связи в огромных объёмах текстов и генерировать ответы.";
        }
        if(isQuestion(q)||has(q,"расскажи","объясни","найди","кто такой","кто такая"))return null;
        return "Пока не уверена, что правильно поняла тебя. Можешь чуть подробнее объяснить, что имеешь в виду?";
    }

    private String poemReply(String q){
        if(has(q,"маяковск")&&(has(q,"стих","стихотвор","прочитай","почитай","любой","прочесть")||q.contains("маяковский")))
            return mayakovsky();
        if(has(q,"придумай стих","сочини стих","напиши стих","создай стих","стихотворение про","стих про")){
            String subject="мечту";
            if(has(q,"космос","звезд","планет"))subject="космос";
            else if(has(q,"море","океан","волны"))subject="море";
            else if(has(q,"дружб","друг"))subject="дружбу";
            else if(has(q,"ноч","луна"))subject="ночь";
            else if(has(q,"дожд"))subject="дождь";
            else if(has(q,"любов"))subject="добро";
            else if(has(q,"собак","пёс","пес"))subject="собаку";
            else if(has(q,"кот","кош"))subject="кота";
            else if(has(q,"город"))subject="город";
            else if(has(q,"мими"))subject="Мими";
            return originalPoem(subject);
        }
        return null;
    }
    private String mayakovsky(){
        return "Владимир Маяковский — «Послушайте!» (1914)\n\n"+
        "Послушайте!\n"+
        "Ведь, если звезды зажигают —\n"+
        "значит — это кому-нибудь нужно?\n"+
        "Значит — кто-то хочет, чтобы они были?\n"+
        "Значит — кто-то называет эти плевочки жемчужиной?\n\n"+
        "И, надрываясь\n"+
        "в метелях полуденной пыли,\n"+
        "врывается к богу,\n"+
        "боится, что опоздал,\n"+
        "плачет,\n"+
        "целует ему жилистую руку,\n"+
        "просит —\n"+
        "чтоб обязательно была звезда! —\n"+
        "клянется —\n"+
        "не перенесет эту беззвездную муку!\n\n"+
        "А после\n"+
        "ходит тревожный,\n"+
        "но спокойный наружно.\n"+
        "Говорит кому-то:\n"+
        "«Ведь теперь тебе ничего?\n"+
        "Не страшно?\n"+
        "Да?!»\n\n"+
        "Послушайте!\n"+
        "Ведь, если звезды\n"+
        "зажигают —\n"+
        "значит — это кому-нибудь нужно?\n"+
        "Значит — это необходимо,\n"+
        "чтобы каждый вечер\n"+
        "над крышами\n"+
        "загоралась хоть одна звезда?!\n\n"+
        "Сейчас прочитаю его вслух.";
    }
    private String originalPoem(String subject){
        return "Вот небольшой оригинальный стих про "+subject+":\n\n"+
        "Пускай "+subject+" шумит за окном,\n"+
        "А мысли рисуют далёкий маршрут.\n"+
        "И даже обычный, негромкий момент\n"+
        "Вдруг станет началом больших перемен.\n\n"+
        "Не бойся мечтать и искать свой ответ —\n"+
        "У каждой дороги найдётся рассвет.\n"+
        "И пусть впереди неизвестный простор,\n"+
        "Ты сам выбираешь следующий шаг.\n\n"+
        "Это мой собственный текст, не цитата.";
    }

    public boolean needsOnlineSearch(String input){
        String q=norm(input);
        if(q.isEmpty()||has(q,"привет","здравствуй","хай","спасибо","кто ты","как дела"))return false;
        return reply(input)==null;
    }
    public String searchOnline(String query){
        return searchOnline(query,"medium");
    }

    public String searchOnline(String query,String effort){
        prefs.edit().remove("last_search_thumbnail").apply();
        HttpURLConnection c=null;
        try{
            String googleResult=searchGoogle(query,effort);
            if(googleResult!=null)return googleResult;
            String lang=wikiLanguage(query);
            String cleaned=query.toLowerCase(Locale.ROOT).replace('ё','е')
                    .replaceAll("(?iu)\\b(расскажи|объясни|найди|что такое|кто такой|кто такая|почему|зачем|как|где|когда|информация о|пожалуйста)\\b"," ")
                    .replaceAll("[?!.:,]+"," ").replaceAll("\\s+"," ").trim();
            if(cleaned.isEmpty())cleaned=query;
            int limit="fast".equals(effort)?3:("max".equals(effort)?10:5);
            String api="https://"+lang+".wikipedia.org/w/api.php?action=query&list=search&srsearch="+URLEncoder.encode(cleaned,"UTF-8")+"&format=json&utf8=1&srlimit="+limit;
            c=(HttpURLConnection)new URL(api).openConnection();c.setConnectTimeout(6500);c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent","JellyAI-Sea/2.0 (Android educational app)");
            if(c.getResponseCode()!=200)return null;
            String json=read(c.getInputStream());JSONArray hits=new JSONObject(json).getJSONObject("query").getJSONArray("search");
            if(hits.length()==0)return null;
            String[] terms=cleaned.toLowerCase(Locale.ROOT).split(" ");
            String title="";String snippet="";int best=-1;
            for(int i=0;i<hits.length();i++){
                JSONObject hit=hits.getJSONObject(i);
                String candidate=hit.optString("title","");
                String candidateSnippet=android.text.Html.fromHtml(hit.optString("snippet",""),android.text.Html.FROM_HTML_MODE_LEGACY).toString();
                String hay=(candidate+" "+candidateSnippet).toLowerCase(Locale.ROOT);
                int score=0;
                for(String term:terms)if(term.length()>2&&hay.contains(term))score+=candidate.toLowerCase(Locale.ROOT).contains(term)?3:1;
                if(score>best){best=score;title=candidate;snippet=candidateSnippet;}
            }
            if(title.isEmpty()||best<=0)return null;
            c.disconnect();c=null;
            String url="https://"+lang+".wikipedia.org/api/rest_v1/page/summary/"+URLEncoder.encode(title.replace(' ','_'),"UTF-8");
            c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(6500);c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent","JellyAI-Sea/2.0 (Android educational app)");
            if(c.getResponseCode()!=200)return null;
            JSONObject page=new JSONObject(read(c.getInputStream()));String extract=page.optString("extract","");
            if(extract.isEmpty())return null;
            JSONObject thumbnail=page.optJSONObject("thumbnail");
            String thumbnailUrl=thumbnail==null?"":thumbnail.optString("source","");
            prefs.edit().putString("last_answer",extract).putString("last_search_title",title)
                    .putString("last_search_thumbnail",thumbnailUrl).apply();
            String intro=isEnglishInput(query)?"I interpreted your question as being about "+title+". Here is the relevant summary:":"Похоже, ты спрашиваешь о теме «"+title+"». Вот главное по найденной статье:";
            return intro+"\\n\\n"+extract+"\\n\\n"+(isEnglishInput(query)?"Source: Wikipedia.":"Источник: Википедия.");
        }catch(Exception e){return null;}finally{if(c!=null)c.disconnect();}
    }
    private String searchGoogle(String query,String effort) {
        String key=prefs.getString("google_search_api_key","");
        String cx=prefs.getString("google_search_cx","");
        if(key.isEmpty()||cx.isEmpty())return null;
        HttpURLConnection connection=null;
        try {
            String url="https://www.googleapis.com/customsearch/v1?key="+URLEncoder.encode(key,"UTF-8")+
                "&cx="+URLEncoder.encode(cx,"UTF-8")+"&q="+URLEncoder.encode(query,"UTF-8")+
                "&num="+("fast".equals(effort)?"3":("max".equals(effort)?"10":"5"));
            connection=(HttpURLConnection)new URL(url).openConnection();
            connection.setConnectTimeout(6000);connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent","JellyAI-Ocean-2.0");
            if(connection.getResponseCode()!=200)return null;
            JSONObject root=new JSONObject(read(connection.getInputStream()));
            JSONArray items=root.optJSONArray("items");
            if(items==null||items.length()==0)return null;
            StringBuilder answer=new StringBuilder("Результаты Google Search:\\n\\n");
            int count=Math.min(items.length(),5);
            for(int i=0;i<count;i++){
                JSONObject item=items.optJSONObject(i);if(item==null)continue;
                String title=item.optString("title","Без названия");
                String snippet=item.optString("snippet","");
                String link=item.optString("link","");
                answer.append(i+1).append(". ").append(title).append("\\n");
                if(!snippet.isEmpty())answer.append(snippet).append("\\n");
                if(!link.isEmpty())answer.append(link).append("\\n");
                answer.append("\\n");
            }
            prefs.edit().putString("last_answer",answer.toString()).putString("last_search_title","Google Search").putString("last_search_thumbnail","").apply();
            return answer.toString().trim()+"\\n\\nПроверь важные сведения по открытым источникам.";
        } catch(Exception ignored) { return null; }
        finally { if(connection!=null)connection.disconnect(); }
    }

    public String lastSearchThumbnail(){
        return prefs.getString("last_search_thumbnail","");
    }

    private String read(InputStream in)throws Exception{
        StringBuilder b=new StringBuilder();try(BufferedReader r=new BufferedReader(new InputStreamReader(in,"UTF-8"))){String line;while((line=r.readLine())!=null)b.append(line);}return b.toString();
    }
    private String czech(){
        String s="Чехия (официально — Чешская Республика) — государство в Центральной Европе. Столица — Прага, государственный язык — чешский, валюта — чешская крона. Чехия не имеет выхода к морю и граничит с Германией, Польшей, Австрией и Словакией. Страна известна историческими городами, замками, университетами и промышленностью. Крупные города: Прага, Брно, Острава и Пльзень.\n\nЕсли хочешь, могу отдельно рассказать про историю, города или жизнь в Чехии.";
        prefs.edit().putString("last_answer",s).putString("pending_topic","czech").apply();return s;
    }
    private String recipeReply(String original,String q,boolean en){
        if(!has(q,"приготов","рецепт","испеч","сделать","как готовить","how to make","recipe","bake"))return null;
        String dish=null,kind=null;
        if(has(q,"молочная девочка","молочн девоч")){dish="торт «Молочная девочка»";kind="milk";}
        else if(has(q,"чизкейк","чиз кейк")){dish="чизкейк";kind="cheese";}
        else if(has(q,"шарлот")){dish="шарлотку";kind="charlotte";}
        else if(has(q,"блин")){dish="блины";kind="pancake";}
        else if(has(q,"пицц")){dish="пиццу";kind="pizza";}
        else if(has(q,"пирог")){dish="пирог";kind="pie";}
        else if(has(q,"торт","тортик")){dish="торт";kind="cake";}
        else if(has(q,"печень")){dish="печенье";kind="cookie";}
        else if(has(q,"кекс","маффин")){dish="кекс";kind="muffin";}
        else if(has(q,"омлет")){dish="омлет";kind="omelet";}
        else if(has(q,"паст","макарон")){dish="пасту";kind="pasta";}
        else return null;
        if(en)return "I understood that you want to make "+dish+". I can give you a tailored recipe, but this version currently has only a small built-in recipe guide. Tell me the exact type or ingredients you have, and I’ll narrow it down.";
        if("milk".equals(kind))return "Торт «Молочная девочка» 🥛🍰\n\nДля коржей: примерно 2 яйца, банка сгущённого молока, 160 г муки, 1 ч. л. разрыхлителя. Для крема: 400 г сливок для взбивания и 150–200 г творожного сыра или густого крем-сыра.\n\n1. Смешай яйца со сгущённым молоком.\n2. Просей муку с разрыхлителем и аккуратно вмешай.\n3. Раздели тесто на тонкие одинаковые коржи и выпекай каждый на пергаменте при 180 °C примерно 5–7 минут, до лёгкого золотистого оттенка.\n4. Полностью остуди коржи.\n5. Взбей холодные сливки с крем-сыром до устойчивого крема.\n6. Промажь коржи кремом, собери торт и оставь в холодильнике на несколько часов.\n\nЭто базовый домашний вариант; время выпечки зависит от толщины коржей и духовки.";
        if("pancake".equals(kind))return "Тонкие блины 🥞\n\nИнгредиенты: 2 яйца, 500 мл молока, около 200 г муки, 1 ст. л. сахара, щепотка соли и 2 ст. л. растительного масла.\n\n1. Взбей яйца с сахаром и солью.\n2. Влей часть молока, добавь муку и размешай без комочков.\n3. Добавь оставшееся молоко и масло.\n4. Дай тесту постоять 10 минут.\n5. Выпекай тонкие блины на слегка смазанной разогретой сковороде, переворачивая, когда края подсохнут.";
        if("charlotte".equals(kind))return "Яблочная шарлотка 🍎\n\nИнгредиенты: 3 яйца, 150 г сахара, 150 г муки, 3–4 яблока, 1 ч. л. разрыхлителя и немного масла для формы.\n\n1. Разогрей духовку до 180 °C.\n2. Взбей яйца с сахаром до светлой пышной массы.\n3. Аккуратно вмешай муку с разрыхлителем.\n4. Нарежь яблоки, выложи в форму и залей тестом.\n5. Выпекай примерно 30–40 минут; готовность проверь деревянной шпажкой.";
        if("omelet".equals(kind))return "Простой омлет 🍳\n\nСмешай 2 яйца с 2 ст. л. молока и щепоткой соли. Вылей на слегка смазанную сковороду, накрой крышкой и готовь на небольшом огне, пока середина полностью не схватится. Можно добавить сыр или овощи.";
        if("pizza".equals(kind))return "Домашняя пицца 🍕\n\nДля простого теста смешай 250 г муки, 150 мл тёплой воды, 1 ч. л. сухих дрожжей, 1 ст. л. масла и щепотку соли. Дай тесту подняться около часа. Раскатай, добавь томатный соус, сыр и начинку. Выпекай при 220 °C примерно 10–15 минут, пока края не зарумянятся.";
        if("pasta".equals(kind))return "Простая паста 🍝\n\nОтвари пасту в подсоленной воде по времени на упаковке. На сковороде прогрей немного масла, добавь томатный соус или сливки, затем смешай с готовой пастой. Добавь сыр и зелень по вкусу.";
        if("cookie".equals(kind))return "Домашнее печенье 🍪\n\nСмешай 100 г мягкого масла с 100 г сахара, добавь 1 яйцо, затем примерно 200 г муки и 1 ч. л. разрыхлителя. Сформируй небольшие шарики, слегка приплюсни и выпекай при 180 °C около 10–12 минут, пока края не станут золотистыми.";
        if("muffin".equals(kind))return "Простые кексы 🧁\n\nСмешай 2 яйца, 120 г сахара, 100 мл молока и 80 мл масла. Добавь 200 г муки и 1,5 ч. л. разрыхлителя. Разложи тесто по формочкам примерно на две трети и выпекай при 180 °C около 18–22 минут.";
        if("cheese".equals(kind))return "Чизкейк 🍰\n\nДля основы измельчи 200 г печенья и смешай с 80 г растопленного масла, утрамбуй в форму. Для начинки смешай 500 г сливочного сыра, 120 г сахара и 2 яйца до однородности. Вылей на основу и выпекай при 150–160 °C примерно 50–60 минут, затем полностью остуди и охлади в холодильнике.";
        if("pie".equals(kind))return "Пирог 🥧\n\nУточню начинку: яблочный, ягодный, мясной или другой? Для универсального сладкого теста можно смешать 2 яйца, 120 г сахара, 100 г растопленного масла, 250 г муки и 1 ч. л. разрыхлителя. Выложи тесто в форму, добавь начинку и выпекай при 180 °C до готовности. Время зависит от начинки и толщины пирога.";
        return "Простой домашний торт 🍰\n\nДля бисквита взбей 4 яйца со 120 г сахара до пышной светлой массы, аккуратно вмешай 120 г муки и выпекай в форме при 175–180 °C примерно 25–30 минут. Остуди, разрежь на коржи, добавь крем по вкусу и охлади перед подачей. Если ты имел в виду конкретный торт, напиши название — например, медовик, Наполеон или «Молочная девочка».";
    }

    private String popcorn(boolean en){
        if(en)return "Here's a simple stovetop popcorn recipe:\n\n1. Add 2–3 tablespoons of neutral oil to a large pot and heat it over medium heat.\n2. Add 2–3 popcorn kernels and cover the pot.\n3. When those kernels pop, add about 1/3 cup of popcorn kernels in an even layer.\n4. Cover, leaving a tiny gap for steam, and gently shake the pot every few seconds.\n5. When popping slows to about 2 seconds between pops, remove the pot from the heat.\n6. Season with salt or melted butter and serve.\n\nBe careful when opening the lid: hot steam can escape.";
        return "Вот простой рецепт попкорна на плите:\n\n1. Налей в большую кастрюлю 2–3 столовые ложки растительного масла и нагрей на среднем огне.\n2. Положи 2–3 зёрнышка и накрой крышкой.\n3. Когда они раскроются, добавь примерно треть стакана кукурузы для попкорна.\n4. Накрой крышкой, оставив небольшую щель для выхода пара, и время от времени осторожно встряхивай кастрюлю.\n5. Когда хлопки станут редкими — примерно раз в 2 секунды, — сними кастрюлю с огня.\n6. Добавь соль или немного растопленного масла.\n\nОткрывай крышку осторожно: из кастрюли может выйти горячий пар.";
    }
    private boolean isEnglishInput(String s){
        int latin=0,cyr=0;
        for(int i=0;i<s.length();i++){char c=s.charAt(i);if((c>='a'&&c<='z')||(c>='A'&&c<='Z'))latin++;else if((c>='а'&&c<='я')||(c>='А'&&c<='Я')||c=='ё'||c=='Ё')cyr++;}
        return latin>cyr;
    }
    private String wikiLanguage(String q){
        if(isEnglishInput(q))return "en";
        for(int i=0;i<q.length();i++){Character.UnicodeBlock b=Character.UnicodeBlock.of(q.charAt(i));if(b==Character.UnicodeBlock.ARABIC)return "ar";if(b==Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS)return "zh";if(b==Character.UnicodeBlock.HIRAGANA||b==Character.UnicodeBlock.KATAKANA)return "ja";}
        return "ru";
    }
    private String norm(String s){return s.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[^\\p{L}\\p{N}+*/^().,% -]"," ").replaceAll("\\s+"," ").trim();}
    private boolean has(String q,String... a){for(String s:a)if(q.contains(s))return true;return false;}
    private boolean identityIntent(String q){
        if((q.contains("кто")&&q.contains("ты"))||q.contains("ты кто")||q.contains("кто ты"))return true;
        if(q.contains("who")&&q.contains("you"))return true;
        String[] words=q.split(" ");
        boolean who=false,you=false;
        for(String word:words){
            if(dist(word,"кто")<=1||dist(word,"who")<=1)who=true;
            if(dist(word,"ты")<=1||dist(word,"you")<=1)you=true;
        }
        return who&&you;
    }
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
