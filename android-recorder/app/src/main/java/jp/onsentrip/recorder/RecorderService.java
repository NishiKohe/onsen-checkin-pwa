package jp.onsentrip.recorder;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import java.io.IOException;
import java.time.Instant;

public final class RecorderService extends Service implements LocationListener {
    public static final String START = "jp.onsentrip.recorder.START", STOP = "jp.onsentrip.recorder.STOP";
    private static final String CHANNEL = "trip_recording";
    private static final int NOTIFICATION = 1;
    public static volatile boolean running = false;
    private LocationManager manager;
    private PointJournal journal;
    private long lastTime = 0;
    private int count = 0;
    private boolean userStopped = false;
    private String utcDay = "";
    @Override public void onCreate() {
        super.onCreate();
        manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL, "旅の位置記録", NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) { userStopped = true; stopSelf(); return START_NOT_STICKY; }
        if (!START.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (running) return START_NOT_STICKY;
        try {
            // Called only by the visible Activity after a deliberate start action.
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) throw new SecurityException("正確な位置情報を許可してください");
            Notification notification = notification("位置取得を待っています");
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(NOTIFICATION, notification);
            openJournal();
            boolean registered = false;
            for (String provider : new String[] { LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER }) {
                if (manager.getAllProviders().contains(provider)) {
                    manager.requestLocationUpdates(provider, 30000L, 20f, this, Looper.getMainLooper()); registered = true;
                }
            }
            if (!registered) throw new IllegalStateException("位置情報の取得先がありません");
            running = true;
            RecordingState.note(this, "位置取得を待っています。屋外でしばらくお待ちください。");
        } catch (RuntimeException | IOException error) {
            RecordingState.note(this, "開始できませんでした：" + error.getMessage()); stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void openJournal() throws IOException {
        journal = PointJournal.create(RecordingState.directory(this));
        utcDay = Instant.now().toString().substring(0, 10); count = 0; lastTime = 0;
        if (!RecordingState.prefs(this).edit().putString("active", journal.file().getName()).putInt("count", 0).putLong("lastTime", 0).commit()) throw new IOException("記録状態を保存できませんでした");
    }
    @Override public void onLocationChanged(Location location) {
        if (!running || journal == null) return;
        long now = System.currentTimeMillis(), time = location.getTime();
        if (!location.hasAccuracy() || time < now - 120000 || time > now + 10000 || time <= lastTime || (lastTime > 0 && time - lastTime < 15000)) return;
        PointJournal.Point point = new PointJournal.Point(time, location.getLatitude(), location.getLongitude(), location.getAccuracy());
        if (!point.valid()) { RecordingState.note(this, "精度が低いため取得を待っています（150m以内が対象）。"); return; }
        try {
            // Keep files within the GPX import limit; never delete earlier sessions.
            if (count >= 40000 || !Instant.ofEpochMilli(time).toString().startsWith(utcDay)) openJournal();
            journal.append(point); lastTime = time; count++;
            RecordingState.prefs(this).edit().putInt("count", count).putLong("lastTime", time).putString("note", "位置を記録しました。精度 約" + Math.round(point.accuracy()) + "m").apply();
            if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(count + "点を端末内に記録・停止はここから"));
        } catch (IOException error) {
            RecordingState.note(this, "保存できないため停止しました：" + error.getMessage()); stopSelf();
        }
    }
    private Notification notification(String message) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, RecorderService.class).setAction(STOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("旅の記録を実行中").setContentText(message).setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(null, "記録を停止", stop).build()).build();
    }
    @Override public void onProviderDisabled(String provider) { RecordingState.note(this, "位置情報が利用できません。再開を待っています。"); }
    @Override public void onProviderEnabled(String provider) { RecordingState.note(this, "位置取得を待っています。"); }
    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onDestroy() {
        try { if (manager != null) manager.removeUpdates(this); } catch (SecurityException ignored) { /* Permission may have been revoked. */ }
        running = false;
        RecordingState.prefs(this).edit().remove("active").apply();
        if (userStopped) RecordingState.note(this, "停止しました。保存済みの記録をGPXに書き出せます。");
        stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
