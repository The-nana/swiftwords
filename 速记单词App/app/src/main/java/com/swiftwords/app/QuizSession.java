package com.swiftwords.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * 答题会话本地缓存：屏幕旋转 / 页面重建时用于恢复同一场测试。
 * 测试完成或中途退出即清理，开始新测试时也会先清理旧缓存。
 */
public final class QuizSession {
    private static final String PREF = "quiz_session_cache";
    private static final String KEY = "snapshot";

    private QuizSession() {
    }

    public static void save(Context c, JSONObject json) {
        if (c == null || json == null) return;
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        sp.edit().putString(KEY, json.toString()).apply();
    }

    public static JSONObject load(Context c) {
        if (c == null) return null;
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, null);
        if (raw == null || raw.isEmpty()) return null;
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            clear(c);
            return null;
        }
    }

    public static void clear(Context c) {
        if (c == null) return;
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }
}
