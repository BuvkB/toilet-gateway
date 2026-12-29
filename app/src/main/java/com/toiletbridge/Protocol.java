package com.toiletbridge;

import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** 协议编解码：dp record -> frame -> CRC16 -> AES-CBC envelope -> 20B fragments (ThingClips/Tuya BLE) */
public final class Protocol {
    public static int crc16(byte[] d) {
        int crc = 0xFFFF;
        for (byte bb : d) { int b = bb & 0xff; crc ^= b; for (int i=0;i<8;i++) crc = ((crc & 1) != 0) ? ((crc >>> 1) ^ 0xA001) : (crc >>> 1); }
        return crc & 0xFFFF;
    }
    public static byte[] dpRecord(int id, int type, byte[] val) {
        if (val.length > 255) throw new IllegalArgumentException("value too long");
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(id & 0xff); o.write(type & 0xff); o.write(val.length & 0xff); o.write(val,0,val.length);
        return o.toByteArray();
    }
    public static byte[] boolVal(boolean b) { return new byte[]{(byte)(b?1:0)}; }
    public static byte[] enumVal(int index) { return new byte[]{(byte)(index & 0xff)}; }
    public static byte[] intVal(int v) { return new byte[]{(byte)(v>>>24),(byte)(v>>>16),(byte)(v>>>8),(byte)v}; }
    public static byte[] frame(byte[] dp, int seq, int ack, int code) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        putInt(o,seq); putInt(o,ack); putShort(o,code); putShort(o,dp.length); o.write(dp,0,dp.length);
        byte[] body = o.toByteArray(); int c = crc16(body); ByteArrayOutputStream r=new ByteArrayOutputStream(); r.write(body,0,body.length); r.write((c>>>8)&0xff); r.write(c&0xff); return r.toByteArray();
    }
    public static byte[] aesCbcEncrypt(byte[] key, byte[] iv, byte[] data) throws Exception {
        int pad = (16 - data.length % 16) % 16;
        ByteArrayOutputStream p=new ByteArrayOutputStream(); p.write(data,0,data.length); for(int i=0;i<pad;i++) p.write(0);
        Cipher c=Cipher.getInstance("AES/CBC/NoPadding"); c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new IvParameterSpec(iv));
        return c.doFinal(p.toByteArray());
    }
    public static byte[] envelope(byte[] plain, int securityFlag, byte[] key) throws Exception {
        if (securityFlag == 0) { ByteArrayOutputStream o=new ByteArrayOutputStream(); o.write(0); o.write(plain,0,plain.length); return o.toByteArray(); }
        byte[] iv=new byte[16]; new SecureRandom().nextBytes(iv); byte[] enc=aesCbcEncrypt(key,iv,plain);
        ByteArrayOutputStream o=new ByteArrayOutputStream(); o.write(securityFlag); o.write(iv,0,16); o.write(enc,0,enc.length); return o.toByteArray();
    }
    public static void writeVarint(ByteArrayOutputStream o, int v) { while ((v & ~0x7f) != 0) { o.write((v & 0x7f) | 0x80); v >>>= 7; } o.write(v); }
    public static List<byte[]> fragment(byte[] data, int gattMtu) {
        int max = Math.max(20, gattMtu); List<byte[]> out=new ArrayList<>(); int off=0, idx=0;
        while (off < data.length) {
            ByteArrayOutputStream h=new ByteArrayOutputStream(); writeVarint(h, idx);
            if (idx == 0) { writeVarint(h, data.length); h.write(0x20); }
            int avail = max - h.size(); if (avail < 1) avail = 1;
            int end=Math.min(data.length, off+avail); h.write(data,off,end-off); out.add(h.toByteArray()); off=end; idx++;
        }
        return out;
    }
    public static String hex(byte[] b) { StringBuilder s=new StringBuilder(); for(byte x:b) s.append(String.format("%02x", x & 0xff)); return s.toString(); }
    public static byte[] unhex(String s) { int n=s.length()/2; byte[] o=new byte[n]; for(int i=0;i<n;i++) o[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16); return o; }
    static void putInt(ByteArrayOutputStream o,int v){ o.write((v>>>24)&0xff);o.write((v>>>16)&0xff);o.write((v>>>8)&0xff);o.write(v&0xff); }
    static void putShort(ByteArrayOutputStream o,int v){ o.write((v>>>8)&0xff);o.write(v&0xff); }
}
