package jp.onsentrip.recorder;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import javax.xml.parsers.DocumentBuilderFactory;

public class PointJournalTest {
    @Test public void interruptedJournalRemainsRecoverableAndExportsMeasuredPoints() throws Exception {
        File directory = Files.createTempDirectory("trip-journal").toFile();
        PointJournal log = PointJournal.create(directory);
        long first = 1795338000000L;
        log.append(new PointJournal.Point(first, 35.0, 139.0, 12));
        try (FileOutputStream out = new FileOutputStream(log.file(), true)) { out.write((first + 300000 + ",35,139,1").getBytes(StandardCharsets.UTF_8)); }
        PointJournal reopened = new PointJournal(log.file());
        assertEquals(1, reopened.snapshot().size());
        reopened.append(new PointJournal.Point(first + 600000, 35.001, 139.001, 15));
        assertEquals(2, reopened.snapshot().size());
        StringWriter xml = new StringWriter();
        assertEquals(2, GpxWriter.write(reopened.snapshot(), xml));
        var factory = DocumentBuilderFactory.newInstance(); factory.setNamespaceAware(true);
        var doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8)));
        assertEquals(2, doc.getElementsByTagNameNS("*", "trkpt").getLength());
        assertEquals(2, doc.getElementsByTagNameNS("*", "trkseg").getLength());
        assertTrue(xml.toString().contains("Z</time>"));
        assertTrue(log.file().exists());
    }
    @Test public void invalidPointsAndEmptyExportsAreRejected() throws Exception {
        PointJournal log = PointJournal.create(Files.createTempDirectory("trip-invalid").toFile());
        for (var p : new PointJournal.Point[] {
            new PointJournal.Point(1, 91, 139, 10), new PointJournal.Point(1, 35, 181, 10),
            new PointJournal.Point(1, Double.NaN, 139, 10), new PointJournal.Point(1, 35, 139, 151),
            new PointJournal.Point(0, 35, 139, 10), new PointJournal.Point(1, 35, 139, Float.NaN)
        }) assertThrows(IllegalArgumentException.class, () -> log.append(p));
        assertThrows(IOException.class, () -> GpxWriter.write(log.snapshot(), new StringWriter()));
        assertEquals(0, log.snapshot().size());
    }
    @Test public void oldSessionsAndChronologicalOrderArePreserved() throws Exception {
        File directory = Files.createTempDirectory("trip-sessions").toFile();
        PointJournal first = PointJournal.create(directory), second = PointJournal.create(directory);
        first.append(new PointJournal.Point(200, 35, 139, 10));
        first.append(new PointJournal.Point(100, 36, 140, 10));
        assertEquals(1, first.snapshot().size());
        assertNotEquals(first.file(), second.file());
        assertEquals(2, directory.list().length);
    }
}
