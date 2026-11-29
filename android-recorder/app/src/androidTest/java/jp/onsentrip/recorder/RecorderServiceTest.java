package jp.onsentrip.recorder;

import android.Manifest;
import android.content.*;
import android.location.*;
import android.os.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.util.function.BooleanSupplier;

@RunWith(AndroidJUnit4.class)
public class RecorderServiceTest {
    @Rule public GrantPermissionRule permissions = GrantPermissionRule.grant(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS);
    private Context context;
    private LocationManager manager;
    private static void shell(String command) throws IOException {
        try (ParcelFileDescriptor result = InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command);
             FileInputStream stream = new FileInputStream(result.getFileDescriptor())) {
            while (stream.read() != -1) { /* Wait for completion. */ }
        }
    }
    @Before public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.stopService(new Intent(context, RecorderService.class));
        shell("appops set " + context.getPackageName() + " android:mock_location allow");
        manager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        manager.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false, false, false, false, Criteria.POWER_LOW, Criteria.ACCURACY_FINE);
        manager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);
        shell("input keyevent 224"); shell("wm dismiss-keyguard");
    }
    @After public void tearDown() throws Exception {
        shell("input keyevent 224");
        context.stopService(new Intent(context, RecorderService.class));
        manager.removeTestProvider(LocationManager.GPS_PROVIDER);
    }
    private void fix(double lat) {
        Location location = new Location(LocationManager.GPS_PROVIDER);
        location.setLatitude(lat); location.setLongitude(139.0); location.setAccuracy(10);
        location.setTime(System.currentTimeMillis()); location.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        manager.setTestProviderLocation(LocationManager.GPS_PROVIDER, location);
    }
    private static void waitFor(BooleanSupplier condition, long timeout) {
        long end = SystemClock.elapsedRealtime() + timeout;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(100);
        assertTrue("condition timed out", condition.getAsBoolean());
    }
    @Test public void screenOffRecordingSurvivesAndExportsAfterStop() throws Exception {
        try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            activity.onActivity(a -> a.findViewById(R.id.start_recording).performClick());
            waitFor(() -> RecorderService.running, 10000);
            fix(35.0);
            waitFor(() -> RecordingState.prefs(context).getInt("count", 0) >= 1, 10000);
            String fileName = RecordingState.prefs(context).getString("active", "");
            assertFalse(fileName.isEmpty());
            shell("input keyevent 223");
            waitFor(() -> !context.getSystemService(PowerManager.class).isInteractive(), 5000);
            SystemClock.sleep(32000);
            fix(35.001);
            waitFor(() -> RecordingState.prefs(context).getInt("count", 0) >= 2, 10000);
            assertTrue(RecorderService.running);
            shell("input keyevent 224"); shell("wm dismiss-keyguard");
            activity.onActivity(a -> a.findViewById(R.id.stop_recording).performClick());
            waitFor(() -> !RecorderService.running, 10000);
            PointJournal reopened = new PointJournal(new File(RecordingState.directory(context), fileName));
            assertTrue(reopened.snapshot().size() >= 2);
            StringWriter gpx = new StringWriter();
            assertTrue(GpxWriter.write(reopened.snapshot(), gpx) >= 2);
            assertTrue(gpx.toString().contains("<trkpt"));
            assertEquals("", RecordingState.prefs(context).getString("active", ""));
        }
    }
}
