package com.swiftwords.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 判题用的“相似即正确”匹配。
 *
 * 这里的中文近义词表只参与判题，不会出现在“正确翻译”下方，避免误导。
 * 匹配顺序：完全相同 -> 包含关系 -> 近义词组 -> 较长短语的字符重叠。
 */
public final class AnswerMatcher {

    private AnswerMatcher() {
    }

    /** 常见近义/同义释义组。只放语义足够接近、不会明显误判的词。 */
    private static final String[][] GROUPS = {
            {"雕塑", "雕像", "塑像"},
            {"电脑", "计算机"},
            {"出租车", "的士", "计程车"},
            {"公共汽车", "公交车", "巴士"},
            {"自行车", "单车"},
            {"超市", "超级市场"},
            {"商店", "店铺"},
            {"公司", "企业"},
            {"大学", "高校"},
            {"电影院", "影院"},
            {"饭店", "餐厅"},
            {"宾馆", "酒店"},
            {"火车", "列车"},
            {"船", "船舶"},
            {"道路", "马路", "街道", "公路"},
            {"美丽", "漂亮", "好看", "优美"},
            {"高兴", "开心", "快乐", "愉快"},
            {"生气", "愤怒", "恼怒"},
            {"害怕", "恐惧", "可怕"},
            {"迅速", "快速", "飞快"},
            {"安静", "寂静", "宁静"},
            {"巨大", "庞大", "宏大"},
            {"微小", "细小"},
            {"聪明", "机智", "伶俐"},
            {"愚蠢", "笨", "愚笨"},
            {"困难", "艰难", "艰辛"},
            {"容易", "简单", "简易"},
            {"开始", "开端", "起初"},
            {"结束", "末尾", "终止", "结尾"},
            {"购买", "买", "采购"},
            {"观看", "看", "观赏"},
            {"帮助", "协助", "帮忙", "援助"},
            {"允许", "准许", "许可"},
            {"拒绝", "回绝", "谢绝"},
            {"建议", "提议", "倡议"},
            {"选择", "挑选", "抉择"},
            {"改变", "变化", "更改", "变更"},
            {"保持", "维持", "保留"},
            {"增加", "增长", "增添", "增多"},
            {"减少", "降低", "削减", "减弱"},
            {"提高", "提升"},
            {"发现", "发觉", "察觉"},
            {"创造", "发明", "创作"},
            {"建造", "建立", "建设", "修建"},
            {"破坏", "毁坏", "损坏"},
            {"保护", "保卫", "维护"},
            {"攻击", "袭击", "进攻"},
            {"赢得", "获得", "取得"},
            {"失去", "丧失"},
            {"记得", "记住"},
            {"忘记", "遗忘"},
            {"理解", "明白", "懂得", "领会"},
            {"认为", "以为", "觉得"},
            {"希望", "期望", "盼望"},
            {"担心", "忧虑", "担忧"},
            {"惊讶", "惊奇", "诧异"},
            {"满意", "满足"},
            {"失望", "沮丧", "灰心"},
            {"尴尬", "难堪"},
            {"骄傲", "自豪"},
            {"谦虚", "谦逊"},
            {"勇敢", "大胆", "英勇"},
            {"诚实", "老实", "真诚"},
            {"善良", "和善", "仁慈"},
            {"友好", "友善", "亲切"},
            {"热情", "热心", "热忱"},
            {"冷漠", "冷淡"},
            {"重要", "重大", "要紧"},
            {"必要", "必需", "必不可少"},
            {"明显", "显著", "显然"},
            {"可能", "也许", "或许"},
            {"经常", "常常", "时常"},
            {"立即", "马上", "立刻"},
            {"最终", "最后", "终于"},
            {"职业", "工作", "行业"},
            {"观点", "看法", "见解"},
            {"方法", "办法", "方式", "手段"},
            {"目的", "目标", "意图"},
            {"结果", "后果", "成果"},
            {"原因", "理由", "缘故"},
            {"问题", "难题", "疑问"},
            {"答案", "回答", "解答"},
            {"礼物", "礼品"},
            {"旅行", "旅游", "行程"},
            {"假期", "假日", "休假"},
            {"食物", "食品"},
            {"衣服", "服装", "衣物"},
            {"房屋", "房子", "住宅"},
            {"汽车", "车辆", "轿车"},
            {"疾病", "病", "病症"},
            {"医生", "医师", "大夫"},
            {"老师", "教师", "教员"},
            {"朋友", "友人", "伙伴"},
            {"敌人", "仇敌"},
            {"家庭", "家人", "亲属"},
            {"世界", "全球"},
            {"国家", "国度"},
            {"政府", "当局", "官方"},
            {"法律", "法规", "法令"},
            {"责任", "职责", "义务"},
            {"自由", "自主"},
            {"和平", "太平"},
            {"战争", "战斗", "战役"},
            {"文化", "文明"},
            {"教育", "培养", "教导"},
            {"科学", "科技"},
            {"艺术", "美术"},
            {"文学", "文学作品"},
            {"语言", "言语"},
            {"故事", "传说"},
            {"电影", "影片"},
            {"照片", "相片", "图片"},
            {"颜色", "色彩"},
            {"声音", "声响"},
            {"味道", "滋味", "气味"},
            {"天气", "气候"},
            {"时间", "时刻", "时候"},
            {"价格", "价钱", "费用"},
            {"价值", "意义"},
            {"能力", "才能", "本领"},
            {"知识", "学问"},
            {"经验", "经历"},
            {"机会", "机遇", "时机"},
            {"危险", "风险"},
            {"安全", "平安"},
            {"健康", "健壮"},
            {"疲劳", "疲倦", "累"},
            {"兴奋", "激动"},
            {"紧张", "焦虑"},
            {"自信", "有信心"},
            {"耐心", "耐性"},
            {"礼貌", "礼节"},
            {"习惯", "习俗"},
            {"传统", "惯例"},
            {"庆祝", "庆贺"},
            {"参加", "参与"},
            {"举办", "举行"},
            {"接受", "接收"},
            {"同意", "赞成", "赞同"},
            {"反对", "不赞成"},
            {"支持", "拥护"},
            {"批评", "指责", "批判"},
            {"表扬", "赞扬", "赞美"},
            {"感谢", "感激", "致谢"},
            {"道歉", "致歉"},
            {"原谅", "宽恕"},
            {"承诺", "许诺", "答应"},
            {"决定", "决心", "决意"},
            {"计划", "打算", "规划"},
            {"准备", "预备"},
            {"完成", "完毕"},
            {"继续", "持续", "延续"},
            {"停止", "终止", "停下"},
            {"等待", "等候"},
            {"出发", "动身"},
            {"到达", "抵达"},
            {"返回", "回来"},
            {"离开", "离去"},
            {"上升", "升起", "上涨"},
            {"下降", "落下"},
            {"包括", "包含", "涵盖"},
            {"代替", "替代", "取代"},
            {"比较", "对比"},
            {"区别", "差别", "差异"},
            {"相似", "类似", "相像"},
            {"特别", "特殊", "格外"},
            {"普通", "一般", "平常"},
            {"全部", "所有", "整个"},
            {"许多", "很多", "大量"},
            {"足够", "充足", "充分"},
            {"缺乏", "缺少", "不足"},
            {"丰富", "富饶"},
            {"贫穷", "贫困"},
            {"富有", "富裕"},
            {"干净", "清洁"},
            {"脏", "肮脏"},
            {"明亮", "光亮"},
            {"黑暗", "昏暗"},
            {"热", "炎热"},
            {"冷", "寒冷"},
            {"温暖", "暖和"},
            {"凉爽", "凉快"},
            {"潮湿", "湿润"},
            {"干燥", "干"},
            {"坚硬", "坚固"},
            {"柔软", "软"},
            {"宽阔", "宽广"},
            {"狭窄", "窄"},
            {"正确", "对"},
            {"错误", "错"},
            {"真实", "真"},
            {"虚假", "假"}
    };

    private static final Map<String, Integer> GROUP_OF = new HashMap<>();

    static {
        for (int i = 0; i < GROUPS.length; i++) {
            for (String word : GROUPS[i]) {
                String key = normalize(word);
                if (!key.isEmpty() && !GROUP_OF.containsKey(key)) GROUP_OF.put(key, i);
            }
        }
    }

    /** 返回某个中文释义对应的高质量近义词，用于词库展示与判题。 */
    public static List<String> synonymsFor(String meaning) {
        List<String> out = new ArrayList<>();
        String key = normalize(meaning);
        Integer idx = GROUP_OF.get(key);
        if (idx == null) return out;
        for (String s : GROUPS[idx]) {
            if (!normalize(s).equals(key)) out.add(s);
        }
        return out;
    }

    public static boolean matches(String input, List<String> correctMeanings) {
        String answer = normalize(input);
        if (answer.isEmpty() || correctMeanings == null) return false;
        for (String meaning : correctMeanings) {
            if (answer.equals(normalize(meaning))) return true;
        }
        for (String meaning : correctMeanings) {
            if (similar(answer, normalize(meaning))) return true;
        }
        return false;
    }

    private static boolean similar(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;

        // “高兴”与“高兴的”、“环境”与“环境保护”这类包含关系
        if (a.length() >= 2 && b.length() >= 2 && (a.contains(b) || b.contains(a))) {
            String longer = a.length() >= b.length() ? a : b;
            String shorter = a.length() >= b.length() ? b : a;
            if (negatedContainment(longer, shorter)) return false;
            return true;
        }

        // 常见近义词组
        Integer groupA = GROUP_OF.get(a);
        Integer groupB = GROUP_OF.get(b);
        if (groupA != null && groupA.equals(groupB)) return true;

        // 较长的短语允许部分重叠，避免“令人激动的”与“激动的”误判
        if (a.length() >= 4 && b.length() >= 4) {
            int lcs = lcs(a, b);
            int shorter = Math.min(a.length(), b.length());
            // 收紧到 80% 重叠，避免“环境保护”这类长词被短词片段误判
            if (lcs >= 4 && lcs * 10 >= shorter * 8) return true;
        }
        return false;
    }

    /** 防止“不感兴趣”把“兴趣”判对：长词以否定字开头时，不能因为包含短词就判对。 */
    private static boolean negatedContainment(String longer, String shorter) {
        if (longer.length() <= shorter.length()) return false;
        char first = longer.charAt(0);
        return "不没未无别勿".indexOf(first) >= 0 && shorter.charAt(0) != first;
    }

    private static int lcs(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                if (a.charAt(i - 1) == b.charAt(j - 1)) cur[j] = prev[j - 1] + 1;
                else cur[j] = Math.max(prev[j], cur[j - 1]);
            }
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
            for (int j = 0; j < cur.length; j++) cur[j] = 0;
        }
        return prev[b.length()];
    }

    public static String normalize(CharSequence input) {
        if (input == null) return "";
        String s = input.toString();
        s = s.replaceAll("[（(][^）)]*[）)]", "");
        s = s.replace("…", "").replace(" ", "").replace("\u3000", "");
        s = s.replace("*", "").replace("_", "");
        s = s.replace("，", "").replace("。", "").replace("；", "").replace("、", "");
        s = s.replace("：", "").replace("！", "").replace("？", "");
        s = s.replace("“", "").replace("”", "").replace("\"", "");
        return s.trim();
    }
}
