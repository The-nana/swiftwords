package com.swiftwords.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class Prefs {
    private static final String P = "swiftwords_prefs";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(P, Context.MODE_PRIVATE);
    }

    public static String theme(Context c) {
        return sp(c).getString("theme", "soft");
    }

    public static void setTheme(Context c, String t) {
        if (!"vivid".equals(t) && !"simple".equals(t)) t = "soft";
        sp(c).edit().putString("theme", t).apply();
    }

    public static int fontScale(Context c) {
        return sp(c).getInt("fontScale", 100);
    }

    public static void setFontScale(Context c, int v) {
        sp(c).edit().putInt("fontScale", clamp(v, 20, 500)).apply();
    }

    public static int questionFontScale(Context c) {
        return sp(c).getInt("questionFontScale", 100);
    }

    public static void setQuestionFontScale(Context c, int v) {
        sp(c).edit().putInt("questionFontScale", clamp(v, 50, 300)).apply();
    }

    public static int topOffset(Context c) {
        return sp(c).getInt("topOffset", 24);
    }

    public static void setTopOffset(Context c, int dp) {
        sp(c).edit().putInt("topOffset", clamp(dp, 0, 80)).apply();
    }

    // ---- 超时加权：答一道题停留过久会逐步提升该题权重 ----
    /** 超时加权总开关。 */
    public static boolean idleEnabled(Context c) {
        return sp(c).getBoolean("idleEnabled", true);
    }

    public static void setIdleEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("idleEnabled", v).apply();
    }

    /** 开始加权前的等待毫秒数（默认 10 秒）。 */
    public static int idleDelayMs(Context c) {
        return sp(c).getInt("idleDelayMs", 10000);
    }

    public static void setIdleDelayMs(Context c, int ms) {
        sp(c).edit().putInt("idleDelayMs", clamp(ms, 1000, 300000)).apply();
    }

    /** 每次加权的间隔毫秒数（默认 3 秒）。 */
    public static int idleStepMs(Context c) {
        return sp(c).getInt("idleStepMs", 3000);
    }

    public static void setIdleStepMs(Context c, int ms) {
        sp(c).edit().putInt("idleStepMs", clamp(ms, 500, 60000)).apply();
    }

    /** 每次增加「剩余权重」的百分比（默认 5%）。 */
    public static int idleStepPercent(Context c) {
        return sp(c).getInt("idleStepPercent", 5);
    }

    public static void setIdleStepPercent(Context c, int v) {
        sp(c).edit().putInt("idleStepPercent", clamp(v, 1, 50)).apply();
    }

    /** 最多加权次数（默认 6 次）。 */
    public static int idleMaxSteps(Context c) {
        return sp(c).getInt("idleMaxSteps", 6);
    }

    public static void setIdleMaxSteps(Context c, int v) {
        sp(c).edit().putInt("idleMaxSteps", clamp(v, 1, 20)).apply();
    }

    /** 兼容旧版本：累计上限百分比，仅用于导入旧备份。 */
    public static int idleCap(Context c) {
        return sp(c).getInt("idleCap", 30);
    }

    public static void setIdleCap(Context c, int v) {
        sp(c).edit().putInt("idleCap", v).apply();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // 自定义背景
    public static String mainBgMode(Context c) {
        return sp(c).getString("mainBgMode", "default");
    }

    public static void setMainBgMode(Context c, String v) {
        sp(c).edit().putString("mainBgMode", "image".equals(v) ? "image" : "default").apply();
    }

    public static String quizBgMode(Context c) {
        return sp(c).getString("quizBgMode", "default");
    }

    public static void setQuizBgMode(Context c, String v) {
        sp(c).edit().putString("quizBgMode", "image".equals(v) ? "image" : "default").apply();
    }

    public static String mainBgPath(Context c) {
        return sp(c).getString("mainBgPath", "");
    }

    public static void setMainBgPath(Context c, String v) {
        sp(c).edit().putString("mainBgPath", v == null ? "" : v).apply();
    }

    public static String quizBgPath(Context c) {
        return sp(c).getString("quizBgPath", "");
    }

    public static void setQuizBgPath(Context c, String v) {
        sp(c).edit().putString("quizBgPath", v == null ? "" : v).apply();
    }

    public static boolean autoBgEnabled(Context c) {
        return sp(c).getBoolean("autoBgEnabled", false);
    }

    public static void setAutoBgEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("autoBgEnabled", v).apply();
    }

    public static int autoBgInterval(Context c) {
        return sp(c).getInt("autoBgInterval", 60);
    }

    public static void setAutoBgInterval(Context c, int v) {
        sp(c).edit().putInt("autoBgInterval", clamp(v, 10, 3600)).apply();
    }

    public static boolean decorEnabled(Context c) {
        return sp(c).getBoolean("decorEnabled", false);
    }

    public static void setDecorEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("decorEnabled", v).apply();
    }

    public static int decorKind(Context c) {
        return sp(c).getInt("decorKind", 0);
    }

    public static void setDecorKind(Context c, int v) {
        sp(c).edit().putInt("decorKind", clamp(v, 0, 2)).apply();
    }

    public static int decorDensity(Context c) {
        return sp(c).getInt("decorDensity", 40);
    }

    public static void setDecorDensity(Context c, int v) {
        sp(c).edit().putInt("decorDensity", clamp(v, 0, 100)).apply();
    }

    // 语音朗读
    /** 进入新题时自动弹出输入法，默认开启。 */
    public static boolean autoKeyboard(Context c) {
        return sp(c).getBoolean("autoKeyboard", true);
    }

    public static void setAutoKeyboard(Context c, boolean v) {
        sp(c).edit().putBoolean("autoKeyboard", v).apply();
    }

    public static boolean autoSpeak(Context c) {
        return sp(c).getBoolean("autoSpeak", false);
    }

    public static void setAutoSpeak(Context c, boolean v) {
        sp(c).edit().putBoolean("autoSpeak", v).apply();
    }

    public static int ttsRate(Context c) {
        return sp(c).getInt("ttsRate", 100);
    }

    public static void setTtsRate(Context c, int v) {
        sp(c).edit().putInt("ttsRate", clamp(v, 50, 200)).apply();
    }

    /** 指定 TTS 引擎包名；空表示自动选择（优先 Google 语音服务）。 */
    public static String ttsEngine(Context c) {
        return sp(c).getString("ttsEngine", "");
    }

    public static void setTtsEngine(Context c, String v) {
        sp(c).edit().putString("ttsEngine", v == null ? "" : v).apply();
    }

    /** 指定 Voice.getName()；空表示自动挑选最高质量的英语语音。 */
    public static String ttsVoice(Context c) {
        return sp(c).getString("ttsVoice", "");
    }

    public static void setTtsVoice(Context c, String v) {
        sp(c).edit().putString("ttsVoice", v == null ? "" : v).apply();
    }

    /** 音调倍率：1.0 为原声（真人），<1 偏低沉，>1 偏少年/少女/萝莉。范围 0.5～2.0。 */
    public static float ttsPitch(Context c) {
        float v = sp(c).getFloat("ttsPitch", 1.0f);
        if (v < 0.5f) v = 0.5f;
        if (v > 2.0f) v = 2.0f;
        return v;
    }

    public static void setTtsPitch(Context c, float v) {
        if (v < 0.5f) v = 0.5f;
        if (v > 2.0f) v = 2.0f;
        sp(c).edit().putFloat("ttsPitch", v).apply();
    }

    /** 质量优先：允许使用需要联网的高质量语音；关闭则只用离线语音。 */
    public static boolean ttsQualityFirst(Context c) {
        return sp(c).getBoolean("ttsQualityFirst", true);
    }

    public static void setTtsQualityFirst(Context c, boolean v) {
        sp(c).edit().putBoolean("ttsQualityFirst", v).apply();
    }

    /** 内置语音的词间停顿密度（0~1），越小停顿越短。 */
    public static float silenceScale(Context c) {
        return sp(c).getFloat("silenceScale", 0.2f);
    }

    public static void setSilenceScale(Context c, float v) {
        sp(c).edit().putFloat("silenceScale", Math.max(0f, Math.min(1f, v))).apply();
    }

    /** 进入新题后自动发音前的等待毫秒数，给页面与引擎一点缓冲。 */
    public static int speakDelay(Context c) {
        return sp(c).getInt("speakDelay", 300);
    }

    public static void setSpeakDelay(Context c, int ms) {
        sp(c).edit().putInt("speakDelay", clamp(ms, 0, 1000)).apply();
    }

    /** 优先使用随 APK 内置的离线神经语音；失败时自动回退系统 TTS。 */
    public static boolean useOfflineTts(Context c) {
        return sp(c).getBoolean("useOfflineTts", true);
    }

    public static void setUseOfflineTts(Context c, boolean v) {
        sp(c).edit().putBoolean("useOfflineTts", v).apply();
    }

    /** 词库静态数据修补版本；升级后为 0 时会在 ensureSeeded 里执行一次修补。 */
    public static int dataFixVersion(Context c) {
        return sp(c).getInt("dataFixVersion", 0);
    }

    public static void setDataFixVersion(Context c, int v) {
        sp(c).edit().putInt("dataFixVersion", v).apply();
    }

    // 词库显示项
    public static boolean showPhonetic(Context c) {
        return sp(c).getBoolean("showPhonetic", true);
    }

    public static void setShowPhonetic(Context c, boolean v) {
        sp(c).edit().putBoolean("showPhonetic", v).apply();
    }

    public static boolean showMeaning(Context c) {
        return sp(c).getBoolean("showMeaning", true);
    }

    public static void setShowMeaning(Context c, boolean v) {
        sp(c).edit().putBoolean("showMeaning", v).apply();
    }

    public static boolean showExample(Context c) {
        return sp(c).getBoolean("showExample", true);
    }

    public static void setShowExample(Context c, boolean v) {
        sp(c).edit().putBoolean("showExample", v).apply();
    }

    public static boolean showSynonyms(Context c) {
        return sp(c).getBoolean("showSynonyms", true);
    }

    public static void setShowSynonyms(Context c, boolean v) {
        sp(c).edit().putBoolean("showSynonyms", v).apply();
    }

    public static boolean showAntonyms(Context c) {
        return sp(c).getBoolean("showAntonyms", true);
    }

    public static void setShowAntonyms(Context c, boolean v) {
        sp(c).edit().putBoolean("showAntonyms", v).apply();
    }

    /** 补充偏义；带虚线下划线标记。 */
    public static boolean showSupplements(Context c) {
        return sp(c).getBoolean("showSupplements", true);
    }

    public static void setShowSupplements(Context c, boolean v) {
        sp(c).edit().putBoolean("showSupplements", v).apply();
    }

    /** 历史记录卡片里是否显示「曾错词」。 */
    public static boolean showOnceWrong(Context c) {
        return sp(c).getBoolean("showOnceWrong", false);
    }

    public static void setShowOnceWrong(Context c, boolean v) {
        sp(c).edit().putBoolean("showOnceWrong", v).apply();
    }

    public static String nowString() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
    }

    public static String formatSeconds(int s) {
        int m = s / 60;
        int r = s % 60;
        return m + "分" + (r < 10 ? "0" : "") + r + "秒";
    }

    // ---- 历史主列表专用显示项（与卡片内弹窗的显示项相互独立） ----
    /** 主列表是否显示「单词明细」预览（默认开）。 */
    public static boolean histMainDetail(Context c) {
        return sp(c).getBoolean("histMainDetail", true);
    }

    public static void setHistMainDetail(Context c, boolean v) {
        sp(c).edit().putBoolean("histMainDetail", v).apply();
    }

    public static boolean histMainMeaning(Context c) {
        return sp(c).getBoolean("histMainMeaning", true);
    }

    public static void setHistMainMeaning(Context c, boolean v) {
        sp(c).edit().putBoolean("histMainMeaning", v).apply();
    }

    public static boolean histMainExample(Context c) {
        return sp(c).getBoolean("histMainExample", false);
    }

    public static void setHistMainExample(Context c, boolean v) {
        sp(c).edit().putBoolean("histMainExample", v).apply();
    }

    public static boolean histMainWrong(Context c) {
        return sp(c).getBoolean("histMainWrong", false);
    }

    public static void setHistMainWrong(Context c, boolean v) {
        sp(c).edit().putBoolean("histMainWrong", v).apply();
    }

    /** 自动检查 GitHub 更新，默认开启。 */
    public static boolean autoUpdate(Context c) {
        return sp(c).getBoolean("autoUpdate", true);
    }

    public static void setAutoUpdate(Context c, boolean v) {
        sp(c).edit().putBoolean("autoUpdate", v).apply();
    }

    public static long lastUpdateCheck(Context c) {
        return sp(c).getLong("lastUpdateCheck", 0L);
    }

    public static void setLastUpdateCheck(Context c, long t) {
        sp(c).edit().putLong("lastUpdateCheck", t).apply();
    }
}
