package kr.egophone.browser;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

public class HttpServer {
    final MainActivity act;
    ServerSocket ss;
    volatile boolean running = true;
    int authFails = 0;
    long authLockUntil = 0;

    HttpServer(MainActivity a) { act = a; }

    void start() {
        Thread t = new Thread(new Runnable() { public void run() {
            try {
                ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress("0.0.0.0", 8787));
                while (running) {
                    final Socket s = ss.accept();
                    Thread h = new Thread(new Runnable() { public void run() { handle(s); } });
                    h.setDaemon(true);
                    h.start();
                }
            } catch (Exception e) { }
        } }, "egophone-http");
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        running = false;
        try { if (ss != null) ss.close(); } catch (Exception e) { }
    }

    static void send(Socket s, int code, String type, byte[] data) throws Exception {
        String reason = code == 200 ? "OK" : code == 400 ? "Bad Request" : code == 401 ? "Unauthorized" : code == 404 ? "Not Found" : code == 413 ? "Payload Too Large" : code == 415 ? "Unsupported Media Type" : code == 429 ? "Too Many Requests" : "Internal Server Error";
        OutputStream os = s.getOutputStream();
        String head = "HTTP/1.1 " + code + " " + reason + "\r\nContent-Type: " + type
            + "\r\nContent-Length: " + data.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        os.write(head.getBytes(StandardCharsets.ISO_8859_1));
        os.write(data);
        os.flush();
        s.close();
    }

    static void sendJson(Socket s, int code, String json) throws Exception {
        send(s, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    void handle(Socket s) {
        try {
            s.setSoTimeout(30000);
            InputStream in = s.getInputStream();
            ByteArrayOutputStream head = new ByteArrayOutputStream();
            int state = 0, c;
            while (state < 4 && (c = in.read()) != -1) {
                head.write(c);
                if ((state == 0 || state == 2) && c == '\r') state++;
                else if ((state == 1 || state == 3) && c == '\n') state++;
                else state = (c == '\r') ? 1 : 0;
            }
            String h = new String(head.toByteArray(), StandardCharsets.ISO_8859_1);
            String[] lines = h.split("\r\n");
            if (lines.length == 0 || lines[0].isEmpty()) { s.close(); return; }
            String[] rl = lines[0].split(" ");
            String method = rl[0];
            String path = rl.length > 1 ? rl[1] : "/";
            int qi = path.indexOf('?');
            if (qi >= 0) path = path.substring(0, qi);
            Map<String, String> hdr = new HashMap<String, String>();
            for (int i = 1; i < lines.length; i++) {
                int k = lines[i].indexOf(':');
                if (k > 0) hdr.put(lines[i].substring(0, k).trim().toLowerCase(), lines[i].substring(k + 1).trim());
            }
            int len = 0;
            try { len = Integer.parseInt(hdr.containsKey("content-length") ? hdr.get("content-length") : "0"); } catch (Exception e) { }
            if (len > 20 * 1024 * 1024) { sendJson(s, 413, "{\"error\":\"too large\"}"); return; }
            byte[] body = new byte[len];
            int off = 0;
            while (off < len) {
                int n = in.read(body, off, len - off);
                if (n < 0) break;
                off += n;
            }

            if (method.equals("GET") && path.equals("/diag")) {
                String cf = hdr.get("cf-connecting-ip");
                String ra = s.getInetAddress().getHostAddress();
                boolean local = ra.startsWith("192.168.") || ra.startsWith("10.") || ra.equals("127.0.0.1");
                if (!local || cf != null) { sendJson(s, 403, "{\"error\":\"forbidden\"}"); return; }
                JSONObject d = new JSONObject().put("version", "0.1-apk").put("manual", act.manual)
                    .put("tunnel", act.tunnelUrl).put("tunnelState", act.tunnelState)
                    .put("tunnelLast", act.tunnelLast).put("tunnelLog", act.tunnelLog).put("tunnelRunning", act.tunnelRunning)
                    .put("lifecycle", act.lastLifecycle).put("screenOn", ((android.os.PowerManager) act.getSystemService(act.POWER_SERVICE)).isInteractive());
                sendJson(s, 200, d.toString());
                return;
            }
            long nowMs = System.currentTimeMillis();
            if (nowMs < authLockUntil) {
                long wait = (authLockUntil - nowMs + 999) / 1000;
                sendJson(s, 429, "{\"error\":\"locked\",\"retryAfter\":" + wait + "}");
                return;
            }
            String got = hdr.get("authorization");
            boolean authOk = false;
            if (got != null && got.length() > 6 && got.substring(0, 6).equalsIgnoreCase("Basic ")) {
                try {
                    String dec = new String(Base64.getDecoder().decode(got.substring(6).trim()), StandardCharsets.UTF_8);
                    int ci = dec.indexOf(':');
                    if (ci >= 0 && MessageDigest.isEqual(dec.substring(ci + 1).getBytes(StandardCharsets.UTF_8), act.pass.getBytes(StandardCharsets.UTF_8))) authOk = true;
                } catch (Throwable t) { }
            }
            if (!authOk) {
                authFails++;
                if (authFails >= 5) { authLockUntil = nowMs + 30000; authFails = 0; }
                String r401 = "{\"error\":\"auth\"}";
                OutputStream os = s.getOutputStream();
                String resp = "HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"ego\"\r\nContent-Type: application/json\r\nContent-Length: "
                    + r401.length() + "\r\nConnection: close\r\n\r\n" + r401;
                os.write(resp.getBytes(StandardCharsets.UTF_8));
                os.flush();
                s.close();
                return;
            }

            if (method.equals("GET") && path.equals("/control")) {
                InputStream a = act.getAssets().open("control.html");
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = a.read(buf)) > 0) bo.write(buf, 0, n);
                a.close();
                send(s, 200, "text/html; charset=utf-8", bo.toByteArray());
                return;
            }
            if (method.equals("GET") && path.equals("/health")) {
                JSONObject o = new JSONObject().put("ok", true).put("manual", act.manual).put("version", "0.1-apk").put("tunnel", act.tunnelUrl);
                sendJson(s, 200, o.toString());
                return;
            }
            if (method.equals("GET") && path.equals("/control/state")) {
                sendJson(s, 200, act.stateJson().toString());
                return;
            }
            if (method.equals("GET") && path.equals("/control/shot")) {
                byte[] j = act.shot();
                if (j == null) { sendJson(s, 500, new JSONObject().put("error", "shot failed").put("detail", act.shotErr == null ? "" : act.shotErr).toString()); return; }
                send(s, 200, "image/jpeg", j);
                return;
            }
            if (method.equals("POST") && (path.equals("/control/act") || path.equals("/cmd"))) {
                String ct = hdr.containsKey("content-type") ? hdr.get("content-type") : "";
                if (!ct.startsWith("application/json")) { sendJson(s, 415, "{\"error\":\"json only\"}"); return; }
                JSONObject req;
                try {
                    req = new JSONObject(new String(Arrays.copyOf(body, off), StandardCharsets.UTF_8));
                } catch (Exception e) {
                    sendJson(s, 400, "{\"error\":\"bad json\"}");
                    return;
                }
                if (path.equals("/control/act")) {
                    String a = req.optString("a", "");
                    boolean always = a.equals("take") || a.equals("give") || a.equals("tab");
                    if (!always && !act.manual) { sendJson(s, 200, "{\"ok\":true}"); return; }
                    JSONObject m = new JSONObject().put("action", a);
                    if (a.equals("tab")) m.put("x", req.getInt("x"));
                    if (a.equals("tap")) { m.put("x", req.getDouble("x")); m.put("y", req.getDouble("y")); }
                    if (a.equals("text")) m.put("t", req.getString("t"));
                    if (a.equals("key")) m.put("key", req.getString("t"));
                    if (a.equals("scroll")) m.put("y", req.getDouble("y"));
                    if (a.equals("go")) m.put("t", req.getString("t"));
                    req = m;
                } else {
                    String a = req.optString("action", "");
                    boolean always = a.equals("state") || a.equals("take") || a.equals("give");
                    if (act.manual && !always) { sendJson(s, 200, "{\"ok\":false,\"error\":\"manual\"}"); return; }
                }
                JSONObject res = act.cmd(req);
                sendJson(s, 200, res.toString());
                return;
            }
            sendJson(s, 404, "{\"error\":\"not found\"}");
        } catch (Throwable t) {
            try { sendJson(s, 500, new JSONObject().put("error", String.valueOf(t.getMessage())).toString()); } catch (Throwable t2) { }
        }
    }
}
