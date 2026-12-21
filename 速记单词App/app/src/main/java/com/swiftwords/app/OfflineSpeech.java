package com.swiftwords.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import dalvik.system.DexClassLoader;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * 离线神经语音。运行时与模型都不打进 APK，而是放在单独的语音模型包里按需加载：
 * 未导入模型包时只有几百 KB 的轻量安装包，导入后通过反射加载 sherpa-onnx 的类与 native 库。
 */
public class OfflineSpeech {
    public interface Callback {
        void onReady();

        void onError(String reason);
    }

    private static final String ASSET_DIR = "tts_model";
    private static final String MODEL_FILE = "en_US-lessac-medium.onnx";
    private static final String RUNTIME_JAR = "sherpa-classes.jar";
    private static final String NATIVE_LIB = "libsherpa-onnx-jni.so";
    private static final String VOICE_DESCRIPTION = "内置离线神经语音 · en-US lessac-medium（需导入语音模型包）";
    private static boolean nativeLoaded;

    private final Context context;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private Object tts;
    private ClassLoader loader;
    private volatile boolean ready;
    private volatile boolean failed;
    private volatile boolean closed;
    private String reason = "";
    private String pendingText;
    private float pendingSpeed = 1f;
    private float pendingSilence = 0.2f;
    private float pendingPitch = 1f;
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
            File nativeDir = nativeDir(dir);
            if (!nativeLoaded) {
                System.load(nativeLibrary(dir).getAbsolutePath());
                nativeLoaded = true;
            }
            File jar = new File(dir, RUNTIME_JAR);
            File dexOut = new File(context.getCodeCacheDir(), "sherpa_dex");
            if (!dexOut.exists() && !dexOut.mkdirs()) throw new IOException("无法创建运行时缓存目录");
            loader = new DexClassLoader(jar.getAbsolutePath(), dexOut.getAbsolutePath(),
                    nativeDir.getAbsolutePath(), context.getClassLoader());

            Class<?> vitsClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig");
            Object vits = vitsClass.getDeclaredConstructor().newInstance();
            invoke(vits, "setModel", new File(dir, MODEL_FILE).getAbsolutePath());
            invoke(vits, "setTokens", new File(dir, "tokens.txt").getAbsolutePath());
            invoke(vits, "setDataDir", new File(dir, "espeak-ng-data").getAbsolutePath());

            Class<?> modelClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineTtsModelConfig");
            Object model = modelClass.getDeclaredConstructor().newInstance();
            invoke(model, "setVits", vits);
            invoke(model, "setNumThreads", 2);
            invoke(model, "setDebug", false);
            invoke(model, "setProvider", "cpu");

            Class<?> configClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineTtsConfig");
            Object config = configClass.getDeclaredConstructor().newInstance();
            invoke(config, "setModel", model);

            Class<?> ttsClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineTts");
            Constructor<?> ctor = ttsClass.getDeclaredConstructor(AssetManager.class, configClass);
            Object created = ctor.newInstance(context.getAssets(), config);
            if (closed) {
                invoke(created, "release");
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
                    float pitch = pendingPitch;
                    pendingText = null;
                    if (text != null) speak(text, speed, silence, pitch);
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

    /** 从用户导入的模型包私有目录读取模型、运行时类与 native 库。 */
    private File prepareModel() throws IOException {
        File dir = new File(context.getFilesDir(), ASSET_DIR);
        File model = new File(dir, MODEL_FILE);
        File tokens = new File(dir, "tokens.txt");
        File jar = new File(dir, RUNTIME_JAR);
        if (!model.exists() || model.length() == 0 || !tokens.exists() || tokens.length() == 0) {
            throw new IOException("语音模型未加载，请在「设置 → 导入导出」导入语音模型包 ZIP");
        }
        if (!jar.exists() || jar.length() == 0) {
            throw new IOException("语音运行时缺失，请重新导入语音模型包 ZIP");
        }
        nativeLibrary(dir);
        return dir;
    }

    private static File nativeDir(File modelDir) {
        return new File(modelDir, "native");
    }

    private static File nativeLibrary(File modelDir) throws IOException {
        String[] abis = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
                ? Build.SUPPORTED_ABIS : new String[]{Build.CPU_ABI};
        for (String abi : abis) {
            File so = new File(new File(nativeDir(modelDir), abi), NATIVE_LIB);
            if (so.exists() && so.length() > 0) return so;
        }
        throw new IOException("语音运行库缺失，请重新导入完整语音模型包 ZIP");
    }

    /** 模型包是否完整（模型、词表、运行时类、native 库）。 */
    public static boolean modelReady(Context c) {
        File dir = new File(c.getFilesDir(), ASSET_DIR);
        File model = new File(dir, MODEL_FILE);
        File tokens = new File(dir, "tokens.txt");
        File jar = new File(dir, RUNTIME_JAR);
        if (!model.exists() || model.length() == 0 || !tokens.exists() || tokens.length() == 0
                || !jar.exists() || jar.length() == 0) return false;
        try {
            return nativeLibrary(dir).length() > 0;
        } catch (IOException e) {
            return false;
        }
    }

    /** 供导入流程解压 zip 到模型目录；返回是否成功。 */
    public static boolean installModel(File zipFile, Context c) {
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

    /** speed 为倍速，1.0 为正常语速；silence 为词间停顿密度，越小停顿越短。 */
    public synchronized boolean speak(String text, float speed) {
        return speak(text, speed, 0.2f, 1.0f);
    }

    public synchronized boolean speak(String text, float speed, float silence) {
        return speak(text, speed, silence, 1.0f);
    }

    /** pitch 为音调倍率：>1 升调（偏少年/少女/萝莉），<1 降调，1.0 原声。 */
    public synchronized boolean speak(String text, float speed, float silence, float pitch) {
        if (closed || text == null || text.trim().isEmpty()) return false;
        String value = text.trim();
        if (!ready) {
            pendingText = value;
            pendingSpeed = speed;
            pendingSilence = silence;
            pendingPitch = pitch;
            return false;
        }
        if (tts == null) return false;
        stopTrack();
        try {
            Object gen = generationConfig(speed, silence);
            Object audio = invoke(tts, "generateWithConfig", value, gen);
            float[] samples = (float[]) invoke(audio, "getSamples");
            if (samples == null || samples.length == 0) return false;
            int sampleRate = ((Number) invoke(audio, "getSampleRate")).intValue();
            // 语速/音调后处理：模型自带 speed 在部分机型上听感不明显，这里用 OLA 时 stretch
            // 保证调节一定生效；变调仍用重采样，两者互不串扰。
            samples = applyEffects(samples, speed, pitch, sampleRate);
            play(samples, sampleRate);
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

    private Object generationConfig(float speed, float silence) throws Exception {
        Class<?> cls = loader.loadClass("com.k2fsa.sherpa.onnx.GenerationConfig");
        Object gen = cls.getDeclaredConstructor().newInstance();
        invoke(gen, "setSid", 0);
        // 语速统一由 applyEffects 的 OLA 时 stretch 处理；模型 speed 固定 1.0 避免双重加速。
        invoke(gen, "setSpeed", 1.0f);
        invoke(gen, "setSilenceScale", silence < 0f ? 0f : (silence > 1f ? 1f : silence));
        return gen;
    }

    /** 实验室：把一段英文合成为 wav 文件，返回是否成功；异步回调结果。 */
    public void saveWav(final String text, final String path, final float speed,
                        final float silence, final Callback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!ready || tts == null) throw new Exception("语音引擎尚未就绪");
                    Object gen = generationConfig(speed, silence);
                    Object audio = invoke(tts, "generateWithConfig", text.trim(), gen);
                    float[] samples = (float[]) invoke(audio, "getSamples");
                    if (samples == null || samples.length == 0) throw new Exception("合成结果为空");
                    int sampleRate = ((Number) invoke(audio, "getSampleRate")).intValue();
                    writeWav(path, applyEffects(samples, speed, 1.0f, sampleRate), sampleRate);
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
        try {
            return "采样率 " + invoke(tts, "sampleRate") + " Hz · 说话人 "
                    + invoke(tts, "numSpeakers") + " 个";
        } catch (Throwable e) {
            return "";
        }
    }

    private static Object invoke(Object target, String name, Object... args) throws Exception {
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg instanceof Integer) types[i] = int.class;
            else if (arg instanceof Float) types[i] = float.class;
            else if (arg instanceof Boolean) types[i] = boolean.class;
            else if (arg instanceof Double) types[i] = double.class;
            else if (arg instanceof Long) types[i] = long.class;
            else if (arg != null) types[i] = arg.getClass();
            else types[i] = Object.class;
        }
        Method m = findMethod(target.getClass(), name, types);
        return m.invoke(target, args);
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>[] types)
            throws NoSuchMethodException {
        for (Method m : cls.getMethods()) {
            if (!m.getName().equals(name) || m.getParameterTypes().length != types.length) continue;
            Class<?>[] p = m.getParameterTypes();
            boolean ok = true;
            for (int i = 0; i < p.length; i++) {
                if (!p[i].isAssignableFrom(types[i]) && !isPrimitiveMatch(p[i], types[i])) {
                    ok = false;
                    break;
                }
            }
            if (ok) return m;
        }
        throw new NoSuchMethodException(name);
    }

    private static boolean isPrimitiveMatch(Class<?> primitive, Class<?> boxed) {
        return primitive == int.class && boxed == int.class
                || primitive == float.class && boxed == float.class
                || primitive == boolean.class && boxed == boolean.class
                || primitive == double.class && boxed == double.class
                || primitive == long.class && boxed == long.class;
    }

    /** 先按时长拉伸调整语速，再独立变调；两道工序互不串扰。 */
    private static float[] applyEffects(float[] samples, float speed, float pitch, int sampleRate) {
        float s = speed < 0.5f ? 0.5f : (speed > 2.0f ? 2.0f : speed);
        if (Math.abs(s - 1f) > 0.01f) samples = timeStretch(samples, s, sampleRate);
        if (Math.abs(pitch - 1f) > 0.01f) samples = pitchShift(samples, pitch);
        return samples;
    }

    /**
     * OLA 时域拉伸：只改时长、尽量保留音高。相比直接重采样，语速调节不会再带动音调变化，
     * 因此单人声模型也能听出明确的快/慢差别，并且与音色预设叠加时不会互相抵消。
     */
    private static float[] timeStretch(float[] src, float speed, int sampleRate) {
        if (src.length == 0 || Math.abs(speed - 1f) < 0.01f) return src;
        int win = Math.max(256, Math.min(2048, (sampleRate <= 0 ? 22050 : sampleRate) / 25));
        if (win % 2 == 1) win++;
        int hopA = win / 4;
        int hopS = Math.max(1, Math.round(hopA / speed));
        int frames = (src.length - win) / hopA + 1;
        if (frames <= 0) return src;
        int outLen = (frames - 1) * hopS + win;
        float[] acc = new float[outLen];
        float[] norm = new float[outLen];
        for (int k = 0, pos = 0; k < frames; k++, pos += hopA) {
            int base = k * hopS;
            for (int i = 0; i < win; i++) {
                float w = 0.5f - 0.5f * (float) Math.cos(2.0 * Math.PI * i / (win - 1));
                acc[base + i] += src[pos + i] * w;
                norm[base + i] += w;
            }
        }
        float[] out = new float[outLen];
        for (int i = 0; i < outLen; i++) {
            out[i] = norm[i] > 0.05f ? acc[i] / norm[i] : 0f;
        }
        return out;
    }

    /** 手动写 16-bit 单声道 PCM WAV，避免依赖 sherpa 的 save 方法（它不带后处理）。 */
    private static void writeWav(String path, float[] samples, int sampleRate) throws IOException {
        if (sampleRate <= 0) sampleRate = 22050;
        int dataLen = samples.length * 2;
        File out = new File(path);
        if (out.getParentFile() != null) out.getParentFile().mkdirs();
        DataOutputStream dos = new DataOutputStream(new FileOutputStream(out));
        try {
            writeAscii(dos, "RIFF");
            writeLeInt(dos, 36 + dataLen);
            writeAscii(dos, "WAVE");
            writeAscii(dos, "fmt ");
            writeLeInt(dos, 16);
            writeLeShort(dos, 1);
            writeLeShort(dos, 1);
            writeLeInt(dos, sampleRate);
            writeLeInt(dos, sampleRate * 2);
            writeLeShort(dos, 2);
            writeLeShort(dos, 16);
            writeAscii(dos, "data");
            writeLeInt(dos, dataLen);
            for (float value : samples) {
                float v = value > 1f ? 1f : (value < -1f ? -1f : value);
                writeLeShort(dos, (short) Math.round(v * 32767f));
            }
            dos.flush();
        } finally {
            dos.close();
        }
    }

    private static void writeAscii(DataOutputStream dos, String s) throws IOException {
        for (int i = 0; i < s.length(); i++) dos.writeByte(s.charAt(i));
    }

    private static void writeLeInt(DataOutputStream dos, int v) throws IOException {
        dos.writeByte(v & 0xFF);
        dos.writeByte((v >> 8) & 0xFF);
        dos.writeByte((v >> 16) & 0xFF);
        dos.writeByte((v >> 24) & 0xFF);
    }

    private static void writeLeShort(DataOutputStream dos, int v) throws IOException {
        dos.writeByte(v & 0xFF);
        dos.writeByte((v >> 8) & 0xFF);
    }

    /**
     * 变调：以 step=pitch 在原采样序列上取样，播放采样率保持不变。
     * pitch>1 时输出变短、音高升高（更“尖”，偏少年/少女/萝莉）；
     * pitch<1 时输出变长、音高降低（更低沉）。线性插值避免明显锯齿。
     */
    private static float[] pitchShift(float[] src, float pitch) {
        if (src.length == 0) return src;
        int outLen = Math.max(1, Math.round(src.length / pitch));
        float[] out = new float[outLen];
        for (int i = 0; i < outLen; i++) {
            float pos = i * pitch;
            int i0 = (int) pos;
            if (i0 >= src.length - 1) {
                out[i] = src[src.length - 1];
                continue;
            }
            float frac = pos - i0;
            out[i] = src[i0] * (1f - frac) + src[i0 + 1] * frac;
        }
        return out;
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
                invoke(tts, "release");
            } catch (Exception ignored) {
            }
            tts = null;
        }
        ready = false;
    }
}
