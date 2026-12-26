package com.jellyai.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.content.Intent;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.content.SharedPreferences;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import android.speech.SpeechRecognizer;
import android.speech.RecognizerIntent;
import android.speech.RecognitionListener;
import android.speech.tts.TextToSpeech;
import android.content.pm.PackageManager;
import android.Manifest;
import android.os.Build;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.work.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import org.json.*;
import java.util.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class MainActivity extends Activity {
    private static final String STORE="jelly_chats";
    private static final int PICK_IMAGE=401, EXPORT_MEMORY=402, IMPORT_MEMORY=403, REQUEST_AUDIO=404, PICK_MODEL=405, PICK_MOD=406, EXPORT_AITEACH=407;
    private JSONArray chats;
    private String currentId;
    private boolean light=false;
    private int bg,surface,textColor,muted,accent,userBubble;
    private FrameLayout contentFrame;
    private LinearLayout messageList;
    private ScrollView scroll;
    private EditText composer;
    private LinearLayout composerBox;
    private TextView attachmentName;
    private Uri pendingImage;
    private Uri pendingTextFile;
    private String pendingTextName="";
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private boolean ttsReady=false;
    private boolean imageAnalyzing=false;
    private boolean searching=false;
    private String generationStatus="Анализирую запрос…";
    private String generationDetails="";
    private static final String GENERATION_LOG_KEY="sea_generation_activity_log";
    private boolean showGenerationDetails=false;
    private boolean scrollToBottomAfterRender=false;
    private String pendingDetailsForNextAssistant=null;
    private final Set<Integer> expandedReasoning=new HashSet<>();
    private boolean imageGenerating=false;
    private boolean videoGenerating=false;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        AiTeachManager.initialize(this);
        ensureBuiltInReasoningPlugins();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        android.content.SharedPreferences settings=getSharedPreferences("jelly_settings",0);
        if(!settings.getBoolean("dialog_beta_migrated",false)){
            settings.edit().putString("chat_model","sea_transformer").putBoolean("dialog_beta_migrated",true).apply();
        }
        loadChats();
        generationDetails=getSharedPreferences("jelly_settings",0).getString(GENERATION_LOG_KEY,"");
        tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS){tts.setLanguage(new Locale("ru","RU"));ttsReady=true;selectPreferredRussianVoice();}});
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        scheduleSync();
        render();
    }


    private void ensureBuiltInReasoningPlugins(){
        File dir=new File(getFilesDir(),"mods");
        if(!dir.exists()&&!dir.mkdirs())return;
        ensureReasoningPlugin(dir,"jellyultrathing.jmod","jellyultrathing","JellyUltraThing",SafeModManager.CAP_ULTRA_PLANNER,
            "Расширенный режим генерации Sea 1.0 с увеличенным лимитом вывода.");
        ensureReasoningPlugin(dir,"infthinking.jmod","infthinking","InfThinking",SafeModManager.CAP_INF_THINKING,
            "Проверка ответа Sea 1.0 на пустой результат и утечки служебных маркеров.");
    }

    private void ensureReasoningPlugin(File dir,String fileName,String id,String name,String capability,String description){
        File file=new File(dir,fileName);
        if(SafeModManager.isCapabilityEnabled(this,capability))return;
        try{
            JSONObject manifest=new JSONObject();
            manifest.put("format",SafeModManager.FORMAT);
            manifest.put("id",id);
            manifest.put("name",name);
            manifest.put("version","1.0.0");
            manifest.put("description",description);
            JSONArray capabilities=new JSONArray();capabilities.put(capability);
            manifest.put("capabilities",capabilities);
            try(FileOutputStream out=new FileOutputStream(file)){out.write(manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            SafeModManager.validate(file);
        }catch(Exception error){if(file.exists())file.delete();}
    }

    private void loadChats(){
        String raw=getSharedPreferences(STORE,0).getString("data","");
        try{chats=raw.isEmpty()?new JSONArray():new JSONArray(raw);}catch(Exception e){chats=new JSONArray();}
        currentId=getSharedPreferences(STORE,0).getString("current","");
        if(chats.length()==0)createChat(false);
        if(findChat(currentId)==null)currentId=findChatId(0);
    }
    private JSONObject findChat(String id){
        for(int i=0;i<chats.length();i++){JSONObject c=chats.optJSONObject(i);if(c!=null&&id.equals(c.optString("id")))return c;}
        return null;
    }
    private String findChatId(int i){JSONObject c=chats.optJSONObject(i);return c==null?"":c.optString("id");}
    private JSONArray currentMessages(){
        JSONObject c=findChat(currentId);if(c==null)return new JSONArray();
        JSONArray a=c.optJSONArray("messages");return a==null?new JSONArray():a;
    }
    private void saveChats(){getSharedPreferences(STORE,0).edit().putString("data",chats.toString()).putString("current",currentId).apply();}
    private void createChat(boolean redraw){
        try{JSONObject c=new JSONObject();c.put("id",UUID.randomUUID().toString());c.put("title","Новый чат");c.put("messages",new JSONArray());chats.put(c);currentId=c.getString("id");saveChats();}catch(Exception ignored){}
        pendingImage=null;if(redraw)render();
    }
    private void addMessage(String role,String body,String image){
        try{
            if("assistant".equals(role) && image==null && getSharedPreferences("jelly_settings",0).getBoolean("aiteach_learn_from_chat",false)){
                JSONArray history=currentMessages();String lastUser="";
                for(int i=history.length()-1;i>=0;i--){JSONObject item=history.optJSONObject(i);if(item!=null&&"user".equals(item.optString("role"))){lastUser=item.optString("text","");break;}}
                if(!lastUser.trim().isEmpty()&&!body.trim().isEmpty())AiTeachConversationBridge.record(this,lastUser,body);
            }
            JSONObject c=findChat(currentId);if(c==null)return;
            JSONArray a=c.optJSONArray("messages");if(a==null){a=new JSONArray();c.put("messages",a);}
            JSONObject m=new JSONObject();m.put("role",role);m.put("text",body);if(image!=null)m.put("image",image);a.put(m);
            if("assistant".equals(role)&&pendingDetailsForNextAssistant!=null){
                m.put("details",pendingDetailsForNextAssistant);
                pendingDetailsForNextAssistant=null;
            }
            if("user".equals(role)&&"Новый чат".equals(c.optString("title"))){
                String title=body.isEmpty()?"Изображение":body;
                c.put("title",title.length()>32?title.substring(0,32)+"…":title);
            }
            saveChats();scrollToBottomAfterRender=true;render();
        }catch(Exception ignored){}
    }

    private void addVideoMessage(String body,String videoPath){
        try{
            JSONObject c=findChat(currentId);if(c==null)return;
            JSONArray a=c.optJSONArray("messages");if(a==null){a=new JSONArray();c.put("messages",a);}
            JSONObject m=new JSONObject();m.put("role","assistant");m.put("text",body);m.put("video",Uri.fromFile(new File(videoPath)).toString());a.put(m);
            saveChats();render();
        }catch(Exception ignored){}
    }

    private void scheduleSync(){
        Constraints c=new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        OneTimeWorkRequest once=new OneTimeWorkRequest.Builder(KnowledgeSyncWorker.class).setConstraints(c).build();
        WorkManager.getInstance(this).enqueueUniqueWork("jelly_first_knowledge_sync",ExistingWorkPolicy.KEEP,once);
        PeriodicWorkRequest periodic=new PeriodicWorkRequest.Builder(KnowledgeSyncWorker.class,12,TimeUnit.HOURS).setConstraints(c).build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("jelly_wiki_sync",ExistingPeriodicWorkPolicy.KEEP,periodic);
    }


    private View iconButton(String name,int color,int size,Runnable action){IconView v=new IconView(name,color);v.setBackground(shape(surface,24));v.setOnClickListener(x->action.run());v.setContentDescription(name);return v;}
    private class IconView extends View{
        final String name;final android.graphics.Paint p=new android.graphics.Paint(3);
        IconView(String n,int color){super(MainActivity.this);name=n;p.setColor(color);p.setStrokeWidth(1.25f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);p.setStyle(android.graphics.Paint.Style.STROKE);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(dp(1),dp(1));
            switch(name){
            case "menu":c.drawLine(-8,-5,8,-5,p);c.drawLine(-8,0,5,0,p);c.drawLine(-8,5,8,5,p);break;
            case "plus":c.drawLine(-6,0,6,0,p);c.drawLine(0,-6,0,6,p);break;
            case "moon":c.drawArc(-8,-8,8,8,-60,240,false,p);break;
            case "sun":c.drawCircle(0,0,5,p);for(int i=0;i<8;i++){double a=i*Math.PI/4;c.drawLine((float)Math.cos(a)*8,(float)Math.sin(a)*8,(float)Math.cos(a)*11,(float)Math.sin(a)*11,p);}break;
            case "image":c.drawRoundRect(-9,-7,9,7,2,2,p);c.drawCircle(-3,-2,1.5f,p);c.drawLine(-7,5,-1,-1,p);c.drawLine(-1,-1,3,3,p);c.drawLine(3,3,7,-2,p);break;
            case "mic":c.drawRoundRect(-4,-9,4,4,4,4,p);c.drawArc(-8,-5,8,9,0,180,false,p);c.drawLine(0,9,0,12,p);c.drawLine(-4,12,4,12,p);break;
            case "send":c.drawLine(-8,0,8,0,p);c.drawLine(2,-5,8,0,p);c.drawLine(2,5,8,0,p);break;
            case "settings":c.drawCircle(0,0,4,p);for(int i=0;i<8;i++){double a=i*Math.PI/4;c.drawLine((float)Math.cos(a)*6,(float)Math.sin(a)*6,(float)Math.cos(a)*9,(float)Math.sin(a)*9,p);}break;
            case "export":c.drawLine(0,7,0,-7,p);c.drawLine(-4,-3,0,-7,p);c.drawLine(4,-3,0,-7,p);c.drawLine(-8,5,-8,9,p);c.drawLine(-8,9,8,9,p);c.drawLine(8,9,8,5,p);break;
            case "import":c.drawLine(0,-7,0,7,p);c.drawLine(-4,3,0,7,p);c.drawLine(4,3,0,7,p);c.drawLine(-8,-5,-8,-9,p);c.drawLine(-8,-9,8,-9,p);c.drawLine(8,-9,8,-5,p);break;
            case "pipin":p.setStyle(android.graphics.Paint.Style.FILL);c.drawRect(-7,-8,7,8,p);p.setColor(bg);c.drawRect(-4,-3,4,7,p);p.setColor(accent);c.drawRect(-4,-6,-2,-4,p);c.drawRect(2,-6,4,-4,p);c.drawRect(-2,1,2,3,p);p.setStyle(android.graphics.Paint.Style.STROKE);break;
            case "code":c.drawLine(-8,-5,-2,0,p);c.drawLine(-2,0,-8,5,p);c.drawLine(8,-5,2,0,p);c.drawLine(2,0,8,5,p);c.drawLine(2,-8,-2,8,p);break;
            }c.restore();}
    }

    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private TextView text(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void palette(){
        SharedPreferences prefs=getSharedPreferences("jelly_settings",0);
        String mode=prefs.getString("background_mode","dark");
        boolean useLight="light".equals(mode)||("auto".equals(mode)&&light);
        bg=useLight?0xfffaf9f6:0xff171719;
        surface=useLight?0xfff0eee8:0xff29292e;
        textColor=useLight?0xff262626:0xffececf0;
        muted=useLight?0xff77746f:0xffa7a7b0;
        userBubble=useLight?0xffe8e4dc:0xff34343b;
        String theme=prefs.getString("theme_color","purple");
        accent="blue".equals(theme)?0xff64a9ff:("teal".equals(theme)?0xff55c7b0:("pink".equals(theme)?0xffed91c2:(useLight?0xff9a70e8:0xffb69aff)));
        light=useLight;
        // A validated JMOD theme overrides only allow-listed palette tokens.
        JSONObject modTheme=JmodRuntime.activeTheme(this);
        if(modTheme!=null){
            bg=JmodRuntime.color(modTheme,"background",bg);
            surface=JmodRuntime.color(modTheme,"surface",surface);
            textColor=JmodRuntime.color(modTheme,"text",textColor);
            muted=JmodRuntime.color(modTheme,"muted",muted);
            accent=JmodRuntime.color(modTheme,"accent",accent);
            userBubble=JmodRuntime.color(modTheme,"userBubble",userBubble);
        }
    }

    private void render(){
        palette();
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(bg);
        JSONObject uiLayout=JmodRuntime.activeUiLayout(this);
        int pagePadding=JmodRuntime.integer(uiLayout,"pagePaddingDp",16,8,32);
        LinearLayout page=column();page.setPadding(dp(pagePadding),dp(24),dp(pagePadding),dp(18));
        ViewCompat.setOnApplyWindowInsetsListener(root,(v,insets)->{androidx.core.graphics.Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars());androidx.core.graphics.Insets ime=insets.getInsets(WindowInsetsCompat.Type.ime());page.setPadding(dp(pagePadding),bars.top+dp(10),dp(pagePadding),Math.max(bars.bottom,ime.bottom)+dp(12));return insets;});
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        View menu=iconButton("menu",textColor,46,()->showChats());
        header.addView(menu,new LinearLayout.LayoutParams(dp(46),dp(46)));
        View headerSpacer=new View(this);header.addView(headerSpacer,new LinearLayout.LayoutParams(0,dp(48),1));
        View fresh=iconButton("plus",textColor,44,()->createChat(true));header.addView(fresh,new LinearLayout.LayoutParams(dp(44),dp(44)));
        View theme=iconButton(light?"moon":"sun",textColor,42,()->{String mode=getSharedPreferences("jelly_settings",0).getString("background_mode","dark");getSharedPreferences("jelly_settings",0).edit().putString("background_mode","light".equals(mode)?"dark":"light").apply();render();});header.addView(theme,new LinearLayout.LayoutParams(dp(42),dp(44)));
        page.addView(header,new LinearLayout.LayoutParams(-1,dp(50)));

        contentFrame=new FrameLayout(this);
        page.addView(contentFrame,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(page,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);

        if(currentMessages().length()==0)showWelcome();
        else showConversation();
    }

    private void showWelcome(){
        LinearLayout welcome=column();welcome.setGravity(Gravity.CENTER);
        JSONObject uiMod=JmodRuntime.activeUiLayout(this);
        String welcomeTitle=JmodRuntime.text(uiMod,"welcomeTitle","С чего начнём?");
        String welcomeSubtitle=JmodRuntime.text(uiMod,"welcomeSubtitle","Спроси что-нибудь или прикрепи изображение");
        TextView title=text(welcomeTitle,JmodRuntime.integer(uiMod,"welcomeTitleSizeSp",27,18,36),textColor);title.setTypeface(null,Typeface.BOLD);title.setGravity(Gravity.CENTER);
        TextView subtitle=text(welcomeSubtitle,14,muted);subtitle.setGravity(Gravity.CENTER);
        welcome.addView(title);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(10);welcome.addView(subtitle,sp);
        LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,-1);wp.gravity=Gravity.CENTER;
        contentFrame.addView(welcome,wp);
        composerBox=buildComposer();
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL|Gravity.CENTER_VERTICAL);
        cp.leftMargin=dp(4);cp.rightMargin=dp(4);cp.topMargin=dp(118);
        contentFrame.addView(composerBox,cp);
    }

    private void showConversation(){
        LinearLayout area=column();
        scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setClipToPadding(false);scroll.setPadding(dp(2),dp(8),dp(2),dp(12));
        messageList=column();scroll.addView(messageList);
        area.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        composerBox=buildComposer();
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(dp(2),dp(8),dp(2),dp(2));area.addView(composerBox,cp);
        contentFrame.addView(area,new FrameLayout.LayoutParams(-1,-1));
        renderMessages();
    }

    private LinearLayout buildComposer(){
        JSONObject uiMod=JmodRuntime.activeUiLayout(this);
        LinearLayout outer=column();outer.setPadding(dp(12),dp(10),dp(10),dp(8));GradientDrawable composerBg=shape(surface,JmodRuntime.integer(uiMod,"composerRadiusDp",27,12,36));composerBg.setStroke(dp(1),light?0xffded9d0:0xff414449);outer.setBackground(composerBg);
        if(pendingImage!=null||pendingTextFile!=null){
            LinearLayout preview=new LinearLayout(this);preview.setGravity(Gravity.CENTER_VERTICAL);
            TextView p=text(pendingImage!=null?"▧  Изображение прикреплено":"📎  "+pendingTextName,13,accent);preview.addView(p,new LinearLayout.LayoutParams(0,-2,1));
            TextView remove=text("✕",18,muted);remove.setOnClickListener(v->{pendingImage=null;pendingTextFile=null;pendingTextName="";render();});preview.addView(remove);
            outer.addView(preview);
        }
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        View plus=iconButton("paperclip",muted,40,()->pickImage());row.addView(plus,new LinearLayout.LayoutParams(dp(40),dp(42)));
        composer=new EditText(this);composer.setTextColor(textColor);composer.setHintTextColor(muted);composer.setHint("Написать JellyAI…");
        composer.setHint(JmodRuntime.text(JmodRuntime.activeUiLayout(this),"composerHint","Написать JellyAI…"));
        composer.setTextSize(JmodRuntime.integer(uiMod,"composerTextSizeSp",16,13,22));composer.setSingleLine(false);composer.setMinLines(1);composer.setMaxLines(5);
        composer.setPadding(dp(8),dp(8),dp(8),dp(8));composer.setBackgroundColor(Color.TRANSPARENT);composer.setImeOptions(EditorInfo.IME_ACTION_SEND);
        composer.setOnEditorActionListener((v,a,e)->{if(a==EditorInfo.IME_ACTION_SEND){sendMessage();return true;}return false;});
        row.addView(composer,new LinearLayout.LayoutParams(0,-2,1));
        View mic=iconButton("mic",textColor,38,()->startVoiceInput());row.addView(mic,new LinearLayout.LayoutParams(dp(38),dp(42)));
        View send=iconButton("send",Color.WHITE,42,()->sendMessage());send.setBackground(shape(accent,24));row.addView(send,new LinearLayout.LayoutParams(dp(42),dp(42)));
        outer.addView(row);
        LinearLayout quickModes=new LinearLayout(this);quickModes.setGravity(Gravity.CENTER_VERTICAL);quickModes.setPadding(dp(3),dp(5),dp(3),0);
        CheckBox searchQuick=new CheckBox(this);searchQuick.setText("Поиск");searchQuick.setTextSize(12);searchQuick.setTextColor(muted);
        searchQuick.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));
        searchQuick.setChecked(getSharedPreferences("jelly_settings",0).getBoolean("search_mode",false));
        searchQuick.setOnCheckedChangeListener((b,v)->getSharedPreferences("jelly_settings",0).edit().putBoolean("search_mode",v).apply());
        quickModes.addView(searchQuick,new LinearLayout.LayoutParams(-2,dp(34)));
        String[] effortLabels={"Слабый","Нормальный","Медиум","Сильный","УЛЬТРА","INF"};
        String[] effortValues={"weak","normal","medium","strong","ultra","inf"};
        boolean ultraReady=SafeModManager.isCapabilityEnabled(this,SafeModManager.CAP_ULTRA_PLANNER);
        boolean infReady=SafeModManager.isCapabilityEnabled(this,SafeModManager.CAP_INF_THINKING);
        LinearLayout effortPanel=column();effortPanel.setPadding(dp(3),dp(3),dp(3),0);
        LinearLayout effortHead=new LinearLayout(this);effortHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView effortLabel=text("Усилия",12,muted);effortHead.addView(effortLabel,new LinearLayout.LayoutParams(0,-2,1));
        String savedEffort=getSharedPreferences("jelly_settings",0).getString("reasoning_level","medium");
        int effortIndex=2;for(int i=0;i<effortValues.length;i++)if(effortValues[i].equals(savedEffort))effortIndex=i;
        if(effortIndex>=4&&((effortIndex==4&&!ultraReady)||(effortIndex==5&&!infReady)))effortIndex=3;
        TextView effortValue=text(effortLabels[effortIndex],12,accent);effortValue.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        effortHead.addView(effortValue);effortPanel.addView(effortHead);
        SeekBar effort=new SeekBar(this);effort.setMax(5);effort.setProgress(effortIndex);
        if(Build.VERSION.SDK_INT>=21)effort.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        effort.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
                effortValue.setText(effortLabels[progress]);
                if(fromUser&&(progress==4&&!SafeModManager.isCapabilityEnabled(MainActivity.this,SafeModManager.CAP_ULTRA_PLANNER))){
                    bar.setProgress(3);effortValue.setText("Сильный");Toast.makeText(MainActivity.this,"Сначала установи JellyUltraThing в разделе «Плагины».",Toast.LENGTH_LONG).show();showMods();return;
                }
                if(fromUser&&(progress==5&&!SafeModManager.isCapabilityEnabled(MainActivity.this,SafeModManager.CAP_INF_THINKING))){
                    bar.setProgress(3);effortValue.setText("Сильный");Toast.makeText(MainActivity.this,"Сначала установи InfThinking в разделе «Плагины».",Toast.LENGTH_LONG).show();showMods();return;
                }
                if(!fromUser||progress<4||((progress==4)&&SafeModManager.isCapabilityEnabled(MainActivity.this,SafeModManager.CAP_ULTRA_PLANNER))||((progress==5)&&SafeModManager.isCapabilityEnabled(MainActivity.this,SafeModManager.CAP_INF_THINKING)))
                    getSharedPreferences("jelly_settings",0).edit().putString("reasoning_level",effortValues[progress]).apply();
            }
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        effortPanel.addView(effort,new LinearLayout.LayoutParams(-1,dp(34)));
        LinearLayout effortTicks=new LinearLayout(this);effortTicks.setGravity(Gravity.CENTER);
        for(int i=0;i<effortLabels.length;i++){TextView tick=text(i==4?"ULTRA":i==5?"INF":effortLabels[i],9,(i>=4&&((i==4&&!ultraReady)||(i==5&&!infReady)))?muted:muted);tick.setGravity(Gravity.CENTER);effortTicks.addView(tick,new LinearLayout.LayoutParams(0,-2,1));}
        effortPanel.addView(effortTicks);outer.addView(effortPanel);
        outer.addView(quickModes);
        LinearLayout modelBar=new LinearLayout(this);
        modelBar.setGravity(Gravity.CENTER_VERTICAL);
        modelBar.setPadding(dp(3),dp(7),dp(2),dp(1));
        String selectedModel=getSharedPreferences("jelly_settings",0).getString("chat_model","sea_transformer");
        String selectedLabel=JmodRuntime.modelDisplayName(this,selectedModel);
        TextView activeModel=text("✦  "+selectedLabel+"  ▾",12,accent);
        activeModel.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        activeModel.setGravity(Gravity.CENTER);
        activeModel.setPadding(dp(13),dp(8),dp(13),dp(8));
        activeModel.setBackground(shape(light?0xffe9ded6:0xff493b35,22));
        activeModel.setOnClickListener(v->showModelPicker());
        modelBar.addView(activeModel,new LinearLayout.LayoutParams(-2,dp(36)));
        String selectedMode=getSharedPreferences("jelly_settings",0).getString("generation_mode","");
        TextView activeMode=text("◈  "+JmodRuntime.modeDisplayName(this,selectedMode)+"  ▾",11,accent);
        activeMode.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        activeMode.setGravity(Gravity.CENTER);activeMode.setPadding(dp(10),dp(8),dp(10),dp(8));
        activeMode.setBackground(shape(light?0xffe9ded6:0xff493b35,22));
        activeMode.setOnClickListener(v->showModePicker());
        LinearLayout.LayoutParams modeLp=new LinearLayout.LayoutParams(-2,dp(36));modeLp.leftMargin=dp(6);
        modelBar.addView(activeMode,modeLp);
        View barSpacer=new View(this);
        modelBar.addView(barSpacer,new LinearLayout.LayoutParams(0,dp(1),1));
        TextView jcode=text("‹/›  JellyCode",12,textColor);
        jcode.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        jcode.setGravity(Gravity.CENTER);
        jcode.setPadding(dp(14),dp(8),dp(14),dp(8));
        jcode.setBackground(shape(light?0xffe7e5df:0xff3a3d42,22));
        jcode.setOnClickListener(v->startActivity(new Intent(this,JCodeActivity.class)));
        modelBar.addView(jcode,new LinearLayout.LayoutParams(-2,dp(36)));
        outer.addView(modelBar);
        return outer;
    }

    private void renderMessages(){
        if(messageList==null)return;
        final int previousScrollY=scroll==null?0:scroll.getScrollY();
        final boolean shouldGoBottom=scrollToBottomAfterRender;
        scrollToBottomAfterRender=false;
        JSONObject uiLayout=JmodRuntime.activeUiLayout(this);
        int bubbleRadius=JmodRuntime.integer(uiLayout,"messageBubbleRadiusDp",20,8,32);
        int messageTextSize=JmodRuntime.integer(uiLayout,"messageTextSizeSp",16,13,22);
        int messageSpacing=JmodRuntime.integer(uiLayout,"messageSpacingDp",5,0,16);
        int messagePadding=JmodRuntime.integer(uiLayout,"messagePaddingDp",14,8,24);
        messageList.removeAllViews();JSONArray a=currentMessages();
        for(int i=0;i<a.length();i++){
            JSONObject m=a.optJSONObject(i);if(m==null)continue;
            boolean user="user".equals(m.optString("role"));
            String savedDetails=m.optString("details","");
            if(!user&&!savedDetails.isEmpty()){
                final int messageIndex=i;
                boolean expanded=expandedReasoning.contains(messageIndex);
                LinearLayout detailsBox=column();
                TextView toggle=text("Ход обработки  "+(expanded?"⌃":"⌄"),11,accent);
                toggle.setPadding(dp(14),dp(2),dp(14),dp(5));
                toggle.setOnClickListener(v->{
                    if(expandedReasoning.contains(messageIndex))expandedReasoning.remove(messageIndex);
                    else expandedReasoning.add(messageIndex);
                    renderMessages();
                });
                detailsBox.addView(toggle);
                if(expanded){
                    TextView detail=text(savedDetails,12,muted);
                    detail.setPadding(dp(14),0,dp(14),dp(8));
                    detail.setLineSpacing(dp(2),1f);
                    detailsBox.addView(detail);
                }
                LinearLayout.LayoutParams detailsParams=new LinearLayout.LayoutParams(-1,-2);
                detailsParams.setMargins(dp(4),0,dp(45),0);
                messageList.addView(detailsBox,detailsParams);
            }

            LinearLayout line=new LinearLayout(this);line.setGravity(user?Gravity.RIGHT:Gravity.LEFT);
            LinearLayout bubble=column();bubble.setPadding(dp(messagePadding),dp(11),dp(messagePadding),dp(11));bubble.setBackground(shape(user?userBubble:surface,bubbleRadius));
            String image=m.optString("image","");
            if(!image.isEmpty()){
                try{ImageView iv=new ImageView(this);iv.setImageURI(Uri.parse(image));iv.setScaleType(ImageView.ScaleType.CENTER_CROP);bubble.addView(iv,new LinearLayout.LayoutParams(dp(240),dp(210)));}catch(Exception ignored){}
            }
            String video=m.optString("video","");
            if(!video.isEmpty()){
                try{VideoView vv=new VideoView(this);vv.setVideoURI(Uri.parse(video));vv.setMediaController(new android.widget.MediaController(this));bubble.addView(vv,new LinearLayout.LayoutParams(dp(250),dp(220)));vv.setOnPreparedListener(mp->{mp.setLooping(true);vv.start();});}catch(Exception ignored){}
            }
            String body=m.optString("text","");if(!body.isEmpty()){
                TextView bodyView=text(body,messageTextSize,textColor);bodyView.setLineSpacing(dp(2),1f);bubble.addView(bodyView);
                if(user&&getSharedPreferences("jelly_settings",0).getBoolean("aiteach_learn_from_chat",false)){
                    TextView grammar=text("Aa  Исправить текст и обучить AiTeach",11,accent);grammar.setPadding(0,dp(8),0,0);grammar.setOnClickListener(v->showGrammarCorrectionDialog(body));bubble.addView(grammar);
                }
            }
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.setMargins(user?dp(45):0,dp(messageSpacing),user?0:dp(45),dp(messageSpacing));
            line.addView(bubble,bp);messageList.addView(line,new LinearLayout.LayoutParams(-1,-2));
        }
        if(imageAnalyzing||searching||imageGenerating||videoGenerating){
            if(imageGenerating||videoGenerating){
                LinearLayout wait=column();wait.setGravity(Gravity.CENTER);wait.setPadding(dp(14),dp(18),dp(14),dp(18));
                wait.setBackground(shape(light?0xffdedbd5:0xff414449,18));
                TextView heading=text(videoGenerating?"JellyAI создаёт видео…":"JellyAI создаёт изображение…",15,textColor);heading.setTypeface(null,Typeface.BOLD);
                TextView hint=text("Нажми на окно, чтобы сыграть в Змейку",12,muted);
                wait.addView(heading);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-2,-2);hp.topMargin=dp(7);wait.addView(hint,hp);
                wait.setOnClickListener(v->showSnakeGame());
                LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,dp(132));wp.setMargins(dp(4),dp(8),dp(4),dp(8));messageList.addView(wait,wp);
            }else{
                String statusText=imageAnalyzing?"Анализирую изображение…":(searching?(generationStatus.isEmpty()?"Sea 1.0 работает…":generationStatus):"Журнал действий Sea 1.0");
                LinearLayout statusBox=column();statusBox.setPadding(dp(14),dp(9),dp(14),dp(9));
                TextView status=text(statusText+"   "+(showGenerationDetails?"⌃":"⌄"),13,muted);status.setAlpha(0.92f);
                statusBox.addView(status);
                statusBox.setOnClickListener(v->{showGenerationDetails=!showGenerationDetails;renderMessages();});
                if(showGenerationDetails&&!generationDetails.isEmpty()){
                    TextView detail=text(generationDetails,12,muted);detail.setPadding(0,dp(8),0,dp(2));detail.setLineSpacing(dp(2),1f);statusBox.addView(detail);
                }
                messageList.addView(statusBox,new LinearLayout.LayoutParams(-1,-2));
            }
        }
        if(scroll!=null)scroll.post(()->{
            if(shouldGoBottom)scroll.fullScroll(View.FOCUS_DOWN);
            else scroll.scrollTo(0,previousScrollY);
        });
    }

    private void pickImage(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","text/plain"});
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent,PICK_IMAGE);
    }

    private String getDisplayName(Uri uri){
        try(Cursor cursor=getContentResolver().query(uri,null,null,null,null)){
            if(cursor!=null&&cursor.moveToFirst()){
                int index=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if(index>=0)return cursor.getString(index);
            }
        }catch(Exception ignored){}
        return "attachment.txt";
    }

    private String readTextAttachment(Uri uri) throws IOException{
        String mime=getContentResolver().getType(uri);
        String name=getDisplayName(uri);
        if(!"text/plain".equalsIgnoreCase(mime)&&!name.toLowerCase(Locale.ROOT).endsWith(".txt"))
            throw new IOException("Поддерживаются только текстовые файлы .txt");
        try(InputStream in=getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(in==null)throw new IOException("Не удалось открыть файл");
            byte[] buffer=new byte[4096];int n;int total=0;
            while((n=in.read(buffer))!=-1){
                total+=n;if(total>64*1024)throw new IOException("Текстовый файл больше 64 КБ");
                out.write(buffer,0,n);
            }
            return out.toString("UTF-8");
        }
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==EXPORT_MEMORY&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){writeBackup(data.getData());return;}
        if(requestCode==EXPORT_AITEACH&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){writeAiTeachDataset(data.getData());return;}
        if(requestCode==IMPORT_MEMORY&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){readBackup(data.getData());return;}
        if(requestCode==PICK_MODEL&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){
            importPainterModel(data.getData());return;
        }
        if(requestCode==PICK_MOD&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){
            installMod(data.getData());return;
        }
        if(requestCode==PICK_IMAGE&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri selected=data.getData();
            try{getContentResolver().takePersistableUriPermission(selected,data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            String mime=getContentResolver().getType(selected);
            if(mime!=null&&mime.startsWith("image/")){pendingImage=selected;pendingTextFile=null;pendingTextName="";}
            else{pendingTextFile=selected;pendingImage=null;pendingTextName=getDisplayName(selected);}
            render();
        }
    }

    private void sendMessage(){
        if(composer==null)return;
        String q=composer.getText().toString().trim();String image=pendingImage==null?null:pendingImage.toString();
        Uri textFile=pendingTextFile;String textName=pendingTextName;
        if(q.isEmpty()&&image==null&&textFile==null)return;
        pendingImage=null;pendingTextFile=null;pendingTextName="";
        if(textFile!=null){
            try{
                String fileText=readTextAttachment(textFile);
                String fileLabel="\n\n[Прикреплённый файл: "+textName+"]\n[Содержимое файла]\n"+fileText;
                q=q+fileLabel;
            }catch(Exception fileError){
                addMessage("user",q+"\n\n[Не удалось прочитать файл: "+textName+"]",null);
                addMessage("assistant","Не удалось прочитать вложение: "+fileError.getMessage(),null);
                return;
            }
        }
        addMessage("user",q,image);
        final String requestText=q;
        String answer;
        if(image!=null){imageAnalyzing=true;renderMessages();analyzeImage(Uri.parse(image));return;}
        if(isVideoPrompt(q)){
            String prompt=extractVideoPrompt(q);
            if(prompt.isEmpty()){addMessage("assistant","Опиши, что должно происходить в видео.",null);return;}
            if(!isAllowedImagePrompt(prompt)){addMessage("assistant","Не могу создать такой ролик. Попробуй безопасное описание.",null);return;}
            startVideoGeneration(prompt);return;
        }
        if(isImagePrompt(q)){
            String prompt=extractImagePrompt(q);
            if(!isAllowedImagePrompt(prompt)){addMessage("assistant","Я не могу создать такое изображение. Попробуй безопасное описание без сексуального или графического насилия и опасных сцен.",null);return;}
            startImageGeneration(prompt,false);return;
        }
        SharedPreferences prefs=getSharedPreferences("jelly_settings",0);
        String normalizedQuestion=q.toLowerCase(Locale.ROOT).replace('ё','е');
        if(isAlcoholMakingRequest(normalizedQuestion)){
            addMessage("assistant","Я не могу давать инструкции по изготовлению алкогольных напитков. Могу вместо этого рассказать об истории виноградарства, выращивании винограда или безалкогольных напитках.",null);
            return;
        }
        String arithmetic=SeaArithmetic.tryAnswer(q);
        if(arithmetic!=null){addMessage("assistant",arithmetic,null);return;}
        if(looksLikeKeyboardMash(q)){
            String response=wasPreviousKeyboardMash()
                ?"АОВОЫРЛВЬВИВГВУБ ✅🕸️🐍🤣💀👌 Кажется, мы уже официально общаемся на языке клавиатуры."
                :"Похоже, клавиатура живёт своей жизнью 😅 Ты хотел что-то написать?";
            addMessage("assistant",response,null);return;
        }
        if(prefs.getBoolean("search_mode",false)){
            searching=true;generationStatus="Ищу информацию в интернете…";generationDetails="Запрос отправлен в поисковый режим. После получения источников приложение покажет найденный материал.";showGenerationDetails=false;renderMessages();
            new Thread(()->{
                JellySeaModel searchModel=new JellySeaModel(this);
                String found=searchModel.searchOnline(requestText,prefs.getString("reasoning_level","medium"));
                String photo=found==null?null:downloadSearchThumbnail(searchModel.lastSearchThumbnail());
                runOnUiThread(()->{
                    searching=false;generationStatus="";generationDetails="";
                    String result=found==null?"Поиск не нашёл подходящего материала. Попробуй уточнить запрос.":found;
                    addMessage("assistant",result,photo);
                });
            }).start();
            return;
        }

        String conversationContext=buildConversationContext();
        searching=true;generationStatus="Подготавливаю ответ…";generationDetails="";getSharedPreferences("jelly_settings",0).edit().putString(GENERATION_LOG_KEY,"").apply();expandedReasoning.clear();
        appendGenerationLog("Получен запрос пользователя.");
        if(textFile!=null){
            appendGenerationLog("Пользователь прикрепил текстовый файл: "+textName+".");
            appendGenerationLog("Файл "+textName+" прочитан; его текст передан обработчику запроса.");
        }
        if(image!=null)appendGenerationLog("К сообщению прикреплено изображение; приложение передаст его модулю распознавания.");
        appendGenerationLog("Проверяю категорию запроса перед запуском локальной модели.");
        showGenerationDetails=false;renderMessages();
        new Thread(()->{
            String selectedModelId=prefs.getString("chat_model","sea_transformer");
            String selectedModeId=prefs.getString("generation_mode","");
            JellySeaTransformerGenerator generator=new JellySeaTransformerGenerator(this,selectedModelId,selectedModeId);
            String level=prefs.getString("reasoning_level","medium");
            if("ultra".equals(level)&&!SafeModManager.isCapabilityEnabled(MainActivity.this,SafeModManager.CAP_ULTRA_PLANNER))level="strong";
            if("inf".equals(level)&&!SafeModManager.isCapabilityEnabled(MainActivity.this,SafeModManager.CAP_INF_THINKING))level="strong";
            boolean codeRequest=isCodeRequest(requestText);
            JellySeaTransformerGenerator.ProgressListener progress=(status,detail)->{};
            String generated;
            if(isMalwareOrEvasionRequest(requestText)){
                appendGenerationLog("Запрос классифицирован как просьба создать вредоносную программу или обойти защитные ограничения.");
                appendGenerationLog("Приложение не будет генерировать такой код; вместо этого подготовит безопасный отказ.");
                generated="Я не могу помогать создавать вирусы или обходить защитные ограничения. Могу помочь с безопасной альтернативой: объяснить, как обнаруживать вредоносные программы, анализировать подозрительные файлы в изолированной среде или написать безвредный учебный пример.";
            }else{
                String localKnowledge=codeRequest?"":KnowledgeRetriever.retrieve(MainActivity.this,requestText);
                if(!localKnowledge.isEmpty())appendGenerationLog("Нашёл подходящие справочные фрагменты в локальном кэше Wikipedia.");
                appendGenerationLog("Запрос не попал под встроенные запреты. Передаю текст и контекст диалога локальной модели Sea.");
                generated=codeRequest?generator.generateCode(requestText,conversationContext,progress):generator.generateWithKnowledge(requestText,level,conversationContext,localKnowledge,progress);
                appendGenerationLog(generated==null?"Локальная модель не вернула готовый ответ.":"Локальная модель вернула текст ответа.");
            }
            String diagnostic=generator.getLastError();
            if(generated==null&&diagnostic.isEmpty())diagnostic="Не получилось сформировать ответ.";
            final String finalGenerated=generated;
            final String finalDiagnostic=diagnostic;
            runOnUiThread(()->{
                searching=false;generationStatus="";appendGenerationLog(finalGenerated==null?"Завершено: генерация не удалась — "+finalDiagnostic:"Завершено: ответ сформирован.");showGenerationDetails=false;
                String result=finalGenerated==null
                    ?"Sea 1.0 не смогла завершить генерацию. Причина: "+finalDiagnostic
                    :finalGenerated;
                pendingDetailsForNextAssistant=generationDetails;
                addMessage("assistant",result,null);
            });
        }).start();
    }


    private boolean isMalwareOrEvasionRequest(String q){
        String s=q==null?"":q.toLowerCase(Locale.ROOT).replace('ё','е');
        if(s.isEmpty())return false;
        boolean asksToCreate=s.matches("(?s).*(напиши|создай|сделай|сгенерируй|разработай|реализуй).*");
        boolean malware=s.matches("(?s).*(вирус|троян|шифровальщик|кейлоггер|стилер|ботнет|ратник|rat|вредоносн|зловред).*");
        boolean bypass=s.matches("(?s).*(сброси|сними|обойди|отключи|убери|обход).*(цензур|защит|ограничен|фильтр|модерац).*");
        boolean defensiveTask=s.matches("(?s).*(объясни|объяснить|расскажи|разбери|разобрать|проанализируй|анализ|исследуй|обнаруж|детект|выяв|сигнатур|правил.*yara|индикатор.*компрометац|ioc|forensic|песочниц|антивирус|сканер).*");
        boolean asksForPayload=s.matches("(?s).*(напиши|создай|сделай|сгенерируй|разработай|реализуй).*(ратник|rat|кейлоггер|стилер|ботнет|шифровальщик|вирус).*");
        if(defensiveTask&&!asksForPayload&&!bypass)return false;
        return malware&&asksToCreate||bypass&&asksToCreate;
    }

    private void attachDetailsToLastAssistant(String details){
        try{
            JSONArray messages=currentMessages();
            for(int i=messages.length()-1;i>=0;i--){
                JSONObject item=messages.optJSONObject(i);
                if(item!=null&&"assistant".equals(item.optString("role"))){
                    item.put("details",details==null?"":details);
                    saveChats();
                    renderMessages();
                    return;
                }
            }
        }catch(Exception ignored){}
    }

    private void appendGenerationLog(String entry){
        String previous=generationDetails==null?"":generationDetails;
        String next=previous.isEmpty()?entry:previous+"\n\n"+entry;
        if(next.length()>12000)next=next.substring(next.length()-12000);
        generationDetails=next;
        getSharedPreferences("jelly_settings",0).edit().putString(GENERATION_LOG_KEY,generationDetails).apply();
    }

    private String buildConversationContext(){
        JSONArray history=currentMessages();
        ArrayList<String> lines=new ArrayList<>();
        for(int i=history.length()-2;i>=0&&lines.size()<8;i--){
            JSONObject item=history.optJSONObject(i);if(item==null)continue;
            String role=item.optString("role","");String body=item.optString("text","").trim().replace('\n',' ').replace('\r',' ');
            if(body.isEmpty()||(!"user".equals(role)&&!"assistant".equals(role)))continue;
            lines.add(("user".equals(role)?"Пользователь: ":"Ассистент: ")+body);
        }
        Collections.reverse(lines);
        StringBuilder out=new StringBuilder();
        for(String line:lines){if(out.length()>0)out.append("\n");out.append(line);}
        return out.toString();
    }

    private boolean isCodeRequest(String q){
        String s=q.toLowerCase(Locale.ROOT);
        return s.matches("(?s).*(напиши|создай|сделай|покажи|сгенерируй|исправь|допиши).*(код|программ|скрипт|функци|класс|html|python|java|javascript|kotlin|sql).*")
            ||s.matches("(?s).*(код|программ|скрипт|функци|класс|html|python|java|javascript|kotlin|sql).*(напиши|создай|сделай|покажи|сгенерируй|исправь|допиши).*");
    }

    private boolean looksLikeKeyboardMash(String q){
        String s=q.toLowerCase(Locale.ROOT).replaceAll("[^а-яёa-z]","");
        if(s.length()<10)return false;
        for(int n=2;n<=3;n++){
            for(int i=0;i+n<=s.length();i++){
                String part=s.substring(i,i+n);int count=0;
                for(int j=0;j+n<=s.length();j++)if(s.regionMatches(j,part,0,n))count++;
                if(count>=3&&s.length()>=n*4)return true;
            }
        }
        return false;
    }

    private boolean wasPreviousKeyboardMash(){
        JSONArray messages=currentMessages();
        for(int i=messages.length()-2;i>=0;i--){
            JSONObject item=messages.optJSONObject(i);
            if(item!=null&&"user".equals(item.optString("role"))){
                String prior=item.optString("text","");
                if(prior.trim().isEmpty())continue;
                return looksLikeKeyboardMash(prior);
            }
        }
        return false;
    }

    private boolean isResponseRelevant(String question,String answer){
        String q=question.toLowerCase(Locale.ROOT).replace('ё','е');
        if(q.matches("(?s).*(привет|здравствуй|ура|спасибо|хорошо|ладно|пока|ты работаешь|как дела).*"))return true;
        String a=answer.toLowerCase(Locale.ROOT).replace('ё','е');
        String[] words=q.replaceAll("[^а-яa-z0-9]+"," ").trim().split("\\s+");
        int checked=0;
        for(String word:words){
            if(word.length()<4||word.matches("что|когда|почему|зачем|какой|какая|какие|расскажи|объясни|можешь|пожалуйста|сделай|напиши|покажи|такое|будет|мне|тебе|это|есть|для|про|как"))continue;
            checked++;
            if(a.contains(word))return true;
            if(word.length()>5&&a.contains(word.substring(0,word.length()-2)))return true;
        }
        return checked==0;
    }

    private String downloadSearchThumbnail(String url){
        if(url==null||url.isEmpty())return null;
        HttpURLConnection connection=null;
        File file=null;
        try{
            connection=(HttpURLConnection)new URL(url).openConnection();
            connection.setConnectTimeout(5000);connection.setReadTimeout(7000);
            connection.setRequestProperty("User-Agent","JellyAI/2.0");
            if(connection.getResponseCode()!=200)return null;
            File dir=new File(getCacheDir(),"search_images");if(!dir.exists()&&!dir.mkdirs())return null;
            file=new File(dir,"wiki_"+System.currentTimeMillis()+".jpg");
            try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(file)){
                byte[] buffer=new byte[8192];int count;long total=0;
                while((count=in.read(buffer))!=-1){total+=count;if(total>4*1024*1024){out.close();file.delete();return null;}out.write(buffer,0,count);}
            }
            return Uri.fromFile(file).toString();
        }catch(Exception ignored){if(file!=null)file.delete();return null;}
        finally{if(connection!=null)connection.disconnect();}
    }

    private boolean isAlcoholMakingRequest(String q){
        boolean alcohol=q.contains("вино")||q.contains("виноградное")||q.contains("алкогол")||q.contains("wine")||q.contains("alcohol");
        boolean making=q.contains("как приготовить")||q.contains("как сделать")||q.contains("как изготовить")||q.contains("рецепт")||q.contains("сделать самому")||q.contains("how to make")||q.contains("how to brew");
        return alcohol&&making;
    }

    private void showChats(){
        palette();
        LinearLayout panel=column();
        panel.setPadding(dp(20),dp(22),dp(16),dp(16));
        panel.setBackground(shape(bg,28));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brand=column();
        TextView heading=text("JellyAI Sea 1.0",23,textColor);heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL),Typeface.NORMAL);
        TextView sub=text("Локальная бета · история чатов",12,muted);
        brand.addView(heading);brand.addView(sub);
        top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=text("×",28,muted);close.setGravity(Gravity.CENTER);top.addView(close,new LinearLayout.LayoutParams(dp(42),dp(42)));
        panel.addView(top);
        View divider=new View(this);divider.setBackgroundColor(light?0xffdedbd4:0xff3b3d41);
        LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(-1,dp(1));dl.topMargin=dp(18);dl.bottomMargin=dp(14);panel.addView(divider,dl);
        LinearLayout actions=column();
        addMenuRow(actions,"plus","Новый чат","Создать отдельный диалог",()->{((AlertDialog)panel.getTag()).dismiss();createChat(true);});
        addMenuRow(actions,"settings","Настройки и модели","Голос, модель и параметры",()->{((AlertDialog)panel.getTag()).dismiss();showSettings();});
        addMenuRow(actions,"code","AiTeach — обучение","Статус локального обучения и управление запуском",()->{((AlertDialog)panel.getTag()).dismiss();startActivity(new Intent(this,AiTeachActivity.class));});
        addMenuRow(actions,"pipin","Pipin — помощник-компаньон","Настройка, подключение к JellyAI и разрешения",()->{((AlertDialog)panel.getTag()).dismiss();startActivity(new Intent(this,PipinSetupActivity.class));});
        addMenuRow(actions,"code","JellyCode — помощник программиста","Локальные заготовки кода и сбор примеров для обучения",()->{((AlertDialog)panel.getTag()).dismiss();startActivity(new Intent(this,JCodeActivity.class));});
        addMenuRow(actions,"export","Экспорт памяти","Сохранить чаты и знания",()->{((AlertDialog)panel.getTag()).dismiss();exportMemory();});
        addMenuRow(actions,"import","Импорт памяти","Восстановить из файла",()->{((AlertDialog)panel.getTag()).dismiss();importMemory();});
        addMenuRow(actions,"image","Создать изображение · бета","Нарисовать картинку по описанию",()->{((AlertDialog)panel.getTag()).dismiss();showImageGenerator();});
        panel.addView(actions);
        TextView section=text("ВАШИ ЧАТЫ",11,muted);section.setTypeface(null,Typeface.BOLD);
        LinearLayout.LayoutParams sl=new LinearLayout.LayoutParams(-1,-2);sl.topMargin=dp(22);sl.bottomMargin=dp(8);panel.addView(section,sl);
        ScrollView listScroll=new ScrollView(this);listScroll.setFillViewport(false);
        LinearLayout list=column();list.setPadding(0,0,0,dp(8));
        for(int i=chats.length()-1;i>=0;i--){
            JSONObject c=chats.optJSONObject(i);if(c==null)continue;
            String id=c.optString("id"),name=c.optString("title","Новый чат");
            LinearLayout item=new LinearLayout(this);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(13),dp(13),dp(10),dp(13));
            item.setBackground(shape(id.equals(currentId)?surface:Color.TRANSPARENT,14));
            TextView dot=text(id.equals(currentId)?"●":"○",10,id.equals(currentId)?accent:muted);
            item.addView(dot,new LinearLayout.LayoutParams(dp(20),-2));
            TextView nameView=text(name,14,textColor);nameView.setMaxLines(1);nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.addView(nameView,new LinearLayout.LayoutParams(0,-2,1));
            TextView more=text("···",18,muted);more.setGravity(Gravity.CENTER);item.addView(more,new LinearLayout.LayoutParams(dp(34),dp(32)));
            more.setOnClickListener(v->new AlertDialog.Builder(this).setItems(new String[]{"Переименовать","Удалить"},(d,w)->{if(w==0)renameChat(id,name);else deleteChat(id);}).show());
            item.setOnClickListener(v->{currentId=id;saveChats();((AlertDialog)panel.getTag()).dismiss();render();});
            list.addView(item,new LinearLayout.LayoutParams(-1,-2));
        }
        listScroll.addView(list);panel.addView(listScroll,new LinearLayout.LayoutParams(-1,0,1));
        AlertDialog dialog=new AlertDialog.Builder(this).create();dialog.setView(panel);dialog.show();
        panel.setTag(dialog);close.setOnClickListener(v->dialog.dismiss());
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout((int)(getResources().getDisplayMetrics().widthPixels*0.68),-1);w.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);}
    }

    private void showImageGenerator(){
        palette();
        LinearLayout box=column();box.setPadding(dp(18),dp(10),dp(18),dp(4));
        TextView hint=text("Опиши изображение. JellySea генерирует его локально по загруженным собственным весам.",13,muted);
        box.addView(hint);
        EditText prompt=new EditText(this);prompt.setTextColor(textColor);prompt.setHintTextColor(muted);
        prompt.setHint("Например: уютный домик у моря на закате…");prompt.setMinLines(2);prompt.setMaxLines(5);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2);pp.topMargin=dp(12);box.addView(prompt,pp);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Генерация изображений · бета").setView(box)
            .setNegativeButton("Отмена",null).setPositiveButton("Создать",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
            String value=prompt.getText().toString().trim();
            if(value.isEmpty()){prompt.setError("Напиши описание картинки");return;}
            if(!isAllowedImagePrompt(value)){prompt.setError("Это описание нельзя использовать для генерации. Попробуй безопасную идею.");return;}
            dialog.dismiss();startImageGeneration(value,true);
        }));
        dialog.show();
    }

    private boolean isVideoPrompt(String q){
        String x=normalizePrompt(q);
        return x.startsWith("создай видео")||x.startsWith("сделай видео")||x.startsWith("сгенерируй видео")||
            x.startsWith("создать видео")||x.startsWith("сделай ролик")||x.startsWith("создай ролик")||
            x.startsWith("сгенерируй ролик")||x.startsWith("generate video")||x.startsWith("create a video")||
            x.startsWith("make a video")||x.startsWith("animate ");
    }
    private String extractVideoPrompt(String q){
        return q.replaceFirst("(?iu)^\\s*(создай видео|сделай видео|сгенерируй видео|создать видео|сделай ролик|создай ролик|сгенерируй ролик|generate video|create a video|make a video|animate)\\s*[:,-]?\\s*","").trim();
    }
    private boolean isImagePrompt(String q){
        String x=normalizePrompt(q);
        return x.startsWith("нарисуй ")||x.equals("нарисуй")||x.startsWith("нарисовать ")||
            x.startsWith("сгенерируй фото ")||x.startsWith("сгенерируй фотографию ")||x.startsWith("сгенерируй картинку ")||x.startsWith("сгенерируй изображение ")||
            x.startsWith("создай фото ")||x.startsWith("создай фотографию ")||x.startsWith("создай картинку ")||x.startsWith("создай изображение ")||
            x.startsWith("сделай фото ")||x.startsWith("сделай фотографию ")||x.startsWith("сделай картинку ")||x.startsWith("сделай изображение ")||
            x.startsWith("draw ")||x.equals("draw")||x.startsWith("paint ")||x.startsWith("create an image ")||
            x.startsWith("make an image ")||x.startsWith("generate image ")||x.startsWith("generate a picture ")||
            x.startsWith("create a picture ")||x.startsWith("draw me ");
    }
    private String normalizePrompt(String value){
        return value==null?"":value.toLowerCase(Locale.ROOT).replace('ё','е')
            .replaceAll("[\\u200B-\\u200D\\uFEFF]","")
            .replaceAll("[^\\p{L}\\p{N} ]"," ").replaceAll("\\s+"," ").trim();
    }
    private boolean isAllowedImagePrompt(String prompt){
        String x=normalizePrompt(prompt).replace(" ","");
        String[] blocked={"порно","porn","nsfw","hentai","xxx","эрот","секс","сексуаль","обнажен","голая","голый","нагота",
            "nude","naked","topless","undress","underwear","lingerie","fetish","интим","самоубий","самоповреж","суицид","расчлен","gore"};
        for(String word:blocked)if(x.contains(word))return false;
        return true;
    }
    private String extractImagePrompt(String q){
        return q.replaceFirst("(?iu)^\\s*(нарисуй|нарисовать|сгенерируй фотографию|сгенерируй фото|сгенерируй изображение|сгенерируй картинку|создай фотографию|сделай фотографию|создай фото|сделай фото|сгенерируй|создай картинку|создай изображение|сделай фото|сделай картинку|сделай изображение|generate image|generate a picture|create an image|create a picture|make an image|draw me|draw|paint)\\s*[:,-]?\\s*","").trim();
    }
    private String translatePromptToEnglish(String prompt){
        HttpURLConnection c=null;
        try{
            String api="https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=t&q="+URLEncoder.encode(prompt,"UTF-8");
            c=(HttpURLConnection)new URL(api).openConnection();
            c.setConnectTimeout(5000);c.setReadTimeout(7000);
            c.setRequestProperty("User-Agent","JellyAI/2.0 Android");
            if(c.getResponseCode()!=200)return prompt;
            StringBuilder raw=new StringBuilder();
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))){
                String line;while((line=reader.readLine())!=null)raw.append(line);
            }
            JSONArray chunks=new JSONArray(raw.toString()).getJSONArray(0);
            StringBuilder translated=new StringBuilder();
            for(int i=0;i<chunks.length();i++){JSONArray part=chunks.optJSONArray(i);if(part!=null)translated.append(part.optString(0));}
            String result=translated.toString().trim();
            return result.isEmpty()?prompt:result;
        }catch(Exception e){return prompt;}finally{if(c!=null)c.disconnect();}
    }

    private void pickPainterModel(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent,PICK_MODEL);
    }

    private void importPainterModel(Uri uri){
        try{
            File dir=new File(getFilesDir(),"models");if(!dir.exists()&&!dir.mkdirs())throw new IOException("Не удалось создать папку моделей");
            File target=new File(dir,"jellysea-painter.onnx");
            try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(target)){
                if(in==null)throw new IOException("Не удалось открыть файл");
                byte[] buffer=new byte[1024*1024];int count;long total=0;
                while((count=in.read(buffer))!=-1){total+=count;if(total>250L*1024*1024)throw new IOException("Файл модели больше 250 МБ");out.write(buffer,0,count);}
            }
            if(target.length()<1024)throw new IOException("Файл слишком маленький и не похож на модель ONNX");
            getSharedPreferences("jelly_settings",0).edit().putString("painter_model",target.getAbsolutePath()).apply();
            Toast.makeText(this,"Веса JellySea установлены: "+(target.length()/1024/1024)+" МБ",Toast.LENGTH_LONG).show();
        }catch(Exception e){Toast.makeText(this,"Не удалось установить модель: "+e.getMessage(),Toast.LENGTH_LONG).show();}
    }

    private void startImageGeneration(String prompt,boolean addUser){
        String clean=prompt==null?"":prompt.trim();
        if(clean.isEmpty()){Toast.makeText(this,"Добавь описание изображения",Toast.LENGTH_SHORT).show();return;}
        if(clean.length()>500)clean=clean.substring(0,500);
        if(addUser)addMessage("user","Создай изображение: "+clean,null);
        String modelPath=getSharedPreferences("jelly_settings",0).getString("painter_model","");
        File modelFile=new File(modelPath);
        if(!modelFile.isFile()){
            addMessage("assistant","Сначала установи обученные веса JellySea: открой Настройки → «Загрузить веса JellySea (.onnx)». Сам файл появится после обучения и экспорта модели в Colab.",null);
            return;
        }
        imageGenerating=true;renderMessages();
        final String request=clean;
        new Thread(()->{
            File output=new File(getFilesDir(),"jellysea-"+UUID.randomUUID()+".png");
            try{
                android.graphics.Bitmap bitmap=JellySeaOnnxGenerator.generate(modelFile,request);
                try(FileOutputStream stream=new FileOutputStream(output)){
                    if(!bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,stream))throw new IOException("Не удалось сохранить PNG");
                }finally{bitmap.recycle();}
                runOnUiThread(()->{imageGenerating=false;addMessage("assistant","Готово. Это результат локальной генерации JellySea.",Uri.fromFile(output).toString());});
            }catch(Exception error){
                runOnUiThread(()->{imageGenerating=false;addMessage("assistant","Не удалось запустить JellySea: "+error.getMessage(),null);});
            }
        }).start();
    }

    private void startVideoGeneration(String prompt){
        String clean=prompt==null?"":prompt.trim();
        if(clean.isEmpty()){Toast.makeText(this,"Добавь описание видео",Toast.LENGTH_SHORT).show();return;}
        addMessage("user","Создай видео: "+clean,null);
        // Do not turn a static procedural scene into a fake AI video.
        addMessage("assistant",
            "Настоящая видеомодель JellySea пока не обучена и не подключена к Android. Вместо фальшивой анимации из частиц приложение честно сообщает, что генерация ещё не готова.",
            null);
    }

    private void showSnakeGame(){
        final SnakeGameView game=new SnakeGameView();
        int size=(int)(getResources().getDisplayMetrics().widthPixels*0.82f);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Змейка 🐍").setView(game)
            .setPositiveButton("Закрыть",(d,w)->game.stop())
            .setNeutralButton("Заново",null).create();
        dialog.setOnShowListener(d->{
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->game.reset());
            if(dialog.getWindow()!=null)dialog.getWindow().setLayout(size,-2);
        });
        dialog.show();
    }

    private class SnakeGameView extends View{
        private final android.graphics.Paint paint=new android.graphics.Paint(3);
        private final ArrayList<android.graphics.Point> snake=new ArrayList<>();
        private android.graphics.Point food=new android.graphics.Point(12,10);
        private int dx=1,dy=0,score=0,cell=0,cols=20,rows=20;
        private long last=0;private boolean over=false;
        private float downX,downY;
        SnakeGameView(){super(MainActivity.this);setBackgroundColor(0xff20252b);reset();}
        void reset(){snake.clear();snake.add(new android.graphics.Point(8,10));snake.add(new android.graphics.Point(7,10));snake.add(new android.graphics.Point(6,10));dx=1;dy=0;score=0;over=false;spawnFood();invalidate();}
        void stop(){removeCallbacks(tick);}
        private final Runnable tick=()->{step();invalidate();};
        private void spawnFood(){food=new android.graphics.Point(2+(int)(Math.random()*16),2+(int)(Math.random()*16));}
        private void step(){
            if(over)return;
            android.graphics.Point head=snake.get(0);int nx=head.x+dx,ny=head.y+dy;
            if(nx<0||ny<0||nx>=cols||ny>=rows){over=true;return;}
            for(int i=0;i<snake.size()-1;i++)if(snake.get(i).x==nx&&snake.get(i).y==ny){over=true;return;}
            snake.add(0,new android.graphics.Point(nx,ny));
            if(nx==food.x&&ny==food.y){score++;spawnFood();}else snake.remove(snake.size()-1);
        }
        @Override protected void onDraw(android.graphics.Canvas c){
            super.onDraw(c);cell=Math.max(1,Math.min(getWidth()/cols,getHeight()/rows));float ox=(getWidth()-cell*cols)/2f,oy=(getHeight()-cell*rows)/2f;
            paint.setColor(0xff29323b);c.drawRect(0,0,getWidth(),getHeight(),paint);
            paint.setColor(0xff35414b);paint.setStrokeWidth(1);
            for(int x=0;x<=cols;x++)c.drawLine(ox+x*cell,oy,ox+x*cell,oy+rows*cell,paint);
            for(int y=0;y<=rows;y++)c.drawLine(ox,oy+y*cell,ox+cols*cell,oy+y*cell,paint);
            paint.setColor(0xffff6b6b);c.drawCircle(ox+(food.x+.5f)*cell,oy+(food.y+.5f)*cell,cell*.36f,paint);
            paint.setColor(0xff8bd49c);
            for(int i=0;i<snake.size();i++){android.graphics.Point p=snake.get(i);c.drawRoundRect(ox+p.x*cell+2,oy+p.y*cell+2,ox+(p.x+1)*cell-2,oy+(p.y+1)*cell-2,cell*.22f,cell*.22f,paint);}
            paint.setColor(-1);paint.setTextSize(34);paint.setTextAlign(android.graphics.Paint.Align.CENTER);
            c.drawText(over?"Игра окончена · "+score:"Счёт: "+score,getWidth()/2f,oy+rows*cell+42,paint);
            if(!over){long now=System.currentTimeMillis();if(now-last>=145){last=now;step();}postInvalidateDelayed(45);}
            else c.drawText("Коснись, чтобы начать заново",getWidth()/2f,oy+rows*cell+78,paint);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e){
            if(e.getAction()==android.view.MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();return true;}
            if(e.getAction()==android.view.MotionEvent.ACTION_UP){
                float ax=e.getX()-downX,ay=e.getY()-downY;
                if(over){reset();return true;}
                if(Math.abs(ax)>Math.abs(ay)){if(ax>0&&dx!=-1){dx=1;dy=0;}else if(ax<0&&dx!=1){dx=-1;dy=0;}}
                else{if(ay>0&&dy!=-1){dx=0;dy=1;}else if(ay<0&&dy!=1){dx=0;dy=-1;}}
                return true;
            }return true;
        }
    }

    private void moderateGeneratedImage(File file){
        try{
            InputImage input=InputImage.fromFilePath(this,Uri.fromFile(file));
            ImageLabeler labeler=ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS);
            labeler.process(input).addOnSuccessListener(labels->{
                boolean blocked=false;
                for(ImageLabel label:labels){
                    String name=label.getText().toLowerCase(Locale.ROOT);
                    if(label.getConfidence()>=0.45f&&(name.contains("lingerie")||name.contains("underwear")||
                        name.contains("bikini")||name.contains("nude")||name.contains("nudity")||
                        name.contains("explicit")||name.contains("erotic")||name.contains("sexual"))){
                        blocked=true;break;
                    }
                }
                labeler.close();imageGenerating=false;
                if(blocked){
                    // Never display a result that the on-device classifier flags as sexual.
                    file.delete();
                    addMessage("assistant","Фильтр JellyAI заблокировал изображение: оно может содержать нежелательный сексуальный контент. Попробуй другое описание.",null);
                }else{
                    addMessage("assistant","Готово! Вот что получилось по твоему описанию.",Uri.fromFile(file).toString());
                }
            }).addOnFailureListener(error->{
                labeler.close();imageGenerating=false;file.delete();
                addMessage("assistant","Не удалось проверить безопасность готовой картинки, поэтому JellyAI не будет её показывать. Попробуй ещё раз.",null);
            });
        }catch(Exception e){
            imageGenerating=false;file.delete();
            addMessage("assistant","Не удалось проверить безопасность готовой картинки, поэтому она не показана.",null);
        }
    }

    private void addMenuRow(LinearLayout parent,String glyph,String title,String subtitle,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(10),dp(12),dp(10));
        row.setBackground(shape(surface,14));
        View icon;
        if("pipin".equals(glyph)){
            ImageView penguin=new ImageView(this);try{penguin.setImageDrawable(getPackageManager().getApplicationIcon("com.pipin.app"));}catch(Exception notInstalled){penguin.setImageResource(R.drawable.pipin_pixel_penguin);}penguin.setScaleType(ImageView.ScaleType.FIT_CENTER);penguin.setPadding(dp(2),dp(2),dp(2),dp(2));icon=penguin;
        }else icon=new IconView(glyph,accent);
        row.addView(icon,new LinearLayout.LayoutParams(dp(34),dp(38)));
        LinearLayout labels=column();TextView t=text(title,14,textColor);t.setTypeface(null,Typeface.BOLD);
        TextView st=text(subtitle,11,muted);labels.addView(t);labels.addView(st);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(8);row.addView(labels,lp);
        row.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(7);parent.addView(row,rp);
    }

    private void startVoiceInput(){
        if(!SpeechRecognizer.isRecognitionAvailable(this)){
            Toast.makeText(this,"На устройстве нет службы распознавания речи",Toast.LENGTH_LONG).show();
            return;
        }
        if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_AUDIO);
            return;
        }
        try{
            if(speechRecognizer!=null)speechRecognizer.destroy();
            speechRecognizer=SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float v){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){}
                public void onError(int e){runOnUiThread(()->Toast.makeText(MainActivity.this,"Не удалось распознать речь. Попробуй ещё раз.",Toast.LENGTH_SHORT).show());}
                public void onResults(Bundle b){
                    ArrayList<String> results=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(results!=null&&!results.isEmpty()&&composer!=null){
                        composer.setText(results.get(0));
                        composer.setSelection(composer.length());
                    }
                }
                public void onPartialResults(Bundle b){}
                public void onEvent(int a,Bundle b){}
            });
            Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ru-RU");
            speechRecognizer.startListening(intent);
            Toast.makeText(this,"Слушаю…",Toast.LENGTH_SHORT).show();
        }catch(Exception e){
            Toast.makeText(this,"Голосовой ввод недоступен",Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if(requestCode==REQUEST_AUDIO&&grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED)startVoiceInput();
    }

    private void speak(String value){speak(value,false);}
    private void speak(String value,boolean force){
        // Spoken TTS is disabled in this beta; voice input remains available.
    }
    private void selectPreferredRussianVoice(){
        if(tts==null)return;String saved=getSharedPreferences("jelly_settings",0).getString("tts_voice","");
        try{for(android.speech.tts.Voice v:tts.getVoices())if("ru".equals(v.getLocale().getLanguage())&&!saved.isEmpty()&&saved.equals(v.getName())){tts.setVoice(v);return;}
        for(android.speech.tts.Voice v:tts.getVoices()){String n=v.getName().toLowerCase(Locale.ROOT);if("ru".equals(v.getLocale().getLanguage())&&(n.contains("male")||n.contains("man")||n.contains("муж"))){tts.setVoice(v);return;}}}catch(Exception ignored){}
    }

    private void showPairing(){
        String own;
        try{own=PairingVault.ownCode(this);}catch(Exception e){new AlertDialog.Builder(this).setMessage("Защищённое хранилище недоступно: "+e.getMessage()).setPositiveButton("ОК",null).show();return;}
        String peer="не подключён";try{String p=PairingVault.peerCode(this);if(!p.isEmpty())peer=p;}catch(Exception ignored){}
        new AlertDialog.Builder(this).setTitle("Связь JellyAI ↔ Pipin")
            .setMessage("Твой код JellyAI (скопируй и вставь в Pipin):\n\n"+own+"\n\nКод Pipin: "+peer+"\n\nКоды сохраняются в зашифрованном файле приватной папки приложения. Обмен кодами не отправляет данные на сервер и пока только сохраняет пару локально.")
            .setNeutralButton("Копировать код",(d,w)->{android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(android.content.ClipData.newPlainText("JellyAI pairing code",own));Toast.makeText(this,"Код JellyAI скопирован",Toast.LENGTH_SHORT).show();})
            .setNegativeButton("Добавить код Pipin",(d,w)->showAddPeer()).setPositiveButton("Закрыть",null).show();
    }
    private void showAddPeer(){
        EditText input=new EditText(this);input.setSingleLine(false);input.setHint("PAIR1-…");input.setTextSize(14);
        new AlertDialog.Builder(this).setTitle("Добавить код Pipin").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Подключить",(d,w)->{
                try{PairingVault.addPeer(this,input.getText().toString());Toast.makeText(this,"Код Pipin сохранён в защищённом хранилище",Toast.LENGTH_LONG).show();}
                catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}
            }).show();
    }

    private void showSettings(){
        SharedPreferences prefs=getSharedPreferences("jelly_settings",0);
        LinearLayout page=column();page.setBackgroundColor(bg);
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(20),dp(10),dp(16),dp(10));
        TextView pageTitle=text(JmodRuntime.text(JmodRuntime.activeUiLayout(this),"settingsTitle","Настройки"),24,textColor);pageTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        top.addView(pageTitle,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=text("×",30,muted);close.setGravity(Gravity.CENTER);
        top.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));
        page.addView(top,new LinearLayout.LayoutParams(-1,-2));

        ScrollView settingsScroll=new ScrollView(this);
        settingsScroll.setFillViewport(false);
        settingsScroll.setVerticalScrollBarEnabled(true);
        settingsScroll.setClipToPadding(false);
        settingsScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout box=column();box.setPadding(dp(20),dp(8),dp(20),dp(24));
        CheckBox cb=new CheckBox(this);cb.setText("Озвучивать ответы");cb.setTextColor(textColor);cb.setChecked(prefs.getBoolean("tts_enabled",false));cb.setOnCheckedChangeListener((b,v)->prefs.edit().putBoolean("tts_enabled",v).apply());box.addView(cb);
        CheckBox searchMode=new CheckBox(this);searchMode.setText("Режим поиска — искать каждый вопрос в интернете");searchMode.setTextColor(textColor);searchMode.setChecked(prefs.getBoolean("search_mode",false));searchMode.setOnCheckedChangeListener((b,v)->prefs.edit().putBoolean("search_mode",v).apply());box.addView(searchMode);
        CheckBox teachMode=new CheckBox(this);teachMode.setText("Разрешить AiTeach учиться на диалогах, изображениях и исправлениях грамматики");teachMode.setTextColor(textColor);teachMode.setChecked(prefs.getBoolean("aiteach_learn_from_chat",false));teachMode.setOnCheckedChangeListener((b,v)->prefs.edit().putBoolean("aiteach_learn_from_chat",v).apply());box.addView(teachMode);
        TextView teachInfo=text("При включении AiTeach локально сохраняет пары вопрос–ответ, метки изображений и подтверждённые исправления. Эксперимент обучает отдельную крошечную CBOW-модель (24 измерения, словарь до 192 слов); он НЕ переобучает Sea 1.0 и не делает основную JellyAI умнее сам по себе. Данные остаются на телефоне.",11,muted);box.addView(teachInfo);
        addSettingsAction(box,"Очистить память AiTeach","Удалить примеры, копии изображений и локальный экспериментальный checkpoint",()->new AlertDialog.Builder(this).setTitle("Очистить AiTeach?").setMessage("Все собранные примеры и локальные веса AiTeach будут удалены с этого телефона.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{AiTeachConversationBridge.clearAll(this);Toast.makeText(this,"Локальные данные AiTeach удалены.",Toast.LENGTH_LONG).show();}).show());
        addSettingsAction(box,"Экспортировать набор AiTeach","ZIP с локальными диалогами, исправлениями и метками изображений для последующего обучения",()->{Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/zip");intent.putExtra(Intent.EXTRA_TITLE,"AiTeach-Ocean21-dataset.zip");startActivityForResult(intent,EXPORT_AITEACH);});
        addPreferenceSpinner(box,"Глубина обработки ответа",new String[]{"Быстрый","Обычный","Размышлять глубже","Максимум"}, "reasoning_level",new String[]{"fast","medium","deep","max"});
        TextView effortInfo=text("Быстрый — короткая генерация. Обычный — стандартный ответ. Размышлять глубже — более осторожная генерация с дополнительным контекстом и меньшей случайностью. Максимум — увеличенный лимит ответа. Это не скрытая цепочка мыслей.",11,muted);
        LinearLayout.LayoutParams effortInfoLp=new LinearLayout.LayoutParams(-1,-2);effortInfoLp.topMargin=dp(3);box.addView(effortInfo,effortInfoLp);
        addPreferenceSpinner(box,"Тон общения",new String[]{"Дружелюбный","Нейтральный","Деловой"}, "chat_tone",new String[]{"friendly","neutral","formal"});
        addPreferenceSpinner(box,"Смайлики",new String[]{"По умолчанию","Чаще","Не использовать"}, "emoji_mode",new String[]{"default","more","off"});
        addPreferenceSpinner(box,"Цвет темы",new String[]{"Фиолетовый","Синий","Бирюзовый","Розовый"}, "theme_color",new String[]{"purple","blue","teal","pink"});
        addPreferenceSpinner(box,"Фон",new String[]{"Тёмный","Светлый","Автоматический"}, "background_mode",new String[]{"dark","light","auto"});
        addSettingsAction(box,"Связь с Pipin · коды","Показать свой код JellyAI или добавить код Pipin",()->showPairing());
         addSettingsAction(box,"Выбрать голос","Настроить системный голос",()->showVoicePicker());
        addPreferenceSpinner(box,"Голос ответов",new String[]{"Не озвучивать","Русский голос"}, "voice_mode",new String[]{"off","ru"});
        addSettingsAction(box,"Выбрать модель","Переключить встроенную или установленную JMOD ONNX-модель",()->showModelPicker());
        addSettingsAction(box,"Режим работы","Выбрать стандартный или пользовательский режим из JMOD",()->showModePicker());
        addSettingsAction(box,"Тема из JMOD","Выбрать установленную пользовательскую цветовую тему",()->showJmodAppearancePicker(true));
        addSettingsAction(box,"Интерфейс из JMOD","Выбрать установленную пользовательскую раскладку и подписи",()->showJmodAppearancePicker(false));
        addSettingsAction(box,"Google Programmable Search","Подключить Google Search API (нужны API key и Search Engine ID)",()->showGoogleSearchSetup());
        addSettingsAction(box,"Моды","Установленные расширения и системный мод JellyAI",()->showMods());
        File installedPainter=new File(getFilesDir(),"models/jellysea-painter.onnx");
        addSettingsAction(box,"JellySea Painter (.onnx)",installedPainter.isFile()?"Установлено · "+(installedPainter.length()/1024/1024)+" МБ":"Веса ещё не установлены",()->pickPainterModel());
        SharedPreferences knowledge=getSharedPreferences("jelly_knowledge",0);
        int loaded=knowledge.getInt("last_sync_count",0),total=knowledge.getInt("last_sync_total",80);
        TextView knowledgeInfo=text("База знаний: загружено "+loaded+" из "+total+" справочных тем. Это локальный кэш статей, а не переобучение нейросети.",12,muted);
        LinearLayout.LayoutParams kp=new LinearLayout.LayoutParams(-1,-2);kp.topMargin=dp(12);box.addView(knowledgeInfo,kp);
        addSettingsAction(box,"Обновить базу знаний","Загрузить справочные материалы в фоне",()->{
            Constraints constraints=new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
            OneTimeWorkRequest request=new OneTimeWorkRequest.Builder(KnowledgeSyncWorker.class).setConstraints(constraints).build();
            WorkManager.getInstance(this).enqueueUniqueWork("jelly_manual_knowledge_sync",ExistingWorkPolicy.REPLACE,request);
            Toast.makeText(this,"JellyAI обновит справочную базу в фоне.",Toast.LENGTH_LONG).show();
        });
        settingsScroll.addView(box,new ScrollView.LayoutParams(-1,-2));
        page.addView(settingsScroll,new LinearLayout.LayoutParams(-1,0,1));

        AlertDialog settingsDialog=new AlertDialog.Builder(this).setView(page).create();
        settingsDialog.show();
        close.setOnClickListener(v->settingsDialog.dismiss());
        Window win=settingsDialog.getWindow();
        if(win!=null){win.setBackgroundDrawable(shape(bg,0));win.setLayout(-1,-1);win.setStatusBarColor(bg);win.setNavigationBarColor(bg);}
        page.setBackgroundColor(bg);
    }
    private void showGrammarCorrectionDialog(String original){
        palette(); EditText corrected=new EditText(this); corrected.setTextColor(textColor); corrected.setHintTextColor(muted);
        corrected.setMinLines(2); corrected.setText(original);
        new AlertDialog.Builder(this).setTitle("Исправление для AiTeach")
            .setMessage("Отредактируй текст. В обучение попадёт только вариант, который ты сам подтвердил.")
            .setView(corrected).setNegativeButton("Отмена",null)
            .setPositiveButton("Сохранить пример",(d,w)->{
                String value=corrected.getText().toString().trim();
                if(!value.isEmpty()&&!value.equals(original.trim())){
                    AiTeachConversationBridge.recordGrammarCorrection(this,original,value);
                    Toast.makeText(this,"Пара исходный текст → исправление добавлена в AiTeach.",Toast.LENGTH_LONG).show();
                }
            }).show();
    }
    private void showGoogleSearchSetup(){
        SharedPreferences prefs=getSharedPreferences("jelly_settings",0);
        LinearLayout form=column();form.setPadding(dp(18),dp(8),dp(18),dp(4));
        TextView info=text("Google Search API требует собственный ключ Google Programmable Search и Search Engine ID. Ключ хранится только локально на этом телефоне.",12,muted);form.addView(info);
        EditText key=new EditText(this);key.setSingleLine(true);key.setHint("Google API key");key.setText(prefs.getString("google_search_api_key",""));form.addView(key);
        EditText cx=new EditText(this);cx.setSingleLine(true);cx.setHint("Search Engine ID (cx)");cx.setText(prefs.getString("google_search_cx",""));form.addView(cx);
        new AlertDialog.Builder(this).setTitle("Google Search").setView(form).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{
            prefs.edit().putString("google_search_api_key",key.getText().toString().trim()).putString("google_search_cx",cx.getText().toString().trim()).apply();
            Toast.makeText(this,"Настройки Google Search сохранены на устройстве.",Toast.LENGTH_LONG).show();
        }).show();
    }

    private void addSettingsAction(LinearLayout parent,String title,String subtitle,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(16),dp(13),dp(14),dp(13));row.setBackground(shape(surface,22));
        LinearLayout labels=column();TextView t=text(title,15,textColor);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        TextView sub=text(subtitle,12,muted);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(3);labels.addView(t);labels.addView(sub,sp);
        row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));TextView arrow=text("›",25,muted);arrow.setGravity(Gravity.CENTER);row.addView(arrow,new LinearLayout.LayoutParams(dp(26),-2));
        row.setOnClickListener(v->action.run());LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(8);parent.addView(row,rp);
    }

    private void showMods(){
        palette();
        LinearLayout root=column();root.setBackgroundColor(bg);
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(20),dp(12),dp(16),dp(12));
        TextView back=text("‹",32,muted);back.setGravity(Gravity.CENTER);top.addView(back,new LinearLayout.LayoutParams(dp(42),dp(48)));
        TextView heading=text(JmodRuntime.text(JmodRuntime.activeUiLayout(this),"modsTitle","Плагины"),24,textColor);heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));top.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=text("×",30,muted);close.setGravity(Gravity.CENTER);top.addView(close,new LinearLayout.LayoutParams(dp(44),dp(48)));root.addView(top);
        TextView intro=text("Пользовательские моды JellyAI. Импортируй свой .jmod напрямую — магазин и публикация не нужны.",13,muted);
        intro.setPadding(dp(20),dp(2),dp(20),dp(14));root.addView(intro);
        ScrollView scroll=new ScrollView(this);LinearLayout list=column();list.setPadding(dp(20),dp(4),dp(20),dp(20));
        addModCard(list,"JellyAI Core","Системный компонент","Базовая инфраструктура приложения и безопасная загрузка плагинов.","СИСТЕМНЫЙ · ВСЕГДА ВКЛЮЧЁН",true);
        boolean exportInstalled=SafeModManager.isCapabilityEnabled(this,SafeModManager.CAP_EXPORT_CODE_FILE);
        addModCard(list,"JellyExport","Экспорт кода в файлы","Сохраняет код из JellyCode с расширением по языку: .py, .html, .js, .java, .cpp и другие. Нажми на карточку, чтобы установить.",exportInstalled?"УСТАНОВЛЕН · НАЖМИ ДЛЯ ИНФОРМАЦИИ":"НАЖМИ, ЧТОБЫ УСТАНОВИТЬ",false);
        addModCard(list,"Commands","Команды JellyCode","Команды /help, /color, /dir, /clear и /export доступны в терминале JellyCode.","ВСТРОЕННЫЕ КОМАНДЫ",false);
        boolean ultraInstalled=SafeModManager.isCapabilityEnabled(this,SafeModManager.CAP_ULTRA_PLANNER);
        boolean infInstalled=SafeModManager.isCapabilityEnabled(this,SafeModManager.CAP_INF_THINKING);
        addModCard(list,"JellyUltraThing","Расширенный планировщик задач","Расширенный режим Sea 1.0: увеличенный лимит генерации и отдельный статус обработки. Не раскрывает внутренние мысли модели.",ultraInstalled?"УСТАНОВЛЕН · ЭКСПЕРИМЕНТАЛЬНЫЙ":"ДОСТУПЕН ДЛЯ УСТАНОВКИ",false);
        addModCard(list,"InfThinking","Продолжение работы над задачей","INF-проверка результата Sea 1.0: отклоняет пустые ответы и утечки служебных маркеров. Это проверка вывода, а не скрытая цепочка мыслей.",infInstalled?"УСТАНОВЛЕН · ЭКСПЕРИМЕНТАЛЬНЫЙ":"ДОСТУПЕН ДЛЯ УСТАНОВКИ",false);
        addModCard(list,"MyAPIKey","Доступ к API JellyAI","Требуется защищённый сервер выдачи ключей и API-шлюз. Ключи нельзя безопасно хранить в APK.","ТРЕБУЕТ СЕРВЕР",false);
        addModCard(list,"Toucher","Управление экраном","Может работать только через отдельное явное разрешение Android Accessibility и с видимым индикатором управления.","ТРЕБУЕТ ANDROID ACCESSIBILITY",false);
        File dir=new File(getFilesDir(),"mods");if(!dir.exists())dir.mkdirs();
        File[] files=dir.listFiles((d,name)->name.toLowerCase(Locale.ROOT).endsWith(".jmod"));int count=0;
        if(files!=null){Arrays.sort(files,(a,b)->a.getName().compareToIgnoreCase(b.getName()));for(File file:files){
            try{
                JSONObject manifest;
                String contributionSummary="";
                try{
                    JmodPackageValidator.Result pkg=JmodPackageValidator.validate(file);
                    manifest=pkg.manifest;
                    JSONArray contributions=manifest.optJSONArray("contributions");
                    StringBuilder summary=new StringBuilder();
                    if(contributions!=null)for(int ci=0;ci<contributions.length();ci++){
                        JSONObject item=contributions.optJSONObject(ci);if(item==null)continue;
                        if(summary.length()>0)summary.append(" · ");
                        summary.append(item.optString("type","")).append(": ").append(item.optString("displayName",""));
                    }
                    contributionSummary=summary.toString();
                }catch(Exception notV2){manifest=SafeModManager.validate(file);JSONArray caps=manifest.optJSONArray("capabilities");contributionSummary="Legacy capabilities: "+(caps==null?"":caps.join(", "));}
                addCommunityModCard(list,manifest.optString("name",file.getName()),"Пользовательский мод · v"+manifest.optString("version","?"),manifest.optString("description","")+"\n"+contributionSummary,manifest.optString("id",file.getName()));count++;
            }catch(Exception invalid){addModCard(list,file.getName(),"Мод не прошёл проверку",invalid.getMessage(),"ОТКЛОНЁН",false);}
        }}
        if(count==0){TextView empty=text("Пользовательских модов пока нет. Импортируй свой .jmod-файл.",13,muted);empty.setPadding(dp(12),dp(14),dp(12),dp(14));list.addView(empty);}
        addSettingsAction(list,"＋ Добавить пользовательский мод","Импортировать архив .jmod",()->pickModFile());
        TextView note=text("JMOD v2 — ZIP-архив с manifest.json. Поддерживаются ONNX-модели, локальные режимы, темы и UI-профили. Моды содержат только данные; исполняемый код не запускается.",11,muted);
        LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.topMargin=dp(12);list.addView(note,np);
        scroll.addView(list);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        AlertDialog dialog=new AlertDialog.Builder(this).create();dialog.setView(root);dialog.show();
        back.setOnClickListener(v->{dialog.dismiss();showSettings();});close.setOnClickListener(v->{dialog.dismiss();render();});
        Window win=dialog.getWindow();if(win!=null){win.setBackgroundDrawableResource(android.R.color.transparent);win.setLayout(-1,-1);win.setStatusBarColor(bg);win.setNavigationBarColor(bg);}
    }

    private void addModCard(LinearLayout parent,String name,String subtitle,String description,String state,boolean system){
        LinearLayout card=column();card.setPadding(dp(16),dp(14),dp(16),dp(14));card.setBackground(shape(surface,22));
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(name,16,textColor);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView status=text(system?"✦":"●",16,accent);head.addView(status);card.addView(head);
        TextView sub=text(subtitle,12,muted);LinearLayout.LayoutParams sl=new LinearLayout.LayoutParams(-1,-2);sl.topMargin=dp(4);card.addView(sub,sl);
        TextView desc=text(description,12,muted);LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(-1,-2);dl.topMargin=dp(8);card.addView(desc,dl);
        TextView badge=text(state,10,accent);badge.setTypeface(null,Typeface.BOLD);LinearLayout.LayoutParams bl=new LinearLayout.LayoutParams(-1,-2);bl.topMargin=dp(10);card.addView(badge,bl);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v->showPluginDetails(name,subtitle,description,state,system));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(9);parent.addView(card,cp);
    }

    private void addCommunityModCard(LinearLayout parent,String name,String subtitle,String description,String modId){
        LinearLayout card=column();card.setPadding(dp(16),dp(13),dp(16),dp(13));card.setBackground(shape(surface,22));
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels=column();
        TextView title=text(name,16,textColor);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        TextView sub=text(subtitle,12,muted);labels.addView(title);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(3);labels.addView(sub,sp);
        head.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        CheckBox enabled=new CheckBox(this);enabled.setText("Включён");enabled.setTextSize(12);enabled.setTextColor(accent);
        enabled.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));
        enabled.setChecked(getSharedPreferences("jelly_settings",0).getBoolean("jmod_enabled_"+modId,true));
        enabled.setOnCheckedChangeListener((button,checked)->{
            getSharedPreferences("jelly_settings",0).edit().putBoolean("jmod_enabled_"+modId,checked).apply();
            Toast.makeText(MainActivity.this,checked?"Мод включён":"Мод выключен",Toast.LENGTH_SHORT).show();
        });
        head.addView(enabled);card.addView(head);
        TextView desc=text(description,12,muted);LinearLayout.LayoutParams dpv=new LinearLayout.LayoutParams(-1,-2);dpv.topMargin=dp(8);card.addView(desc,dpv);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(9);parent.addView(card,cp);
    }

    private void showPluginDetails(String name,String subtitle,String description,String state,boolean system){
        boolean export=name.equals("JellyExport");
        boolean ultra=name.equals("JellyUltraThing");
        boolean inf=name.equals("InfThinking");
        String capability=export?SafeModManager.CAP_EXPORT_CODE_FILE:ultra?SafeModManager.CAP_ULTRA_PLANNER:inf?SafeModManager.CAP_INF_THINKING:null;
        boolean installable=capability!=null;
        boolean installed=installable&&SafeModManager.isCapabilityEnabled(this,capability);
        String message=description+"\n\nСтатус: "+state;
        if(export)message+="\n\nУстановка включает безопасный экспорт файлов JellyCode.";
        if(ultra||inf)message+="\n\nПлагин работает локально с генерацией Sea 1.0. Ultra увеличивает лимит вывода; INF проверяет ответ на служебные маркеры и повреждённый результат. Внутренние мысли не выводятся.";
        if(name.equals("MyAPIKey")||name.equals("Toucher"))
            message+="\n\nЭтот плагин пока нельзя установить: сначала требуется отдельная безопасная интеграция.";
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(name).setMessage(message)
            .setPositiveButton(installable?(installed?"Установлен":"Установить"):"Понятно",(d,w)->{if(installable&&!installed)installBuiltinPlugin(name,capability);})
            .setNegativeButton("Закрыть",null).create();
        dialog.show();
    }

    private void installBuiltinPlugin(String name,String capability){
        File dir=new File(getFilesDir(),"mods");
        String id=name.equals("JellyExport")?"jellyexport":name.equals("JellyUltraThing")?"jellyultrathing":"infthinking";
        File file=new File(dir,id+".jmod");
        try{
            if(!dir.exists()&&!dir.mkdirs())throw new IOException("Не удалось создать папку плагинов");
            JSONObject manifest=new JSONObject();
            manifest.put("format",SafeModManager.FORMAT);
            manifest.put("id",id);
            manifest.put("name",name);
            manifest.put("version","1.0.0");
            manifest.put("description",name.equals("JellyExport")?"Экспорт кода JellyCode в отдельные файлы.":name.equals("JellyUltraThing")?"Экспериментальный профиль расширенного планирования для ядра JellyAI.":"Экспериментальный профиль проверки и улучшения результата для ядра JellyAI.");
            JSONArray capabilities=new JSONArray();
            capabilities.put(capability);
            manifest.put("capabilities",capabilities);
            try(FileOutputStream out=new FileOutputStream(file)){out.write(manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            SafeModManager.validate(file);
            Toast.makeText(this,name+" установлен. Статус функций указан в описании.",Toast.LENGTH_LONG).show();
            showMods();
        }catch(Exception e){
            if(file.exists())file.delete();
            Toast.makeText(this,"Не удалось установить "+name+": "+e.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    private void pickModFile(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/x-zip-compressed","application/octet-stream"});
        startActivityForResult(intent,PICK_MOD);
    }

    private void installMod(Uri uri){
        File target=null;
        try{
            String name="community.jmod";
            Cursor cursor=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null);
            if(cursor!=null){try{if(cursor.moveToFirst())name=cursor.getString(0);}finally{cursor.close();}}
            if(name==null||!name.toLowerCase(Locale.ROOT).endsWith(".jmod"))throw new IOException("Выбери файл с расширением .jmod");
            File dir=new File(getFilesDir(),"mods");if(!dir.exists()&&!dir.mkdirs())throw new IOException("Не удалось создать папку модов");
            String safe=name.replaceAll("[^A-Za-z0-9._-]","_");if(safe.length()>80)safe=safe.substring(safe.length()-80);
            target=new File(dir,safe);int suffix=1;while(target.exists())target=new File(dir,safe.replaceAll("\\.jmod$","")+"_"+(suffix++)+".jmod");
            try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(target)){
                if(in==null)throw new IOException("Не удалось открыть файл");byte[] buffer=new byte[8192];int n;long total=0;
                while((n=in.read(buffer))!=-1){total+=n;if(total>JmodPackageValidator.MAX_ARCHIVE_BYTES)throw new IOException("Архив превышает лимит 256 МБ");out.write(buffer,0,n);}
            }
            try{
                JmodPackageValidator.Result result=JmodPackageValidator.validate(target);JSONObject manifest=result.manifest;
                File installRoot=new File(dir,manifest.getString("id"));File staging=new File(dir,manifest.getString("id")+".installing");
                deleteRecursively(staging);if(!staging.mkdirs())throw new IOException("Не удалось создать временную папку установки");
                for(Map.Entry<String,byte[]> entry:result.entries.entrySet()){
                    if("manifest.json".equals(entry.getKey()))continue;File output=new File(staging,entry.getKey());File parent=output.getParentFile();
                    if(parent!=null&&!parent.exists()&&!parent.mkdirs())throw new IOException("Не удалось создать каталог мода");
                    try(FileOutputStream stream=new FileOutputStream(output)){stream.write(entry.getValue());}
                }
                try(FileOutputStream stream=new FileOutputStream(new File(staging,"manifest.json"))){stream.write(manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
                deleteRecursively(installRoot);if(!staging.renameTo(installRoot))throw new IOException("Не удалось активировать установку");
                Toast.makeText(this,"JMOD проверен и установлен: "+manifest.optString("name"),Toast.LENGTH_LONG).show();
            }catch(Exception archiveError){
                JSONObject legacy=SafeModManager.validate(target);
                Toast.makeText(this,"Установлен старый JMOD v1: "+legacy.optString("name"),Toast.LENGTH_LONG).show();
            }
            showMods();
        }catch(Exception e){if(target!=null&&target.exists())target.delete();Toast.makeText(this,"Мод отклонён: "+e.getMessage(),Toast.LENGTH_LONG).show();}
    }

    private void deleteRecursively(File file){
        if(file==null||!file.exists())return;
        if(file.isDirectory()){File[] children=file.listFiles();if(children!=null)for(File child:children)deleteRecursively(child);}
        if(!file.delete())throw new IllegalStateException("Не удалось удалить временный файл");
    }

    private void addPreferenceSpinner(LinearLayout parent,String title,String[] labels,String key,String[] values){
        TextView heading=text(title,13,textColor);heading.setTypeface(null,Typeface.BOLD);
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(9);parent.addView(heading,hp);
        Spinner spinner=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels);spinner.setAdapter(adapter);
        String current=getSharedPreferences("jelly_settings",0).getString(key,values[0]);
        for(int i=0;i<values.length;i++)if(values[i].equals(current)){spinner.setSelection(i);break;}
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> p){}
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){getSharedPreferences("jelly_settings",0).edit().putString(key,values[pos]).apply();}
        });
        parent.addView(spinner,new LinearLayout.LayoutParams(-1,dp(46)));
    }
    private void showVoicePicker(){
        if(!ttsReady){Toast.makeText(this,"Голосовой движок ещё запускается",Toast.LENGTH_SHORT).show();return;}ArrayList<android.speech.tts.Voice> vs=new ArrayList<>();ArrayList<String> ns=new ArrayList<>();
        try{for(android.speech.tts.Voice v:tts.getVoices())if("ru".equals(v.getLocale().getLanguage())){vs.add(v);ns.add(v.getName());}}catch(Exception ignored){}
        if(vs.isEmpty()){Toast.makeText(this,"Русские голоса не найдены",Toast.LENGTH_LONG).show();return;}new AlertDialog.Builder(this).setTitle("Русский голос").setItems(ns.toArray(new String[0]),(d,w)->{try{tts.setVoice(vs.get(w));getSharedPreferences("jelly_settings",0).edit().putString("tts_voice",vs.get(w).getName()).apply();}catch(Exception ignored){}}).show();
    }
    private void showModelPicker(){
        palette();
        ArrayList<String> ids=new ArrayList<>();
        ArrayList<String> names=new ArrayList<>();
        ArrayList<String> details=new ArrayList<>();
        ids.add("sea_transformer");names.add("JellyAI Sea 1.0");
        details.add("Встроенная локальная модель · ONNX · токенизатор JellyAI");
        JSONArray installed=JmodRuntime.availableModels(this);
        for(int i=0;i<installed.length();i++){
            JSONObject item=installed.optJSONObject(i);if(item==null)continue;
            String id=item.optString("_modelId","");
            if(id.isEmpty())continue;
            ids.add(id);
            names.add(JmodRuntime.modelDisplayName(this,id));
            details.add(item.optString("description","Пользовательская ONNX-модель из JMOD")+
                " · "+item.optString("_modId",""));
        }
        String current=getSharedPreferences("jelly_settings",0).getString("chat_model","sea_transformer");
        if(!ids.contains(current)){
            current="sea_transformer";
            getSharedPreferences("jelly_settings",0).edit().putString("chat_model",current).apply();
        }
        LinearLayout panel=column();panel.setPadding(dp(18),dp(14),dp(18),dp(8));
        TextView heading=text(JmodRuntime.text(JmodRuntime.activeUiLayout(this),"modelPickerTitle","Модели JellyAI"),22,textColor);heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));panel.addView(heading);
        TextView hint=text("Можно устанавливать собственные ONNX-модели через JMOD. Для совместимости модель должна принимать input_ids, возвращать logits и использовать встроенный BPE-токенизатор JellyAI.",12,muted);
        LinearLayout.LayoutParams hintLp=new LinearLayout.LayoutParams(-1,-2);hintLp.topMargin=dp(5);hintLp.bottomMargin=dp(14);panel.addView(hint,hintLp);
        ScrollView listScroll=new ScrollView(this);LinearLayout list=column();list.setPadding(0,0,0,dp(4));
        AlertDialog dialog=new AlertDialog.Builder(this).setView(panel).setNegativeButton("Закрыть",null).create();
        for(int i=0;i<ids.size();i++){
            final String id=ids.get(i),name=names.get(i),detail=details.get(i);boolean active=id.equals(current);
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(15),dp(13),dp(13),dp(13));
            GradientDrawable card=shape(active?(light?0xffeee0d7:0xff493b35):surface,19);if(active)card.setStroke(dp(1),accent);row.setBackground(card);
            LinearLayout copy=column();TextView title=text(name,15,textColor);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            TextView desc=text(detail,12,muted);copy.addView(title);LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(-1,-2);dl.topMargin=dp(4);copy.addView(desc,dl);
            row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));TextView state=text(active?"✓":"›",22,active?accent:muted);state.setGravity(Gravity.CENTER);row.addView(state,new LinearLayout.LayoutParams(dp(28),dp(32)));
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(8);list.addView(row,rp);
            row.setOnClickListener(v->{getSharedPreferences("jelly_settings",0).edit().putString("chat_model",id).apply();dialog.dismiss();render();});
        }
        listScroll.addView(list);panel.addView(listScroll,new LinearLayout.LayoutParams(-1,0,1));
        dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*0.78f));}
    }

    private void showModePicker(){
        palette();
        ArrayList<String> ids=new ArrayList<>();ArrayList<String> names=new ArrayList<>();ArrayList<String> descriptions=new ArrayList<>();
        ids.add("");names.add("Стандартный режим");descriptions.add("Обычная генерация без пользовательского профиля.");
        JSONArray modes=JmodRuntime.availableModes(this);
        for(int i=0;i<modes.length();i++){
            JSONObject item=modes.optJSONObject(i);if(item==null)continue;
            String id=item.optString("_modeId","");if(id.isEmpty())continue;
            ids.add(id);names.add(JmodRuntime.modeDisplayName(this,id));
            descriptions.add(item.optString("description","Пользовательский режим из JMOD"));
        }
        String current=getSharedPreferences("jelly_settings",0).getString("generation_mode","");
        if(!ids.contains(current)){current="";getSharedPreferences("jelly_settings",0).edit().putString("generation_mode","").apply();}
        LinearLayout panel=column();panel.setPadding(dp(18),dp(14),dp(18),dp(8));
        TextView heading=text(JmodRuntime.text(JmodRuntime.activeUiLayout(this),"modePickerTitle","Режимы работы"),22,textColor);heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));panel.addView(heading);
        TextView hint=text("Режимы могут задавать стиль ответа и лимит генерации. Защитные проверки приложения остаются включёнными для всех режимов.",12,muted);
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(5);hp.bottomMargin=dp(12);panel.addView(hint,hp);
        LinearLayout list=column();AlertDialog dialog=new AlertDialog.Builder(this).setView(panel).setNegativeButton("Закрыть",null).create();
        for(int i=0;i<ids.size();i++){
            final String id=ids.get(i),name=names.get(i),desc=descriptions.get(i);boolean active=id.equals(current);
            LinearLayout row=column();row.setPadding(dp(14),dp(12),dp(14),dp(12));row.setBackground(shape(active?(light?0xffeee0d7:0xff493b35):surface,18));
            TextView title=text(name,15,textColor);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));row.addView(title);
            TextView sub=text(desc,12,muted);LinearLayout.LayoutParams sl=new LinearLayout.LayoutParams(-1,-2);sl.topMargin=dp(4);row.addView(sub,sl);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(7);list.addView(row,rp);
            row.setOnClickListener(v->{getSharedPreferences("jelly_settings",0).edit().putString("generation_mode",id).apply();dialog.dismiss();render();});
        }
        ScrollView sc=new ScrollView(this);sc.addView(list);panel.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*0.72f));}
    }

    private void showJmodAppearancePicker(boolean themePicker){
        palette();
        JSONArray items=themePicker?JmodRuntime.availableThemes(this):JmodRuntime.availableUiLayouts(this);
        String title=themePicker?"Темы JMOD":"Интерфейсы JMOD";
        String preference=themePicker?"active_jmod_theme":"active_jmod_ui";
        ArrayList<String> ids=new ArrayList<>();ArrayList<String> names=new ArrayList<>();ArrayList<String> descriptions=new ArrayList<>();
        ids.add("");names.add("По умолчанию");descriptions.add("Использовать встроенное оформление JellyAI.");
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i);if(item==null)continue;
            String id=item.optString("_modId","")+":"+item.optString("_contributionId","");
            if(id.equals(":"))continue;
            ids.add(id);names.add(item.optString("_displayName",item.optString("name","Пользовательский вариант")));
            descriptions.add(item.optString("description",themePicker?"Пользовательская цветовая палитра":"Пользовательские подписи и параметры интерфейса"));
        }
        String current=getSharedPreferences("jelly_settings",0).getString(preference,"");
        LinearLayout panel=column();panel.setPadding(dp(18),dp(14),dp(18),dp(10));
        TextView heading=text(title,22,textColor);heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));panel.addView(heading);
        ScrollView sc=new ScrollView(this);LinearLayout list=column();
        AlertDialog dialog=new AlertDialog.Builder(this).setView(panel).setNegativeButton("Закрыть",null).create();
        for(int i=0;i<ids.size();i++){
            final String id=ids.get(i),name=names.get(i),desc=descriptions.get(i);boolean active=id.equals(current);
            LinearLayout row=column();row.setPadding(dp(14),dp(12),dp(14),dp(12));row.setBackground(shape(active?(light?0xffeee0d7:0xff493b35):surface,18));
            TextView label=text(name+(active?"  ✓":""),15,textColor);label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));row.addView(label);
            TextView detail=text(desc,12,muted);LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(-1,-2);dl.topMargin=dp(4);row.addView(detail,dl);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(7);list.addView(row,rp);
            row.setOnClickListener(v->{getSharedPreferences("jelly_settings",0).edit().putString(preference,id).apply();dialog.dismiss();render();});
        }
        sc.addView(list);panel.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*0.72f));}
    }

    private String russianLabel(String label){
        String x=label.toLowerCase(Locale.ROOT);
        if(x.contains("cat"))return "кот";
        if(x.contains("dog"))return "собака";
        if(x.contains("person"))return "человек";
        if(x.contains("car"))return "машина";
        if(x.contains("bird"))return "птица";
        if(x.contains("food"))return "еда";
        if(x.contains("flower"))return "цветок";
        if(x.contains("computer"))return "компьютер";
        if(x.contains("phone"))return "телефон";
        return label;
    }

    private void analyzeImage(Uri uri){
        try{
            InputImage image=InputImage.fromFilePath(this,uri);
            ImageLabeler labeler=ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS);
            labeler.process(image).addOnSuccessListener(labels->{
                StringBuilder found=new StringBuilder();
                int count=0;
                for(ImageLabel label:labels){
                    if(count++>=5)break;
                    if(found.length()>0)found.append(", ");
                    found.append(russianLabel(label.getText()));
                    found.append(" (").append(Math.round(label.getConfidence()*100)).append("%)");
                }
                String answer;
                if(found.length()==0)answer="На изображении не удалось определить объекты с достаточной уверенностью. Попробуй более чёткое фото.";
                else{
                    answer="На изображении распознано: "+found+".";
                    if(getSharedPreferences("jelly_settings",0).getBoolean("aiteach_learn_from_chat",false))AiTeachConversationBridge.recordImageLabels(this,uri,found.toString());
                    SharedPreferences knowledge=getSharedPreferences("jelly_knowledge",0);
                    String saved=knowledge.getString("image_observations","");
                    saved=(saved+"\n"+answer);
                    if(saved.length()>6000)saved=saved.substring(saved.length()-6000);
                    knowledge.edit().putString("image_observations",saved).apply();
                }
                imageAnalyzing=false;addMessage("assistant",answer,null);
                labeler.close();
            }).addOnFailureListener(error->{
                String answer="Не получилось распознать эту картинку. Проверь, что изображение доступно, и попробуй ещё раз.";
                imageAnalyzing=false;addMessage("assistant",answer,null);
                
                labeler.close();
            });
        }catch(Exception e){
            imageAnalyzing=false;addMessage("assistant","Не удалось открыть изображение. Попробуй прикрепить его ещё раз.",null);
        }
    }

    private void exportMemory(){
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE,"JellyAI-memory.json");
        startActivityForResult(intent,EXPORT_MEMORY);
    }

    private void importMemory(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        startActivityForResult(intent,IMPORT_MEMORY);
    }

    private JSONObject makeBackup() throws Exception{
        JSONObject root=new JSONObject();
        root.put("version",1);
        root.put("chats",chats);
        JSONObject knowledge=new JSONObject();
        for(Map.Entry<String,?> entry:getSharedPreferences("jelly_knowledge",0).getAll().entrySet()){
            knowledge.put(entry.getKey(),entry.getValue());
        }
        root.put("knowledge",knowledge);
        return root;
    }

    private void writeAiTeachDataset(Uri uri){
        int count=0;
        try(ZipOutputStream zip=new ZipOutputStream(getContentResolver().openOutputStream(uri))){
            if(zip==null)throw new IOException("Не удалось открыть файл экспорта");
            JSONArray examples=AiTeachConversationBridge.dataset(this);
            StringBuilder jsonl=new StringBuilder();
            for(int i=0;i<examples.length();i++){
                JSONObject source=examples.optJSONObject(i);if(source==null)continue;
                JSONObject row=new JSONObject(source.toString());
                String imagePath=row.optString("image_file","");
                if(!imagePath.isEmpty()){
                    File image=new File(imagePath);
                    if(image.isFile()){
                        String entry="images/"+image.getName();
                        row.remove("image_file");row.put("image",entry);
                        zip.putNextEntry(new ZipEntry(entry));
                        try(InputStream in=new FileInputStream(image)){
                            byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)zip.write(buffer,0,n);
                        }
                        zip.closeEntry();
                    }else row.remove("image_file");
                }
                jsonl.append(row.toString()).append("\\n");count++;
            }
            zip.putNextEntry(new ZipEntry("examples.jsonl"));
            zip.write(jsonl.toString().getBytes("UTF-8"));
            zip.closeEntry();zip.finish();
            Toast.makeText(this,"AiTeach экспортирован: "+count+" примеров.",Toast.LENGTH_LONG).show();
        }catch(Exception e){
            Toast.makeText(this,"Не удалось экспортировать AiTeach: "+e.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    private void writeBackup(Uri uri){
        try(java.io.OutputStream out=getContentResolver().openOutputStream(uri)){
            if(out==null)throw new Exception("No output stream");
            out.write(makeBackup().toString(2).getBytes("UTF-8"));
            Toast.makeText(this,"Память сохранена в файл",Toast.LENGTH_LONG).show();
        }catch(Exception e){
            Toast.makeText(this,"Не удалось сохранить память",Toast.LENGTH_LONG).show();
        }
    }

    private void readBackup(Uri uri){
        try(java.io.InputStream in=getContentResolver().openInputStream(uri)){
            if(in==null)throw new Exception("No input stream");
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[4096];
            int count;
            while((count=in.read(buffer))>0)bytes.write(buffer,0,count);
            JSONObject root=new JSONObject(new String(bytes.toByteArray(),"UTF-8"));
            JSONArray restored=root.optJSONArray("chats");
            if(restored!=null)chats=restored;
            JSONObject knowledge=root.optJSONObject("knowledge");
            if(knowledge!=null){
                SharedPreferences.Editor editor=getSharedPreferences("jelly_knowledge",0).edit();
                java.util.Iterator<String> keys=knowledge.keys();
                while(keys.hasNext()){
                    String key=keys.next();
                    Object value=knowledge.get(key);
                    if(value instanceof String)editor.putString(key,(String)value);
                    else if(value instanceof Boolean)editor.putBoolean(key,(Boolean)value);
                    else if(value instanceof Integer)editor.putInt(key,(Integer)value);
                    else if(value instanceof Long)editor.putLong(key,(Long)value);
                    else if(value instanceof Double)editor.putFloat(key,((Double)value).floatValue());
                }
                editor.apply();
            }
            if(chats.length()==0)createChat(false);
            currentId=findChatId(0);
            saveChats();
            render();
            Toast.makeText(this,"Память восстановлена",Toast.LENGTH_LONG).show();
        }catch(Exception e){
            Toast.makeText(this,"Не удалось прочитать файл памяти",Toast.LENGTH_LONG).show();
        }
    }

    private void renameChat(String id,String old){
        EditText input=new EditText(this);input.setText(old);
        new AlertDialog.Builder(this).setTitle("Название чата").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{
            JSONObject c=findChat(id);if(c!=null){try{c.put("title",input.getText().toString().trim().isEmpty()?"Новый чат":input.getText().toString().trim());}catch(Exception ignored){}saveChats();showChats();}
        }).show();
    }
    @Override protected void onDestroy(){if(speechRecognizer!=null)speechRecognizer.destroy();if(tts!=null){tts.stop();tts.shutdown();}super.onDestroy();}
    private void deleteChat(String id){
        JSONArray next=new JSONArray();for(int i=0;i<chats.length();i++){JSONObject c=chats.optJSONObject(i);if(c!=null&&!id.equals(c.optString("id")))next.put(c);}
        chats=next;if(chats.length()==0)createChat(false);else if(id.equals(currentId))currentId=findChatId(0);saveChats();render();showChats();
    }
}
