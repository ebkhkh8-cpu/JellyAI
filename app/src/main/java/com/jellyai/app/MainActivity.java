package com.jellyai.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.*;
import android.text.TextUtils;
import androidx.work.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final String STORE="jelly_chats";
    private LinearLayout messageList;
    private ScrollView scroll;
    private EditText composer;
    private TextView titleView;
    private JSONArray chats;
    private String currentId;
    private boolean light=false;
    private int bg, surface, bubbleUser, textColor, muted, accent;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        loadChats();
        scheduleSync();
        render();
        if (currentMessages().length()==0) addMessage("assistant","Привет! Я Jelly Sea 🪼\nТеперь у меня есть отдельные чаты и локальная справочная база. Пока я всё ещё экспериментальная модель, но буду постепенно становиться полезнее.");
    }

    private void loadChats() {
        String raw=getSharedPreferences(STORE,0).getString("data","");
        try { chats=raw.isEmpty()?new JSONArray():new JSONArray(raw); } catch(Exception e){ chats=new JSONArray(); }
        currentId=getSharedPreferences(STORE,0).getString("current","");
        if(chats.length()==0) createChat(false);
        if(findChat(currentId)==null) currentId=findChatId(0);
    }
    private JSONObject findChat(String id) {
        for(int i=0;i<chats.length();i++){ JSONObject c=chats.optJSONObject(i); if(c!=null && id.equals(c.optString("id"))) return c; }
        return null;
    }
    private String findChatId(int index){ JSONObject c=chats.optJSONObject(index); return c==null?"":c.optString("id"); }
    private JSONArray currentMessages(){ JSONObject c=findChat(currentId); return c==null?new JSONArray():c.optJSONArray("messages")==null?new JSONArray():c.optJSONArray("messages"); }
    private void saveChats(){
        getSharedPreferences(STORE,0).edit().putString("data",chats.toString()).putString("current",currentId).apply();
    }
    private void createChat(boolean redraw) {
        try {
            JSONObject c=new JSONObject(); c.put("id",UUID.randomUUID().toString()); c.put("title","Новый чат"); c.put("messages",new JSONArray());
            chats.put(c); currentId=c.getString("id"); saveChats();
        }catch(Exception ignored){}
        if(redraw) render();
    }
    private void addMessage(String role,String body) {
        try {
            JSONObject c=findChat(currentId); if(c==null)return;
            JSONArray a=c.optJSONArray("messages"); if(a==null){a=new JSONArray();c.put("messages",a);}
            JSONObject m=new JSONObject();m.put("role",role);m.put("text",body);a.put(m);
            if("user".equals(role) && "Новый чат".equals(c.optString("title"))) c.put("title",body.length()>28?body.substring(0,28)+"…":body);
            saveChats(); renderMessages();
        }catch(Exception ignored){}
    }

    private void scheduleSync() {
        Constraints constraints=new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        OneTimeWorkRequest once=new OneTimeWorkRequest.Builder(KnowledgeSyncWorker.class).setConstraints(constraints).build();
        WorkManager.getInstance(this).enqueueUniqueWork("jelly_first_knowledge_sync",ExistingWorkPolicy.KEEP,once);
        PeriodicWorkRequest periodic=new PeriodicWorkRequest.Builder(KnowledgeSyncWorker.class,12,TimeUnit.HOURS).setConstraints(constraints).build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("jelly_wiki_sync",ExistingPeriodicWorkPolicy.KEEP,periodic);
    }

    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;
    }
    private TextView label(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;
    }
    private void render() {
        bg=light?0xfff7f8fc:0xff111318;
        surface=light?0xffeef0f7:0xff20232b;
        bubbleUser=light?0xffdce7ff:0xff354b70;
        textColor=light?0xff191c24:0xfff1f0f7;
        muted=light?0xff656a78:0xffaeb2c0;
        accent=light?0xff405d9b:0xffb5c8ff;

        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(bg);
        root.setPadding(16,12,16,10);

        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView menu=label("☰",25,textColor);menu.setGravity(Gravity.CENTER);menu.setBackground(shape(surface,28));menu.setOnClickListener(v->showChats());
        header.addView(menu,new LinearLayout.LayoutParams(48,48));
        LinearLayout heading=new LinearLayout(this);heading.setOrientation(LinearLayout.VERTICAL);heading.setPadding(12,0,0,0);
        titleView=label("JellyAI",20,textColor);titleView.setTypeface(null,Typeface.BOLD);
        heading.addView(titleView);
        TextView sub=label("Jelly Sea (1)  ·  локальная модель",12,muted);heading.addView(sub);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView newChat=label("+",28,textColor);newChat.setGravity(Gravity.CENTER);newChat.setBackground(shape(surface,28));newChat.setOnClickListener(v->createChat(true));
        header.addView(newChat,new LinearLayout.LayoutParams(44,44));
        TextView theme=label(light?"☾":"☀",20,textColor);theme.setGravity(Gravity.CENTER);theme.setOnClickListener(v->{light=!light;render();});
        header.addView(theme,new LinearLayout.LayoutParams(42,44));
        root.addView(header);

        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setPadding(0,14,0,12);
        messageList=new LinearLayout(this);messageList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(messageList);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout composerRow=new LinearLayout(this);composerRow.setGravity(Gravity.CENTER_VERTICAL);composerRow.setPadding(12,5,5,5);composerRow.setBackground(shape(surface,28));
        composer=new EditText(this);composer.setSingleLine(false);composer.setMaxLines(4);composer.setTextColor(textColor);composer.setHintTextColor(muted);
        composer.setHint("Спроси Jelly Sea…");composer.setTextSize(16);composer.setBackgroundColor(Color.TRANSPARENT);composer.setPadding(8,9,8,9);
        composer.setImeOptions(EditorInfo.IME_ACTION_SEND);
        composer.setOnEditorActionListener((v,action,event)->{if(action==EditorInfo.IME_ACTION_SEND){sendMessage();return true;}return false;});
        composerRow.addView(composer,new LinearLayout.LayoutParams(0,-2,1));
        TextView send=label("↑",24,0xffffffff);send.setGravity(Gravity.CENTER);send.setTypeface(null,Typeface.BOLD);send.setBackground(shape(light?0xff405d9b:0xff526fae,24));
        send.setOnClickListener(v->sendMessage());composerRow.addView(send,new LinearLayout.LayoutParams(44,44));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(0,8,0,2);root.addView(composerRow,cp);
        setContentView(root);
        renderMessages();
    }

    private void renderMessages(){
        if(messageList==null)return;
        messageList.removeAllViews();
        JSONArray a=currentMessages();
        for(int i=0;i<a.length();i++){
            JSONObject m=a.optJSONObject(i);if(m==null)continue;
            boolean user="user".equals(m.optString("role"));
            LinearLayout row=new LinearLayout(this);row.setGravity(user?Gravity.RIGHT:Gravity.LEFT);
            TextView bubble=label(m.optString("text"),16,textColor);bubble.setMaxWidth((int)(getResources().getDisplayMetrics().widthPixels*0.80f));
            bubble.setPadding(16,12,16,12);bubble.setBackground(shape(user?bubbleUser:surface,22));
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.setMargins(user?42:0,5,user?0:42,5);
            row.addView(bubble,bp);messageList.addView(row,new LinearLayout.LayoutParams(-1,-2));
        }
        if(scroll!=null)scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void sendMessage(){
        if(composer==null)return;
        String q=composer.getText().toString().trim();if(q.isEmpty())return;
        composer.setText("");addMessage("user",q);
        String answer=new JellySeaModel(this).reply(q);
        addMessage("assistant",answer);
    }

    private void showChats(){
        ArrayList<String> names=new ArrayList<>();ArrayList<String> ids=new ArrayList<>();
        for(int i=chats.length()-1;i>=0;i--){JSONObject c=chats.optJSONObject(i);if(c!=null){names.add(c.optString("title","Чат"));ids.add(c.optString("id"));}}
        String[] items=names.toArray(new String[0]);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Твои чаты")
            .setItems(items,(d,which)->{currentId=ids.get(which);saveChats();render();})
            .setNeutralButton("Новый чат",(d,w)->createChat(true))
            .setPositiveButton("Закрыть",null).create();
        dialog.show();
    }
}
