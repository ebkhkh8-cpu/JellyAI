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

    public static Bitmap generate(String prompt) { return render(prompt, 0); }

    private static Bitmap render(String prompt, int frame) {
        String q = prompt == null ? "" : prompt.toLowerCase(Locale.ROOT).replace('ё','е');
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
        boolean flag = has(q, "флаг", "flag", "знамя", "banner");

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

        if (flag) drawFlag(c,p,q,frame);
        else if (sea) drawSea(c,p,random,night);
        else if (city) drawCity(c,p,random,night);
        else if (forest) drawForest(c,p,random,night);
        else if (cat || has(q,"машин","автомобил","car","vehicle","дом","хижин","house","cabin","цвет","роза","flower","rose","ракета","rocket","планет","сатурн","planet","saturn","собак","пёс","пес","dog","puppy")) {
            p.setColor(night?0xFF101A35:0xFFB7D9E8); c.drawRect(0,500,W,H,p);
        } else drawMountains(c,p,random,night);

        if (cat) drawCat(c,p);
        if (has(q,"машин","автомобил","car","vehicle")) drawCar(c,p,night);
        if (has(q,"дом","хижин","house","cabin")) drawHouse(c,p,night);
        if (has(q,"цвет","роза","flower","rose")) drawFlower(c,p,random);
        if (has(q,"ракета","rocket","космический корабль")) drawRocket(c,p);
        if (has(q,"планет","сатурн","planet","saturn")) drawPlanet(c,p);
        if (has(q,"собак","пёс","пес","dog","puppy")) drawDog(c,p,random);
        drawPixelTexture(c,p,random,night);
        // subtle foreground frame and grain-like speckles
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(0x33FFFFFF);
        c.drawRoundRect(12,12,W-12,H-12,22,22,p); p.setStyle(Paint.Style.FILL);
        return bitmap;
    }

    public static Bitmap generateFrame(String prompt,int frame) {
        Bitmap bitmap=render(prompt,frame);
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

    private static void drawFlag(Canvas c, Paint p, String q, int frame) {
        c.save();
        p.setColor(0xFF777D83); p.setStrokeWidth(13); c.drawLine(150,145,150,690,p);
        p.setColor(0xFFFFD36A); c.drawCircle(150,137,12,p);
        Path cloth=new Path(); cloth.moveTo(158,170); cloth.cubicTo(300,150,520,195,650,175); cloth.lineTo(650,520); cloth.cubicTo(500,545,300,500,158,525); cloth.close();
        boolean uk=has(q,"британ","великобрит","англи","united kingdom","britain","uk");
        boolean usa=has(q,"сша","америк","соединенн штат","usa","united states");
        boolean czech=has(q,"чех","czech"); boolean ua=has(q,"украин","ukraine"); boolean ru=has(q,"росси","russian");
        p.setColor(Color.WHITE); c.drawPath(cloth,p);
        if(uk){
            p.setColor(0xFF17336B); c.drawPath(cloth,p);
            p.setColor(Color.WHITE); p.setStrokeWidth(58); c.drawLine(175,190,625,500,p); c.drawLine(625,190,175,500,p);
            p.setColor(0xFFC8102E); p.setStrokeWidth(23); c.drawLine(175,190,625,500,p); c.drawLine(625,190,175,500,p);
            p.setColor(Color.WHITE); c.drawRect(158,300,650,395,p); c.drawLine(365,165,365,530,p);
            p.setColor(0xFFC8102E); c.drawRect(158,326,650,370,p); p.setStrokeWidth(48); c.drawLine(365,165,365,530,p);
        } else if(usa){
            p.setColor(0xFFB22234); c.drawPath(cloth,p);
            for(int i=0;i<7;i++){p.setColor(Color.WHITE);float y=180+i*48;c.drawRect(160,y,650,y+24,p);}
            p.setColor(0xFF3C3B6E); c.drawRect(158,170,380,340,p);
            p.setColor(Color.WHITE); for(int y=0;y<5;y++)for(int x=0;x<6;x++)c.drawCircle(178+x*32+(y%2)*10,188+y*34,5,p);
        } else if(czech){
            p.setColor(Color.WHITE); c.drawRect(158,170,650,350,p); p.setColor(0xFFD7141A); c.drawRect(158,350,650,525,p);
            p.setColor(0xFF11457E); Path tri=new Path();tri.moveTo(158,170);tri.lineTo(365,347);tri.lineTo(158,525);tri.close();c.drawPath(tri,p);
        } else if(ua){
            p.setColor(0xFF0057B7); c.drawRect(158,170,650,348,p); p.setColor(0xFFFFD700); c.drawRect(158,348,650,525,p);
        } else if(ru){
            p.setColor(Color.WHITE); c.drawRect(158,170,650,288,p); p.setColor(0xFF0039A6); c.drawRect(158,288,650,406,p); p.setColor(0xFFD52B1E); c.drawRect(158,406,650,525,p);
        } else {
            p.setColor(0xFF2463A6); c.drawPath(cloth,p); p.setColor(Color.WHITE); p.setTextSize(34); p.setTextAlign(Paint.Align.CENTER); c.drawText("FLAG",405,365,p);
        }
        p.setColor(0x22000000); p.setStrokeWidth(4);
        for(int i=0;i<8;i++){float x=190+i*58+(float)Math.sin((frame+i)*0.22)*8;c.drawLine(x,180,x-10,515,p);}
        p.setColor(0x22FFFFFF); p.setStrokeWidth(12);
        for(int i=0;i<7;i++){float x=205+i*65+(float)Math.sin((frame+i)*0.22)*8;c.drawLine(x,180,x-8,510,p);}
        c.restore();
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

    private static void drawCar(Canvas c,Paint p,boolean night){
        p.setColor(0x55000000);c.drawOval(175,625,625,710,p);
        p.setColor(night?0xFF9B2736:0xFFB52F3D);
        Path body=new Path();body.moveTo(175,610);body.quadTo(190,555,270,545);body.lineTo(330,485);body.quadTo(370,465,430,490);body.lineTo(500,550);body.quadTo(585,560,610,610);body.lineTo(600,650);body.lineTo(195,650);body.close();c.drawPath(body,p);
        p.setColor(0xFF9CC5D8);Path glass=new Path();glass.moveTo(292,542);glass.lineTo(345,495);glass.quadTo(380,485,415,500);glass.lineTo(460,545);glass.close();c.drawPath(glass,p);
        p.setColor(0xFF20232A);c.drawCircle(270,645,43,p);c.drawCircle(520,645,43,p);
        p.setColor(0xFFB7B9BC);c.drawCircle(270,645,19,p);c.drawCircle(520,645,19,p);
        p.setColor(0xFFFFE6A0);c.drawRoundRect(570,590,610,610,8,8,p);
    }

    private static void drawHouse(Canvas c,Paint p,boolean night){
        p.setColor(0xFFB9A18A);c.drawRect(210,390,565,690,p);
        p.setColor(0xFF704B43);Path roof=new Path();roof.moveTo(170,410);roof.lineTo(385,245);roof.lineTo(610,410);roof.close();c.drawPath(roof,p);
        p.setColor(night?0xFFFFD98A:0xFF9BC8DA);c.drawRect(255,455,350,555,p);c.drawRect(425,455,520,555,p);
        p.setColor(0xFF5C382D);c.drawRect(350,550,430,690,p);
        p.setColor(0xFF3D312C);c.drawCircle(412,620,5,p);
        p.setColor(0xFF496B4B);c.drawOval(100,650,650,830,p);
    }

    private static void drawFlower(Canvas c,Paint p,Random r){
        float x=385,y=440;
        p.setColor(0xFF34764B);p.setStrokeWidth(13);c.drawLine(x,y+30,x+10,740,p);
        p.setColor(0xFF438B50);c.drawOval(x-95,570,x+5,625,p);c.drawOval(x+5,635,x+100,690,p);
        int[] petals={0xFFE95F85,0xFFF18CA6,0xFFD94C73,0xFFFFB0B9};
        for(int i=0;i<12;i++){double a=i*Math.PI/6;p.setColor(petals[i%petals.length]);float px=x+(float)Math.cos(a)*57,py=y+(float)Math.sin(a)*57;c.drawCircle(px,py,36,p);}
        p.setColor(0xFFFFD45B);c.drawCircle(x,y,38,p);
        p.setColor(0x55332211);for(int i=0;i<120;i++)c.drawCircle(x+r.nextInt(55)-27,y+r.nextInt(55)-27,1.3f,p);
    }

    private static void drawRocket(Canvas c,Paint p){
        p.setColor(0xFFE8E8E8);c.save();c.rotate(-24,385,390);
        c.drawRoundRect(325,230,445,555,58,58,p);
        p.setColor(0xFFB53D42);Path nose=new Path();nose.moveTo(325,270);nose.quadTo(385,110,445,270);nose.close();c.drawPath(nose,p);
        p.setColor(0xFF527D9A);c.drawCircle(385,360,37,p);
        p.setColor(0xFFB53D42);Path fin=new Path();fin.moveTo(330,470);fin.lineTo(245,570);fin.lineTo(330,545);fin.close();c.drawPath(fin,p);
        Path fin2=new Path();fin2.moveTo(440,470);fin2.lineTo(525,570);fin2.lineTo(440,545);fin2.close();c.drawPath(fin2,p);
        p.setColor(0xFFFFA33B);Path flame=new Path();flame.moveTo(345,545);flame.quadTo(385,700,425,545);flame.close();c.drawPath(flame,p);c.restore();
    }

    private static void drawPlanet(Canvas c,Paint p){
        p.setColor(0xFF9C79C8);c.drawCircle(385,380,155,p);
        p.setColor(0x5599D8F2);c.drawOval(165,330,605,435,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(24);p.setColor(0xFFD5B77D);c.drawOval(155,320,615,450,p);p.setStyle(Paint.Style.FILL);
        p.setColor(0x4470A5D0);c.drawCircle(330,320,58,p);c.drawCircle(440,430,43,p);
    }

    private static void drawDog(Canvas c,Paint p,Random r){
        p.setColor(0xFF9A6A45);c.drawOval(250,420,520,675,p);
        p.setColor(0xFF765039);c.drawOval(220,390,300,560,p);c.drawOval(470,390,550,560,p);
        p.setColor(0xFFB98257);c.drawCircle(385,430,135,p);
        p.setColor(0xFF2A2523);c.drawCircle(340,420,13,p);c.drawCircle(430,420,13,p);
        p.setColor(0xFF332522);c.drawOval(365,470,405,500,p);
        p.setColor(0xFF604338);c.drawArc(350,475,420,545,15,150,false,p);
        p.setColor(0xFFB98257);for(int i=0;i<50;i++)c.drawCircle(280+r.nextInt(210),360+r.nextInt(210),1.2f,p);
    }

    private static void drawPixelTexture(Canvas c,Paint p,Random r,boolean night){
        // Fine raster grain and tiny highlights make flat regions less synthetic.
        for(int i=0;i<2600;i++){
            int x=r.nextInt(W),y=r.nextInt(H);
            int alpha=night?8+r.nextInt(18):5+r.nextInt(16);
            p.setColor((alpha<<24)|(r.nextBoolean()?0xFFFFFF:0x000000));
            c.drawPoint(x,y,p);
        }
        p.setColor(0x18FFFFFF);p.setStrokeWidth(1);
        for(int i=0;i<90;i++){int x=r.nextInt(W),y=r.nextInt(H);c.drawLine(x,y,x+8+r.nextInt(28),y,p);}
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
