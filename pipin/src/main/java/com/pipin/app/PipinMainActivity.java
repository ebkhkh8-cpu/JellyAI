package com.pipin.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;
import java.util.concurrent.*;

public final class PipinMainActivity extends Activity {
    private LinearLayout log;
    private EditText input;
    private TextView status;
    private AgentPool agents;
    private final ExecutorService chatExecutor=Executors.newSingleThreadExecutor();
    private JellySeaTransformerGenerator model;
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        model=new JellySeaTransformerGenerator(this);agents=new AgentPool(this);build();
        agents.setListener((q,r,c,f,last)->runOnUiThread(()->status.setText("В очереди: "+q+"   Работают: "+r+"   Готово: "+c+"   Ошибки: "+f+"\n"+last)));
    }
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private void build(){
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(14),dp(18),dp(12));root.setBackgroundColor(Color.BLACK);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView penguin=text("🐧",32,Color.WHITE);header.addView(penguin);
        TextView brand=text("Pipin 1",22,Color.WHITE);brand.setPadding(dp(12),0,0,0);header.addView(brand);root.addView(header);
        root.addView(text("Pipione · локальный режим",13,0xffbbbbbb));
        status=text("Агенты готовы · максимум 15",12,0xffdddddd);status.setPadding(0,dp(12),0,dp(12));root.addView(status);
        ScrollView scroll=new ScrollView(this);log=new LinearLayout(this);log.setOrientation(LinearLayout.VERTICAL);scroll.addView(log);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        input=new EditText(this);input.setTextColor(Color.WHITE);input.setHintTextColor(0xff999999);input.setHint("Напиши Пипину…");input.setSingleLine(false);root.addView(input,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(this);Button send=new Button(this);send.setText("Отправить");send.setOnClickListener(v->send());actions.addView(send,new LinearLayout.LayoutParams(0,-2,1));
        Button summon=new Button(this);summon.setText("Брадков, позови ×15");summon.setOnClickListener(v->{String q=input.getText().toString().trim();if(q.isEmpty())q="Проанализируйте задачу и предложите решение.";agents.summon(q,15);append("Ты позвал 15 брадков. Задачи выполняются локально.");});actions.addView(summon,new LinearLayout.LayoutParams(0,-2,1));root.addView(actions);setContentView(root);
        append("Привет! Я Pipin 1. Напиши запрос или позови брадков.");
    }
    private void send(){String q=input.getText().toString().trim();if(q.isEmpty())return;input.setText("");append("Ты: "+q);chatExecutor.execute(()->{String answer=model.generate(q,"medium","",null);runOnUiThread(()->append(answer==null?"Ошибка модели: "+model.getLastError():"Pipin: "+answer));});}
    private void append(String s){TextView t=text(s,15,Color.WHITE);t.setPadding(0,dp(8),0,dp(8));log.addView(t);}
    @Override protected void onDestroy(){super.onDestroy();agents.shutdown();chatExecutor.shutdownNow();}
}