package app.bayt.adhan;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.util.Arrays;

/**
 * Answers "who is bayt.local?" on the home Wi-Fi (multicast DNS), so phones reach the remote at
 * http://bayt.local:8765 even after the router gives the tablet a new address.
 */
final class LocalName {
    static final String NAME = "bayt.local";
    private static final String TAG = "BaytName";
    private static final int PORT = 5353, TTL = 120;
    private static final int TYPE_A = 1, TYPE_AAAA = 28, TYPE_NSEC = 47, TYPE_ANY = 255;
    private static volatile Thread thread;

    private LocalName() {}

    static synchronized void start(final Context app) {
        if (thread != null) return;
        Thread t = new Thread(new Runnable() {
            @Override public void run() { loop(app); }
        }, "bayt-name");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    static synchronized void stop() { thread = null; } // the loop notices within a few seconds

    private static void loop(Context app) {
        WifiManager.MulticastLock lock = null;
        try {
            WifiManager wm = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                lock = wm.createMulticastLock("bayt-name"); // Android drops multicast packets without it
                lock.setReferenceCounted(false);
                lock.acquire();
            }
        } catch (Exception e) { Log.w(TAG, "no multicast lock", e); }
        try {
            while (thread == Thread.currentThread()) {
                String ip = RemoteServer.localIp();
                if (ip != null) {
                    try { serve(ip); } catch (Exception e) { Log.w(TAG, "mDNS stopped, trying again", e); }
                }
                Thread.sleep(5000);
            }
        } catch (InterruptedException ignored) {
        } finally {
            if (lock != null) try { lock.release(); } catch (Exception ignored) { }
        }
    }

    /** Answers questions until the tablet's address changes. */
    private static void serve(String ip) throws Exception {
        InetAddress me = InetAddress.getByName(ip), group = InetAddress.getByName("224.0.0.251");
        NetworkInterface ni = NetworkInterface.getByInetAddress(me);
        try (MulticastSocket s = new MulticastSocket(null)) {
            s.setReuseAddress(true); // Android's own mDNS uses the same port
            s.bind(new InetSocketAddress(PORT));
            s.setNetworkInterface(ni);
            s.joinGroup(new InetSocketAddress(group, PORT), ni);
            s.setTimeToLive(255);
            s.setSoTimeout(5000);
            byte[] hello = response(0, me.getAddress(), null);
            s.send(new DatagramPacket(hello, hello.length, group, PORT));
            byte[] buf = new byte[9000];
            while (thread == Thread.currentThread()) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try {
                    s.receive(p);
                } catch (SocketTimeoutException e) {
                    if (!ip.equals(RemoteServer.localIp())) return;
                    continue;
                }
                boolean plainDns = p.getPort() != PORT; // a simple resolver: wants the answer sent straight back
                byte[] a = answer(Arrays.copyOf(p.getData(), p.getLength()), me.getAddress(), plainDns);
                if (a == null) continue;
                s.send(plainDns ? new DatagramPacket(a, a.length, p.getSocketAddress()) : new DatagramPacket(a, a.length, group, PORT));
            }
        }
    }

    /** The reply to an mDNS packet, or null when it does not ask for our name. */
    static byte[] answer(byte[] q, byte[] ip, boolean plainDns) {
        try {
            if (q.length < 12 || (q[2] & 0x80) != 0) return null; // too short, or itself an answer
            int count = u16(q, 4);
            int[] at = {12};
            for (int i = 0; i < count; i++) {
                int start = at[0];
                String name = name(q, at);
                int type = u16(q, at[0]);
                at[0] += 4;
                if (NAME.equalsIgnoreCase(name) && (type == TYPE_A || type == TYPE_AAAA || type == TYPE_ANY)) {
                    return response(plainDns ? u16(q, 0) : 0, ip, plainDns ? Arrays.copyOfRange(q, start, at[0]) : null);
                }
            }
        } catch (IndexOutOfBoundsException ignored) { /* malformed packet */ }
        return null;
    }

    private static byte[] response(int id, byte[] ip, byte[] question) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        w16(o, id); w16(o, 0x8400);
        w16(o, question == null ? 0 : 1); w16(o, 1); w16(o, 0); w16(o, 1);
        if (question != null) o.write(question, 0, question.length);
        int cls = question == null ? 0x8001 : 1; // "replace what you remembered" flag, not valid in plain DNS
        record(o, TYPE_A, cls, ip);
        ByteArrayOutputStream only = new ByteArrayOutputStream(); // says there is no IPv6 address, so phones don't wait for one
        writeName(only);
        only.write(0); only.write(1); only.write(0x40);
        record(o, TYPE_NSEC, cls, only.toByteArray());
        return o.toByteArray();
    }

    private static void record(ByteArrayOutputStream o, int type, int cls, byte[] data) {
        writeName(o);
        w16(o, type); w16(o, cls); w16(o, 0); w16(o, TTL); w16(o, data.length);
        o.write(data, 0, data.length);
    }

    private static void writeName(ByteArrayOutputStream o) {
        for (String part : NAME.split("\\.")) {
            o.write(part.length());
            for (char c : part.toCharArray()) o.write(c);
        }
        o.write(0);
    }

    /** Reads a name at at[0] (following compression pointers) and moves at[0] past it. */
    private static String name(byte[] b, int[] at) {
        StringBuilder sb = new StringBuilder();
        int p = at[0], jumps = 0;
        boolean jumped = false;
        while (true) {
            int len = b[p] & 0xFF;
            if (len == 0) { if (!jumped) at[0] = p + 1; return sb.toString(); }
            if ((len & 0xC0) == 0xC0) {
                if (!jumped) at[0] = p + 2;
                jumped = true;
                p = ((len & 0x3F) << 8) | (b[p + 1] & 0xFF);
                if (++jumps > 10) throw new IndexOutOfBoundsException("pointer loop");
                continue;
            }
            if (sb.length() > 0) sb.append('.');
            for (int i = 1; i <= len; i++) sb.append((char) (b[p + i] & 0xFF));
            p += len + 1;
        }
    }

    private static int u16(byte[] b, int i) { return ((b[i] & 0xFF) << 8) | (b[i + 1] & 0xFF); }
    private static void w16(ByteArrayOutputStream o, int v) { o.write(v >> 8); o.write(v); }
}
