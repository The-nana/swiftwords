package com.swiftwords.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 中译英判题与展示用的英文同义词组。
 * 只收录语义足够接近、放在一起不会明显误判的词；没有收录的词不硬凑。
 */
public final class EnglishSynonyms {
    private EnglishSynonyms() {
    }

    private static final String[][] GROUPS = {
            {"choose", "select", "pick", "opt", "decide"},
            {"option", "choice", "selection", "alternative"},
            {"human", "person", "people", "mankind", "individual"},
            {"big", "large", "huge", "great", "enormous"},
            {"small", "little", "tiny", "minor"},
            {"good", "well", "fine", "nice", "excellent"},
            {"bad", "poor", "terrible", "awful"},
            {"happy", "glad", "pleased", "joyful", "cheerful"},
            {"sad", "unhappy", "sorrowful", "upset"},
            {"angry", "mad", "furious", "annoyed"},
            {"afraid", "scared", "frightened", "fearful"},
            {"quick", "fast", "rapid", "swift", "speedy"},
            {"slow", "sluggish", "gradual"},
            {"smart", "clever", "bright", "intelligent", "wise"},
            {"stupid", "foolish", "silly", "dumb"},
            {"difficult", "hard", "tough", "challenging"},
            {"easy", "simple", "effortless"},
            {"begin", "start", "commence", "launch"},
            {"end", "finish", "stop", "conclude", "terminate"},
            {"buy", "purchase", "get", "acquire"},
            {"see", "watch", "look", "view", "observe"},
            {"help", "assist", "aid", "support"},
            {"allow", "permit", "let", "enable"},
            {"refuse", "reject", "decline", "deny"},
            {"suggest", "propose", "advise", "recommend"},
            {"change", "alter", "modify", "vary", "shift"},
            {"keep", "retain", "preserve", "maintain", "hold"},
            {"increase", "grow", "rise", "boost", "raise"},
            {"decrease", "reduce", "lower", "fall", "drop"},
            {"improve", "enhance", "better", "upgrade"},
            {"find", "discover", "detect", "notice", "spot"},
            {"create", "make", "invent", "produce", "generate"},
            {"build", "construct", "make", "establish", "found"},
            {"destroy", "ruin", "damage", "demolish"},
            {"protect", "defend", "guard", "shelter"},
            {"attack", "assault", "strike", "invade"},
            {"win", "gain", "achieve", "obtain", "earn"},
            {"lose", "miss", "forfeit"},
            {"remember", "recall", "memorize", "recollect"},
            {"forget", "overlook", "ignore"},
            {"understand", "comprehend", "grasp", "realize", "know"},
            {"think", "believe", "consider", "suppose", "feel"},
            {"hope", "wish", "expect", "desire"},
            {"worry", "concern", "trouble", "bother"},
            {"surprise", "astonish", "amaze", "shock"},
            {"satisfy", "please", "content", "gratify"},
            {"disappoint", "frustrate", "discourage"},
            {"proud", "pleased", "honored"},
            {"brave", "courageous", "bold", "fearless"},
            {"honest", "truthful", "sincere", "frank"},
            {"kind", "nice", "friendly", "gentle", "considerate"},
            {"important", "significant", "critical", "vital", "essential"},
            {"necessary", "needed", "required", "essential"},
            {"obvious", "clear", "apparent", "evident"},
            {"possible", "likely", "probable", "maybe"},
            {"often", "frequently", "usually", "regularly"},
            {"immediately", "now", "at once", "instantly", "right away"},
            {"finally", "lastly", "eventually", "ultimately"},
            {"job", "work", "career", "occupation", "profession"},
            {"idea", "thought", "opinion", "view", "notion"},
            {"method", "way", "means", "approach", "manner"},
            {"goal", "aim", "purpose", "target", "objective"},
            {"result", "outcome", "effect", "consequence"},
            {"reason", "cause", "motive", "explanation"},
            {"problem", "issue", "trouble", "difficulty"},
            {"answer", "reply", "response", "solution"},
            {"gift", "present", "token"},
            {"travel", "journey", "trip", "tour"},
            {"holiday", "vacation", "break", "leave"},
            {"food", "meal", "dish", "cuisine"},
            {"clothes", "clothing", "garment", "dress"},
            {"house", "home", "residence", "building"},
            {"car", "vehicle", "automobile", "auto"},
            {"illness", "disease", "sickness", "condition"},
            {"doctor", "physician", "surgeon", "medic"},
            {"teacher", "instructor", "educator", "tutor"},
            {"friend", "companion", "pal", "mate"},
            {"enemy", "foe", "opponent", "rival"},
            {"family", "household", "relatives", "kin"},
            {"world", "earth", "globe", "planet"},
            {"country", "nation", "state", "land"},
            {"government", "authority", "administration", "officials"},
            {"law", "rule", "regulation", "act"},
            {"duty", "responsibility", "obligation", "task"},
            {"freedom", "liberty", "independence"},
            {"peace", "harmony", "calm"},
            {"war", "battle", "conflict", "fight"},
            {"culture", "civilization", "customs", "tradition"},
            {"education", "schooling", "training", "instruction"},
            {"science", "technology", "research"},
            {"art", "painting", "drawing", "creative"},
            {"language", "speech", "tongue", "dialect"},
            {"story", "tale", "narrative", "legend"},
            {"movie", "film", "cinema", "picture"},
            {"photo", "picture", "image", "snapshot"},
            {"color", "colour", "shade", "hue"},
            {"sound", "noise", "voice", "tone"},
            {"taste", "flavor", "flavour", "smell"},
            {"weather", "climate", "conditions"},
            {"time", "moment", "hour", "period"},
            {"price", "cost", "value", "rate", "fee"},
            {"ability", "capacity", "skill", "talent", "capability"},
            {"knowledge", "learning", "know-how", "expertise"},
            {"experience", "practice", "background"},
            {"chance", "opportunity", "possibility", "likelihood"},
            {"danger", "risk", "hazard", "peril"},
            {"safety", "security", "protection"},
            {"health", "fitness", "wellness", "condition"},
            {"tired", "weary", "exhausted", "sleepy"},
            {"excited", "thrilled", "enthusiastic", "eager"},
            {"nervous", "anxious", "tense", "worried"},
            {"confident", "assured", "certain", "sure"},
            {"patient", "tolerant", "enduring"},
            {"polite", "courteous", "respectful", "well-mannered"},
            {"habit", "custom", "practice", "routine"},
            {"tradition", "custom", "heritage", "convention"},
            {"celebrate", "commemorate", "observe", "mark"},
            {"join", "participate", "take part", "attend"},
            {"hold", "conduct", "organize", "host"},
            {"accept", "receive", "take", "admit"},
            {"agree", "consent", "approve", "support"},
            {"oppose", "resist", "object", "disagree"},
            {"support", "back", "champion", "advocate"},
            {"criticize", "blame", "condemn", "reproach"},
            {"praise", "compliment", "applaud", "commend"},
            {"thank", "appreciate", "be grateful"},
            {"apologize", "apologise", "say sorry", "regret"},
            {"forgive", "pardon", "excuse", "overlook"},
            {"promise", "pledge", "vow", "swear"},
            {"decide", "determine", "resolve", "conclude"},
            {"plan", "arrange", "scheme", "design"},
            {"prepare", "ready", "get ready", "arrange"},
            {"complete", "finish", "accomplish", "achieve"},
            {"continue", "proceed", "carry on", "persist"},
            {"wait", "await", "expect", "hold on"},
            {"depart", "leave", "set off", "go"},
            {"arrive", "reach", "get to", "come"},
            {"return", "go back", "come back", "restore"},
            {"rise", "increase", "climb", "go up"},
            {"include", "contain", "involve", "comprise", "cover"},
            {"replace", "substitute", "take the place of"},
            {"compare", "contrast", "check", "measure"},
            {"difference", "distinction", "discrepancy", "gap"},
            {"similar", "alike", "resembling", "comparable"},
            {"special", "particular", "specific", "exceptional"},
            {"normal", "common", "ordinary", "usual", "regular"},
            {"all", "entire", "whole", "complete", "every"},
            {"many", "numerous", "several", "a lot of", "lots of"},
            {"enough", "sufficient", "adequate", "plenty"},
            {"lack", "shortage", "deficiency", "want"},
            {"rich", "wealthy", "affluent", "abundant"},
            {"poor", "needy", "impoverished"},
            {"clean", "tidy", "neat", "pure"},
            {"dirty", "filthy", "unclean", "messy"},
            {"bright", "light", "luminous", "shining"},
            {"dark", "dim", "gloomy", "shadowy"},
            {"hot", "warm", "heated", "boiling"},
            {"cold", "chilly", "freezing", "cool"},
            {"hard", "solid", "firm", "tough"},
            {"soft", "gentle", "flexible", "tender"},
            {"wide", "broad", "extensive", "spacious"},
            {"narrow", "tight", "limited"},
            {"correct", "right", "accurate", "proper"},
            {"wrong", "incorrect", "mistaken", "false"},
            {"true", "real", "genuine", "actual"},
            {"false", "untrue", "fake", "artificial"},
            {"bookshop", "bookstore", "book shop", "book store"},
            {"supermarket", "market", "grocery"},
            {"policeman", "police officer", "policewoman"},
            {"postman", "mailman", "postal worker"},
            {"headmaster", "principal", "schoolmaster"},
            {"holiday", "vacation"},
            {"luggage", "baggage"},
            {"pants", "trousers"},
            {"eraser", "rubber"},
            {"ground", "playground"},
            {"motorbike", "motorcycle"},
            {"bicycle", "bike"},
            {"shop", "store"},
            {"everyone", "everybody"},
            {"someone", "somebody"},
            {"anyone", "anybody"},
            {"nobody", "no one"}
    };

    private static final Map<String, Integer> INDEX = new HashMap<>();

    static {
        for (int i = 0; i < GROUPS.length; i++) {
            for (String w : GROUPS[i]) {
                String key = normalize(w);
                if (!key.isEmpty() && !INDEX.containsKey(key)) INDEX.put(key, i);
            }
        }
    }

    private static String normalize(String s) {
        if (s == null) return "";
        String t = s.toLowerCase(Locale.US).replaceAll("[^a-z' -]", "")
                .replaceAll("\\s+", " ").trim();
        return canonical(t);
    }

    /** 常见英美拼写统一，避免 colour/color、organise/organize 被判错。 */
    public static String canonical(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.US)
                .replace("colour", "color")
                .replace("centre", "center")
                .replace("organis", "organiz")
                .replace("realis", "realiz")
                .replace("analys", "analyz")
                .replace("recognis", "recogniz")
                .replace("travelling", "traveling")
                .replace("cancelled", "canceled")
                .replace("licence", "license")
                .replace("defence", "defense");
    }

    /** 返回一个英文词的同义词（不含自身），用于展示；没有收录返回空列表。 */
    public static List<String> synonymsFor(String word) {
        List<String> out = new ArrayList<>();
        String key = normalize(word);
        Integer idx = INDEX.get(key);
        if (idx == null) return out;
        for (String s : GROUPS[idx]) {
            if (!normalize(s).equals(key)) out.add(s);
        }
        return out;
    }

    /** 两个英文词是否属于同一同义词组。 */
    public static boolean areSynonyms(String a, String b) {
        String ka = normalize(a);
        String kb = normalize(b);
        if (ka.isEmpty() || kb.isEmpty()) return false;
        if (ka.equals(kb)) return true;
        Integer ia = INDEX.get(ka);
        Integer ib = INDEX.get(kb);
        return ia != null && ia.equals(ib);
    }
}
