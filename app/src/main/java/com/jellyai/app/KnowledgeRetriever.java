package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lightweight retrieval over the locally cached Wikipedia summaries. */
final class KnowledgeRetriever {
    private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{N}]{3,}");
    private static final String[] STOP={
        "что","это","как","где","когда","почему","зачем","кто","какой","какая","какие",
        "мне","тебе","его","ее","они","мы","вы","или","для","при","про","над","под",
        "the","and","for","with","from","that","this","what","when","where","why"
    };
    private static final String[] ENDINGS={
        "иями","ями","ами","ого","ему","ыми","ими","ать","ять","ение","ения","ению",
        "ого","его","ому","ему","ыми","ими","ов","ев","ей","ам","ям","ах","ях",
        "ой","ый","ий","ая","яя","ое","ее","ую","юю","ы","и","а","я","е","у","ю"
    };
    private KnowledgeRetriever(){}

    static String retrieve(Context context,String query){
        if(context==null||query==null||query.trim().isEmpty())return "";
        Set<String> terms=terms(query);
        if(terms.isEmpty())return "";
        SharedPreferences prefs=context.getApplicationContext().getSharedPreferences("jelly_knowledge",Context.MODE_PRIVATE);
        ArrayList<ScoredPage> matches=new ArrayList<>();
        for(Map.Entry<String,?> entry:prefs.getAll().entrySet()){
            String key=entry.getKey();
            if(!key.startsWith("wiki_")||!(entry.getValue() instanceof String))continue;
            String body=((String)entry.getValue()).trim();
            if(body.length()<80)continue;
            String title=key.substring(5).replace('_',' ').toLowerCase(Locale.ROOT);
            Set<String> titleTerms=terms(title);
            Set<String> bodyTerms=terms(body);
            int score=0;
            for(String term:terms){
                if(titleTerms.contains(term))score+=5;
                if(bodyTerms.contains(term))score+=2;
            }
            if(score>0)matches.add(new ScoredPage(title,body,score));
        }
        matches.sort((a,b)->Integer.compare(b.score,a.score));
        if(matches.isEmpty())return "";
        StringBuilder out=new StringBuilder();
        int count=0;
        for(ScoredPage page:matches){
            if(count>=2||page.score<2)break;
            if(out.length()>0)out.append("\n\n");
            String excerpt=page.body.replaceAll("\\s+"," ").trim();
            if(excerpt.length()>520)excerpt=excerpt.substring(0,520).replaceAll("\\s+\\S*$","")+"…";
            out.append("Тема: ").append(page.title).append("\n").append(excerpt);
            count++;
        }
        return out.toString();
    }

    private static Set<String> terms(String text){
        HashSet<String> result=new HashSet<>();
        Matcher matcher=WORD.matcher(text.toLowerCase(Locale.ROOT).replace('ё','е'));
        while(matcher.find()){
            String word=matcher.group();
            if(isStop(word))continue;
            result.add(stem(word));
        }
        return result;
    }
    private static String stem(String word){
        for(String ending:ENDINGS){
            if(word.length()-ending.length()>=4&&word.endsWith(ending))
                return word.substring(0,word.length()-ending.length());
        }
        return word;
    }
    private static boolean isStop(String word){
        for(String stop:STOP)if(stop.equals(word))return true;
        return false;
    }
    private static final class ScoredPage{
        final String title,body;final int score;
        ScoredPage(String title,String body,int score){this.title=title;this.body=body;this.score=score;}
    }
}
