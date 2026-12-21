# 速记单词 / SwiftWords

一款离线优先的英语单词记忆工具。词库来自《2027 高中英语必背 4000 词》，自动生成变形词，共 8637 条（原形 3721 条）。

当前版本：**v2.5.0（versionCode 19）** · 作者：The_Nana

## 功能

- 原形辨析、变形辨析、中译英三种练习模式，支持按时长或题量测试
- 权重抽题、冷却、艾宾浩斯历史复习、重测
- 可自定义的停留超时加权：超过 N 秒后每隔 M 秒增加剩余权重的 X%，最多 K 次（默认 10s / 3s / 5% / 6 次，可关闭）
- 可在设置中关闭“出现输入框后自动弹出输入法”，按需手动点输入框
- 词库浏览、搜索、编辑、新增、隐藏与彻底删除
- 隐藏词管理：删除的词先进入隐藏区，可恢复或彻底删除，支持多选批量恢复与批量彻底删除
- 显示项分历史列表页与词条卡片两处，各自独立记忆、互不通用
- 错题本导出：权重高于 0.5 的单词导出为 Excel，含「单词原型抽查表」与「变形抽查」两个工作表，每表含单词 / 正确翻译 / 例句 / 错写翻译 / 正确次数 / 错误次数 / 不会次数
- 可选内置离线神经语音；未导入模型包时自动使用系统 TTS
- 音色调节：预设一 / 预设二 / 预设三 / 预设四与音调滑动条，内置语音与系统语音均生效
- 设置中可自动/手动检查 GitHub Releases 更新，下载进度显示在状态栏
- HTML 网页版功能对齐安卓端：测试配置、词库/例句、历史与显示项、隐藏词、错题本 Excel、语速与音色、超时加权自定义、导入导出、更新检查，数据保存在浏览器本地

## 目录结构

本仓库只包含软件本体源码：

- `速记单词App/`：安卓原生 Java 源码与构建脚本
- `速记单词HTML/`：可离线打开的网页版（HTML + 词库 JSON）
- `README.md`、` .gitignore`：仓库说明与忽略规则

打包产物、交接记录、工作日志、词库原始文档仅保存在本地工作区，不纳入本仓库。APK 与语音模型包通过 GitHub Releases 发布。

## 构建

项目未使用 Gradle，而是用 Python 脚本直接调用 Android SDK 工具链编译。需本机预先配置 JDK、Android SDK（build-tools）与签名密钥。运行：

```bat
python 速记单词App\build_apk.py
```

脚本会在本地 `打包输出/` 目录生成 APK 与语音模型包。脚本中的工具路径需按本机环境配置；签名密钥需与历史版本一致才能覆盖安装。

网页版直接用浏览器打开 `速记单词HTML/index.html` 即可，词库已内联，无需联网或本地服务器。

## 安装

1. 安装 `速记单词_v2.5.0.apk`。
2. v1.2～v2.4.2 可直接覆盖安装，权重与历史保留；v1.0/v1.1 需先导出全部数据，卸载后安装再导入。
3. 如需离线神经语音，在「设置 → 导入导出 → 导入」选择 `速记单词_语音模型包.zip`。
4. 不导入模型包也能使用系统 TTS 发音。

## 下载

从本项目 GitHub Releases 下载：

- `SwiftWords_v2.5.0.apk` — 安卓安装包
- `SwiftWords_voice_model.zip` — 可选离线神经语音模型包
- `SwiftWords_web_v2.5.0.zip` — 网页版，解压后双击 `index.html` 即可离线使用

## AI 工具说明

本软件使用 AI 软件进行编辑，使用如下：Deepseek Harness (DeepSeek-V4.1-Flash-1017 和 DeepSeek-V4.1-Flash-1214)；WorkBuddy (Hy4 flash 和 Hy4)

## 开源项目与许可

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — Apache-2.0
- [eSpeak NG](https://github.com/espeak-ng/espeak-ng) — GPL-3.0-or-later
- [Piper voices](https://github.com/rhasspy/piper-voices) — 各语音模型许可不同，请以模型卡为准
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) — MIT

本项目源码仓库：<https://github.com/The-nana/swiftwords>
