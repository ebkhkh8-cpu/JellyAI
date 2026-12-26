package com.jellyai.app;

import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Small Java implementation of the ByteLevel BPE tokenizer exported by tokenizers. */
final class ByteLevelBpeTokenizer {
    private final Map<String,Integer> vocab=new HashMap<>();
    private final String[] idToToken;
    private final Map<String,Integer> ranks=new HashMap<>();
    private final Map<Integer,Integer> byteToCodepoint=new HashMap<>();
    private final Map<Integer,Integer> codepointToByte=new HashMap<>();
    private final Map<String,Integer> special=new HashMap<>();
    private final int unkId;

    ByteLevelBpeTokenizer(String json)throws Exception{
        JSONObject root=new JSONObject(json);
        JSONObject model=root.getJSONObject("model");
        JSONObject v=model.getJSONObject("vocab");
        idToToken=new String[v.length()];
        Iterator<String> keys=v.keys();
        while(keys.hasNext()){
            String token=keys.next();int id=v.getInt(token);
            vocab.put(token,id);if(id>=0&&id<idToToken.length)idToToken[id]=token;
        }
        JSONArray merges=model.optJSONArray("merges");
        if(merges!=null)for(int i=0;i<merges.length();i++){
            Object item=merges.get(i);String pair;
            if(item instanceof JSONArray){JSONArray a=(JSONArray)item;pair=a.getString(0)+" "+a.getString(1);}
            else pair=String.valueOf(item);
            ranks.put(pair,i);
        }
        JSONArray added=root.optJSONArray("added_tokens");
        if(added!=null)for(int i=0;i<added.length();i++){
            JSONObject a=added.getJSONObject(i);
            if(a.optBoolean("special",false)){String content=a.getString("content");if(content.equals("<|pad|>")||content.equals("<|unk|>")||content.equals("<|user|>")||content.equals("<|assistant|>")||content.equals("<|end|>"))special.put(content,a.getInt("id"));}
        }
        buildByteAlphabet();
        for(int b=0;b<256;b++){
            int cp=byteToCodepoint.get(b);
            if(!vocab.containsKey(new String(Character.toChars(cp))))
                throw new IllegalArgumentException("Tokenizer vocabulary is missing ByteLevel byte "+b);
        }
        for(int id=0;id<idToToken.length;id++)if(idToToken[id]==null)
            throw new IllegalArgumentException("Tokenizer vocabulary has a missing token id "+id);
        Integer u=vocab.get("<|unk|>");if(u==null)throw new IllegalArgumentException("Tokenizer is missing <|unk|>");unkId=u;
        validateRoundTrips();
    }

    private void validateRoundTrips(){
        String[] samples={
            "Пожалуйста, объясни, почему текст не должен менять порядок букв.",
            "Съешь ещё этих мягких французских булок, да выпей чаю.",
            "Привет, JellyAI! 123 — тест 🙂",
            "Первая строка\\nВторая строка — русский и English."
        };
        for(String sample:samples){
            String expected=Normalizer.normalize(sample,Normalizer.Form.NFKC);
            String actual=decode(toList(encode(sample)));
            if(!expected.equals(actual))
                throw new IllegalArgumentException("ByteLevel tokenizer round-trip mismatch: "+sample);
        }
    }
    private List<Integer> toList(int[] ids){
        ArrayList<Integer> result=new ArrayList<>(ids.length);
        for(int id:ids)result.add(id);
        return result;
    }

    private void buildByteAlphabet(){
        List<Integer> bytes=new ArrayList<>();
        for(int i=33;i<=126;i++)bytes.add(i);
        for(int i=161;i<=172;i++)bytes.add(i);
        for(int i=174;i<=255;i++)bytes.add(i);
        Set<Integer> used=new HashSet<>(bytes);int extra=0;
        for(int b=0;b<256;b++){
            int cp=used.contains(b)?b:256+extra++;
            byteToCodepoint.put(b,cp);codepointToByte.put(cp,b);
        }
    }

    int[] encode(String input){
        String text=Normalizer.normalize(input==null?"":input,Normalizer.Form.NFKC);
        ArrayList<Integer> out=new ArrayList<>();
        int pos=0;
        while(pos<text.length()){
            String found=null;int foundAt=-1;
            for(String token:special.keySet()){
                int at=text.indexOf(token,pos);
                if(at>=0&&(foundAt<0||at<foundAt)){found=token;foundAt=at;}
            }
            if(foundAt<0){encodePlain(text.substring(pos),out);break;}
            if(foundAt>pos)encodePlain(text.substring(pos,foundAt),out);
            out.add(special.get(found));pos=foundAt+found.length();
        }
        int[] ids=new int[out.size()];for(int i=0;i<ids.length;i++)ids[i]=out.get(i);return ids;
    }

    private void encodePlain(String text,List<Integer> out){
        // Match the GPT-2/ByteLevel pre-tokenizer used by the Rust tokenizer.
        // The previous simplified pattern split Cyrillic, punctuation and digit runs
        // differently, producing different BPE IDs for the same text.
        String ws="[\\p{Z}\\t\\n\\u000B\\f\\r\\u0085]";
        String nonWs="[^\\p{Z}\\t\\n\\u000B\\f\\r\\u0085]";
        Pattern pattern=Pattern.compile("(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\\r\\n\\p{L}\\p{N}]?\\p{L}+|\\p{N}{1,3}| ?[^\\p{Z}\\t\\n\\u000B\\f\\r\\u0085\\p{L}\\p{N}]+[\\r\\n]*|"+ws+"*[\\r\\n]+|"+ws+"+(?!"+nonWs+")|"+ws+"+");
        Matcher matcher=pattern.matcher(text);
        int cursor=0;
        while(matcher.find()){
            if(matcher.start()!=cursor)throw new IllegalStateException("ByteLevel pre-tokenizer could not cover input at "+cursor);
            cursor=matcher.end();
            byte[] bytes=matcher.group().getBytes(StandardCharsets.UTF_8);
            ArrayList<String> pieces=new ArrayList<>();
            for(byte value:bytes)pieces.add(new String(Character.toChars(byteToCodepoint.get(value&255))));
            while(pieces.size()>1){
                int best=Integer.MAX_VALUE,bestAt=-1;
                for(int i=0;i<pieces.size()-1;i++){
                    Integer rank=ranks.get(pieces.get(i)+" "+pieces.get(i+1));
                    if(rank!=null&&rank<best){best=rank;bestAt=i;}
                }
                if(bestAt<0)break;
                pieces.set(bestAt,pieces.get(bestAt)+pieces.get(bestAt+1));pieces.remove(bestAt+1);
            }
            for(String piece:pieces){Integer id=vocab.get(piece);if(id==null)throw new IllegalStateException("ByteLevel token missing from vocabulary: "+piece);out.add(id);}
        }
        if(cursor!=text.length())throw new IllegalStateException("ByteLevel pre-tokenizer left trailing input at "+cursor);
    }

    String decode(List<Integer> ids){
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        for(int id:ids){
            if(id<0||id>=idToToken.length)continue;
            String token=idToToken[id];if(token==null||token.startsWith("<|"))continue;
            token.codePoints().forEach(cp->{Integer b=codepointToByte.get(cp);if(b==null)throw new IllegalStateException("Invalid ByteLevel code point U+"+Integer.toHexString(cp));bytes.write(b);});
        }
        return new String(bytes.toByteArray(),StandardCharsets.UTF_8);
    }

    boolean isNonTextToken(int id){
        if(id<0||id>=idToToken.length)return true;
        String token=idToToken[id];
        return token==null||(token.startsWith("<|")&&!token.equals("<|end|>"));
    }
    int endId(){Integer id=special.get("<|end|>");return id==null?4:id;}
    int padId(){Integer id=special.get("<|pad|>");return id==null?0:id;}
    int userId(){Integer id=special.get("<|user|>");return id==null?2:id;}
    int assistantId(){Integer id=special.get("<|assistant|>");return id==null?3:id;}
}
