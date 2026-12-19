package com.swiftwords.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class LexiconManageActivity extends BaseActivity {
    private static final int REQ_EXPORT = 401;
    private static final int REQ_IMPORT = 402;
    private Db db;
    private final List<Word> words = new ArrayList<>();
    private ArrayAdapter<Word> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_lexicon_manage);
        db = Db.get(this);
        ListView list = findViewById(R.id.lstModified);
        adapter = new ArrayAdapter<Word>(this, R.layout.item_manage_word, R.id.itemManageWord, words) {
            @Override
            public View getView(int pos, View convert, ViewGroup parent) {
                View v = super.getView(pos, convert, parent);
                final Word w = words.get(pos);
                ((TextView) v.findViewById(R.id.itemManageWord)).setText(
                        w.word + ("user".equals(w.source) ? "  · 新增" : "  · 已修改"));
                ((TextView) v.findViewById(R.id.itemManageInfo)).setText(w.meaningText());
                v.findViewById(R.id.itemManageDelete).setOnClickListener(x -> confirmDelete(w));
                v.setOnClickListener(x -> WordDialog.showEdit(LexiconManageActivity.this, db, w,
                        saved -> reload()));
                ViewUtil.scaleAll(v, getContext());
                return v;
            }
        };
        list.setAdapter(adapter);
        findViewById(R.id.btnRestoreHiddenManage).setOnClickListener(v ->
                startActivity(new Intent(this, HiddenWordsActivity.class)));
        findViewById(R.id.btnExportModified).setOnClickListener(v -> exportModified());
        findViewById(R.id.btnImportModified).setOnClickListener(v -> importModified());
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        words.clear();
        words.addAll(db.modifiedWords());
        adapter.notifyDataSetChanged();
        ((TextView) findViewById(R.id.txtModifiedCount)).setText("共 " + words.size() + " 条");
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

    private void confirmDelete(Word w) {
        boolean isUser = "user".equals(w.source);
        String tip = isUser
                ? "确定删除这个新增词？它会先进入隐藏词管理，可恢复或彻底删除。"
                : "确定删除这个修改过的内置词？它会先进入隐藏词管理，可恢复或彻底删除。";
        new AlertDialog.Builder(this)
                .setTitle("删除：" + w.word)
                .setMessage(tip)
                .setPositiveButton("确定删除", (d, x) -> {
                    Toast.makeText(this, db.deleteWord(w), Toast.LENGTH_SHORT).show();
                    reload();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void exportModified() {
        if (words.isEmpty()) {
            Toast.makeText(this, "当前没有新增或修改过的词条", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "速记单词_词库修改.json");
        startActivityForResult(intent, REQ_EXPORT);
    }

    private void importModified() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        startActivityForResult(intent, REQ_IMPORT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (requestCode == REQ_EXPORT) {
                JSONObject root = new JSONObject();
                root.put("app", "速记单词");
                root.put("type", "modifiedWords");
                root.put("version", 1);
                JSONArray arr = new JSONArray();
                for (Word w : words) arr.put(Db.wordToJson(w));
                root.put("words", arr);
                OutputStream out = getContentResolver().openOutputStream(uri);
                if (out == null) throw new Exception("无法写入文件");
                out.write(root.toString().getBytes("UTF-8"));
                out.flush();
                out.close();
                Toast.makeText(this, "已导出 " + words.size() + " 条修改", Toast.LENGTH_SHORT).show();
            } else if (requestCode == REQ_IMPORT) {
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new Exception("无法读取文件");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
                JSONObject root = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
                JSONArray arr = root.optJSONArray("words");
                if (arr == null) throw new Exception("文件里没有 words 列表");
                int added = 0, updated = 0, skipped = 0;
                List<String> conflicts = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    Word incoming = Db.wordFromJson(arr.getJSONObject(i));
                    if (incoming.word == null || incoming.word.trim().isEmpty()
                            || incoming.meanings == null || incoming.meanings.isEmpty()) {
                        skipped++;
                        continue;
                    }
                    incoming.modified = true;
                    Word exist = db.findWordByWord(incoming.word);
                    if (exist != null) {
                        incoming.id = exist.id;
                        db.updateWord(incoming);
                        updated++;
                        conflicts.add(incoming.word);
                    } else {
                        if (db.findWord(incoming.id) != null) {
                            incoming.id = "u_" + UUID.randomUUID().toString().replace("-", "");
                        }
                        if (incoming.source == null || incoming.source.isEmpty()) incoming.source = "user";
                        db.insertWord(incoming);
                        added++;
                    }
                }
                reload();
                String msg = "新增 " + added + " 条，覆盖合并 " + updated + " 条，跳过 " + skipped + " 条。";
                if (!conflicts.isEmpty()) {
                    msg += "\n覆盖：" + join(conflicts);
                }
                new AlertDialog.Builder(this)
                        .setTitle("导入完成")
                        .setMessage(msg)
                        .setPositiveButton("确定", null)
                        .show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "操作失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size() && i < 20; i++) {
            if (i > 0) sb.append("、");
            sb.append(list.get(i));
        }
        if (list.size() > 20) sb.append(" 等");
        return sb.toString();
    }
}
