# -*- coding: utf-8 -*-
"""Build the APK directly with Android SDK tools (no Gradle/Maven needed).

aapt2 on Windows cannot reliably read non-ASCII directories, so the build is
performed in an ASCII-only work directory under D:/APP/AI APP and the final
APK is copied back to the Chinese project path afterwards.
"""
import io, os, glob, shutil, subprocess, zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
APP = os.path.join(ROOT, "app", "src", "main")
VERSION = "2.4.1"
WORK = r"D:/APP/AI APP/buildwork/swiftwords_v" + VERSION.replace(".", "")
WORK_APP = os.path.join(WORK, "app", "src", "main")
BUILD = os.path.join(WORK, "build")
OUT_DIR = r"D:/项目/速记单词/打包输出"
SDK = r"D:/APP/AI APP/android-sdk"
BT = os.path.join(SDK, "build-tools", "35.0.0")
JDK = r"D:/APP/AI APP/jdk17/jdk-17.0.21.1+2/bin"
ANDROID_JAR = os.path.join(SDK, "platforms", "android-35", "android.jar")
AAPT2 = os.path.join(BT, "aapt2.exe")
D8 = os.path.join(BT, "d8.bat")
ZIPALIGN = os.path.join(BT, "zipalign.exe")
APKSIGNER = os.path.join(BT, "apksigner.bat")
KEYTOOL = os.path.join(JDK, "keytool.exe")
# 固定签名密钥，绝不能跟着版本化构建目录一起变，否则新版本无法覆盖安装旧版本。
# 该文件与 v1.2 使用同一把密钥；如丢失，后续 APK 只能卸载重装（会丢数据）。
KEYSTORE = r"D:/APP/AI APP/buildwork/swiftwords_signing.keystore"
# 内置离线神经语音：官方 AAR 与英文 int8 模型都放在工程内，随源码一起交付。
AAR = os.path.join(ROOT, "app", "libs", "sherpa-onnx.aar")
KOTLIN_JAR = os.path.join(ROOT, "app", "libs", "kotlin-stdlib.jar")
RUNTIME_JAR_NAME = "sherpa-classes.jar"
AAR_WORK = os.path.join(BUILD, "aar")
AAR_CLASSES = os.path.join(BUILD, "aar_classes")
KOTLIN_CLASSES = os.path.join(BUILD, "kotlin_classes")
JNI_WORK = os.path.join(BUILD, "jniLibs")
OFFLINE_ABIS = ("arm64-v8a", "armeabi-v7a")
WORK_APK = os.path.join(WORK, "signed.apk")
APK_OUT = os.path.join(OUT_DIR, "速记单词_v2.4.1.apk")

env = os.environ.copy()
env["JAVA_HOME"] = os.path.dirname(JDK)
env["PATH"] = JDK + os.pathsep + env.get("PATH", "")


def run(cmd, desc):
    print("==>", desc)
    subprocess.run(cmd, check=True, env=env, cwd=WORK)


def clean():
    # Reuse the ASCII work directory; remove only stale single-file build outputs
    # so old resource qualifiers never leak into a new APK.
    os.makedirs(WORK, exist_ok=True)
    os.makedirs(os.path.join(WORK_APP, "java"), exist_ok=True)
    shutil.copytree(APP, WORK_APP, dirs_exist_ok=True)
    # 语音模型与本体拆分：APK 不再内置 tts_model，改为单独的 zip 交付。
    model_in_work = os.path.join(WORK_APP, "assets", "tts_model")
    if os.path.isdir(model_in_work):
        shutil.rmtree(model_in_work)
    os.makedirs(os.path.join(BUILD, "gen"), exist_ok=True)
    os.makedirs(os.path.join(BUILD, "classes"), exist_ok=True)
    os.makedirs(os.path.join(BUILD, "dex"), exist_ok=True)
    os.makedirs(OUT_DIR, exist_ok=True)
    for name in ("res.zip", "base.apk", "aligned.apk"):
        p = os.path.join(BUILD, name)
        if os.path.exists(p):
            os.remove(p)


def prepare_aar():
    """解包 sherpa-onnx AAR；只保留手机常用 ABI，控制 APK 体积。"""
    if not os.path.exists(AAR):
        print("==> 跳过内置语音：未找到", AAR)
        return
    print("==> 准备内置语音库")
    with zipfile.ZipFile(AAR) as z:
        z.extractall(AAR_WORK)
    classes_jar = os.path.join(AAR_WORK, "classes.jar")
    if os.path.exists(classes_jar):
        with zipfile.ZipFile(classes_jar) as z:
            z.extractall(AAR_CLASSES)
    if os.path.exists(KOTLIN_JAR):
        with zipfile.ZipFile(KOTLIN_JAR) as z:
            z.extractall(KOTLIN_CLASSES)
    for abi in OFFLINE_ABIS:
        src_dir = os.path.join(AAR_WORK, "jni", abi)
        dst_dir = os.path.join(JNI_WORK, abi)
        if not os.path.isdir(src_dir):
            continue
        os.makedirs(dst_dir, exist_ok=True)
        for so in glob.glob(os.path.join(src_dir, "*.so")):
            shutil.copyfile(so, os.path.join(dst_dir, os.path.basename(so)))


def compile_resources():
    res_zip = os.path.join(BUILD, "res.zip")
    run([AAPT2, "compile", "--dir", os.path.join(WORK_APP, "res"), "-o", res_zip], "编译资源")
    run([AAPT2, "link",
         "-o", os.path.join(BUILD, "base.apk"),
         "-I", ANDROID_JAR,
         "--manifest", os.path.join(WORK_APP, "AndroidManifest.xml"),
         "-A", os.path.join(WORK_APP, "assets"),
         "-R", res_zip,
         "--java", os.path.join(BUILD, "gen"),
         "--min-sdk-version", "21",
         "--target-sdk-version", "35",
         "--version-code", "17",
         "--version-name", "2.4.1",
         "--auto-add-overlay"], "链接资源")


def compile_java():
    sources = glob.glob(os.path.join(WORK_APP, "java", "**", "*.java"), recursive=True)
    sources += glob.glob(os.path.join(BUILD, "gen", "**", "*.java"), recursive=True)
    cp = ANDROID_JAR
    run([os.path.join(JDK, "javac.exe"), "--release", "8", "-encoding", "UTF-8",
         "-cp", cp, "-d", os.path.join(BUILD, "classes")] + sources, "编译 Java")


def dex():
    # Windows 命令行有长度限制，先把应用 class 打成 jar，再让 D8 直接吃 jar。
    app_jar = os.path.join(BUILD, "appclasses.jar")
    with zipfile.ZipFile(app_jar, "w", zipfile.ZIP_DEFLATED) as z:
        for cls in glob.glob(os.path.join(BUILD, "classes", "**", "*.class"), recursive=True):
            arc = os.path.relpath(cls, os.path.join(BUILD, "classes"))
            z.write(cls, arc.replace(os.sep, "/"))
    # 只打包应用自身的 DEX；第三方运行时放进语音模型包按需加载。
    inputs = [app_jar]
    run([D8, "--lib", ANDROID_JAR, "--min-api", "21",
         "--output", os.path.join(BUILD, "dex")] + inputs, "生成 DEX")


def package():
    base = os.path.join(BUILD, "base.apk")
    full = os.path.join(BUILD, "full.apk")
    dexfile = os.path.join(BUILD, "dex", "classes.dex")
    # 重新写一遍 zip，避免向 aapt2 产物追加时产生 local/central header 不一致。
    with zipfile.ZipFile(base) as zin, zipfile.ZipFile(full, "w", zipfile.ZIP_DEFLATED) as z:
        for info in zin.infolist():
            z.writestr(info, zin.read(info.filename))
        z.write(dexfile, "classes.dex")
        # sherpa-onnx 的 native 库与 Java 运行时已移入语音模型包，APK 保持轻量。
    run([ZIPALIGN, "-f", "-p", "4", full, os.path.join(BUILD, "aligned.apk")], "对齐 APK")


def ensure_keystore():
    if os.path.exists(KEYSTORE):
        return
    run([KEYTOOL, "-genkeypair", "-alias", "androiddebugkey", "-keyalg", "RSA",
         "-keysize", "2048", "-validity", "10000",
         "-keystore", KEYSTORE, "-storepass", "android", "-keypass", "android",
         "-dname", "CN=SwiftWords, OU=Study, O=SwiftWords, L=CN, ST=CN, C=CN"], "创建签名密钥")


def sign():
    ensure_keystore()
    run([APKSIGNER, "sign", "--ks", KEYSTORE, "--ks-pass", "pass:android",
         "--key-pass", "pass:android", "--out", WORK_APK,
         os.path.join(BUILD, "aligned.apk")], "签名 APK")
    run([APKSIGNER, "verify", WORK_APK], "校验 APK")
    shutil.copyfile(WORK_APK, APK_OUT)
    print("APK:", APK_OUT, os.path.getsize(APK_OUT), "bytes")


MODEL_SRC = os.path.join(APP, "assets", "tts_model")
MODEL_ZIP = os.path.join(OUT_DIR, "速记单词_语音模型包.zip")


def build_runtime_jar():
    """把 sherpa-onnx 的 Java 类与 Kotlin 标准库合并成一个运行时 jar。"""
    os.makedirs(BUILD, exist_ok=True)
    out_path = os.path.join(BUILD, "sherpa-classes.jar")
    seen = set()
    with zipfile.ZipFile(out_path, "w", zipfile.ZIP_DEFLATED) as out:
        with zipfile.ZipFile(AAR) as aar:
            with zipfile.ZipFile(io.BytesIO(aar.read("classes.jar"))) as cj:
                for info in cj.infolist():
                    if info.filename in seen:
                        continue
                    seen.add(info.filename)
                    out.writestr(info.filename, cj.read(info.filename))
        if os.path.exists(KOTLIN_JAR):
            with zipfile.ZipFile(KOTLIN_JAR) as kj:
                for info in kj.infolist():
                    if info.filename in seen:
                        continue
                    seen.add(info.filename)
                    out.writestr(info.filename, kj.read(info.filename))
    return out_path


def build_model_zip():
    """模型 + sherpa-onnx 运行时 + native 库单独打包，APK 不再内置这些大文件。"""
    if not os.path.isdir(MODEL_SRC):
        print("==> 跳过模型打包：未找到", MODEL_SRC)
        return
    os.makedirs(OUT_DIR, exist_ok=True)
    if os.path.exists(MODEL_ZIP):
        os.remove(MODEL_ZIP)
    runtime_jar = build_runtime_jar()
    with zipfile.ZipFile(MODEL_ZIP, "w", zipfile.ZIP_DEFLATED) as z:
        for root, _, files in os.walk(MODEL_SRC):
            for f in files:
                full = os.path.join(root, f)
                arc = "tts_model/" + os.path.relpath(full, MODEL_SRC).replace(os.sep, "/")
                z.write(full, arc)
        z.write(runtime_jar, "tts_model/" + RUNTIME_JAR_NAME)
        with zipfile.ZipFile(AAR) as aar:
            for name in aar.namelist():
                if not name.startswith("jni/") or not name.endswith(".so"):
                    continue
                parts = name.split("/")
                if len(parts) != 3 or parts[1] not in OFFLINE_ABIS:
                    continue
                z.writestr("tts_model/native/" + parts[1] + "/" + parts[2],
                           aar.read(name))
    print("模型包:", MODEL_ZIP, os.path.getsize(MODEL_ZIP), "bytes")


if __name__ == "__main__":
    for p in (AAPT2, D8, ZIPALIGN, APKSIGNER, ANDROID_JAR):
        if not os.path.exists(p):
            raise SystemExit("缺少构建工具：" + p)
    build_model_zip()
    clean()
    prepare_aar()
    compile_resources()
    compile_java()
    dex()
    package()
    sign()






