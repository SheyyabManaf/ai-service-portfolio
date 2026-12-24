package app.bayt.adhan;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * A tiny web page on the home Wi-Fi so a phone can start the azkar, stop audio
 * or test the adhan: http://<tablet-ip>:8765/<code>/
 * The random code in the address keeps other devices from triggering it by accident.
 */
public final class RemoteServer {
    public static final int PORT = 8765;
    private static final String TAG = "BaytRemote";
    private static ServerSocket server;

    private RemoteServer() {}

    public static synchronized void start(final Context app) {
        if (server != null) return;
        if (!Settings.load(app).optBoolean("remoteOn", true)) return;
        try {
            server = new ServerSocket(PORT);
        } catch (Exception e) {
            Log.w(TAG, "cannot open port " + PORT, e);
            return;
        }
        final ServerSocket ss = server;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                while (!ss.isClosed()) {
                    try {
                        final Socket sock = ss.accept();
                        new Thread(new Runnable() {
                            @Override public void run() { handle(app, sock); }
                        }).start();
                    } catch (Exception e) {
                        if (!ss.isClosed()) Log.w(TAG, "accept failed", e);
                    }
                }
            }
        }, "bayt-remote");
        t.setDaemon(true);
        t.start();
    }

    public static synchronized void stop() {
        if (server != null) {
            try { server.close(); } catch (Exception ignored) { }
            server = null;
        }
    }

    public static String url(Context c) {
        String ip = localIp();
        String token = Settings.load(c).optString("remoteToken");
        return ip == null ? "" : "http://" + ip + ":" + PORT + "/" + token + "/";
    }

    static String localIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static void handle(Context c, Socket sock) {
        try {
            sock.setSoTimeout(5000);
            InputStream in = sock.getInputStream();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line = r.readLine();
            if (line == null) { sock.close(); return; }
            String[] parts = line.split(" ");
            String path = parts.length > 1 ? parts[1] : "/";
            JSONObject s = Settings.load(c);
            String prefix = "/" + s.optString("remoteToken") + "/";
            if (!path.startsWith(prefix)) {
                respond(sock, 404, "text/plain", "Not found");
                return;
            }
            String cmd = path.substring(prefix.length());
            int q = cmd.indexOf('?');
            if (q >= 0) cmd = cmd.substring(0, q);
            switch (cmd) {
                case "":
                    respond(sock, 200, "text/html; charset=utf-8", page(s));
                    return;
                case "morning":
                    Actions.startAzkar(c, "morning");
                    break;
                case "evening":
                    Actions.startAzkar(c, "evening");
                    break;
                case "stop":
                    Actions.stopAll(c);
                    break;
                case "test":
                    Actions.playAdhan(c, "dhuhr", true);
                    break;
                default:
                    respond(sock, 404, "text/plain", "Unknown command");
                    return;
            }
            respond(sock, 200, "application/json", "{\"ok\":true}");
        } catch (Exception e) {
            Log.w(TAG, "request failed", e);
            try { sock.close(); } catch (Exception ignored) { }
        }
    }

    private static void respond(Socket sock, int code, String type, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Not Found") + "\r\n"
            + "Content-Type: " + type + "\r\n"
            + "Content-Length: " + b.length + "\r\n"
            + "Cache-Control: no-store\r\n"
            + "Connection: close\r\n\r\n";
        OutputStream out = sock.getOutputStream();
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(b);
        out.flush();
        sock.close();
    }

    private static String page(JSONObject s) {
        boolean ar = !"en".equals(s.optString("lang"));
        String dir = ar ? "rtl" : "ltr";
        String[] l = ar
            ? new String[]{"تحكم أذان البيت", "أذكار الصباح", "أذكار المساء", "إيقاف الصوت", "تجربة الأذان", "تم ✓", "تعذر الاتصال بالجهاز اللوحي"}
            : new String[]{"Home Adhan remote", "Morning azkar", "Evening azkar", "Stop sound", "Test adhan", "Done ✓", "Could not reach the tablet"};
        return "<!doctype html><html lang='" + (ar ? "ar" : "en") + "' dir='" + dir + "'><head><meta charset='utf-8'>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<meta name='theme-color' content='#0b2a2a'><title>" + l[0] + "</title><style>"
            + "body{margin:0;font-family:system-ui,sans-serif;background:#0b2a2a;color:#f3e9d2;display:flex;flex-direction:column;gap:14px;padding:22px;min-height:100vh;box-sizing:border-box}"
            + "h1{font-size:22px;font-weight:600;margin:4px 0 10px;color:#e8c77a}"
            + "button{font:inherit;font-size:21px;padding:22px;border-radius:18px;border:1px solid #e8c77a55;background:#123c3a;color:#f3e9d2}"
            + "button:active{background:#1d5552}.stop{background:#4a1f1f;border-color:#e8907a66}"
            + "#msg{text-align:center;min-height:1.5em;color:#e8c77a}</style></head><body>"
            + "<h1>" + l[0] + "</h1>"
            + "<button onclick=\"go('morning')\">☀️ " + l[1] + "</button>"
            + "<button onclick=\"go('evening')\">🌙 " + l[2] + "</button>"
            + "<button class='stop' onclick=\"go('stop')\">■ " + l[3] + "</button>"
            + "<button onclick=\"go('test')\">🔊 " + l[4] + "</button>"
            + "<div id='msg'></div><script>"
            + "function go(c){var m=document.getElementById('msg');m.textContent='…';"
            + "fetch(c,{cache:'no-store'}).then(function(r){m.textContent=r.ok?'" + l[5] + "':'" + l[6] + "'})"
            + ".catch(function(){m.textContent='" + l[6] + "'})}"
            + "</script></body></html>";
    }
}
