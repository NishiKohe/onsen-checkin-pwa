package jp.onsentrip.recorder;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int PERMISSIONS = 10, EXPORT = 11;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() { @Override public void run() { refreshStatus(); handler.postDelayed(this, 2000); } };
    private TextView status, exportStatus;
    private Button start, stop, export;
    private Spinner sessions;
    private List<File> files = new ArrayList<>();
    private File exporting;
    private boolean exportingNow = false;
    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * getResources().getDisplayMetrics().density); layout.setPadding(padding, padding, padding, padding);
        scroll.addView(layout); setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 30) scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            layout.setPadding(padding + bars.left, padding + bars.top, padding + bars.right, padding + bars.bottom); return insets;
        }); else scroll.setFitsSystemWindows(true);
        getWindow().setStatusBarColor(Color.rgb(25, 60, 59));
        TextView title = label("旅の記録（試作）", 26); layout.addView(title);
        layout.addView(label("出発前に開始し、終了後にGPXへ書き出します。位置情報はこの端末内に保存します。", 17));
        status = label("", 17); status.setId(R.id.recording_status); layout.addView(status);
        start = button(layout, "旅行の記録を開始", R.id.start_recording, v -> requestStart());
        stop = button(layout, "記録を停止", R.id.stop_recording, v -> startService(new Intent(this, RecorderService.class).setAction(RecorderService.STOP)));
        button(layout, "位置情報・通知の設定", 0, v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        if (Build.VERSION.SDK_INT >= 34) button(layout, "Health Connect 連携を確認", 0,
            v -> startActivity(new Intent(this, HealthActivity.class)));
        layout.addView(label("保存済みの記録", 21));
        sessions = new Spinner(this); layout.addView(sessions);
        button(layout, "記録の一覧を更新", 0, v -> refreshFiles());
        export = button(layout, "選んだ記録をGPXに書き出す", R.id.export_recording, v -> chooseExport());
        exportStatus = label("", 16); layout.addView(exportStatus);
        button(layout, "温泉チェックアプリを開く", 0, v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://nishikohe.github.io/onsen-checkin-pwa/"))));
        layout.addView(label("開始には正確な位置情報の許可が必要です。通知も許可すると停止操作がしやすくなります。画面OFF中も記録する設計ですが、端末の省電力設定や強制停止で中断することがあります。", 14));
        layout.addView(label("記録中の通知から停止できます。記録点が3分以上増えていない場合は最終取得時刻を確認してください。長い記録はUTCの日付ごとに別ファイルに分かれます。", 14));
        layout.addView(label("アプリを削除すると端末内の記録も消えます。必要な記録は先にGPXへ書き出してください。書き出したGPXは温泉チェックアプリの「旅行」から取り込めます（GPX取込版が必要）。", 14));
        refreshFiles();
    }
    private TextView label(String value, int sp) {
        TextView text = new TextView(this); text.setText(value); text.setTextSize(sp); text.setPadding(0, 12, 0, 12); return text;
    }
    private Button button(LinearLayout layout, String title, int id, View.OnClickListener listener) {
        Button button = new Button(this); button.setText(title); button.setMinHeight(64); if (id != 0) button.setId(id);
        button.setOnClickListener(listener); layout.addView(button, new LinearLayout.LayoutParams(-1, -2)); return button;
    }
    private void requestStart() {
        List<String> missing = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.ACCESS_COARSE_LOCATION); missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!missing.isEmpty()) { requestPermissions(missing.toArray(new String[0]), PERMISSIONS); return; }
        startRecording();
    }
    private void startRecording() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            RecordingState.note(this, "正確な位置情報が許可されていません。設定から許可してください。"); refreshStatus(); return;
        }
        try { startForegroundService(new Intent(this, RecorderService.class).setAction(RecorderService.START)); }
        catch (RuntimeException error) { RecordingState.note(this, "開始できませんでした。画面を開いた状態で再度お試しください。"); }
        handler.postDelayed(() -> { refreshStatus(); refreshFiles(); }, 500);
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == PERMISSIONS) startRecording();
    }
    private void refreshStatus() {
        if (status == null) return;
        var prefs = RecordingState.prefs(this);
        long at = prefs.getLong("lastTime", 0); int count = prefs.getInt("count", 0);
        String time = at > 0 ? new SimpleDateFormat("MM/dd HH:mm:ss", Locale.JAPAN).format(new Date(at)) : "まだありません";
        String heading = RecorderService.running ? "記録中" : prefs.getString("active", "").isEmpty() ? "停止中" : "前回の記録が中断しています";
        status.setText(heading + "\n今回の記録：" + count + "点\n最終取得：" + time + "\n" + prefs.getString("note", "開始ボタンで旅行の記録を始められます。")
            + (RecorderService.running && at > 0 && System.currentTimeMillis() - at > 180000 ? "\n3分以上記録できていません。位置情報や省電力設定を確認してください。" : ""));
        start.setEnabled(!RecorderService.running); stop.setEnabled(RecorderService.running);
    }
    private void refreshFiles() {
        String selected = sessions.getSelectedItemPosition() >= 0 && sessions.getSelectedItemPosition() < files.size() ? files.get(sessions.getSelectedItemPosition()).getName() : "";
        files = RecordingState.files(this);
        List<String> labels = new ArrayList<>(); int index = 0;
        for (int i = 0; i < files.size(); i++) {
            File file = files.get(i);
            String stamp = file.getName().split("-")[1];
            labels.add(new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.JAPAN).format(new Date(Long.parseLong(stamp))) + "（" + file.length() + " bytes）");
            if (file.getName().equals(selected)) index = i;
        }
        if (labels.isEmpty()) labels.add("保存済みの記録はありません");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels); adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sessions.setAdapter(adapter); sessions.setSelection(index); export.setEnabled(!files.isEmpty() && !exportingNow);
    }
    private void chooseExport() {
        if (files.isEmpty() || exportingNow) return;
        exporting = files.get(sessions.getSelectedItemPosition());
        try {
            if (new PointJournal(exporting).snapshot().isEmpty()) { exportStatus.setText("まだ位置を取得できていません。屋外で記録してから書き出してください。"); return; }
        } catch (IOException error) { exportStatus.setText("記録を開けませんでした。"); return; }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/gpx+xml")
            .putExtra(Intent.EXTRA_TITLE, exporting.getName().replace(".csv", ".gpx"));
        startActivityForResult(intent, EXPORT);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != EXPORT || resultCode != RESULT_OK || data == null || data.getData() == null || exporting == null) return;
        Uri uri = data.getData(); File selected = exporting; exportingNow = true; export.setEnabled(false); exportStatus.setText("GPXを書き出しています…");
        new Thread(() -> {
            String message;
            try (OutputStream stream = getContentResolver().openOutputStream(uri, "w")) {
                if (stream == null) throw new IOException("保存先を開けませんでした");
                try (Writer out = new OutputStreamWriter(stream, StandardCharsets.UTF_8)) {
                    int count = GpxWriter.write(new PointJournal(selected).snapshot(), out); message = count + "点を書き出しました。元の記録も端末内に残っています。";
                }
            } catch (IOException | RuntimeException error) { message = "書き出せませんでした。保存先を確認して再度お試しください。"; }
            String finalMessage = message;
            runOnUiThread(() -> { exportingNow = false; exportStatus.setText(finalMessage); refreshFiles(); });
        }, "gpx-export").start();
    }
    @Override protected void onResume() { super.onResume(); handler.post(poll); if (sessions != null) refreshFiles(); }
    @Override protected void onPause() { handler.removeCallbacks(poll); super.onPause(); }
}
