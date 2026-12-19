package com.swiftwords.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

public class SettingsDetailActivity extends BaseActivity {
    private static final int REQ_IO = 102;
    private static final int REQ_MAIN_BG = 103;
    private static final int REQ_QUIZ_BG = 104;
    private Db db;
    private Speech speech;
    private String category = "general";
    private String ioType = "";
    private String pendingExport = "";
    private java.util.List<WrongBookExporter.Row> pendingWrongRows = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_settings);
        db = Db.get(this);
        category = getIntent().getStringExtra("category");
        if (category == null) category = "general";
        applyCategory();
        setupFonts();
        setupTheme();
        setupSpeech();
        setupLexicon();
        setupData();
        setupIdle();
    }

    private void setupIdle() {
        Switch sw = findViewById(R.id.switchIdleEnabled);
        final EditText delay = findViewById(R.id.edtIdleDelay);
        final EditText step = findViewById(R.id.edtIdleStep);
        final EditText percent = findViewById(R.id.edtIdlePercent);
        final EditText maxSteps = findViewById(R.id.edtIdleMaxSteps);
        final TextView summary = findViewById(R.id.txtIdleSummary);
        final android.view.ViewGroup fieldsBox = findViewById(R.id.idleFieldsBox);

        sw.setChecked(Prefs.idleEnabled(this));
        delay.setText(String.valueOf(Prefs.idleDelayMs(this) / 1000));
        step.setText(String.valueOf(Prefs.idleStepMs(this) / 1000));
        percent.setText(String.valueOf(Prefs.idleStepPercent(this)));
        maxSteps.setText(String.valueOf(Prefs.idleMaxSteps(this)));

        android.widget.CompoundButton.OnCheckedChangeListener swListener = (b, checked) -> {
            Prefs.setIdleEnabled(this, checked);
            applyIdleFieldsEnabled(checked);
            refreshIdleSummary(summary);
        };
        sw.setOnCheckedChangeListener(swListener);
        applyIdleFieldsEnabled(sw.isChecked());

        android.text.TextWatcher watcher = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(android.text.Editable s) {
                commitIdleValue(delay, true);
                commitIdleValue(step, true);
                commitIdleValue(percent, false);
                commitIdleValue(maxSteps, false);
                refreshIdleSummary(summary);
            }
        };
        delay.addTextChangedListener(watcher);
        step.addTextChangedListener(watcher);
        percent.addTextChangedListener(watcher);
        maxSteps.addTextChangedListener(watcher);
        refreshIdleSummary(summary);
    }

    /** 关闭超时加权时把下方参数框整体灰化并禁止编辑，打开时恢复。 */
    private void applyIdleFieldsEnabled(boolean enabled) {
        android.view.ViewGroup box = findViewById(R.id.idleFieldsBox);
        if (box == null) return;
        for (int i = 0; i < box.getChildCount(); i++) {
            android.view.View child = box.getChildAt(i);
            child.setEnabled(enabled);
            // 用 alpha 表达灰化：深浅主题下都能保持文字可读，不写死颜色。
            child.setAlpha(enabled ? 1f : 0.38f);
        }
    }

    private void commitIdleValue(EditText field, boolean seconds) {
        String s = field.getText().toString().trim();
        if (s.isEmpty()) return;
        try {
            int v = Integer.parseInt(s);
            if (field == findViewById(R.id.edtIdleDelay)) Prefs.setIdleDelayMs(this, (int) (v * 1000L));
            else if (field == findViewById(R.id.edtIdleStep)) Prefs.setIdleStepMs(this, (int) (v * 1000L));
            else if (field == findViewById(R.id.edtIdlePercent)) Prefs.setIdleStepPercent(this, v);
            else if (field == findViewById(R.id.edtIdleMaxSteps)) Prefs.setIdleMaxSteps(this, v);
        } catch (NumberFormatException ignored) {
        }
    }

    private void refreshIdleSummary(TextView summary) {
        if (summary == null) return;
        summary.setText("当前：答一道题停留超过 "
                + Prefs.idleDelayMs(this) / 1000 + " 秒后，每隔 "
                + Prefs.idleStepMs(this) / 1000 + " 秒增加剩余权重的 "
                + Prefs.idleStepPercent(this) + "%（上限 " + Prefs.idleMaxSteps(this) + " 次）"
                + (Prefs.idleEnabled(this) ? " · 已启用" : " · 已关闭"));
    }

    private void applyCategory() {
        String title;
        int section;
        switch (category) {
            case "theme": title = "主题与背景"; section = R.id.sectionTheme; break;
            case "speech": title = "语音朗读"; section = R.id.sectionSpeech; break;
            case "lexicon": title = "词库与词条"; section = R.id.sectionLexicon; break;
            case "data": title = "导入导出"; section = R.id.sectionData; break;
            case "about": title = "关于"; section = R.id.sectionAbout; break;
            default: title = "常规"; section = R.id.sectionGeneral; break;
        }
        ((TextView) findViewById(R.id.txtSettingsCategoryTitle)).setText(title);
        int[] all = {R.id.sectionGeneral, R.id.sectionTheme, R.id.sectionSpeech,
                R.id.sectionLexicon, R.id.sectionData, R.id.sectionAbout};
        for (int id : all) {
            findViewById(id).setVisibility(id == section ? android.view.View.VISIBLE : android.view.View.GONE);
        }
    }

    private void setupFonts() {
        SeekBar font = findViewById(R.id.seekFont);
        SeekBar questionFont = findViewById(R.id.seekQuestionFont);
        TextView fontLabel = findViewById(R.id.txtFontValue);
        TextView questionLabel = findViewById(R.id.txtQuestionFontValue);
        font.setMax(480);
        if (android.os.Build.VERSION.SDK_INT >= 26) font.setMin(20);
        int fontValue = Math.max(20, Prefs.fontScale(this));
        font.setProgress(fontValue);
        fontLabel.setText(fontValue + "%");
        font.setOnSeekBarChangeListener(simpleListener(p -> {
            int value = Math.max(20, p);
            Prefs.setFontScale(this, value);
            fontLabel.setText(value + "%");
            applyScale();
        }));

        questionFont.setMax(300);
        if (android.os.Build.VERSION.SDK_INT >= 26) questionFont.setMin(50);
        int questionValue = Math.max(50, Prefs.questionFontScale(this));
        questionFont.setProgress(questionValue);
        questionLabel.setText(questionValue + "%");
        questionFont.setOnSeekBarChangeListener(simpleListener(p -> {
            int value = Math.max(50, p);
            Prefs.setQuestionFontScale(this, value);
            questionLabel.setText(value + "%");
        }));

        SeekBar topOffset = findViewById(R.id.seekTopOffset);
        TextView topLabel = findViewById(R.id.txtTopOffsetValue);
        topOffset.setProgress(Prefs.topOffset(this));
        topLabel.setText(Prefs.topOffset(this) + "dp");
        topOffset.setOnSeekBarChangeListener(simpleListener(p -> {
            Prefs.setTopOffset(this, p);
            topLabel.setText(p + "dp");
            applyTopOffset();
        }));
        findViewById(R.id.btnResetFonts).setOnClickListener(v -> {
            Prefs.setFontScale(this, 100);
            Prefs.setQuestionFontScale(this, 100);
            recreate();
        });
    }

    private void setupTheme() {
        RadioGroup themes = findViewById(R.id.groupTheme);
        String t = Prefs.theme(this);
        if ("vivid".equals(t)) themes.check(R.id.radioThemeVivid);
        else if ("simple".equals(t)) themes.check(R.id.radioThemeSimple);
        else themes.check(R.id.radioThemeSoft);
        themes.setOnCheckedChangeListener((g, id) -> {
            if (id == R.id.radioThemeVivid) Prefs.setTheme(this, "vivid");
            else if (id == R.id.radioThemeSimple) Prefs.setTheme(this, "simple");
            else Prefs.setTheme(this, "soft");
            refreshBackground();
        });

        findViewById(R.id.btnPickMainBg).setOnClickListener(v -> pickImage(REQ_MAIN_BG));
        findViewById(R.id.btnPickQuizBg).setOnClickListener(v -> pickImage(REQ_QUIZ_BG));
        findViewById(R.id.btnResetBg).setOnClickListener(v -> {
            Prefs.setMainBgMode(this, "default");
            Prefs.setQuizBgMode(this, "default");
            Prefs.setMainBgPath(this, "");
            Prefs.setQuizBgPath(this, "");
            Prefs.setAutoBgEnabled(this, false);
            ((Switch) findViewById(R.id.switchAutoBg)).setChecked(false);
            new File(getFilesDir(), "bg_main.img").delete();
            new File(getFilesDir(), "bg_quiz.img").delete();
            refreshBackground();
            Toast.makeText(this, "已恢复默认背景", Toast.LENGTH_SHORT).show();
        });

        Switch autoBg = findViewById(R.id.switchAutoBg);
        autoBg.setChecked(Prefs.autoBgEnabled(this));
        autoBg.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setAutoBgEnabled(this, checked);
            refreshBackground();
        });

        RadioGroup interval = findViewById(R.id.groupAutoInterval);
        int sec = Prefs.autoBgInterval(this);
        if (sec <= 30) interval.check(R.id.radioInterval30);
        else if (sec <= 60) interval.check(R.id.radioInterval60);
        else interval.check(R.id.radioInterval300);
        interval.setOnCheckedChangeListener((g, id) -> {
            if (id == R.id.radioInterval30) Prefs.setAutoBgInterval(this, 30);
            else if (id == R.id.radioInterval60) Prefs.setAutoBgInterval(this, 60);
            else Prefs.setAutoBgInterval(this, 300);
            refreshBackground();
        });

        Switch decor = findViewById(R.id.switchDecor);
        decor.setChecked(Prefs.decorEnabled(this));
        decor.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setDecorEnabled(this, checked);
            refreshBackground();
        });

        RadioGroup decorKind = findViewById(R.id.groupDecorKind);
        int kind = Prefs.decorKind(this);
        if (kind == 1) decorKind.check(R.id.radioDecorStars);
        else if (kind == 2) decorKind.check(R.id.radioDecorBubbles);
        else decorKind.check(R.id.radioDecorDots);
        decorKind.setOnCheckedChangeListener((g, id) -> {
            if (id == R.id.radioDecorStars) Prefs.setDecorKind(this, 1);
            else if (id == R.id.radioDecorBubbles) Prefs.setDecorKind(this, 2);
            else Prefs.setDecorKind(this, 0);
            refreshBackground();
        });

        SeekBar density = findViewById(R.id.seekDecorDensity);
        TextView densityLabel = findViewById(R.id.txtDecorDensity);
        density.setProgress(Prefs.decorDensity(this));
        densityLabel.setText("小物件密度 " + Prefs.decorDensity(this) + "%");
        density.setOnSeekBarChangeListener(simpleListener(p -> {
            Prefs.setDecorDensity(this, p);
            densityLabel.setText("小物件密度 " + p + "%");
            refreshBackground();
        }));
    }

    private void setupSpeech() {
        Switch autoSpeak = findViewById(R.id.switchAutoSpeak);
        autoSpeak.setChecked(Prefs.autoSpeak(this));
        autoSpeak.setOnCheckedChangeListener((b, checked) -> Prefs.setAutoSpeak(this, checked));

        SeekBar rate = findViewById(R.id.seekTtsRate);
        TextView rateLabel = findViewById(R.id.txtTtsRateValue);
        rate.setMax(150);
        int value = Math.max(50, Math.min(200, Prefs.ttsRate(this)));
        rate.setProgress(value - 50);
        rateLabel.setText(rateText(value));
        rate.setOnSeekBarChangeListener(simpleListener(p -> {
            int percent = p + 50;
            Prefs.setTtsRate(this, percent);
            rateLabel.setText(rateText(percent));
        }));

        // 音调：seek 0~150 映射 pitch 0.5~2.0（每格 +0.01）
        SeekBar pitch = findViewById(R.id.seekTtsPitch);
        TextView pitchLabel = findViewById(R.id.txtTtsPitchValue);
        pitch.setMax(150);
        pitch.setProgress(Math.round((Prefs.ttsPitch(this) - 0.5f) * 100));
        pitchLabel.setText(pitchText(Prefs.ttsPitch(this)));
        pitch.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                float v = 0.5f + p / 100f;
                Prefs.setTtsPitch(SettingsDetailActivity.this, v);
                pitchLabel.setText(pitchText(v));
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { rebuildSpeechForPitch(); }
        });
        findViewById(R.id.btnVoiceAdult).setOnClickListener(v -> setPitchPreset(1.0f, pitch, pitchLabel));
        findViewById(R.id.btnVoiceTeen).setOnClickListener(v -> setPitchPreset(1.15f, pitch, pitchLabel));
        findViewById(R.id.btnVoiceGirl).setOnClickListener(v -> setPitchPreset(1.3f, pitch, pitchLabel));
        findViewById(R.id.btnVoiceLoli).setOnClickListener(v -> setPitchPreset(1.5f, pitch, pitchLabel));

        SeekBar delay = findViewById(R.id.seekSpeakDelay);
        TextView delayLabel = findViewById(R.id.txtSpeakDelayValue);
        int delayMs = Prefs.speakDelay(this);
        delay.setProgress(delayMs / 50);
        delayLabel.setText("发音前等待 " + delayMs + " 毫秒");
        delay.setOnSeekBarChangeListener(simpleListener(p -> {
            int ms = p * 50;
            Prefs.setSpeakDelay(this, ms);
            delayLabel.setText("发音前等待 " + ms + " 毫秒");
        }));

        Switch useOffline = findViewById(R.id.switchUseOfflineTts);
        useOffline.setChecked(Prefs.useOfflineTts(this));
        useOffline.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setUseOfflineTts(this, checked);
            recreateSpeech();
        });

        Switch qualityFirst = findViewById(R.id.switchTtsQualityFirst);
        qualityFirst.setChecked(Prefs.ttsQualityFirst(this));
        qualityFirst.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setTtsQualityFirst(this, checked);
            recreateSpeech();
        });

        findViewById(R.id.btnTtsEngine).setOnClickListener(v -> pickEngine());
        findViewById(R.id.btnPickVoice).setOnClickListener(v -> pickVoice());
        findViewById(R.id.btnTestSpeak).setOnClickListener(v -> testSpeak());

        if (speech == null) speech = new Speech(this, reason -> { });
        refreshTtsLabels();
        findViewById(R.id.txtTtsCurrent).postDelayed(this::refreshTtsLabels, 1200);
    }

    private void refreshTtsLabels() {
        String engine = Prefs.ttsEngine(this);
        String engineLabel = "自动";
        if (!engine.isEmpty()) {
            for (Speech.EngineItem e : Speech.installedEngines(this)) {
                if (engine.equals(e.packageName)) { engineLabel = e.label; break; }
            }
        }
        ((Button) findViewById(R.id.btnTtsEngine)).setText("发音引擎：" + engineLabel);
        TextView current = findViewById(R.id.txtTtsCurrent);
        current.setText(speech == null || !speech.isReady()
                ? "当前语音：检测中…" : "当前语音：" + speech.voiceDescription());
    }

    private void recreateSpeech() {
        if (speech != null) speech.shutdown();
        speech = new Speech(this, reason -> {
            if (!isFinishing()) showSpeechProblem(reason);
        });
        refreshTtsLabels();
    }

    private void pickEngine() {
        final List<Speech.EngineItem> engines = Speech.installedEngines(this);
        CharSequence[] labels = new CharSequence[engines.size() + 1];
        labels[0] = "自动（内置语音优先）";
        for (int i = 0; i < engines.size(); i++) labels[i + 1] = engines.get(i).label;
        new AlertDialog.Builder(this)
                .setTitle("发音引擎（关闭内置语音时生效）")
                .setItems(labels, (d, which) -> {
                    Prefs.setTtsEngine(this, which == 0 ? "" : engines.get(which - 1).packageName);
                    Prefs.setTtsVoice(this, "");
                    recreateSpeech();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 选择系统 TTS 音色。内置离线神经语音为单一音色，无法切换；此入口只对系统语音生效。 */
    private void pickVoice() {
        if (Prefs.useOfflineTts(this) && OfflineSpeech.modelReady(this)) {
            Toast.makeText(this, "内置离线语音为单一音色，无法切换；请先关闭「使用内置离线神经语音」再选系统音色",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (speech == null) speech = new Speech(this, reason -> { });
        final List<android.speech.tts.Voice> voices = speech.englishVoices();
        if (voices.isEmpty()) {
            Toast.makeText(this, "当前引擎未提供可选音色，请稍后再试或更换发音引擎", Toast.LENGTH_LONG).show();
            return;
        }
        CharSequence[] labels = new CharSequence[voices.size() + 1];
        labels[0] = "自动（推荐）";
        for (int i = 0; i < voices.size(); i++) labels[i + 1] = Speech.describe(voices.get(i));
        new AlertDialog.Builder(this)
                .setTitle("选择音色（系统语音，共 " + voices.size() + " 种）")
                .setItems(labels, (d, which) -> {
                    Prefs.setTtsVoice(this, which == 0 ? "" : voices.get(which - 1).getName());
                    recreateSpeech();
                    Toast.makeText(this, which == 0 ? "已恢复自动选择音色" : "音色已切换", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private String pitchText(float v) {
        String tag = v < 0.9f ? "低沉" : (v < 1.08f ? "真人原声" : (v < 1.22f ? "少年" : (v < 1.42f ? "少女" : "萝莉")));
        return String.format(java.util.Locale.getDefault(), "音调 %.2f× · %s", v, tag);
    }

    private void setPitchPreset(float v, SeekBar seek, TextView label) {
        Prefs.setTtsPitch(this, v);
        seek.setProgress(Math.round((v - 0.5f) * 100));
        label.setText(pitchText(v));
        rebuildSpeechForPitch();
        Toast.makeText(this, "已切换：" + pitchText(v), Toast.LENGTH_SHORT).show();
    }

    /** 系统 TTS 的音调在初始化时生效，改音调后重建语音使其立即应用。 */
    private void rebuildSpeechForPitch() {
        if (speech == null) return;
        speech.shutdown();
        speech = new Speech(this, reason -> {
            if (!isFinishing()) showSpeechProblem(reason);
        });
        refreshTtsLabels();
    }

    private String rateText(int percent) {
        return String.format(java.util.Locale.getDefault(), "朗读语速 %.1f×", percent / 100f);
    }

    private void testSpeak() {
        if (speech == null) speech = new Speech(this, reason -> {
            if (!isFinishing()) showSpeechProblem(reason);
        });
        boolean started = speech.speak("Hello! Welcome to Swift Words.");
        if (!started && speech.isUnavailable()) showSpeechProblem(speech.reason());
        else if (!started) Toast.makeText(this, "语音正在准备，请再点一次", Toast.LENGTH_SHORT).show();
    }

    private void showSpeechProblem(String reason) {
        new AlertDialog.Builder(this)
                .setTitle("朗读不可用")
                .setMessage((reason == null || reason.isEmpty() ? "语音引擎没有响应。" : reason)
                        + "\n\n请确认媒体音量不为 0；若使用系统语音，请在系统「文字转语音」设置里安装引擎并下载英语语音数据。")
                .setPositiveButton("打开语音设置", (d, w) -> Speech.openTtsSettings(this))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void setupLexicon() {
        findViewById(R.id.btnManageWords).setOnClickListener(v ->
                startActivity(new Intent(this, LexiconManageActivity.class)));
        findViewById(R.id.btnRestoreHidden).setOnClickListener(v ->
                startActivity(new Intent(this, HiddenWordsActivity.class)));
    }

    private void restoreHiddenDialog() {
        final List<Word> hidden = db.hiddenWords();
        if (hidden.isEmpty()) {
            Toast.makeText(this, "当前没有隐藏词", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence[] names = new CharSequence[hidden.size()];
        for (int i = 0; i < hidden.size(); i++) names[i] = hidden.get(i).word;
        new AlertDialog.Builder(this)
                .setTitle("恢复隐藏词（" + hidden.size() + "）")
                .setItems(names, (d, which) -> {
                    Word w = hidden.get(which);
                    db.restoreWord(w.id);
                    Toast.makeText(this, "已恢复：" + w.word, Toast.LENGTH_SHORT).show();
                    restoreHiddenDialog();
                })
                .setNeutralButton("全部恢复", (d, w) -> {
                    int n = db.restoreAllHidden();
                    Toast.makeText(this, "已恢复 " + n + " 个隐藏词", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void setupData() {
        findViewById(R.id.btnImportAuto).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("*/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            ioType = "import";
            try { startActivityForResult(intent, REQ_IO); }
            catch (Exception e) { Toast.makeText(this, "无法打开文件选择器：" + e.getMessage(), Toast.LENGTH_LONG).show(); }
        });
        findViewById(R.id.btnExportWrongBook).setOnClickListener(v -> exportWrongBook());
        findViewById(R.id.btnExportWeights).setOnClickListener(v ->
                exportJson(db.exportWeights().toString(), "单词权重"));
        findViewById(R.id.btnExportModified).setOnClickListener(v -> {
            if (db.modifiedWords().isEmpty()) {
                Toast.makeText(this, "没有修改词或新增词", Toast.LENGTH_SHORT).show();
                return;
            }
            exportJson(db.exportModifiedWords().toString(), "修改词");
        });
        findViewById(R.id.btnExportHistory).setOnClickListener(v ->
                exportJson(db.exportHistory().toString(), "历史记录"));
        findViewById(R.id.btnExportAll).setOnClickListener(v ->
                exportJson(db.exportData().toString(), "全部数据"));
        ((TextView) findViewById(R.id.txtAboutVersion)).setText("v" + AppInfo.VERSION);
        findViewById(R.id.btnOpenManual).setOnClickListener(v ->
                startActivity(new Intent(this, ManualActivity.class)));
        openLink(R.id.btnOpenRepo, AppInfo.REPO_URL);
        openLink(R.id.btnOpenSherpa, "https://github.com/k2-fsa/sherpa-onnx");
        openLink(R.id.btnOpenEspeak, "https://github.com/espeak-ng/espeak-ng");
        openLink(R.id.btnOpenPiper, "https://github.com/rhasspy/piper-voices");
        ((Switch) findViewById(R.id.switchAutoUpdate)).setChecked(Prefs.autoUpdate(this));
        ((Switch) findViewById(R.id.switchAutoUpdate)).setOnCheckedChangeListener(
                (btn, checked) -> Prefs.setAutoUpdate(this, checked));
        findViewById(R.id.btnCheckUpdate).setOnClickListener(v -> checkUpdate(true));
        refreshModelStatus();
    }

    private void openLink(int id, final String url) {
        findViewById(id).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception e) {
                Toast.makeText(this, "无法打开浏览器", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void checkUpdate(final boolean manual) {
        final TextView status = findViewById(R.id.txtUpdateStatus);
        status.setText("正在检查 GitHub 更新…");
        UpdateManager.check(this, manual, (release, error) -> {
            if (error != null) {
                status.setText(manual ? "检查失败：" + error : "更新源暂不可用");
                if (manual) Toast.makeText(this, "检查失败：" + error, Toast.LENGTH_LONG).show();
                return;
            }
            Prefs.setLastUpdateCheck(this, System.currentTimeMillis());
            if (release == null || !release.newerThanCurrent()) {
                status.setText("当前已是最新版本 v" + AppInfo.VERSION);
                if (manual) Toast.makeText(this, "已是最新版本", Toast.LENGTH_SHORT).show();
                return;
            }
            status.setText("发现新版本 v" + release.version);
            UpdateManager.showUpdateDialog(this, release);
        });
    }

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "无法打开浏览器", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshModelStatus() {
        TextView t = findViewById(R.id.txtModelStatus);
        if (t == null) return;
        t.setText(OfflineSpeech.modelReady(this)
                ? "语音模型：已加载（内置离线神经语音可用）"
                : "语音模型：未加载（导入「速记单词_语音模型包.zip」后可发音；未加载时自动用系统语音）");
    }

    private void exportJson(String content, String label) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("application/json");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_TITLE, "速记单词_" + label + ".json");
        ioType = "export";
        pendingExport = content;
        try { startActivityForResult(intent, REQ_IO); }
        catch (Exception e) { Toast.makeText(this, "无法打开文件选择器：" + e.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void exportWrongBook() {
        pendingWrongRows = WrongBookExporter.buildRows(db, Db.BASE_WEIGHT);
        if (pendingWrongRows.isEmpty()) {
            Toast.makeText(this, "当前没有权重高于 0.5 的单词", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        String name = "速记单词_错题本_"
                + new java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.getDefault())
                .format(new java.util.Date()) + ".xlsx";
        intent.putExtra(Intent.EXTRA_TITLE, name);
        ioType = "exportWrong";
        try { startActivityForResult(intent, REQ_IO); }
        catch (Exception e) {
            pendingWrongRows = null;
            Toast.makeText(this, "无法打开文件选择器：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void pickImage(int request) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, request);
    }

    private SeekBar.OnSeekBarChangeListener simpleListener(OnProgress cb) {
        return new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean f) { if (f) cb.onProgress(p); }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { applyScale(); }
        };
    }

    interface OnProgress { void onProgress(int p); }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (requestCode == REQ_IO && "export".equals(ioType)) {
                OutputStream out = getContentResolver().openOutputStream(uri);
                if (out == null) throw new Exception("无法写入文件");
                out.write(pendingExport.getBytes("UTF-8"));
                out.flush(); out.close();
                Toast.makeText(this, "导出成功", Toast.LENGTH_SHORT).show();
                pendingExport = "";
            } else if (requestCode == REQ_IO && "exportWrong".equals(ioType)) {
                OutputStream out = getContentResolver().openOutputStream(uri);
                if (out == null) throw new Exception("无法写入文件");
                int n = pendingWrongRows == null ? 0 : pendingWrongRows.size();
                WrongBookExporter.write(out, pendingWrongRows);
                out.flush(); out.close();
                pendingWrongRows = null;
                Toast.makeText(this, "错题本已导出：" + n + " 个单词", Toast.LENGTH_SHORT).show();
            } else if (requestCode == REQ_IO) {
                // 先读成字节：zip 是二进制，json 是文本。
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new Exception("无法读取文件");
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
                byte[] bytes = bos.toByteArray();
                String name = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment().toLowerCase();
                if (isZip(bytes, name)) importModelZip(bytes);
                else applyImport(new String(bytes, "UTF-8"));
            } else if (requestCode == REQ_MAIN_BG || requestCode == REQ_QUIZ_BG) {
                boolean main = requestCode == REQ_MAIN_BG;
                File target = new File(getFilesDir(), main ? "bg_main.img" : "bg_quiz.img");
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new Exception("无法读取图片");
                FileOutputStream out = new FileOutputStream(target);
                byte[] buf = new byte[16384];
                int m;
                while ((m = in.read(buf)) > 0) out.write(buf, 0, m);
                out.flush(); out.close(); in.close();
                if (main) {
                    Prefs.setMainBgPath(this, target.getAbsolutePath());
                    Prefs.setMainBgMode(this, "image");
                } else {
                    Prefs.setQuizBgPath(this, target.getAbsolutePath());
                    Prefs.setQuizBgMode(this, "image");
                }
                refreshBackground();
                Toast.makeText(this, main ? "主界面背景已更新" : "答题背景已更新", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "操作失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private boolean isZip(byte[] b, String name) {
        if (b.length >= 2 && b[0] == 'P' && b[1] == 'K') return true;
        return name.endsWith(".zip");
    }

    private void importModelZip(byte[] bytes) {
        try {
            File tmp = new File(getCacheDir(), "model_import.zip");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(bytes); out.flush(); out.close();
            boolean ok = OfflineSpeech.installModel(tmp, this);
            refreshModelStatus();
            if (speech != null) { speech.shutdown(); speech = null; }
            new AlertDialog.Builder(this)
                    .setTitle(ok ? "语音模型已加载" : "语音模型加载失败")
                    .setMessage(ok ? "内置离线神经语音已就绪，可到「语音朗读 → 测试发音」试听。"
                            : "zip 内容不完整，请确认导入的是「速记单词_语音模型包.zip」。")
                    .setPositiveButton("知道了", null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "导入模型失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void applyImport(String json) {
        try {
            org.json.JSONObject root = new org.json.JSONObject(json);
            String type = root.optString("type", "");
            if (type.isEmpty()) {
                // 兼容旧备份：有 words 和 history 字段视为全部数据。
                type = root.has("words") && root.has("history") ? "all" : "";
            }
            String msg;
            boolean recreate = false;
            switch (type) {
                case "weights":
                    int[] wr = db.importWeights(json);
                    msg = "权重已导入：匹配 " + wr[0] + " 条，新增词 " + wr[1] + " 条";
                    break;
                case "modifiedWords":
                    int[] mr = db.importModifiedWords(json);
                    msg = "修改词已导入：覆盖 " + mr[0] + " 条，新增 " + mr[1] + " 条";
                    break;
                case "history":
                    int hc = db.importHistory(json);
                    msg = "历史记录已导入：" + hc + " 条";
                    break;
                case "all":
                    db.importData(json, this);
                    msg = "全部数据已恢复";
                    recreate = true;
                    break;
                default:
                    msg = "无法识别的导入文件类型";
                    break;
            }
            final String result = msg;
            final boolean doRecreate = recreate;
            new AlertDialog.Builder(this)
                    .setTitle("导入完成")
                    .setMessage(result)
                    .setPositiveButton("确定", (d, w) -> { if (doRecreate) recreate(); })
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "导入失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        if (speech != null) speech.shutdown();
        super.onDestroy();
    }
}
