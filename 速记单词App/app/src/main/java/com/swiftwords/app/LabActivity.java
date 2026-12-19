package com.swiftwords.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;

/** 实验室：内置离线语音的进阶能力（停顿、任意文本朗读、导出 WAV、引擎信息）。 */
public class LabActivity extends BaseActivity {
    private static final int REQ_WAV = 501;
    private Speech speech;
    private float silence = 0.2f;
    private String pendingText = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_settings_lab);
        silence = Prefs.silenceScale(this);

        final TextView info = findViewById(R.id.txtLabEngine);
        final TextView silenceLabel = findViewById(R.id.txtLabSilenceValue);
        SeekBar seek = findViewById(R.id.seekLabSilence);
        seek.setProgress((int) (silence * 100));
        silenceLabel.setText("停顿 " + String.format(java.util.Locale.getDefault(), "%.2f", silence));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean f) {
                silence = p / 100f;
                silenceLabel.setText("停顿 " + String.format(java.util.Locale.getDefault(), "%.2f", silence));
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) {
                Prefs.setSilenceScale(LabActivity.this, silence);
            }
        });

        speech = new Speech(this, reason -> {
            if (!isFinishing()) Toast.makeText(this, reason, Toast.LENGTH_LONG).show();
        });
        info.postDelayed(() -> info.setText("引擎信息：" + speech.engineInfo()), 1500);

        findViewById(R.id.btnLabApplySilence).setOnClickListener(v -> {
            if (!ensureReady()) return;
            speech.speakWithSilence("Hello world.", silence);
        });

        findViewById(R.id.btnLabSpeakText).setOnClickListener(v -> {
            String text = text();
            if (text.isEmpty()) { Toast.makeText(this, "请先输入英文", Toast.LENGTH_SHORT).show(); return; }
            if (!ensureReady()) return;
            speech.speakWithSilence(text, silence);
        });

        findViewById(R.id.btnLabExportWav).setOnClickListener(v -> {
            String text = text();
            if (text.isEmpty()) { Toast.makeText(this, "请先输入英文", Toast.LENGTH_SHORT).show(); return; }
            if (!ensureReady()) return;
            pendingText = text;
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.setType("audio/wav");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.putExtra(Intent.EXTRA_TITLE, "速记单词_发音.wav");
            try { startActivityForResult(intent, REQ_WAV); }
            catch (Exception e) { Toast.makeText(this, "无法打开文件选择器：" + e.getMessage(), Toast.LENGTH_LONG).show(); }
        });
    }

    private String text() {
        return ((EditText) findViewById(R.id.edtLabText)).getText().toString().trim();
    }

    private boolean ensureReady() {
        if (!Prefs.useOfflineTts(this)) {
            Toast.makeText(this, "请先在「语音朗读」里开启内置离线神经语音", Toast.LENGTH_LONG).show();
            return false;
        }
        if (!speech.isReady()) {
            Toast.makeText(this, "语音还在准备，请稍后再试", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_WAV || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            // sherpa-onnx 的 save 需要真实文件路径，先写到私有目录再复制到用户选的位置。
            final java.io.File tmp = new java.io.File(getCacheDir(), "lab_voice.wav");
            speech.saveWav(pendingText, tmp.getAbsolutePath(), silence, new OfflineSpeech.Callback() {
                @Override public void onReady() {
                    try {
                        OutputStream out = getContentResolver().openOutputStream(uri);
                        InputStream in = new java.io.FileInputStream(tmp);
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        in.close(); out.flush(); out.close();
                        runOnUiThread(() -> Toast.makeText(LabActivity.this, "WAV 已导出", Toast.LENGTH_SHORT).show());
                    } catch (Exception e) {
                        runOnUiThread(() -> Toast.makeText(LabActivity.this, "复制失败：" + e.getMessage(), Toast.LENGTH_LONG).show());
                    }
                }
                @Override public void onError(String reason) {
                    runOnUiThread(() -> new AlertDialog.Builder(LabActivity.this)
                            .setTitle("导出失败").setMessage(reason)
                            .setPositiveButton("知道了", null).show());
                }
            });
            Toast.makeText(this, "正在合成，请稍候…", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "操作失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        if (speech != null) speech.shutdown();
        super.onDestroy();
    }
}
