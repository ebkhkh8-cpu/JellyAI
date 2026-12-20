package com.jellyai.app;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Safe deterministic arithmetic for simple user-entered expressions. */
public final class SeaArithmetic {
    private static final Pattern CANDIDATE = Pattern.compile("(?i)^(?:сколько\\s+будет\\s+|посчитай\\s+|вычисли\\s+)?([0-9\\s()+\\-*/.,]+)(?:\\s*[=?])?$");
    private SeaArithmetic() {}

    public static String tryAnswer(String input) {
        if (input == null) return null;
        String s=input.trim().replace('×','*').replace('÷','/').replace('−','-');
        Matcher m=CANDIDATE.matcher(s);
        if(!m.matches()) return null;
        String expr=m.group(1).replace(" ","").replace(',','.');
        if(expr.isEmpty() || !expr.matches("[0-9.+*/()\\-]+")) return null;
        try {
            Parser p=new Parser(expr);
            BigDecimal result=p.expression();
            if(!p.atEnd()) return null;
            String value=result.stripTrailingZeros().toPlainString();
            if(value.length()>80) return null;
            return value;
        } catch (RuntimeException ex) { return null; }
    }

    private static final class Parser {
        final String s; int i=0;
        Parser(String s){this.s=s;}
        boolean atEnd(){return i==s.length();}
        boolean eat(char c){if(i<s.length()&&s.charAt(i)==c){i++;return true;}return false;}
        BigDecimal expression(){
            BigDecimal v=term();
            while(true){if(eat('+'))v=v.add(term());else if(eat('-'))v=v.subtract(term());else return v;}
        }
        BigDecimal term(){
            BigDecimal v=factor();
            while(true){
                if(eat('*'))v=v.multiply(factor());
                else if(eat('/')){BigDecimal d=factor();if(d.signum()==0)throw new ArithmeticException();v=v.divide(d,MathContext.DECIMAL64);}
                else return v;
            }
        }
        BigDecimal factor(){
            if(eat('+'))return factor();
            if(eat('-'))return factor().negate();
            if(eat('(')){BigDecimal v=expression();if(!eat(')'))throw new IllegalArgumentException();return v;}
            int start=i;boolean dot=false;
            while(i<s.length()){
                char c=s.charAt(i);
                if(c>='0'&&c<='9'){i++;continue;}
                if(c=='.'&&!dot){dot=true;i++;continue;}
                break;
            }
            if(start==i)throw new IllegalArgumentException();
            return new BigDecimal(s.substring(start,i));
        }
    }
}