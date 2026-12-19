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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

public class KnowledgeSyncWorker extends Worker {
    private static final String[][] PAGES={
        {"ai","Искусственный_интеллект"},{"space","Космос"},{"computer","Компьютер"},{"history","История"},{"ocean","Океан"},{"energy","Энергия"},{"biology","Биология"},{"czech","Чехия"},
        {"physics","Физика"},{"chemistry","Химия"},{"mathematics","Математика"},{"geography","География"},{"astronomy","Астрономия"},{"climate","Изменение_климата"},{"electricity","Электричество"},{"robotics","Робот"},{"internet","Интернет"},{"programming","Программирование"},{"cell","Клетка"},{"medicine","Медицина"},{"plants","Растение"},{"animals","Животные"},{"marine","Морская_биология"},{"europe","Европа"},{"prague","Прага"},{"brno","Брно"},{"democracy","Демократия"},{"language","Язык"},{"art","Искусство"},{"music","Музыка"},{"inventions","Изобретение"},{"ecology","Экология"}
    };
    public KnowledgeSyncWorker(@NonNull Context c,@NonNull WorkerParameters p){super(c,p);}

    @NonNull @Override public Result doWork(){
        SharedPreferences prefs=getApplicationContext().getSharedPreferences("jelly_knowledge",Context.MODE_PRIVATE);
        ExecutorService pool=Executors.newFixedThreadPool(6);
        List<Future<Boolean>> jobs=new ArrayList<>();
        for(String[] page:PAGES){
            jobs.add(pool.submit(()->downloadPage(page[0],page[1],prefs)));
        }
        int updated=0;
        try{
            for(Future<Boolean> job:jobs){
                if(isStopped()){pool.shutdownNow();return Result.retry();}
                try{if(job.get(12,TimeUnit.SECONDS))updated++;}catch(Exception ignored){}
            }
        }finally{pool.shutdownNow();}
        prefs.edit().putLong("last_sync",System.currentTimeMillis()).putInt("last_sync_count",updated).apply();
        return updated>0?Result.success():Result.retry();
    }

    private boolean downloadPage(String key,String page,SharedPreferences prefs){
        HttpURLConnection connection=null;
        try{
            URL url=new URL("https://ru.wikipedia.org/api/rest_v1/page/summary/"+page);
            connection=(HttpURLConnection)url.openConnection();
            connection.setConnectTimeout(4000);connection.setReadTimeout(5000);
            connection.setRequestProperty("User-Agent","JellyAI/1.1 (Android educational project)");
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
