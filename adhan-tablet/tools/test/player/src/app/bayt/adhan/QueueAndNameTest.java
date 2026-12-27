package app.bayt.adhan;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class QueueAndNameTest {
    final List<Integer> all = QuranQueue.available("");

    @Test public void shuffleHearsEverySurahOnce() {
        QuranQueue q = new QuranQueue(new Random(1));
        Set<Integer> heard = new HashSet<>();
        int n = 5;
        while (n != 0) {
            assertTrue("heard twice: " + n, heard.add(n));
            n = q.next(n, true, true, true, "off", all);
        }
        assertEquals(114, heard.size());
    }

    @Test public void shufflePreviousGoesBackTheSameWay() {
        QuranQueue q = new QuranQueue(new Random(2));
        int a = 5, b = q.next(a, false, true, true, "off", all), c = q.next(b, false, true, true, "off", all);
        assertEquals(b, q.previous(c, true, all));
        assertEquals(a, q.previous(b, true, all));
    }

    @Test public void skipsSurahsTheReciterHasNotRecorded() {
        QuranQueue q = new QuranQueue(new Random(3));
        List<Integer> some = QuranQueue.available("1,18,36,");
        assertEquals(36, q.next(18, false, true, false, "off", some));
        assertEquals(1, q.next(36, false, true, false, "off", some));
        assertEquals(0, q.next(36, true, true, false, "off", some));
        assertEquals(1, q.previous(18, false, some));
        assertEquals(36, q.previous(1, false, some));
        assertEquals(0, q.next(1, true, false, false, "off", some));
    }

    static byte[] question(String name, int type) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(0x12); o.write(0x34);
        for (int v : new int[]{0, 0, 0, 1, 0, 0, 0, 0, 0, 0}) o.write(v);
        for (String p : name.split("\\.")) { o.write(p.length()); for (char c : p.toCharArray()) o.write(c); }
        o.write(0); o.write(0); o.write(type); o.write(0); o.write(1);
        return o.toByteArray();
    }

    @Test public void answersOnlyToItsName() {
        byte[] ip = {(byte) 192, (byte) 168, 1, 42};
        assertNull(LocalName.answer(question("printer.local", 1), ip, false));
        assertNull(LocalName.answer(question("bayt.local", 16), ip, false));
        assertNull(LocalName.answer(new byte[]{1, 2, 3}, ip, false));
        assertNull("cut short", LocalName.answer(Arrays.copyOf(question("bayt.local", 1), 20), ip, false));
        byte[] a = LocalName.answer(question("Bayt.local", 1), ip, false);
        // header (12) + name (12) + type, class, ttl, length (10), then the address
        assertArrayEquals(ip, Arrays.copyOfRange(a, 34, 38));
        assertNotNull("IPv6 question gets \"only IPv4\"", LocalName.answer(question("bayt.local", 28), ip, false));
    }
}
