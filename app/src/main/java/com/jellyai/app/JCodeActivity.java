package com.jellyai.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * JellyCode beta workspace.
 * The current local generator creates honest starter templates; trained JellyCode weights
 * and a compatible tokenizer are not yet integrated into Android inference.
 * User-approved prompt/code pairs can be exported as JSONL for later fine-tuning.
 */
public class JCodeActivity extends Activity {
    private final int bg=0xff202123, surface=0xff2b2d30, fg=0xffeeeeee, muted=0xffa7a7a7, accent=0xffe6a17f;
    private static final int EXPORT_DATASET=771;
    private EditText prompt;
    private TextView output, status;
    private String latestCode="";
    private String latestPrompt="";
    private JSONArray examples;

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
    private Button actionButton(String title){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffa96549));return b;
    }

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        examples=loadExamples();

        LinearLayout root=column();root.setBackgroundColor(bg);
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(16),dp(10),dp(16),dp(8));
        TextView back=label("‹",36,fg);back.setGravity(Gravity.CENTER);top.addView(back,new LinearLayout.LayoutParams(dp(42),dp(48)));
        back.setOnClickListener(v->finish());
        LinearLayout titles=column();
        TextView title=label("JellyCode",24,fg);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        TextView sub=label("Локальная мастерская кода · Beta",12,muted);
        titles.addView(title);titles.addView(sub);top.addView(titles,new LinearLayout.LayoutParams(0,-2,1));\n        ImageView jellyMascot=new ImageView(this);jellyMascot.setImageResource(R.drawable.jellycode_pixel);jellyMascot.setScaleType(ImageView.ScaleType.FIT_CENTER);top.addView(jellyMascot,new LinearLayout.LayoutParams(dp(54),dp(54)));
        root.addView(top);

        ScrollView scroll=new ScrollView(this);LinearLayout body=column();body.setPadding(dp(18),dp(8),dp(18),dp(24));
        LinearLayout banner=column();banner.setPadding(dp(15),dp(14),dp(15),dp(14));banner.setBackground(shape(surface,18));
        TextView model=label("JellyCode 117M · подготовка к интеграции",15,accent);model.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        status=label("Нейросетевые веса пока не подключены к Android. Сейчас работает офлайн-генератор стартовых шаблонов; он не выдаёт себя за обученную модель.",13,fg);
        status.setLineSpacing(dp(3),1f);banner.addView(model);
        LinearLayout.LayoutParams st=new LinearLayout.LayoutParams(-1,-2);st.topMargin=dp(7);banner.addView(status,st);
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.bottomMargin=dp(18);body.addView(banner,bp);

        TextView section=label("ОПИШИ, ЧТО НУЖНО СОЗДАТЬ",11,muted);section.setTypeface(Typeface.DEFAULT,Typeface.BOLD);body.addView(section);
        prompt=new EditText(this);prompt.setTextColor(fg);prompt.setHintTextColor(muted);prompt.setHint("Например: создай простую HTML-страницу портфолио…");
        prompt.setTextSize(15);prompt.setGravity(Gravity.TOP|Gravity.START);prompt.setMinLines(3);prompt.setMaxLines(7);
        prompt.setPadding(dp(13),dp(12),dp(13),dp(12));prompt.setBackground(shape(surface,15));
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2);pp.topMargin=dp(9);body.addView(prompt,pp);

        Button generate=actionButton("Создать стартовый код");
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-1,dp(50));gp.topMargin=dp(11);body.addView(generate,gp);
        generate.setOnClickListener(v->generateCode());

        TextView outTitle=label("РЕЗУЛЬТАТ",11,muted);outTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        LinearLayout.LayoutParams ot=new LinearLayout.LayoutParams(-1,-2);ot.topMargin=dp(22);body.addView(outTitle,ot);
        output=label("Здесь появится стартовый код. Его можно скопировать и доработать.",13,fg);
        output.setTypeface(Typeface.MONOSPACE);output.setPadding(dp(14),dp(14),dp(14),dp(14));output.setBackground(shape(surface,14));
        output.setTextIsSelectable(true);
        LinearLayout.LayoutParams op=new LinearLayout.LayoutParams(-1,-2);op.topMargin=dp(8);body.addView(output,op);

        LinearLayout actions=new LinearLayout(this);actions.setOrientation(LinearLayout.HORIZONTAL);
        Button copy=actionButton("Копировать");Button save=actionButton("Сохранить пример");
        actions.addView(copy,new LinearLayout.LayoutParams(0,dp(48),1));
        LinearLayout.LayoutParams saveLp=new LinearLayout.LayoutParams(0,dp(48),1);saveLp.leftMargin=dp(8);actions.addView(save,saveLp);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(10);body.addView(actions,ap);
        copy.setOnClickListener(v->copyCode());
        save.setOnClickListener(v->saveExample());

        TextView trainTitle=label("БЫСТРОЕ ОБУЧЕНИЕ · ПОДГОТОВКА ДАННЫХ",11,muted);trainTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        LinearLayout.LayoutParams tt=new LinearLayout.LayoutParams(-1,-2);tt.topMargin=dp(24);body.addView(trainTitle,tt);
        TextView trainInfo=label("Сохраняй удачные пары «задача → код». Кнопка ниже экспортирует их в JSONL для последующего обучения JellyCode в Colab. Само обучение пока запускается отдельно.",12,muted);
        trainInfo.setLineSpacing(dp(3),1f);LinearLayout.LayoutParams ti=new LinearLayout.LayoutParams(-1,-2);ti.topMargin=dp(7);body.addView(trainInfo,ti);
        TextView count=label("Сохранено примеров: "+examples.length(),13,accent);count.setTag("count");LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(8);body.addView(count,cp);
        Button export=actionButton("Экспортировать датасет JSONL");
        LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-1,dp(50));ep.topMargin=dp(9);body.addView(export,ep);
        export.setOnClickListener(v->exportDataset());

        TextView footer=label("Работает без внешнего ИИ API и без интернета. Планируемые языки: Python · Java · JavaScript · C++.",11,muted);
        footer.setLineSpacing(dp(3),1f);LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=dp(18);body.addView(footer,fp);
        scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
    }

    private JSONArray loadExamples(){
        try{return new JSONArray(getSharedPreferences("jellycode_training",0).getString("examples","[]"));}
        catch(Exception e){return new JSONArray();}
    }
    private void generateCode(){
        latestPrompt=prompt.getText().toString().trim();
        if(latestPrompt.isEmpty()){prompt.setError("Опиши задачу");return;}
        String q=latestPrompt.toLowerCase(java.util.Locale.ROOT);
        if(q.contains("html")||q.contains("сайт")||q.contains("страниц")||q.contains("веб")){
            latestCode="<!doctype html>\n<html lang=\"ru\">\n<head>\n  <meta charset=\"utf-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n  <title>Мой проект</title>\n  <style>\n    body { font-family: system-ui, sans-serif; margin: 0; padding: 40px; background: #f4f4f5; color: #202124; }\n    main { max-width: 760px; margin: auto; padding: 28px; border-radius: 18px; background: white; }\n    button { padding: 10px 16px; border: 0; border-radius: 10px; cursor: pointer; }\n  </style>\n</head>\n<body>\n  <main>\n    <h1>Мой проект</h1>\n    <p>Здесь начни описывать свою идею.</p>\n    <button onclick=\"alert('Привет!')\">Нажми меня</button>\n  </main>\n</body>\n</html>";
        }else if(q.contains("java")||q.contains("android")){
            latestCode="public class MainActivity extends android.app.Activity {\n    @Override\n    protected void onCreate(android.os.Bundle savedInstanceState) {\n        super.onCreate(savedInstanceState);\n\n        android.widget.TextView title = new android.widget.TextView(this);\n        title.setText(\"Моё приложение\");\n        title.setTextSize(24);\n        title.setGravity(android.view.Gravity.CENTER);\n\n        setContentView(title);\n    }\n}";
        }else if(q.contains("калькулятор")||q.contains("calculator")){
            latestCode="def calculate(a: float, operator: str, b: float) -> float:\n    if operator == \"+\":\n        return a + b\n    if operator == \"-\":\n        return a - b\n    if operator == \"*\":\n        return a * b\n    if operator == \"/\":\n        if b == 0:\n            raise ValueError(\"Деление на ноль\")\n        return a / b\n    raise ValueError(\"Неизвестная операция\")\n\n\nif __name__ == \"__main__\":\n    print(calculate(12, \"*\", 3))";
        }else{
            latestCode="# "+latestPrompt.replace("\n"," ")+"\n\ndef main():\n    # TODO: реализуй основную логику проекта\n    print(\"Проект запущен\")\n\n\nif __name__ == \"__main__\":\n    main()";
        }
        output.setText(latestCode);
        status.setText("Создан локальный стартовый шаблон. Это не результат нейросетевой генерации; проверь и адаптируй код под свою задачу.");
    }
    private void copyCode(){
        if(latestCode.isEmpty()){Toast.makeText(this,"Сначала создай код",Toast.LENGTH_SHORT).show();return;}
        ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("JellyCode",latestCode));
        Toast.makeText(this,"Код скопирован",Toast.LENGTH_SHORT).show();
    }
    private void saveExample(){
        if(latestCode.isEmpty()||latestPrompt.isEmpty()){Toast.makeText(this,"Сначала создай код",Toast.LENGTH_SHORT).show();return;}
        try{
            JSONObject item=new JSONObject();item.put("prompt",latestPrompt);item.put("completion",latestCode);
            examples.put(item);
            while(examples.length()>500)examples.remove(0);
            getSharedPreferences("jellycode_training",0).edit().putString("examples",examples.toString()).apply();
            TextView count=(TextView)findCountView(getWindow().getDecorView());
            if(count!=null)count.setText("Сохранено примеров: "+examples.length());
            Toast.makeText(this,"Пример сохранён для будущего обучения",Toast.LENGTH_SHORT).show();
        }catch(Exception e){Toast.makeText(this,"Не удалось сохранить пример",Toast.LENGTH_SHORT).show();}
    }
    private View findCountView(View view){
        if(view instanceof TextView && "count".equals(view.getTag()))return view;
        if(view instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){View found=findCountView(group.getChildAt(i));if(found!=null)return found;}
        }
        return null;
    }
    private void exportDataset(){
        if(examples.length()==0){Toast.makeText(this,"Пока нет сохранённых примеров",Toast.LENGTH_SHORT).show();return;}
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/x-ndjson");intent.putExtra(Intent.EXTRA_TITLE,"jellycode-dialogue-dataset.jsonl");
        startActivityForResult(intent,EXPORT_DATASET);
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==EXPORT_DATASET&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){
            try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){
                if(out==null)throw new Exception("No output stream");
                for(int i=0;i<examples.length();i++){
                    out.write(examples.getJSONObject(i).toString().getBytes("UTF-8"));out.write('\n');
                }
                Toast.makeText(this,"Датасет экспортирован: "+examples.length()+" примеров",Toast.LENGTH_LONG).show();
            }catch(Exception e){Toast.makeText(this,"Не удалось экспортировать датасет",Toast.LENGTH_LONG).show();}
        }
    }
}
