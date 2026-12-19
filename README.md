# 速记单词 / SwiftWords

一款离线优先的英语单词记忆工具。词库来自《2027 高中英语必背 4000 词》，自动生成变形词，共 8637 条。

当前版本：**v2.3.0（versionCode 15）**

## 功能

- 原形辨析、变形辨析、中译英三种练习模式
- 权重抽题、冷却、艾宾浩斯历史复习、重测
- 词库浏览、搜索、新增、编辑、修改词导入导出
- 隐藏词管理：删除的词统一进入隐藏区，可恢复或彻底删除
- 可选内置离线神经语音；未导入模型包时自动使用系统 TTS
- 设置中可自动/手动检查 GitHub Releases 更新，下载进度显示在状态栏
- HTML 网页版与安卓端功能尽量对齐，数据保存在浏览器本地

## 目录结构

- `速记单词App/`：安卓原生 Java 源码与构建脚本
- `速记单词HTML/index.html`：可离线打开的网页版
- `打包输出/`：APK、语音模型包、使用说明与报告
- `对话记录_2026-12-12.txt`：早期交接对话记录
- `.workbuddy/memory/`：项目工作日志

## 构建

构建工具安装在 `D:\APP\AI APP`，项目未使用 Gradle。运行：

```bat
python 速记单词App\build_apk.py
```

脚本会生成：

- `打包输出/速记单词_v2.3.0.apk`
- `打包输出/速记单词_语音模型包.zip`

签名密钥固定在 `D:\APP\AI APP\buildwork\swiftwords_signing.keystore`，请勿删除，否则无法覆盖安装旧版本。

## 安装

1. 安装 `速记单词_v2.3.0.apk`。
2. v1.2～v2.2.0 可直接覆盖安装，权重与历史保留；v1.0/v1.1 需先导出全部数据，卸载后安装再导入。
3. 如需离线神经语音，在「设置 → 导入导出 → 导入」选择 `速记单词_语音模型包.zip`。
4. 不导入模型包也能使用系统 TTS 发音。

## 开源项目与许可

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — Apache-2.0
- [eSpeak NG](https://github.com/espeak-ng/espeak-ng) — GPL-3.0-or-later
- [Piper voices](https://github.com/rhasspy/piper-voices) — 各语音模型许可不同，请以模型卡为准
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) — MIT

本项目源码仓库：<https://github.com/The-nana/swiftwords>
