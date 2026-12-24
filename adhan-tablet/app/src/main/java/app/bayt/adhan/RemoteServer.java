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
            String query = "";
            int q = cmd.indexOf('?');
            if (q >= 0) { query = cmd.substring(q + 1); cmd = cmd.substring(0, q); }
            int n = 0;
            for (String kv : query.split("&")) {
                if (kv.startsWith("n=")) try { n = Integer.parseInt(kv.substring(2)); } catch (NumberFormatException ignored) { }
            }
            switch (cmd) {
                case "":
                    respond(sock, 200, "text/html; charset=utf-8", page(s));
                    return;
                case "quran.js":
                    respond(sock, 200, "application/javascript; charset=utf-8", Quran.readAll(c.getAssets().open("www/quran.js")));
                    return;
                case "status":
                    respond(sock, 200, "application/json", status(c));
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
                case "adhan_on":
                    Actions.setAdhanMaster(c, true);
                    break;
                case "adhan_off":
                    Actions.setAdhanMaster(c, false);
                    break;
                case "quran":
                    if (n < 1 || n > 114) n = s.optInt("quranLast", 1);
                    try { Settings.merge(c, new JSONObject().put("quranLast", n)); } catch (Exception ignored) { }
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

    private static String status(Context c) throws Exception {
        JSONObject s = Settings.load(c);
        JSONObject o = new JSONObject();
        o.put("adhanOn", s.optBoolean("adhanMaster", true));
        String k = AdhanService.playingKey();
        if (k == null) k = Actions.ytAdhanKey;
        o.put("playing", k == null ? "" : k);
        o.put("quran", new JSONObject(Actions.quranState(c)));
        o.put("last", s.optInt("quranLast", 1));
        return o.toString();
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
        boolean ar = "ar".equals(s.optString("lang"));
        String[] l = ar
            ? new String[]{"تحكم أذان البيت", "القرآن الكريم", "تشغيل", "إيقاف مؤقت", "السابقة", "التالية", "إيقاف",
                "الأذكار", "أذكار الصباح", "أذكار المساء", "الأذان", "الأذان مفعّل", "الأذان متوقف", "تجربة الأذان",
                "إيقاف كل الأصوات", "تعذر الاتصال بالجهاز اللوحي — تأكد أنك على نفس شبكة الواي فاي", "يُشغَّل الآن:", "متوقف مؤقتاً:", "لا شيء يعمل", "يعمل الآن: ", "سورة "}
            : new String[]{"Home Adhan remote", "Quran", "Play", "Pause", "Previous", "Next", "Stop",
                "Azkar", "Morning azkar", "Evening azkar", "Adhan", "Adhan is on", "Adhan is off", "Test adhan",
                "Stop all sound", "Cannot reach the tablet. Are you on the same Wi-Fi?", "Playing:", "Paused:", "Nothing playing", "Now playing: ", "Surah "};
        StringBuilder js = new StringBuilder("var L=[");
        for (int i = 0; i < l.length; i++) js.append(i > 0 ? "," : "").append(JSONObject.quote(l[i]));
        js.append("],AR=").append(ar).append(",BOTH=").append("both".equals(s.optString("lang"))).append(";");
        return "<!doctype html><html lang='" + (ar ? "ar" : "en") + "' dir='" + (ar ? "rtl" : "ltr") + "'><head><meta charset='utf-8'>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<meta name='theme-color' content='#0b2a2a'><title>" + l[0] + "</title><style>"
            + "body{margin:0;font-family:system-ui,sans-serif;background:linear-gradient(160deg,#0b2a2a,#1f2a55);color:#f3e9d2;padding:18px;min-height:100vh;box-sizing:border-box}"
            + "h1{font-size:21px;font-weight:600;margin:4px 0 14px;color:#e8c77a}"
            + ".card{background:rgba(255,255,255,.08);border:1px solid rgba(255,255,255,.16);border-radius:20px;padding:14px;margin-bottom:14px;backdrop-filter:blur(10px)}"
            + "h2{font-size:16px;margin:0 0 10px;color:#e8c77a;font-weight:600}"
            + ".row{display:flex;gap:10px}.row>*{flex:1}"
            + "button,select{font:inherit;font-size:18px;padding:15px 10px;border-radius:14px;border:1px solid rgba(232,199,122,.35);background:rgba(18,60,58,.8);color:#f3e9d2}"
            + "select{width:100%;margin-bottom:10px;background:#123c3a}"
            + "button:active{background:#1d5552}.stop{background:rgba(110,35,35,.8);border-color:#e8907a66}.wide{width:100%}"
            + ".sw{display:flex;align-items:center;justify-content:space-between;font-size:18px}"
            + ".sw button{flex:none;min-width:120px}.on{background:#2f8f86}.off{background:rgba(110,35,35,.8)}"
            + "#now{font-size:15px;color:#cfe;min-height:1.4em;margin:0 2px 10px}#msg{text-align:center;min-height:1.5em;color:#e8c77a}</style></head><body>"
            + "<h1>" + l[0] + "</h1>"
            + "<div class='card'><h2>📖 " + l[1] + "</h2><div id='now'></div><select id='surah'></select>"
            + "<div class='row'><button onclick=\"go('quran?n='+sel.value)\">▶ " + l[2] + "</button><button onclick=\"go('quran_toggle')\">⏯ " + l[3] + "</button></div>"
            + "<div class='row' style='margin-top:10px'><button onclick=\"go(AR?'quran_prev':'quran_prev')\">" + (ar ? "→ " : "← ") + l[4] + "</button>"
            + "<button onclick=\"go('quran_next')\">" + l[5] + (ar ? " ←" : " →") + "</button><button class='stop' onclick=\"go('quran_stop')\">■ " + l[6] + "</button></div></div>"
            + "<div class='card'><h2>🤲 " + l[7] + "</h2><div class='row'><button onclick=\"go('morning')\">☀️ " + l[8] + "</button><button onclick=\"go('evening')\">🌙 " + l[9] + "</button></div></div>"
            + "<div class='card'><h2>🕌 " + l[10] + "</h2><div class='sw'><span id='adh'></span><button id='adhBtn' onclick='toggleAdhan()'></button></div>"
            + "<button class='wide' style='margin-top:10px' onclick=\"go('test')\">🔊 " + l[13] + "</button></div>"
            + "<button class='stop wide' onclick=\"go('stop')\">■ " + l[14] + "</button>"
            + "<p id='msg'></p><script src='quran.js'></script><script>" + js
            + "var sel=document.getElementById('surah'),st={};"
            + "(window.SURAHS||[]).forEach(function(x,i){var o=document.createElement('option');o.value=i+1;o.textContent=(i+1)+'. '+x[AR?0:1]+(BOTH?'  ·  '+x[0]:'');sel.appendChild(o)});"
            + "function name(n){var x=(window.SURAHS||[])[n-1];return x?L[20]+x[AR?0:1]:n}"
            + "function show(){var q=st.quran||{},now=document.getElementById('now');"
            + "now.textContent=q.n?((q.paused?L[17]:L[16])+' '+name(q.n)+(q.reciter?' — '+q.reciter:'')):(st.playing?L[19]+st.playing:L[18]);"
            + "var on=st.adhanOn!==false,b=document.getElementById('adhBtn');document.getElementById('adh').textContent=on?L[11]:L[12];"
            + "b.textContent=on?'🔔 ON':'🔕 OFF';b.className=on?'on':'off'}"
            + "function poll(first){fetch('status',{cache:'no-store'}).then(function(r){return r.json()}).then(function(j){st=j;"
            + "if(first&&j.last)sel.value=j.last;show();document.getElementById('msg').textContent=''})"
            + ".catch(function(){document.getElementById('msg').textContent=L[15]})}"
            + "function go(c){var m=document.getElementById('msg');m.textContent='…';"
            + "fetch(c,{cache:'no-store'}).then(function(r){m.textContent=r.ok?'✓':L[15];setTimeout(poll,700);setTimeout(poll,2500)})"
            + ".catch(function(){m.textContent=L[15]})}"
            + "function toggleAdhan(){go(st.adhanOn===false?'adhan_on':'adhan_off')}"
            + "poll(true);setInterval(poll,5000);"
            + "</script></body></html>";
    }
}
