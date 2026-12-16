package jp.onsentrip.recorder;

import java.io.*;
import java.time.Instant;
import java.util.*;

/** Health Connect may omit accuracy. Do not fabricate accuracy for a shared route. */
final class HealthTrack {
    record Fix(long time, double lat, double lon, Double accuracy) {}
    private final TreeMap<Long, Fix> fixes = new TreeMap<>();

    void add(Fix p) {
        if (p.time <= 0 || !Double.isFinite(p.lat) || !Double.isFinite(p.lon)
                || Math.abs(p.lat) > 90 || Math.abs(p.lon) > 180) return;
        if (p.accuracy != null && (!Double.isFinite(p.accuracy) || p.accuracy < 0 || p.accuracy > 150)) return;
        fixes.putIfAbsent(p.time, p);
    }
    int size() { return fixes.size(); }
    boolean ready() { return size() > 0 && size() <= 50000; }

    void write(Writer out) throws IOException {
        if (!ready()) throw new IOException("経路の点数が範囲外です");
        out.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Trip Recorder HC\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><trkseg>\n");
        long last = 0;
        for (Fix p : fixes.values()) {
            if (last != 0 && p.time - last > 300000) out.write("</trkseg><trkseg>\n");
            out.write("<trkpt lat=\"" + p.lat + "\" lon=\"" + p.lon + "\"><time>"
                    + Instant.ofEpochMilli(p.time) + "</time></trkpt>\n");
            last = p.time;
        }
        out.write("</trkseg></trk></gpx>\n");
        out.flush();
    }
}
