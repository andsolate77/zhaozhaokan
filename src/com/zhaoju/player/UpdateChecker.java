package com.zhaoju.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Checks the latest GitHub Release for a newer APK.
 * GITHUB_OWNER is filled in by dev/publish-github.ps1 before publishing.
 * Anonymous GitHub API allows 60 requests/hour, enough for a manual + startup check.
 */
public class UpdateChecker {

    public static final String GITHUB_OWNER = "andsolate77";
    public static final String GITHUB_REPO = "zhaozhaokan";
    private static final String API = "https://api.github.com/repos/" + GITHUB_OWNER + "/" + GITHUB_REPO + "/releases/latest";

    public static String currentVersion(Activity act) {
        try {
            return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0.1.0";
        }
    }

    private static int[] parseVersion(String s) {
        int[] out = new int[]{0, 0, 0};
        if (s == null) return out;
        String t = s.trim();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        String[] parts = t.split("[.\\-+]");
        for (int i = 0; i < Math.min(3, parts.length); i++) {
            String digits = parts[i].replaceAll("[^0-9]", "");
            try {
                out[i] = digits.isEmpty() ? 0 : Integer.parseInt(digits);
            } catch (Exception e) {
                out[i] = 0;
            }
        }
        return out;
    }

    private static boolean isNewer(int[] remote, int[] local) {
        for (int i = 0; i < 3; i++) {
            if (remote[i] > local[i]) return true;
            if (remote[i] < local[i]) return false;
        }
        return false;
    }

    /** @param silent startup check: only notify when an update exists; manual check reports every outcome. */
    public static void check(final Activity act, final boolean silent) {
        final String current = currentVersion(act);
        Net.bg(new Runnable() {
            @Override
            public void run() {
                Map<String, String> h = new HashMap<>();
                h.put("Accept", "application/vnd.github+json");
                h.put("User-Agent", "zhaoju-player");
                final Http.Resp r = Http.request("GET", API, h, null, 15000);
                Net.ui(new Runnable() {
                    @Override
                    public void run() {
                        if (act.isFinishing()) return;
                        if (!r.ok()) {
                            if (!silent) {
                                String m = r.errorText();
                                if (m.length() > 160) m = m.substring(0, 160);
                                Ui.toast(act, "检查更新失败：" + m);
                            }
                            return;
                        }
                        try {
                            JSONObject j = new JSONObject(r.body);
                            final String tag = j.optString("tag_name", "");
                            Log.i("ZJUpdate", "latest=" + tag + " current=" + current
                                    + " newer=" + isNewer(parseVersion(tag), parseVersion(current)));
                            final String name = j.optString("name", tag);
                            String body = j.optString("body", "");
                            if (body.length() > 600) body = body.substring(0, 600) + "…";
                            final String notes = body;
                            final String published = j.optString("published_at", "");
                            final String htmlUrl = j.optString("html_url", "");
                            String apkUrl = null;
                            JSONArray assets = j.optJSONArray("assets");
                            if (assets != null) {
                                for (int i = 0; i < assets.length(); i++) {
                                    JSONObject a = assets.optJSONObject(i);
                                    if (a == null) continue;
                                    String an = a.optString("name", "");
                                    if (an.toLowerCase().endsWith(".apk")) {
                                        apkUrl = a.optString("browser_download_url", "");
                                        break;
                                    }
                                }
                            }
                            if (!isNewer(parseVersion(tag), parseVersion(current))) {
                                if (!silent) Ui.toast(act, "已是最新版本 v" + current);
                                return;
                            }
                            final String url = (apkUrl != null && !apkUrl.isEmpty()) ? apkUrl : htmlUrl;
                            String msg = (name.isEmpty() ? tag : name) + "\n";
                            if (!published.isEmpty()) msg += "发布于 " + published.replace("T", " ").replace("Z", "") + "\n";
                            msg += "\n" + (notes.isEmpty() ? "有新版本可用" : notes);
                            new AlertDialog.Builder(act)
                                    .setTitle("发现新版本 " + tag)
                                    .setMessage(msg)
                                    .setNegativeButton("稍后", null)
                                    .setPositiveButton("下载更新", (d, w) -> {
                                        downloadAndInstall(act, url, tag);
                                    })
                                    .show();
                        } catch (Exception e) {
                            if (!silent) Ui.toast(act, "更新信息解析失败");
                        }
                    }
                });
            }
        });
    }

    /** Download the APK in-app and launch the system installer when it finishes. */
    private static void downloadAndInstall(final Activity act, final String url, String tag) {
        if (url == null || url.isEmpty()) {
            Ui.toast(act, "该版本未提供 APK 下载");
            return;
        }
        try {
            Log.i("ZJUpdate", "enqueue start url=" + url);
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.setTitle("找找看 " + tag);
            req.setDescription("正在下载安装包");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            // No explicit destination: on Android 10+ scoped storage, writing to the public
            // Downloads dir via setDestinationInExternalPublicDir fails and enqueue() throws,
            // which used to fall back to Chrome. Let DownloadManager pick a valid location and
            // use its content:// Uri (getUriForDownloadedFile) for the installer instead.
            req.setMimeType("application/vnd.android.package-archive");
            final DownloadManager dm = (DownloadManager) act.getSystemService(Context.DOWNLOAD_SERVICE);
            final long id = dm.enqueue(req);
            Log.i("ZJUpdate", "enqueue ok id=" + id);
            Ui.toast(act, "开始下载更新…");

            final Context app = act.getApplicationContext();
            BroadcastReceiver recv = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    long done = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                    if (done != id) return;
                    try {
                        app.unregisterReceiver(this);
                    } catch (Exception ignored) {
                    }
                    DownloadManager.Query q = new DownloadManager.Query();
                    q.setFilterById(id);
                    int status = -1;
                    int reason = -1;
                    Cursor cur = dm.query(q);
                    if (cur != null) {
                        if (cur.moveToFirst()) {
                            int col = cur.getColumnIndex(DownloadManager.COLUMN_STATUS);
                            if (col >= 0) status = cur.getInt(col);
                            int rc = cur.getColumnIndex(DownloadManager.COLUMN_REASON);
                            if (rc >= 0) reason = cur.getInt(rc);
                        }
                        cur.close();
                    }
                    Log.i("ZJUpdate", "download complete id=" + done + " status=" + status + " reason=" + reason);
                    if (status == DownloadManager.STATUS_SUCCESSFUL) {
                        try {
                            Uri apk = dm.getUriForDownloadedFile(id);
                            Log.i("ZJUpdate", "launch installer uri=" + apk);
                            Intent ins = new Intent(Intent.ACTION_VIEW);
                            ins.setDataAndType(apk, "application/vnd.android.package-archive");
                            ins.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                            c.startActivity(ins);
                            Ui.toast(c, "下载完成，请点击安装");
                        } catch (Exception e) {
                            Log.i("ZJUpdate", "installer failed: " + e, e);
                            fallbackBrowser(act, url);
                        }
                    } else {
                        Ui.toast(c, "下载失败，改用浏览器下载");
                        fallbackBrowser(act, url);
                    }
                }
            };
            IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(recv, filter, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(recv, filter);
            }
        } catch (Exception e) {
            Log.i("ZJUpdate", "enqueue failed: " + e, e);
            fallbackBrowser(act, url);
        }
    }

    private static void fallbackBrowser(Activity act, String url) {
        Log.i("ZJUpdate", "fallback browser " + url);
        try {
            act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Ui.toast(act, "无法打开下载链接");
        }
    }
}
