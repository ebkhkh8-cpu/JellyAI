package com.pipin.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.core.view.WindowCompat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PipinMainActivity extends Activity {
    private int BG=0xfff7f7f8, CARD=0xffffffff, INK=0xff202124, MUTED=0xff74777d, ACCENT=0xff6d55c7;
    private LinearLayout root, messages;
    private ScrollView scroll;
    private EditText composer;
    private TextView agentSummary, agentLastStatus, clock, modelStatus;
    private AgentPool agents;
    private final ExecutorService chatExecutor=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler();
    private JellySeaTransformerGenerator model;
    private final StringBuilder history=new StringBuilder();
    private int configuredAgents=5;
    private boolean showAgentNames=true;
    private boolean codeMode=true;
    private String themeMode="light";
    private boolean orientationPromptShown=false;

    private final Runnable clockTick=new Runnable(){@Override public void run(){
        if(clock!=null)clock.setText(new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()));
        handler.postDelayed(this,30000);
    }};
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),true);
        themeMode=getSharedPreferences("pipin_settings",0).getString("theme","light");applyThemeColors();
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility("light".equals(themeMode)?(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR):0);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        getWindow().getDecorView().setFitsSystemWindows(true);
        configuredAgents=getSharedPreferences("pipin_settings",0).getInt("agent_count",5);
        history.append(getSharedPreferences("pipin_settings",0).getString("chat_history",""));
        showAgentNames=getSharedPreferences("pipin_settings",0).getBoolean("show_agent_names",true);
        model=new JellySeaTransformerGenerator(this);agents=new AgentPool(this);
        build();
         agents.setListener(new AgentPool.Listener(){
            @Override public void onChanged(int q,int r,int c,int f,String last){runOnUiThread(()->{
                if(agentSummary!=null)agentSummary.setText("Агенты: "+configuredAgents+" настроено · "+r+" работают · "+q+" в очереди · "+c+" готово · "+f+" ошибок");
                if(agentLastStatus!=null)agentLastStatus.setText(showAgentNames?last:last.replaceFirst("Агент \\d+ · [^ ]+","Агент"));
            });}
            @Override public void onResult(String result){runOnUiThread(()->append("assistant",showAgentNames?result:result.replaceFirst("Агент \\d+ · [^\\n]+\\n","Ответ агента\\n")));}
        });
        handler.post(clockTick);
        if(getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT
                && !getSharedPreferences("pipin_settings",0).getBoolean("orientation_prompt_shown",false)){
            getSharedPreferences("pipin_settings",0).edit().putBoolean("orientation_prompt_shown",true).apply();
            new AlertDialog.Builder(this).setTitle("Pipin на телефоне")
                .setMessage("В альбомной ориентации больше места для чата и Pipin Code. Повернуть экран?")
                .setNegativeButton("Остаться",null)
                .setPositiveButton("Повернуть",(d,w)->setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)).show();
        }
    }

    private void build(){
        root=column();root.setBackgroundColor(BG);root.setPadding(dp(16),dp(10),dp(16),dp(8));root.setFitsSystemWindows(true);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView avatar=new ImageView(this);avatar.setImageResource(R.drawable.pipin_pixel_penguin);avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);avatar.setPadding(dp(3),dp(3),dp(3),dp(3));
        avatar.setBackground(shape(0xff15161a,14));avatar.setClipToOutline(true);
        header.addView(avatar,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout brand=column();brand.setPadding(dp(10),0,0,0);
        TextView title=text("Pipin",20,INK);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        brand.addView(title);
        TextView sub=text("Локальный помощник",11,MUTED);brand.addView(sub);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView settings=actionChip("⚙");settings.setOnClickListener(v->showSettings());
        LinearLayout.LayoutParams setLp=new LinearLayout.LayoutParams(dp(44),dp(42));setLp.leftMargin=dp(7);setLp.topMargin=dp(9);header.addView(settings,setLp);
        root.addView(header);

        LinearLayout info=column();info.setPadding(dp(13),dp(9),dp(13),dp(9));info.setBackground(shape(CARD,17));
        LinearLayout meta=new LinearLayout(this);meta.setGravity(Gravity.CENTER_VERTICAL);
        modelStatus=text("Sea 1.0 · локальная ONNX-модель",12,INK);meta.addView(modelStatus,new LinearLayout.LayoutParams(0,-2,1));
        clock=text("--:--",12,MUTED);meta.addView(clock);info.addView(meta);
        agentSummary=text("Агенты · "+configuredAgents+" настроено · готов к работе",11,MUTED);
        LinearLayout.LayoutParams al=new LinearLayout.LayoutParams(-1,-2);al.topMargin=dp(5);info.addView(agentSummary,al);
        agentLastStatus=text("Статус: готов к работе",10,MUTED);
        LinearLayout.LayoutParams sl=new LinearLayout.LayoutParams(-1,-2);sl.topMargin=dp(3);info.addView(agentLastStatus,sl);
        LinearLayout.LayoutParams il=new LinearLayout.LayoutParams(-1,-2);il.topMargin=dp(10);root.addView(info,il);

        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        messages=column();messages.setPadding(dp(2),dp(12),dp(2),dp(14));scroll.addView(messages);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout composerCard=new LinearLayout(this);composerCard.setGravity(Gravity.CENTER_VERTICAL);composerCard.setPadding(dp(10),dp(6),dp(7),dp(6));composerCard.setFocusable(false);composerCard.setFocusableInTouchMode(false);
        GradientDrawable composerBg=shape(CARD,25);composerBg.setStroke(dp(1),themeMode.equals("light")?0xffe6e6e9:0xff484b53);composerCard.setBackground(composerBg);
        composer=new EditText(this);composer.setTextColor(INK);composer.setHintTextColor(MUTED);composer.setHint("Сообщение Pipin…");
        composer.setTextSize(15);composer.setSingleLine(false);composer.setMinLines(1);composer.setMaxLines(4);
        composer.setPadding(dp(8),dp(8),dp(8),dp(8));composer.setBackgroundColor(Color.TRANSPARENT);composer.setImeOptions(EditorInfo.IME_ACTION_SEND);
        composer.setOnEditorActionListener((v,a,e)->{if(a==EditorInfo.IME_ACTION_SEND){send();return true;}return false;});
        composerCard.addView(composer,new LinearLayout.LayoutParams(0,-2,1));
        TextView send=actionChip("↑");send.setTextColor(Color.WHITE);send.setTextSize(22);send.setBackground(shape(ACCENT,22));
        send.setOnClickListener(v->send());composerCard.addView(send,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout.LayoutParams cl=new LinearLayout.LayoutParams(-1,-2);cl.topMargin=dp(8);root.addView(composerCard,cl);
        composer.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        composer.setOnFocusChangeListener((v,hasFocus)->{if(hasFocus)scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));});
        TextView foot=text("Enter — отправить   ·   /help — команды",10,MUTED);foot.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fl=new LinearLayout.LayoutParams(-1,-2);fl.topMargin=dp(5);root.addView(foot,fl);
        setContentView(root);
        if(history.length()==0)append("assistant","Pipin Code готов. Опиши задачу — помогу написать и разобрать код. Команды: /help");
        else renderMessages();
    }

    private void applyThemeColors(){
        if("dark".equals(themeMode)){BG=0xff17181c;CARD=0xff24262c;INK=0xfff1f1f4;MUTED=0xffa4a7b0;ACCENT=0xff9278ed;}
        else if("amoled".equals(themeMode)){BG=Color.BLACK;CARD=0xff111111;INK=Color.WHITE;MUTED=0xffa0a0a0;ACCENT=0xffa18aff;}
        else{BG=0xfff7f7f8;CARD=Color.WHITE;INK=0xff202124;MUTED=0xff74777d;ACCENT=0xff6d55c7;}
    }

    private TextView actionChip(String value){TextView t=text(value,17,INK);t.setGravity(Gravity.CENTER);t.setBackground(shape(CARD,15));return t;}
    private void renderMessages(){
        if(messages==null)return;
        messages.removeAllViews();
        if(codeMode){
            TextView terminal=text("PIPIN CODE  ·  локальная генерация кода",12,Color.WHITE);
            terminal.setTypeface(Typeface.MONOSPACE);terminal.setPadding(dp(14),dp(12),dp(14),dp(12));terminal.setBackground(shape(themeMode.equals("light")?0xff24252b:0xff080808,16));
            messages.addView(terminal,new LinearLayout.LayoutParams(-1,-2));
            TextView hint=text("Опиши задачу обычным языком. Pipin подготовит код и объяснит, что он делает.",13,MUTED);
            LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(12);messages.addView(hint,hp);
        }
        if(history.length()>0){
            String[] blocks=history.toString().split("\\n(?=Пользователь: |Ассистент: )");
            for(String block:blocks){if(block.trim().isEmpty())continue;boolean user=block.startsWith("Пользователь: ");String body=block.substring(block.indexOf(':')+1).trim();addBubble(user? "user":"assistant",body);}
        }
        scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void addBubble(String role,String body){
        boolean user="user".equals(role);
        LinearLayout row=new LinearLayout(this);row.setGravity(user?Gravity.END:Gravity.START);
        TextView bubble=text(body,15,user?Color.WHITE:INK);bubble.setLineSpacing(dp(2),1f);bubble.setPadding(dp(14),dp(11),dp(14),dp(11));
        if(codeMode&&!user){bubble.setTypeface(Typeface.MONOSPACE);bubble.setTextColor(0xffe6e7ed);bubble.setBackground(shape(themeMode.equals("light")?0xff24252b:0xff080808,19));}
        else bubble.setBackground(shape(user?ACCENT:CARD,19));
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams((int)(getResources().getDisplayMetrics().widthPixels*.82f),-2);
        bp.topMargin=dp(5);bp.bottomMargin=dp(5);row.addView(bubble,bp);messages.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private void append(String role,String body){
        if("user".equals(role))history.append("Пользователь: ").append(body.replace("\n"," ")).append('\n');
        else history.append("Ассистент: ").append(body.replace("\n"," ")).append('\n');
        if(history.length()>9000)history.delete(0,history.length()-7000);
        getSharedPreferences("pipin_settings",0).edit().putString("chat_history",history.toString()).apply();
        renderMessages();
    }

    private void send(){
        if(composer==null)return;String q=composer.getText().toString().trim();if(q.isEmpty())return;composer.setText("");
        if(handleCommand(q))return;
        String previous=history.toString();append("user",q);
        composer.clearFocus();
        chatExecutor.execute(()->{
            runOnUiThread(()->{if(modelStatus!=null)modelStatus.setText("Sea 1.0 · генерирует ответ…");if(agentLastStatus!=null)agentLastStatus.setText("Статус ИИ: обработка запроса");});
            String answer=codeMode?model.generateCode(q,previous,null):model.generate(q,"medium",previous,null);
            runOnUiThread(()->{if(modelStatus!=null)modelStatus.setText("Sea 1.0 · локальная ONNX-модель");if(agentLastStatus!=null)agentLastStatus.setText(answer==null?"Статус ИИ: ошибка генерации":"Статус ИИ: ответ готов");append("assistant",answer==null?"Не удалось получить ответ модели: "+model.getLastError():answer);});
        });
    }

    private boolean handleCommand(String q){
        String[] parts=q.trim().split("\\s+");String command=parts[0].toLowerCase(Locale.ROOT);
        switch(command){
            case "/help":
                append("user",q);append("assistant","Commands:\\n/Help : show all commands\\n/Agents : Shows the current number of agents (can also be viewed in settings.)\\n/Agents 1-15 : Configures the number of agents (you can also configure the number in the settings)");
                return true;
            case "/agents":
                if(parts.length>1 && "run".equalsIgnoreCase(parts[1])){
                    String task=q.length()>11?q.substring(11).trim():"";
                    if(task.isEmpty())task="Проанализируйте последний запрос пользователя и предложите полезные решения.";
                    append("user",q);int started=agents.summon(task,configuredAgents);
                    append("assistant",started==0?"Очередь уже заполнена (максимум 15 задач).":"Запущено задач: "+started+". На телефоне одновременно работают максимум две.");
                    return true;
                }
                if(parts.length>1){try{configuredAgents=Math.max(1,Math.min(15,Integer.parseInt(parts[1])));getSharedPreferences("pipin_settings",0).edit().putInt("agent_count",configuredAgents).apply();}catch(Exception ignored){}}
                append("user",q);append("assistant","Настроено агентов: "+configuredAgents+". Для запуска: /agents run [задача]. Одновременно на телефоне выполняются максимум два задания, остальные ждут в очереди.");
                return true;
            case "/status":
                append("user",q);String err=model.getLastError();boolean hasError=!err.isEmpty()&&!err.contains("ещё не запускалась");append("assistant","Модель: Sea 1.0, локальная ONNX. Агенты: "+configuredAgents+" в настройке. Параллельных задач: до 2 на телефоне. "+(hasError?"Последняя ошибка: "+err:"Модель готова к запуску."));return true;
            case "/model":append("user",q);append("assistant","Сейчас Pipin использует JellyAI Sea 1.0 (19,5 млн параметров) как общую экспериментальную модель. Отдельная обученная Pipione пока не подключена.");return true;
            case "/time":append("user",q);append("assistant",new SimpleDateFormat("HH:mm:ss, dd.MM.yyyy",Locale.getDefault()).format(new Date()));return true;
            case "/settings":append("user",q);showSettings();return true;
            case "/code":append("user",q);codeMode=!codeMode;renderMessages();append("assistant",codeMode?"Включён Pipin Code. Опиши, какой код нужен.":"Обычный режим чата.");return true;
            case "/clear":history.setLength(0);getSharedPreferences("pipin_settings",0).edit().remove("chat_history").apply();messages.removeAllViews();append("assistant","Диалог очищен.");return true;
            default:return false;
        }
    }


    private void showPairing(){
        String own;
        try{own=PairingVault.ownCode(this);}catch(Exception e){Toast.makeText(this,"Не удалось открыть защищённое хранилище: "+e.getMessage(),Toast.LENGTH_LONG).show();return;}
        String peer="не подключён";
        try{String p=PairingVault.peerCode(this);if(!p.isEmpty())peer=p;}catch(Exception ignored){}
        new AlertDialog.Builder(this).setTitle("Связь Pipin ↔ JellyAI")
            .setMessage("Твой код Pipin (скопируй и вставь в JellyAI):\\n\\n"+own+"\\n\\nКод JellyAI: "+peer+"\\n\\nКоды хранятся в зашифрованном файле приватной папки приложения. Обмен кодами сам по себе не передаёт данные и не создаёт сетевое соединение.")
            .setNeutralButton("Копировать код",(d,w)->{android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(android.content.ClipData.newPlainText("Pipin pairing code",own));Toast.makeText(this,"Код Pipin скопирован",Toast.LENGTH_SHORT).show();})
            .setNegativeButton("Добавить код JellyAI",(d,w)->showAddPeer()).setPositiveButton("Закрыть",null).show();
    }
    private void showAddPeer(){
        EditText input=new EditText(this);input.setSingleLine(false);input.setHint("PAIR1-…");input.setTextSize(14);
        new AlertDialog.Builder(this).setTitle("Добавить код JellyAI").setMessage("Вставь код, который скопировал в JellyAI.")
            .setView(input).setNegativeButton("Отмена",null).setPositiveButton("Подключить",(d,w)->{
                try{PairingVault.addPeer(this,input.getText().toString());Toast.makeText(this,"Код JellyAI сохранён в защищённом хранилище",Toast.LENGTH_LONG).show();}
                catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}
            }).show();
    }

    private void showSettings(){
        LinearLayout box=column();box.setPadding(dp(22),dp(18),dp(22),dp(10));box.setBackground(shape(CARD,22));
        TextView title=text("Настройки Pipin",21,INK);title.setTypeface(null,Typeface.BOLD);box.addView(title);
        TextView themeLabel=text("Тема приложения",14,INK);LinearLayout.LayoutParams tlp=new LinearLayout.LayoutParams(-1,-2);tlp.topMargin=dp(14);box.addView(themeLabel,tlp);
        RadioGroup themes=new RadioGroup(this);themes.setOrientation(RadioGroup.VERTICAL);
        String[] themeNames={"Светлая","Тёмная","AMOLED"};String[] themeValues={"light","dark","amoled"};
        for(int i=0;i<themeNames.length;i++){RadioButton rb=new RadioButton(this);rb.setText(themeNames[i]);rb.setTextColor(INK);rb.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));rb.setId(100+i);themes.addView(rb);if(themeValues[i].equals(themeMode))rb.setChecked(true);}
        themes.setOnCheckedChangeListener((g,id)->{if(id>=100&&id<=102){themeMode=themeValues[id-100];getSharedPreferences("pipin_settings",0).edit().putString("theme",themeMode).apply();}});
        box.addView(themes);
        Button openChat=new Button(this);openChat.setText("Открыть чат с Pipin");styleSettingsButton(openChat);box.addView(openChat);
        Button openCode=new Button(this);openCode.setText("Открыть Pipin Code");styleSettingsButton(openCode);box.addView(openCode);
        Button pairing=new Button(this);pairing.setText("Связь с JellyAI · коды");styleSettingsButton(pairing);pairing.setOnClickListener(v->showPairing());box.addView(pairing);\n        TextView label=text("Количество агентов: "+configuredAgents,14,INK);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(16);box.addView(label,lp);
        SeekBar count=new SeekBar(this);count.setMax(14);count.setProgress(configuredAgents-1);count.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));count.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        count.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){configuredAgents=p+1;label.setText("Количество агентов: "+configuredAgents);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){getSharedPreferences("pipin_settings",0).edit().putInt("agent_count",configuredAgents).apply();if(agentSummary!=null)agentSummary.setText("Агенты · "+configuredAgents+" настроено · готов к работе");}});
        box.addView(count);
        CheckBox names=new CheckBox(this);names.setText("Показывать имена и роли агентов");names.setTextColor(INK);names.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));names.setChecked(showAgentNames);
        names.setOnCheckedChangeListener((b,v)->{showAgentNames=v;getSharedPreferences("pipin_settings",0).edit().putBoolean("show_agent_names",v).apply();});box.addView(names);
        TextView note=text("На телефоне максимум два задания выполняются одновременно; остальные задачи ждут в очереди. Это ограничение защищает память и не означает 15 одновременных моделей.",12,MUTED);note.setPadding(0,dp(8),0,0);box.addView(note);
        String originalTheme=themeMode;
        AlertDialog dialog=new AlertDialog.Builder(this).setView(box).setPositiveButton("Готово",null).create();
        openChat.setOnClickListener(v->{codeMode=false;dialog.dismiss();renderMessages();});
        openCode.setOnClickListener(v->{codeMode=true;dialog.dismiss();renderMessages();});
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(shape(CARD,22));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ACCENT);
        dialog.setOnDismissListener(d->{if(!originalTheme.equals(themeMode))recreate();});
    }

    private void styleSettingsButton(Button button){button.setTextColor(INK);button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BG));button.setAllCaps(false);}

    private void launchAgents(String request){
        agents.summon(request,configuredAgents);
        append("assistant","Запустил до "+configuredAgents+" независимых задач. На телефоне они выполняются очередью с ограничением параллельности.");
    }

    @Override protected void onDestroy(){handler.removeCallbacks(clockTick);agents.shutdown();chatExecutor.shutdownNow();super.onDestroy();}
}