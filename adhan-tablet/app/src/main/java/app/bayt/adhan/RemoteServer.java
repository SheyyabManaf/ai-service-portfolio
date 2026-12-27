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
 * The phone app: a small web app (assets/www/remote) that any phone on the home Wi-Fi opens at
 * http://<tablet-ip>:8765 or http://bayt.local:8765 to control the Quran, azkar and adhan.
 *
 * Opening the address leads to /<code>/, and every command must be a POST under that code. Phones on
 * the Wi-Fi get the code by themselves; a web site open in someone's browser cannot read it, so it
 * cannot set off the adhan.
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
        LocalName.start(app);
    }

    public static synchronized void stop() {
        if (server != null) {
            try { server.close(); } catch (Exception ignored) { }
            server = null;
        }
        LocalName.stop();
    }

    /** Address for the QR code and Settings; "" when the tablet is not on Wi-Fi. */
    public static String url() {
        String ip = localIp();
        return ip == null ? "" : "http://" + ip + ":" + PORT;
    }

    /** The address that stays the same when the router gives the tablet a new number. */
    public static String nameUrl() { return "http://" + LocalName.NAME + ":" + PORT; }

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
            String host = "", h;
            while ((h = r.readLine()) != null && !h.isEmpty()) {
                if (h.regionMatches(true, 0, "Host:", 0, 5)) host = h.substring(5).trim();
            }
            String[] parts = line.split(" ");
            boolean post = "POST".equals(parts[0]);
            String path = parts.length > 1 ? parts[1] : "/";
            if (!ownHost(host)) { // some web site's name pointed at the tablet
                respond(sock, 404, "text/plain", "Not found");
                return;
            }
            if (path.equals("/ping")) {
                // readable from the numbered address, so the phone app can check that bayt.local works
                send(sock, "200 OK", "Content-Type: text/plain\r\nAccess-Control-Allow-Origin: *\r\nCache-Control: no-store\r\n",
                    "bayt".getBytes(StandardCharsets.UTF_8));
                return;
            }
            JSONObject s = Settings.load(c);
            String prefix = "/" + s.optString("remoteToken") + "/";
            if (!path.startsWith(prefix)) {
                if (!post && path.matches("/([a-z0-9]{6}/?)?")) redirect(sock, prefix); // the short address, or an old code
                else respond(sock, 404, "text/plain", "Not found");
                return;
            }
            String cmd = path.substring(prefix.length());
            String query = "";
            int q = cmd.indexOf('?');
            if (q >= 0) { query = cmd.substring(q + 1); cmd = cmd.substring(0, q); }
            int n = 0;
            for (String kv : query.split("&")) {
                if (kv.startsWith("n=")) try { n = Integer.parseInt(kv.substring(2)); } catch (NumberFormatException ignored) { }
            }
            if (!post) {
                if (cmd.equals("status")) respond(sock, 200, "application/json", status(c, s));
                else file(c, sock, cmd, s);
                return;
            }
            switch (cmd) {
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
                case "adhan_on":
                    Actions.setAdhanMaster(c, true);
                    break;
                case "adhan_off":
                    Actions.setAdhanMaster(c, false);
                    break;
                case "quran":
                    if (n < 1 || n > 114) n = s.optInt("quranLast", 1);
                    Actions.quranCmd(c, "play", n);
                    break;
                case "quran_toggle":
                    Actions.quranCmd(c, "toggle", 0);
                    break;
                case "quran_next":
                    Actions.quranCmd(c, "next", 0);
                    break;
                case "quran_prev":
                    Actions.quranCmd(c, "prev", 0);
                    break;
                case "quran_stop":
                    Actions.quranCmd(c, "stop", 0);
                    break;
                case "quran_skip":
                    Actions.quranCmd(c, "skip", n);
                    break;
                case "quran_seek":
                    Actions.quranCmd(c, "seek", n);
                    break;
                case "quran_volume":
                    Actions.quranVolume(c, n);
                    break;
                case "quran_shuffle":
                    Actions.quranOption(c, "quranShuffle", n == 1);
                    break;
                case "quran_repeat":
                    Actions.quranOption(c, "quranRepeat", n == 1 ? "all" : n == 2 ? "one" : "off");
                    break;
                case "screen_home":
                    Actions.showScreen(c, "home");
                    break;
                case "screen_player":
                    Actions.showScreen(c, "player");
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

    /** True when the phone used the tablet's own address (a number or bayt.local). */
    static boolean ownHost(String host) {
        String h = host.replaceFirst(":\\d+$", "");
        return h.equalsIgnoreCase(LocalName.NAME) || h.equals("localhost") || h.matches("\\d{1,3}(\\.\\d{1,3}){3}");
    }

    private static String status(Context c, JSONObject s) throws Exception {
        JSONObject o = new JSONObject();
        o.put("lang", s.optString("lang"));
        o.put("adhanOn", s.optBoolean("adhanMaster", true));
        String k = AdhanService.playingKey();
        if (k == null) k = Actions.ytAdhanKey;
        o.put("playing", k == null ? "" : k);
        o.put("quran", Actions.quranState(c));
        o.put("last", s.optInt("quranLast", 1));
        o.put("list", "mp3".equals(s.optString("quranSource")) ? s.optString("quranList") : "");
        return o.toString();
    }

    /** The phone app's own files, plus the few it shares with the tablet's screen. */
    private static void file(Context c, Socket sock, String name, JSONObject s) throws Exception {
        String asset = null, type = "application/octet-stream", cache = "no-cache";
        if (name.isEmpty()) name = "index.html";
        if (name.matches("(index\\.html|remote\\.css|remote\\.js|icon-(180|512)\\.png|app\\.webmanifest)")) asset = "www/remote/" + name;
        else if (name.matches("(quran|patterns|icons)\\.js")) asset = "www/" + name;
        else if (name.matches("fonts/[a-z0-9-]+\\.woff2")) { asset = "www/" + name; cache = "max-age=604800"; }
        if (asset == null) {
            respond(sock, 404, "text/plain", "Not found");
            return;
        }
        if (name.endsWith(".html")) type = "text/html; charset=utf-8";
        else if (name.endsWith(".js")) type = "application/javascript; charset=utf-8";
        else if (name.endsWith(".css")) type = "text/css; charset=utf-8";
        else if (name.endsWith(".png")) type = "image/png";
        else if (name.endsWith(".webmanifest")) type = "application/manifest+json";
        else if (name.endsWith(".woff2")) type = "font/woff2";
        byte[] body = Quran.readBytes(c.getAssets().open(asset));
        if (name.equals("index.html")) {
            boolean ar = "ar".equals(s.optString("lang"));
            body = new String(body, StandardCharsets.UTF_8)
                .replace("lang=\"en\" dir=\"ltr\"", ar ? "lang=\"ar\" dir=\"rtl\"" : "lang=\"en\" dir=\"ltr\"")
                .getBytes(StandardCharsets.UTF_8);
        }
        send(sock, "200 OK", "Content-Type: " + type + "\r\nCache-Control: " + cache + "\r\n", body);
    }

    private static void respond(Socket sock, int code, String type, String body) throws Exception {
        send(sock, code + (code == 200 ? " OK" : " Not Found"), "Content-Type: " + type + "\r\nCache-Control: no-store\r\n",
            body.getBytes(StandardCharsets.UTF_8));
    }

    private static void redirect(Socket sock, String to) throws Exception {
        send(sock, "302 Found", "Location: " + to + "\r\nCache-Control: no-store\r\n", new byte[0]);
    }

    private static void send(Socket sock, String status, String headers, byte[] body) throws Exception {
        OutputStream out = sock.getOutputStream();
        out.write(("HTTP/1.1 " + status + "\r\n" + headers + "Content-Length: " + body.length
            + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
        sock.close();
    }
}
