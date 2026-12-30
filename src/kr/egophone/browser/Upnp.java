package kr.egophone.browser;

import android.content.Context;
import android.net.wifi.WifiManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Upnp {
    static String httpGet(String urlStr) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(3000);
        int code = c.getResponseCode();
        if (code != 200) { c.disconnect(); return null; }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        c.disconnect();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    static String httpPost(String urlStr, String action, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setConnectTimeout(4000);
        c.setReadTimeout(6000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
        c.setRequestProperty("SOAPAction", "\"" + action + "\"");
        byte[] bs = body.getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bs.length);
        OutputStream os = c.getOutputStream();
        os.write(bs);
        os.close();
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String out = "";
        if (in != null) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            out = new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
        c.disconnect();
        if (code >= 400) throw new Exception("http " + code + " " + out.substring(0, Math.min(160, out.length())));
        return out;
    }

    static List<String> locations(Context ctx) throws Exception {
        WifiManager.MulticastLock lock = null;
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                lock = wm.createMulticastLock("egophone");
                lock.acquire();
            }
        } catch (Throwable t) { }
        List<String> locs = new ArrayList<String>();
        DatagramSocket s = new DatagramSocket();
        try {
            s.setSoTimeout(1200);
            String msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\n"
                + "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n";
            byte[] data = msg.getBytes(StandardCharsets.ISO_8859_1);
            for (int i = 0; i < 2; i++) {
                s.send(new DatagramPacket(data, data.length, new InetSocketAddress("239.255.255.250", 1900)));
            }
            long end = System.currentTimeMillis() + 2500;
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < end) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    s.receive(p);
                    String r = new String(p.getData(), 0, p.getLength(), StandardCharsets.ISO_8859_1);
                    Matcher m = Pattern.compile("(?im)^LOCATION:\\s*(\\S+)").matcher(r);
                    if (m.find() && !locs.contains(m.group(1))) locs.add(m.group(1));
                } catch (Exception e) {
                    break;
                }
            }
        } finally {
            s.close();
            if (lock != null) {
                try { lock.release(); } catch (Throwable t) { }
            }
        }
        return locs;
    }

    static String dhcpGateway(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                android.net.DhcpInfo d = wm.getDhcpInfo();
                int g = d.gateway;
                if (g != 0) {
                    return (g & 0xff) + "." + ((g >> 8) & 0xff) + "." + ((g >> 16) & 0xff) + "." + ((g >> 24) & 0xff);
                }
            }
        } catch (Throwable t) { }
        return "";
    }

    static String findCtrlAndType(String desc) {
        if (desc == null) return null;
        Matcher svc = Pattern.compile("(?s)<service>(.*?)</service>").matcher(desc);
        while (svc.find()) {
            String blk = svc.group(1);
            Matcher st = Pattern.compile("urn:schemas-upnp-org:service:(WANIPConnection:\\d+|WANPPPConnection:\\d+)").matcher(blk);
            Matcher cu = Pattern.compile("<controlURL>\\s*([^<]+?)\\s*</controlURL>").matcher(blk);
            if (st.find() && cu.find()) return st.group(1) + "|" + cu.group(1);
        }
        return null;
    }

    public static String mapPort(Context ctx, int port, String localIp) {
        try {
            List<String> locs = locations(ctx);
            if (locs.isEmpty()) return "UPnP 라우터 없음";
            String gw = dhcpGateway(ctx);
            if (gw.length() > 0) {
                List<String> pref = new ArrayList<String>();
                for (String l : locs) {
                    try {
                        if (new URL(l).getHost().equals(gw)) pref.add(l);
                    } catch (Throwable t) { }
                }
                for (String l : locs) if (!pref.contains(l)) pref.add(l);
                locs = pref;
            }
            String lastErr = "UPnP 서비스 없음";
            for (String loc : locs) {
                try {
                    String desc = httpGet(loc);
                    if (desc == null) continue;
                    String ct = findCtrlAndType(desc);
                    if (ct == null) continue;
                    String stype = ct.substring(0, ct.indexOf('|'));
                    String ctrl = new URL(new URL(loc), ct.substring(ct.indexOf('|') + 1)).toString();
                    String body = "<?xml version=\"1.0\"?>"
                        + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                        + "<s:Body><u:AddPortMapping xmlns:u=\"" + stype + "\">"
                        + "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + port + "</NewExternalPort>"
                        + "<NewProtocol>TCP</NewProtocol><NewInternalPort>" + port + "</NewInternalPort>"
                        + "<NewInternalClient>" + localIp + "</NewInternalClient><NewEnabled>1</NewEnabled>"
                        + "<NewPortMappingDescription>egophone</NewPortMappingDescription><NewLeaseDuration>0</NewLeaseDuration>"
                        + "</u:AddPortMapping></s:Body></s:Envelope>";
                    httpPost(ctrl, stype + "#AddPortMapping", body);
                    return "열림(" + new URL(loc).getHost() + ":" + port + ")";
                } catch (Throwable e) {
                    lastErr = "UPnP 실패: " + String.valueOf(e.getMessage());
                }
            }
            return lastErr;
        } catch (Throwable e) {
            return "UPnP 오류";
        }
    }
}
