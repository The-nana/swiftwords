package com.swiftwords.app;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Word {
    public String id;
    public String word;
    public String phonetic;
    public String baseId;
    public boolean isBase;
    public List<String> meanings = new ArrayList<>();
    public String meaningRaw;
    public String example;
    public String exampleTranslation;
    public String pos;
    public String source;
    public int day;
    public double weight = Db.BASE_WEIGHT;
    public List<String> wrongInputs = new ArrayList<>();
    public int cooldown = 0;
    /** 高质量近义词；为空时回退到 AnswerMatcher 的通用近义词组。 */
    public List<String> synonyms = new ArrayList<>();
    /** 同族相关词（英文词名），用于变形词卡片补充推荐衍生词。 */
    public List<String> related = new ArrayList<>();
    /** 反义词（中文），为空表示无反义词，显示层自动隐藏。 */
    public List<String> antonyms = new ArrayList<>();
    /** 补充的次要义项（偏义），显示时用虚线下划线标记，也纳入判题。 */
    public List<String> sup = new ArrayList<>();
    /** 是否为用户在原词库基础上修改或新增的条目。 */
    public boolean modified = false;
    /** 被用户删除的内置词：仅隐藏，可在设置里恢复；新增词删除则真正移除。 */
    public boolean hidden = false;

    public Word() {
    }

    public String baseWord(Db db) {
        if (baseId == null) return null;
        Word b = db.findWord(baseId);
        return b == null ? null : b.word;
    }

    /** 基础释义 + 词形补充释义，供判题使用。 */
    public List<String> allMeanings() {
        List<String> out = new ArrayList<>();
        if (meanings != null) out.addAll(meanings);
        for (String extra : Lexicon.extraMeanings(word)) {
            if (!out.contains(extra)) out.add(extra);
        }
        // 补充偏义也纳入判题
        if (sup != null) {
            for (String s : sup) {
                if (s != null && !s.trim().isEmpty() && !out.contains(s.trim())) out.add(s.trim());
            }
        }
        return out;
    }

    public String meaningText() {
        List<String> all = allMeanings();
        if (all.isEmpty()) {
            return meaningRaw == null ? "" : cleanDisplay(meaningRaw);
        }
        StringBuilder sb = new StringBuilder();
        List<String> seen = new ArrayList<>();
        for (String meaning : all) {
            String text = cleanDisplay(meaning);
            if (text.isEmpty() || seen.contains(text)) continue;
            seen.add(text);
            if (sb.length() > 0) sb.append("；");
            sb.append(text);
        }
        return sb.toString();
    }

    public boolean hasExample() {
        return example != null && !example.trim().isEmpty();
    }

    public String exampleSentence() {
        return hasExample() ? cleanDisplay(example) : "";
    }

    public String exampleTranslationText() {
        return exampleTranslation == null ? "" : cleanDisplay(exampleTranslation);
    }

    /** 词库来自 docx，例句里混入了 ** 粗体标记和多余空格，显示前统一清理。 */
    private static String cleanDisplay(String s) {
        String t = s.replace("**", "").replace("__", "").trim();
        t = t.replaceAll("\\s+", " ");
        t = t.replaceAll("\\s+([，。；：！？、）】》])", "$1");
        t = t.replaceAll("([（【《])\\s+", "$1");
        return t;
    }

    /** 英文例句 + 中文翻译，中间换行；没有例句时返回空串。 */
    public String exampleBlock() {
        if (!hasExample()) return "";
        StringBuilder sb = new StringBuilder(exampleSentence());
        String cn = exampleTranslationText();
        if (!cn.isEmpty()) sb.append('\n').append(cn);
        return sb.toString();
    }

    /** 词库近义词优先；没有数据时回退到 AnswerMatcher 的高质量近义词组。 */
    public List<String> allSynonyms() {
        List<String> out = new ArrayList<>();
        if (synonyms != null) {
            for (String s : synonyms) {
                if (s != null && !s.trim().isEmpty() && !out.contains(s.trim())) out.add(s.trim());
            }
        }
        if (out.isEmpty()) {
            for (String m : allMeanings()) {
                for (String s : AnswerMatcher.synonymsFor(m)) {
                    if (!s.trim().isEmpty() && !out.contains(s.trim())) out.add(s.trim());
                }
            }
        }
        return out;
    }

    /** 追加在例句后的近义词行；没有近义词时返回空串。 */
    public String synonymLine() {
        StringBuilder sb = new StringBuilder();
        for (String s : allSynonyms()) {
            if (sb.length() > 0) sb.append("、");
            sb.append(s.trim());
        }
        return sb.length() == 0 ? "" : "近义词：" + sb;
    }

    /** 反义词行；无反义词时返回空串。 */
    public String antonymLine() {
        if (antonyms == null || antonyms.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : antonyms) {
            if (s == null || s.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append("、");
            sb.append(s.trim());
        }
        return sb.length() == 0 ? "" : "反义词：" + sb;
    }

    /**
     * 补充偏义的展示文本（带虚线下划线标记）。
     * 显示形如「偏义：训练；学派」，并对「训练；学派」部分加虚线。
     * 通过 startSpan/length 供调用方在拼接多行时定位 span 的绝对偏移。
     */
    public static class SupplementText {
        public final CharSequence text;
        public final int spanStart;
        public final int spanEnd;

        SupplementText(CharSequence text, int spanStart, int spanEnd) {
            this.text = text;
            this.spanStart = spanStart;
            this.spanEnd = spanEnd;
        }

        public boolean hasSpan() {
            return spanEnd > spanStart;
        }
    }

    /** 生成补充偏义文本；无偏义时返回 null。虚线由 WordDisplay 在最终拼接时按绝对偏移绘制。 */
    public SupplementText supplementSpan() {
        if (sup == null || sup.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (String s : sup) {
            if (s == null || s.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append("；");
            sb.append(s.trim());
        }
        if (sb.length() == 0) return null;
        SpannableStringBuilder span = new SpannableStringBuilder();
        int labelStart = span.length();
        span.append("偏义：");
        span.setSpan(new StyleSpan(Typeface.BOLD), labelStart, span.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int bodyStart = span.length();
        span.append(sb);
        return new SupplementText(span, bodyStart, span.length());
    }

    /** 不带格式标记的偏义文本，供不支持 Spannable 的位置使用。 */
    public String supplementLine() {
        SupplementText t = supplementSpan();
        return t == null ? "" : t.text.toString();
    }

    private static final Pattern POS_PATTERN = Pattern.compile(
            "(?<![A-Za-z])(n|v|vt|vi|adj|adv|prep|conj|pron|art|num|int|phr|aux|abbr|det|excl)\\.\\s*",
            Pattern.CASE_INSENSITIVE);

    private transient String displayCache;

    public void invalidateDisplayCache() {
        displayCache = null;
    }

    /** 按词性分组换行展示中文释义，相同释义合并词性；词形补充释义追加在后。 */
    public String meaningDisplay() {
        if (displayCache != null) return displayCache;
        String raw = meaningRaw == null ? "" : cleanDisplay(meaningRaw);
        if (!containsCjk(raw)) {
            // 部分人工补充词条的 meaningRaw 只有词性（如 "v./adj."），正文在 meanings 里
            String body = meaningText();
            String prefix = raw.trim();
            displayCache = prefix.isEmpty() ? body : prefix + " " + body;
            return displayCache;
        }
        Matcher m = POS_PATTERN.matcher(raw);
        List<String> poss = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        List<Integer> ends = new ArrayList<>();
        while (m.find()) {
            poss.add(m.group(1).toLowerCase());
            starts.add(m.start());
            ends.add(m.end());
        }
        if (poss.isEmpty()) {
            displayCache = meaningText();
            return displayCache;
        }
        Map<String, List<String>> byText = new LinkedHashMap<>();
        for (int i = 0; i < poss.size(); i++) {
            int textStart = ends.get(i);
            int textEnd = (i + 1 < poss.size()) ? starts.get(i + 1) : raw.length();
            String seg = cleanSegment(raw.substring(textStart, textEnd));
            if (seg.isEmpty()) continue;
            List<String> labels = byText.get(seg);
            if (labels == null) {
                labels = new ArrayList<>();
                byText.put(seg, labels);
            }
            if (!labels.contains(poss.get(i))) labels.add(poss.get(i));
        }
        if (byText.isEmpty()) {
            displayCache = meaningText();
            return displayCache;
        }
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, List<String>> entry : byText.entrySet()) {
            if (out.length() > 0) out.append('\n');
            List<String> labels = entry.getValue();
            for (int i = 0; i < labels.size(); i++) {
                if (i > 0) out.append('/');
                out.append(labels.get(i)).append('.');
            }
            out.append(' ').append(entry.getKey());
        }
        appendExtras(out, byText.keySet());
        displayCache = out.toString();
        return displayCache;
    }

    private void appendExtras(StringBuilder out, Set<String> existing) {
        String extra = Lexicon.extraDisplay(word);
        if (extra == null) return;
        boolean missing = false;
        for (String body : Lexicon.extraMeanings(word)) {
            if (existing.contains(body)) continue;
            if (out.toString().contains(body)) continue;
            missing = true;
            break;
        }
        if (missing) {
            if (out.length() > 0) out.append('\n');
            out.append(extra);
        }
    }

    private static boolean containsCjk(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') return true;
        }
        return false;
    }

    private static String cleanSegment(String s) {
        if (s == null) return "";
        String t = s.replaceAll("[（(][^）)]*[）)]", "")
                .replaceAll("\\[[^\\]]*\\]", "")
                .replaceAll("/[^/]*/", "")
                .replaceAll("[A-Za-z0-9]+", "");
        String[] parts = t.split("[；;，,]");
        List<String> cleaned = new ArrayList<>();
        for (String p : parts) {
            String c = p.replaceAll("[《》〈〉【】\\[\\]（）()！!？?—\\-_+]", "")
                    .replace("…", "")
                    .replace("\u3000", " ")
                    .replace(" ", "")
                    .trim();
            if (c.length() > 0 && c.matches(".*[\\u4e00-\\u9fff].*") && !cleaned.contains(c)) {
                cleaned.add(c);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cleaned.size(); i++) {
            if (i > 0) sb.append("、");
            sb.append(cleaned.get(i));
        }
        return sb.toString();
    }
}
