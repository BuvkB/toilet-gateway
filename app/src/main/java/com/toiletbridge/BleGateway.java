package com.toiletbridge;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class BleGateway {
    public interface Listener { void log(String msg); void state(String msg); }
    public static final UUID SERVICE_STD = UUID.fromString("00001910-0000-1000-8000-00805f9b34fb");
    public static final UUID CHAR_WRITE2 = UUID.fromString("00002b11-0000-1000-8000-00805f9b34fb");
    public static final UUID CHAR_NOTIFY2 = UUID.fromString("00002b10-0000-1000-8000-00805f9b34fb");
    public static final UUID TUYA_ADV = UUID.fromString("0000a201-0000-1000-8000-00805f9b34fb");
    public static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    // 设备凭据与扫描参数全部来自运行时 AppConfig（图形界面配置），源码不内置任何个人密钥。
    public volatile AppConfig cfg;
    public volatile String boundDeviceName = "";
    public volatile String connectedMac = "";
    public volatile String lastError = "";
    private volatile boolean handshaking = false;
    private volatile int pairResult = -1;
    public static final class ScanItem {
        public String mac; public String name; public int rssi; public String uuids; public long lastSeen;
        public ScanItem(String mac, String name, int rssi, String uuids) { this.mac = mac; this.name = name; this.rssi = rssi; this.uuids = uuids; this.lastSeen = System.currentTimeMillis(); }
    }
    public final java.util.concurrent.ConcurrentHashMap<String, ScanItem> scanFound = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile boolean discoveryOnly = false;

    private final Context ctx; private final Listener L;
    private final Handler H = new Handler(Looper.getMainLooper());
    private BluetoothAdapter adapter; private BluetoothLeScanner scanner; private boolean scanning;
    private BluetoothGatt gatt; private BluetoothGattCharacteristic writeChar, notifyChar;
    private int mtu = 20;
    public String target = ""; public int seen = 0;
    public final ArrayList<String> rxLog = new ArrayList<>();
    public final LinkedHashMap<String,Object> dpState = new LinkedHashMap<>();

    // Tuya BLE session state
    public volatile boolean paired = false;
    public byte[] sessionKey = null;
    private byte[] loginKey = null;
    private volatile int seq = 1;
    private final LinkedHashMap<Integer, ByteArrayOutputStream> fragBuf = new LinkedHashMap<>();
    private final Map<Integer,Integer> fragTotal = new HashMap<>();
    private final Map<Integer,Integer> fragVer = new HashMap<>();

    public BleGateway(Context c, Listener l) {
        ctx = c; L = l;
        BluetoothManager bm = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = bm.getAdapter();
    }
    public void setConfig(AppConfig c) { this.cfg = c; }

    public boolean btOn() { return adapter != null && adapter.isEnabled(); }

    public void startDiscovery() {
        if (!btOn()) { L.state("BT_OFF"); return; }
        if (scanning) return;
        // 非破坏性周边扫描：即使当前已连接马桶也不断开 gatt，仅收集附近设备列表供用户选择。
        boolean wasPaired = paired;
        String prevState = GatewayService.state;
        discoveryOnly = true;
        scanFound.clear();
        startScanInternal();
        if (wasPaired) L.log("背景周边扫描中（不影响当前已连接马桶）");
    }

    private void startScanInternal() {
        seen = 0; scanner = adapter.getBluetoothLeScanner(); scanning = true; if (!discoveryOnly || !paired) L.state(discoveryOnly ? "DISCOVERING" : "SCANNING");
        scanner.startScan(scanCallback);
        H.postDelayed(new Runnable(){ public void run(){ stopScan(); } }, 12000);
    }

    public void startScan() {
        if (!btOn()) { L.state("BT_OFF"); return; }
        if (scanning || gatt != null) return;
        if (cfg != null && !cfg.hasBleCredentials()) { L.state("NEED_CONFIG"); return; }
        discoveryOnly = false;
        startScanInternal();
    }

    public String scanListJson() {
        StringBuilder sb = new StringBuilder("{\"ok\":true,\"scanning\":").append(scanning).append(",\"items\":[");
        boolean first = true;
        long now = System.currentTimeMillis();
        for (ScanItem it : scanFound.values()) {
            if (now - it.lastSeen > 60000) continue;
            if (!first) sb.append(","); first = false;
            sb.append("{\"mac\":").append(AppConfig.jsonStr(it.mac)).append(",\"name\":").append(AppConfig.jsonStr(it.name))
              .append(",\"rssi\":").append(it.rssi).append(",\"uuids\":").append(AppConfig.jsonStr(it.uuids)).append("}");
        }
        sb.append("]}");
        return sb.toString();
    }
    public void stopScan() {
        if (scanning && scanner != null) { try { scanner.stopScan(scanCallback); } catch (Exception e) {} }
        boolean wasDiscovery = discoveryOnly;
        discoveryOnly = false;
        scanning = false;
        if (paired) { L.state("READY"); return; }
        if (gatt != null) { L.state("CONNECTED"); return; }
        if (!wasDiscovery) L.state("IDLE");
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int ct, ScanResult r) {
            BluetoothDevice d = r.getDevice();
            String nm = ""; try { nm = d.getName() == null ? "" : d.getName(); } catch (Exception e) {}
            seen++;
            String mac = d.getAddress();
            String uuids = "";
            boolean uuidHit = false;
            if (r.getScanRecord() != null && r.getScanRecord().getServiceUuids() != null) {
                StringBuilder us = new StringBuilder();
                for (ParcelUuid pu : r.getScanRecord().getServiceUuids()) {
                    String u = pu.getUuid().toString();
                    if (us.length() > 0) us.append(",");
                    us.append(u);
                    if (TUYA_ADV.equals(pu.getUuid())) uuidHit = true;
                }
                uuids = us.toString();
            }
            ScanItem prev = scanFound.get(mac);
            if (prev == null || r.getRssi() >= prev.rssi - 3 || nm.length() > prev.name.length()) {
                scanFound.put(mac, new ScanItem(mac, nm.isEmpty() ? "(未命名)" : nm, r.getRssi(), uuids));
            } else {
                prev.rssi = r.getRssi(); prev.lastSeen = System.currentTimeMillis();
            }
            if (discoveryOnly) return;
            AppConfig c = cfg;
            int minR = c != null ? c.minRssi : -82;
            String adv = c != null && c.advName != null && !c.advName.isEmpty() ? c.advName : "TY";
            String tmac = c != null ? c.targetMac : "";
            String ltarget = target != null ? target : "";
            boolean macHit = (!tmac.isEmpty() && tmac.equalsIgnoreCase(mac)) || (!ltarget.isEmpty() && ltarget.equalsIgnoreCase(mac));
            boolean nameHit = adv.equals(nm) && r.getRssi() >= minR;
            if (seen <= 8) L.log("SCAN " + seen + " " + nm + " " + mac + " rssi=" + r.getRssi());
            if (macHit || (nameHit && (tmac == null || tmac.isEmpty()))) {
                L.log("HIT " + nm + " (" + mac + ") rssi=" + r.getRssi());
                stopScan(); connect(d);
            }
        }
        @Override public void onScanFailed(int code) { L.log("SCAN_FAILED " + code); scanning = false; }
    };

    public void disconnect() {
        try { if (gatt != null) { gatt.disconnect(); gatt.close(); } } catch (Exception e) {}
        gatt = null; writeChar = null; notifyChar = null; paired = false;
        L.state("IDLE");
    }
    public void connect(BluetoothDevice d) {
        try { if (gatt != null) { gatt.close(); } } catch (Exception e) {}
        gatt = null; writeChar = null; paired = false; sessionKey = null; loginKey = null;
        connectedMac = d.getAddress();
        boundDeviceName = d.getName() == null ? "" : d.getName();
        L.state("CONNECTING");
        gatt = d.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE);
    }
    public void connectAddress(String addr) { connect(adapter.getRemoteDevice(addr)); }

    private final BluetoothGattCallback gattCb = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int st, int ns) {
            if (ns == BluetoothGatt.STATE_CONNECTED) {
                L.state("CONNECTED");
                if (!g.requestMtu(247)) g.discoverServices();
            } else if (ns == BluetoothGatt.STATE_DISCONNECTED) {
                L.state("DISCONNECTED"); paired = false;
                try { g.close(); } catch (Exception e) {}
                if (g == gatt) gatt = null;
            }
        }
        @Override public void onMtuChanged(BluetoothGatt g, int mtuSize, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS && mtuSize >= 23) mtu = mtuSize - 3;
            L.log("MTU " + mtu);
            g.discoverServices();
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int st) {
            if (st != BluetoothGatt.GATT_SUCCESS) { L.log("discover fail " + st); return; }
            BluetoothGattService s = g.getService(SERVICE_STD);
            if (s == null) { L.state("NO_SERVICE"); disconnect(); return; }
            writeChar = s.getCharacteristic(CHAR_WRITE2);
            notifyChar = s.getCharacteristic(CHAR_NOTIFY2);
            if (writeChar == null || notifyChar == null) { L.state("NO_CHAR"); disconnect(); return; }
            g.setCharacteristicNotification(notifyChar, true);
            BluetoothGattDescriptor d = notifyChar.getDescriptor(CCCD);
            if (d != null) { d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE); g.writeDescriptor(d); }
            L.state("GATT_READY");
            H.postDelayed(new Runnable(){ public void run(){ doHandshake(); } }, 1200);
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            byte[] val = c.getValue();
            if (val == null || val.length == 0) return;
            rxLog.add(Protocol.hex(val)); if (rxLog.size() > 300) rxLog.remove(0);
            handleIncoming(val);
        }
        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int st) {
            byte[] val = c.getValue();
            if (val != null) { rxLog.add("RD:" + Protocol.hex(val)); }
        }
    };

    public void doHandshake() {
        synchronized (this) {
            if (handshaking) return;
            handshaking = true;
        }
        new Thread(new Runnable(){ public void run(){
            try {
                AppConfig c = cfg;
                if (c == null || !c.hasBleCredentials()) {
                    lastError = "缺少 localKey 或 deviceId";
                    L.state("NEED_CONFIG");
                    return;
                }
                String lk6Str = c.localKey.substring(0, 6);
                String lk = md5Hex(lk6Str.getBytes("UTF-8"));
                loginKey = hexToBytes(lk);
                sessionKey = null;
                pairResult = -1;
                paired = false;
                L.log("HS start DEVICE_INFO");
                sendEncrypted(0, new byte[0], 4, loginKey);
                for (int i = 0; i < 25 && sessionKey == null; i++) Thread.sleep(200);
                if (sessionKey == null) {
                    L.log("HS retry DEVICE_INFO");
                    sendEncrypted(0, new byte[0], 4, loginKey);
                    for (int i = 0; i < 20 && sessionKey == null; i++) Thread.sleep(200);
                }
                if (sessionKey == null) {
                    lastError = "握手超时：未收到马桶应答，请确认马桶在附近且未被其他 App 占用蓝牙";
                    L.log("HS timeout no srand");
                    L.state("HS_FAIL");
                    return;
                }
                L.log("HS sessionKey ok, sending PAIR");
                byte[] p = new byte[44];
                byte[] u = c.effectiveUuid().getBytes("UTF-8"); System.arraycopy(u, 0, p, 0, Math.min(u.length, 16));
                byte[] lk6 = lk6Str.getBytes("UTF-8"); System.arraycopy(lk6, 0, p, 16, 6);
                byte[] did = c.deviceId.getBytes("UTF-8"); System.arraycopy(did, 0, p, 22, Math.min(did.length, 22));
                sendEncrypted(1, p, 5, sessionKey);
                for (int i = 0; i < 25 && pairResult < 0; i++) Thread.sleep(200);
                if (pairResult == 0 || pairResult == 2) {
                    paired = true;
                    lastError = "";
                    L.state("READY");
                    L.log("Handshake done (PAIR result=" + pairResult + ")");
                    // 自动记忆当前连接的 MAC，下次优先直连该设备
                    if (c.targetMac == null || c.targetMac.isEmpty()) {
                        if (connectedMac != null && connectedMac.matches("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")) {
                            c.targetMac = connectedMac.toUpperCase();
                            c.save(ctx);
                            L.log("Auto-saved targetMac=" + c.targetMac);
                            try { GatewayService.notifyUiSafe(); } catch (Throwable ignored) {}
                        }
                    }
                } else if (pairResult < 0) {
                    lastError = "PAIR 无应答（若马桶正在被手机 App 连接，请先断开手机端）";
                    L.log("PAIR timeout");
                    L.state("PAIR_FAIL");
                } else {
                    lastError = "PAIRED 被拒绝 (result=" + pairResult + ")：请检查 localKey / deviceId 是否正确";
                    L.log("PAIR rejected result=" + pairResult);
                    L.state("PAIR_FAIL");
                }
            } catch (Exception e) {
                lastError = "握手异常 " + e.getMessage();
                L.log("HS err " + e);
                L.state("HS_ERR");
            } finally {
                handshaking = false;
            }
        }}).start();
    }

    private synchronized void handleIncoming(byte[] chunk) {
        try {
            int pos = 0, shift = 0, ci = 0, b;
            while (pos < chunk.length) { b = chunk[pos++] & 0xff; ci |= (b & 0x7f) << shift; if ((b & 0x80) == 0) break; shift += 7; }
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            if (ci == 0) {
                int tl = 0; shift = 0;
                while (pos < chunk.length) { b = chunk[pos++] & 0xff; tl |= (b & 0x7f) << shift; if ((b & 0x80) == 0) break; shift += 7; }
                int ver = pos < chunk.length ? (chunk[pos++] & 0xff) : 0x20;
                fragBuf.clear(); fragTotal.clear(); fragVer.clear();
                fragBuf.put(ci, body); fragTotal.put(ci, tl); fragVer.put(ci, ver);
                body.reset(); body.write(chunk, pos, chunk.length - pos);
            } else {
                body.write(chunk, pos, chunk.length - pos);
            }
            fragBuf.put(ci, body);
            Integer total = fragTotal.get(0);
            if (total != null) {
                int sum = 0; for (ByteArrayOutputStream bs : fragBuf.values()) sum += bs.size();
                if (sum >= total) {
                    ByteArrayOutputStream all = new ByteArrayOutputStream();
                    for (ByteArrayOutputStream bs : fragBuf.values()) all.write(bs.toByteArray());
                    byte[] full = all.toByteArray();
                    fragBuf.clear(); fragTotal.clear(); fragVer.clear();
                    processFrame(full);
                }
            }
        } catch (Exception e) { L.log("parse err " + e); }
    }

    private void processFrame(byte[] full) {
        try {
            int sf = full[0] & 0xff;
            byte[] plain;
            if (sf == 0) { plain = Arrays.copyOfRange(full, 1, full.length); }
            else {
                byte[] key = sf == 4 ? loginKey : sessionKey;
                if (key == null || key.length != 16) { L.log("no key for sf " + sf); return; }
                byte[] iv = Arrays.copyOfRange(full, 1, 17);
                byte[] enc = Arrays.copyOfRange(full, 17, full.length);
                Cipher c = Cipher.getInstance("AES/CBC/NoPadding");
                c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
                plain = c.doFinal(enc);
            }
            if (plain.length < 14) return;
            int ack = readInt(plain, 4);
            int code = readShort(plain, 8);
            int dlen = readShort(plain, 10);
            byte[] data = Arrays.copyOfRange(plain, 12, Math.min(plain.length, 12 + dlen));
            L.log("RX code=" + Integer.toHexString(code) + " len=" + dlen + " data=" + Protocol.hex(data));
            if (code == 0 && sf == 4) {
                if (dlen >= 12) {
                    byte[] srand = Arrays.copyOfRange(data, 6, 12);
                    ByteArrayOutputStream s = new ByteArrayOutputStream();
                    String lk6 = (cfg != null && cfg.localKey != null && cfg.localKey.length() >= 6) ? cfg.localKey.substring(0, 6) : "";
                    if (lk6.length() < 6) return;
                    s.write(lk6.getBytes("UTF-8")); s.write(srand);
                    sessionKey = md5(s.toByteArray());
                }
            } else if (code == 1) {
                int r = dlen > 0 ? (data[0] & 0xff) : -1;
                pairResult = r;
                L.log("PAIR result=" + r);
                if (r == 0 || r == 2) { paired = true; lastError = ""; L.state("READY"); }
            } else if (code == 2 || code == 0x8001 || code == 0x0007) {
                parseDpList(data);
            }
        } catch (Exception e) { L.log("frame err " + e); }
    }

    private void parseDpList(byte[] data) {
        int off = 0;
        while (off + 3 <= data.length) {
            int id = data[off] & 0xff, t = data[off+1] & 0xff, l = data[off+2] & 0xff;
            off += 3; if (off + l > data.length) break;
            Object v = null;
            if (t == 1 && l == 1) v = (data[off] != 0);
            else if (t == 2 && l == 4) v = ((data[off]&0xff)<<24)|((data[off+1]&0xff)<<16)|((data[off+2]&0xff)<<8)|(data[off+3]&0xff);
            else if (t == 4 && l == 1) v = (data[off] & 0xff);
            else v = Protocol.hex(Arrays.copyOfRange(data, off, off + l));
            dpState.put(DpTable.nameById(id) != null ? DpTable.nameById(id) : ("dp" + id), v);
            off += l;
        }
    }

    private boolean write(byte[] b) {
        if (gatt == null || writeChar == null) return false;
        writeChar.setValue(b);
        int props = writeChar.getProperties();
        if ((props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) writeChar.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        else writeChar.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        boolean ok = gatt.writeCharacteristic(writeChar);
        return ok;
    }

    public synchronized boolean sendEncrypted(int code, byte[] data, int securityFlag, byte[] key) {
        try {
            ByteArrayOutputStream hdr = new ByteArrayOutputStream();
            writeInt(hdr, seq++); writeInt(hdr, 0); writeShort(hdr, code); writeShort(hdr, data.length);
            hdr.write(data);
            byte[] body = hdr.toByteArray();
            int crc = Protocol.crc16(body);
            ByteArrayOutputStream pb = new ByteArrayOutputStream();
            pb.write(body); pb.write((crc >>> 8) & 0xff); pb.write(crc & 0xff);
            byte[] plain = pb.toByteArray();
            byte[] env;
            if (securityFlag == 0) { env = new byte[plain.length + 1]; env[0] = 0; System.arraycopy(plain, 0, env, 1, plain.length); }
            else {
                byte[] iv = new byte[16]; new SecureRandom().nextBytes(iv);
                Cipher c = Cipher.getInstance("AES/CBC/NoPadding");
                c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
                int pad = (16 - plain.length % 16) % 16;
                byte[] padded = Arrays.copyOf(plain, plain.length + pad);
                byte[] enc = c.doFinal(padded);
                ByteArrayOutputStream eb = new ByteArrayOutputStream();
                eb.write(securityFlag); eb.write(iv); eb.write(enc); env = eb.toByteArray();
            }
            int m = Math.min(mtu, 247); if (m < 20) m = 20;
            int off = 0, idx = 0;
            while (off < env.length) {
                ByteArrayOutputStream ch = new ByteArrayOutputStream();
                writeVarint(ch, idx);
                if (idx == 0) { writeVarint(ch, env.length); ch.write(0x20); }
                int avail = m - ch.size(); int end = Math.min(env.length, off + avail);
                ch.write(env, off, end - off);
                byte[] frag = ch.toByteArray();
                for (int retry = 0; retry < 3; retry++) { if (write(frag)) break; Thread.sleep(50); }
                off = end; idx++;
                Thread.sleep(60);
            }
            return true;
        } catch (Exception e) { L.log("sendEnc err " + e); return false; }
    }

    public boolean sendDp(int id, int type, byte[] value) {
        try {
            byte[] rec = Protocol.dpRecord(id, type, value);
            if (sessionKey == null) { L.log("sendDp: no sessionKey yet"); return false; }
            boolean ok = sendEncrypted(2, rec, 5, sessionKey);
            if (ok) {
                String nm = DpTable.nameById(id);
                if (nm != null) {
                    synchronized (dpState) {
                        if (type == 1 && value.length == 1) dpState.put(nm, value[0] != 0);
                        else if (type == 4 && value.length == 1) dpState.put(nm, (int)(value[0] & 0xff));
                    }
                }
            }
            return ok;
        } catch (Exception e) { L.log("sendDp err " + e); return false; }
    }

    public String sendHexChunks(String hexSemi) {
        String[] parts = hexSemi.split(";"); int ok = 0;
        for (String p : parts) { if (p.trim().isEmpty()) continue; if (write(Protocol.unhex(p.trim()))) ok++; try { Thread.sleep(60); } catch (Exception e) {} }
        return "sent " + ok;
    }

    private static String md5Hex(byte[] b) throws Exception { return Protocol.hex(md5(b)); }
    private static byte[] md5(byte[] b) throws Exception { return MessageDigest.getInstance("MD5").digest(b); }
    private static byte[] hexToBytes(String s) { return Protocol.unhex(s); }
    private static void writeVarint(ByteArrayOutputStream o, int v) { while ((v & ~0x7f) != 0) { o.write((v & 0x7f) | 0x80); v >>>= 7; } o.write(v); }
    private static void writeInt(ByteArrayOutputStream o, int v) { o.write((v>>>24)&0xff); o.write((v>>>16)&0xff); o.write((v>>>8)&0xff); o.write(v&0xff); }
    private static void writeShort(ByteArrayOutputStream o, int v) { o.write((v>>>8)&0xff); o.write(v&0xff); }
    private static int readInt(byte[] b, int o) { return ((b[o]&0xff)<<24)|((b[o+1]&0xff)<<16)|((b[o+2]&0xff)<<8)|(b[o+3]&0xff); }
    private static int readShort(byte[] b, int o) { return ((b[o]&0xff)<<8)|(b[o+1]&0xff); }
}