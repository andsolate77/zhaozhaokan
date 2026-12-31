package com.zhaoju.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.util.Log;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-app APK downloader with a live progress dialog, installer launch and cleanup.
 * Downloads into the app's own external files dir, so no storage permission is needed
 * and the file can be deleted right after installation.
 */
public class UpdateDownloader {

    public static final String APK_AUTHORITY = "com.zhaoju.player.apk";
    private static final String TAG = "ZJUpdate";
    private static final long STALE_MS = 24L * 60 * 60 * 1000;

    /** Delete every downloaded APK (called after the package was replaced). */
    public static void cleanupAfterInstall(Context c) {
        deleteApks(c, 0);
    }

    /** Delete abandoned downloads older than a day (called on app start). */
    public static void cleanupStale(Context c) {
        deleteApks(c, STALE_MS);
    }

    private static File downloadDir(Context c) {
        File d = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (d == null) d = c.getFilesDir();
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static void deleteApks(Context c, long minAgeMs) {
        try {
            File d = downloadDir(c);
            File[] fs = d.listFiles();
            if (fs == null) return;
            long now = System.currentTimeMillis();
            for (File f : fs) {
                String n = f.getName();
                if (!n.endsWith(".apk") && !n.endsWith(".part")) continue;
                if (minAgeMs > 0 && now - f.lastModified() < minAgeMs) continue;
                if (f.delete()) Log.i(TAG, "deleted installer " + n);
            }
        } catch (Exception e) {
            Log.i(TAG, "cleanup failed: " + e);
        }
    }

    /**
     * @param url      browser_download_url from the release asset
     * @param tag      release tag, used for the file name
     * @param assetId  release asset id, used as an api.github.com fallback endpoint
     */
    public static void start(final Activity act, final String url, final String tag, final long assetId) {
        if (url == null || url.isEmpty()) {
            Ui.toast(act, "该版本未提供 APK 下载");
            return;
        }

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(act, 20);
        box.setPadding(pad, pad, pad, Ui.dp(act, 8));
        TextView hint = Ui.tv(act, "正在连接下载服务器…", 13f, Ui.TEXT2, false);
        box.addView(hint, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ProgressBar bar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(false);
        bar.setMax(1000);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(act, 14);
        box.addView(bar, blp);
        final TextView sub = Ui.tv(act, "0%", 12f, Ui.TEXT, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(act, 8);
        box.addView(sub, slp);

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AlertDialog dlg = new AlertDialog.Builder(act)
                .setTitle("下载更新 " + tag)
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("取消", (d, w) -> cancelled.set(true))
                .show();
        final ProgressBar fBar = bar;
        final TextView fHint = hint;
        final TextView fSub = sub;

        Net.bg(new Runnable() {
            @Override
            public void run() {
                String primary = url;
                String fallback = assetId > 0
                        ? "https://api.github.com/repos/" + UpdateChecker.GITHUB_OWNER + "/"
                        + UpdateChecker.GITHUB_REPO + "/releases/assets/" + assetId
                        : null;
                File out = null;
                Exception last = null;
                for (String u : new String[]{primary, fallback}) {
                    if (u == null) continue;
                    if (cancelled.get()) break;
                    try {
                        out = doDownload(act, u, tag, cancelled, new Progress() {
                            @Override
                            public void onProgress(final long done, final long total) {
                                Net.ui(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (act.isFinishing()) return;
                                        if (total > 0) {
                                            int p = (int) (done * 1000 / total);
                                            fBar.setProgress(p);
                                            fSub.setText(String.format("%d%%  ·  %s / %s",
                                                    (int) (done * 100 / total), fmtSize(done), fmtSize(total)));
                                        } else {
                                            fBar.setIndeterminate(true);
                                            fSub.setText("已下载 " + fmtSize(done));
                                        }
                                        fHint.setText("正在下载安装包…");
                                    }
                                });
                            }
                        });
                        if (out != null) break;
                    } catch (Exception e) {
                        last = e;
                        Log.i(TAG, "download failed for " + u + ": " + e, e);
                    }
                }
                final File result = out;
                final Exception error = last;
                Net.ui(new Runnable() {
                    @Override
                    public void run() {
                        if (act.isFinishing()) return;
                        try { dlg.dismiss(); } catch (Exception ignored) {}
                        if (result != null) {
                            launchInstaller(act, result);
                        } else if (!cancelled.get()) {
                            String m = error == null ? "网络不可用" : String.valueOf(error.getMessage());
                            if (m.length() > 160) m = m.substring(0, 160);
                            new AlertDialog.Builder(act)
                                    .setTitle("下载失败")
                                    .setMessage(m)
                                    .setNegativeButton("关闭", null)
                                    .setPositiveButton("用浏览器下载", (d, w) -> fallbackBrowser(act, url))
                                    .show();
                        }
                    }
                });
            }
        });
    }

    private interface Progress {
        void onProgress(long done, long total);
    }

    private static String fmtSize(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format("%.1f KB", n / 1024f);
        return String.format("%.1f MB", n / (1024f * 1024f));
    }

    /** Returns the finished APK file, or null if cancelled. Throws on network/IO errors. */
    private static File doDownload(Context c, String url, String tag, AtomicBoolean cancelled, Progress p) throws Exception {
        Log.i(TAG, "download start " + url);
        File dir = downloadDir(c);
        File tmp = new File(dir, "zhaozhaokan-" + tag + ".part");
        File out = new File(dir, "zhaozhaokan-" + tag + ".apk");
        if (tmp.exists()) tmp.delete();
        if (out.exists()) out.delete();

        HttpURLConnection conn = null;
        InputStream is = null;
        FileOutputStream fos = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "zhaozhaokan");
            if (url.startsWith("https://api.github.com/")) {
                conn.setRequestProperty("Accept", "application/octet-stream");
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            long total = conn.getContentLength();
            is = conn.getInputStream();
            fos = new FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            long done = 0;
            long lastReport = 0;
            int n;
            while ((n = is.read(buf)) > 0) {
                if (cancelled.get()) break;
                fos.write(buf, 0, n);
                done += n;
                long now = System.currentTimeMillis();
                if (now - lastReport > 100) {
                    lastReport = now;
                    p.onProgress(done, total);
                }
            }
            fos.flush();
            fos.close();
            fos = null;
            if (cancelled.get() || (total > 0 && done < total)) {
                tmp.delete();
                if (cancelled.get()) return null;
                throw new Exception("incomplete download " + done + "/" + total);
            }
            if (tmp.length() < 10000) {
                tmp.delete();
                throw new Exception("download too small: " + tmp.length());
            }
            if (!tmp.renameTo(out)) throw new Exception("cannot finalize download");
            p.onProgress(done, total > 0 ? total : done);
            Log.i(TAG, "download done " + out.getName() + " " + out.length() + " bytes");
            return out;
        } finally {
            if (fos != null) try { fos.close(); } catch (Exception ignored) {}
            if (is != null) try { is.close(); } catch (Exception ignored) {}
            if (conn != null) conn.disconnect();
        }
    }

    private static void launchInstaller(Activity act, File apk) {
        try {
            Uri uri = Uri.parse("content://" + APK_AUTHORITY + "/" + apk.getName());
            Intent ins = new Intent(Intent.ACTION_VIEW);
            ins.setDataAndType(uri, "application/vnd.android.package-archive");
            ins.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(ins);
            Log.i(TAG, "installer launched for " + apk.getName());
            Ui.toast(act, "下载完成，请点击安装");
        } catch (Exception e) {
            Log.i(TAG, "installer failed: " + e, e);
            Ui.toast(act, "无法打开安装界面");
        }
    }

    private static void fallbackBrowser(Activity act, String url) {
        Log.i(TAG, "fallback browser " + url);
        try {
            act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Ui.toast(act, "无法打开下载链接");
        }
    }
}
