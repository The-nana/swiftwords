package com.swiftwords.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;

/**
 * 统一的单词卡片展示逻辑：词库、历史记录、历史详情共用同一套显示项与样式。
 */
public final class WordDisplay {
    private WordDisplay() {
    }

    public static final String[] OPTIONS = {"音标", "翻译", "例句", "近义词", "反义词", "偏义", "曾错词"};

    public static boolean[] checked(Context c) {
        return new boolean[]{
                Prefs.showPhonetic(c),
                Prefs.showMeaning(c),
                Prefs.showExample(c),
                Prefs.showSynonyms(c),
                Prefs.showAntonyms(c),
                Prefs.showSupplements(c),
                Prefs.showOnceWrong(c)
        };
    }

    /** 显示项下拉弹窗；词库不含「曾错词」，历史记录含。 */
    public static void showOptions(Context c, boolean includeOnceWrong, Runnable onChanged) {
        final boolean[] state = checked(c);
        int len = includeOnceWrong ? OPTIONS.length : OPTIONS.length - 1;
        CharSequence[] labels = new CharSequence[len];
        System.arraycopy(OPTIONS, 0, labels, 0, len);
        new AlertDialog.Builder(c)
                .setTitle("显示项")
                .setMultiChoiceItems(labels, state,
                        (dialog, which, isChecked) -> state[which] = isChecked)
                .setPositiveButton("完成", (dialog, which) -> {
                    Prefs.setShowPhonetic(c, state[0]);
                    Prefs.setShowMeaning(c, state[1]);
                    Prefs.setShowExample(c, state[2]);
                    Prefs.setShowSynonyms(c, state[3]);
                    Prefs.setShowAntonyms(c, state[4]);
                    Prefs.setShowSupplements(c, state[5]);
                    if (includeOnceWrong) Prefs.setShowOnceWrong(c, state[6]);
                    if (onChanged != null) onChanged.run();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    public static void showOptions(Context c, Runnable onChanged) {
        showOptions(c, false, onChanged);
    }

    /** 历史主列表专用显示项：单词明细 / 翻译 / 曾错词 / 例句，独立于卡片内弹窗的记忆。 */
    public static void showHistoryMainOptions(final Context c, final Runnable onChanged) {
        final boolean[] state = new boolean[]{
                Prefs.histMainDetail(c),
                Prefs.histMainMeaning(c),
                Prefs.histMainWrong(c),
                Prefs.histMainExample(c)
        };
        new AlertDialog.Builder(c)
                .setTitle("历史显示项")
                .setMultiChoiceItems(new CharSequence[]{"单词明细", "翻译", "曾错词", "例句"}, state,
                        (dialog, which, isChecked) -> state[which] = isChecked)
                .setPositiveButton("完成", (dialog, which) -> {
                    Prefs.setHistMainDetail(c, state[0]);
                    Prefs.setHistMainMeaning(c, state[1]);
                    Prefs.setHistMainWrong(c, state[2]);
                    Prefs.setHistMainExample(c, state[3]);
                    if (onChanged != null) onChanged.run();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 历史主列表按钮文字：只列出已开启的项，避免长文案被截断。 */
    public static String historyDisplaySummary(Context c) {
        StringBuilder sb = new StringBuilder("显示项：");
        int n = 0;
        if (Prefs.histMainDetail(c)) { sb.append("明细"); n++; }
        if (Prefs.histMainMeaning(c)) { if (n++ > 0) sb.append(" / "); sb.append("翻译"); }
        if (Prefs.histMainWrong(c)) { if (n++ > 0) sb.append(" / "); sb.append("曾错词"); }
        if (Prefs.histMainExample(c)) { if (n++ > 0) sb.append(" / "); sb.append("例句"); }
        if (n == 0) sb.append("无");
        return sb.append("  ▾").toString();
    }

    /** 例句块：英文（斜体）+ 中文译文 + 近义词 + 反义词 + 偏义（虚线）。 */
    public static CharSequence example(Context c, Word w, Word base, boolean[] opt) {
        Word source = null;
        if (opt[2] || opt[3] || opt[4] || opt[5]) {
            if (w != null && w.hasExample()) source = w;
            else if (base != null && base.hasExample()) source = base;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        boolean hasExample = opt[2] && source != null;
        if (hasExample) {
            appendLabel(sb, source == w ? "例句：" : "原型例句：");
            int start = sb.length();
            sb.append(source.exampleSentence());
            sb.setSpan(new StyleSpan(Typeface.ITALIC), start, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            String cn = source.exampleTranslationText();
            if (!cn.isEmpty()) sb.append('\n').append(cn);
        }
        if (w != null) {
            if (opt[3]) {
                String syn = w.synonymLine();
                if (!syn.isEmpty()) appendLine(sb, hasExample, syn);
            }
            if (opt[4]) {
                String ant = w.antonymLine();
                if (!ant.isEmpty()) appendLine(sb, hasExample || sb.length() > 0, ant);
            }
            if (opt[5]) appendSupplement(sb, w, hasExample || sb.length() > 0);
        }
        return sb.length() == 0 ? null : sb;
    }

    /** 在解释器区域追加近义词/反义词/偏义；始终附加在正确翻译之后。 */
    public static void appendExtras(SpannableStringBuilder sb, Word w, boolean[] opt) {
        if (w == null) return;
        boolean any = sb.length() > 0;
        if (opt[3]) {
            String syn = w.synonymLine();
            if (!syn.isEmpty()) {
                appendLine(sb, any, syn);
                any = true;
            }
        }
        if (opt[4]) {
            String ant = w.antonymLine();
            if (!ant.isEmpty()) {
                appendLine(sb, any, ant);
                any = true;
            }
        }
        if (opt[5]) appendSupplement(sb, w, any);
    }

    /** 偏义行，带虚线下划线；虚线范围按最终拼接后的绝对偏移计算。 */
    public static void appendSupplement(SpannableStringBuilder sb, Word w, boolean newLine) {
        Word.SupplementText sup = w.supplementSpan();
        if (sup == null || !sup.hasSpan()) return;
        int base = sb.length();
        if (newLine && base > 0) sb.append('\n');
        base = sb.length();
        int from = base + sup.spanStart;
        int to = base + sup.spanEnd;
        sb.append(sup.text);
        sb.setSpan(new DashedUnderlineSpan(from, to), from, to,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** 曾填错的词，错误输入加删除线。 */
    public static CharSequence wrong(Word w) {
        if (w == null || w.wrongInputs == null || w.wrongInputs.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("曾填错：");
        for (String s : w.wrongInputs) sb.append(s).append("  ");
        SpannableString sp = new SpannableString(sb.toString());
        int start = 4;
        for (String s : w.wrongInputs) {
            sp.setSpan(new StrikethroughSpan(), start, start + s.length(), 0);
            start += s.length() + 2;
        }
        return sp;
    }

    private static void appendLine(SpannableStringBuilder sb, boolean newLine, String text) {
        if (newLine && sb.length() > 0) sb.append('\n');
        sb.append(text);
    }

    private static void appendLabel(SpannableStringBuilder sb, String label) {
        int start = sb.length();
        sb.append(label);
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
