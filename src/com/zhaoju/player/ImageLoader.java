package com.zhaoju.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Async poster loader: memory LRU + disk cache (cacheDir/img). */
public class ImageLoader {
    private static final LruCache<String, Bitmap> MEM;
    private static final ExecutorService EXEC = Executors.newFixedThreadPool(4);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    static {
        int max = (int) (Runtime.getRuntime().maxMemory() / 8);
        MEM = new LruCache<String, Bitmap>(Math.max(max, 8 * 1024 * 1024)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount();
            }
        };
    }

    public static void load(String url, ImageView iv) {
        if (url == null || url.trim().isEmpty()) {
            iv.setImageResource(R.drawable.poster_placeholder);
            return;
        }
        final String key = url.trim();
        Bitmap cached = MEM.get(key);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageResource(R.drawable.poster_placeholder);
        iv.setTag(key);
        final Context app = iv.getContext().getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bm = loadBitmap(app, key);
                if (bm != null) MEM.put(key, bm);
                UI.post(new Runnable() {
                    @Override
                    public void run() {
                        if (key.equals(iv.getTag()) && bm != null) iv.setImageBitmap(bm);
                    }
                });
            }
        });
    }

    /** Drop all decoded bitmaps held in memory (called by CacheCleaner). */
    public static void clearMemoryCache() {
        MEM.evictAll();
    }

    private static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static Bitmap decode(byte[] data) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
        while (maxDim / sample > 640) sample *= 2;
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = sample;
        opt.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return BitmapFactory.decodeByteArray(data, 0, data.length, opt);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap loadBitmap(Context app, String url) {
        try {
            File dir = new File(app.getCacheDir(), "img");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, md5(url) + ".img");
            if (f.exists() && f.length() > 100) {
                byte[] data = readFile(f);
                Bitmap bm = decode(data);
                if (bm != null) return bm;
            }
            byte[] data = download(url);
            if (data == null || data.length == 0) return null;
            Bitmap bm = decode(data);
            if (bm != null) {
                try {
                    FileOutputStream fos = new FileOutputStream(f);
                    fos.write(data);
                    fos.close();
                } catch (Exception ignored) {
                }
            }
            return bm;
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] readFile(File f) {
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] download(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", Zhaoju.userAgent());
            conn.setRequestProperty("Accept", "image/avif,image/webp,image/*,*/*;q=0.8");
            conn.setRequestProperty("Referer", "https://zhaoju1.com/");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            InputStream is = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
