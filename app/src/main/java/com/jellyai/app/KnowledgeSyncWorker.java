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
import java.util.concurrent.*;

public class KnowledgeSyncWorker extends Worker {
    private static final String[][] PAGES={
        {"ai","Искусственный_интеллект"},{"machine_learning","Машинное_обучение"},{"neural_network","Нейронная_сеть"},
        {"space","Космос"},{"solar_system","Солнечная_система"},{"sun","Солнце"},{"earth","Земля"},{"moon","Луна"},
        {"mars","Марс"},{"jupiter","Юпитер"},{"black_hole","Чёрная_дыра"},{"galaxy","Галактика"},{"star","Звезда"},
        {"computer","Компьютер"},{"processor","Центральный_процессор"},{"programming","Программирование"},{"java","Java"},{"python","Python"},
        {"internet","Интернет"},{"web","Всемирная_паутина"},{"robot","Робот"},{"algorithm","Алгоритм"},{"data","Данные"},
        {"history","История"},{"ancient_rome","Древний_Рим"},{"ancient_egypt","Древний_Египет"},{"middle_ages","Средние_века"},
        {"europe","Европа"},{"czech","Чехия"},{"prague","Прага"},{"brno","Брно"},{"germany","Германия"},{"france","Франция"},
        {"geography","География"},{"ocean","Океан"},{"pacific","Тихий_океан"},{"climate","Климат"},{"weather","Погода"},
        {"physics","Физика"},{"chemistry","Химия"},{"mathematics","Математика"},{"geometry","Геометрия"},{"electricity","Электричество"},
        {"energy","Энергия"},{"atom","Атом"},{"molecule","Молекула"},{"gravity","Гравитация"},{"light","Свет"},
        {"biology","Биология"},{"cell","Клетка"},{"dna","ДНК"},{"evolution","Эволюция"},{"human_body","Анатомия_человека"},
        {"animals","Животные"},{"dog","Собака"},{"cat","Кошка"},{"octopus","Осьминог"},{"whale","Кит"},
        {"plants","Растение"},{"photosynthesis","Фотосинтез"},{"ecology","Экология"},{"food","Питание"},
        {"medicine","Медицина"},{"vaccination","Вакцинация"},{"sleep","Сон"},{"brain","Мозг"},
        {"language","Язык"},{"literature","Литература"},{"poetry","Поэзия"},{"art","Искусство"},{"music","Музыка"},
        {"inventions","Изобретение"},{"printing","Книгопечатание"},{"democracy","Демократия"},{"economics","Экономика"},
        {"architecture","Архитектура"},{"engineering","Инженерия"},{"aviation","Авиация"},{"oceans","Морская_биология"}
    };

    public KnowledgeSyncWorker(@NonNull Context c,@NonNull WorkerParameters p){super(c,p);}

    @NonNull @Override public Result doWork(){
        SharedPreferences prefs=getApplicationContext().getSharedPreferences("jelly_knowledge",Context.MODE_PRIVATE);
        ExecutorService pool=Executors.newFixedThreadPool(8);
        CompletionService<Boolean> done=new ExecutorCompletionService<>(pool);
        for(String[] page:PAGES)done.submit(()->downloadPage(page[0],page[1],prefs));
        int updated=0,finished=0;
        long deadline=System.currentTimeMillis()+45000L;
        try{
            while(finished<PAGES.length&&!isStopped()){
                long left=deadline-System.currentTimeMillis();if(left<=0)break;
                Future<Boolean> f=done.poll(left,TimeUnit.MILLISECONDS);if(f==null)break;
                finished++;try{if(f.get())updated++;}catch(Exception ignored){}
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        finally{pool.shutdownNow();}
        prefs.edit().putLong("last_sync",System.currentTimeMillis()).putInt("last_sync_count",updated).putInt("last_sync_total",PAGES.length).apply();
        return updated>0?Result.success():Result.retry();
    }

    private boolean downloadPage(String key,String page,SharedPreferences prefs){
        HttpURLConnection connection=null;
        try{
            URL url=new URL("https://ru.wikipedia.org/api/rest_v1/page/summary/"+java.net.URLEncoder.encode(page,"UTF-8"));
            connection=(HttpURLConnection)url.openConnection();
            connection.setConnectTimeout(3500);connection.setReadTimeout(4500);
            connection.setRequestProperty("User-Agent","JellyAI/1.3 (Android educational project)");
            if(connection.getResponseCode()!=200)return false;
            StringBuilder body=new StringBuilder();
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(connection.getInputStream(),"UTF-8"))){
                String line;while((line=reader.readLine())!=null)body.append(line);
            }
            String extract=new JSONObject(body.toString()).optString("extract","");
            if(extract.isEmpty())return false;
            prefs.edit().putString("wiki_"+key,extract).apply();
            return true;
        }catch(Exception ignored){return false;}
        finally{if(connection!=null)connection.disconnect();}
    }
}
