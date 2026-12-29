package com.toiletbridge;

import android.app.*;
import android.content.*;
import android.os.*;
import java.net.*;
import java.util.*;

public class GatewayService extends Service {
    public static final String TAG = "ToiletBridge";
    public static volatile String state = "IDLE";
    public static volatile String lastLog = "";
    public static GatewayService INSTANCE;

    private BleGateway ble;
    private HttpServer http;
    private AppConfig cfg;
    private volatile long lastScanStartMs = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable reconnectRunnable;

    private void st(String s) {
        state = s;
        android.util.Log.i(TAG, "STATE " + s);
        scheduleReconnect();
    }

    private void lg(String s) {
        lastLog = s;
        android.util.Log.i(TAG, s);
    }

    private void scheduleReconnect() {
        if (reconnectRunnable != null) handler.removeCallbacks(reconnectRunnable);
        reconnectRunnable = new Runnable() {
            public void run() {
                if (ble == null || ble.paired) return;
                AppConfig c = cfg;
                if (c == null || !c.autoReconnect) return;
                if (!c.hasBleCredentials()) { state = "NEED_CONFIG"; return; }
                if (ble != null && ("SCANNING".equals(state) || "CONNECTING".equals(state) || "DISCOVERING".equals(state) || "GATT_READY".equals(state))) return;
                ble.disconnect();
                ble.startScan();
            }
        };
        int delay = (cfg != null ? cfg.reconnectDelaySec : 3);
        if (delay < 2) delay = 2;
        handler.postDelayed(reconnectRunnable, delay * 1000L);
    }

    @Override public void onCreate() {
        super.onCreate();
        INSTANCE = this;
        NotificationChannel ch = new NotificationChannel("toilet", "Toilet Bridge", NotificationManager.IMPORTANCE_LOW);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        Notification n = new Notification.Builder(this, "toilet")
            .setContentTitle("Toilet Bridge")
            .setContentText("BLE gateway running")
            .setSmallIcon(android.R.drawable.ic_dialog_info).build();
        startForeground(1, n);

        cfg = AppConfig.load(this);
        ble = new BleGateway(this, new BleGateway.Listener() {
            public void log(String m) { lg(m); }
            public void state(String s) { st(s); }
        });
        ble.setConfig(cfg);
        startHttpServer(cfg.httpPort);
        handler.postDelayed(new Runnable() {
            public void run() {
                if (!ble.paired) {
                    if (!cfg.hasBleCredentials()) st("NEED_CONFIG");
                    else ble.startScan();
                }
            }
        }, 800);
        st(cfg.hasBleCredentials() ? "READY" : "NEED_CONFIG");
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "com.toiletbridge.RELOAD_CONFIG".equals(i.getAction())) {
            reloadConfig();
        }
        if (ble != null && !ble.paired && cfg != null && cfg.hasBleCredentials()) {
            scheduleReconnect();
        }
        return START_STICKY;
    }

    public synchronized void reloadConfig() {
        AppConfig old = this.cfg;
        AppConfig next = AppConfig.load(this);
        boolean keyChanged = (old != null && (!eq(old.localKey, next.localKey) || !eq(old.deviceId, next.deviceId)
            || !eq(old.uuid, next.uuid) || !eq(old.targetMac, next.targetMac) || !eq(old.advName, next.advName) || old.minRssi != next.minRssi));
        boolean portChanged = (old != null && old.httpPort != next.httpPort);
        this.cfg = next;
        if (ble != null) ble.setConfig(next);
        if (keyChanged && ble != null) {
            ble.disconnect();
            ble.startScan();
        }
        if (portChanged) {
            final int p = next.httpPort;
            new Thread(new Runnable() { public void run() { startHttpServer(p); } }).start();
        }
        notifyConfigChangedToUi();
    }

    private void startHttpServer(int port) {
        final int oldPort = http != null ? http.port() : -1;
        try {
            if (http != null) { http.stop(); http = null; }
            http = new HttpServer(port, new HttpServer.Handler() {
                public HttpServer.Response handle(String method, String path, Map<String, String> q, String body, Map<String, String> headers) {
                    return GatewayService.this.handle(method, path, q, body, headers);
                }
            });
            http.start();
            lg("HTTP listening on port " + port);
        } catch (Exception e) {
            lg("HTTP bind failed on " + port + ": " + e.getMessage());
            if (oldPort > 0 && oldPort != port) {
                try {
                    cfg.httpPort = oldPort;
                    cfg.save(this);
                    http = new HttpServer(oldPort, new HttpServer.Handler() {
                        public HttpServer.Response handle(String method, String path, Map<String, String> q, String body, Map<String, String> headers) {
                            return GatewayService.this.handle(method, path, q, body, headers);
                        }
                    });
                    http.start();
                } catch (Exception ignored) {}
            }
        }
    }

    private static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }

    public interface ConfigListener { void onConfigChanged(AppConfig cfg); }
    public static ConfigListener uiListener;
    public static void notifyUiSafe() { if (uiListener != null && INSTANCE != null) try { uiListener.onConfigChanged(INSTANCE.cfg); } catch (Exception ignored) {} }
    private static void notifyConfigChangedToUi() { if (uiListener != null) try { uiListener.onConfigChanged(INSTANCE.cfg); } catch (Exception ignored) {} }


    public static final class ScanEntry {
        public String mac, name; public int rssi; public boolean uuidHit;
        public ScanEntry(String mac, String name, int rssi, boolean uuidHit) { this.mac = mac; this.name = name; this.rssi = rssi; this.uuidHit = uuidHit; }
    }
    public static List<ScanEntry> getScanEntriesSafe() {
        List<ScanEntry> list = new ArrayList<>();
        if (INSTANCE != null && INSTANCE.ble != null) {
            for (BleGateway.ScanItem it : INSTANCE.ble.scanFound.values()) {
                if (System.currentTimeMillis() - it.lastSeen > 60000) continue;
                list.add(new ScanEntry(it.mac, it.name, it.rssi, it.uuids != null && it.uuids.contains("a201")));
            }
        }
        Collections.sort(list, new Comparator<ScanEntry>() { public int compare(ScanEntry a, ScanEntry b) { return b.rssi - a.rssi; } });
        return list;
    }
    public void startBleDiscoveryFromUi() {
        if (ble == null) return;
        ble.startDiscovery();
    }
    public void reconnectNow() {
        if (ble == null) return;
        if (!cfg.hasBleCredentials()) { st("NEED_CONFIG"); return; }
        ble.disconnect();
        ble.startScan();
    }
    public void applyConfigFromUi(AppConfig next, boolean reconnect) {
        this.cfg = next;
        ble.setConfig(next);
        reloadConfig();
        if (reconnect) {
            handler.postDelayed(new Runnable() { public void run() { reconnectNow(); } }, 400);
        }
        notifyConfigChangedToUi();
    }
    public boolean isPairedSafe() { return ble != null && ble.paired; }
    public String lastErrorSafe() { return ble != null && ble.lastError != null ? ble.lastError : ""; }

    @Override public void onDestroy() {
        try { if (http != null) http.stop(); } catch (Exception ignored) {}
        if (ble != null) ble.stopScan();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    private String localIp() {
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                Enumeration<java.net.InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    java.net.InetAddress ia = addrs.nextElement();
                    if (!ia.isLoopbackAddress() && ia instanceof java.net.Inet4Address) return ia.getHostAddress();
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    private String compactJson() {
        StringBuilder sb = new StringBuilder("{");
        String[][] map = {{"开合上盖","L","b"},{"开合座圈","R","b"},{"泡沫盾","F","b"},{"提示音","S","b"},{"光感夜灯","N","b"},{"是否落座","O","b"},
            {"座圈温度","T","e"},{"清洗水温","W","e"},{"清洗强度","C","e"},{"烘干风温","H","e"},{"氛围灯颜色","M","e"},{"离座关盖冲水","G","e"}};
        synchronized (ble.dpState) {
            boolean first = true;
            for (String[] m : map) {
                Object v = ble.dpState.get(m[0]);
                if (v == null) continue;
                sb.append(first ? "" : ",").append('"').append(m[1]).append("\":");
                first = false;
                if ("b".equals(m[2])) sb.append((v == Boolean.TRUE || (v instanceof Integer && ((Integer) v).intValue() != 0)) ? "1" : "0");
                else {
                    int idx = -1;
                    if (v instanceof Integer) idx = (Integer) v;
                    else {
                        String s = String.valueOf(v);
                        for (DpTable.Item it : DpTable.ITEMS) if (it.name.equals(m[0]) && it.range != null) for (int i = 0; i < it.range.length; i++) if (it.range[i].equals(s)) idx = i;
                    }
                    if (idx < 0) idx = 0;
                    sb.append(idx);
                }
            }
        }
        sb.append('}');
        return sb.toString();
    }

    private String dpJson(boolean raw) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        synchronized (ble.dpState) {
            for (Map.Entry<String, Object> e : ble.dpState.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append('"').append(esc(e.getKey())).append("\":");
                Object v = e.getValue();
                if (!raw) {
                    DpTable.Item it = null;
                    for (DpTable.Item x : DpTable.ITEMS) if (x.name.equals(e.getKey())) { it = x; break; }
                    if (it != null && it.type == DpTable.T_ENUM && v instanceof Integer) v = it.enumLabel(((Integer) v).intValue());
                }
                if (v instanceof String) sb.append('"').append(esc((String) v)).append('"');
                else sb.append(String.valueOf(v));
            }
        }
        sb.append('}');
        return sb.toString();
    }


    HttpServer.Response json(String s) {
        return new HttpServer.Response(200, "application/json; charset=utf-8", s);
    }

    HttpServer.Response html(String s) {
        return new HttpServer.Response(200, "text/html; charset=utf-8", s);
    }

    String handle(String method, String path, Map<String, String> q) {
        HttpServer.Response r = handle(method, path, q, "", new HashMap<String, String>());
        return r.body;
    }

    HttpServer.Response handle(String method, String path, Map<String, String> q, String body, Map<String, String> headers) {
        // 网页配置 & 参数 API（局域网 HTTP 或本机界面使用；无任何硬编码凭据）
        if (path.equals("/") || path.equals("/index.html")) return html(WebUi.html());
        if (path.equals("/settings") || path.equals("/config")) return html(WebConfigUi.html());

        if (path.equals("/api/config")) {
            boolean reveal = "1".equals(q.get("reveal")) || "true".equalsIgnoreCase(q.get("reveal"));
            if ("POST".equalsIgnoreCase(method)) {
                Map<String, String> m = new HashMap<>();
                String ct = headers.get("content-type");
                if (ct != null && ct.contains("application/json")) m.putAll(AppConfig.parseFlatJson(body));
                else for (Map.Entry<String, String> e : GatewayService.queryString(body).entrySet()) m.put(e.getKey(), e.getValue());
                for (Map.Entry<String, String> e : q.entrySet()) if (!"reveal".equals(e.getKey())) m.put(e.getKey(), e.getValue());

                AppConfig next = AppConfig.load(this);
                next.merge(m);
                String err = next.validate();
                if (err != null) return json("{\"ok\":false,\"err\":" + AppConfig.jsonStr(err) + "}");
                next.save(this);
                cfg = next;
                ble.setConfig(next);
                reloadConfig();
                if (next.autoBoot && !next.hasBleCredentials()) st("NEED_CONFIG");
                return json("{\"ok\":true,\"msg\":\"配置已保存并生效\",\"cfg\":" + next.toJson(reveal) + "}");
            }
            return json(cfg.toJson(reveal));
        }

        if (path.equals("/api/scan/start")) {
            ble.startDiscovery();
            return json("{\"ok\":true,\"msg\":\"已开始扫描附近蓝牙设备（12秒）\"}");
        }
        if (path.equals("/api/scan/results")) {
            return json(ble.scanListJson());
        }
        if (path.equals("/api/config/apply-device")) {
            // 选中某台扫描到的设备并保存 MAC + 立即重连
            Map<String, String> m = new HashMap<>(AppConfig.parseFlatJson(body));
            String mac = m.get("mac");
            if (mac == null || mac.trim().isEmpty()) return json("{\"ok\":false,\"err\":\"缺少 MAC\"}");
            AppConfig c = AppConfig.load(this);
            c.targetMac = AppConfig.normalizeMac(mac);
            String nm = m.get("name");
            if (nm != null && !nm.trim().isEmpty()) c.advName = nm.trim();
            c.save(this);
            cfg = c;
            ble.setConfig(c);
            ble.target = c.targetMac;
            ble.disconnect();
            ble.connectAddress(c.targetMac);
            return json("{\"ok\":true,\"msg\":\"已绑定设备 " + AppConfig.jsonStr(c.targetMac) + " 并连接\"}");
        }
        if (path.equals("/api/ble/reconnect")) {
            new Thread(new Runnable() { public void run() {
                ble.disconnect();
                try { Thread.sleep(300); } catch (Exception ignored) {}
                if (cfg.hasBleCredentials()) ble.startScan();
            }}).start();
            return json("{\"ok\":true}");
        }

        if (path.equals("/schema")) {
            StringBuilder sb = new StringBuilder("{\"ok\":true,\"items\":[");
            boolean f = true;
            for (DpTable.Item it : DpTable.ITEMS) {
                if (it.group.equals("hidden")) continue;
                if (!f) sb.append(',');
                f = false;
                sb.append("{\"id\":").append(it.id).append(",\"code\":\"").append(it.code).append("\",\"name\":\"").append(esc(it.name))
                  .append("\",\"type\":").append(it.type).append(",\"group\":\"").append(it.group).append("\"");
                if (it.range != null) {
                    sb.append(",\"range\":[");
                    for (int i = 0; i < it.range.length; i++) { if (i > 0) sb.append(','); sb.append('"').append(esc(it.range[i])).append('"'); }
                    sb.append(']');
                }
                sb.append('}');
            }
            sb.append("]}");
            return json(sb.toString());
        }
        if (path.equals("/status")) {
            StringBuilder sb = new StringBuilder("{");
            sb.append("\"ok\":true,\"state\":\"").append(esc(state)).append("\",\"paired\":").append(ble.paired);
            sb.append(",\"deviceMac\":\"").append(esc(ble.connectedMac)).append("\"");
            sb.append(",\"deviceName\":\"").append(esc(ble.boundDeviceName)).append("\"");
            sb.append(",\"lastError\":\"").append(esc(ble.lastError)).append("\"");
            sb.append(",\"httpPort\":").append(cfg.httpPort);
            sb.append(",\"needConfig\":").append(!cfg.hasBleCredentials());
            sb.append(",\"gatewayIp\":\"").append(localIp()).append("\"");
            sb.append(",\"dp\":").append(dpJson(false)).append(",\"log\":\"").append(esc(lastLog)).append("\"}");
            return json(sb.toString());
        }
        if (path.equals("/state")) return json(compactJson());
        if (path.equals("/dpstate")) return json("{\"ok\":true,\"dp\":" + dpJson(false) + "}");
        if (path.equals("/scan")) { if (state.equals("DISCONNECTED")) ble.disconnect(); ble.startScan(); return json("{\"ok\":true}"); }
        if (path.equals("/connect")) {
            String a = q.get("mac");
            if (a != null) { ble.target = a; ble.connectAddress(a); return json("{\"ok\":true}"); }
            return json("{\"ok\":false,\"err\":\"need mac\"}");
        }
        if (path.equals("/handshake")) { new Thread(new Runnable() { public void run() { ble.doHandshake(); } }).start(); return json("{\"ok\":true}"); }
        if (path.equals("/disconnect")) { ble.disconnect(); return json("{\"ok\":true}"); }
        if (path.equals("/dp") || path.equals("/cmd")) {
            String nm = q.get("name");
            DpTable.Item it = DpTable.byName(nm);
            if (it == null) return json("{\"ok\":false,\"err\":\"unknown name\"}");
            String vs = q.get("v");
            if (vs == null) vs = "1";
            byte[] val;
            if (it.type == DpTable.T_BOOL) {
                boolean b = "1".equals(vs) || "true".equalsIgnoreCase(vs) || "on".equalsIgnoreCase(vs) || "开".equals(vs);
                val = Protocol.boolVal(b);
            } else if (it.type == DpTable.T_VALUE) val = Protocol.intVal(Integer.parseInt(vs));
            else if (it.type == DpTable.T_ENUM) val = Protocol.enumVal(it.enumIndex(vs));
            else if (it.type == DpTable.T_STRING) val = vs.getBytes();
            else val = Protocol.unhex(vs);
            boolean ok = ble.sendDp(it.id, it.type, val);
            return json("{\"ok\":" + ok + ",\"id\":" + it.id + "}");
        }
        if (path.equals("/sendraw")) return json("{\"ok\":true,\"res\":\"" + esc(ble.sendHexChunks(q.get("hex") == null ? "" : q.get("hex"))) + "\"}");
        if (path.equals("/rx")) {
            StringBuilder sb = new StringBuilder("{\"ok\":true,\"rx\":[");
            for (int i = 0; i < ble.rxLog.size(); i++) { if (i > 0) sb.append(','); sb.append('"').append(ble.rxLog.get(i)).append('"'); }
            sb.append("]}");
            if (q.containsKey("clear")) ble.rxLog.clear();
            return json(sb.toString());
        }
        if (path.equals("/ping")) return json("{\"ok\":true,\"msg\":\"pong\",\"version\":\"" + BuildConfig.VERSION_NAME + "\"}");
        return json("{\"ok\":false,\"err\":\"no route\"}");
    }

    static Map<String, String> queryString(String body) {
        Map<String, String> m = new HashMap<>();
        if (body == null || body.isEmpty()) return m;
        try {
            for (String kv : body.split("&")) {
                int i = kv.indexOf('=');
                String k = i < 0 ? kv : kv.substring(0, i);
                String v = i < 0 ? "" : kv.substring(i + 1);
                m.put(URLDecoder.decode(k, "UTF-8"), URLDecoder.decode(v, "UTF-8"));
            }
        } catch (Exception ignored) {}
        return m;
    }
}
