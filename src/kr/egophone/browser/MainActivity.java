package kr.egophone.browser;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class MainActivity extends Activity {
    final Handler ui = new Handler(Looper.getMainLooper());
    final List<Page> tabs = new ArrayList<Page>();
    volatile int cur = 0;
    volatile boolean manual = false;
    String pass;
    String ip = "?";
    FrameLayout box;
    TextView status;
    Button takeBtn;
    HttpServer http;
    static MainActivity inst;
    volatile String relayBase = "";
    volatile String relayKey = "";
    volatile String relayState = "꺼짐";
    static volatile boolean relayRunning = false;
    volatile String ddnsSub = "";
    volatile String ddnsToken = "";
    volatile String ddnsState = "";
    volatile String upnpState = "";
    static volatile boolean ddnsRunning = false;
    volatile String tunnelUrl = "";
    volatile String tunnelState = "";
    volatile boolean tunnelRunning = false;
    volatile Process tunnelProc;
    volatile boolean copiedOnce = false;
    volatile String tunnelLast = "";
    volatile String tunnelLog = "";
    volatile boolean tunnelWanted = false;
    volatile int tunnelExit = 0;
    volatile String lastReadyUrl = "";
    volatile String lastLifecycle = "";
    static long lastAlertAt = 0;
    static final int REQ_FILE = 10001;
    static final int MAX_TABS = 5;
    ValueCallback<Uri[]> filePathCallback;

    static class Page {
        WebView wv;
        volatile CountDownLatch loaded = new CountDownLatch(1);
        volatile String url = "about:blank";
        Page(WebView w) { wv = w; }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        inst = this;
        pass = getSharedPreferences("cfg", MODE_PRIVATE).getString("pass", null);
        if (pass == null) {
            byte[] r = new byte[18];
            new SecureRandom().nextBytes(r);
            pass = Base64.encodeToString(r, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("pass", pass).apply();
        }
        ip = localIp();
        relayBase = getSharedPreferences("cfg", MODE_PRIVATE).getString("relay", "");
        relayKey = getSharedPreferences("cfg", MODE_PRIVATE).getString("rkey", "");
        ddnsSub = getSharedPreferences("cfg", MODE_PRIVATE).getString("ddnsSub", "");
        ddnsToken = getSharedPreferences("cfg", MODE_PRIVATE).getString("ddnsToken", "");
        applyRelayIntent(getIntent());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        status.setTextSize(12);

        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(6), 0, dp(6), 0);
        takeBtn = new Button(this);
        takeBtn.setText("내가 조작");
        takeBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggleTake(); } });
        applyPrimary(takeBtn);
        bar.addView(takeBtn, btnLp(dp(2)));
        Button nb = new Button(this);
        nb.setText("새 탭");
        nb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { createTab("about:blank"); } });
        applySecondary(nb);
        bar.addView(nb, btnLp(dp(8)));
        Button cb = new Button(this);
        cb.setText("탭 닫기");
        cb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeTab(cur); } });
        applySecondary(cb);
        bar.addView(cb, btnLp(dp(6)));
        Button tb2 = new Button(this);
        tb2.setText("정리");
        tb2.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { tidyTabs(); } });
        applySecondary(tb2);
        bar.addView(tb2, btnLp(dp(6)));
        Button eb = new Button(this);
        eb.setText("외부");
        eb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openExternalSettings(); } });
        applySecondary(eb);
        bar.addView(eb, btnLp(dp(6)));
        hsv.addView(bar);
        root.addView(hsv);
        box = new FrameLayout(this);
        root.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        createTabUi("about:blank");
        refreshStatus();
        startForegroundService(new Intent(this, KeepAliveService.class));
        if (http == null) { http = new HttpServer(this); http.start(); }
        if (relayKey.length() > 0 && relayBase.length() > 0) startRelay();
        if (ddnsSub.length() > 0 && ddnsToken.length() > 0) startDdns();
        if (ddnsSub.length() > 0) startUpnp();
        if ("1".equals(getSharedPreferences("cfg", MODE_PRIVATE).getString("tunnel", "0"))) startTunnel();
        maybeAskBattery();
    }

    boolean batteryFree() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable t) { return true; }
    }

    void openBatterySettings() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(android.net.Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))); } catch (Throwable x) { }
        }
    }

    void maybeAskBattery() {
        if (batteryFree()) return;
        if ("1".equals(getSharedPreferences("cfg", MODE_PRIVATE).getString("asked_batt", "0"))) return;
        getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("asked_batt", "1").apply();
        new android.app.AlertDialog.Builder(this)
            .setTitle("백그라운드 유지 설정")
            .setMessage("피클 등 다른 앱으로 넘어가도 터널이 끊기지 않게 하려면 '배터리 최적화 예외(삼성: 제한 없음)'를 켜주세요.")
            .setPositiveButton("설정 열기", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) { openBatterySettings(); }
            })
            .setNegativeButton("나중에", null)
            .show();
    }

    void startTunnel() {
        if (tunnelRunning) return;
        tunnelWanted = true;
        try { getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); } catch (Throwable t) { }
        tunnelRunning = true;
        tunnelState = "시작중";
        ui.post(new Runnable() { public void run() { refreshStatus(); } });
        Thread t = new Thread(new Runnable() { public void run() {
            int ec = -1;
            try {
                String bin = getApplicationInfo().nativeLibraryDir + "/libcloudflared.so";
                tunnelLast = "실행: " + bin;
                tunnelLog = "";
                ProcessBuilder pb = new ProcessBuilder(bin, "tunnel", "--no-autoupdate", "--protocol", "http2", "--url", "http://127.0.0.1:8787");
                pb.redirectErrorStream(true);
                pb.environment().put("HOME", getFilesDir().getAbsolutePath());
                final Process p = pb.start();
                tunnelProc = p;
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                Pattern pat = Pattern.compile("https://[a-z0-9-]+\\.trycloudflare\\.com");
                String line;
                while ((line = r.readLine()) != null) {
                    tunnelLast = line.length() > 200 ? line.substring(0, 200) : line;
                    tunnelLog = (tunnelLog.length() > 3000 ? tunnelLog.substring(tunnelLog.length() - 2500) : tunnelLog) + line + "\n";
                    Matcher m = pat.matcher(line);
                    if (m.find()) {
                        tunnelUrl = m.group();
                        if (!"연결됨".equals(tunnelState)) tunnelState = "주소 발급 · 연결 중";
                        ui.post(new Runnable() { public void run() { refreshStatus(); } });
                    }
                    if (line.contains("Registered tunnel connection") && !"연결됨".equals(tunnelState) && !tunnelState.startsWith("DNS")) {
                        tunnelState = "DNS 전파 확인 중";
                        waitDnsReady(tunnelUrl);
                        ui.post(new Runnable() { public void run() { refreshStatus(); } });
                    }
                }
                ec = p.waitFor();
            } catch (Throwable e) {
                tunnelState = "오류: " + e.getClass().getSimpleName() + " " + e.getMessage();
            }
            boolean wasReady = "연결됨".equals(tunnelState);
            tunnelUrl = "";
            tunnelRunning = false;
            if (!tunnelState.startsWith("오류")) tunnelState = "종료(코드 " + ec + ")";
            tunnelExit = ec;
            if (tunnelWanted) {
                copiedOnce = false;
                tunnelState = tunnelState + " → 재시작 대기";
                if (wasReady) alert("외부 터널이 끊겼어요", "다시 연결 중 — 새 주소가 나오면 다시 복사돼요", 30000);
                ui.postDelayed(new Runnable() { public void run() { startTunnel(); } }, 4000);
            }
            ui.post(new Runnable() { public void run() { refreshStatus(); } });
        } });
        t.setDaemon(true);
        t.start();
    }

    void notifyOnly(String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("ego") == null)
                nm.createNotificationChannel(new NotificationChannel("ego", "폰 브라우저", NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(this, "ego")
                .setContentTitle(title).setContentText(text)
                .setSmallIcon(android.R.drawable.ic_dialog_info).setContentIntent(pi).setAutoCancel(true).build();
            nm.notify((int) (System.currentTimeMillis() & 0x7fffffff), n);
        } catch (Throwable t) { }
    }

    void alert(String title, String text, long throttleMs) {
        long now = System.currentTimeMillis();
        if (now - lastAlertAt < throttleMs) return;
        lastAlertAt = now;
        ui.post(new Runnable() { public void run() {
            try { Toast.makeText(MainActivity.this, title + " — " + text, Toast.LENGTH_LONG).show(); } catch (Throwable t) { }
            notifyOnly(title, text);
        } });
    }

    boolean dnsOk(String host) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://cloudflare-dns.com/dns-query?name=" + URLEncoder.encode(host, "UTF-8") + "&type=A").openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("accept", "application/dns-json");
            if (c.getResponseCode() != 200) { c.disconnect(); return false; }
            String s = readAll(c.getInputStream());
            c.disconnect();
            return new JSONObject(s).optInt("Status", 3) == 0;
        } catch (Throwable e) { return false; }
    }

    void waitDnsReady(final String url) {
        Thread t = new Thread(new Runnable() { public void run() {
            String host = url.replace("https://", "").replace("http://", "");
            for (int i = 0; tunnelRunning; i++) {
                if (!url.equals(tunnelUrl)) return;
                if (dnsOk(host)) {
                    tunnelState = "연결됨";
                    boolean changed = lastReadyUrl.length() > 0 && !lastReadyUrl.equals(url);
                    lastReadyUrl = url;
                    if (!copiedOnce) { copiedOnce = true; copyInstructions(); }
                    if (changed) alert("외부 주소가 바뀌었어요", "새 안내문을 클립보드에 복사했어요", 3000);
                    else alert("외부 접속 준비 완료", "안내문을 클립보드에 복사했어요", 3000);
                    ui.post(new Runnable() { public void run() { refreshStatus(); } });
                    return;
                }
                int sec = i * 5;
                tunnelState = "DNS 전파 대기 " + (sec / 60) + ":" + String.format("%02d", sec % 60);
                ui.post(new Runnable() { public void run() { refreshStatus(); } });
                try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
            }
        } });
        t.setDaemon(true);
        t.start();
    }

    boolean readyToCopy() {
        if (tunnelRunning || tunnelUrl.length() > 0 || tunnelState.length() > 0) return "연결됨".equals(tunnelState);
        if (ddnsSub.length() > 0) return "OK".equals(ddnsState);
        return true;
    }

    void stopTunnel() {
        tunnelWanted = false;
        try { getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); } catch (Throwable t) { }
        getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("tunnel", "0").apply();
        tunnelRunning = false;
        try { if (tunnelProc != null) tunnelProc.destroy(); } catch (Throwable e) { }
        tunnelUrl = "";
        tunnelState = "꺼짐";
        copiedOnce = false;
        refreshStatus();
    }

    String currentBaseUrl() {
        if (tunnelUrl.length() > 0) return tunnelUrl;
        if (ddnsSub.length() > 0) return "http://" + ddnsSub + ".duckdns.org:8787";
        return "http://" + ip + ":8787";
    }

    void copyInstructions() {
        String u = currentBaseUrl();
        String authUrl = u.replace("://", "://ego:" + pass + "@");
        String txt = "[폰 브라우저 사용 안내]\n"
            + "주소: " + u + "\n"
            + "인증: HTTP Basic (아이디 anything 또는 아무거나 / 비번 " + pass + ")\n"
            + "URL에 인증 넣기: " + authUrl + " (예: " + authUrl + "/health)\n"
            + "상태 확인: GET " + u + "/health\n"
            + "명령: POST " + u + "/cmd , Content-Type: application/json\n"
            + "  {\"action\":\"goto\",\"url\":\"https://example.com\"}  → {ok,loaded,url,title}\n"
            + "  {\"action\":\"snapshot\"}  → {url,title,text}\n"
            + "  {\"action\":\"eval\",\"js\":\"document.title\"}  → {value}\n"
            + "  {\"action\":\"click\",\"selector\":\"#id\"}\n"
            + "  {\"action\":\"type\",\"selector\":\"#id\",\"text\":\"문자열\"}\n"
            + "  {\"action\":\"shot\"}  → {image:\"<base64 jpeg>\"}\n"
            + "  {\"action\":\"tabNew\",\"url\":\"...\"} / {\"action\":\"tabSelect\",\"x\":0} / {\"action\":\"tabClose\",\"x\":0} / {\"action\":\"tabTidy\"} / {\"action\":\"state\"}\n"
            + "  {\"action\":\"take\"} 사용자에게 조작 넘김 / {\"action\":\"give\"} AI 재개\n"
            + "규칙: 로그인·캡차는 take 호출 → 사용자가 폰에서 직접 조작 → give → snapshot으로 확인. 비밀번호는 묻거나 입력하지 말 것. manual 중 다른 명령은 {\"ok\":false,\"error\":\"manual\"}. 폰이 꺼지면 응답이 없으니 status로 확인.\n";
        ui.post(new Runnable() { public void run() {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("ego-instructions", txt));
                Toast.makeText(MainActivity.this, "사용법을 클립보드에 복사했어요 — 피클에 붙여넣으세요", Toast.LENGTH_LONG).show();
            } catch (Throwable e) { }
            refreshStatus();
        } });
    }

    void startUpnp() {
        Thread t = new Thread(new Runnable() { public void run() {
            upnpState = Upnp.mapPort(MainActivity.this, 8787, ip);
            ui.post(new Runnable() { public void run() { refreshStatus(); } });
        } });
        t.setDaemon(true);
        t.start();
    }

    void ddnsUpdateOnce() {
        final String sub = ddnsSub, tok = ddnsToken;
        if (sub.length() == 0 || tok.length() == 0) return;
        Thread t = new Thread(new Runnable() { public void run() {
            try {
                String u = "https://www.duckdns.org/update?domains=" + URLEncoder.encode(sub, "UTF-8")
                    + "&token=" + URLEncoder.encode(tok, "UTF-8") + "&ip=";
                HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(10000);
                int code = c.getResponseCode();
                String r = code == 200 ? readAll(c.getInputStream()).trim() : ("HTTP " + code);
                ddnsState = r.startsWith("OK") ? "OK" : r;
                c.disconnect();
            } catch (Throwable e) {
                ddnsState = "오류";
            }
            ui.post(new Runnable() { public void run() { refreshStatus(); } });
        } });
        t.setDaemon(true);
        t.start();
    }

    void startDdns() {
        if (ddnsRunning) return;
        ddnsRunning = true;
        Thread t = new Thread(new Runnable() { public void run() {
            while (ddnsRunning) {
                if (ddnsSub.length() > 0 && ddnsToken.length() > 0) ddnsUpdateOnce();
                try { Thread.sleep(300000); } catch (InterruptedException e) { break; }
            }
            ddnsRunning = false;
        } });
        t.setDaemon(true);
        t.start();
    }

    void openExternalSettings() {
        final android.widget.EditText sub = new android.widget.EditText(this);
        sub.setHint("DuckDNS 이름 (예: myphone — myphone.duckdns.org)");
        sub.setSingleLine(true);
        sub.setText(ddnsSub);
        final android.widget.EditText tok = new android.widget.EditText(this);
        tok.setHint("DuckDNS 토큰");
        tok.setSingleLine(true);
        tok.setText(ddnsToken);
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(32, 24, 32, 8);
        lay.addView(sub);
        lay.addView(tok);
        final Button tb = new Button(this);
        tb.setText(tunnelRunning ? "Cloudflare 자동 터널 끄기" : "Cloudflare 자동 터널 켜기");
        tb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (tunnelRunning) stopTunnel();
            else {
                getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("tunnel", "1").apply();
                startTunnel();
                Toast.makeText(MainActivity.this, "터널 시작 중...", Toast.LENGTH_SHORT).show();
            }
            refreshStatus();
        } });
        lay.addView(tb);
        final TextView tl = new TextView(this);
        tl.setText("터널: " + (tunnelUrl.length() > 0 ? tunnelUrl : (tunnelState.length() > 0 ? tunnelState : "꺼짐")));
        lay.addView(tl);
        final Button cb2 = new Button(this);
        cb2.setText("주소·사용법 클립보드 복사");
        cb2.setEnabled(false);
        cb2.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { copyInstructions(); } });
        lay.addView(cb2);
        Button bb = new Button(this);
        bb.setText(batteryFree() ? "배터리 최적화 예외: 켜짐 ✓" : "배터리 최적화 예외 켜기 (백그라운드 유지)");
        bb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openBatterySettings(); } });
        lay.addView(bb);
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
            .setTitle("외부 접속 (DuckDNS + 공유기 포트)")
            .setView(lay)
            .setPositiveButton("저장·갱신", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    String s = sub.getText().toString().trim().toLowerCase();
                    String k = tok.getText().toString().trim();
                    if (s.length() > 0 && !s.matches("[a-z0-9-]+")) { refreshStatus(); return; }
                    ddnsSub = s;
                    ddnsToken = k;
                    getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("ddnsSub", s).putString("ddnsToken", k).apply();
                    if (s.length() > 0) { startDdns(); ddnsUpdateOnce(); startUpnp(); }
                    ui.post(new Runnable() { public void run() { refreshStatus(); } });
                }
            })
            .setNeutralButton("포트 열기(UPnP)", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) { startUpnp(); }
            })
            .setNegativeButton("닫기", null)
            .create();
        final Runnable tick = new Runnable() { public void run() {
            if (!dlg.isShowing()) return;
            String line = tunnelUrl.length() > 0 ? tunnelUrl : (tunnelState.length() > 0 ? tunnelState : "꺼짐");
            if (!"연결됨".equals(tunnelState)) line += " [" + tunnelState + "]";
            if (!"연결됨".equals(tunnelState) && tunnelLast.length() > 0) line += "\n" + tunnelLast;
            tl.setText("터널: " + line);
            boolean rd = readyToCopy();
            cb2.setEnabled(rd);
            cb2.setText(rd ? "주소·사용법 클립보드 복사" : "준비 중… (준비되면 자동 복사 · 여기서도 복사 가능)");
            tb.setText(tunnelRunning ? "Cloudflare 자동 터널 끄기" : "Cloudflare 자동 터널 켜기");
            ui.postDelayed(this, 700);
        } };
        dlg.show();
        ui.post(tick);
    }

    Button compact(Button b) {
        b.setTextSize(13);
        b.setPadding(12, 4, 12, 4);
        b.setMinimumWidth(0);
        b.setMinWidth(0);
        b.setMinimumHeight(0);
        b.setMinHeight(0);
        return b;
    }

    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density); }

    android.graphics.drawable.GradientDrawable pill(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(22));
        return g;
    }

    ViewGroup.MarginLayoutParams btnLp(int leftMargin) {
        ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        lp.setMargins(leftMargin, dp(4), 0, dp(4));
        return lp;
    }

    void applyPrimary(Button b) {
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        b.setTextColor(0xFFFFFFFF);
        b.setBackground(pill(0xFFFF8A00));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setMinimumWidth(0);
        b.setMinWidth(0);
        b.setStateListAnimator(null);
    }

    void applySecondary(Button b) {
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(0xFFE8E8E8);
        b.setBackground(pill(0xFF3B3B3B));
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setMinimumWidth(0);
        b.setMinWidth(0);
        b.setStateListAnimator(null);
    }

    void applyRelayIntent(Intent it) {
        if (it == null) return;
        String rb = it.getStringExtra("relay");
        String rk = it.getStringExtra("key");
        if (rb != null && rb.length() > 0) {
            relayBase = rb.trim();
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("relay", relayBase).apply();
        }
        if (rk != null && rk.length() > 0) {
            relayKey = rk.trim();
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("rkey", relayKey).apply();
        }
        String ds = it.getStringExtra("ddnsSub");
        String dt = it.getStringExtra("ddnsToken");
        if (ds != null && ds.length() > 0) {
            ddnsSub = ds.trim().toLowerCase();
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("ddnsSub", ddnsSub).apply();
        }
        if (dt != null && dt.length() > 0) {
            ddnsToken = dt.trim();
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("ddnsToken", ddnsToken).apply();
        }
        if ("1".equals(it.getStringExtra("tunnel"))) {
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("tunnel", "1").apply();
            startTunnel();
        }
    }

    @Override protected void onNewIntent(Intent it) {
        super.onNewIntent(it);
        applyRelayIntent(it);
        if (relayKey.length() > 0 && relayBase.length() > 0) startRelay();
        if (ddnsSub.length() > 0 && ddnsToken.length() > 0) startDdns();
        if (ddnsSub.length() > 0) startUpnp();
        ui.post(new Runnable() { public void run() { refreshStatus(); } });
    }

    static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    void startRelay() {
        if (relayRunning) return;
        relayRunning = true;
        Thread t = new Thread(new Runnable() { public void run() {
            while (relayRunning && relayKey.length() > 0) {
                try {
                    URL u = new URL(relayBase + "/next?k=" + URLEncoder.encode(relayKey, "UTF-8"));
                    HttpURLConnection c = (HttpURLConnection) u.openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("Accept", "application/json");
                    int code = c.getResponseCode();
                    if (code == 200) {
                        String s = readAll(c.getInputStream());
                        JSONObject o = new JSONObject(s);
                        relayState = "연결됨";
                        String id = o.isNull("id") ? null : o.optString("id", null);
                        if (id != null && id.length() > 0) {
                            JSONObject cmdObj = o.getJSONObject("cmd");
                            JSONObject res = relayExec(cmdObj);
                            postReply(id, res);
                        }
                    } else if (code == 401) {
                        relayState = "키 오류";
                        Thread.sleep(10000);
                    } else {
                        relayState = "대기(" + code + ")";
                        Thread.sleep(2000);
                    }
                    c.disconnect();
                    ui.post(new Runnable() { public void run() { refreshStatus(); } });
                } catch (Throwable e) {
                    relayState = "연결 대기";
                    ui.post(new Runnable() { public void run() { refreshStatus(); } });
                    try { Thread.sleep(3000); } catch (InterruptedException ie) { }
                }
            }
            relayRunning = false;
        } }, "egophone-relay");
        t.setDaemon(true);
        t.start();
    }

    void postReply(String id, JSONObject res) throws Exception {
        URL u = new URL(relayBase + "/reply?k=" + URLEncoder.encode(relayKey, "UTF-8"));
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        byte[] body = new JSONObject().put("id", id).put("res", res).toString().getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(body.length);
        OutputStream os = c.getOutputStream();
        os.write(body);
        os.close();
        c.getResponseCode();
        c.disconnect();
    }

    JSONObject relayExec(JSONObject req) {
        try {
            String a = req.optString("a", "");
            JSONObject m = req;
            if (a.length() > 0) {
                m = new JSONObject().put("action", a);
                if (a.equals("tab")) m.put("x", req.getInt("x"));
                if (a.equals("tap")) { m.put("x", req.getDouble("x")); m.put("y", req.getDouble("y")); }
                if (a.equals("text")) m.put("t", req.getString("t"));
                if (a.equals("key")) m.put("key", req.getString("t"));
                if (a.equals("scroll")) m.put("y", req.getDouble("y"));
                if (a.equals("go")) m.put("t", req.getString("t"));
            }
            String act0 = m.optString("action", "");
            boolean controlStyle = act0.equals("tab") || act0.equals("tap") || act0.equals("text") || act0.equals("key") || act0.equals("scroll") || act0.equals("go");
            boolean always = act0.equals("state") || act0.equals("take") || act0.equals("give");
            if (manual && !always && !controlStyle) return new JSONObject().put("ok", false).put("error", "manual");
            return cmd(m);
        } catch (Throwable e) {
            try { return new JSONObject().put("ok", false).put("error", String.valueOf(e.getMessage())); }
            catch (Exception x) { return new JSONObject(); }
        }
    }

    @Override protected void onResume() { super.onResume(); lastLifecycle = "resume " + System.currentTimeMillis(); }
    @Override protected void onPause() { lastLifecycle = "pause " + System.currentTimeMillis(); super.onPause(); }
    @Override protected void onStop() { lastLifecycle = "stop " + System.currentTimeMillis(); super.onStop(); }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            if (filePathCallback != null) {
                Uri[] out = null;
                if (res == RESULT_OK && data != null) {
                    ClipData cp = data.getClipData();
                    if (cp != null) {
                        int n = cp.getItemCount();
                        out = new Uri[n];
                        for (int i = 0; i < n; i++) out[i] = cp.getItemAt(i).getUri();
                    } else if (data.getData() != null) {
                        out = new Uri[]{ data.getData() };
                    }
                }
                try { filePathCallback.onReceiveValue(out); } catch (Throwable t) { }
                filePathCallback = null;
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override public void onBackPressed() {
        Page p = curPage();
        if (p != null && p.wv.canGoBack()) p.wv.goBack();
        // otherwise stay in the browser (AI may be using it)
    }

    @Override protected void onDestroy() {
        if (isFinishing()) {
            lastLifecycle = "destroy/finish " + System.currentTimeMillis();
            if (http != null) http.stop();
            stopService(new Intent(this, KeepAliveService.class));
            try { if (tunnelProc != null) tunnelProc.destroy(); } catch (Throwable e) { }
        }
        super.onDestroy();
    }

    String localIp() {
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface n = ifs.nextElement();
                if (!n.isUp() || n.isLoopback()) continue;
                Enumeration<InetAddress> as = n.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Throwable t) { }
        return "?";
    }

    void refreshStatus() {
        String ext;
        if (tunnelUrl.length() > 0) ext = tunnelUrl + " (터널)";
        else if (ddnsSub.length() > 0) ext = "http://" + ddnsSub + ".duckdns.org:8787" + (ddnsState.length() > 0 ? " (" + ddnsState + ")" : "");
        else ext = "외부 미설정";
        String port = upnpState.length() > 0 ? " · 포트 " + upnpState : "";
        String tun = (tunnelUrl.length() == 0 && tunnelState.length() > 0) ? " · 터널 " + tunnelState : "";
        status.setText((manual ? "내가 조작 중" : "AI 사용 중") + " · http://" + ip + ":8787 · ego/" + pass
            + "\n외부 " + ext + port + tun + " · 릴레이 " + relayState);
        takeBtn.setText(manual ? "AI에게 넘기기" : "내가 조작");
        takeBtn.setBackground(pill(manual ? 0xFF2E9E5B : 0xFFFF8A00));
    }

    void toggleTake() { setManual(!manual); }

    void setManual(boolean m) {
        manual = m;
        ui.post(new Runnable() { public void run() { refreshStatus(); } });
    }

    Page curPage() {
        synchronized (tabs) {
            if (tabs.isEmpty()) return null;
            int i = Math.max(0, Math.min(cur, tabs.size() - 1));
            return tabs.get(i);
        }
    }

    void createTabUi(String url) {
        int autoClosed = 0;
        synchronized (tabs) {
            while (tabs.size() >= MAX_TABS && tabs.size() > 1) {
                int victim = -1;
                for (int i = 0; i < tabs.size(); i++) { if (i != cur) { victim = i; break; } }
                if (victim < 0) break;
                Page vp = tabs.remove(victim);
                box.removeView(vp.wv);
                vp.wv.destroy();
                if (cur > victim) cur--;
                autoClosed++;
            }
        }
        if (autoClosed > 0) toast("탭이 많아 오래된 탭 " + autoClosed + "개 자동 정리했어요");
        WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));
        w.setBackgroundColor(Color.WHITE);
        w.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final Page p = new Page(w);
        w.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) { p.url = u; p.loaded.countDown(); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) { return false; }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) { try { filePathCallback.onReceiveValue(null); } catch (Throwable t) { } }
                filePathCallback = callback;
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    if (params != null && params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(Intent.createChooser(i, "파일 선택"), REQ_FILE);
                    return true;
                } catch (Throwable t) {
                    filePathCallback = null;
                    return false;
                }
            }
        });
        w.setDownloadListener(new DownloadListener() {
            public void onDownloadStart(String url, String ua, String cd, String mime, long len) { handleDownload(w, url, ua, cd, mime); }
        });
        w.addJavascriptInterface(new DlBridge(), "egoDownload");
        w.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) {
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN && !manual) {
                    setManual(true);
                    Toast.makeText(MainActivity.this, "직접 조작으로 전환했어요 — AI에게 넘기려면 상단 버튼", Toast.LENGTH_SHORT).show();
                }
                return false;
            }
        });
        box.addView(w);
        int idx;
        synchronized (tabs) { tabs.add(p); idx = tabs.size() - 1; }
        selectTabOnUi(idx);
        if (box.getWidth() > 0 && w.getWidth() == 0) {
            w.measure(View.MeasureSpec.makeMeasureSpec(box.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(box.getHeight(), View.MeasureSpec.EXACTLY));
            w.layout(0, 0, box.getWidth(), box.getHeight());
        }
        if (url != null && url.length() > 0 && !url.equals("about:blank")) {
            p.loaded = new CountDownLatch(1);
            w.loadUrl(url);
        }
    }

    Page createTab(final String url) {
        final CountDownLatch l = new CountDownLatch(1);
        ui.post(new Runnable() { public void run() { createTabUi(url); l.countDown(); } });
        try { l.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { }
        return curPage();
    }

    void selectTabOnUi(int i) {
        synchronized (tabs) {
            if (i < 0 || i >= tabs.size()) return;
            cur = i;
            for (int k = 0; k < tabs.size(); k++) tabs.get(k).wv.setVisibility(k == i ? View.VISIBLE : View.INVISIBLE);
        }
        refreshStatus();
    }

    void selectTab(final int i) {
        final CountDownLatch l = new CountDownLatch(1);
        ui.post(new Runnable() { public void run() { selectTabOnUi(i); l.countDown(); } });
        try { l.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { }
    }

    public class DlBridge {
        @JavascriptInterface public void saveDownload(final String name, final String mime, final String dataUrl) {
            try {
                int c = dataUrl.indexOf(',');
                if (c < 0) return;
                byte[] bytes = Base64.decode(dataUrl.substring(c + 1), Base64.DEFAULT);
                final String fn = saveName(name, mime);
                saveToDownloads(fn, mime, bytes);
                toast("다운로드 저장: " + fn);
            } catch (Throwable t) {
                toast("다운로드 실패: " + t.getMessage());
            }
        }
    }

    String saveName(String name, String mime) {
        String n = (name == null ? "" : name).replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        if (n.length() == 0 || n.equals("download") || n.equals("blob")) n = "download-" + System.currentTimeMillis();
        if (!n.contains(".")) {
            if ("application/pdf".equals(mime)) n += ".pdf";
            else if (mime != null && mime.startsWith("image/")) n += "." + mime.substring(6).split(";")[0];
            else if (mime != null && mime.startsWith("text/")) n += ".txt";
        }
        return n;
    }

    void saveToDownloads(String name, String mime, byte[] bytes) throws Exception {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            if (mime != null && mime.length() > 0) cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new Exception("media insert fail");
            OutputStream os = getContentResolver().openOutputStream(uri);
            os.write(bytes);
            os.close();
        } else {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!dir.exists()) dir.mkdirs();
            FileOutputStream fo = new FileOutputStream(new File(dir, name));
            fo.write(bytes);
            fo.close();
        }
    }

    void handleDownload(final WebView w, final String url, String ua, String cd, String mime) {
        try {
            if (url.startsWith("data:")) {
                int c = url.indexOf(',');
                if (c > 0) {
                    String hdr = url.substring(5, c);
                    boolean isB64 = hdr.contains("base64");
                    byte[] bytes = isB64 ? Base64.decode(url.substring(c + 1), Base64.DEFAULT) : Uri.decode(url.substring(c + 1)).getBytes("UTF-8");
                    String m = hdr.contains(";") ? hdr.split(";")[0] : (mime == null ? "application/octet-stream" : mime);
                    if (m == null || m.length() == 0) m = "application/octet-stream";
                    String fn = saveName("download", m);
                    saveToDownloads(fn, m, bytes);
                    toast("다운로드 저장: " + fn);
                    return;
                }
            }
            if (url.startsWith("blob:")) {
                String js = "(function(){fetch(" + JSONObject.quote(url) + ").then(r=>r.blob()).then(b=>{var fr=new FileReader();fr.onload=function(){egoDownload.saveDownload('download', b.type||'', String(fr.result));};fr.readAsDataURL(b);}).catch(function(e){console.log(e);});})()";
                w.evaluateJavascript(js, null);
                toast("파일 준비 중…");
                return;
            }
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            if (ua != null && ua.length() > 0) r.addRequestHeader("User-Agent", ua);
            try { String cookie = CookieManager.getInstance().getCookie(url); if (cookie != null) r.addRequestHeader("Cookie", cookie); } catch (Throwable t) { }
            String fn = URLUtil.guessFileName(url, cd, mime);
            r.setTitle(fn);
            r.setDescription("phone-browser");
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fn);
            if (mime != null && mime.length() > 0) r.setMimeType(mime);
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (dm == null) throw new Exception("download manager unavailable");
            dm.enqueue(r);
            toast("다운로드 시작: " + fn);
        } catch (Throwable t) {
            toast("다운로드 실패: " + t.getMessage());
        }
    }

    void toast(final String s) {
        ui.post(new Runnable() { public void run() { Toast.makeText(MainActivity.this, s, Toast.LENGTH_SHORT).show(); } });
    }

    void tidyTabs() {
        ui.post(new Runnable() { public void run() {
            int closed = 0;
            synchronized (tabs) {
                while (tabs.size() > 1) {
                    int victim = -1;
                    for (int i = 0; i < tabs.size(); i++) { if (i != cur) { victim = i; break; } }
                    if (victim < 0) break;
                    Page vp = tabs.remove(victim);
                    box.removeView(vp.wv);
                    vp.wv.destroy();
                    if (cur > victim) cur--;
                    closed++;
                }
                selectTabOnUi(cur);
            }
            Toast.makeText(MainActivity.this, "탭 정리 완료 (" + closed + "개 닫음)", Toast.LENGTH_SHORT).show();
        } });
    }

    void closeTab(final int i) {
        ui.post(new Runnable() { public void run() {
            synchronized (tabs) {
                if (tabs.size() <= 1 || i < 0 || i >= tabs.size()) return;
                Page p = tabs.remove(i);
                box.removeView(p.wv);
                p.wv.destroy();
                selectTabOnUi(Math.min(i, tabs.size() - 1));
            }
        } });
    }

    String js(Page p, String script, long ms) {
        final CountDownLatch l = new CountDownLatch(1);
        final AtomicReference<String> ref = new AtomicReference<String>();
        final WebView w = p.wv;
        ui.post(new Runnable() { public void run() {
            w.evaluateJavascript(script, new android.webkit.ValueCallback<String>() {
                public void onReceiveValue(String v) { ref.set(v); l.countDown(); }
            });
        } });
        try { if (!l.await(ms, TimeUnit.MILLISECONDS)) return null; } catch (InterruptedException e) { return null; }
        return ref.get();
    }

    static String unwrap(String raw) {
        if (raw == null) return null;
        try {
            Object o = new JSONTokener(raw).nextValue();
            if (o instanceof String) return (String) o;
            if (o == JSONObject.NULL) return "null";
            return String.valueOf(o);
        } catch (Exception e) { return raw; }
    }

    static String typeJs(String elExpr, String txt) {
        return "(()=>{const el=" + elExpr + "; if(!el) return 'notfound'; el.focus(); const T=" + JSONObject.quote(txt) + ";"
            + " if(el.isContentEditable){ el.textContent=T; el.dispatchEvent(new Event('input',{bubbles:true})); return 'ok'; }"
            + " const p = el.tagName==='TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;"
            + " const d = Object.getOwnPropertyDescriptor(p,'value'); if(d&&d.set){ d.set.call(el,T); } else { el.value=T; }"
            + " el.dispatchEvent(new Event('input',{bubbles:true})); el.dispatchEvent(new Event('change',{bubbles:true})); return 'ok'; })()";
    }

    JSONObject stateJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("ok", true);
        o.put("manual", manual);
        o.put("reason", manual ? "직접 조작" : "");
        o.put("current", cur);
        org.json.JSONArray arr = new org.json.JSONArray();
        synchronized (tabs) { for (Page p : tabs) arr.put(p.url); }
        o.put("tabs", arr);
        return o;
    }

    byte[] shot() throws Exception {
        final Page p = curPage();
        if (p == null) return null;
        final CountDownLatch l = new CountDownLatch(1);
        final AtomicReference<byte[]> ref = new AtomicReference<byte[]>();
        final AtomicReference<String> err = new AtomicReference<String>();
        ui.post(new Runnable() { public void run() {
            try {
                WebView w = p.wv;
                int ww = w.getWidth(), hh = w.getHeight();
                if (ww <= 0 || hh <= 0) {
                    int bw = box.getWidth(), bh = box.getHeight();
                    if (bw > 0 && bh > 0) {
                        w.measure(View.MeasureSpec.makeMeasureSpec(bw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(bh, View.MeasureSpec.EXACTLY));
                        w.layout(0, 0, bw, bh);
                        ww = w.getWidth(); hh = w.getHeight();
                    }
                }
                if (ww <= 0 || hh <= 0) { err.set("size 0 box=" + box.getWidth() + "x" + box.getHeight()); ref.set(null); return; }
                Bitmap b = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                w.draw(c);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, 60, bo);
                ref.set(bo.toByteArray());
            } catch (Throwable t) { err.set(t.getClass().getSimpleName() + ": " + t.getMessage()); ref.set(null); }
            finally { l.countDown(); }
        } });
        l.await(12, TimeUnit.SECONDS);
        byte[] out = ref.get();
        if (out == null) shotErr = err.get() == null ? "await timeout" : err.get();
        return out;
    }
    volatile String shotErr;

    JSONObject gotoUrl(String u, long timeout) throws Exception {
        Page p = curPage();
        if (p == null) return new JSONObject().put("ok", false).put("error", "no page");
        p.loaded = new CountDownLatch(1);
        final WebView w = p.wv;
        final String url = u;
        ui.post(new Runnable() { public void run() { w.loadUrl(url); } });
        boolean done = p.loaded.await(timeout, TimeUnit.MILLISECONDS);
        JSONObject o = new JSONObject().put("ok", true).put("loaded", done).put("url", p.url);
        String t = unwrap(js(p, "document.title", 5000));
        if (t != null) o.put("title", t);
        return o;
    }

    JSONObject snapshot() throws Exception {
        Page p = curPage();
        String raw = js(p, "JSON.stringify({url:location.href,title:document.title,text:(document.body?document.body.innerText:'').slice(0,150000)})", 15000);
        if (raw == null) return new JSONObject().put("ok", false).put("error", "timeout");
        String inner = unwrap(raw);
        try {
            JSONObject o = new JSONObject(inner);
            o.put("ok", true);
            return o;
        } catch (Exception e) {
            return new JSONObject().put("ok", false).put("error", "bad snapshot");
        }
    }

    JSONObject cmd(JSONObject r) throws Exception {
        String a = r.optString("action", "");
        JSONObject out = new JSONObject().put("ok", true);
        if (a.equals("state")) return stateJson();
        if (a.equals("take")) { setManual(true); return out.put("manual", true); }
        if (a.equals("give")) { setManual(false); return out.put("manual", false); }
        boolean controlStyle = a.equals("tab") || a.equals("tap") || a.equals("text") || a.equals("key") || a.equals("scroll") || a.equals("go");
        if (manual && !controlStyle) return new JSONObject().put("ok", false).put("error", "manual");
        if (a.equals("shot")) {
            byte[] j = shot();
            if (j == null) return new JSONObject().put("ok", false).put("error", "shot failed");
            return out.put("image", Base64.encodeToString(j, Base64.NO_WRAP));
        }
        if (a.equals("goto")) {
            String u = r.getString("url");
            if (!u.startsWith("http://") && !u.startsWith("https://") && !u.startsWith("about:")) u = "https://" + u;
            return gotoUrl(u, r.optLong("timeoutMs", 22000));
        }
        if (a.equals("snapshot")) return snapshot();
        if (a.equals("eval")) {
            String v = unwrap(js(curPage(), r.getString("js"), 15000));
            return out.put("value", v == null ? JSONObject.NULL : v);
        }
        if (a.equals("click")) {
            String js = "(()=>{const e=document.querySelector(" + JSONObject.quote(r.getString("selector")) + "); if(!e) return 'notfound'; e.scrollIntoView({block:'center'}); e.click(); return 'ok';})()";
            return out.put("result", unwrap(js(curPage(), js, 10000)));
        }
        if (a.equals("type")) {
            String js = typeJs("document.querySelector(" + JSONObject.quote(r.getString("selector")) + ")", r.getString("text"));
            return out.put("result", unwrap(js(curPage(), js, 10000)));
        }
        if (a.equals("text")) {
            return out.put("result", unwrap(js(curPage(), typeJs("document.activeElement", r.getString("t")), 10000)));
        }
        if (a.equals("key")) {
            String k = r.optString("key", r.optString("t", "Enter"));
            String js = "(()=>{const e=document.activeElement||document.body; const o={key:" + JSONObject.quote(k) + ",bubbles:true};"
                + " e.dispatchEvent(new KeyboardEvent('keydown',o)); e.dispatchEvent(new KeyboardEvent('keyup',o));"
                + " if(" + JSONObject.quote(k) + "==='Enter' && e.form) { try { e.form.requestSubmit ? e.form.requestSubmit() : e.form.submit(); } catch(x) {} } return 'ok';})()";
            return out.put("result", unwrap(js(curPage(), js, 8000)));
        }
        if (a.equals("tap")) {
            double x = r.getDouble("x"), y = r.getDouble("y");
            Page tp = curPage();
            int dw = tp == null ? 0 : tp.wv.getWidth();
            if (dw <= 0) dw = 1080;
            String js = "(()=>{const k=(window.innerWidth||" + dw + ")/" + dw + "; const x=" + x + "*k, y=" + y + "*k;"
                + " const e=document.elementFromPoint(x,y); if(!e) return 'none';"
                + " if(e.focus) try{e.focus();}catch(z){}"
                + " ['mousedown','mouseup','click'].forEach(t=>e.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,clientX:x,clientY:y}))); return 'ok';})()";
            return out.put("result", unwrap(js(tp, js, 8000)));
        }
        if (a.equals("scroll")) {
            double y = r.optDouble("y", r.optDouble("d", 0));
            return out.put("result", unwrap(js(curPage(), "scrollBy(0," + y + "); 'ok'", 8000)));
        }
        if (a.equals("go")) {
            return gotoUrl(r.getString("t"), r.optLong("timeoutMs", 22000));
        }
        if (a.equals("tab")) {
            if (r.has("x")) selectTab(r.getInt("x"));
            else if (r.has("new")) createTab(r.optString("url", "about:blank"));
            else if (r.has("close")) closeTab(r.optInt("close", cur));
            else return stateJson();
            return stateJson();
        }
        if (a.equals("tabNew")) {
            String u = r.optString("url", "about:blank");
            Page np = createTab(u);
            if (!u.equals("about:blank") && np != null) {
                try { np.loaded.await(r.optLong("timeoutMs", 22000), TimeUnit.MILLISECONDS); } catch (InterruptedException e) { }
            }
            return stateJson();
        }
        if (a.equals("tabSelect")) { selectTab(r.getInt("x")); return stateJson(); }
        if (a.equals("tabClose")) { closeTab(r.optInt("x", cur)); return stateJson(); }
        if (a.equals("tabTidy")) { tidyTabs(); try { Thread.sleep(150); } catch (InterruptedException e) { } return stateJson(); }
        return new JSONObject().put("ok", false).put("error", "unknown action");
    }
}
