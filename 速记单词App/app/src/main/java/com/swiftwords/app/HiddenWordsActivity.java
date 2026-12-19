package com.swiftwords.app;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 集中查看隐藏词；每一项可恢复或彻底删除。 */
public class HiddenWordsActivity extends BaseActivity {
    private Db db;
    private final List<Word> words = new ArrayList<>();
    private ArrayAdapter<Word> adapter;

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
                ((Button) v.findViewById(R.id.itemHiddenRestore)).setOnClickListener(x -> {
                    db.restoreWord(w.id);
                    Toast.makeText(HiddenWordsActivity.this, "已恢复：" + w.word, Toast.LENGTH_SHORT).show();
                    reload();
                });
                ((Button) v.findViewById(R.id.itemHiddenPurge)).setOnClickListener(x ->
                        confirmPurge(w));
                ViewUtil.scaleAll(v, getContext());
                return v;
            }
        };
        list.setAdapter(adapter);
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        words.clear();
        words.addAll(db.hiddenWords());
        adapter.notifyDataSetChanged();
        ((TextView) findViewById(R.id.txtHiddenCount)).setText("共 " + words.size() + " 条");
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
}
