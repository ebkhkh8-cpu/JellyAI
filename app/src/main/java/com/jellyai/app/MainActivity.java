package com.jellyai.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.content.Intent;\nimport android.content.SharedPreferences;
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
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final String STORE="jelly_chats";
    private static final int PICK_IMAGE=401, EXPORT_MEMORY=402, IMPORT_MEMORY=403, REQUEST_AUDIO=404;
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
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private boolean ttsReady=false;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        loadChats();
        tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS){tts.setLanguage(new Locale("ru","RU"));ttsReady=true;}});
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        scheduleSync();
        render();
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
            JSONObject c=findChat(currentId);if(c==null)return;
            JSONArray a=c.optJSONArray("messages");if(a==null){a=new JSONArray();c.put("messages",a);}
            JSONObject m=new JSONObject();m.put("role",role);m.put("text",body);if(image!=null)m.put("image",image);a.put(m);
            if("user".equals(role)&&"Новый чат".equals(c.optString("title"))){
                String title=body.isEmpty()?"Изображение":body;
                c.put("title",title.length()>32?title.substring(0,32)+"…":title);
            }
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

    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private TextView text(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void palette(){
        bg=light?0xfffaf9f6:0xff202123;
        surface=light?0xfff0eee8:0xff2b2d30;
        textColor=light?0xff262626:0xffececec;
        muted=light?0xff77746f:0xffa7a7a7;
        accent=light?0xffc56b45:0xffe6a17f;
        userBubble=light?0xffe8e4dc:0xff34363a;
    }

    private void render(){
        palette();
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(bg);
        LinearLayout page=column();page.setPadding(dp(16),dp(24),dp(16),dp(18));
        ViewCompat.setOnApplyWindowInsetsListener(root,(v,insets)->{androidx.core.graphics.Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars());androidx.core.graphics.Insets ime=insets.getInsets(WindowInsetsCompat.Type.ime());page.setPadding(dp(16),bars.top+dp(10),dp(16),Math.max(bars.bottom,ime.bottom)+dp(12));return insets;});
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView menu=text("☰",25,textColor);menu.setGravity(Gravity.CENTER);menu.setBackground(shape(surface,24));
        menu.setOnClickListener(v->showChats());
        header.addView(menu,new LinearLayout.LayoutParams(dp(46),dp(46)));
        View headerSpacer=new View(this);header.addView(headerSpacer,new LinearLayout.LayoutParams(0,dp(48),1));
        TextView fresh=text("+",29,textColor);fresh.setGravity(Gravity.CENTER);fresh.setBackground(shape(surface,24));fresh.setOnClickListener(v->createChat(true));
        header.addView(fresh,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView theme=text(light?"☾":"☼",21,textColor);theme.setGravity(Gravity.CENTER);theme.setOnClickListener(v->{light=!light;render();});
        header.addView(theme,new LinearLayout.LayoutParams(dp(42),dp(44)));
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
        TextView title=text("С чего начнём?",27,textColor);title.setTypeface(null,Typeface.BOLD);title.setGravity(Gravity.CENTER);
        TextView subtitle=text("Спроси что-нибудь или прикрепи изображение",14,muted);subtitle.setGravity(Gravity.CENTER);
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
        LinearLayout outer=column();outer.setPadding(dp(12),dp(10),dp(10),dp(8));GradientDrawable composerBg=shape(surface,27);composerBg.setStroke(dp(1),light?0xffded9d0:0xff414449);outer.setBackground(composerBg);
        if(pendingImage!=null){
            LinearLayout preview=new LinearLayout(this);preview.setGravity(Gravity.CENTER_VERTICAL);
            TextView p=text("▧  Изображение прикреплено",13,accent);preview.addView(p,new LinearLayout.LayoutParams(0,-2,1));
            TextView remove=text("✕",18,muted);remove.setOnClickListener(v->{pendingImage=null;render();});preview.addView(remove);
            outer.addView(preview);
        }
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView plus=text("+",27,textColor);plus.setGravity(Gravity.CENTER);plus.setOnClickListener(v->pickImage());
        row.addView(plus,new LinearLayout.LayoutParams(dp(40),dp(42)));
        composer=new EditText(this);composer.setTextColor(textColor);composer.setHintTextColor(muted);composer.setHint("Написать JellyAI…");
        composer.setTextSize(16);composer.setSingleLine(false);composer.setMinLines(1);composer.setMaxLines(5);
        composer.setPadding(dp(8),dp(8),dp(8),dp(8));composer.setBackgroundColor(Color.TRANSPARENT);composer.setImeOptions(EditorInfo.IME_ACTION_SEND);
        composer.setOnEditorActionListener((v,a,e)->{if(a==EditorInfo.IME_ACTION_SEND){sendMessage();return true;}return false;});
        row.addView(composer,new LinearLayout.LayoutParams(0,-2,1));
        TextView mic=text("🎙",18,textColor);mic.setGravity(Gravity.CENTER);mic.setOnClickListener(v->startVoiceInput());
        row.addView(mic,new LinearLayout.LayoutParams(dp(38),dp(42)));
        TextView send=text("↑",24,Color.WHITE);send.setGravity(Gravity.CENTER);send.setTypeface(null,Typeface.BOLD);send.setBackground(shape(accent,24));send.setOnClickListener(v->sendMessage());
        row.addView(send,new LinearLayout.LayoutParams(dp(42),dp(42)));
        outer.addView(row);
        return outer;
    }

    private void renderMessages(){
        if(messageList==null)return;
        messageList.removeAllViews();JSONArray a=currentMessages();
        for(int i=0;i<a.length();i++){
            JSONObject m=a.optJSONObject(i);if(m==null)continue;
            boolean user="user".equals(m.optString("role"));
            LinearLayout line=new LinearLayout(this);line.setGravity(user?Gravity.RIGHT:Gravity.LEFT);
            LinearLayout bubble=column();bubble.setPadding(dp(14),dp(11),dp(14),dp(11));bubble.setBackground(shape(user?userBubble:surface,20));
            String image=m.optString("image","");
            if(!image.isEmpty()){
                try{ImageView iv=new ImageView(this);iv.setImageURI(Uri.parse(image));iv.setScaleType(ImageView.ScaleType.CENTER_CROP);bubble.addView(iv,new LinearLayout.LayoutParams(dp(220),dp(170)));}catch(Exception ignored){}
            }
            String body=m.optString("text","");if(!body.isEmpty()){TextView bodyView=text(body,16,textColor);bodyView.setLineSpacing(dp(2),1f);bubble.addView(bodyView);}
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.setMargins(user?dp(45):0,dp(5),user?0:dp(45),dp(5));
            line.addView(bubble,bp);messageList.addView(line,new LinearLayout.LayoutParams(-1,-2));
        }
        if(scroll!=null)scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void pickImage(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType("image/*");intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent,PICK_IMAGE);
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==EXPORT_MEMORY&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){writeBackup(data.getData());return;}
        if(requestCode==IMPORT_MEMORY&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){readBackup(data.getData());return;}
        if(requestCode==PICK_IMAGE&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){
            pendingImage=data.getData();
            try{getContentResolver().takePersistableUriPermission(pendingImage,data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            render();
        }
    }

    private void sendMessage(){
        if(composer==null)return;
        String q=composer.getText().toString().trim();String image=pendingImage==null?null:pendingImage.toString();
        if(q.isEmpty()&&image==null)return;
        pendingImage=null;addMessage("user",q,image);
        String answer;
        if(image!=null){analyzeImage(Uri.parse(image));return;}
        answer=new JellySeaModel(this).reply(q);
        addMessage("assistant",answer,null);speak(answer);
    }

    private void showChats(){
        palette();
        LinearLayout panel=column();panel.setPadding(dp(18),dp(16),dp(18),dp(12));panel.setBackgroundColor(bg);
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading=text("JellyAI Ocean (1)",21,textColor);heading.setTypeface(null,Typeface.BOLD);
        top.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=text("✕",22,muted);close.setOnClickListener(v->{});
        top.addView(close);panel.addView(top);
        Button create=new Button(this);create.setText("+  Новый чат");create.setAllCaps(false);create.setTextColor(textColor);create.setBackgroundTintList(android.content.res.ColorStateList.valueOf(surface));
        create.setOnClickListener(v->{((AlertDialog)v.getTag()).dismiss();createChat(true);});
        panel.addView(create,new LinearLayout.LayoutParams(-1,dp(52)));
        Button backup=new Button(this);backup.setText("Сохранить память в файл");backup.setAllCaps(false);backup.setTextColor(textColor);backup.setBackgroundTintList(android.content.res.ColorStateList.valueOf(surface));backup.setOnClickListener(v->{((AlertDialog)v.getTag()).dismiss();exportMemory();});panel.addView(backup,new LinearLayout.LayoutParams(-1,dp(48)));
        Button restore=new Button(this);restore.setText("Восстановить память из файла");restore.setAllCaps(false);restore.setTextColor(textColor);restore.setBackgroundTintList(android.content.res.ColorStateList.valueOf(surface));restore.setOnClickListener(v->{((AlertDialog)v.getTag()).dismiss();importMemory();});panel.addView(restore,new LinearLayout.LayoutParams(-1,dp(48)));
        ScrollView listScroll=new ScrollView(this);LinearLayout list=column();list.setPadding(0,dp(8),0,0);
        for(int i=chats.length()-1;i>=0;i--){
            JSONObject c=chats.optJSONObject(i);if(c==null)continue;
            String id=c.optString("id");String name=c.optString("title","Новый чат");
            LinearLayout item=new LinearLayout(this);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(12),dp(12),dp(10),dp(12));item.setBackground(shape(id.equals(currentId)?surface:bg,16));
            TextView nameView=text(name,15,textColor);item.addView(nameView,new LinearLayout.LayoutParams(0,-2,1));
            TextView more=text("⋮",22,muted);more.setPadding(dp(10),0,dp(4),0);
            more.setOnClickListener(v->new AlertDialog.Builder(this).setItems(new String[]{"Переименовать","Удалить"},(d,w)->{
                if(w==0)renameChat(id,name);else deleteChat(id);
            }).show());
            item.addView(more);
            item.setOnClickListener(v->{currentId=id;saveChats();((AlertDialog)v.getTag()).dismiss();render();});
            list.addView(item,new LinearLayout.LayoutParams(-1,-2));
        }
        listScroll.addView(list);panel.addView(listScroll,new LinearLayout.LayoutParams(-1,0,1));
        AlertDialog dialog=new AlertDialog.Builder(this).create();dialog.setView(panel);dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout((int)(getResources().getDisplayMetrics().widthPixels*0.88),-1);w.setGravity(Gravity.LEFT);}
        create.setTag(dialog);backup.setTag(dialog);restore.setTag(dialog);close.setOnClickListener(v->dialog.dismiss());
        for(int i=0;i<list.getChildCount();i++){View child=list.getChildAt(i);if(child instanceof LinearLayout)child.setTag(dialog);}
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

    private void speak(String value){
        if(ttsReady&&value!=null&&!value.isEmpty())tts.speak(value,TextToSpeech.QUEUE_FLUSH,null,"jelly_reply");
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
        Toast.makeText(this,"Изучаю изображение…",Toast.LENGTH_SHORT).show();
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
                if(found.length()==0){
                    answer="Я пока не смог уверенно определить объекты на этой фотографии. Попробуй другое изображение с более чётким объектом.";
                }else{
                    answer="На изображении, похоже, есть: "+found+".\\n\\nЯ распознал объекты на устройстве. Надписи и смысл мемов могу определить не всегда. Что именно тебе нравится в этой картинке?";
                }
                addMessage("assistant",answer,null);
                speak(answer);
                labeler.close();
            }).addOnFailureListener(error->{
                String answer="Не получилось распознать эту картинку. Проверь, что изображение доступно, и попробуй ещё раз.";
                addMessage("assistant",answer,null);
                speak(answer);
                labeler.close();
            });
        }catch(Exception e){
            addMessage("assistant","Не удалось открыть изображение. Попробуй прикрепить его ещё раз.",null);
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
