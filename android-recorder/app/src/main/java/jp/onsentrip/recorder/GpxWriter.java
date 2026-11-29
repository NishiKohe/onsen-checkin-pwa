package jp.onsentrip.recorder;

import java.io.*;
import java.time.Instant;
import java.util.List;

public final class GpxWriter {
    private GpxWriter() {}
    public static int write(List<PointJournal.Point> points, Writer out) throws IOException {
        if (points.isEmpty()) throw new IOException("記録点がありません。位置を取得できてから書き出してください。");
        out.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Trip Recorder Prototype\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><name>旅の記録</name><trkseg>\n");
        long previous = 0; int count = 0;
        for (PointJournal.Point point : points) {
            if (!point.valid() || point.time() <= previous) throw new IOException("記録の順序または位置が不正です");
            if (previous > 0 && point.time() - previous > 300000) out.write("</trkseg><trkseg>\n");
            out.write("<trkpt lat=\"" + point.lat() + "\" lon=\"" + point.lng() + "\"><time>" + Instant.ofEpochMilli(point.time()) + "</time><extensions><accuracy xmlns=\"https://nishikohe.github.io/onsen-checkin-pwa/gpx\">" + point.accuracy() + "</accuracy></extensions></trkpt>\n");
            previous = point.time(); count++;
        }
        out.write("</trkseg></trk></gpx>\n"); out.flush(); return count;
    }
}
