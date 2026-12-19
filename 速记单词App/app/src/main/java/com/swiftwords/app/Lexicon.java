package com.swiftwords.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 词形相关的补充数据。
 *
 * 这里放两类东西：
 * 1. 自动生成的变形词缺少的“真实词义”（如 excited 的“感到激动的”、found 的“建立”），
 *    这些会在正确翻译里显示，因为它们是这个词本身的释义；
 * 2. docx 词条与“原型”之间的语义校验，用来剔除 apartment <- apart 这类只是词源相关、
 *    释义却完全对不上的错误原型关系。
 *
 * 注意：判题用的“相似答案”放在 AnswerMatcher，不要混进这里，避免显示在正确翻译下方。
 */
public final class Lexicon {

    private static final Map<String, String> EXTRA = new HashMap<>();

    private static void add(String word, String meanings) {
        EXTRA.put(word.toLowerCase(Locale.ROOT), meanings);
    }

    static {
        // -ed / -ing 分词形容词：补充自动生成时缺失的形容词义
        add("excited", "adj. 感到激动的；感到兴奋的");
        add("exciting", "adj. 令人激动的；令人兴奋的");
        add("tired", "adj. 疲倦的；累的");
        add("tiring", "adj. 令人疲倦的");
        add("surprised", "adj. 感到惊讶的");
        add("surprising", "adj. 令人惊讶的");
        add("encouraged", "adj. 受到鼓舞的");
        add("encouraging", "adj. 令人鼓舞的");
        add("confused", "adj. 感到困惑的");
        add("confusing", "adj. 令人困惑的");
        add("disappointed", "adj. 失望的");
        add("disappointing", "adj. 令人失望的");
        add("amazed", "adj. 感到惊奇的");
        add("amazing", "adj. 令人惊奇的");
        add("embarrassed", "adj. 感到尴尬的");
        add("embarrassing", "adj. 令人尴尬的");
        add("satisfied", "adj. 满意的");
        add("satisfying", "adj. 令人满意的");
        add("worried", "adj. 担心的");
        add("worrying", "adj. 令人担心的");
        add("annoyed", "adj. 恼怒的");
        add("annoying", "adj. 恼人的");
        add("frightened", "adj. 害怕的");
        add("frightening", "adj. 可怕的");
        add("developed", "adj. 发达的");
        add("developing", "adj. 发展中的");
        add("increased", "adj. 增加的");
        add("increasing", "adj. 不断增加的");
        add("limited", "adj. 有限的");
        add("located", "adj. 位于…的");
        add("related", "adj. 相关的");
        add("based", "adj. 以…为基础的");
        add("known", "adj. 著名的；已知的");
        add("married", "adj. 已婚的");
        add("engaged", "adj. 忙于…的；订婚的");
        add("prepared", "adj. 准备好的");
        add("required", "adj. 必需的");
        add("skilled", "adj. 熟练的");
        add("talented", "adj. 有天赋的");
        add("experienced", "adj. 有经验的");
        add("stuck", "adj. 卡住的；陷入的");

        // 过去式/过去分词与独立同形词重合时，补充独立词义
        // （found / shot / rose / ground / wound / bound / lay 在 docx 里已经是完整词条，不再重复添加）
        add("spoke", "n. 辐条");
        add("fell", "v. 砍伐");
        add("bore", "v. 使厌烦；n. 令人厌烦的人");
        add("left", "adj. 左边的；n. 左边");
        add("saw", "n. 锯；v. 锯");
        add("felt", "n. 毛毡");
    }

    private Lexicon() {
    }

    /** 补充释义的完整展示行，如 "adj. 感到激动的；感到兴奋的"。 */
    public static String extraDisplay(String word) {
        if (word == null) return null;
        return EXTRA.get(word.trim().toLowerCase(Locale.ROOT));
    }

    /** 补充释义里的中文部分，用于判题。 */
    public static List<String> extraMeanings(String word) {
        List<String> out = new ArrayList<>();
        String line = extraDisplay(word);
        if (line == null) return out;
        for (String part : line.split("；")) {
            String text = part.trim();
            int dot = text.indexOf(". ");
            if (dot >= 0) text = text.substring(dot + 2);
            else {
                int space = text.indexOf(' ');
                if (space >= 0) text = text.substring(space + 1);
            }
            text = text.trim();
            if (!text.isEmpty() && !out.contains(text)) out.add(text);
        }
        return out;
    }

    /** 少量需要强制修正的原型关系（按词形）。 */
    public static String baseOverride(String word) {
        if (word == null) return null;
        String w = word.trim().toLowerCase(Locale.ROOT);
        if ("friendly".equals(w) || "friendship".equals(w)) return "friend";
        return null;
    }

    /**
     * 明显错误、只是词形相似但中文释义完全对不上的原型关系。
     * 例如 apartment 并不是 apart 的变形，sweater 也不是 sweat 的变形。
     */
    private static final Set<String> BAD_BASE = new HashSet<>(java.util.Arrays.asList(
            "sweater", "apartment", "authority", "portable", "business", "customer",
            "baggage", "bandage", "clothes", "customs", "cheers", "drawer", "fasten",
            "besides", "property", "poster", "likely", "means", "news"
    ));

    public static boolean badBasePair(String word) {
        return word != null && BAD_BASE.contains(word.trim().toLowerCase(Locale.ROOT));
    }
}
