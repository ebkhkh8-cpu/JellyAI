package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import org.json.JSONArray;
import org.json.JSONObject;

/** Explicitly opt-in, on-device collection of short dialogue examples for AiTeach. */
public final class AiTeachConversationBridge {
    private AiTeachConversationBridge() {}

    public static synchronized void record(Context context, String question, String answer) {
        SharedPreferences settings=context.getSharedPreferences("jelly_settings",0);
        if(!settings.getBoolean("aiteach_learn_from_chat",false)) return;
        String q=clean(question), a=clean(answer);
        if(q.isEmpty()||a.isEmpty()) return;
        SharedPreferences store=context.getSharedPreferences("aiteach_pending",0);
        JSONArray items;
        try { items=new JSONArray(store.getString("examples","[]")); }
        catch(Exception e) { items=new JSONArray(); }
        try {
            JSONObject item=new JSONObject();
            item.put("text",q+" "+a);
            items.put(item);
            while(items.length()>40) {
                JSONArray trimmed=new JSONArray();
                for(int i=items.length()-40;i<items.length();i++) trimmed.put(items.get(i));
                items=trimmed;
            }
            store.edit().putString("examples",items.toString()).apply();
        } catch(Exception ignored) { return; }
        Constraints constraints=new Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).setRequiresBatteryNotLow(true).build();
        OneTimeWorkRequest request=new OneTimeWorkRequest.Builder(AiTeachBootstrapWorker.class).setConstraints(constraints).addTag("aiteach-training").build();
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniqueWork("aiteach-dialogue-training",ExistingWorkPolicy.KEEP,request);
    }

    static String[] pending(Context context) {
        try {
            JSONArray items=new JSONArray(context.getSharedPreferences("aiteach_pending",0).getString("examples","[]"));
            String[] out=new String[items.length()];
            for(int i=0;i<items.length();i++) out[i]=items.optJSONObject(i)==null?"":items.optJSONObject(i).optString("text","");
            return out;
        } catch(Exception e) { return new String[0]; }
    }

    static void clearPending(Context context) {
        context.getSharedPreferences("aiteach_pending",0).edit().putString("examples","[]").apply();
    }

    private static String clean(String value) {
        if(value==null) return "";
        String s=value.replaceAll("\\s+"," ").trim();
        return s.length()>600?s.substring(0,600):s;
    }
}
