package com.zhaoju.player;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds and removes junk generated while using the app: poster disk cache,
 * general cache dirs and leftover update installers.
 * Never touches SharedPreferences (history, settings, login, sources) or other
 * files in filesDir, so no user data is lost.
 */
public class CacheCleaner {

    private static final String TAG = "ZJCache";

    private static class Target {
        final File dir;
        final boolean all; // true: delete every child; false: only installer leftovers

        Target(File dir, boolean all) {
            this.dir = dir;
            this.all = all;
        }
    }

    private static void targets(Context c, List<Target> out) {
        File cache = c.getCacheDir();
        if (cache != null) out.add(new Target(cache, true));
        File extCache = c.getExternalCacheDir();
        if (extCache != null) out.add(new Target(extCache, true));
        File dl = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dl != null) out.add(new Target(dl, false));
    }

    private static boolean isJunk(File f) {
        String n = f.getName();
        return n.endsWith(".apk") || n.endsWith(".part") || n.endsWith(".tmp");
    }

    private static long sizeOf(File f, boolean all) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return (all || isJunk(f)) ? f.length() : 0;
        long sum = 0;
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) sum += sizeOf(x, all);
        return sum;
    }

    /** Bytes that a cleanup would free. */
    public static long size(Context c) {
        List<Target> ts = new ArrayList<>();
        targets(c, ts);
        long sum = 0;
        for (Target t : ts) sum += sizeOf(t.dir, t.all);
        return sum;
    }

    private static long deleteInside(File dir, boolean all) {
        long freed = 0;
        File[] fs = dir.listFiles();
        if (fs == null) return 0;
        for (File f : fs) {
            if (f.isDirectory()) {
                freed += deleteInside(f, all);
                f.delete();
            } else if (all || isJunk(f)) {
                long n = f.length();
                if (f.delete()) freed += n;
            }
        }
        return freed;
    }

    /** Deletes the junk and clears the in-memory poster LRU. Returns bytes freed. */
    public static long clear(Context c) {
        long freed = 0;
        List<Target> ts = new ArrayList<>();
        targets(c, ts);
        for (Target t : ts) freed += deleteInside(t.dir, t.all);
        ImageLoader.clearMemoryCache();
        Log.i(TAG, "cleared " + freed + " bytes");
        return freed;
    }

    public static String fmt(long n) {
        if (n <= 0) return "0 B";
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format("%.1f KB", n / 1024f);
        return String.format("%.1f MB", n / (1024f * 1024f));
    }
}
