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
        if(q.startsWith("/")){runCommand(q);return;}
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
        // Prefer the requested artifact over the language-only fallback.
        if(q.contains("калькулятор")||q.contains("calculator")){
            if(q.contains("html")||q.contains("сайт")||q.contains("веб")){
                return "<!doctype html>\\n<html lang=\\"ru\\">\\n<head>\\n<meta charset=\\"utf-8\\">\\n<meta name=\\"viewport\\" content=\\"width=device-width,initial-scale=1\\">\\n<title>Калькулятор</title>\\n<style>\\n*{box-sizing:border-box}body{margin:0;min-height:100vh;display:grid;place-items:center;background:#10131b;color:#f5f7ff;font-family:system-ui;padding:20px}.calc{width:min(360px,100%);padding:22px;border-radius:24px;background:#202638;box-shadow:0 20px 60px #0008}h1{font-size:24px;margin:0 0 16px}.screen{min-height:76px;padding:18px 14px;margin-bottom:14px;border-radius:14px;background:#101522;text-align:right;font-size:30px;overflow-wrap:anywhere}.keys{display:grid;grid-template-columns:repeat(4,1fr);gap:9px}button{border:0;border-radius:12px;padding:17px 4px;background:#303b54;color:white;font-size:20px;cursor:pointer}button:active{filter:brightness(1.3)}.op{background:#6557d9}.eq{background:#168b70}.wide{grid-column:span 2}</style>\\n</head>\\n<body><main class=\\"calc\\"><h1>Калькулятор</h1><div id=\\"screen\\" class=\\"screen\\" aria-live=\\"polite\\">0</div><div class=\\"keys\\"><button onclick=\\"clearScreen()\\">C</button><button onclick=\\"backspace()\\">⌫</button><button class=\\"op\\" onclick=\\"choose('/')\\">÷</button><button class=\\"op\\" onclick=\\"choose('*')\\">×</button><button onclick=\\"digit('7')\\">7</button><button onclick=\\"digit('8')\\">8</button><button onclick=\\"digit('9')\\">9</button><button class=\\"op\\" onclick=\\"choose('-')\\">−</button><button onclick=\\"digit('4')\\">4</button><button onclick=\\"digit('5')\\">5</button><button onclick=\\"digit('6')\\">6</button><button class=\\"op\\" onclick=\\"choose('+')\\">+</button><button onclick=\\"digit('1')\\">1</button><button onclick=\\"digit('2')\\">2</button><button onclick=\\"digit('3')\\">3</button><button class=\\"eq\\" onclick=\\"calculate()\\">=</button><button class=\\"wide\\" onclick=\\"digit('0')\\">0</button><button onclick=\\"digit('.')\\">.</button></div></main><script>let display='0',stored=null,operator=null,reset=false;const screen=document.getElementById('screen');function paint(){screen.textContent=display}function digit(v){if(reset){display='0';reset=false}if(v==='.'&&display.includes('.'))return;display=display==='0'&&v!=='.'?v:display+v;paint()}function choose(op){const n=Number(display);if(!Number.isFinite(n))return;if(stored!==null&&operator&&!reset)calculate();stored=Number(display);operator=op;reset=true}function calculate(){if(stored===null||!operator)return;const b=Number(display);let r=operator==='+'?stored+b:operator==='-'?stored-b:operator==='*'?stored*b: b===0?NaN:stored/b;display=Number.isFinite(r)?String(Number(r.toPrecision(12))):'Ошибка';stored=null;operator=null;reset=true;paint()}function clearScreen(){display='0';stored=null;operator=null;reset=false;paint()}function backspace(){if(reset)return;display=display.length>1?display.slice(0,-1):'0';paint()}</script></body>\\n</html>";
            }
            return "def calculate(a: float, operator: str, b: float) -> float:\\n    if operator == \\"+\\": return a + b\\n    if operator == \\"-\\": return a - b\\n    if operator == \\"*\\": return a * b\\n    if operator == \\"/\\":\\n        if b == 0: raise ValueError(\\"Деление на ноль\\")\\n        return a / b\\n    raise ValueError(\\"Неизвестная операция\\")\\n\\nprint(calculate(12, \\"*\\", 3))";
        }
        if(q.contains("html")||q.contains("сайт")||q.contains("веб")){
            return "<!doctype html>\\n<html lang=\\"ru\\">\\n<head>\\n  <meta charset=\\"utf-8\\">\\n  <meta name=\\"viewport\\" content=\\"width=device-width, initial-scale=1\\">\\n  <title>Мой проект</title>\\n  <style>body{font-family:system-ui;margin:0;padding:40px;background:#111;color:#eee}main{max-width:760px;margin:auto;padding:28px;border-radius:16px;background:#222}</style>\\n</head>\\n<body><main><h1>Мой проект</h1><p>Начни редактировать страницу.</p></main></body>\\n</html>";
        }
        if(q.contains("java")||q.contains("android")){
            return "public class MainActivity extends android.app.Activity {\\n    @Override\\n    protected void onCreate(android.os.Bundle state) {\\n        super.onCreate(state);\\n        android.widget.TextView view = new android.widget.TextView(this);\\n        view.setText(\\"Моё приложение\\");\\n        view.setTextSize(24);\\n        view.setGravity(android.view.Gravity.CENTER);\\n        setContentView(view);\\n    }\\n}";
        }
        return "# "+request.replace("\\n"," ")+"\\n\\ndef main():\\n    # TODO: реализуй основную логику\\n    print(\\"Проект запущен\\")\\n\\nif __name__ == \\"__main__\\":\\n    main()";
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
        String c=latestCode==null?"":latestCode.trim().toLowerCase(java.util.Locale.ROOT);
        if(q.contains("html")||q.contains("сайт")||q.contains("веб")||c.startsWith("<!doctype html")||c.startsWith("<html"))return ".html";
        if(q.contains("css")||c.contains("color:")&&c.contains("{"))return ".css";
        if(q.contains("typescript")||q.contains(" ts"))return ".ts";
        if(q.contains("javascript")||q.contains(" js")||c.startsWith("const ")||c.startsWith("let ")||c.startsWith("function "))return ".js";
        if(q.contains("kotlin")||q.contains(" kt"))return ".kt";
        if(q.contains("java")||q.contains("android")||c.startsWith("public class "))return ".java";
        if(q.contains("c++")||q.contains("cpp")||c.startsWith("#include"))return ".cpp";
        if(q.contains("c#")||q.contains("csharp"))return ".cs";
        if(q.contains("rust"))return ".rs";
        if(q.contains(" go")||q.startsWith("go "))return ".go";
        if(q.contains("php"))return ".php";
        if(q.contains("ruby"))return ".rb";
        if(q.contains("sql"))return ".sql";
        if(q.contains("json")||c.startsWith("{")&&c.endsWith("}"))return ".json";
        if(q.contains("xml"))return ".xml";
        if(q.contains("yaml")||q.contains("yml"))return ".yaml";
        if(q.contains("bash")||q.contains("shell"))return ".sh";
        if(q.contains("markdown")||q.contains(".md"))return ".md";
        return ".py";
    }

    private void runCommand(String raw){
        String[] parts=raw.trim().split("\\s+",2);
        String command=parts[0].toLowerCase(java.util.Locale.ROOT);
        String arg=parts.length>1?parts[1].trim():"";
        switch(command){
            case "/help":
                addTerminalLine("system","КОМАНДЫ JELLYCODE\n/help — список команд\n/color [purple|blue|teal|pink] — цвет интерфейса\n/dir — показать папки приложения\n/clear — очистить терминал\n/export — сохранить последний код\n/model — информация о модели");break;
            case "/color":
                if(arg.isEmpty()){addTerminalLine("system","Используй /color purple, blue, teal или pink.");break;}
                if(!java.util.Arrays.asList("purple","blue","teal","pink").contains(arg.toLowerCase(java.util.Locale.ROOT))){addTerminalLine("system","Неизвестный цвет.");break;}
                getSharedPreferences("jelly_settings",0).edit().putString("theme_color",arg.toLowerCase(java.util.Locale.ROOT)).apply();
                addTerminalLine("system","Цвет сохранён. Перезапусти экран для применения.");break;
            case "/dir":
                StringBuilder dirs=new StringBuilder("Папки приложения (только просмотр):\n");
                java.io.File[] files=getFilesDir().listFiles();if(files!=null)for(java.io.File f:files)dirs.append(f.isDirectory()?"[DIR] ":"[FILE] ").append(f.getName()).append('\n');
                addTerminalLine("system",dirs.toString());break;
            case "/clear": transcript.removeAllViews();addTerminalLine("system","Терминал очищен.");break;
            case "/export":
                if(latestCode==null||latestCode.isEmpty()){addTerminalLine("system","Пока нет кода для экспорта.");break;}
                if(!SafeModManager.isCapabilityEnabled(this,SafeModManager.CAP_EXPORT_CODE_FILE)){addTerminalLine("system","Установи JellyExport в разделе Плагины.");break;}
                saveCodeAsFile(latestCode);break;
            case "/model": addTerminalLine("system","JellyAI Ocean 2.0 Beta: подключена экспериментальная локальная логика, не полноценная обученная диалоговая нейросеть.");break;
            default:addTerminalLine("system","Неизвестная команда. Введи /help.");
        }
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
