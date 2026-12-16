package jp.onsentrip.recorder;

import org.junit.Test;
import java.io.*;
import static org.junit.Assert.*;

public class HealthTrackTest {
    @Test public void sortsAndFiltersWithoutInventingAccuracy() throws IOException {
        var route = new HealthTrack();
        assertThrows(IOException.class, () -> route.write(new StringWriter()));
        route.add(new HealthTrack.Fix(500000, 35, 139, null));
        route.add(new HealthTrack.Fix(1000, 36, 140, 20.0));
        route.add(new HealthTrack.Fix(1000, 33, 139, 10.0));
        route.add(new HealthTrack.Fix(2000, 34, 140, 151.0));
        route.add(new HealthTrack.Fix(3000, Double.NaN, 140, null));
        assertEquals(2, route.size());
        var out = new StringWriter();
        route.write(out);
        String xml = out.toString();
        assertTrue(xml.contains("</trkseg><trkseg>"));
        assertTrue(xml.indexOf("36.0") < xml.indexOf("35.0"));
        assertFalse(xml.contains("accuracy"));
        assertTrue(xml.contains("1970-01-01T00:00:01Z"));
    }
    @Test public void respectsImportLimit() {
        var route = new HealthTrack();
        for (int i = 1; i <= 50000; i++) route.add(new HealthTrack.Fix(i, 35, 139, null));
        assertTrue(route.ready());
        route.add(new HealthTrack.Fix(50001, 35, 139, null));
        assertFalse(route.ready());
    }
}
