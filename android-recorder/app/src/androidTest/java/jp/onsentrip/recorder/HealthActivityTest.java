package jp.onsentrip.recorder;

import android.widget.TextView;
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
}
