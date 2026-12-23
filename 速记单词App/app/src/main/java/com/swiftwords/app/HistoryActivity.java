package com.swiftwords.app;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

public class HistoryActivity extends BaseActivity {
    /** 经典艾宾浩斯复习间隔：今天往前推 1、2、4、7、15、30 天。 */
    private static final int[] EBBINGHAUS = {1, 2, 4, 7, 15, 30};

    private Db db;
    private final List<Db.HistoryRecord> all = new ArrayList<>();
    private final List<Db.HistoryRecord> records = new ArrayList<>();
    private final List<Object> entries = new ArrayList<>();
    private HistoryAdapter adapter;

    private TextView countLabel, daysLabel, reviewLink;
    private Spinner filter;
    private Button historyDisplayButton;
    private boolean reviewMode;
    private long customStart = 0;
    private long customEnd = Long.MAX_VALUE;
    private boolean suppressDatePicker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_history);
        db = Db.get(this);
        db.ensureSeeded();

        ListView list = findViewById(R.id.lstHistory);
        countLabel = findViewById(R.id.txtHistoryCount);
        daysLabel = findViewById(R.id.txtPracticeDays);
        reviewLink = findViewById(R.id.txtReviewLink);
        filter = findViewById(R.id.spnHistoryFilter);

        adapter = new HistoryAdapter();
        list.setAdapter(adapter);

        ArrayAdapter<String> filterAdapter = new ArrayAdapter<>(this, R.layout.dropdown_item,
                new String[]{"全部", "今天", "近 7 天", "近 30 天", "自定义区间"});
        filter.setAdapter(filterAdapter);
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View v, int pos, long id) {
                if (suppressDatePicker) return;
                if (pos == 4) pickCustomRange();
                else refresh();
            }

            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // 顶部卡：左侧练习天数，右侧「今日复习」。切换到今日复习时用蓝色系与「测试历史」区分。
        View reviewCard = findViewById(R.id.reviewCard);
        TextView titleView = findViewById(R.id.txtHistoryTitle);
        reviewCard.setOnClickListener(v -> {
            reviewMode = !reviewMode;
            if (reviewMode) buildReviewEntries();
            else refresh();
            reviewLink.setText(reviewMode ? "返回历史 ▸" : "今日复习 ▸");
            countLabel.setText(reviewMode ? "今日应复习的几个日期" : "共 " + records.size() + " 条");
            titleView.setText(reviewMode ? "今日复习 · 艾宾浩斯" : "测试历史");
            titleView.setTextColor(reviewMode ? 0xFF1B4F72 : ViewUtil.resolveColor(this, R.attr.textColorCustom));
            reviewCard.setBackgroundResource(reviewMode
                    ? R.drawable.review_tip_review_bg : R.drawable.review_tip_bg);
            daysLabel.setTextColor(reviewMode ? 0xFF1B4F72 : 0xFF7A4B00);
            reviewLink.setTextColor(reviewMode ? 0xFF1B4F72 : 0xFF7A4B00);
            adapter.notifyDataSetChanged();
        });

        historyDisplayButton = findViewById(R.id.btnHistoryDisplay);
        updateHistoryDisplayLabel();
        historyDisplayButton.setOnClickListener(v -> WordDisplay.showHistoryMainOptions(this, () -> {
            updateHistoryDisplayLabel();
            adapter.notifyDataSetChanged();
        }));

        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateHistoryDisplayLabel();
        refresh();
    }

    private void updateHistoryDisplayLabel() {
        if (historyDisplayButton != null) {
            historyDisplayButton.setText(WordDisplay.historyDisplaySummary(this));
        }
    }

    private void pickCustomRange() {
        Calendar cal = Calendar.getInstance();
        DatePickerDialog startDialog = new DatePickerDialog(this, (view, y, m, d) -> {
            Calendar c = Calendar.getInstance();
            c.set(y, m, d, 0, 0, 0);
            customStart = c.getTimeInMillis();
            Calendar now = Calendar.getInstance();
            new DatePickerDialog(this, (v2, y2, m2, d2) -> {
                Calendar c2 = Calendar.getInstance();
                c2.set(y2, m2, d2, 23, 59, 59);
                customEnd = c2.getTimeInMillis();
                refresh();
            }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
        startDialog.setTitle("选择开始日期");
        startDialog.setOnCancelListener(d -> {
            suppressDatePicker = true;
            filter.setSelection(0, false);
            suppressDatePicker = false;
            refresh();
        });
        startDialog.show();
    }

    private static String dayKey(String ts, SimpleDateFormat fmt) {
        if (ts == null) return "";
        try {
            Date d = fmt.parse(ts);
            return d == null ? "" : fmt.format(d);
        } catch (Exception e) {
            return "";
        }
    }

    /** 练习天数：有测试记录的日期数；没测的日期不计数，也不要求连续。 */
    private void updateDaysLabel() {
        SimpleDateFormat keyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        LinkedHashSet<String> days = new LinkedHashSet<>();
        for (Db.HistoryRecord h : all) {
            String key = dayKey(h.ts, keyFmt);
            if (!key.isEmpty()) days.add(key);
        }
        daysLabel.setText(days.isEmpty() ? "还没有练习记录" : "已经练习 " + days.size() + " 天");
    }

    private void refresh() {
        all.clear();
        all.addAll(db.history());
        updateDaysLabel();
        if (reviewMode) {
            buildReviewEntries();
            return;
        }
        int pos = filter.getSelectedItemPosition();
        if (pos < 0) pos = 0;
        long start;
        long end = Long.MAX_VALUE;
        if (pos == 0) {
            start = 0;
        } else if (pos == 4) {
            start = customStart;
            end = customEnd;
        } else {
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (pos == 2) c.add(Calendar.DAY_OF_MONTH, -6);
            else if (pos == 3) c.add(Calendar.DAY_OF_MONTH, -29);
            start = c.getTimeInMillis();
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        records.clear();
        for (Db.HistoryRecord h : all) {
            try {
                Date date = fmt.parse(h.ts);
                long t = date == null ? 0 : date.getTime();
                if (t >= start && t <= end) records.add(h);
            } catch (Exception ignored) {
                records.add(h);
            }
        }
        Collections.sort(records, (a, b) -> {
            try {
                return fmt.parse(b.ts).compareTo(fmt.parse(a.ts));
            } catch (Exception e) {
                return 0;
            }
        });
        buildHistoryEntries();
        countLabel.setText("共 " + records.size() + " 条");
        adapter.notifyDataSetChanged();
    }

    private void buildHistoryEntries() {
        entries.clear();
        SimpleDateFormat keyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        SimpleDateFormat dayFmt = new SimpleDateFormat("MM月dd日", Locale.getDefault());
        SimpleDateFormat weekFmt = new SimpleDateFormat("EEEE", Locale.getDefault());
        String todayKey = keyFmt.format(new Date());
        Calendar y = Calendar.getInstance();
        y.add(Calendar.DAY_OF_MONTH, -1);
        String yesterdayKey = keyFmt.format(y.getTime());
        Header current = null;
        for (Db.HistoryRecord h : records) {
            String key = dayKey(h.ts, keyFmt);
            if (current == null || !current.key.equals(key)) {
                String label = "未知日期";
                try {
                    Date date = keyFmt.parse(key);
                    if (date != null) {
                        String week = weekFmt.format(date);
                        if (key.equals(todayKey)) label = "今天 | " + week;
                        else if (key.equals(yesterdayKey)) label = "昨天 | " + week;
                        else label = dayFmt.format(date) + " | " + week;
                    }
                } catch (Exception ignored) {
                }
                current = new Header(key, label);
                entries.add(current);
            }
            current.records.add(h);
            entries.add(h);
        }
    }

    /** 今日复习：按 1/2/4/7/15/30 天往前找历史记录，按日期倒序（最近的在前）排列。 */
    private void buildReviewEntries() {
        entries.clear();
        SimpleDateFormat keyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        SimpleDateFormat dayFmt = new SimpleDateFormat("M月d日", Locale.getDefault());
        for (int days : EBBINGHAUS) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_MONTH, -days);
            String key = keyFmt.format(c.getTime());
            Header header = new Header(key, dayFmt.format(c.getTime()));
            for (Db.HistoryRecord h : all) {
                // 今日复习只看正式测试记录，重测记录不展示也不可跳转。
                if ("R".equals(h.mode) || "RR".equals(h.mode)) continue;
                if (key.equals(dayKey(h.ts, keyFmt))) header.records.add(h);
            }
            Collections.sort(header.records, (a, b) -> b.ts.compareTo(a.ts));
            entries.add(header);
            if (header.records.isEmpty()) {
                entries.add(new Empty("当日无记录"));
            } else {
                for (Db.HistoryRecord h : header.records) entries.add(h);
            }
        }
    }

    private static class Header {
        final String key;
        final String label;
        final List<Db.HistoryRecord> records = new ArrayList<>();

        Header(String key, String label) {
            this.key = key;
            this.label = label;
        }
    }

    private static class Empty {
        final String text;

        Empty(String text) {
            this.text = text;
        }
    }

    private static class Detail {
        final List<String> correct = new ArrayList<>();
        final List<String> wrong = new ArrayList<>();
        final List<String> skipped = new ArrayList<>();
        final LinkedHashSet<String> words = new LinkedHashSet<>();
    }

    private static Detail parseDetail(String detail) {
        Detail d = new Detail();
        if (detail == null) return d;
        for (String line : detail.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String word;
            int err = t.lastIndexOf(" 错误：");
            if (err > 0) {
                word = t.substring(0, err).trim();
                String input = t.substring(err + 4).trim();
                d.words.add(word);
                d.wrong.add(word + "（填错：" + input + "）");
            } else if (t.endsWith(" 正确")) {
                word = t.substring(0, t.length() - 3).trim();
                d.words.add(word);
                d.correct.add(word);
            } else if (t.endsWith(" 不会")) {
                word = t.substring(0, t.length() - 3).trim();
                d.words.add(word);
                d.skipped.add(word);
            }
        }
        return d;
    }

    /** 重测：直接进答题页，题目就是这批词，全部测试，不计权重。 */
    private void retestWords(LinkedHashSet<String> words) {
        if (words == null || words.isEmpty()) {
            Toast.makeText(this, "这一项没有可重测的单词", Toast.LENGTH_SHORT).show();
            return;
        }
        QuizSession.clear(this);
        Intent i = new Intent(this, QuizActivity.class);
        i.putExtra("sessionId", java.util.UUID.randomUUID().toString());
        i.putExtra("mode", "H");
        i.putExtra("retest", true);
        i.putExtra("poolWords", words.toArray(new String[0]));
        startActivity(i);
    }

    private void retestHeader(Header header) {
        LinkedHashSet<String> words = new LinkedHashSet<>();
        for (Db.HistoryRecord h : header.records) words.addAll(parseDetail(h.detail).words);
        retestWords(words);
    }

    /** 点击卡片：展示这一轮抽到的全部单词，词库样式，带显示项与结果类型下拉。 */
    private void showRoundWords(Db.HistoryRecord h) {
        Detail d = parseDetail(h.detail);
        View rv = getLayoutInflater().inflate(R.layout.dialog_round_words, null);
        ((TextView) rv.findViewById(R.id.txtRoundTitle)).setText("本轮单词（" + d.words.size() + "）");
        Spinner typeSpinner = rv.findViewById(R.id.spnRoundType);
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(this, R.layout.dropdown_item,
                new String[]{"全部单词", "正确", "错误", "不会", "曾错词"});
        typeSpinner.setAdapter(typeAdapter);
        ListView list = rv.findViewById(R.id.lstRoundWords);
        RoundWordAdapter roundAdapter = new RoundWordAdapter(d);
        list.setAdapter(roundAdapter);
        typeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View v, int pos, long id) {
                roundAdapter.setFilter(pos);
            }

            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        rv.findViewById(R.id.btnRoundDisplay).setOnClickListener(v ->
                WordDisplay.showOptions(this, true, () -> roundAdapter.notifyDataSetChanged()));
        ViewUtil.scaleAll(rv, this);
        rv.findViewById(R.id.btnRoundRetest).setOnClickListener(x -> retestWords(d.words));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(rv)
                .create();
        // 长释义需要足够宽度。放在 show 之前设定，避免列表首帧按默认宽度绘制导致卡片忽宽忽窄。
        android.view.Window win = dialog.getWindow();
        if (win != null) {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            win.setLayout((int) (dm.widthPixels * 0.95f), (int) (dm.heightPixels * 0.88f));
        }
        dialog.show();
        rv.findViewById(R.id.btnRoundClose).setOnClickListener(x -> dialog.dismiss());
    }

    private class RoundWordAdapter extends BaseAdapter {
        private final Detail detail;
        private final List<Word> data = new ArrayList<>();
        private final List<String> marks = new ArrayList<>();
        private int filter;

        RoundWordAdapter(Detail detail) {
            this.detail = detail;
            setFilter(0);
        }

        void setFilter(int f) {
            filter = f;
            data.clear();
            marks.clear();
            LinkedHashSet<String> pick = new LinkedHashSet<>();
            if (filter == 0) pick.addAll(detail.words);
            else if (filter == 1) pick.addAll(detail.correct);
            else if (filter == 2) {
                for (String s : detail.wrong) pick.add(s.split("（")[0]);
            } else if (filter == 3) pick.addAll(detail.skipped);
            else {
                for (String s : detail.wrong) pick.add(s.split("（")[0]);
            }
            for (String name : pick) {
                Word w = db.findWordByWord(name);
                if (w == null) continue;
                data.add(w);
                marks.add(detail.correct.contains(name) ? "✓"
                        : (detail.skipped.contains(name) ? "—" : "✗"));
            }
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return data.size();
        }

        @Override
        public Object getItem(int position) {
            return data.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = getLayoutInflater().inflate(R.layout.item_round_word, parent, false);
            Word w = data.get(position);
            boolean[] opt = WordDisplay.checked(HistoryActivity.this);
            ((TextView) v.findViewById(R.id.itemRwName)).setText(w.word);
            // 结果标记独立成右对齐列，不跟单词拼接，避免不同词长导致标记位置错乱。
            TextView mark = v.findViewById(R.id.itemRwMark);
            String mk = marks.get(position);
            mark.setText(mk);
            mark.setTextColor("✓".equals(mk) ? ViewUtil.resolveColor(HistoryActivity.this, R.attr.okColor)
                    : ("✗".equals(mk) ? ViewUtil.resolveColor(HistoryActivity.this, R.attr.dangerColor)
                    : ViewUtil.resolveColor(HistoryActivity.this, R.attr.textSubColor)));
            TextView phonetic = v.findViewById(R.id.itemRwPhonetic);
            String ph = w.phonetic == null ? "" : w.phonetic.trim();
            if (!opt[0] || ph.isEmpty()) phonetic.setVisibility(View.GONE);
            else {
                phonetic.setVisibility(View.VISIBLE);
                phonetic.setText(ph);
            }
            TextView meaning = v.findViewById(R.id.itemRwMeaning);
            if (opt[1]) {
                meaning.setVisibility(View.VISIBLE);
                meaning.setText(w.meaningDisplay());
            } else meaning.setVisibility(View.GONE);
            TextView example = v.findViewById(R.id.itemRwExample);
            CharSequence ex = WordDisplay.example(HistoryActivity.this, w, null, opt);
            if (ex == null) example.setVisibility(View.GONE);
            else {
                example.setVisibility(View.VISIBLE);
                example.setText(ex);
            }
            TextView wrong = v.findViewById(R.id.itemRwWrong);
            CharSequence wr = opt[6] ? WordDisplay.wrong(w) : null;
            if (wr == null) wrong.setVisibility(View.GONE);
            else {
                wrong.setVisibility(View.VISIBLE);
                wrong.setText(wr);
            }
            ViewUtil.scaleAll(v, HistoryActivity.this);
            return v;
        }
    }

    private class HistoryAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return entries.size();
        }

        @Override
        public Object getItem(int position) {
            return entries.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 3;
        }

        @Override
        public int getItemViewType(int position) {
            Object item = entries.get(position);
            if (item instanceof Header) return 0;
            if (item instanceof Empty) return 2;
            return 1;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Object item = entries.get(position);
            int type = getItemViewType(position);
            if (type == 0) {
                View v = getLayoutInflater().inflate(R.layout.item_history_header, parent, false);
                Header header = (Header) item;
                ((TextView) v.findViewById(R.id.itemHistoryDate)).setText(header.label);
                v.findViewById(R.id.itemHistoryTest).setOnClickListener(x -> retestHeader(header));
                ViewUtil.scaleAll(v, HistoryActivity.this);
                return v;
            }
            if (type == 2) {
                View v = getLayoutInflater().inflate(R.layout.item_history_empty, parent, false);
                ((TextView) v.findViewById(R.id.itemHistoryEmpty)).setText(((Empty) item).text);
                ViewUtil.scaleAll(v, HistoryActivity.this);
                return v;
            }
            View v = getLayoutInflater().inflate(R.layout.item_history_card, parent, false);
            Db.HistoryRecord h = (Db.HistoryRecord) item;
            bindRecordCard(v, h);
            return v;
        }
    }

    /** 记录卡片配色：鲜艳/柔和按类型淡色填充；简约黑白仅中断用淡红字。 */
    private void applyRecordCardTint(View v, Db.HistoryRecord h) {
        boolean simple = "simple".equals(Prefs.theme(this));
        TextView name = v.findViewById(R.id.itemCardName);
        TextView sub = v.findViewById(R.id.itemCardSub);
        int normalText = ViewUtil.resolveColor(this, R.attr.textColorCustom);
        int subText = ViewUtil.resolveColor(this, R.attr.textSubColor);
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setCornerRadius(10 * getResources().getDisplayMetrics().density);
        int stroke = ViewUtil.resolveColor(this, R.attr.lineColor);
        if (simple) {
            gd.setColor(0xFFFFFFFF);
            gd.setStroke(2, stroke);
            v.setBackground(gd);
            name.setTextColor(normalText);
            sub.setTextColor(subText);
            if (h.interrupted) name.setTextColor(0xFFC0392B);
            return;
        }
        int bg;
        if (h.interrupted) bg = 0xFFFDEDEC;      // 中断：淡红
        else if ("R".equals(h.mode) || "RR".equals(h.mode)) bg = 0xFFFFFFFF; // 重测：白
        else if ("A".equals(h.mode)) bg = 0xFFE9F4FD;   // 原形：淡蓝
        else if ("B".equals(h.mode)) bg = 0xFFFFF6E0;   // 变形：淡黄
        else if ("C".equals(h.mode)) bg = 0xFFE9F8EF;   // 中译英：淡绿
        else bg = 0xFFFFFFFF;
        gd.setColor(bg);
        // 细边框：比背景略深，卡片之间留一点空隙。
        int edge = h.interrupted ? 0xFFE7B7B2
                : ("R".equals(h.mode) || "RR".equals(h.mode)) ? 0xFFD8D8DC
                : ("A".equals(h.mode)) ? 0xFFBBD8EE
                : ("B".equals(h.mode)) ? 0xFFE8D9A8
                : 0xFFBEE3CD;
        gd.setStroke(2, edge);
        v.setBackground(gd);
        if (h.interrupted) name.setTextColor(0xFFC0392B);
        else name.setTextColor(normalText);
        sub.setTextColor(subText);
    }

    private void bindRecordCard(View v, Db.HistoryRecord h) {
        applyRecordCardTint(v, h);
        TextView name = v.findViewById(R.id.itemCardName);
        TextView sub = v.findViewById(R.id.itemCardSub);
        TextView stats = v.findViewById(R.id.itemCardStats);
        TextView preview = v.findViewById(R.id.itemCardPreview);
        TextView wrong = v.findViewById(R.id.itemCardWrong);
        TextView hint = v.findViewById(R.id.itemCardHint);

        name.setText(h.ts);
        String type = "A".equals(h.mode) ? "原形辨析"
                : ("B".equals(h.mode) ? "变形辨析"
                : ("C".equals(h.mode) ? "中译英"
                : ("R".equals(h.mode) ? "重测" : "历史重测")));
        sub.setText(type + (h.interrupted ? " · 已中断" : ""));
        stats.setText("正确 " + h.correct + " · 错误 " + h.wrong + " · 不会 " + h.skipped
                + " · 完成 " + h.total + " 题 · 用时 " + Prefs.formatSeconds(h.seconds));

        Detail d = parseDetail(h.detail);
        // 历史主列表使用独立显示项（与卡片内弹窗不互通）。
        boolean showDetail = Prefs.histMainDetail(this);
        boolean showMeaning = Prefs.histMainMeaning(this);
        boolean showExample = Prefs.histMainExample(this);
        boolean showWrong = Prefs.histMainWrong(this);
        if (!showDetail) {
            preview.setVisibility(View.GONE);
        } else {
            preview.setVisibility(View.VISIBLE);
            SpannableStringBuilder sb = new SpannableStringBuilder();
            int shown = 0;
            for (String wordName : d.words) {
                if (shown >= 3) break;
                Word w = db.findWordByWord(wordName);
                if (w == null) continue;
                if (sb.length() > 0) sb.append("\n");
                sb.append(w.word);
                if (showMeaning) sb.append("  ").append(w.meaningDisplay());
                if (showExample && w.hasExample()) {
                    sb.append("\n   例句：").append(w.exampleSentence());
                    String cn = w.exampleTranslationText();
                    if (!cn.isEmpty()) sb.append("\n   ").append(cn);
                }
                shown++;
            }
            if (d.words.size() > shown) sb.append("\n…点击查看全部 ")
                    .append(String.valueOf(d.words.size())).append(" 个单词");
            if (sb.length() == 0) sb.append("本轮没有单词明细");
            preview.setText(sb);
        }

        CharSequence wr = showWrong ? joinWrong(d.wrong) : null;
        if (wr == null) wrong.setVisibility(View.GONE);
        else {
            wrong.setVisibility(View.VISIBLE);
            wrong.setText(wr);
        }
        hint.setText("点击查看本轮全部单词  ▾");

        LinkedHashSet<String> words = d.words;
        v.findViewById(R.id.itemCardRetest).setOnClickListener(x -> retestWords(words));
        v.setOnClickListener(x -> showRoundWords(h));
        ViewUtil.scaleAll(v, this);
    }

    private static CharSequence joinWrong(List<String> wrong) {
        if (wrong.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("曾错词：");
        for (int i = 0; i < wrong.size(); i++) {
            if (i > 0) sb.append("、");
            sb.append(wrong.get(i));
        }
        return sb.toString();
    }
}
