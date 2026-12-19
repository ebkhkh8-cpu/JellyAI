package com.jellyai.app;
import android.content.Context;
import android.content.SharedPreferences;
import java.text.DecimalFormat;
import java.util.Locale;

public class JellySeaModel {
 private final SharedPreferences prefs;
 public JellySeaModel(Context c){prefs=c.getSharedPreferences("jelly_knowledge",Context.MODE_PRIVATE);}
 public String reply(String input){
  String original=input==null?"":input.trim(),q=norm(original);if(q.isEmpty())return "Напиши вопрос — попробую разобраться.";
  Double n=calc(q);if(n!=null)return original+" = "+fmt(n)+"\n\nПосчитано локально.";
  if(isCzech(q)){prefs.edit().putString("pending_topic","czech").apply();if(ask(q))return "Конечно! Что именно хочешь узнать о Чехии — историю, города, культуру, природу, жизнь или что-нибудь другое?";return czech();}
  if(generic(q)){if("czech".equals(prefs.getString("pending_topic","")))return czech();String last=prefs.getString("last_answer","");return last.isEmpty()?"Могу рассказать что-нибудь интересное. Назови тему: космос, технологии, животные или история.":"Вот кратко по предыдущей теме:\n\n"+last;}
  if(has(q,"привет","здравствуй","хай","hello","hi"))return "Привет! Что обсудим?";
  if(has(q,"как дела","как ты","как поживаешь"))return "Работаю! Могу считать и отвечать по темам из локальной базы.";
  if(has(q,"кто ты","твое имя","твоё имя"))return "Я JellyAI Ocean (1), экспериментальный локальный помощник. Это пока не большая языковая модель вроде Claude.";
  if(has(q,"спасибо","благодарю"))return "Пожалуйста!";
  String t=topic(q);if(t!=null){prefs.edit().putString("pending_topic",t).apply();if(ask(q))return question(t);String art=prefs.getString("wiki_"+t,"");if(!art.isEmpty()&&!english(art)){String ans="Вот что я нашёл по теме "+name(t)+":\n\n"+art;prefs.edit().putString("last_answer",ans).apply();return ans;}return question(t);}
  String quick=quick(q);if(quick!=null){prefs.edit().putString("last_answer",quick).apply();return quick;}
  if(q.endsWith("?")||q.startsWith("почему")||q.startsWith("как ")||q.startsWith("что такое")||q.startsWith("расскажи"))return "Я пока не уверен, что правильно понял вопрос. Уточни тему или напиши её другими словами — не хочу выдумывать ответ.";
  return "Понял. Напиши чуть подробнее, что именно хочешь узнать или сделать.";
 }
 private String norm(String s){return s.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[^\\p{L}\\p{N}+*/^().,% -]"," ").replaceAll("\\s+"," ").trim();}
 private boolean has(String q,String... a){for(String s:a)if(q.contains(s))return true;return false;}
 private boolean isCzech(String q){return has(q,"чех","чешск","czech","прага")||fuzzy(q,"чезия")||fuzzy(q,"чехия");}
 private boolean fuzzy(String q,String word){for(String x:q.split(" "))if(Math.abs(x.length()-word.length())<=1&&dist(x,word)<=1)return true;return false;}
 private int dist(String a,String b){int[] p=new int[b.length()+1],c=new int[b.length()+1];for(int j=0;j<=b.length();j++)p[j]=j;for(int i=1;i<=a.length();i++){c[0]=i;for(int j=1;j<=b.length();j++)c[j]=Math.min(Math.min(c[j-1]+1,p[j]+1),p[j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1));int[] t=p;p=c;c=t;}return p[b.length()];}
 private boolean ask(String q){return has(q,"расскажи","рассказать","информация","узнать","что знаешь","объясни","про ","о чем","о чём");}
 private boolean generic(String q){return has(q,"что угодно","любое","сам выбери","расскажи что-нибудь","расскажи что нибудь","давай любое","неважно","все равно");}
 private String czech(){String s="Чехия — страна в Центральной Европе. Её столица — Прага, валюта — чешская крона. Страна известна старинными городами, замками, средневековой архитектурой и природными парками. Среди крупных городов также Брно, Острава и Пльзень. Чехия граничит с Германией, Польшей, Австрией и Словакией.";prefs.edit().putString("last_answer",s).apply();return s;}
 private String question(String t){return "Конечно! Что именно хочешь узнать про "+name(t)+"? Могу рассказать основы, историю, интересные факты или ответить на конкретный вопрос.";}
 private String name(String t){switch(t){case "czech":return "Чехию";case "space":return "космос";case "ai":return "искусственный интеллект";case "computer":return "компьютеры";case "history":return "историю";case "ocean":return "океан";case "biology":return "биологию";case "energy":return "энергию";default:return t;}}
 private String topic(String q){if(isCzech(q))return "czech";if(has(q,"космос","планет","галактик","звезд","астроном"))return "space";if(has(q,"нейросет","машинное обучение","искусственный интеллект"," ии "))return "ai";if(has(q,"компьютер","процессор","программ","интернет","java","python"))return "computer";if(has(q,"истори","рим","египет","средневек"))return "history";if(has(q,"океан","море","акул","кит"))return "ocean";if(has(q,"животн","собак","кошка","биолог"))return "biology";if(has(q,"энерг","электричеств","физик"))return "energy";return null;}
 private String quick(String q){if(q.contains("сколько дней")&&q.contains("недел"))return "В одной неделе 7 дней.";if(q.contains("сколько минут")&&q.contains("час"))return "В одном часе 60 минут.";if(q.contains("сколько секунд")&&q.contains("минут"))return "В одной минуте 60 секунд.";if(has(q,"столица чехии","столица чех"))return "Столица Чехии — Прага.";if(q.contains("столица франции"))return "Столица Франции — Париж.";if(q.contains("сколько планет"))return "В Солнечной системе 8 планет.";if(q.contains("самая большая планета"))return "Самая большая планета Солнечной системы — Юпитер.";return null;}
 private boolean english(String s){int a=0,b=0;for(char c:s.toCharArray()){if(c>='a'&&c<='z'||c>='A'&&c<='Z')a++;if(c>='а'&&c<='я'||c>='А'&&c<='Я')b++;}return a>b;}
 private Double calc(String q){String x=q.replace("сколько будет","").replace("посчитай","").replace("вычисли","").replace("чему равно","").replace("корень квадратный из","корень из").trim();if(x.contains("="))x=x.substring(0,x.indexOf("=")).trim();x=x.replace("корень из","sqrt(").replace("√","sqrt(");if(x.startsWith("sqrt(")&&!x.endsWith(")"))x+=")";x=x.replace('×','*').replace('·','*').replace('÷','/').replace(',','.');if(!x.matches("[0-9+\\-*/^()., %a-z]+"))return null;try{Parser p=new Parser(x);double v=p.parse();return Double.isNaN(v)||Double.isInfinite(v)?null:v;}catch(Exception e){return null;}}
 private String fmt(double v){if(Math.abs(v-Math.rint(v))<1e-9)return String.valueOf((long)Math.rint(v));return new DecimalFormat("0.########").format(v);}
 private static class Parser{final String s;int pos=-1,ch;Parser(String s){this.s=s;next();}void next(){ch=++pos<s.length()?s.charAt(pos):-1;}boolean eat(int c){while(ch==' ')next();if(ch==c){next();return true;}return false;}double parse(){double x=expr();while(ch==' ')next();if(ch!=-1)throw new IllegalArgumentException();return x;}double expr(){double x=term();for(;;){if(eat('+'))x+=term();else if(eat('-'))x-=term();else return x;}}double term(){double x=power();for(;;){if(eat('*'))x*=power();else if(eat('/')){double d=power();if(d==0)throw new ArithmeticException();x/=d;}else if(eat('%'))x%=power();else return x;}}double power(){double x=factor();if(eat('^'))x=Math.pow(x,power());return x;}double factor(){while(ch==' ')next();if(eat('+'))return factor();if(eat('-'))return -factor();if(s.startsWith("sqrt",pos)){pos+=3;next();if(!eat('('))throw new IllegalArgumentException();double v=expr();if(!eat(')')||v<0)throw new IllegalArgumentException();return Math.sqrt(v);}int st=pos;if(eat('(')){double v=expr();if(!eat(')'))throw new IllegalArgumentException();return v;}while((ch>='0'&&ch<='9')||ch=='.')next();if(st==pos)throw new IllegalArgumentException();return Double.parseDouble(s.substring(st,pos));}}
}
