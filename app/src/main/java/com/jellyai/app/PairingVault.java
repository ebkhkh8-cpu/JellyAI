package com.jellyai.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Encrypted, app-private pairing material. The code is a random bearer secret, not an encryption algorithm. */
public final class PairingVault {
    private static final String com.jellyai.app.pairing.aes="ALIAS";
    private static final String FILE=".pairing-v1";
    private static final String PREFIX="PAIR1-";
    private PairingVault(){}
    private static SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return ((KeyStore.SecretKeyEntry)ks.getEntry(ALIAS,null)).getSecretKey();
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());
        return kg.generateKey();
    }
    private static String[] read(Context c) throws Exception {
        File f=new File(c.getFilesDir(),FILE);if(!f.exists())return new String[]{"",""};
        byte[] all=readAll(new FileInputStream(f));if(all.length<13)throw new SecurityException("Invalid vault");
        byte[] iv=java.util.Arrays.copyOfRange(all,0,12), enc=java.util.Arrays.copyOfRange(all,12,all.length);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,iv));
        String raw=new String(cipher.doFinal(enc),StandardCharsets.UTF_8);String[] p=raw.split("\\n",-1);
        return new String[]{p.length>0?p[0]:"",p.length>1?p[1]:""};
    }
    private static void write(Context c,String own,String peer) throws Exception {
        byte[] iv=new byte[12];new SecureRandom().nextBytes(iv);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(),new GCMParameterSpec(128,iv));
        byte[] enc=cipher.doFinal((own+"\\n"+peer).getBytes(StandardCharsets.UTF_8));
        File f=new File(c.getFilesDir(),FILE),tmp=new File(c.getFilesDir(),FILE+".tmp");
        try(FileOutputStream out=new FileOutputStream(tmp)){out.write(iv);out.write(enc);out.getFD().sync();}
        if(!tmp.renameTo(f)){try(FileInputStream in=new FileInputStream(tmp);FileOutputStream out=new FileOutputStream(f)){byte[] b=new byte[4096];int n;while((n=in.read(b))>0)out.write(b,0,n);}tmp.delete();}
    }
    public static synchronized String ownCode(Context c) throws Exception {
        String[] p=read(c);if(p[0].isEmpty()){byte[] secret=new byte[32];new SecureRandom().nextBytes(secret);p[0]=PREFIX+Base64.encodeToString(secret,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);write(c,p[0],p[1]);}return p[0];
    }
    public static synchronized void addPeer(Context c,String value) throws Exception {
        String v=value==null?"":value.replaceAll("\\s","").trim();
        if(!v.matches("PAIR1-[A-Za-z0-9_-]{40,50}"))throw new IllegalArgumentException("Неверный формат кода. Вставь полный код PAIR1-…");
        if(v.equals(ownCode(c)))throw new IllegalArgumentException("Нельзя подключить код самого приложения.");
        String[] p=read(c);p[1]=v;write(c,p[0],p[1]);
    }
    public static synchronized String peerCode(Context c) throws Exception{return read(c)[1];}
    private static byte[] readAll(InputStream in)throws Exception{try(InputStream x=in;ByteArrayOutputStream b=new ByteArrayOutputStream()){byte[] a=new byte[4096];int n;while((n=x.read(a))>0)b.write(a,0,n);return b.toByteArray();}}
}
