package com.jellyai.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import java.util.Locale;
import java.util.Random;

/**
 * Fully local procedural artwork generator.
 * This is a deterministic graphics engine, not a trained text-to-image neural network.
 */
public final class JellyArtGenerator {
    private static final int W = 768, H = 768;
    private JellyArtGenerator() {}

    public static Bitmap generate(String prompt) {
        String q = prompt == null ? "" : prompt.toLowerCase(Locale.ROOT);
        Random random = new Random(q.hashCode());
        Bitmap bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        boolean night = has(q, "ноч", "звезд", "космос", "луна", "night", "space", "stars", "moon");
        boolean sea = has(q, "море", "океан", "пляж", "волна", "sea", "ocean", "beach", "wave");
        boolean city = has(q, "город", "улиц", "здан", "небоскреб", "city", "street", "building", "skyscraper");
        boolean cat = has(q, "кот", "кошка", "котен", "cat", "kitten");
        boolean forest = has(q, "лес", "дерев", "forest", "tree", "wood");
        boolean warm = has(q, "закат", "рассвет", "sunset", "sunrise", "тепл");

        int top = night ? Color.rgb(10, 14, 42) : warm ? Color.rgb(255, 151, 105) : Color.rgb(83, 163, 225);
        int bottom = night ? Color.rgb(38, 42, 91) : warm ? Color.rgb(255, 205, 143) : Color.rgb(207, 231, 245);
        p.setShader(new LinearGradient(0, 0, 0, H, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p); p.setShader(null);

        if (night) {
            p.setColor(Color.WHITE);
            for (int i=0;i<150;i++) {
                float x=random.nextInt(W), y=random.nextInt(520), r=0.8f+random.nextFloat()*2.2f;
                p.setAlpha(100+random.nextInt(156)); c.drawCircle(x,y,r,p);
            }
            p.setAlpha(255);
            p.setColor(Color.rgb(246,239,205)); c.drawCircle(570,150,62,p);
            p.setColor(top); c.drawCircle(595,128,57,p);
        } else {
            p.setColor(warm ? Color.rgb(255,232,174) : Color.rgb(255,244,190));
            c.drawCircle(585,155,72,p);
            // soft sun halo
            p.setColor(0x22FFFFFF); c.drawCircle(585,155,105,p);
        }

        // Clouds
        if (!night) {
            p.setColor(0xBFFFFFFF);
            for (int i=0;i<4;i++) {
                float x=70+i*205, y=190+(i%2)*62;
                c.drawCircle(x,y,27,p); c.drawCircle(x+28,y-13,35,p); c.drawCircle(x+62,y,25,p);
                c.drawRoundRect(x-5,y-4,x+70,y+20,15,15,p);
            }
        }

        if (sea) drawSea(c,p,random,night);
        else if (city) drawCity(c,p,random,night);
        else if (forest) drawForest(c,p,random,night);
        else drawMountains(c,p,random,night);

        if (cat) drawCat(c,p);
        // subtle foreground frame and grain-like speckles
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(0x33FFFFFF);
        c.drawRoundRect(12,12,W-12,H-12,22,22,p); p.setStyle(Paint.Style.FILL);
        return bitmap;
    }

    public static Bitmap generateFrame(String prompt,int frame) {
        Bitmap bitmap=generate(prompt);
        Canvas canvas=new Canvas(bitmap);
        Paint motion=new Paint(Paint.ANTI_ALIAS_FLAG);
        String q=prompt==null?"":prompt.toLowerCase(Locale.ROOT);
        Random random=new Random(q.hashCode()+frame*7919L);
        if(has(q,"море","океан","пляж","sea","ocean","beach","волна")) {
            motion.setColor(0x66FFFFFF);motion.setStrokeWidth(2.2f);
            for(int i=0;i<24;i++){
                float y=420+i*13+(float)Math.sin((frame+i)*0.28)*5;
                float x=(i*67+frame*9)%850-40;
                canvas.drawLine(x,y,x+38+(i%5)*12,y+(float)Math.sin(frame*.3+i)*2,motion);
            }
        } else if(has(q,"космос","звезд","ноч","space","star","night")) {
            motion.setColor(Color.WHITE);
            for(int i=0;i<70;i++){
                float x=(i*97)%W,y=(i*53)%500;
                motion.setAlpha(70+(int)(Math.abs(Math.sin(frame*.35+i))*185));
                canvas.drawCircle(x,y,1+(i%3),motion);
            }
        } else {
            // Moving atmospheric particles and subtle parallax-like highlights.
            motion.setColor(0x55FFFFFF);
            for(int i=0;i<34;i++){
                float x=(i*113+frame*(2+i%4))%820-25;
                float y=(i*71+frame*(1+i%3))%650;
                canvas.drawCircle(x,y,1.2f+(i%3),motion);
            }
            motion.setColor(0x22FFFFFF);
            canvas.drawRect(0,0,W,H,motion);
        }
        return bitmap;
    }

    private static void drawMountains(Canvas c, Paint p, Random r, boolean night) {
        p.setColor(night?0xFF20284C:0xFF7895A8);
        Path a=new Path();a.moveTo(0,520);a.lineTo(180,270);a.lineTo(330,510);a.lineTo(480,290);a.lineTo(768,550);a.lineTo(768,768);a.lineTo(0,768);a.close();c.drawPath(a,p);
        p.setColor(night?0xFF111B39:0xFF526F82);
        Path b=new Path();b.moveTo(0,610);b.lineTo(230,390);b.lineTo(390,590);b.lineTo(575,360);b.lineTo(768,610);b.lineTo(768,768);b.lineTo(0,768);b.close();c.drawPath(b,p);
        p.setColor(night?0xFF101D32:0xFF345D50);
        c.drawOval(-100,590,880,900,p);
        p.setColor(night?0xFF172A3C:0xFF254B40);
        for(int i=0;i<22;i++){float x=r.nextInt(W), y=630+r.nextInt(130);c.drawCircle(x,y,8+r.nextInt(17),p);}
    }

    private static void drawSea(Canvas c, Paint p, Random r, boolean night) {
        int sea=night?0xFF172E55:0xFF2688B4;
        p.setShader(new LinearGradient(0,390,0,H,night?0xFF26365F:0xFF3AB6C5,sea,Shader.TileMode.CLAMP));
        c.drawRect(0,390,W,H,p);p.setShader(null);
        p.setColor(0x55FFFFFF);
        for(int i=0;i<38;i++){float y=420+i*9, x=r.nextInt(W);p.setStrokeWidth(1+r.nextInt(3));c.drawLine(x,y,x+35+r.nextInt(100),y,p);}
        p.setColor(0xFFFFD18B);c.drawOval(-100,650,870,880,p);
        p.setColor(0xFFFFE3AF);c.drawOval(440,650,650,690,p);
    }

    private static void drawCity(Canvas c, Paint p, Random r, boolean night) {
        int ground=night?0xFF11182C:0xFF596B78;
        p.setColor(ground);c.drawRect(0,590,W,H,p);
        for(int x=-10;x<W;x+=68){
            int h=130+r.nextInt(250);p.setColor(night?0xFF18243D:0xFF536B7D);
            c.drawRect(x,590-h,x+58,590,p);
            p.setColor(night?0xFFFFD77A:0xFFB8D5E4);
            for(int yy=610-h;yy<570;yy+=30)for(int xx=x+12;xx<x+52;xx+=22)
                if(r.nextBoolean())c.drawRect(xx,yy,xx+9,yy+13,p);
        }
        p.setColor(night?0xFF080D1C:0xFF394B59);
        Path road=new Path();road.moveTo(280,590);road.lineTo(480,590);road.lineTo(760,768);road.lineTo(0,768);road.close();c.drawPath(road,p);
        p.setColor(0xFFFFD77A);p.setStrokeWidth(5);c.drawLine(380,620,380,768,p);
    }

    private static void drawForest(Canvas c, Paint p, Random r, boolean night) {
        p.setColor(night?0xFF102C2B:0xFF4D8A61);c.drawRect(0,470,W,H,p);
        for(int i=0;i<24;i++){
            float x=r.nextInt(W), y=360+r.nextInt(250), size=45+r.nextInt(55);
            p.setColor(0xFF604B3D);c.drawRect(x-8,y,x+8,y+170,p);
            p.setColor(night?0xFF17483E:0xFF286B48);c.drawCircle(x,y,size,p);
            p.setColor(night?0xFF1F5A47:0xFF3E8955);c.drawCircle(x-20,y-15,size*.55f,p);
        }
    }

    private static void drawCat(Canvas c, Paint p) {
        // A simple original stylized cat portrait layered over the generated scene.
        p.setColor(0xFF292B36);
        Path ears=new Path();ears.moveTo(245,490);ears.lineTo(270,390);ears.lineTo(350,455);ears.lineTo(430,390);ears.lineTo(475,495);ears.close();c.drawPath(ears,p);
        p.setColor(0xFFE6A66F);c.drawCircle(360,520,112,p);
        p.setColor(0xFF292B36);
        Path left=new Path();left.moveTo(260,475);left.lineTo(275,410);left.lineTo(325,465);left.close();c.drawPath(left,p);
        Path right=new Path();right.moveTo(395,465);right.lineTo(445,410);right.lineTo(460,475);right.close();c.drawPath(right,p);
        p.setColor(Color.WHITE);c.drawOval(300,485,345,530,p);c.drawOval(375,485,420,530,p);
        p.setColor(0xFF263D35);c.drawCircle(326,508,11,p);c.drawCircle(398,508,11,p);
        p.setColor(0xFF33252A);c.drawCircle(362,550,10,p);
        p.setStrokeWidth(3);c.drawLine(362,558,362,575,p);c.drawLine(362,575,345,585,p);c.drawLine(362,575,379,585,p);
        p.setColor(0xFF49333A);p.setStrokeWidth(2);
        c.drawLine(270,545,330,555,p);c.drawLine(270,570,330,565,p);c.drawLine(394,555,454,545,p);c.drawLine(394,565,454,570,p);
    }

    private static boolean has(String q, String... words) {
        for(String word:words) if(q.contains(word)) return true;
        return false;
    }
}
