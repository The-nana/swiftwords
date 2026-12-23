package com.swiftwords.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 对系统 TTS 的封装：集中处理引擎发现、高质量英语语音选择、初始化竞态与错误提示。
 */
public class Speech {

    public interface Listener {
        void onUnavailable(String reason);
    }

    /** 用于设置页展示的引擎条目。 */
    public static class EngineItem {
        public final String packageName;
        public final String label;

        EngineItem(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    private static final long ERROR_QUIET_MS = 3000L;
    /** 只有一个单词要读，稍慢一点更清楚；用户可在设置里覆盖。 */
    private static final float DEFAULT_RATE = 0.9f;

    private final Context context;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextToSpeech tts;
    private int initStatus = Integer.MIN_VALUE;
    private boolean ready;
    private boolean unavailable;
    private boolean closed;
    private String reason = "语音引擎尚未就绪";
    private String pendingText;
    private long lastErrorAt;
    private String voiceDescription = "自动选择";
    private OfflineSpeech offline;
    private volatile boolean offlineReady;
    private volatile boolean offlineFailed;

    public Speech(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        try {
            // 初始化回调可能同步触发（此时 tts 字段还没赋值），由 handleInit 内部转投主线程兜底。
            tts = new TextToSpeech(this.context, this::handleInit, resolveEngine());
        } catch (Exception e) {
            // 指定的引擎不可用时退回系统默认引擎，仍尽量让朗读可用。
            try {
                tts = new TextToSpeech(this.context, this::handleInit);
            } catch (Exception e2) {
                unavailable = true;
                reason = "无法启动系统语音引擎：" + e.getMessage();
                notifyUnavailable();
            }
        }
        if (Prefs.useOfflineTts(context)) {
            offline = new OfflineSpeech(context, new OfflineSpeech.Callback() {
                @Override
                public void onReady() {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (closed) return;
                            offlineReady = true;
                            String text = pendingText;
                            pendingText = null;
                            if (text != null) speak(text);
                        }
                    });
                }

                @Override
                public void onError(String message) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (closed) return;
                            offlineFailed = true;
                            offlineReady = false;
                            if (offline != null) offline.shutdown();
                            offline = null;
                            // 内置语音失败不弹错误提示，静默回退到系统 TTS。
                            String text = pendingText;
                            pendingText = null;
                            if (text != null && ready) speak(text);
                        }
                    });
                }
            });
        }
    }

    /** 列出设备上所有 TTS 引擎；Android 11+ 依赖 Manifest 里的 TTS_SERVICE queries。 */
    public static List<EngineItem> installedEngines(Context context) {
        List<EngineItem> out = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        Intent intent = new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE);
        List<ResolveInfo> services = pm.queryIntentServices(intent, 0);
        if (services == null) return out;
        for (ResolveInfo info : services) {
            if (info.serviceInfo == null) continue;
            String name = info.serviceInfo.packageName;
            CharSequence label = info.serviceInfo.loadLabel(pm);
            out.add(new EngineItem(name, label == null ? name : label.toString()));
        }
        Collections.sort(out, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return out;
    }

    private String resolveEngine() {
        String chosen = Prefs.ttsEngine(context);
        if (!chosen.isEmpty()) return chosen;
        // 自动模式优先 Google 语音服务：其英语语音质量通常显著高于厂商自带的旧引擎。
        for (EngineItem e : installedEngines(context)) {
            if ("com.google.android.tts".equals(e.packageName)) return e.packageName;
        }
        return null; // null = 系统默认引擎
    }

    private void handleInit(int status) {
        initStatus = status;
        if (closed) return;
        if (tts == null) {
            handler.post(() -> handleInit(initStatus));
            return;
        }
        if (ready) return;
        if (status != TextToSpeech.SUCCESS) {
            unavailable = true;
            reason = "系统文字转语音引擎初始化失败（错误码 " + status + "）";
            notifyUnavailable();
            return;
        }
        try {
            applyVoice();
            if (unavailable) return; // 没有任何英语语音时不要伪装成就绪
            tts.setPitch(Prefs.ttsPitch(context));
            tts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String utteranceId) {
                }

                @Override
                public void onDone(String utteranceId) {
                }

                @Override
                public void onError(String utteranceId) {
                    fail("朗读失败，请检查语音引擎");
                }

                @Override
                public void onError(String utteranceId, int errorCode) {
                    if (errorCode == TextToSpeech.ERROR_NOT_INSTALLED_YET) {
                        fail("语音数据尚未下载完成，请到系统 TTS 设置里安装英语语音包");
                    } else if (errorCode == TextToSpeech.ERROR_NETWORK
                            || errorCode == TextToSpeech.ERROR_NETWORK_TIMEOUT) {
                        fail("网络语音连接失败，可在设置里关闭「高质量网络语音」改用离线发音");
                    } else {
                        fail("朗读失败（错误码 " + errorCode + "）");
                    }
                }
            });
        } catch (Exception e) {
            unavailable = true;
            reason = "语音引擎配置失败：" + e.getMessage();
            notifyUnavailable();
            return;
        }
        ready = true;
        unavailable = false;
        reason = "";
        String text = pendingText;
        pendingText = null;
        if (text != null) speak(text);
    }

    /** 先尝试用户指定 Voice，再自动挑质量最高的英语 Voice，最后退回 setLanguage。 */
    private void applyVoice() {
        Set<Voice> voices = null;
        try {
            voices = tts.getVoices();
        } catch (Exception ignored) {
        }
        if (voices != null && !voices.isEmpty()) {
            String saved = Prefs.ttsVoice(context);
            if (!saved.isEmpty()) {
                for (Voice v : voices) {
                    if (saved.equals(v.getName())) {
                        if (tts.setVoice(v) == TextToSpeech.SUCCESS) {
                            voiceDescription = describe(v);
                            return;
                        }
                    }
                }
            }
            Voice best = bestVoice(voices);
            if (best != null && tts.setVoice(best) == TextToSpeech.SUCCESS) {
                Prefs.setTtsVoice(context, ""); // 用户没手动选，保持「自动」状态
                voiceDescription = "自动 · " + describe(best);
                return;
            }
        }
        // 老引擎没有 Voice 列表时退回按语言选择。
        int lang;
        Locale[] preferred = {Locale.US, Locale.ENGLISH, Locale.UK, Locale.CANADA};
        for (Locale locale : preferred) {
            lang = tts.setLanguage(locale);
            if (lang >= TextToSpeech.LANG_AVAILABLE) {
                voiceDescription = "系统默认 · " + locale.getDisplayName(Locale.CHINA);
                return;
            }
        }
        unavailable = true;
        reason = "当前语音引擎不支持英语发音，请在设置里更换发音引擎或安装英语语音包";
        notifyUnavailable();
    }

    private Voice bestVoice(Set<Voice> voices) {
        boolean online = isOnline();
        boolean qualityFirst = Prefs.ttsQualityFirst(context);
        Voice best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Voice v : voices) {
            if (v == null || v.getLocale() == null) continue;
            if (!"en".equalsIgnoreCase(v.getLocale().getLanguage())) continue;
            Set<String> features = v.getFeatures();
            if (features != null && features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
            boolean network = v.isNetworkConnectionRequired();
            if (network && (!qualityFirst || !online)) continue;
            int q = v.getQuality();
            if (q <= 0) q = Voice.QUALITY_NORMAL;
            int score = q * 100;
            if (network) score += 20; // 同等质量下网络语音通常更自然
            String localeName = v.getLocale().toString().replace('_', '-');
            if (localeName.equalsIgnoreCase("en-US") || localeName.equalsIgnoreCase("en-GB")) score += 10;
            if (score > bestScore) {
                bestScore = score;
                best = v;
            }
        }
        return best;
    }

    /** 设置页选择语音用：按质量排序的英语 Voice 列表。 */
    public List<Voice> englishVoices() {
        List<Voice> out = new ArrayList<>();
        if (!ready || tts == null) return out;
        Set<Voice> voices;
        try {
            voices = tts.getVoices();
        } catch (Exception e) {
            return out;
        }
        if (voices == null) return out;
        for (Voice v : voices) {
            if (v != null && v.getLocale() != null
                    && "en".equalsIgnoreCase(v.getLocale().getLanguage())) out.add(v);
        }
        Collections.sort(out, new Comparator<Voice>() {
            @Override
            public int compare(Voice a, Voice b) {
                int q = b.getQuality() - a.getQuality();
                if (q != 0) return q;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return out;
    }

    public static String describe(Voice v) {
        if (v == null) return "未知";
        String q;
        if (v.getQuality() >= Voice.QUALITY_VERY_HIGH) q = "极高";
        else if (v.getQuality() >= Voice.QUALITY_HIGH) q = "高";
        else if (v.getQuality() >= Voice.QUALITY_NORMAL) q = "普通";
        else q = "低";
        String net = v.isNetworkConnectionRequired() ? " · 需联网" : " · 离线";
        String locale = v.getLocale() == null ? "" : v.getLocale().toString().replace('_', '-') + " · ";
        return locale + q + "质量" + net + " · " + v.getName();
    }

    public String voiceDescription() {
        if (offlineReady) return OfflineSpeech.voiceDescription();
        return voiceDescription;
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo info = cm == null ? null : cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception e) {
            return false;
        }
    }

    private float rate() {
        int percent = Prefs.ttsRate(context);
        if (percent <= 0) percent = Math.round(DEFAULT_RATE * 100);
        if (percent < 50) percent = 50;
        if (percent > 200) percent = 200;
        return percent / 100f;
    }

    /** 朗读一段文本。未初始化完成时记下来，初始化成功后自动补读。 */
    public boolean speak(String text) {
        if (closed) return false;
        if (text == null || text.trim().isEmpty()) return false;
        String value = OfflineSpeech.normalizeSpeechText(text);
        if (value.isEmpty()) return false;
        // 内置离线神经语音优先：音质稳定，不依赖手机上的系统语音包。
        if (offline != null && !offlineFailed) {
            if (offlineReady) return offline.speak(value, rate(), Prefs.silenceScale(context), Prefs.ttsPitch(context));
            pendingText = value;
            return false;
        }
        if (unavailable) return false;
        if (!ready) {
            pendingText = value;
            return false;
        }
        if (tts == null) return false;
        try {
            tts.setSpeechRate(rate());
            tts.stop();
            Bundle params = new Bundle();
            params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC);
            params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
            int result = tts.speak(value, TextToSpeech.QUEUE_FLUSH, params,
                    "sw_" + System.nanoTime());
            if (result == TextToSpeech.ERROR) {
                fail("朗读请求被系统拒绝");
                return false;
            }
            return true;
        } catch (Exception e) {
            fail("朗读失败：" + e.getMessage());
            return false;
        }
    }

    private void fail(String message) {
        reason = message;
        notifyUnavailable();
    }

    private void notifyUnavailable() {
        long now = System.currentTimeMillis();
        if (now - lastErrorAt < ERROR_QUIET_MS) return;
        lastErrorAt = now;
        final String message = reason;
        if (listener != null) handler.post(() -> listener.onUnavailable(message));
    }

    public boolean isReady() {
        return ready || offlineReady;
    }

    public boolean isUnavailable() {
        return !offlineReady && unavailable;
    }

    /** 当前实际是否在使用内置离线语音。 */
    public boolean usingOffline() {
        return offline != null && offlineReady && !offlineFailed;
    }

    public String reason() {
        return reason;
    }

    /** 实验室：引擎信息（仅内置语音可用）。 */
    public String engineInfo() {
        return usingOffline() && offline != null ? offline.engineInfo() : "内置语音尚未就绪";
    }

    /** 实验室：按自定义停顿密度朗读任意文本。 */
    public boolean speakWithSilence(String text, float silence) {
        if (usingOffline() && offline != null) return offline.speak(text, rate(), silence, Prefs.ttsPitch(context));
        return speak(text);
    }

    /** 实验室：把文本合成为 wav 文件。 */
    public void saveWav(String text, String path, float silence, OfflineSpeech.Callback cb) {
        if (usingOffline() && offline != null) {
            offline.saveWav(text, path, rate(), silence, cb);
        } else if (cb != null) {
            cb.onError("请先开启内置离线神经语音");
        }
    }

    public void shutdown() {
        closed = true;
        pendingText = null;
        handler.removeCallbacksAndMessages(null);
        if (offline != null) {
            try {
                offline.shutdown();
            } catch (Exception ignored) {
            }
            offline = null;
        }
        offlineReady = false;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
            }
            try {
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
        }
        ready = false;
    }

    /** 打开系统「文字转语音」设置页，兼容不同厂商的设置入口。 */
    public static void openTtsSettings(Context context) {
        String[] actions = {
                "com.android.settings.TTS_SETTINGS",
                "com.android.settings.Settings$TextToSpeechSettingsActivity",
                Settings.ACTION_VOICE_INPUT_SETTINGS
        };
        for (String action : actions) {
            try {
                Intent candidate = new Intent(action);
                candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (context.getPackageManager().resolveActivity(candidate, 0) != null) {
                    context.startActivity(candidate);
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            context.startActivity(new Intent(Settings.ACTION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
        }
    }
}
