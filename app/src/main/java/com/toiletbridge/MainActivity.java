package com.toiletbridge;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.*;

/** 原生图形设置界面：支持 1080p 横屏双栏宽屏布局与手机/竖屏单栏自适应，全部参数可视化修改。 */
public class MainActivity extends Activity implements GatewayService.ConfigListener {
    private LinearLayout root, leftCol, rightCol;
    private ScrollView scrollView;
    private LinearLayout scanListBox;
    private TextView statusBanner, urlBanner;
    private EditText etKey, etDid, etUuid, etMac, etAdvName, etRssi, etPort, etReconSec, etLabel;
    private Switch swRecon, swBoot;
    private AppConfig cfg;
    private Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean lastWide = false;

    private static int dp(Context c, int v) { return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        applyImmersive();
        requestRuntimePermissions();
        startGw();
        cfg = AppConfig.load(this);

        scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.parseColor("#F2F3F0"));
        scrollView.setVerticalScrollBarEnabled(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(root);
        setContentView(scrollView);

        buildUi();
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        GatewayService.uiListener = this;
        clearFieldSelections();
        try {
            android.content.IntentFilter f = new android.content.IntentFilter("com.toiletbridge.CAPTURE_UI");
        } catch (Exception ignored) {}
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersive();
    }

    private void applyImmersive() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    private void requestRuntimePermissions() {
        if (Build.VERSION.SDK_INT >= 23) {
            List<String> need = new ArrayList<>();
            if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                need.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
            if (Build.VERSION.SDK_INT >= 31) {
                if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                    need.add(android.Manifest.permission.BLUETOOTH_CONNECT);
                if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                    need.add(android.Manifest.permission.BLUETOOTH_SCAN);
            }
            if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 7);
        }
    }

    private void startGw() {
        Intent i = new Intent(this, GatewayService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
    }

    private GradientDrawable bg(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(this, radiusDp));
        return g;
    }

    private TextView tv(String text, float sizeSp, int color, int style) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (style != 0) t.setTypeface(null, style);
        t.setPadding(0, dp(this, 3), 0, dp(this, 3));
        return t;
    }

    private LinearLayout cardIn(LinearLayout parent) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg(Color.WHITE, 14));
        int p = dp(this, 16);
        box.setPadding(p, dp(this, 12), p, dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(this, 10));
        parent.addView(box, lp);
        return box;
    }

    private EditText addField(LinearLayout parent, String label, String hint, String value, int inputType) {
        parent.addView(tv(label, 14, Color.parseColor("#3F3F3B"), Typeface.BOLD));
        EditText e = new EditText(this);
        e.setText(value == null ? "" : value);
        e.setHint(hint);
        e.setTextSize(16);
        e.setTextColor(Color.parseColor("#111111"));
        e.setHintTextColor(Color.parseColor("#A0A09A"));
        e.setBackground(bg(Color.parseColor("#F4F5F1"), 8));
        int hp = dp(this, 12), vp = dp(this, 8);
        e.setPadding(hp, dp(this, 6), hp, dp(this, 6));
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setMinHeight(dp(this, 42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(this, 6));
        parent.addView(e, lp);
        return e;
    }

    private Button button(String text, int bgColor, int fgColor, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(15);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(fgColor);
        b.setBackground(bg(bgColor, 10));
        b.setMinHeight(dp(this, 40));
        b.setMinimumHeight(0);
        b.setPadding(dp(this, 12), dp(this, 6), dp(this, 12), dp(this, 6));
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    private void buildUi() {
        root.removeAllViews();
        cfg = AppConfig.load(this);

        int wDp = getResources().getConfiguration().screenWidthDp;
        boolean wide = wDp >= 800;
        lastWide = wide;

        int sidePad = dp(this, wide ? 28 : 14);
        root.setPadding(sidePad, dp(this, wide ? 18 : 12), sidePad, dp(this, 28));

        // Top header row
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(tv("Toilet Bridge 蓝牙网关", wide ? 23 : 22, Color.parseColor("#111111"), Typeface.BOLD));
        titleCol.addView(tv("v" + BuildConfig.VERSION_NAME + "  ·  所有参数图形化配置，修改即生效，无需重新编译", 14, Color.parseColor("#686861"), 0));
        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (wide) {
            Button bWeb = button("打开网页控制台", Color.parseColor("#1D6F42"), Color.WHITE, new View.OnClickListener() {
                public void onClick(View v) { openWebConsole(); }
            });
            Button bRefresh = button("刷新状态", Color.parseColor("#E4E6E1"), Color.parseColor("#111111"), new View.OnClickListener() {
                public void onClick(View v) { refreshStatusBanner(); Toast.makeText(MainActivity.this, "已刷新", Toast.LENGTH_SHORT).show(); }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(this, 165), LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.setMargins(dp(this, 12), 0, 0, 0);
            topBar.addView(bRefresh, blp);
            topBar.addView(bWeb, blp);
        }
        root.addView(topBar);

        statusBanner = tv("", 16, Color.WHITE, Typeface.BOLD);
        statusBanner.setPadding(dp(this, 16), dp(this, 8), dp(this, 16), dp(this, 8));
        statusBanner.setBackground(bg(Color.parseColor("#1D6F42"), 10));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sbLp.setMargins(0, dp(this, 8), 0, dp(this, 8));
        root.addView(statusBanner, sbLp);

        String ip = localIp();
        urlBanner = tv("", 14, Color.parseColor("#1F2937"), 0);
        urlBanner.setPadding(dp(this, 16), dp(this, 6), dp(this, 16), dp(this, 6));
        urlBanner.setBackground(bg(Color.parseColor("#E6E8E2"), 10));
        urlBanner.setText("局域网实时控制台： http://" + (ip.isEmpty() ? "<本机IP>" : ip) + ":" + cfg.httpPort + "/     ｜     电脑/手机网页配置： http://" + (ip.isEmpty() ? "<本机IP>" : ip) + ":" + cfg.httpPort + "/settings");
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ubLp.setMargins(0, 0, 0, dp(this, 10));
        root.addView(urlBanner, ubLp);

        if (wide) {
            LinearLayout cols = new LinearLayout(this);
            cols.setOrientation(LinearLayout.HORIZONTAL);
            leftCol = new LinearLayout(this); leftCol.setOrientation(LinearLayout.VERTICAL);
            rightCol = new LinearLayout(this); rightCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            rl.setMargins(dp(this, 20), 0, 0, 0);
            cols.addView(leftCol, ll);
            cols.addView(rightCol, rl);
            root.addView(cols);
        } else {
            leftCol = new LinearLayout(this); leftCol.setOrientation(LinearLayout.VERTICAL);
            rightCol = new LinearLayout(this); rightCol.setOrientation(LinearLayout.VERTICAL);
            root.addView(leftCol);
            root.addView(rightCol);
        }

        // ===== 左栏：① 密钥 + ② 蓝牙设备 =====
        LinearLayout c1 = cardIn(leftCol);
        c1.addView(tv("① 马桶加密参数（必填）", 19, Color.parseColor("#111111"), Typeface.BOLD));
        c1.addView(tv("来自涂鸦云端的 localKey 与 deviceId，只保存在本机私有存储中", 12, Color.parseColor("#787870"), 0));

        LinearLayout keyWrap = new LinearLayout(this);
        keyWrap.setOrientation(LinearLayout.HORIZONTAL);
        keyWrap.setGravity(Gravity.BOTTOM);
        LinearLayout keyInner = new LinearLayout(this); keyInner.setOrientation(LinearLayout.VERTICAL);
        etKey = addField(keyInner, "localKey（16 位字符）", "16 位 localKey", cfg.localKey, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etKey.setTransformationMethod(new android.text.method.PasswordTransformationMethod());
        keyWrap.addView(keyInner, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final Button bShowKey = button("显示", Color.parseColor("#EAECE6"), Color.parseColor("#222222"), null);
        bShowKey.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean isPw = (etKey.getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) == InputType.TYPE_TEXT_VARIATION_PASSWORD;
                if (isPw) {
                    etKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                    etKey.setTransformationMethod(android.text.method.HideReturnsTransformationMethod.getInstance());
                    bShowKey.setText("隐藏");
                } else {
                    etKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                    etKey.setTransformationMethod(new android.text.method.PasswordTransformationMethod());
                    bShowKey.setText("显示");
                }
                etKey.clearFocus();
                etDid.clearFocus();
                etMac.clearFocus();
            }
        });
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(dp(this, 80), LinearLayout.LayoutParams.WRAP_CONTENT);
        skLp.setMargins(0, 0, 0, dp(this, 10));
        skLp.setMarginStart(dp(this, 10));
        keyWrap.addView(bShowKey, skLp);
        c1.addView(keyWrap);

        LinearLayout rowIds = new LinearLayout(this);
        rowIds.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout colDid = new LinearLayout(this); colDid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout colUu = new LinearLayout(this); colUu.setOrientation(LinearLayout.VERTICAL);
        rowIds.addView(colDid, new LinearLayout.LayoutParams(wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, wide ? 1f : 0f));
        LinearLayout.LayoutParams uuLp = new LinearLayout.LayoutParams(wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, wide ? 1f : 0f);
        if (wide) uuLp.setMarginStart(dp(this, 14));
        rowIds.addView(colUu, uuLp);
        etDid = addField(colDid, "deviceId（设备 ID）", "22 位涂鸦设备 ID", cfg.deviceId, InputType.TYPE_CLASS_TEXT);
        etUuid = addField(colUu, "uuid（可留空，默认用 deviceId）", "留空即可", cfg.uuid, InputType.TYPE_CLASS_TEXT);
        c1.addView(rowIds);

        // Card 2
        LinearLayout c2 = cardIn(leftCol);
        c2.addView(tv("② 目标蓝牙设备", 19, Color.parseColor("#111111"), Typeface.BOLD));
        etMac = addField(c2, "目标 MAC 地址（建议绑定，防止连错邻居同名设备）", "例如 AA:BB:CC:DD:EE:FF，留空按广播名匹配", cfg.targetMac, InputType.TYPE_CLASS_TEXT);

        LinearLayout scanRow = new LinearLayout(this);
        scanRow.setOrientation(LinearLayout.HORIZONTAL);
        Button bScan = button("扫描附近蓝牙设备", Color.parseColor("#1C1C1B"), Color.WHITE, new View.OnClickListener() {
            public void onClick(View v) {
                if (GatewayService.INSTANCE != null) GatewayService.INSTANCE.startBleDiscoveryFromUi();
                startScanUiPoll();
            }
        });
        Button bPicker = button("列表选择绑定", Color.parseColor("#EAECE6"), Color.parseColor("#111111"), new View.OnClickListener() {
            public void onClick(View v) { showScanPickerDialog(); }
        });
        scanRow.addView(bScan, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams pkLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        pkLp.setMarginStart(dp(this, 12));
        scanRow.addView(bPicker, pkLp);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        srLp.setMargins(0, 0, 0, dp(this, 10));
        scanRow.setLayoutParams(srLp);
        c2.addView(scanRow);

        scanListBox = new LinearLayout(this);
        scanListBox.setOrientation(LinearLayout.VERTICAL);
        scanListBox.addView(tv("点「扫描附近蓝牙设备」可查看周边设备并一键绑定（不影响已连接的马桶）", 12, Color.parseColor("#787870"), 0));
        c2.addView(scanListBox);

        LinearLayout rowAdv = new LinearLayout(this);
        rowAdv.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout cAdv1 = new LinearLayout(this); cAdv1.setOrientation(LinearLayout.VERTICAL);
        LinearLayout cAdv2 = new LinearLayout(this); cAdv2.setOrientation(LinearLayout.VERTICAL);
        rowAdv.addView(cAdv1, new LinearLayout.LayoutParams(wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, wide ? 1f : 0f));
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, wide ? 0.55f : 0f);
        if (wide) r2lp.setMarginStart(dp(this, 14));
        rowAdv.addView(cAdv2, r2lp);
        etAdvName = addField(cAdv1, "蓝牙广播名（未绑 MAC 时兜底匹配）", "默认 TY", cfg.advName, InputType.TYPE_CLASS_TEXT);
        etRssi = addField(cAdv2, "最低信号强度 RSSI (dBm)", "默认 -82", String.valueOf(cfg.minRssi), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        c2.addView(rowAdv);

        // ===== 右栏：③ HTTP 与重连 + ④ 显示分辨率 + ⑤ 保存按钮 =====
        LinearLayout c3 = cardIn(rightCol);
        c3.addView(tv("③ HTTP 端口与连接策略", 19, Color.parseColor("#111111"), Typeface.BOLD));

        LinearLayout rowPort = new LinearLayout(this);
        rowPort.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout pColA = new LinearLayout(this); pColA.setOrientation(LinearLayout.VERTICAL);
        LinearLayout pColB = new LinearLayout(this); pColB.setOrientation(LinearLayout.VERTICAL);
        rowPort.addView(pColA, new LinearLayout.LayoutParams(wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (wide) pbLp.setMarginStart(dp(this, 14));
        rowPort.addView(pColB, pbLp);
        etPort = addField(pColA, "HTTP 服务端口（默认 8765）", "1024~65535", String.valueOf(cfg.httpPort), InputType.TYPE_CLASS_NUMBER);
        etReconSec = addField(pColB, "自动重连间隔（秒）", "默认 3", String.valueOf(cfg.reconnectDelaySec), InputType.TYPE_CLASS_NUMBER);
        c3.addView(rowPort);

        swRecon = new Switch(this);
        swRecon.setText("断线自动重连（推荐开启）");
        swRecon.setTextSize(15);
        swRecon.setChecked(cfg.autoReconnect);
        swRecon.setPadding(0, dp(this, 2), 0, dp(this, 2));
        c3.addView(swRecon);

        swBoot = new Switch(this);
        swBoot.setText("开机自启动（机顶盒重启后自动启动网关）");
        swBoot.setTextSize(15);
        swBoot.setChecked(cfg.autoBoot);
        swBoot.setPadding(0, dp(this, 2), 0, dp(this, 6));
        c3.addView(swBoot);

        etLabel = addField(c3, "设备显示备注（可选）", "例如：主卫马桶", cfg.deviceLabel, InputType.TYPE_CLASS_TEXT);

        // Save actions
        LinearLayout saveCard = cardIn(rightCol);
        LinearLayout rowSave = new LinearLayout(this);
        rowSave.setOrientation(LinearLayout.HORIZONTAL);
        Button bSave = button("保存配置并生效", Color.parseColor("#1D6F42"), Color.WHITE, new View.OnClickListener() {
            public void onClick(View v) { saveFromFields(true); }
        });
        rowSave.addView(bSave, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f));
        LinearLayout.LayoutParams opLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        opLp.setMarginStart(dp(this, 12));
        Button bRecon = button("重新连接马桶", Color.parseColor("#EAECE6"), Color.parseColor("#111111"), new View.OnClickListener() {
            public void onClick(View v) {
                if (GatewayService.INSTANCE != null) GatewayService.INSTANCE.reconnectNow();
                Toast.makeText(MainActivity.this, "正在重新扫描连接马桶…", Toast.LENGTH_SHORT).show();
            }
        });
        rowSave.addView(bRecon, opLp);
        saveCard.addView(rowSave);

        if (!wide) {
            LinearLayout topBtns = cardIn(rightCol);
            LinearLayout tr = new LinearLayout(this);
            tr.setOrientation(LinearLayout.HORIZONTAL);
            tr.addView(button("打开网页控制台", Color.parseColor("#EAECE6"), Color.BLACK, new View.OnClickListener() {
                public void onClick(View v) { openWebConsole(); }
            }), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            topBtns.addView(tr);
        }

        refreshStatusBanner();
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int wDp = newConfig.screenWidthDp;
        boolean wide = wDp >= 800;
        if (wide != lastWide) {
            // Preserve user input before rebuilding layout
            AppConfig tmp = AppConfig.load(this);
            tmp.merge(collectMap());
            tmp.save(this);
            buildUi();
        }
    }

    private Map<String, String> collectMap() {
        Map<String, String> m = new HashMap<>();
        if (etKey == null) return m;
        m.put("localKey", etKey.getText().toString());
        m.put("deviceId", etDid.getText().toString());
        m.put("uuid", etUuid.getText().toString());
        m.put("targetMac", etMac.getText().toString());
        m.put("advName", etAdvName.getText().toString());
        m.put("minRssi", etRssi.getText().toString());
        m.put("httpPort", etPort.getText().toString());
        m.put("reconnectDelaySec", etReconSec.getText().toString());
        m.put("autoReconnect", String.valueOf(swRecon.isChecked()));
        m.put("autoBoot", String.valueOf(swBoot.isChecked()));
                m.put("deviceLabel", etLabel.getText().toString());
        return m;
    }

    private void saveFromFields(boolean reconnect) {
        AppConfig next = AppConfig.load(this);
        next.merge(collectMap());
        String err = next.validate();
        if (err != null) {
            Toast.makeText(this, "参数有误：" + err, Toast.LENGTH_LONG).show();
            return;
        }
        next.save(this);
        cfg = next;
        if (GatewayService.INSTANCE != null) GatewayService.INSTANCE.applyConfigFromUi(next, reconnect);
        Toast.makeText(this, next.hasBleCredentials() ? "配置已保存并生效" : "配置已保存（请补充完整 localKey 和 deviceId 才能连接蓝牙）", Toast.LENGTH_LONG).show();
        refreshStatusBanner();
    }

    private void openWebConsole() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:" + cfg.httpPort + "/")));
        } catch (Exception e) {
            Toast.makeText(this, "本机无浏览器，可在同一局域网的电脑或手机浏览器访问上方地址", Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onConfigChanged(final AppConfig newCfg) {
        uiHandler.post(new Runnable() { public void run() {
            cfg = newCfg;
            if (urlBanner != null) {
                String ip = localIp();
                urlBanner.setText("局域网实时控制台： http://" + (ip.isEmpty() ? "<本机IP>" : ip) + ":" + cfg.httpPort + "/     ｜     电脑/手机网页配置： http://" + (ip.isEmpty() ? "<本机IP>" : ip) + ":" + cfg.httpPort + "/settings");
            }
            if (etMac != null && !etMac.hasFocus() && !etMac.getText().toString().equals(cfg.targetMac)) etMac.setText(cfg.targetMac);
            refreshStatusBanner();
        }});
    }

    private void clearFieldSelections() {
        EditText[] eds = {etKey, etDid, etUuid, etMac, etAdvName, etRssi, etPort, etReconSec, etLabel};
        for (EditText e : eds) {
            if (e != null) {
                e.clearFocus();
                try { e.setSelection(0, 0); } catch (Exception ignored) {}
            }
        }
    }

    private void refreshStatusBanner() {
        if (statusBanner == null) return;
        GatewayService gs = GatewayService.INSTANCE;
        String st = gs != null ? GatewayService.state : "STARTING";
        boolean paired = gs != null && gs.isPairedSafe();
        String color = paired ? "#1D6F42" : (st.startsWith("PAIR") || st.startsWith("HS_") ? "#B45309" : "#52525B");
        statusBanner.setBackground(bg(Color.parseColor(color), 10));
        String extra = (gs != null && gs.lastErrorSafe().length() > 0 && !paired) ? ("\n" + gs.lastErrorSafe()) : "";
        statusBanner.setText("网关状态：" + (paired ? "READY（已连接并配对马桶）" : st + "（未就绪）") + extra);
    }

    private void startScanUiPoll() {
        scanListBox.removeAllViews();
        scanListBox.addView(tv("正在后台扫描附近蓝牙设备（不影响当前连接）…", 13, Color.parseColor("#1D6F42"), 0));
        uiHandler.postDelayed(new Runnable() { public void run() { renderScanList(); } }, 2500);
        uiHandler.postDelayed(new Runnable() { public void run() { renderScanList(); } }, 7000);
    }

    private void renderScanList() {
        if (scanListBox == null) return;
        List<GatewayService.ScanEntry> items = GatewayService.getScanEntriesSafe();
        scanListBox.removeAllViews();
        if (items.isEmpty()) {
            scanListBox.addView(tv("暂未发现附近蓝牙设备，请确认目标设备处于可发现状态。", 13, Color.parseColor("#777770"), 0));
            return;
        }
        int maxShow = Math.min(items.size(), 6);
        for (int idx = 0; idx < maxShow; idx++) {
            final GatewayService.ScanEntry e = items.get(idx);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(this, 2), 0, dp(this, 2));
            TextView info = tv(e.name + "  (" + e.rssi + " dBm)   " + e.mac, 13, Color.parseColor("#222222"), 0);
            row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Button bind = button("绑定", Color.parseColor("#222222"), Color.WHITE, new View.OnClickListener() {
                public void onClick(View v) { confirmBind(e); }
            });
            row.addView(bind, new LinearLayout.LayoutParams(dp(this, 84), LinearLayout.LayoutParams.WRAP_CONTENT));
            scanListBox.addView(row);
        }
    }

    private void confirmBind(final GatewayService.ScanEntry e) {
        new AlertDialog.Builder(this)
            .setTitle("绑定这台蓝牙设备？")
            .setMessage("名称：" + e.name + "\nMAC：" + e.mac + "\n\n确认后将目标 MAC 设为该地址并立即重连。")
            .setPositiveButton("确认绑定", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    etMac.setText(e.mac);
                    if (e.name != null && !e.name.equals("(未命名)")) etAdvName.setText(e.name);
                    saveFromFields(true);
                }
            })
            .setNegativeButton("取消", null)
            .show();
    }

    private void showScanPickerDialog() {
        final List<GatewayService.ScanEntry> items = GatewayService.getScanEntriesSafe();
        if (items.isEmpty()) {
            Toast.makeText(this, "还没有扫描结果，请先点「扫描附近蓝牙设备」", Toast.LENGTH_LONG).show();
            return;
        }
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) labels[i] = items.get(i).name + " (" + items.get(i).rssi + " dBm)  " + items.get(i).mac;
        new AlertDialog.Builder(this)
            .setTitle("选择要绑定的蓝牙设备")
            .setItems(labels, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) { confirmBind(items.get(which)); }
            })
            .setNegativeButton("取消", null)
            .show();
    }

    private String localIp() {
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress ia = addrs.nextElement();
                    if (!ia.isLoopbackAddress() && ia instanceof Inet4Address) return ia.getHostAddress();
                }
            }
        } catch (Exception ignored) {}
        return "";
    }



    private final Runnable ticker = new Runnable() {
        public void run() {
            refreshStatusBanner();
            uiHandler.postDelayed(this, 4000);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        View cur = getCurrentFocus();
        if (cur != null) cur.clearFocus();
        clearFieldSelections();
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        uiHandler.removeCallbacks(ticker);
        uiHandler.post(ticker);
    }
    @Override protected void onPause() { uiHandler.removeCallbacks(ticker); super.onPause(); }

    @Override protected void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        if (GatewayService.uiListener == this) GatewayService.uiListener = null;
        super.onDestroy();
    }
}
