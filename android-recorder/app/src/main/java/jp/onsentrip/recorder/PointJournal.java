package jp.onsentrip.recorder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Append-only private journal. Completed rows remain readable after an interrupted write. */
public final class PointJournal {
    private static final Object LOCK = new Object();
    public record Point(long time, double lat, double lng, float accuracy) {
        public boolean valid() {
            return time > 0 && Double.isFinite(lat) && Double.isFinite(lng) && Math.abs(lat) <= 90 && Math.abs(lng) <= 180
                && Float.isFinite(accuracy) && accuracy >= 0 && accuracy <= 150;
        }
    }
    private final File file;
    public PointJournal(File file) { this.file = file; }
    public File file() { return file; }
    public static PointJournal create(File directory) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("記録フォルダーを作れませんでした");
        File file = new File(directory, "trip-" + System.currentTimeMillis() + "-" + UUID.randomUUID() + ".csv");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write("# trip-recorder-v1\n".getBytes(StandardCharsets.UTF_8)); out.getFD().sync();
        }
        return new PointJournal(file);
    }
    public void append(Point point) throws IOException {
        if (!point.valid()) throw new IllegalArgumentException("invalid point");
        synchronized (LOCK) {
            boolean incomplete;
            try (RandomAccessFile old = new RandomAccessFile(file, "r")) {
                incomplete = old.length() > 0;
                if (incomplete) { old.seek(old.length() - 1); incomplete = old.read() != '\n'; }
            }
            String row = (incomplete ? "# incomplete\n" : "") + point.time + "," + point.lat + "," + point.lng + "," + point.accuracy + "\n";
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(row.getBytes(StandardCharsets.UTF_8)); out.getFD().sync();
            }
        }
    }
    public List<Point> snapshot() throws IOException {
        synchronized (LOCK) {
            List<Point> points = new ArrayList<>();
            try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                boolean complete;
                try (RandomAccessFile raw = new RandomAccessFile(file, "r")) {
                    complete = raw.length() == 0;
                    if (!complete) { raw.seek(raw.length() - 1); complete = raw.read() == '\n'; }
                }
                String row = reader.readLine();
                while (row != null) {
                    String next = reader.readLine();
                    if (next == null && !complete) break;
                    if (!row.startsWith("#")) {
                        String[] parts = row.split(",", -1);
                        if (parts.length == 4) try {
                            Point point = new Point(Long.parseLong(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Float.parseFloat(parts[3]));
                            if (point.valid() && (points.isEmpty() || point.time > points.get(points.size() - 1).time)) points.add(point);
                        } catch (IllegalArgumentException ignored) { /* A torn row is not a measured location. */ }
                    }
                    row = next;
                }
            }
            return points;
        }
    }
}
