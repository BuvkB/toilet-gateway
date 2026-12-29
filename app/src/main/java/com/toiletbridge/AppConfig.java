package com.toiletbridge;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.LinkedHashMap;
import java.util.Map;

/** 用户可配置参数：全部持久化在 SharedPreferences，可在图形界面或网页修改，无需重新编译。 */
public final class AppConfig {
    private static final String SP_NAME = "toilet_config";
    private static final String K_INIT = "cfg_initialized";
    private static final String MASK = "****";

    public String localKey = "";
    public String deviceId = "";
    public String uuid = "";
    public String targetMac = "";
    public String advName = "TY";
    public int minRssi = -82;
    public int httpPort = 8765;
    public boolean autoReconnect = true;
    public int reconnectDelaySec = 3;
    public boolean autoBoot = true;
    public String deviceLabel = "黑鲸 Ultra 智能马桶";

    public static AppConfig load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE);
        AppConfig c = new AppConfig();
        if (!sp.getBoolean(K_INIT, false)) {
            // 首次启动：若本地编译时通过 local.properties 注入了默认值（不入库），作为初始预填值。
            // 公开构建/云端默认构建这些 BuildConfig 字段为空字符串。
            c.localKey = BuildConfig.DEFAULT_LOCAL_KEY;
            c.deviceId = BuildConfig.DEFAULT_DEVICE_ID;
            c.uuid = BuildConfig.DEFAULT_UUID;
            c.targetMac = BuildConfig.DEFAULT_MAC;
            c.save(ctx);
            return c;
        }
        c.localKey = sp.getString("localKey", "");
        c.deviceId = sp.getString("deviceId", "");
        c.uuid = sp.getString("uuid", "");
        c.targetMac = sp.getString("targetMac", "").trim();
        c.advName = sp.getString("advName", "TY");
        c.minRssi = sp.getInt("minRssi", -82);
        c.httpPort = sp.getInt("httpPort", 8765);
        c.autoReconnect = sp.getBoolean("autoReconnect", true);
        c.reconnectDelaySec = sp.getInt("reconnectDelaySec", 3);
        c.autoBoot = sp.getBoolean("autoBoot", true);
        c.deviceLabel = sp.getString("deviceLabel", "黑鲸 Ultra 智能马桶");
        return c;
    }

    public void save(Context ctx) {
        localKey = localKey == null ? "" : localKey.trim();
        deviceId = deviceId == null ? "" : deviceId.trim();
        uuid = uuid == null ? "" : uuid.trim();
        targetMac = normalizeMac(targetMac);
        advName = advName == null ? "TY" : advName.trim();
        deviceLabel = deviceLabel == null ? "" : deviceLabel.trim();
        SharedPreferences.Editor e = ctx.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE).edit();
        e.putBoolean(K_INIT, true);
        e.putString("localKey", localKey);
        e.putString("deviceId", deviceId);
        e.putString("uuid", uuid);
        e.putString("targetMac", targetMac);
        e.putString("advName", advName);
        e.putInt("minRssi", minRssi);
        e.putInt("httpPort", httpPort);
        e.putBoolean("autoReconnect", autoReconnect);
        e.putInt("reconnectDelaySec", reconnectDelaySec);
        e.putBoolean("autoBoot", autoBoot);
        e.putString("deviceLabel", deviceLabel);
        e.commit();
    }

    public static String normalizeMac(String mac) {
        if (mac == null) return "";
        String m = mac.trim().toUpperCase().replace('-', ':');
        if (m.isEmpty()) return "";
        if (!m.matches("([0-9A-F]{2}:){5}[0-9A-F]{2}")) return m; // 交给校验器报错
        return m;
    }

    public boolean hasBleCredentials() {
        if (localKey == null || localKey.trim().length() != 16) return false;
        if (deviceId == null || deviceId.trim().isEmpty()) return false;
        return true;
    }

    public String effectiveUuid() {
        return (uuid == null || uuid.isEmpty()) ? deviceId : uuid;
    }

    public String validate() {
        if (httpPort < 1024 || httpPort > 65535) return "HTTP 端口需在 1024~65535 之间（默认 8765）";
        if (minRssi < -120 || minRssi > 0) return "最低信号强度 RSSI 需在 -120~0 之间（默认 -82）";
        if (reconnectDelaySec < 1 || reconnectDelaySec > 300) return "自动重连间隔需在 1~300 秒之间";
        if (targetMac != null && !targetMac.isEmpty() && !targetMac.matches("([0-9A-F]{2}:){5}[0-9A-F]{2}")) return "目标 MAC 地址格式不正确，应为 AA:BB:CC:DD:EE:FF 形式";
        if (localKey != null && !localKey.isEmpty() && localKey.length() != 16) return "localKey 长度必须为 16 个字符（当前 " + localKey.length() + " 位）";
        if (localKey != null && !localKey.isEmpty()) {
            for (int i = 0; i < localKey.length(); i++) {
                char ch = localKey.charAt(i);
                if (ch < 0x20 || ch > 0x7e) return "localKey 只能包含可见 ASCII 字符（不能含中文或空格换行）";
            }
        }
        return null;
    }

    public String toJson(boolean revealSecret) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"ok\":true");
        sb.append(",\"localKey\":").append(jsonStr(revealSecret ? localKey : (localKey.isEmpty() ? "" : MASK)));
        sb.append(",\"localKeySet\":").append(localKey != null && !localKey.isEmpty());
        sb.append(",\"deviceId\":").append(jsonStr(deviceId));
        sb.append(",\"uuid\":").append(jsonStr(uuid));
        sb.append(",\"targetMac\":").append(jsonStr(targetMac));
        sb.append(",\"advName\":").append(jsonStr(advName));
        sb.append(",\"minRssi\":").append(minRssi);
        sb.append(",\"httpPort\":").append(httpPort);
        sb.append(",\"autoReconnect\":").append(autoReconnect);
        sb.append(",\"reconnectDelaySec\":").append(reconnectDelaySec);
        sb.append(",\"autoBoot\":").append(autoBoot);
        sb.append(",\"deviceLabel\":").append(jsonStr(deviceLabel));
        sb.append(",\"needConfig\":").append(!hasBleCredentials());
        sb.append(",\"versionName\":").append(jsonStr(BuildConfig.VERSION_NAME));
        sb.append('}');
        return sb.toString();
    }

    public static String jsonStr(String s) {
        if (s == null) return "\"\"";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '\t') sb.append("\\t");
            else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        sb.append('"');
        return sb.toString();
    }

    /** 从字符串 Map（表单或解析后的 JSON 扁平字段）合并更新。 */
    public void merge(Map<String, String> m) {
        if (m.containsKey("localKey")) {
            String lk = m.get("localKey");
            if (lk != null && !MASK.equals(lk)) localKey = lk;
        }
        if (m.containsKey("deviceId")) deviceId = m.get("deviceId");
        if (m.containsKey("uuid")) uuid = m.get("uuid");
        if (m.containsKey("targetMac")) targetMac = m.get("targetMac");
        if (m.containsKey("advName")) advName = m.get("advName");
        if (m.containsKey("minRssi")) { try { minRssi = Integer.parseInt(m.get("minRssi").trim()); } catch (Exception ignored) {} }
        if (m.containsKey("httpPort")) { try { httpPort = Integer.parseInt(m.get("httpPort").trim()); } catch (Exception ignored) {} }
        if (m.containsKey("autoReconnect")) autoReconnect = boolOf(m.get("autoReconnect"));
        if (m.containsKey("reconnectDelaySec")) { try { reconnectDelaySec = Integer.parseInt(m.get("reconnectDelaySec").trim()); } catch (Exception ignored) {} }
        if (m.containsKey("autoBoot")) autoBoot = boolOf(m.get("autoBoot"));
        if (m.containsKey("deviceLabel")) deviceLabel = m.get("deviceLabel");
    }

    private static boolean boolOf(String s) {
        if (s == null) return false;
        return "1".equals(s) || "true".equalsIgnoreCase(s) || "on".equalsIgnoreCase(s);
    }

    /** 轻量 JSON 对象解析（扁平键值对，足够承载配置表单）。 */
    public static Map<String, String> parseFlatJson(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        if (json == null) return out;
        int i = 0, n = json.length();
        while (i < n) {
            while (i < n && (Character.isWhitespace(json.charAt(i)) || json.charAt(i) == '{' || json.charAt(i) == ',')) i++;
            if (i >= n || json.charAt(i) == '}') break;
            if (json.charAt(i) != '"') { i++; continue; }
            String key = readStr(json, i);
            i = skipAfterStr(json, i);
            while (i < n && (Character.isWhitespace(json.charAt(i)) || json.charAt(i) == ':')) i++;
            if (i >= n) break;
            if (json.charAt(i) == '"') {
                String val = readStr(json, i);
                i = skipAfterStr(json, i);
                out.put(key, val);
            } else {
                int start = i;
                while (i < n && json.charAt(i) != ',' && json.charAt(i) != '}' && !Character.isWhitespace(json.charAt(i))) i++;
                out.put(key, json.substring(start, i));
            }
        }
        return out;
    }

    private static String readStr(String s, int startQuote) {
        StringBuilder sb = new StringBuilder();
        for (int i = startQuote + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char nx = s.charAt(i + 1);
                if (nx == 'n') sb.append('\n'); else if (nx == 't') sb.append('\t'); else if (nx == 'r') sb.append('\r'); else if (nx == 'u' && i + 5 < s.length()) { try { sb.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16)); i += 4; } catch (Exception ex) { sb.append(nx); } } else sb.append(nx);
                i++;
            } else if (c == '"') break;
            else sb.append(c);
        }
        return sb.toString();
    }

    private static int skipAfterStr(String s, int startQuote) {
        for (int i = startQuote + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') { i++; continue; }
            if (c == '"') return i + 1;
        }
        return s.length();
    }
}
