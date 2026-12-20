package com.jellyai.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.text.InputType;

/**
 * JCode workspace shell. JellyCode weights were trained, but the model and tokenizer are not yet connected;
 * this screen deliberately reports that state instead of pretending to generate code.
 */
public class JCodeActivity extends Activity {
    private int bg=0xff202123, surface=0xff2b2d30, fg=0xffeeeeee, muted=0xffa7a7a7, accent=0xffe6a17f;
    private TextView status, output;
    private EditText prompt;

    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView label(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;
    }
    private LinearLayout column(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        LinearLayout root=column();root.setBackgroundColor(bg);root.setPadding(dp(18),dp(20),dp(18),dp(18));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=label("‹",36,fg);back.setGravity(Gravity.CENTER);top.addView(back,new LinearLayout.LayoutParams(dp(42),dp(48)));
        back.setOnClickListener(v->finish());
        LinearLayout titles=column();
        TextView title=label("JCode",25,fg);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        TextView sub=label("JellyAI · пространство для программирования",12,muted);
        titles.addView(title);titles.addView(sub);top.addView(titles);
        root.addView(top);

        LinearLayout banner=column();banner.setPadding(dp(14),dp(13),dp(14),dp(13));banner.setBackground(shape(surface,16));
        TextView model=label("JellyCode 117M",16,accent);model.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        status=label("Модель ещё обучается и пока не подключена. JCode — отдельный интерфейс; генерация кода станет доступна после подготовки и подключения весов.",13,fg);
        status.setLineSpacing(dp(3),1f);banner.addView(model);
        LinearLayout.LayoutParams st=new LinearLayout.LayoutParams(-1,-2);st.topMargin=dp(6);banner.addView(status,st);
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(20);root.addView(banner,bp);

        TextView section=label("ЗАДАЧА ДЛЯ JCODE",11,muted);section.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        LinearLayout.LayoutParams sl=new LinearLayout.LayoutParams(-1,-2);sl.topMargin=dp(24);root.addView(section,sl);
        prompt=new EditText(this);prompt.setTextColor(fg);prompt.setHintTextColor(muted);prompt.setHint("Например: напиши приложение заметок на Java…");
        prompt.setTextSize(15);prompt.setGravity(Gravity.TOP|Gravity.START);prompt.setMinLines(4);prompt.setMaxLines(8);
        prompt.setPadding(dp(13),dp(12),dp(13),dp(12));prompt.setBackground(shape(surface,15));
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2);pp.topMargin=dp(9);root.addView(prompt,pp);

        Button run=new Button(this);run.setText("Подготовить код");run.setAllCaps(false);run.setTextColor(Color.WHITE);run.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffb96f50));
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(50));rp.topMargin=dp(12);root.addView(run,rp);
        run.setOnClickListener(v->{
            if(prompt.getText().toString().trim().isEmpty()){prompt.setError("Опиши задачу");return;}
            output.setText("Запрос сохранён в этом окне, но веса JellyCode 117M ещё не подключены. Сейчас кнопка не запускает генерацию. После интеграции подключим локальные веса и вывод файлов.");
            output.setVisibility(View.VISIBLE);
        });

        TextView outTitle=label("РЕЗУЛЬТАТ",11,muted);outTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        LinearLayout.LayoutParams ot=new LinearLayout.LayoutParams(-1,-2);ot.topMargin=dp(22);root.addView(outTitle,ot);
        output=label("Здесь появится код и объяснение после подключения модели.",13,muted);
        output.setPadding(dp(13),dp(13),dp(13),dp(13));output.setBackground(shape(surface,14));output.setVisibility(View.VISIBLE);
        LinearLayout.LayoutParams op=new LinearLayout.LayoutParams(-1,-2);op.topMargin=dp(8);root.addView(output,op);
        TextView footer=label("План: Python · Java · JavaScript · C++  |  локальная модель, без внешнего ИИ API",11,muted);
        footer.setLineSpacing(dp(3),1f);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=dp(18);root.addView(footer,fp);
        setContentView(root);
    }
}
