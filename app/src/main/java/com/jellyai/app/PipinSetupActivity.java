package com.jellyai.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;

public class PipinSetupActivity extends Activity {
    private int page=0;
    private LinearLayout root, body, footer;
    private final String[] titles={
        "Подключение к телефону","Подключение к компьютеру","Настройка Pipin 1",
        "Брадки-агенты","Моды Pipin","Изменение Pipin","Доступ и разрешения"
    };
    private final String[] descriptions={
        "Pipin сможет работать вместе с JellyAI на этом телефоне. Для начала оставь JellyAI установленной и выбери режим «Подключить к JellyAI».",
        "Для связи с компьютером понадобится отдельный клиент Pipin для ПК и безопасное сопряжение устройств. Не вводи коды сопряжения на чужих устройствах.",
        "Сейчас Pipin использует общую локальную модель JellyAI Sea 1.0. Отдельная модель Pipione ещё не обучена и не подключена — приложение честно покажет это в статусе.",
        "Настрой до 15 задач-агентов и запускай их командой /agents run. На телефоне одновременно выполняются максимум две задачи, остальные ждут в очереди, чтобы не перегружать память.",
        "Моды будут устанавливаться как пакеты Pipin с описанием запрашиваемых возможностей. Устанавливай только те, которым доверяешь.",
        "Можно будет менять тему, аватар и доступные команды. Системные файлы и настройки Android Pipin без разрешения менять не будет.",
        "Разрешения Android выдаются отдельно и только тобой. Поверх других приложений и фоновая работа необязательны; их можно включить позже в настройках."
    };

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        showWelcome();
    }
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private TextView button(String s,int bg,int fg,Runnable action){
        TextView v=label(s,15,fg);v.setGravity(Gravity.CENTER);v.setPadding(dp(18),dp(13),dp(18),dp(13));v.setBackground(shape(bg,16));v.setOnClickListener(w->action.run());return v;
    }
    private void showWelcome(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setGravity(Gravity.CENTER);root.setPadding(dp(26),dp(26),dp(26),dp(26));root.setBackgroundColor(0xfff7f6fb);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.pipin_pixel_penguin);logo.setBackground(shape(0xff17181b,22));logo.setClipToOutline(true);
        root.addView(logo,new LinearLayout.LayoutParams(dp(132),dp(132)));
        TextView title=label("Pipin",32,0xff292331);title.setTypeface(null,1);title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(13);root.addView(title,tp);
        TextView welcome=label("Твой отдельный AI-компаньон",19,0xff4c4557);welcome.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,-2);wp.topMargin=dp(9);root.addView(welcome,wp);
        TextView sub=label("Локальный чат · Pipin Code · до 15 задач-агентов",13,0xff77717f);sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(8);root.addView(sub,sp);
        LinearLayout features=new LinearLayout(this);features.setOrientation(LinearLayout.VERTICAL);features.setPadding(dp(18),dp(15),dp(18),dp(15));features.setBackground(shape(Color.WHITE,20));
        TextView f1=label("●  Отдельное приложение для телефона и Windows",13,0xff514b59);features.addView(f1);
        TextView f2=label("●  Настраиваемые агенты и локальная генерация",13,0xff514b59);LinearLayout.LayoutParams f2p=new LinearLayout.LayoutParams(-1,-2);f2p.topMargin=dp(9);features.addView(f2,f2p);
        TextView f3=label("●  Один аккуратный чат и режим Pipin Code",13,0xff514b59);LinearLayout.LayoutParams f3p=new LinearLayout.LayoutParams(-1,-2);f3p.topMargin=dp(9);features.addView(f3,f3p);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=dp(25);root.addView(features,fp);
        LinearLayout buttons=new LinearLayout(this);buttons.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(22);
        buttons.addView(button("Настроить Pipin",0xff6d55c7,Color.WHITE,()->showStep()),new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(9);
        buttons.addView(button("Не сейчас",0xffebe9ef,0xff514b59,()->finish()),cp);
        root.addView(buttons,bp);setContentView(root);
    }
    private void showStep(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(24),dp(26),dp(24),dp(22));root.setBackgroundColor(Color.WHITE);
        TextView brand=label("●  Pipin",17,0xff6d55c7);brand.setTypeface(null,1);root.addView(brand);
        TextView counter=label("ШАГ "+(page+1)+" ИЗ "+titles.length,11,0xff888888);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(34);root.addView(counter,cp);
        TextView heading=label(titles[page],25,Color.BLACK);heading.setTypeface(null,1);
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(10);root.addView(heading,hp);
        TextView desc=label(descriptions[page],16,0xff555555);desc.setLineSpacing(dp(5),1f);
        LinearLayout.LayoutParams dp0=new LinearLayout.LayoutParams(-1,0,1);dp0.topMargin=dp(18);root.addView(desc,dp0);
        LinearLayout nav=new LinearLayout(this);nav.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=button("Назад",0xffeeeeee,Color.DKGRAY,()->{if(page>0){page--;showStep();}else showWelcome();});
        nav.addView(back,new LinearLayout.LayoutParams(0,-2,1));
        TextView next=button(page==titles.length-1?"Готово":"Далее",Color.BLACK,Color.WHITE,()->{if(page<titles.length-1){page++;showStep();}else showDone();});
        LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,-2,1);np.leftMargin=dp(10);nav.addView(next,np);
        root.addView(nav);setContentView(root);
    }
    private void showDone(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setGravity(Gravity.CENTER);root.setPadding(dp(24),dp(24),dp(24),dp(24));root.setBackgroundColor(0xfff7f6fb);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.pipin_pixel_penguin);logo.setBackground(shape(0xff17181b,20));logo.setClipToOutline(true);root.addView(logo,new LinearLayout.LayoutParams(dp(100),dp(100)));
        TextView done=label("Pipin готов к настройке",25,0xff292331);done.setTypeface(null,1);done.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(18);root.addView(done,p);
        TextView note=label("Сначала выбери разрешения, а затем установи отдельное приложение.",14,0xff77717f);note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams n=new LinearLayout.LayoutParams(-1,-2);n.topMargin=dp(8);root.addView(note,n);
        LinearLayout actions=new LinearLayout(this);actions.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(25);
        actions.addView(button("Разрешения поверх приложений",0xff6d55c7,Color.WHITE,()->openOverlay()),new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(9);
        actions.addView(button("Настройки фоновой работы",0xffebe9ef,0xff514b59,()->openBackground()),bp);
        LinearLayout.LayoutParams xp=new LinearLayout.LayoutParams(-1,-2);xp.topMargin=dp(9);
        actions.addView(button("Скачать Pipin 1 · APK / EXE",0xffe9e3f7,0xff6244b8,()->new AlertDialog.Builder(this).setTitle("Pipin 1 · готовые сборки").setMessage("APK для Android и EXE для Windows собраны. Открой GitHub Actions, выбери последний успешный запуск и скачай артефакт Pipin-1-APK или Windows EXE. Сейчас Pipin использует общую модель Sea 1.0; отдельная Pipione ещё не обучена.").setNegativeButton("Позже",null).setPositiveButton("Открыть сборки",(d,w)->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/ebkhkh8-cpu/JellyAI/actions")));}catch(Exception ignored){}}).show()),xp);
        root.addView(actions,ap);
        LinearLayout.LayoutParams close=new LinearLayout.LayoutParams(-1,-2);close.topMargin=dp(12);
        root.addView(button("Закрыть",0xffebe9ef,0xff514b59,()->finish()),close);
        setContentView(root);
    }
    private void openOverlay(){
        if(Build.VERSION.SDK_INT>=23&&!Settings.canDrawOverlays(this)){
            Intent i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+getPackageName()));startActivity(i);
        } else Toast.makeText(this,"Разрешение уже включено.",Toast.LENGTH_SHORT).show();
    }
    private void openBackground(){
        try{Intent i=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()));startActivity(i);}
        catch(Exception e){Toast.makeText(this,"Открой настройки приложения и выбери раздел «Батарея».",Toast.LENGTH_LONG).show();}
    }
    private class Penguin extends View {
        private final Paint p=new Paint(3);
        Penguin(){super(PipinSetupActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        protected void onDraw(Canvas c){
            super.onDraw(c);float w=getWidth(),h=getHeight(),s=Math.min(w,h);c.save();c.translate((w-s)/2,(h-s)/2);c.scale(s/100f,s/100f);
            p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);c.drawCircle(50,50,49,p);
            p.setColor(Color.BLACK);c.drawOval(19,12,81,91,p);
            p.setColor(Color.WHITE);c.drawOval(29,37,71,84,p);
            p.setColor(Color.WHITE);c.drawOval(31,25,48,44,p);c.drawOval(52,25,69,44,p);
            p.setColor(Color.BLACK);c.drawCircle(40,34,3.2f,p);c.drawCircle(60,34,3.2f,p);
            p.setColor(0xffffb52e);Path beak=new Path();beak.moveTo(44,43);beak.lineTo(56,43);beak.lineTo(50,51);beak.close();c.drawPath(beak,p);
            p.setColor(0xffffb52e);c.drawOval(27,86,45,94,p);c.drawOval(55,86,73,94,p);
            c.restore();
        }
    }
}
