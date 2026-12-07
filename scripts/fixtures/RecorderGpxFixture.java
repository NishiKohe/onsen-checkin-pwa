import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import jp.onsentrip.recorder.GpxWriter;
import jp.onsentrip.recorder.PointJournal;

/** Feeds synthetic locations through the production journal and GPX exporter. */
public final class RecorderGpxFixture {
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        double lat = Double.parseDouble(args[1]), lng = Double.parseDouble(args[2]);
        String[] times = {"2026-11-19T23:59:00Z", "2026-11-20T00:01:00Z"};
        for (int i = 0; i < times.length; i++) {
            // Two journals represent the real recorder's UTC-day file split.
            PointJournal journal = PointJournal.create(output.resolve("journal").toFile());
            journal.append(new PointJournal.Point(Instant.parse(times[i]).toEpochMilli(), lat, lng, 12f));
            try (var out = Files.newBufferedWriter(output.resolve("segment-" + i + ".gpx"), StandardCharsets.UTF_8)) {
                GpxWriter.write(new PointJournal(journal.file()).snapshot(), out);
            }
        }
    }
}
