package com.swiftwords.app;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 集中查看隐藏词；支持逐项操作，也支持多选批量恢复 / 批量彻底删除。 */
public class HiddenWordsActivity extends BaseActivity {
    private Db db;
    private final List<Word> words = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private ArrayAdapter<Word> adapter;
    private boolean multiMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_hidden_words);
        db = Db.get(this);
        ListView list = findViewById(R.id.lstHidden);
        adapter = new ArrayAdapter<Word>(this, R.layout.item_hidden_word, R.id.itemHiddenWord, words) {
            @Override
            public View getView(int pos, View convert, ViewGroup parent) {
                View v = super.getView(pos, convert, parent);
                final Word w = words.get(pos);
                ((TextView) v.findViewById(R.id.itemHiddenWord)).setText(w.word);
                String source = "user".equals(w.source) ? "新增词" : "内置词";
                ((TextView) v.findViewById(R.id.itemHiddenInfo)).setText(
                        source + " · " + w.meaningText());
                CheckBox check = v.findViewById(R.id.itemHiddenCheck);
                Button restore = v.findViewById(R.id.itemHiddenRestore);
                Button purge = v.findViewById(R.id.itemHiddenPurge);
                check.setVisibility(multiMode ? View.VISIBLE : View.GONE);
                restore.setVisibility(multiMode ? View.GONE : View.VISIBLE);
                purge.setVisibility(multiMode ? View.GONE : View.VISIBLE);
                if (multiMode) {
                    check.setOnCheckedChangeListener(null);
                    check.setChecked(selected.contains(w.id));
                    check.setOnCheckedChangeListener((bx, on) -> {
                        if (on) selected.add(w.id); else selected.remove(w.id);
                        reload();
                    });
                    v.setOnClickListener(x -> {
                        if (selected.contains(w.id)) selected.remove(w.id); else selected.add(w.id);
                        reload();
                    });
                } else {
                    v.setOnClickListener(null);
                    restore.setOnClickListener(x -> {
                        db.restoreWord(w.id);
                        Toast.makeText(HiddenWordsActivity.this, "已恢复：" + w.word, Toast.LENGTH_SHORT).show();
                        reload();
                    });
                    purge.setOnClickListener(x -> confirmPurge(w));
                }
                ViewUtil.scaleAll(v, getContext());
                return v;
            }
        };
        list.setAdapter(adapter);
        findViewById(R.id.btnHiddenMulti).setOnClickListener(x -> setMultiMode(!multiMode));
        findViewById(R.id.btnHiddenAll).setOnClickListener(x -> {
            for (Word w : words) selected.add(w.id);
            reload();
        });
        findViewById(R.id.btnHiddenRestoreSelected).setOnClickListener(x -> {
            if (selected.isEmpty()) {
                Toast.makeText(this, "请先选择单词", Toast.LENGTH_SHORT).show();
                return;
            }
            for (Word w : words) if (selected.contains(w.id)) db.restoreWord(w.id);
            Toast.makeText(this, "已恢复 " + selected.size() + " 个单词", Toast.LENGTH_SHORT).show();
            selected.clear();
            reload();
        });
        findViewById(R.id.btnHiddenPurgeSelected).setOnClickListener(x -> confirmPurgeSelected());
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void setMultiMode(boolean on) {
        multiMode = on;
        selected.clear();
        findViewById(R.id.hiddenBatchBar).setVisibility(on ? View.VISIBLE : View.GONE);
        ((Button) findViewById(R.id.btnHiddenMulti)).setText(on ? "退出多选" : "多选");
        reload();
    }

    private void reload() {
        words.clear();
        words.addAll(db.hiddenWords());
        adapter.notifyDataSetChanged();
        ((TextView) findViewById(R.id.txtHiddenCount)).setText(
                "共 " + words.size() + " 条" + (multiMode ? " · 已选 " + selected.size() + " 条" : ""));
    }

    private void confirmPurge(final Word w) {
        new AlertDialog.Builder(this)
                .setTitle("彻底删除：" + w.word)
                .setMessage("此操作不可恢复，也不会出现在隐藏词里。确定继续吗？")
                .setPositiveButton("彻底删除", (d, which) -> {
                    Toast.makeText(this, db.purgeWord(w), Toast.LENGTH_SHORT).show();
                    reload();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmPurgeSelected() {
        if (selected.isEmpty()) {
            Toast.makeText(this, "请先选择单词", Toast.LENGTH_SHORT).show();
            return;
        }
        final int count = selected.size();
        new AlertDialog.Builder(this)
                .setTitle("批量彻底删除 " + count + " 个单词")
                .setMessage("此操作不可恢复，也不会出现在隐藏词里。确定继续吗？")
                .setPositiveButton("彻底删除", (d, which) -> {
                    for (Word w : words) if (selected.contains(w.id)) db.purgeWord(w);
                    selected.clear();
                    reload();
                    Toast.makeText(this, "已彻底删除 " + count + " 个单词", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
