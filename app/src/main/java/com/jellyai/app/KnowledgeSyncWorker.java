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
    private static final String[][] PAGES={
        {"ai","Artificial_intelligence"},{"space","Solar_System"},{"computer","Computer"},{"history","History"},{"ocean","Ocean"},{"energy","Energy"},{"biology","Animal"},{"czech","Czech_Republic"}
    };
    public KnowledgeSyncWorker(@NonNull Context c,@NonNull WorkerParameters p){super(c,p);}
    @NonNull @Override public Result doWork(){
        SharedPreferences prefs=getApplicationContext().getSharedPreferences("jelly_knowledge",Context.MODE_PRIVATE);
        int updated=0;
        for(String[] page:PAGES){
            if(isStopped())return Result.retry();
            HttpURLConnection connection=null;
            try{
                URL url=new URL("https://en.wikipedia.org/api/rest_v1/page/summary/"+page[1]);
                connection=(HttpURLConnection)url.openConnection();
                connection.setConnectTimeout(7000);connection.setReadTimeout(7000);
                connection.setRequestProperty("User-Agent","JellyAI/1.1 (Android educational project)");
                int code=connection.getResponseCode();
                if(code==200){
                    StringBuilder body=new StringBuilder();
                    try(BufferedReader reader=new BufferedReader(new InputStreamReader(connection.getInputStream(),"UTF-8"))){
                        String line;while((line=reader.readLine())!=null)body.append(line);
                    }
                    String extract=new JSONObject(body.toString()).optString("extract","");
                    if(!extract.isEmpty()){prefs.edit().putString("wiki_"+page[0],extract).apply();updated++;}
                }
            }catch(Exception ignored){}finally{if(connection!=null)connection.disconnect();}
        }
        prefs.edit().putLong("last_sync",System.currentTimeMillis()).putInt("last_sync_count",updated).apply();
        return Result.success();
    }
}
