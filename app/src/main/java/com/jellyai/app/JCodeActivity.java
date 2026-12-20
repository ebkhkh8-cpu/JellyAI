package com.jellyai.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** JellyCode terminal-style workspace. */
public class JCodeActivity extends Activity {
    private static final int BG=0xff050505, PANEL=0xff111214, FG=0xffeeeeee, MUTED=0xff888b91, PURPLE=0xffa78bfa, GREEN=0xffa6e3a1;
    private EditText prompt;
    private LinearLayout transcript;
    private ScrollView scroll;
    private TextView modelLabel;
    private String latestCode="";
    private String latestPrompt="";
    private JSONArray examples;

    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView label(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private Button button(String value){Button b=new Button(this);b.setText(value);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setTextSize(13);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff6d4ac7));return b;}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        examples=loadExamples();
        if(!getPreferences(0).getBoolean("landscape_tip_shown",false)){
            new AlertDialog.Builder(this).setTitle("JellyCode")
                .setMessage("Рекомендуется горизонтальное положение телефона — так в терминале будет больше места.")
                .setPositiveButton("Понятно",(d,w)->getPreferences(0).edit().putBoolean("landscape_tip_shown",true).apply())
                .setNeutralButton("Повернуть экран",(d,w)->{getPreferences(0).edit().putBoolean("landscape_tip_shown",true).apply();setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);})
                .show();
        }

        LinearLayout root=column();root.setBackgroundColor(BG);root.setPadding(dp(12),dp(8),dp(12),dp(8));
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mascot=new ImageView(this);mascot.setImageResource(R.drawable.jellycode_pixel);mascot.setScaleType(ImageView.ScaleType.FIT_CENTER);
        header.addView(mascot,new LinearLayout.LayoutParams(dp(62),dp(62)));
        TextView title=label("JellyCode",17,FG);title.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
        LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(0,-2,1);titleLp.leftMargin=dp(8);header.addView(title,titleLp);
        modelLabel=label("JellyCode Beta  ▾",12,PURPLE);modelLabel.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);modelLabel.setPadding(dp(10),dp(8),dp(10),dp(8));modelLabel.setBackground(shape(PANEL,10));
        modelLabel.setOnClickListener(v->showModelInfo());header.addView(modelLabel);
        root.addView(header,new LinearLayout.LayoutParams(-1,dp(66)));
        LinearLayout modes=new LinearLayout(this);modes.setGravity(Gravity.CENTER_VERTICAL);modes.setPadding(dp(2),dp(3),dp(2),dp(5));
        Spinner thinking=new Spinner(this);
        String[] thinkingNames={"Быстро","Обычно","Глубже"};
        android.widget.ArrayAdapter<String> thinkingAdapter=new android.widget.ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,thinkingNames);
        thinking.setAdapter(thinkingAdapter);
        String savedLevel=getSharedPreferences("jelly_settings",0).getString("reasoning_level","normal");
        thinking.setSelection("fast".equals(savedLevel)?0:("deep".equals(savedLevel)?2:1));
        thinking.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> p){}
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){getSharedPreferences("jelly_settings",0).edit().putString("reasoning_level",pos==0?"fast":(pos==2?"deep":"normal")).apply();}
        });
        modes.addView(thinking,new LinearLayout.LayoutParams(dp(125),dp(40)));
        CheckBox searchToggle=new CheckBox(this);searchToggle.setText("Поиск");searchToggle.setTextColor(MUTED);
        searchToggle.setTextSize(12);searchToggle.setButtonTintList(android.content.res.ColorStateList.valueOf(PURPLE));
        searchToggle.setChecked(getSharedPreferences("jelly_settings",0).getBoolean("search_mode",false));
        searchToggle.setOnCheckedChangeListener((b,v)->getSharedPreferences("jelly_settings",0).edit().putBoolean("search_mode",v).apply());
        modes.addView(searchToggle,new LinearLayout.LayoutParams(-2,dp(40)));
        root.addView(modes,new LinearLayout.LayoutParams(-1,dp(42)));

        TextView divider=label("────────────────────────────────────────",10,0xff33343a);
        root.addView(divider,new LinearLayout.LayoutParams(-1,dp(10)));
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);
        transcript=column();transcript.setPadding(dp(2),dp(8),dp(2),dp(12));scroll.addView(transcript);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(getPreferences(0).getBoolean("terminal_welcome_seen",false)){
            addTerminalLine("system","JellyCode terminal готов. Напиши задачу после символа >.");
        }else{
            addTerminalLine("system","JellyCode terminal · Beta\nВведи задачу для кода или просто поговори со мной.\nПодсказка: длинный код можно скопировать кнопкой под блоком.");
            getPreferences(0).edit().putBoolean("terminal_welcome_seen",true).apply();
        }

        LinearLayout inputPanel=column();inputPanel.setPadding(dp(8),dp(6),dp(8),dp(6));inputPanel.setBackground(shape(PANEL,13));
        LinearLayout inputRow=new LinearLayout(this);inputRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView promptMark=label(">",18,GREEN);promptMark.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);promptMark.setPadding(dp(5),0,dp(8),0);inputRow.addView(promptMark);
        prompt=new EditText(this);prompt.setTextColor(FG);prompt.setHintTextColor(0xff777982);prompt.setHint("Напиши команду или сообщение…");
        prompt.setTextSize(14);prompt.setTypeface(Typeface.MONOSPACE);prompt.setSingleLine(false);prompt.setMinLines(1);prompt.setMaxLines(4);
        prompt.setPadding(dp(4),dp(8),dp(4),dp(8));prompt.setBackgroundColor(Color.TRANSPARENT);prompt.setImeOptions(EditorInfo.IME_ACTION_SEND);
        prompt.setOnEditorActionListener((v,a,e)->{if(a==EditorInfo.IME_ACTION_SEND){send();return true;}return false;});
        inputRow.addView(prompt,new LinearLayout.LayoutParams(0,-2,1));
        Button send=button("Отправить");send.setMinWidth(0);send.setPadding(dp(8),0,dp(8),0);
        inputRow.addView(send,new LinearLayout.LayoutParams(-2,dp(42)));send.setOnClickListener(v->send());
        inputPanel.addView(inputRow);
        root.addView(inputPanel,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout bottom=new LinearLayout(this);bottom.setGravity(Gravity.CENTER_VERTICAL);bottom.setPadding(dp(4),dp(5),dp(4),0);
        TextView hint=label("Enter — отправить · Shift+Enter — новая строка",10,MUTED);bottom.addView(hint,new LinearLayout.LayoutParams(0,-2,1));
        TextView saved=label("Примеры: "+examples.length(),10,MUTED);bottom.addView(saved);
        root.addView(bottom);
        setContentView(root);
    }

    private JSONArray loadExamples(){try{return new JSONArray(getSharedPreferences("jellycode_training",0).getString("examples","[]"));}catch(Exception e){return new JSONArray();}}
    private void showModelInfo(){new AlertDialog.Builder(this).setTitle("Модель JellyCode").setMessage("JellyCode Beta. Обученные веса JellyCode 117M и совместимый токенизатор пока не подключены к Android-инференсу. Экран терминала и локальные функции работают, но это ещё не полноценная нейросеть для программирования.").setPositiveButton("ОК",null).show();}

    private void send(){
        if(prompt==null)return;
        String q=prompt.getText().toString().trim();if(q.isEmpty())return;
        prompt.setText("");addTerminalLine("user",q);
        if(looksLikeCodeTask(q)){
            latestPrompt=q;latestCode=generateStarterCode(q);
            addCodeBlock(latestCode);
            addTerminalLine("system","Создан стартовый шаблон. Проверь его и адаптируй под проект — обученная генерация кода пока не подключена.");
            saveExampleSilently(q,latestCode);
            return;
        }
        String level=getSharedPreferences("jelly_settings",0).getString("reasoning_level","normal");
        boolean forceSearch=getSharedPreferences("jelly_settings",0).getBoolean("search_mode",false);
        addTerminalLine("system",forceSearch?"Ищу информацию и проверяю найденный материал…":("Обрабатываю запрос · режим "+("deep".equals(level)?"глубокий":("fast".equals(level)?"быстрый":"обычный"))+"…"));
        new Thread(()->{
            String answer=null;
            try{
                JellySeaModel model=new JellySeaModel(this);
                answer=forceSearch?model.searchOnline(q):model.reply(q,"dialog_beta");
                if(answer==null&&!forceSearch)answer=model.searchOnline(q);
                if(answer==null)answer=new BetaDialogueEngine(this).reply(q,new JSONArray());
            }catch(Exception ignored){answer="Не удалось обработать сообщение. Попробуй переформулировать вопрос.";}
            final String result=answer;
            runOnUiThread(()->addTerminalLine("assistant",result));
        }).start();
    }

    private boolean looksLikeCodeTask(String q){
        String s=q.toLowerCase(java.util.Locale.ROOT);
        return s.contains("напиши код")||s.contains("создай код")||s.contains("напиши программу")||s.contains("создай программу")||
               s.contains("сделай сайт")||s.contains("создай сайт")||s.contains("html")||s.contains("python")||
               s.contains("java")||s.contains("javascript")||s.contains("код для")||s.contains("программ");
    }

    private String generateStarterCode(String request){
        String q=request.toLowerCase(java.util.Locale.ROOT);
        if(q.contains("html")||q.contains("сайт")||q.contains("веб")){
            return "<!doctype html>\n<html lang=\"ru\">\n<head>\n  <meta charset=\"utf-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n  <title>Мой проект</title>\n  <style>body{font-family:system-ui;margin:0;padding:40px;background:#111;color:#eee}main{max-width:760px;margin:auto;padding:28px;border-radius:16px;background:#222}</style>\n</head>\n<body><main><h1>Мой проект</h1><p>Начни редактировать страницу.</p></main></body>\n</html>";
        }
        if(q.contains("java")||q.contains("android")){
            return "public class MainActivity extends android.app.Activity {\n    @Override\n    protected void onCreate(android.os.Bundle state) {\n        super.onCreate(state);\n        android.widget.TextView view = new android.widget.TextView(this);\n        view.setText(\"Моё приложение\");\n        view.setTextSize(24);\n        view.setGravity(android.view.Gravity.CENTER);\n        setContentView(view);\n    }\n}";
        }
        if(q.contains("калькулятор")||q.contains("calculator")){
            return "def calculate(a: float, operator: str, b: float) -> float:\n    if operator == \"+\": return a + b\n    if operator == \"-\": return a - b\n    if operator == \"*\": return a * b\n    if operator == \"/\":\n        if b == 0: raise ValueError(\"Деление на ноль\")\n        return a / b\n    raise ValueError(\"Неизвестная операция\")\n\nprint(calculate(12, \"*\", 3))";
        }
        return "# "+request.replace("\n"," ")+"\n\ndef main():\n    # TODO: реализуй основную логику\n    print(\"Проект запущен\")\n\nif __name__ == \"__main__\":\n    main()";
    }

    private void addTerminalLine(String role,String value){
        TextView line=label("",13,FG);line.setTypeface(Typeface.MONOSPACE);line.setTextIsSelectable(true);line.setLineSpacing(dp(2),1f);
        if("user".equals(role)){line.setText("> "+value);line.setTextColor(GREEN);}
        else if("assistant".equals(role)){line.setText("◆ "+value);line.setTextColor(FG);}
        else{line.setText(value);line.setTextColor(MUTED);}
        line.setPadding(dp(5),dp(7),dp(5),dp(7));transcript.addView(line,new LinearLayout.LayoutParams(-1,-2));scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void addCodeBlock(String code){
        LinearLayout block=column();block.setPadding(dp(10),dp(9),dp(10),dp(9));block.setBackground(shape(0xff15171b,10));
        TextView codeView=label(code,12,0xffd7dce5);codeView.setTypeface(Typeface.MONOSPACE);codeView.setTextIsSelectable(true);codeView.setPadding(0,0,0,dp(8));block.addView(codeView);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);
        Button copy=button("Копировать код");copy.setOnClickListener(v->{
            ClipboardManager cb=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(ClipData.newPlainText("JellyCode",code));
            Toast.makeText(this,"Код скопирован",Toast.LENGTH_SHORT).show();
        });
        actions.addView(copy,new LinearLayout.LayoutParams(-2,dp(42)));
        if(SafeModManager.isCapabilityEnabled(this,SafeModManager.CAP_EXPORT_CODE_FILE)){
            Button export=button("Сохранить файлом");LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-2,dp(42));ep.leftMargin=dp(8);actions.addView(export,ep);
            export.setOnClickListener(v->saveCodeAsFile(code));
        }
        block.addView(actions);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(4),dp(5),dp(4),dp(8));transcript.addView(block,lp);scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }

    private String codeExtension(){
        String q=latestPrompt==null?"":latestPrompt.toLowerCase(java.util.Locale.ROOT);
        if(q.contains("html")||q.contains("сайт")||q.contains("веб"))return ".html";
        if(q.contains("java")||q.contains("android"))return ".java";
        if(q.contains("javascript")||q.contains(" js"))return ".js";
        if(q.contains("c++")||q.contains("cpp"))return ".cpp";
        return ".py";
    }

    private void saveCodeAsFile(String code){
        String extension=codeExtension();
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE,"main"+extension);
        startActivityForResult(intent,730);
        pendingExportCode=code;
    }

    private String pendingExportCode;

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==730&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){
            try(OutputStream out=getContentResolver().openOutputStream(data.getData())){
                if(out==null)throw new Exception("Не удалось открыть файл");
                out.write((pendingExportCode==null?"":pendingExportCode).getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this,"Файл с кодом сохранён",Toast.LENGTH_LONG).show();
            }catch(Exception e){Toast.makeText(this,"Не удалось сохранить файл: "+e.getMessage(),Toast.LENGTH_LONG).show();}
            pendingExportCode=null;
        }
    }

    private void saveExampleSilently(String task,String code){
        try{
            JSONObject item=new JSONObject();item.put("prompt",task);item.put("completion",code);examples.put(item);
            while(examples.length()>500)examples.remove(0);
            getSharedPreferences("jellycode_training",0).edit().putString("examples",examples.toString()).apply();
        }catch(Exception ignored){}
    }
}
