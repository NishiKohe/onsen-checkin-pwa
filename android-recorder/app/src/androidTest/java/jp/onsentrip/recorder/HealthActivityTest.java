package jp.onsentrip.recorder;

import android.widget.TextView;
import android.health.connect.datatypes.*;
import android.widget.LinearLayout;
import java.time.Instant;
import java.util.Arrays;
import androidx.test.core.app.ActivityScenario;
import androidx.test.filters.SdkSuppress;
import org.junit.Test;
import static org.junit.Assert.*;

@SdkSuppress(minSdkVersion = 34)
public class HealthActivityTest {
    @Test public void noPermissionDoesNotReadOrForcePrompt() {
        try (var scenario = ActivityScenario.launch(HealthActivity.class)) {
            scenario.onActivity(a -> {
                TextView status = a.findViewById(R.id.health_status);
                assertNotNull(status);
                if (a.findViewById(R.id.health_refresh) == null) {
                    assertTrue(status.getText().toString().contains("利用できません"));
                    return;
                }
                assertTrue(status.getText().toString().contains("運動 未許可"));
                assertTrue(a.findViewById(R.id.health_refresh).performClick());
                assertFalse(a.isFinishing());
            });
        }
    }

    @Test public void onlySessionsWithRoutesOfferSharing() {
        var meta = new Metadata.Builder()
                .setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED)
                .setDataOrigin(new DataOrigin.Builder().setPackageName("com.sec.android.app.shealth").build())
                .build();
        Instant t = Instant.now().minusSeconds(1200);
        var builder = new ExerciseSessionRecord.Builder(meta, t, t.plusSeconds(600),
                ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING);
        var noRoute = builder.build();
        var sample = new ExerciseRoute.Location.Builder(t.plusSeconds(10), 35.0, 139.0).build();
        var withRoute = builder.setRoute(new ExerciseRoute(Arrays.asList(sample))).build();
        try (var scenario = ActivityScenario.launch(HealthActivity.class)) {
            scenario.onActivity(a -> {
                LinearLayout rows = a.findViewById(R.id.health_sessions);
                org.junit.Assume.assumeNotNull(rows);
                a.show(Arrays.asList(noRoute, withRoute));
                assertEquals(3, rows.getChildCount());
                String first = ((TextView) rows.getChildAt(0)).getText().toString();
                assertTrue(first.contains("Samsung Health"));
                assertTrue(first.contains("自動記録"));
                assertTrue(first.contains("経路なし"));
                assertEquals("この経路を確認", ((TextView) rows.getChildAt(2)).getText().toString());
            });
        }
    }
}
