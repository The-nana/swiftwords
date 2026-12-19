package com.swiftwords.app;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class WeightActivity extends BaseActivity {
    private Db db;
    private WeightAdapter adapter;
    private List<Word> all = new ArrayList<>();
    private List<Word> data = new ArrayList<>();
    private final Map<String, Word> baseCache = new HashMap<>();
    private AutoCompleteTextView search;
    private TextView stats;
    private Button baseButton, variantButton;
    private boolean showBase = true;
    private boolean loadedOnce;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_weight);
        db = Db.get(this);
        db.ensureSeeded();

        stats = findViewById(R.id.txtLibStats);
        baseButton = findViewById(R.id.btnBaseWords);
        variantButton = findViewById(R.id.btnVariantWords);

        search = findViewById(R.id.edtWeightSearch);
        search.setAdapter(new SuggestionAdapter(this, R.layout.dropdown_item));
        search.setThreshold(1);
        search.setDropDownBackgroundResource(R.drawable.dropdown_bg);
        search.setDropDownHeight(Math.round(260 * getResources().getDisplayMetrics().density));
        search.post(() -> search.setDropDownWidth(search.getWidth()));
        search.setText(getIntent().getStringExtra("query"));

        ListView list = findViewById(R.id.lstWeights);
        // 快速滚动条放到左侧（XML 没有对应属性），同时保留很小的触摸热区。
        list.setVerticalScrollbarPosition(View.SCROLLBAR_POSITION_LEFT);
        adapter = new WeightAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(null);

        baseButton.setOnClickListener(v -> {
            showBase = true;
            if (search.length() > 0) search.setText("");
            updateToggle();
            refresh();
        });
        variantButton.setOnClickListener(v -> {
            showBase = false;
            if (search.length() > 0) search.setText("");
            updateToggle();
            refresh();
        });
        findViewById(R.id.btnAddWord).setOnClickListener(v ->
                WordDialog.showAdd(this, db, addPrefill(), w -> {
                    showBase = true;
                    if (search.length() > 0) search.setText("");
                    reload();
                }));

        reload();
        updateToggle();

        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                refresh();
            }

            public void afterTextChanged(android.text.Editable s) {
            }
        });
        findViewById(R.id.btnResetWeights).setOnClickListener(v -> confirmReset());
        findViewById(R.id.btnDisplayOptions).setOnClickListener(v ->
                WordDisplay.showOptions(this, true, () -> adapter.notifyDataSetChanged()));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (loadedOnce) reload();
        else loadedOnce = true;
    }

    private void reload() {
        all = db.allWords();
        baseCache.clear();
        int base = db.countWords(true);
        int variant = db.countWords(false);
        int source = db.docxWordCount();
        stats.setText("原形 " + base + " · 变形 " + variant
                + "\n源词 " + source + " 条 · 自动补全变形后共 " + (base + variant) + " 条");
        refresh();
    }

    private void updateToggle() {
        baseButton.setBackgroundResource(showBase ? R.drawable.chip_selected : R.drawable.chip_bg);
        variantButton.setBackgroundResource(showBase ? R.drawable.chip_bg : R.drawable.chip_selected);
        int normal = ViewUtil.resolveColor(this, R.attr.textColorCustom);
        baseButton.setTextColor(showBase ? 0xFFFFFFFF : normal);
        variantButton.setTextColor(showBase ? normal : 0xFFFFFFFF);
    }

    private void refresh() {
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        data = new ArrayList<>();
        for (Word w : all) {
            if (q.isEmpty()) {
                if (w.isBase != showBase) continue;
            } else if (!matches(w, q)) {
                continue;
            }
            data.add(w);
        }
        Collections.sort(data, (a, b) -> {
            int c = Double.compare(b.weight, a.weight);
            if (c != 0) return c;
            return a.word.compareToIgnoreCase(b.word);
        });
        adapter.clear();
        adapter.addAll(data);
        adapter.notifyDataSetChanged();
    }

    private boolean matches(Word w, String q) {
        if (w.word != null && w.word.toLowerCase(Locale.ROOT).contains(q)) return true;
        if (w.meaningRaw != null && w.meaningRaw.toLowerCase(Locale.ROOT).contains(q)) return true;
        return w.phonetic != null && w.phonetic.toLowerCase(Locale.ROOT).contains(q);
    }

    private String addPrefill() {
        String q = search.getText().toString().trim();
        return q.matches("[A-Za-z][A-Za-z' .-]*") ? q : "";
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle("重置所有权重")
                .setMessage("这会把库中所有单词的权重恢复为 0.5，错误记录会保留。确定继续吗？")
                .setPositiveButton("继续", (d, w) -> new AlertDialog.Builder(this)
                        .setTitle("二次确认")
                        .setMessage("再次确认：真的要把全部权重重置为 0.5 吗？此操作不可撤销。")
                        .setPositiveButton("确认重置", (d2, w2) -> {
                            db.resetWeights();
                            reload();
                            Toast.makeText(this, "已重置全部权重为 0.5", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("取消", null)
                        .show())
                .setNegativeButton("取消", null)
                .show();
    }

    private Word exampleOf(Word w) {
        if (w.hasExample()) return w;
        if (w.baseId == null) return null;
        Word base = baseCache.get(w.baseId);
        if (base == null) {
            base = db.findWord(w.baseId);
            if (base != null) baseCache.put(w.baseId, base);
        }
        return base != null && base.hasExample() ? base : null;
    }

    /** 卡片里的例句：英文斜体 + 中文换行；变形词回退到原型例句。 */
    private CharSequence exampleText(Word w) {
        return WordDisplay.example(this, w, exampleOf(w), WordDisplay.checked(this));
    }

    private Word baseOf(Word w) {
        if (w.baseId == null) return null;
        Word base = baseCache.get(w.baseId);
        if (base == null) {
            base = db.findWord(w.baseId);
            if (base != null) baseCache.put(w.baseId, base);
        }
        return base;
    }

    private class WeightAdapter extends ArrayAdapter<Word> {
        WeightAdapter() {
            super(WeightActivity.this, 0);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            ViewHolder h;
            if (v == null) {
                v = LayoutInflater.from(getContext()).inflate(R.layout.item_word, parent, false);
                h = new ViewHolder(v);
                v.setTag(h);
            } else {
                h = (ViewHolder) v.getTag();
            }
            Word w = getItem(position);
            h.name.setText(w.word);
            String phonetic = w.phonetic == null ? "" : w.phonetic.trim();
            if (!Prefs.showPhonetic(WeightActivity.this) || phonetic.isEmpty()) {
                h.phonetic.setVisibility(View.GONE);
            } else {
                h.phonetic.setVisibility(View.VISIBLE);
                h.phonetic.setText(phonetic);
            }
            h.weight.setText(String.format(Locale.getDefault(), "权重 %.3f", w.weight));
            StringBuilder info = new StringBuilder();
            Word base = baseOf(w);
            if (base != null) info.append("原形：").append(base.word).append("   ");
            if (Prefs.showMeaning(WeightActivity.this)) {
                info.append(w.meaningDisplay());
                h.meaning.setVisibility(View.VISIBLE);
            } else {
                h.meaning.setVisibility(View.GONE);
            }
            h.meaning.setText(info.toString());

            CharSequence example = Prefs.showExample(WeightActivity.this) ? exampleText(w) : null;
            if (example == null) {
                h.example.setVisibility(View.GONE);
            } else {
                h.example.setVisibility(View.VISIBLE);
                h.example.setText(example);
            }

            CharSequence wrongText = Prefs.showOnceWrong(getContext()) ? WordDisplay.wrong(w) : null;
            if (wrongText == null) {
                h.wrong.setVisibility(View.GONE);
            } else {
                h.wrong.setVisibility(View.VISIBLE);
                h.wrong.setText(wrongText);
            }
            h.edit.setOnClickListener(x -> WordDialog.showEdit(WeightActivity.this, db, w,
                    saved -> reload()));
            ViewUtil.scaleAll(v, getContext());
            return v;
        }
    }

    private static class ViewHolder {
        TextView name, phonetic, weight, meaning, example, wrong;
        ImageButton edit;

        ViewHolder(View v) {
            name = v.findViewById(R.id.itemWordName);
            phonetic = v.findViewById(R.id.itemWordPhonetic);
            weight = v.findViewById(R.id.itemWordWeight);
            meaning = v.findViewById(R.id.itemWordMeaning);
            example = v.findViewById(R.id.itemWordExample);
            wrong = v.findViewById(R.id.itemWordWrong);
            edit = v.findViewById(R.id.itemWordEdit);
        }
    }
}


