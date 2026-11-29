package jp.onsentrip.recorder;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.*;

final class RecordingState {
    private RecordingState() {}
    static SharedPreferences prefs(Context context) { return context.getSharedPreferences("recording", Context.MODE_PRIVATE); }
    static File directory(Context context) { return new File(context.getFilesDir(), "tracks"); }
    static void note(Context context, String message) { prefs(context).edit().putString("note", message).apply(); }
    static List<File> files(Context context) {
        File[] all = directory(context).listFiles((dir, name) -> name.matches("trip-[0-9]+-[a-f0-9-]+\\.csv"));
        List<File> files = new ArrayList<>(Arrays.asList(all == null ? new File[0] : all));
        files.sort(Comparator.comparingLong(File::lastModified).reversed()); return files;
    }
}
