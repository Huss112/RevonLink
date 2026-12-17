package dev.revon.country;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** In-memory IP -> country database loaded from the DB-IP "IP to Country Lite" CSV (sorted ranges). */
final class GeoDb {

    private static final class Buf {
        long[] a = new long[1 << 16];
        int n;
        void add(long v) {
            if (n == a.length) a = Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }
        long[] done() { return Arrays.copyOf(a, n); }
    }

    private final long[] s4, e4, c4;
    private final long[] s6h, s6l, e6h, e6l, c6;
    private final String[] codes;

    private GeoDb(long[] s4, long[] e4, long[] c4, long[] s6h, long[] s6l, long[] e6h, long[] e6l, long[] c6, String[] codes) {
        this.s4 = s4; this.e4 = e4; this.c4 = c4;
        this.s6h = s6h; this.s6l = s6l; this.e6h = e6h; this.e6l = e6l; this.c6 = c6;
        this.codes = codes;
    }

    int size() { return s4.length + s6h.length; }

    static GeoDb load(File file) throws IOException {
        Buf s4 = new Buf(), e4 = new Buf(), c4 = new Buf();
        Buf s6h = new Buf(), s6l = new Buf(), e6h = new Buf(), e6l = new Buf(), c6 = new Buf();
        Map<String, Integer> index = new HashMap<>();
        List<String> codes = new ArrayList<>();

        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(new FileInputStream(file)), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split(",");
                if (p.length < 3) continue;
                String cc = strip(p[2]).toUpperCase();
                if (cc.length() != 2) continue;
                byte[] a, b;
                try {
                    a = parse(strip(p[0]));
                    b = parse(strip(p[1]));
                } catch (Exception ex) {
                    continue;
                }
                Integer ci = index.get(cc);
                if (ci == null) {
                    ci = codes.size();
                    codes.add(cc);
                    index.put(cc, ci);
                }
                if (a.length == 4 && b.length == 4) {
                    s4.add(v4(a)); e4.add(v4(b)); c4.add(ci);
                } else if (a.length == 16 && b.length == 16) {
                    ByteBuffer x = ByteBuffer.wrap(a), y = ByteBuffer.wrap(b);
                    s6h.add(x.getLong(0)); s6l.add(x.getLong(8));
                    e6h.add(y.getLong(0)); e6l.add(y.getLong(8));
                    c6.add(ci);
                }
            }
        }
        int total = s4.n + s6h.n;
        if (total < 10000 || codes.size() < 100) {
            throw new IOException("Database looks empty or incomplete (" + total + " ranges, " + codes.size() + " countries)");
        }
        for (int i = 0; i < s4.n; i++) {
            if (e4.a[i] < s4.a[i]) throw new IOException("IPv4 range ends before it starts (line " + i + ")");
            if (i > 0 && s4.a[i] < s4.a[i - 1]) throw new IOException("IPv4 ranges are not sorted");
        }
        for (int i = 0; i < s6h.n; i++) {
            if (cmp6(e6h.a[i], e6l.a[i], s6h.a[i], s6l.a[i]) < 0) throw new IOException("IPv6 range ends before it starts (line " + i + ")");
            if (i > 0 && cmp6(s6h.a[i], s6l.a[i], s6h.a[i - 1], s6l.a[i - 1]) < 0) throw new IOException("IPv6 ranges are not sorted");
        }
        return new GeoDb(s4.done(), e4.done(), c4.done(), s6h.done(), s6l.done(), e6h.done(), e6l.done(),
                c6.done(), codes.toArray(new String[0]));
    }

    private static String strip(String s) {
        return s.trim().replace("\"", "");
    }

    private static byte[] parse(String s) throws IOException {
        if (s.indexOf(':') < 0) {
            String[] o = s.split("\\.");
            if (o.length != 4) throw new IOException("bad ip");
            byte[] b = new byte[4];
            for (int i = 0; i < 4; i++) {
                int v = Integer.parseInt(o[i]);
                if (v < 0 || v > 255) throw new IOException("bad ip");
                b[i] = (byte) v;
            }
            return b;
        }
        return InetAddress.getByName(s).getAddress(); // IP literal: no DNS lookup
    }

    private static long v4(byte[] b) {
        return ((b[0] & 0xFFL) << 24) | ((b[1] & 0xFFL) << 16) | ((b[2] & 0xFFL) << 8) | (b[3] & 0xFFL);
    }

    private static int cmp6(long ah, long al, long bh, long bl) {
        int c = Long.compareUnsigned(ah, bh);
        return c != 0 ? c : Long.compareUnsigned(al, bl);
    }

    /** Two-letter country code, or null if the address is not in the database. */
    String country(InetAddress ip) {
        byte[] b = ip.getAddress();
        return b.length == 4 ? find4(v4(b)) : find6(b);
    }

    private String find4(long ip) {
        int lo = 0, hi = s4.length - 1, best = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (s4[mid] <= ip) { best = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return best >= 0 && ip <= e4[best] ? codes[(int) c4[best]] : null;
    }

    private String find6(byte[] b) {
        ByteBuffer bb = ByteBuffer.wrap(b);
        long h = bb.getLong(0), l = bb.getLong(8);
        int lo = 0, hi = s6h.length - 1, best = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (cmp6(s6h[mid], s6l[mid], h, l) <= 0) { best = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return best >= 0 && cmp6(h, l, e6h[best], e6l[best]) <= 0 ? codes[(int) c6[best]] : null;
    }
}
