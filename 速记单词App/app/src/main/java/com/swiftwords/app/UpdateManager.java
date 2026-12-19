package com.swiftwords.app;

import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** GitHub Releases 更新检查与下载（系统下载管理器会在状态栏显示进度）。 */
public final class UpdateManager {
    private UpdateManager() {
    }

    public static final class Release {
        public String version = "";
        public String name = "";
        public String notes = "";
        public String apkUrl = "";
        public String pageUrl = AppInfo.RELEASES_URL;

        boolean newerThanCurrent() {
            return compare(version, AppInfo.VERSION) > 0;
        }
    }

    public interface Callback {
        void onResult(Release release, String error);
    }

    public static void check(final Context context, final boolean manual, final Callback callback) {
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                Release release = null;
                String error = null;
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(AppInfo.API_LATEST).openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(15000);
                    conn.setRequestProperty("Accept", "application/vnd.github+json");
                    conn.setRequestProperty("User-Agent", "SwiftWords/" + AppInfo.VERSION);
                    int code = conn.getResponseCode();
                    if (code != 200) {
                        error = "GitHub 返回 " + code;
                    } else {
                        StringBuilder sb = new StringBuilder();
                        BufferedReader reader = new BufferedReader(
                                new InputStreamReader(conn.getInputStream(), "UTF-8"));
                        String line;
                        while ((line = reader.readLine()) != null) sb.append(line);
                        reader.close();
                        release = parse(new JSONObject(sb.toString()));
                        if (release == null) error = "未找到可下载的 APK 发布版";
                    }
                } catch (Throwable e) {
                    error = String.valueOf(e.getMessage());
                } finally {
                    if (conn != null) conn.disconnect();
                }
                final Release result = release;
                final String err = error;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (callback != null) callback.onResult(result, err);
                        else if (manual) Toast.makeText(context,
                                err == null ? "已是最新版本" : "检查失败：" + err,
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }, "swiftwords-update").start();
    }

    private static Release parse(JSONObject root) throws Exception {
        String tag = root.optString("tag_name", "");
        if (tag.isEmpty()) return null;
        Release r = new Release();
        r.version = tag.startsWith("v") ? tag.substring(1) : tag;
        r.name = root.optString("name", r.version);
        r.notes = root.optString("body", "");
        r.pageUrl = root.optString("html_url", AppInfo.RELEASES_URL);
        JSONArray assets = root.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String url = a.optString("browser_download_url", "");
                String name = a.optString("name", "");
                if (url.toLowerCase(Locale.US).endsWith(".apk")) {
                    r.apkUrl = url;
                    break;
                }
            }
        }
        return r.apkUrl.isEmpty() ? null : r;
    }

    public static void showUpdateDialog(final Context context, final Release release) {
        if (release == null || context == null) return;
        String msg = "新版本：v" + release.version + "\n" + release.name;
        if (release.notes != null && !release.notes.trim().isEmpty()) {
            msg += "\n\n" + release.notes.trim();
        }
        if (msg.length() > 800) msg = msg.substring(0, 800) + "…";
        new AlertDialog.Builder(context)
                .setTitle("发现新版本")
                .setMessage(msg)
                .setPositiveButton("下载更新", (d, w) -> download(context, release))
                .setNeutralButton("打开发布页", (d, w) -> {
                    try {
                        context.startActivity(new android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                Uri.parse(release.pageUrl)));
                    } catch (Throwable ignored) {
                    }
                })
                .setNegativeButton("稍后", null)
                .show();
    }

    public static void download(Context context, Release release) {
        if (release == null || release.apkUrl.isEmpty()) return;
        DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) {
            Toast.makeText(context, "系统下载服务不可用", Toast.LENGTH_SHORT).show();
            return;
        }
        String name = "速记单词_v" + release.version + ".apk";
        try {
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(release.apkUrl));
            req.setTitle("速记单词 " + release.version + " 更新");
            req.setDescription("下载完成后点击通知安装");
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            dm.enqueue(req);
            Toast.makeText(context, "已开始下载，进度见状态栏通知", Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            Toast.makeText(context, "下载失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** 比较 x.y.z 形式版本号，返回 1 / 0 / -1。 */
    public static int compare(String a, String b) {
        int[] aa = parseNumbers(a);
        int[] bb = parseNumbers(b);
        int len = Math.max(aa.length, bb.length);
        for (int i = 0; i < len; i++) {
            int x = i < aa.length ? aa[i] : 0;
            int y = i < bb.length ? bb[i] : 0;
            if (x != y) return x > y ? 1 : -1;
        }
        return 0;
    }

    private static int[] parseNumbers(String v) {
        Matcher m = Pattern.compile("\\d+").matcher(v == null ? "" : v);
        java.util.List<Integer> nums = new java.util.ArrayList<>();
        while (m.find()) {
            try {
                nums.add(Integer.parseInt(m.group()));
            } catch (NumberFormatException ignored) {
            }
        }
        int[] out = new int[nums.size()];
        for (int i = 0; i < out.length; i++) out[i] = nums.get(i);
        return out;
    }
}
