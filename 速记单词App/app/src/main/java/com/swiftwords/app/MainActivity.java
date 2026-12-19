package com.swiftwords.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AutoCompleteTextView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends BaseActivity {
    private static final int REQ_EXPORT_WRONG = 301;

    private Db db;
    private List<WrongBookExporter.Row> pendingRows;

    @Override
    protected String backgroundScope() {
        return BackgroundManager.SCOPE_MAIN;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_main);
        db = Db.get(this);
        db.ensureSeeded();
        autoCheckUpdate();

        buildModules();
        applyScale();
        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        AutoCompleteTextView query = findViewById(R.id.edtSearch);
        query.setAdapter(new SuggestionAdapter(this, R.layout.dropdown_item));
        query.setThreshold(1);
        query.setDropDownBackgroundResource(R.drawable.dropdown_bg);
        query.setDropDownHeight(Math.round(280 * getResources().getDisplayMetrics().density));
        query.post(() -> query.setDropDownWidth(query.getWidth()));
        query.setOnItemClickListener((parent, view, position, id) ->
                openSearch(query.getText().toString()));

        findViewById(R.id.btnSearch).setOnClickListener(v ->
                openSearch(query.getText().toString().trim()));
        findViewById(R.id.btnAddWord).setOnClickListener(v ->
                showAddDialog(looksEnglish(query.getText().toString())
                        ? query.getText().toString().trim() : ""));
        updateStats();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStats();
    }

    private void buildModules() {
        List<Module> modules = new ArrayList<>();
        modules.add(new Module(R.drawable.ic_word_card, "原形辨析", "看英文原形，写中文释义",
                () -> openConfig("A")));
        modules.add(new Module(R.drawable.ic_transform, "变形辨析", "看变形词，可查看原型",
                () -> openConfig("B")));
        modules.add(new Module(R.drawable.ic_translate, "中译英", "看中文释义，填写英文单词",
                () -> openConfig("C")));
        modules.add(new Module(R.drawable.ic_history, "历史记录", "测试与中断记录",
                () -> startActivity(new Intent(this, HistoryActivity.class))));
        modules.add(new Module(R.drawable.ic_library, "词库", "查询、编辑、新增单词",
                () -> startActivity(new Intent(this, WeightActivity.class))));
        modules.add(new Module(R.drawable.ic_manual, "使用说明", "使用技巧与常见问题",
                () -> startActivity(new Intent(this, ManualActivity.class))));

        LinearLayout grid = findViewById(R.id.moduleGrid);
        int columns = getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2;
        int index = 0;
        while (index < modules.size()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < columns; c++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                int margin = dp(5);
                lp.setMargins(margin, margin, margin, margin);
                if (index < modules.size()) {
                    Module module = modules.get(index++);
                    View card = getLayoutInflater().inflate(R.layout.module_card, row, false);
                    ((ImageView) card.findViewById(R.id.moduleIcon)).setImageResource(module.icon);
                    ((TextView) card.findViewById(R.id.moduleTitle)).setText(module.title);
                    ((TextView) card.findViewById(R.id.moduleSubtitle)).setText(module.subtitle);
                    card.setOnClickListener(v -> module.action.run());
                    row.addView(card, lp);
                } else {
                    row.addView(new View(this), lp);
                }
            }
            grid.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void updateStats() {
        int tests = 0, attempts = 0, correct = 0;
        for (Db.HistoryRecord h : db.history()) {
            tests++;
            attempts += h.correct + h.wrong + h.skipped;
            correct += h.correct;
        }
        int high = db.highWeightCount(0.6);
        int rate = attempts == 0 ? 0 : (int) Math.round(correct * 100.0 / attempts);
        TextView tv = findViewById(R.id.txtHomeStats);
        if (tv != null) {
            tv.setText("累计测试 " + tests + " 次 · 平均正确率 " + rate + "% · 高权重词 " + high + " 个");
        }
        TextView summary = findViewById(R.id.txtLibSummary);
        if (summary != null) {
            summary.setText("源词 " + db.docxWordCount() + " 条 · 原形/变形共 " + db.totalWords() + " 条");
        }
    }

    private void openSearch(String q) {
        String query = q == null ? "" : q.trim();
        if (query.isEmpty()) {
            startActivity(new Intent(this, WeightActivity.class));
            return;
        }
        if (db.searchWords(query).isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("没有找到「" + query + "」")
                    .setMessage("要把它新增到词库吗？")
                    .setPositiveButton("新增单词", (d, w) ->
                            showAddDialog(looksEnglish(query) ? query : ""))
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        Intent i = new Intent(this, WeightActivity.class);
        i.putExtra("query", query);
        startActivity(i);
    }

    private void showAddDialog(String prefill) {
        WordDialog.showAdd(this, db, prefill, this::afterWordSaved);
    }

    private void afterWordSaved(Word word) {
        updateStats();
        Intent i = new Intent(this, WeightActivity.class);
        if (word != null && word.word != null) i.putExtra("query", word.word);
        startActivity(i);
    }

    private boolean looksEnglish(String s) {
        return s != null && s.trim().matches("[A-Za-z][A-Za-z' .-]*");
    }

    private void exportWrongBook() {
        List<WrongBookExporter.Row> rows = buildWrongRows();
        if (rows.isEmpty()) {
            Toast.makeText(this, "当前没有权重高于 0.5 的单词", Toast.LENGTH_SHORT).show();
            return;
        }
        pendingRows = rows;
        String name = "错题本_" + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault())
                .format(new Date()) + ".xlsx";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        intent.putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(intent, REQ_EXPORT_WRONG);
        } catch (Exception e) {
            pendingRows = null;
            Toast.makeText(this, "无法打开文件选择器：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private List<WrongBookExporter.Row> buildWrongRows() {
        List<Word> words = db.wordsAboveWeight(Db.BASE_WEIGHT);
        List<WrongBookExporter.Row> rows = new ArrayList<>();
        if (words.isEmpty()) return rows;
        List<String> details = new ArrayList<>();
        for (Db.HistoryRecord h : db.history()) details.add(h.detail);
        Map<String, int[]> counts = WrongBookExporter.countDetails(details);
        for (Word w : words) {
            int[] c = counts.get(w.word);
            StringBuilder wrong = new StringBuilder();
            for (String s : w.wrongInputs) {
                if (s == null || s.trim().isEmpty()) continue;
                if (wrong.length() > 0) wrong.append('\n');
                wrong.append(s.trim());
            }
            rows.add(new WrongBookExporter.Row(w.word, w.meaningDisplay(),
                    wrong.toString(), c == null ? 0 : c[0], c == null ? 0 : c[1],
                    c == null ? 0 : c[2]));
        }
        return rows;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_EXPORT_WRONG || resultCode != RESULT_OK
                || data == null || data.getData() == null) return;
        if (pendingRows == null) pendingRows = buildWrongRows();
        if (pendingRows.isEmpty()) return;
        Uri uri = data.getData();
        try {
            OutputStream out = getContentResolver().openOutputStream(uri);
            if (out == null) throw new Exception("无法写入文件");
            WrongBookExporter.write(out, pendingRows);
            out.flush();
            out.close();
            Toast.makeText(this, "已导出 " + pendingRows.size() + " 个单词", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "导出失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        } finally {
            pendingRows = null;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void openConfig(String mode) {
        Intent i = new Intent(this, ConfigActivity.class);
        i.putExtra("mode", mode);
        startActivity(i);
    }

    /** 自动更新：每天最多检查一次，静默失败，不打扰正常使用。 */
    private void autoCheckUpdate() {
        if (!Prefs.autoUpdate(this)) return;
        long now = System.currentTimeMillis();
        if (now - Prefs.lastUpdateCheck(this) < 24L * 60 * 60 * 1000) return;
        Prefs.setLastUpdateCheck(this, now);
        UpdateManager.check(this, false, (release, error) -> {
            if (error == null && release != null && release.newerThanCurrent() && !isFinishing()) {
                UpdateManager.showUpdateDialog(this, release);
            }
        });
    }

    private static class Module {
        final int icon;
        final String title;
        final String subtitle;
        final Runnable action;

        Module(int icon, String title, String subtitle, Runnable action) {
            this.icon = icon;
            this.title = title;
            this.subtitle = subtitle;
            this.action = action;
        }
    }
}

