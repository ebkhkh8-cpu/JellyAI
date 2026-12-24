package com.jellyai.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import androidx.work.*;
import java.util.List;

public final class AiTeachActivity extends Activity {
    private LinearLayout panel;
    private TextView log, status, metrics;
    private ProgressBar progress;
    private Button continueButton;
    private final Handler handler=new Handler();
    private final Runnable poll=new Runnable(){@Override public void run(){refresh();handler.postDelayed(this,1400);}};
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,float tl,float tr,float br,float bl){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadii(new float[]{dp(tl),dp(tl),dp(tr),dp(tr),dp(br),dp(br),dp(bl),dp(bl)});return d;
    }
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        boolean light="light".equals(getSharedPreferences("jelly_settings",0).getString("background_mode","dark"));
        String theme=getSharedPreferences("jelly_settings",0).getString("theme_color","purple");
        int bg=light?0xfff8f7f5:0xff171719, panelColor=light?0xffe6e5e3:0xff303036, ink=light?0xff242326:0xfff0eff4, muted=light?0xff747177:0xffb5b2bd, accent="blue".equals(theme)?0xff64a9ff:("teal".equals(theme)?0xff55c7b0:("pink".equals(theme)?0xffed91c2:(light?0xff8a69d6:0xffb69aff)));
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(panelColor);
        getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(bg);
        LinearLayout open=column();open.setGravity(Gravity.CENTER_VERTICAL);open.setPadding(dp(24),dp(10),dp(24),0);
        TextView eyebrow=text("JELLYAI  ·  ЛОКАЛЬНАЯ ЛАБОРАТОРИЯ",10,muted);eyebrow.setTypeface(Typeface.DEFAULT_BOLD);open.addView(eyebrow);
        TextView title=text("AiTeach",27,ink);title.setTypeface(Typeface.create("sans-serif-medium",0));
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(5);open.addView(title,tp);
        TextView subtitle=text("Обучение и накопление примеров",13,muted);open.addView(subtitle);
        root.addView(open,new FrameLayout.LayoutParams(-1,(int)(getResources().getDisplayMetrics().heightPixels*.25f),Gravity.TOP));
        panel=column();panel.setPadding(dp(20),dp(20),dp(20),dp(16));panel.setBackground(shape(panelColor,28,28,0,0));
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView penguin=new ImageView(this);penguin.setImageResource(R.drawable.pipin_pixel_penguin);penguin.setBackground(shape(0xff17181d,14,14,14,14));penguin.setClipToOutline(true);
        head.addView(penguin,new LinearLayout.LayoutParams(dp(54),dp(54)));
        LinearLayout brand=column();brand.setPadding(dp(12),0,0,0);
        TextView name=text("Pipin · помощник AiTeach",17,ink);name.setTypeface(Typeface.DEFAULT_BOLD);brand.addView(name);
        TextView desc=text("Состояние локального эксперимента",11,muted);brand.addView(desc);
        head.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=text("×",29,muted);close.setGravity(Gravity.CENTER);close.setOnClickListener(v->finish());head.addView(close,new LinearLayout.LayoutParams(dp(42),dp(46)));
        panel.addView(head);
        TextView explain=text("AiTeach собирает только разрешённые тобой примеры. Сейчас обучается отдельная мини-CBOW модель: 24 измерения, словарь до 192 слов. Это эксперимент, а не переобучение основной Sea 1.0.",12,muted);
        explain.setLineSpacing(dp(3),1f);LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-1,-2);ep.topMargin=dp(14);panel.addView(explain,ep);
        status=text("Проверяю состояние…",14,ink);status.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(15);panel.addView(status,sp);
        metrics=text("",12,muted);LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,-2);mp.topMargin=dp(6);panel.addView(metrics,mp);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,dp(5));pp.topMargin=dp(13);panel.addView(progress,pp);
        TextView terminalTitle=text("ЖУРНАЛ ОБУЧЕНИЯ",10,muted);terminalTitle.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(-1,-2);tlp.topMargin=dp(17);panel.addView(terminalTitle,tlp);
        log=text("",11,0xffd9dce6);log.setTypeface(Typeface.MONOSPACE);log.setPadding(dp(13),dp(12),dp(13),dp(12));log.setBackground(shape(0xff17181d,15,15,15,15));log.setMinHeight(dp(100));
        LinearLayout.LayoutParams lg=new LinearLayout.LayoutParams(-1,0,1);lg.topMargin=dp(8);panel.addView(log,lg);
        continueButton=new Button(this);continueButton.setText("Продолжить обучение");continueButton.setAllCaps(false);continueButton.setTextColor(Color.WHITE);continueButton.setBackground(shape(accent,17,17,17,17));
        continueButton.setOnClickListener(v->startTraining());
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(50));bp.topMargin=dp(13);panel.addView(continueButton,bp);
        TextView privacy=text("Данные остаются на устройстве · запуск можно продолжить вручную",10,muted);privacy.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pr=new LinearLayout.LayoutParams(-1,-2);pr.topMargin=dp(8);panel.addView(privacy,pr);
        int height=(int)(getResources().getDisplayMetrics().heightPixels*.75f);
        FrameLayout.LayoutParams panelLp=new FrameLayout.LayoutParams(-1,height,Gravity.BOTTOM);root.addView(panel,panelLp);
        setContentView(root);
        panel.setTranslationY(dp(60));panel.animate().translationY(0).setDuration(380).setInterpolator(new DecelerateInterpolator()).start();
        refresh();handler.postDelayed(poll,1200);
    }
    private void startTraining(){
        Constraints c=new Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).setRequiresBatteryNotLow(true).build();
        OneTimeWorkRequest request=new OneTimeWorkRequest.Builder(AiTeachBootstrapWorker.class).setConstraints(c).addTag("aiteach-training").build();
        WorkManager.getInstance(this).enqueueUniqueWork("aiteach-ui-training",ExistingWorkPolicy.KEEP,request);
        status.setText("Задание добавлено в очередь WorkManager");
        refresh();
    }
    private void refresh(){
        if(isFinishing())return;
        new Thread(()->{
            boolean running=false,queued=false;
            try{List<WorkInfo> infos=WorkManager.getInstance(this).getWorkInfosByTag("aiteach-training").get();for(WorkInfo w:infos){if(w.getState()==WorkInfo.State.RUNNING)running=true;if(w.getState()==WorkInfo.State.ENQUEUED||w.getState()==WorkInfo.State.BLOCKED)queued=true;}}catch(Exception ignored){}
            android.content.SharedPreferences p=getSharedPreferences("aiteach_state",0);
            long steps=p.getLong("training_steps",0);float loss=p.getFloat("last_loss",0);int examples=p.getInt("learned_dialogue_examples",0);
            int total=AiTeachConversationBridge.dataset(this).length();String state=p.getString("status","ещё не запускалось");
            boolean isRunning=running,isQueued=queued;
            runOnUiThread(()->{
                if(status==null)return;
                status.setText(isRunning?"Обучение выполняется":isQueued?"Обучение ожидает запуска":("Состояние: "+state));
                progress.setVisibility(isRunning?View.VISIBLE:View.GONE);
                continueButton.setEnabled(!isRunning&&!isQueued);continueButton.setAlpha(continueButton.isEnabled()?1f:.55f);
                metrics.setText("Примеров в архиве: "+total+"  ·  Последняя сессия: "+steps+" шагов  ·  loss "+String.format(java.util.Locale.US,"%.3f",loss));
                String stamp=p.getLong("last_training_ms",0)==0?"ещё не было":android.text.format.DateFormat.format("dd.MM.yyyy HH:mm",p.getLong("last_training_ms",0)).toString();
                log.setText("$ engine: "+p.getString("engine","tiny_cbow_sgd_v1")+"\n$ data: "+examples+" новых диалоговых примеров в последней сессии\n$ steps: "+steps+"\n$ loss: "+String.format(java.util.Locale.US,"%.4f",loss)+"\n$ last_run: "+stamp+"\n$ status: "+state+"\n$ main_model: Sea 1.0 (не изменялась)");
            });
        }).start();
    }
    @Override protected void onDestroy(){handler.removeCallbacks(poll);super.onDestroy();}
}