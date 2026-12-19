package com.swiftwords.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 内置离线神经语音。模型与 sherpa-onnx 运行时都随 APK 分发，
 * 不依赖手机上是否安装/下载了系统 TTS 语音包。
 */
public class OfflineSpeech {
    public interface Callback {
        void onReady();

        void onError(String reason);
    }

    private static final String ASSET_DIR = "tts_model";
    private static final String MODEL_FILE = "en_US-lessac-medium.onnx";
    private static final String VOICE_DESCRIPTION = "内置离线神经语音 · en-US lessac-medium（无需系统语音包）";

    private final Context context;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private OfflineTts tts;
    private volatile boolean ready;
    private volatile boolean failed;
    private volatile boolean closed;
    private String reason = "";
    private String pendingText;
    private float pendingSpeed = 1f;
    private float pendingSilence = 0.2f;
    private AudioTrack track;

    public OfflineSpeech(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
        new Thread(new Runnable() {
            @Override
            public void run() {
                init();
            }
        }, "swiftwords-offline-tts").start();
    }

    public static String voiceDescription() {
        return VOICE_DESCRIPTION;
    }

    public boolean isReady() {
        return ready;
    }

    public boolean isFailed() {
        return failed;
    }

    public String reason() {
        return reason;
    }

    private void init() {
        try {
            File dir = prepareModel();
            OfflineTtsVitsModelConfig vits = new OfflineTtsVitsModelConfig();
            vits.setModel(new File(dir, MODEL_FILE).getAbsolutePath());
            vits.setTokens(new File(dir, "tokens.txt").getAbsolutePath());
            vits.setDataDir(new File(dir, "espeak-ng-data").getAbsolutePath());

            OfflineTtsModelConfig model = new OfflineTtsModelConfig();
            model.setVits(vits);
            model.setNumThreads(2);
            model.setDebug(false);
            model.setProvider("cpu");

            OfflineTtsConfig config = new OfflineTtsConfig();
            config.setModel(model);
            OfflineTts created = new OfflineTts(context.getAssets(), config);
            if (closed) {
                created.release();
                return;
            }
            tts = created;
            ready = true;
            handler.post(new Runnable() {
                @Override
                public void run() {
                    if (closed) return;
                    if (callback != null) callback.onReady();
                    String text = pendingText;
                    float speed = pendingSpeed;
                    float silence = pendingSilence;
                    pendingText = null;
                    if (text != null) speak(text, speed, silence);
                }
            });
        } catch (final Throwable e) {
            failed = true;
            reason = "内置语音加载失败：" + e.getMessage();
            handler.post(new Runnable() {
                @Override
                public void run() {
                    if (callback != null && !closed) callback.onError(reason);
                }
            });
        }
    }

    /**
     * 语音模型已与本体拆分：从「设置 → 导入导出」导入的模型 zip 解压到私有目录。
     * 这里只校验模型是否就位，不再从 assets 拷贝。
     */
    private File prepareModel() throws IOException {
        File dir = new File(context.getFilesDir(), ASSET_DIR);
        File model = new File(dir, MODEL_FILE);
        File tokens = new File(dir, "tokens.txt");
        if (!model.exists() || model.length() == 0) {
            throw new IOException("语音模型未加载，请在「设置 → 导入导出」导入语音模型包 ZIP");
        }
        if (!tokens.exists() || tokens.length() == 0) {
            throw new IOException("语音词表缺失，请重新导入语音模型包 ZIP");
        }
        return dir;
    }

    /** 模型是否已就位（供设置页显示状态）。 */
    public static boolean modelReady(Context c) {
        File dir = new File(c.getFilesDir(), ASSET_DIR);
        File model = new File(dir, MODEL_FILE);
        File tokens = new File(dir, "tokens.txt");
        return model.exists() && model.length() > 0 && tokens.exists() && tokens.length() > 0;
    }

    /** 供导入流程解压 zip 到模型目录；返回是否成功。 */
    public static boolean installModel(java.io.File zipFile, Context c) {
        File dir = new File(c.getFilesDir(), ASSET_DIR);
        try {
            if (dir.exists()) deleteDir(dir);
            if (!dir.mkdirs()) return false;
            try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                    new java.io.FileInputStream(zipFile))) {
                java.util.zip.ZipEntry e;
                byte[] buf = new byte[16384];
                while ((e = zin.getNextEntry()) != null) {
                    if (e.isDirectory()) continue;
                    String name = e.getName();
                    // 兼容 zip 内带 tts_model/ 顶层目录的情况。
                    String normalized = name.startsWith("tts_model/")
                            ? name.substring("tts_model/".length()) : name;
                    if (normalized.isEmpty() || normalized.contains("..")
                            || normalized.startsWith("/")) continue;
                    File out = new File(dir, normalized);
                    File parent = out.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    try (OutputStream os = new FileOutputStream(out)) {
                        int n;
                        while ((n = zin.read(buf)) > 0) os.write(buf, 0, n);
                    }
                }
            }
            return modelReady(c);
        } catch (Exception e) {
            return false;
        }
    }

    private static void deleteDir(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) {
            if (c.isDirectory()) deleteDir(c);
            else c.delete();
        }
        f.delete();
    }

    private void copyAssetDir(AssetManager am, String assetPath, File outDir) throws IOException {
        String[] names = am.list(assetPath);
        if (names == null) return;
        if (!outDir.exists() && !outDir.mkdirs()) throw new IOException("无法创建目录 " + outDir);
        for (String name : names) {
            String child = assetPath + "/" + name;
            File out = new File(outDir, name);
            String[] nested;
            try {
                nested = am.list(child);
            } catch (Exception e) {
                nested = null;
            }
            if (nested != null && nested.length > 0) {
                copyAssetDir(am, child, out);
            } else if (!out.exists() || out.length() == 0) {
                copyAssetFile(am, child, out);
            }
        }
    }

    private void copyAssetFile(AssetManager am, String assetPath, File out) throws IOException {
        InputStream in = null;
        OutputStream os = null;
        try {
            in = am.open(assetPath);
            os = new FileOutputStream(out);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
            if (os != null) {
                try {
                    os.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** speed 为倍速，1.0 为正常语速；silence 为词间停顿密度，越小停顿越短。 */
    public synchronized boolean speak(String text, float speed) {
        return speak(text, speed, 0.2f);
    }

    public synchronized boolean speak(String text, float speed, float silence) {
        if (closed || text == null || text.trim().isEmpty()) return false;
        String value = text.trim();
        if (!ready) {
            pendingText = value;
            pendingSpeed = speed;
            pendingSilence = silence;
            return false;
        }
        if (tts == null) return false;
        stopTrack();
        try {
            GenerationConfig gen = new GenerationConfig();
            gen.setSid(0);
            gen.setSpeed(speed < 0.5f ? 0.5f : (speed > 2.0f ? 2.0f : speed));
            gen.setSilenceScale(silence < 0f ? 0f : (silence > 1f ? 1f : silence));
            GeneratedAudio audio = tts.generateWithConfig(value, gen);
            float[] samples = audio.getSamples();
            if (samples == null || samples.length == 0) return false;
            play(samples, audio.getSampleRate());
            return true;
        } catch (final Throwable e) {
            reason = "内置语音合成失败：" + e.getMessage();
            if (callback != null) handler.post(new Runnable() {
                @Override
                public void run() {
                    if (!closed) callback.onError(reason);
                }
            });
            return false;
        }
    }

    /** 实验室：把一段英文合成为 wav 文件，返回是否成功；异步回调结果。 */
    public void saveWav(final String text, final String path, final float speed,
                        final float silence, final Callback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!ready || tts == null) throw new Exception("语音引擎尚未就绪");
                    GenerationConfig gen = new GenerationConfig();
                    gen.setSid(0);
                    gen.setSpeed(speed < 0.5f ? 0.5f : (speed > 2.0f ? 2.0f : speed));
                    gen.setSilenceScale(silence < 0f ? 0f : (silence > 1f ? 1f : silence));
                    GeneratedAudio audio = tts.generateWithConfig(text.trim(), gen);
                    boolean ok = audio.save(path);
                    if (!ok) throw new Exception("写入 wav 失败");
                    handler.post(new Runnable() {
                        @Override public void run() { if (cb != null) cb.onReady(); }
                    });
                } catch (final Throwable e) {
                    handler.post(new Runnable() {
                        @Override public void run() {
                            if (cb != null) cb.onError("导出发音失败：" + e.getMessage());
                        }
                    });
                }
            }
        }, "swiftwords-tts-wav").start();
    }

    /** 实验室：引擎信息（采样率、说话人数）。未就绪返回空。 */
    public String engineInfo() {
        if (!ready || tts == null) return "";
        return "采样率 " + tts.sampleRate() + " Hz · 说话人 " + tts.numSpeakers() + " 个";
    }

    private void play(float[] samples, int sampleRate) {
        if (sampleRate <= 0) sampleRate = 22050;
        short[] pcm = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            float v = samples[i];
            if (v > 1f) v = 1f;
            if (v < -1f) v = -1f;
            pcm[i] = (short) Math.round(v * 32767f);
        }
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build();
        int min = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        int size = Math.max(min, pcm.length * 2);
        try {
            AudioTrack player = new AudioTrack(attrs, format, size, AudioTrack.MODE_STATIC,
                    AudioManager.AUDIO_SESSION_ID_GENERATE);
            player.write(pcm, 0, pcm.length);
            player.setNotificationMarkerPosition(pcm.length);
            player.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                @Override
                public void onMarkerReached(AudioTrack t) {
                    releaseTrack(t);
                }

                @Override
                public void onPeriodicNotification(AudioTrack t) {
                }
            });
            player.play();
            track = player;
        } catch (Throwable e) {
            reason = "音频播放失败：" + e.getMessage();
            if (callback != null) handler.post(new Runnable() {
                @Override
                public void run() {
                    if (!closed) callback.onError(reason);
                }
            });
        }
    }

    private synchronized void stopTrack() {
        releaseTrack(track);
    }

    private synchronized void releaseTrack(AudioTrack t) {
        if (t == null) return;
        if (track == t) track = null;
        try {
            t.stop();
        } catch (Exception ignored) {
        }
        try {
            t.release();
        } catch (Exception ignored) {
        }
    }

    public synchronized void shutdown() {
        closed = true;
        pendingText = null;
        stopTrack();
        if (tts != null) {
            try {
                tts.release();
            } catch (Exception ignored) {
            }
            tts = null;
        }
        ready = false;
    }
}
