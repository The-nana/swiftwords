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
        String value = normalizeSpeechText(text);
        if (value.isEmpty()) return false;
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
            // 语速由模型原生 length_scale 控制（自然、无拼接金属音）；
            // 音调用相位声码器真变调，保持时长与语速不变。
            samples = applyEffects(samples, pitch, sampleRate);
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
        // 使用模型原生 speed（映射为 VITS length_scale=1/speed），比时域拉伸更自然无电音。
        float s = speed < 0.5f ? 0.5f : (speed > 2.0f ? 2.0f : speed);
        invoke(gen, "setSpeed", s);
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
                    writeWav(path, applyEffects(samples, 1.0f, sampleRate), sampleRate);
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

    /** 音调用相位声码器独立处理；语速已在模型原生 length_scale 中生效。 */
    private static float[] applyEffects(float[] samples, float pitch, int sampleRate) {
        if (Math.abs(pitch - 1f) > 0.01f) samples = pitchShift(samples, pitch, sampleRate);
        return samples;
    }

    /**
     * 文本规范化：espeak-ng 在 espeakCHARS_AUTO 模式下会把「全大写单词」逐字母拼读
     * （A B C D），导致 AIDS、BC、AD、PC 等词偶发读成字母；同时清理括号、sb./sth. 等符号。
     */
    static String normalizeSpeechText(String text) {
        if (text == null) return "";
        String s = text.trim();
        switch (s) {
            case "AIDS": return "aids";
            case "BC": return "B C";
            case "AD": return "A D";
            case "PC": return "P C";
            case "X-ray": return "ex ray";
            default: break;
        }
        s = s.replace("(", " ").replace(")", " ")
                .replace(" - ", "-").replace("  ", " ").trim();
        s = s.replaceAll("(?i)\\bsb\\.?\\b", "somebody")
                .replaceAll("(?i)\\bsth\\.?\\b", "something");
        StringBuilder out = new StringBuilder();
        for (String token : s.split("\\s+")) {
            if (token.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            if (token.matches("[A-Z]{2,}")) {
                for (int i = 0; i < token.length(); i++) {
                    if (i > 0) out.append(' ');
                    out.append(token.charAt(i));
                }
            } else if (token.matches("[A-Za-z]+") && !token.equals("I")) {
                out.append(token.toLowerCase(java.util.Locale.ROOT));
            } else {
                out.append(token);
            }
        }
        return out.toString();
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
     * 真变调：先用相位声码器按 pitch 倍拉长时长（保持音高），再按同倍率重采样回原时长，
     * 最终音高 × pitch、时长不变，且带抗混叠低通，避免线性插值重采样的金属「电音」。
     */
    private static float[] pitchShift(float[] src, float pitch, int sampleRate) {
        if (src.length == 0 || Math.abs(pitch - 1f) < 0.01f) return src;
        float p = pitch < 0.5f ? 0.5f : (pitch > 2.0f ? 2.0f : pitch);
        int sr = sampleRate <= 0 ? 22050 : sampleRate;
        int n = sr <= 16000 ? 512 : 1024;
        while (n > 256 && n > src.length / 2) n /= 2;
        if (n < 256) return src;
        int ha = n / 4;
        int hs = Math.max(1, Math.round(ha * p));
        int frames = (src.length - n) / ha + 1;
        if (frames < 2) return src;
        float[] stretched = phaseVocoderStretch(src, n, ha, hs, frames);
        int fadeLen = Math.min(src.length / 4, sr / 200); // 5ms
        float[] out = resampleSinc(stretched, src.length, p);
        for (int i = 0; i < fadeLen; i++) {
            float g = i / (float) fadeLen;
            out[i] *= g;
            out[out.length - 1 - i] *= g;
        }
        return out;
    }

    /** 相位声码器时域拉伸：只改时长、保留音高，75% 重叠 Hann 窗相加归一化。 */
    private static float[] phaseVocoderStretch(float[] src, int n, int ha, int hs, int frames) {
        int bins = n / 2 + 1;
        double[] win = new double[n];
        for (int i = 0; i < n; i++) {
            win[i] = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (n - 1));
        }
        double[] expected = new double[bins];
        for (int k = 0; k < bins; k++) expected[k] = 2.0 * Math.PI * k * ha / n;
        double ratio = (double) hs / ha;
        double[] prevPhase = new double[bins];
        double[] outPhase = new double[bins];
        double[] re = new double[n];
        double[] im = new double[n];
        int outLen = (frames - 1) * hs + n;
        float[] acc = new float[outLen];
        float[] norm = new float[outLen];
        boolean first = true;
        for (int f = 0; f < frames; f++) {
            int start = f * ha;
            for (int i = 0; i < n; i++) {
                re[i] = src[start + i] * win[i];
                im[i] = 0;
            }
            fft(re, im, false);
            for (int k = 0; k < bins; k++) {
                double mag = Math.hypot(re[k], im[k]);
                double phase = Math.atan2(im[k], re[k]);
                if (first) {
                    outPhase[k] = phase;
                } else {
                    double d = phase - prevPhase[k] - expected[k];
                    d = Math.atan2(Math.sin(d), Math.cos(d));
                    double v = outPhase[k] + (expected[k] + d) * ratio;
                    outPhase[k] = v - 2.0 * Math.PI * Math.floor((v + Math.PI) / (2.0 * Math.PI));
                }
                prevPhase[k] = phase;
                re[k] = mag * Math.cos(outPhase[k]);
                im[k] = mag * Math.sin(outPhase[k]);
            }
            for (int k = 1; k < n / 2; k++) {
                re[n - k] = re[k];
                im[n - k] = -im[k];
            }
            fft(re, im, true);
            int dest = f * hs;
            for (int i = 0; i < n; i++) {
                double w = win[i];
                acc[dest + i] += (float) (re[i] * w);
                norm[dest + i] += (float) (w * w);
            }
            first = false;
        }
        for (int i = 0; i < outLen; i++) {
            acc[i] = norm[i] > 0.05f ? acc[i] / norm[i] : 0f;
        }
        return acc;
    }

    /** 窗化 sinc 重采样：降采样时自动按 1/step 低通，避免高频混叠。 */
    private static float[] resampleSinc(float[] src, int outLen, double step) {
        float[] out = new float[outLen];
        if (outLen == 0 || src.length == 0) return out;
        int radius = 8;
        double cutoff = Math.min(1.0, 1.0 / step);
        for (int i = 0; i < outLen; i++) {
            double pos = i * step;
            int center = (int) Math.floor(pos);
            double sum = 0;
            for (int k = center - radius; k <= center + radius; k++) {
                if (k < 0 || k >= src.length) continue;
                double t = pos - k;
                double w = 0.5 + 0.5 * Math.cos(Math.PI * t / radius);
                double s = Math.abs(t) < 1e-9 ? 1.0
                        : Math.sin(Math.PI * t * cutoff) / (Math.PI * t * cutoff);
                sum += src[k] * s * w;
            }
            out[i] = (float) (sum * cutoff);
        }
        return out;
    }

    /** 原地基 2 FFT（2 的幂长度），inverse=true 时包含 1/n 归一化。 */
    private static void fft(double[] re, double[] im, boolean inverse) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double tr = re[i]; re[i] = re[j]; re[j] = tr;
                double ti = im[i]; im[i] = im[j]; im[j] = ti;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = (inverse ? 2 : -2) * Math.PI / len;
            double wlr = Math.cos(ang), wli = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double wr = 1, wi = 0;
                for (int j = 0; j < len / 2; j++) {
                    int u = i + j, v = u + len / 2;
                    double vr = re[v] * wr - im[v] * wi;
                    double vi = re[v] * wi + im[v] * wr;
                    re[v] = re[u] - vr; im[v] = im[u] - vi;
                    re[u] += vr; im[u] += vi;
                    double nwr = wr * wlr - wi * wli;
                    wi = wr * wli + wi * wlr;
                    wr = nwr;
                }
            }
        }
        if (inverse) {
            for (int i = 0; i < n; i++) {
                re[i] /= n;
                im[i] /= n;
            }
        }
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
