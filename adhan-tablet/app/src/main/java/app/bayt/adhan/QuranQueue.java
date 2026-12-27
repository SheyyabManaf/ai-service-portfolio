package app.bayt.adhan;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Decides which surah comes next, like a music player's queue: in order, shuffled or repeated.
 * Plain Java, shared by QuranService and (through the bridge) the YouTube player on the screen.
 */
final class QuranQueue {
    static final int SURAHS = 114;

    private final Random random;
    private final Deque<Integer> history = new ArrayDeque<>(); // what shuffle played before, for "previous"
    private final Set<Integer> heard = new HashSet<>();        // surahs already played in this shuffle round

    QuranQueue(Random random) { this.random = random; }

    /** Surahs a reciter has recorded ("1,2,18,..."); every surah when the list is empty. */
    static List<Integer> available(String csv) {
        List<Integer> out = new ArrayList<>();
        for (String p : (csv == null ? "" : csv).split(",")) {
            try {
                int n = Integer.parseInt(p.trim());
                if (n >= 1 && n <= SURAHS && !out.contains(n)) out.add(n);
            } catch (NumberFormatException ignored) { }
        }
        if (out.isEmpty()) for (int n = 1; n <= SURAHS; n++) out.add(n);
        java.util.Collections.sort(out);
        return out;
    }

    /** The surah after n, or 0 to stop. {@code auto}: n finished by itself (nobody pressed "next"). */
    synchronized int next(int n, boolean auto, boolean keepPlaying, boolean shuffle, String repeat, List<Integer> avail) {
        if (auto) {
            if ("one".equals(repeat)) return n;
            if (!keepPlaying) return 0;
        }
        boolean mayWrap = !auto || "all".equals(repeat);
        if (shuffle) {
            heard.add(n);
            List<Integer> left = new ArrayList<>(avail);
            left.removeAll(heard);
            if (left.isEmpty()) {
                if (!mayWrap) { heard.clear(); return 0; }
                heard.clear();
                heard.add(n);
                left = new ArrayList<>(avail);
                left.remove(Integer.valueOf(n));
                if (left.isEmpty()) return n;
            }
            history.push(n);
            return left.get(random.nextInt(left.size()));
        }
        for (int a : avail) if (a > n) return a;
        return mayWrap ? avail.get(0) : 0;
    }

    /** The surah before n: the one heard before it when shuffling, otherwise the one above it in the list. */
    synchronized int previous(int n, boolean shuffle, List<Integer> avail) {
        if (shuffle && !history.isEmpty()) {
            heard.remove(n);
            return history.pop();
        }
        for (int i = avail.size() - 1; i >= 0; i--) if (avail.get(i) < n) return avail.get(i);
        return avail.get(avail.size() - 1);
    }

    /** Forget the shuffle order (shuffle was switched on or off, or a surah was picked by hand). */
    synchronized void reset() {
        history.clear();
        heard.clear();
    }
}
