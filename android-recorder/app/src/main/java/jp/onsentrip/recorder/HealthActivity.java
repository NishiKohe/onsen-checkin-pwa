package jp.onsentrip.recorder;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.health.connect.*;
import android.health.connect.datatypes.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;

@android.annotation.TargetApi(34)
public final class HealthActivity extends Activity {
    private static final String STEPS = "android.permission.health.READ_STEPS";
    private static final String EXERCISE = "android.permission.health.READ_EXERCISE";
    private static final int ACCESS = 20, ROUTE = 21, SAVE = 22;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("MM/dd HH:mm")
            .withZone(ZoneId.systemDefault());
    private HealthConnectManager manager;
    private LinearLayout body, sessions;
    private TextView status, steps, exercises, route;
    private Button save;
    private HealthTrack track;
    private int generation;
    private String selection;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        setContentView(scroll);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars());
            body.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom);
            return insets;
        });
        label(body, "Health Connect 連携", 24);
        label(body, "旅の振り返りに使える歩数と運動履歴を確認します。経路は選んだ運動だけ共有を求めます。健康データの書き込みや外部送信は行いません。GPXには位置と時刻が含まれます。保存先の共有設定に注意してください。", 15);
        if (Intent.ACTION_VIEW_PERMISSION_USAGE.equals(getIntent().getAction())) return;
        status = label(body, "", 16);
        status.setId(R.id.health_status);
        manager = getSystemService(HealthConnectManager.class);
        if (manager == null) {
            status.setText("この端末では Health Connect を利用できません。");
            return;
        }
        button(body, "歩数・運動の読み取りを許可", v -> {
            try { requestPermissions(new String[]{STEPS, EXERCISE}, ACCESS); }
            catch (RuntimeException e) { status.setText("権限設定から許可してください。"); }
        });
        button(body, "権限設定を開く", v -> {
            try { startActivity(new Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
                    .putExtra(Intent.EXTRA_PACKAGE_NAME, getPackageName())); }
            catch (RuntimeException e) { status.setText("端末の設定から Health Connect を開いてください。"); }
        });
        button(body, "直近7日間を確認", v -> refresh()).setId(R.id.health_refresh);
        steps = label(body, "", 17);
        exercises = label(body, "", 17);
        route = label(body, state == null ? "" : "画面を再作成しました。必要な運動を選び直してください。", 16);
        save = button(body, "共有された経路をGPXに保存", v -> chooseFile());
        save.setEnabled(false);
        label(body, "Samsung Health で同期後に確認してください。歩数は全アプリの集計です。運動の提供元だけでは Watch6 での計測か判別できません。", 14);
        sessions = new LinearLayout(this);
        sessions.setId(R.id.health_sessions);
        sessions.setOrientation(LinearLayout.VERTICAL);
        body.addView(sessions);
        if (state != null) selection = state.getString("selection");
    }

    private TextView label(LinearLayout parent, String value, int size) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setText(value);
        t.setPadding(0, 12, 0, 12);
        parent.addView(t);
        return t;
    }
    private Button button(LinearLayout parent, String title, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(title);
        b.setOnClickListener(onClick);
        parent.addView(b, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }
    private boolean allowed(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }
    @Override protected void onResume() {
        super.onResume();
        if (manager == null) return;
        status.setText("歩数 " + (allowed(STEPS) ? "許可" : "未許可") + "　運動 " + (allowed(EXERCISE) ? "許可" : "未許可"));
        if (!allowed(STEPS)) steps.setText("");
        if (!allowed(EXERCISE)) {
            sessions.removeAllViews();
            exercises.setText("");
            clearTrack();
        }
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("selection", selection);
        super.onSaveInstanceState(state);
    }
    @Override protected void onStop() {
        generation++;
        super.onStop();
    }
    private void clearTrack() {
        track = null;
        save.setEnabled(false);
        route.setText("");
    }
    private void refresh() {
        int ticket = ++generation;
        clearTrack();
        sessions.removeAllViews();
        Instant now = Instant.now();
        var range = new TimeInstantRangeFilter.Builder().setStartTime(now.minus(Duration.ofDays(7)))
                .setEndTime(now).build();
        steps.setText("歩数は未許可です。");
        exercises.setText("運動は未許可です。");
        if (allowed(STEPS)) {
            steps.setText("歩数を集計中…");
            try {
                var request = new AggregateRecordsRequest.Builder<Long>(range)
                        .addAggregationType(StepsRecord.STEPS_COUNT_TOTAL).build();
                manager.aggregate(request, getMainExecutor(), new OutcomeReceiver<>() {
                    public void onResult(AggregateRecordsResponse<Long> result) {
                        if (ticket != generation || !allowed(STEPS)) return;
                        Long count = result.get(StepsRecord.STEPS_COUNT_TOTAL);
                        steps.setText(count == null ? "歩数の記録なし" : "7日間の合計　" + count + " 歩");
                    }
                    public void onError(HealthConnectException e) {
                        if (ticket == generation) steps.setText("歩数を取得できません。権限と同期を確認してください。");
                    }
                });
            } catch (RuntimeException e) { steps.setText("歩数を取得できません。"); }
        }
        if (!allowed(EXERCISE)) return;
        exercises.setText("運動を確認中…");
        try {
            var request = new ReadRecordsRequestUsingFilters.Builder<>(ExerciseSessionRecord.class)
                    .setTimeRangeFilter(range).setAscending(false).setPageSize(50).build();
            manager.readRecords(request, getMainExecutor(), new OutcomeReceiver<>() {
                public void onResult(ReadRecordsResponse<ExerciseSessionRecord> result) {
                    if (ticket == generation && allowed(EXERCISE)) show(result.getRecords());
                }
                public void onError(HealthConnectException e) {
                    if (ticket == generation) exercises.setText("運動を取得できません。権限と同期を確認してください。");
                }
            });
        } catch (RuntimeException e) { exercises.setText("運動を取得できません。"); }
    }
    void show(List<ExerciseSessionRecord> list) {
        int routes = 0;
        for (var item : list) {
            var meta = item.getMetadata();
            String source = meta.getDataOrigin().getPackageName();
            if ("com.sec.android.app.shealth".equals(source)) source = "Samsung Health";
            String method = switch (meta.getRecordingMethod()) {
                case Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED -> "自動記録";
                case Metadata.RECORDING_METHOD_ACTIVELY_RECORDED -> "手動開始";
                case Metadata.RECORDING_METHOD_MANUAL_ENTRY -> "手入力";
                default -> "記録方法不明";
            };
            String kind = item.getExerciseType() == ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING
                    ? "ウォーキング" : "運動 #" + item.getExerciseType();
            String title = STAMP.format(item.getStartTime()) + "　" + kind;
            long minutes = Duration.between(item.getStartTime(), item.getEndTime()).toMinutes();
            label(sessions, title + "\n" + minutes + "分（経過）・" + method + "\n" + source
                    + (item.hasRoute() ? "" : "\n共有対象の経路なし"), 16);
            if (!item.hasRoute()) continue;
            routes++;
            button(sessions, "この経路を確認", v -> {
                clearTrack();
                selection = title;
                try {
                    startActivityForResult(new Intent(HealthConnectManager.ACTION_REQUEST_EXERCISE_ROUTE)
                            .putExtra(HealthConnectManager.EXTRA_SESSION_ID, meta.getId()), ROUTE);
                } catch (RuntimeException e) { report("経路の共有画面を開けませんでした。"); }
            });
        }
        exercises.setText(list.isEmpty() ? "運動の記録なし。Samsung Health の同期と書き込み許可を確認してください。"
                : "運動 " + list.size() + " 件中、経路あり " + routes + " 件（最新50件まで）");
    }
    private void report(String text) {
        route.setText(text);
        route.post(() -> route.requestRectangleOnScreen(new android.graphics.Rect(0, 0, route.getWidth(), route.getHeight() + save.getHeight())));
    }
    private void chooseFile() {
        if (track == null || !track.ready() || !allowed(EXERCISE)) return;
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/gpx+xml").putExtra(Intent.EXTRA_TITLE, "walk-" + System.currentTimeMillis() + ".gpx"), SAVE);
        } catch (RuntimeException e) { report("保存先を選べませんでした。"); }
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (manager == null || !allowed(EXERCISE)) return;
        if (code == ROUTE) {
            clearTrack();
            ExerciseRoute shared = result == RESULT_OK && data != null
                    ? data.getParcelableExtra(HealthConnectManager.EXTRA_EXERCISE_ROUTE, ExerciseRoute.class) : null;
            if (shared == null) { report("経路は共有されませんでした。"); return; }
            track = new HealthTrack();
            for (var p : shared.getRouteLocations()) {
                var accuracy = p.getHorizontalAccuracy();
                track.add(new HealthTrack.Fix(p.getTime().toEpochMilli(), p.getLatitude(), p.getLongitude(),
                        accuracy == null ? null : accuracy.getInMeters()));
            }
            save.setEnabled(track.ready());
            report(selection + "\n有効な位置 " + track.size() + " 点 / 全 " + shared.getRouteLocations().size()
                    + " 点" + (track.ready() ? "" : "（保存可能範囲は1〜50,000点）"));
        } else if (code == SAVE && result == RESULT_OK && data != null && data.getData() != null) {
            if (track == null) { report("経路を再度共有してください。保存は完了していません。"); return; }
            var chosen = track;
            var uri = data.getData();
            save.setEnabled(false);
            report("保存中…");
            new Thread(() -> {
                try (var stream = getContentResolver().openOutputStream(uri, "w");
                     var out = new OutputStreamWriter(stream, StandardCharsets.UTF_8)) {
                    chosen.write(out);
                } catch (IOException | RuntimeException e) {
                    runOnUiThread(() -> {
                        if (track == chosen) { save.setEnabled(true); report("保存できませんでした。保存先を確認してください。"); }
                    });
                    return;
                }
                runOnUiThread(() -> {
                    if (track == chosen) { clearTrack(); report(chosen.size() + " 点のGPXを保存しました。"); }
                });
            }, "health-export").start();
        }
    }
}
