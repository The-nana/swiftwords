package com.swiftwords.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class Db extends SQLiteOpenHelper {
    private static final String DB_NAME = "swiftwords.db";
    private static final int DB_VERSION = 5;
    public static final double BASE_WEIGHT = 0.5;
    private static Db instance;
    private final Context appContext;

    public static final String TABLE_WORDS = "words";
    public static final String TABLE_HISTORY = "history";

    private Db(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
        this.appContext = context.getApplicationContext();
    }

    public static synchronized Db get(Context context) {
        if (instance == null) instance = new Db(context);
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE words (" +
                "id TEXT PRIMARY KEY, word TEXT, phonetic TEXT, baseId TEXT, isBase INTEGER," +
                "meanings TEXT, meaningRaw TEXT, example TEXT, exampleTranslation TEXT," +
                "pos TEXT, source TEXT, day INTEGER, weight REAL, wrongInputs TEXT, cooldown INTEGER," +
                "synonyms TEXT, modified INTEGER, antonyms TEXT, sup TEXT, hidden INTEGER, related TEXT)");
        db.execSQL("CREATE INDEX idx_words_word ON words(word)");
        db.execSQL("CREATE INDEX idx_words_base ON words(baseId)");
        db.execSQL("CREATE TABLE history (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, ts TEXT, mode TEXT, target TEXT," +
                "total INTEGER, correct INTEGER, wrong INTEGER, skipped INTEGER," +
                "seconds INTEGER, interrupted INTEGER, detail TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // v1 -> v2 is additive: keep all user data, add new columns and
        // normalize every word to the new global base weight.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE words ADD COLUMN synonyms TEXT");
            db.execSQL("ALTER TABLE words ADD COLUMN modified INTEGER");
            db.execSQL("UPDATE words SET weight=?", new Object[]{BASE_WEIGHT});
            db.execSQL("UPDATE words SET synonyms='[]' WHERE synonyms IS NULL");
            db.execSQL("UPDATE words SET modified=0 WHERE modified IS NULL");
        }
        if (oldVersion < 3) {
            // v2 -> v3：新增反义词与补充偏义列，不触碰权重/错词/历史。
            db.execSQL("ALTER TABLE words ADD COLUMN antonyms TEXT");
            db.execSQL("ALTER TABLE words ADD COLUMN sup TEXT");
            db.execSQL("UPDATE words SET antonyms='[]' WHERE antonyms IS NULL");
            db.execSQL("UPDATE words SET sup='[]' WHERE sup IS NULL");
        }
        if (oldVersion < 4) {
            // v3 -> v4：新增隐藏标记，被删除的内置词从这里恢复。
            db.execSQL("ALTER TABLE words ADD COLUMN hidden INTEGER");
            db.execSQL("UPDATE words SET hidden=0 WHERE hidden IS NULL");
        }
        if (oldVersion < 5) {
            // v4 -> v5：新增同族相关词列，供变形词卡片推荐衍生词。
            db.execSQL("ALTER TABLE words ADD COLUMN related TEXT");
            db.execSQL("UPDATE words SET related='[]' WHERE related IS NULL");
        }
    }

    public boolean isEmpty() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM words", null);
        boolean empty = true;
        if (c.moveToFirst()) empty = c.getInt(0) == 0;
        c.close();
        return empty;
    }

    public void ensureSeeded() {
        if (isEmpty()) {
            try {
                InputStream in = appContext.getAssets().open("words.json");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
                JSONObject root = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
                JSONArray arr = root.getJSONArray("words");
                SQLiteDatabase db = getWritableDatabase();
                db.beginTransaction();
                try {
                    for (int i = 0; i < arr.length(); i++) {
                        insertOrReplaceWord(db, wordFromJson(arr.getJSONObject(i)));
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } catch (Exception e) {
                throw new RuntimeException("词库初始化失败", e);
            }
        }
        applyDataFixesIfNeeded();
    }

    // v5: 刷新静态词库（大小写、错误原型、新增衍生词与同族相关词），保留用户数据。
    private static final int DATA_FIX_VERSION = 5;

    /**
     * 一次性修补静态词库数据（不改权重、错词记录、冷却和历史）：
     * - 修正少量只是词形相似、释义完全对不上的“原型”关系；
     * - 修正 friendly / friendship 的原型为 friend。
     */
    private void applyDataFixesIfNeeded() {
        if (Prefs.dataFixVersion(appContext) >= DATA_FIX_VERSION) return;
        SQLiteDatabase db = getWritableDatabase();
        List<Word> all = new ArrayList<>();
        Cursor c = db.query(TABLE_WORDS, null, null, null, null, null, null);
        while (c.moveToNext()) all.add(cursorToWord(c));
        c.close();

        Map<String, Word> byWord = new HashMap<>();
        for (Word w : all) {
            if (w.word != null) byWord.put(w.word.toLowerCase(Locale.ROOT), w);
        }

        for (Word w : all) {
            if (!"docx".equals(w.source) || w.isBase || w.baseId == null) continue;
            if (Lexicon.badBasePair(w.word)) {
                updateBase(db, w.id, true, null);
            }
        }

        for (Word w : all) {
            String target = Lexicon.baseOverride(w.word);
            if (target == null) continue;
            Word base = byWord.get(target);
            if (base != null && !base.id.equals(w.id)) {
                updateBase(db, w.id, false, base.id);
            }
        }

        // 为升级上来的旧库回填高质量近义词；已有 synonyms 的词条不覆盖。
        for (Word w : all) {
            if (w.synonyms != null && !w.synonyms.isEmpty()) continue;
            List<String> syn = new ArrayList<>();
            for (String m : w.allMeanings()) {
                for (String s : AnswerMatcher.synonymsFor(m)) {
                    if (syn.size() >= 4) break;
                    if (!syn.contains(s)) syn.add(s);
                }
                if (syn.size() >= 4) break;
            }
            if (!syn.isEmpty()) {
                ContentValues cv = new ContentValues();
                cv.put("synonyms", toJsonArray(syn).toString());
                db.update(TABLE_WORDS, cv, "id=?", new String[]{w.id});
            }
        }

        // v3：从 assets/words.json 回填补充偏义(sup)与反义词(antonyms)到升级上来的旧库。
        // 只补静态词典数据，不触碰权重、错词、冷却、历史。
        backfillEnrichment(db);

        // v5：刷新静态词库并插入新增衍生词，保留用户权重/错词/隐藏/历史。
        refreshStaticVocab(db);

        Prefs.setDataFixVersion(appContext, DATA_FIX_VERSION);
    }

    /** 按英文词从内置词库回填 sup / antonyms；已有内容不覆盖。 */
    private void backfillEnrichment(SQLiteDatabase db) {
        try {
            InputStream in = appContext.getAssets().open("words.json");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            JSONObject root = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            JSONArray arr = root.getJSONArray("words");
            java.util.Map<String, String[]> enrich = new HashMap<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String sup = o.optJSONArray("sup") == null ? "[]" : o.optJSONArray("sup").toString();
                JSONArray antArr = o.optJSONArray("ant");
                if (antArr == null) antArr = o.optJSONArray("antonyms");
                String ant = antArr == null ? "[]" : antArr.toString();
                enrich.put(o.optString("word").toLowerCase(Locale.ROOT), new String[]{sup, ant});
            }
            Cursor c = db.query(TABLE_WORDS, new String[]{"id", "word", "sup", "antonyms"}, null, null, null, null, null);
            List<String[]> updates = new ArrayList<>();
            while (c.moveToNext()) {
                String low = c.getString(c.getColumnIndex("word")).toLowerCase(Locale.ROOT);
                String[] pair = enrich.get(low);
                if (pair == null) continue;
                String curSup = c.getString(c.getColumnIndex("sup"));
                String curAnt = c.getString(c.getColumnIndex("antonyms"));
                boolean needSup = (curSup == null || "[]".equals(curSup) || curSup.isEmpty()) && !"[]".equals(pair[0]);
                boolean needAnt = (curAnt == null || "[]".equals(curAnt) || curAnt.isEmpty()) && !"[]".equals(pair[1]);
                if (!needSup && !needAnt) continue;
                updates.add(new String[]{c.getString(c.getColumnIndex("id")),
                        needSup ? pair[0] : curSup, needAnt ? pair[1] : curAnt});
            }
            c.close();
            for (String[] u : updates) {
                ContentValues cv = new ContentValues();
                cv.put("sup", u[1]);
                cv.put("antonyms", u[2]);
                db.update(TABLE_WORDS, cv, "id=?", new String[]{u[0]});
            }
        } catch (Exception e) {
            // 回填失败不影响主流程，显示层会退化为空
        }
    }

    /**
     * 用 assets/words.json 刷新内置词库的静态字段并补插新增衍生词；
     * 只更新静态列，绝不触碰用户的权重、错词、冷却、隐藏、偏义、反义词与历史。
     */
    private void refreshStaticVocab(SQLiteDatabase db) {
        try {
            InputStream in = appContext.getAssets().open("words.json");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            JSONObject root = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            JSONArray arr = root.getJSONArray("words");
            java.util.Set<String> existing = new java.util.HashSet<>();
            Cursor c = db.query(TABLE_WORDS, new String[]{"id"}, null, null, null, null, null);
            while (c.moveToNext()) existing.add(c.getString(0));
            c.close();
            db.beginTransaction();
            try {
                for (int i = 0; i < arr.length(); i++) {
                    Word w = wordFromJson(arr.getJSONObject(i));
                    if (existing.contains(w.id)) {
                        ContentValues cv = new ContentValues();
                        cv.put("word", w.word);
                        cv.put("phonetic", w.phonetic);
                        cv.put("baseId", w.baseId);
                        cv.put("isBase", w.isBase ? 1 : 0);
                        cv.put("meanings", toJsonArray(w.meanings).toString());
                        cv.put("meaningRaw", w.meaningRaw);
                        cv.put("example", w.example);
                        cv.put("exampleTranslation", w.exampleTranslation);
                        cv.put("pos", w.pos);
                        cv.put("source", w.source);
                        cv.put("day", w.day);
                        cv.put("related", toJsonArray(w.related).toString());
                        db.update(TABLE_WORDS, cv, "id=?", new String[]{w.id});
                    } else {
                        insertOrReplaceWord(db, w);
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        } catch (Exception e) {
            // 刷新失败不影响主流程，旧库仍可正常使用
        }
    }

    private static void updateBase(SQLiteDatabase db, String id, boolean isBase, String baseId) {
        ContentValues cv = new ContentValues();
        cv.put("isBase", isBase ? 1 : 0);
        cv.put("baseId", baseId);
        db.update(TABLE_WORDS, cv, "id=?", new String[]{id});
    }

    private static ContentValues values(Word w) {
        ContentValues cv = new ContentValues();
        cv.put("id", w.id);
        cv.put("word", w.word);
        cv.put("phonetic", w.phonetic);
        cv.put("baseId", w.baseId);
        cv.put("isBase", w.isBase ? 1 : 0);
        cv.put("meanings", toJsonArray(w.meanings).toString());
        cv.put("meaningRaw", w.meaningRaw);
        cv.put("example", w.example);
        cv.put("exampleTranslation", w.exampleTranslation);
        cv.put("pos", w.pos);
        cv.put("source", w.source);
        cv.put("day", w.day);
        cv.put("weight", w.weight);
        cv.put("wrongInputs", toJsonArray(w.wrongInputs).toString());
        cv.put("cooldown", w.cooldown);
        cv.put("synonyms", toJsonArray(w.synonyms).toString());
        cv.put("related", toJsonArray(w.related).toString());
        cv.put("antonyms", toJsonArray(w.antonyms).toString());
        cv.put("sup", toJsonArray(w.sup).toString());
        cv.put("modified", w.modified ? 1 : 0);
        cv.put("hidden", w.hidden ? 1 : 0);
        return cv;
    }

    private static void insertOrReplaceWord(SQLiteDatabase db, Word w) {
        db.insertWithOnConflict(TABLE_WORDS, null, values(w), SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static JSONArray toJsonArray(List<String> list) {
        JSONArray a = new JSONArray();
        if (list != null) for (String s : list) a.put(s);
        return a;
    }

    private static List<String> fromJsonArray(JSONArray a) {
        List<String> list = new ArrayList<>();
        if (a == null) return list;
        for (int i = 0; i < a.length(); i++) list.add(a.optString(i));
        return list;
    }

    public static Word wordFromJson(JSONObject o) {
        Word w = new Word();
        w.id = o.optString("id");
        w.word = o.optString("word");
        w.phonetic = o.optString("phonetic");
        w.baseId = o.optString("baseId", null);
        if (w.baseId == null || "null".equals(w.baseId) || w.baseId.isEmpty()) w.baseId = null;
        w.isBase = o.optBoolean("isBase", true);
        w.meanings = fromJsonArray(o.optJSONArray("meanings"));
        w.meaningRaw = o.optString("meaningRaw");
        w.example = o.optString("example");
        w.exampleTranslation = o.optString("exampleTranslation");
        w.pos = o.optString("pos");
        w.source = o.optString("source");
        w.day = o.optInt("day");
        w.weight = o.optDouble("weight", BASE_WEIGHT);
        if (Double.isNaN(w.weight) || w.weight < 0 || w.weight > 1) w.weight = BASE_WEIGHT;
        w.wrongInputs = fromJsonArray(o.optJSONArray("wrongInputs"));
        w.cooldown = o.optInt("cooldown");
        w.synonyms = fromJsonArray(o.optJSONArray("synonyms"));
        w.related = fromJsonArray(o.optJSONArray("related"));
        JSONArray antArr = o.optJSONArray("ant");
        if (antArr == null) antArr = o.optJSONArray("antonyms");
        w.antonyms = fromJsonArray(antArr);
        w.sup = fromJsonArray(o.optJSONArray("sup"));
        w.modified = o.optBoolean("modified", false);
        w.hidden = o.optBoolean("hidden", false);
        return w;
    }

    public static JSONObject wordToJson(Word w) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", w.id);
            o.put("word", w.word);
            o.put("phonetic", w.phonetic);
            o.put("baseId", w.baseId);
            o.put("isBase", w.isBase);
            o.put("meanings", toJsonArray(w.meanings));
            o.put("meaningRaw", w.meaningRaw);
            o.put("example", w.example);
            o.put("exampleTranslation", w.exampleTranslation);
            o.put("pos", w.pos);
            o.put("source", w.source);
            o.put("day", w.day);
            o.put("weight", w.weight);
            o.put("wrongInputs", toJsonArray(w.wrongInputs));
            o.put("cooldown", w.cooldown);
            o.put("synonyms", toJsonArray(w.synonyms));
            o.put("related", toJsonArray(w.related));
            o.put("ant", toJsonArray(w.antonyms));
            o.put("sup", toJsonArray(w.sup));
            o.put("modified", w.modified);
            o.put("hidden", w.hidden);
        } catch (Exception ignored) {
        }
        return o;
    }

    private Word cursorToWord(Cursor c) {
        Word w = new Word();
        w.id = c.getString(c.getColumnIndex("id"));
        w.word = c.getString(c.getColumnIndex("word"));
        w.phonetic = c.getString(c.getColumnIndex("phonetic"));
        w.baseId = c.getString(c.getColumnIndex("baseId"));
        w.isBase = c.getInt(c.getColumnIndex("isBase")) == 1;
        try {
            w.meanings = fromJsonArray(new JSONArray(c.getString(c.getColumnIndex("meanings"))));
        } catch (Exception e) {
            w.meanings = new ArrayList<>();
        }
        w.meaningRaw = c.getString(c.getColumnIndex("meaningRaw"));
        w.example = c.getString(c.getColumnIndex("example"));
        w.exampleTranslation = c.getString(c.getColumnIndex("exampleTranslation"));
        w.pos = c.getString(c.getColumnIndex("pos"));
        w.source = c.getString(c.getColumnIndex("source"));
        w.day = c.getInt(c.getColumnIndex("day"));
        w.weight = c.getDouble(c.getColumnIndex("weight"));
        try {
            w.wrongInputs = fromJsonArray(new JSONArray(c.getString(c.getColumnIndex("wrongInputs"))));
        } catch (Exception e) {
            w.wrongInputs = new ArrayList<>();
        }
        w.cooldown = c.getInt(c.getColumnIndex("cooldown"));
        int synIdx = c.getColumnIndex("synonyms");
        if (synIdx >= 0) {
            try {
                w.synonyms = fromJsonArray(new JSONArray(c.getString(synIdx)));
            } catch (Exception e) {
                w.synonyms = new ArrayList<>();
            }
        }
        int antIdx = c.getColumnIndex("antonyms");
        if (antIdx >= 0) {
            try {
                w.antonyms = fromJsonArray(new JSONArray(c.getString(antIdx)));
            } catch (Exception e) {
                w.antonyms = new ArrayList<>();
            }
        }
        int supIdx = c.getColumnIndex("sup");
        if (supIdx >= 0) {
            try {
                w.sup = fromJsonArray(new JSONArray(c.getString(supIdx)));
            } catch (Exception e) {
                w.sup = new ArrayList<>();
            }
        }
        int relIdx = c.getColumnIndex("related");
        if (relIdx >= 0) {
            try {
                w.related = fromJsonArray(new JSONArray(c.getString(relIdx)));
            } catch (Exception e) {
                w.related = new ArrayList<>();
            }
        }
        int modIdx = c.getColumnIndex("modified");
        w.modified = modIdx >= 0 && c.getInt(modIdx) == 1;
        int hidIdx = c.getColumnIndex("hidden");
        w.hidden = hidIdx >= 0 && c.getInt(hidIdx) == 1;
        return w;
    }

    public List<Word> allWords() {
        ensureSeeded();
        List<Word> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_WORDS, null, "coalesce(hidden,0)=0", null, null, null, null);
        while (c.moveToNext()) list.add(cursorToWord(c));
        c.close();
        return list;
    }

    /** 含隐藏词，仅用于完整数据迁移导出，保证隐藏状态可一起搬迁。 */
    public List<Word> allWordsForExport() {
        ensureSeeded();
        List<Word> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_WORDS, null, null, null, null, null, null);
        while (c.moveToNext()) list.add(cursorToWord(c));
        c.close();
        return list;
    }

    /** 被隐藏（用户删除的内置词）的条目，供设置里恢复。 */
    public List<Word> hiddenWords() {
        List<Word> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_WORDS, null, "coalesce(hidden,0)=1", null, null, null,
                "word COLLATE NOCASE");
        while (c.moveToNext()) list.add(cursorToWord(c));
        c.close();
        return list;
    }

    public List<Word> searchWords(String query) {
        if (query == null || query.trim().isEmpty()) return allWords();
        String q = "%" + query.trim().toLowerCase() + "%";
        List<Word> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT * FROM words WHERE coalesce(hidden,0)=0 AND (lower(word) LIKE ? OR lower(meaningRaw) LIKE ?"
                        + " OR lower(phonetic) LIKE ?) ORDER BY weight DESC, word COLLATE NOCASE",
                new String[]{q, q, q});
        while (c.moveToNext()) list.add(cursorToWord(c));
        c.close();
        return list;
    }

    /** 只取单词名，供搜索候选使用，避免为每个候选解析完整词条。 */
    public List<String> allWordNames() {
        List<String> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_WORDS, new String[]{"word"}, "coalesce(hidden,0)=0", null, null, null,
                "word COLLATE NOCASE");
        while (c.moveToNext()) list.add(c.getString(0));
        c.close();
        return list;
    }

    /** 前缀候选，供 AutoCompleteTextView 的过滤器调用；只取少量结果，输入时更跟手。 */
    public List<String> suggestWords(String prefix, int limit) {
        List<String> list = new ArrayList<>();
        if (prefix == null || prefix.trim().isEmpty()) return list;
        String q = prefix.trim().toLowerCase() + "%";
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT word FROM words WHERE coalesce(hidden,0)=0 AND lower(word) LIKE ?"
                        + " ORDER BY word COLLATE NOCASE LIMIT ?",
                new String[]{q, String.valueOf(Math.max(1, limit))});
        while (c.moveToNext()) list.add(c.getString(0));
        c.close();
        return list;
    }

    /** 某原形词的所有变形词（按单词名排序），供原型辨析答案框展示。 */
    public List<Word> variantsOf(String baseId) {
        List<Word> list = new ArrayList<>();
        if (baseId == null || baseId.isEmpty()) return list;
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_WORDS, null, "baseId=? AND isBase=0 AND coalesce(hidden,0)=0",
                new String[]{baseId}, null, null, "word COLLATE NOCASE");
        while (c.moveToNext()) list.add(cursorToWord(c));
        c.close();
        return list;
    }

    /** 变形词卡片：本词变形词 + 同族相关词及其变形词（去重、限量）。 */
    public List<Word> variantsWithRelated(Word base) {
        List<Word> out = new ArrayList<>();
        if (base == null) return out;
        java.util.Set<String> seen = new java.util.HashSet<>();
        seen.add(base.id);
        java.util.List<Word> own = variantsOf(base.id);
        for (Word v : own) {
            if (seen.add(v.id)) out.add(v);
        }
        if (base.related != null) {
            List<Word> relBases = new ArrayList<>();
            for (String name : base.related) {
                Word r = findWordByWord(name);
                if (r != null && !r.hidden && seen.add(r.id)) {
                    out.add(r);
                    relBases.add(r);
                }
            }
            for (Word r : relBases) {
                for (Word v : variantsOf(r.id)) {
                    if (out.size() >= 20) break;
                    if (seen.add(v.id)) out.add(v);
                }
            }
        }
        return out;
    }

    public int highWeightCount(double threshold) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM words WHERE coalesce(hidden,0)=0 AND weight >= ?",
                new String[]{String.valueOf(threshold)});
        int count = 0;
        if (c.moveToFirst()) count = c.getInt(0);
        c.close();
        return count;
    }

    public Word findWord(String id) {
        if (id == null) return null;
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_WORDS, null, "id=?", new String[]{id}, null, null, null);
        Word w = null;
        if (c.moveToFirst()) w = cursorToWord(c);
        c.close();
        return w;
    }

    public Word findWordByWord(String word) {
        if (word == null || word.trim().isEmpty()) return null;
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM words WHERE coalesce(hidden,0)=0 AND lower(word)=lower(?) LIMIT 1",
                new String[]{word.trim()});
        Word w = null;
        if (c.moveToFirst()) w = cursorToWord(c);
        c.close();
        return w;
    }

    public void insertWord(Word w) {
        insertOrReplaceWord(getWritableDatabase(), w);
    }

    public int countWords(boolean base) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM words WHERE coalesce(hidden,0)=0 AND isBase=?",
                new String[]{base ? "1" : "0"});
        int count = 0;
        if (c.moveToFirst()) count = c.getInt(0);
        c.close();
        return count;
    }

    public int totalWords() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM words WHERE coalesce(hidden,0)=0", null);
        int count = 0;
        if (c.moveToFirst()) count = c.getInt(0);
        c.close();
        return count;
    }

    public int docxWordCount() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM words WHERE coalesce(hidden,0)=0 AND source='docx'", null);
        int count = 0;
        if (c.moveToFirst()) count = c.getInt(0);
        c.close();
        return count;
    }

    public List<Word> modifiedWords() {
        ensureSeeded();
        List<Word> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_WORDS, null, "coalesce(hidden,0)=0 AND (modified=1 OR source='user')",
                null, null, null, "word COLLATE NOCASE");
        if (c != null) {
            while (c.moveToNext()) list.add(cursorToWord(c));
            c.close();
        }
        return list;
    }

    public List<Word> wordsAboveWeight(double threshold) {
        List<Word> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM words WHERE coalesce(hidden,0)=0 AND weight > ?"
                        + " ORDER BY weight DESC, word COLLATE NOCASE",
                new String[]{String.valueOf(threshold)});
        while (c.moveToNext()) list.add(cursorToWord(c));
        c.close();
        return list;
    }

    public void updateWord(Word w) {
        SQLiteDatabase db = getWritableDatabase();
        db.update(TABLE_WORDS, values(w), "id=?", new String[]{w.id});
    }

    /** 删除词条：所有词（含用户新增）先进入隐藏区，可在「隐藏词管理」恢复。 */
    public String deleteWord(Word w) {
        if (w == null) return "没有可删除的词";
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("hidden", 1);
        db.update(TABLE_WORDS, cv, "id=?", new String[]{w.id});
        return "已隐藏：" + w.word + "（可在隐藏词管理里恢复或彻底删除）";
    }

    /** 彻底删除：不可恢复，只用于隐藏词管理里的二次确认。 */
    public String purgeWord(Word w) {
        if (w == null) return "没有可删除的词";
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_WORDS, "id=?", new String[]{w.id});
        return "已彻底删除：" + w.word;
    }

    public void restoreWord(String id) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("hidden", 0);
        db.update(TABLE_WORDS, cv, "id=?", new String[]{id});
    }

    public int restoreAllHidden() {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("hidden", 0);
        int n = 0;
        Cursor c = db.query(TABLE_WORDS, new String[]{"id"}, "coalesce(hidden,0)=1", null, null, null, null);
        while (c.moveToNext()) n++;
        c.close();
        db.update(TABLE_WORDS, cv, "coalesce(hidden,0)=1", null);
        return n;
    }

    public void updateWeight(String id, double weight) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("weight", Math.max(0, Math.min(1, weight)));
        db.update(TABLE_WORDS, cv, "id=?", new String[]{id});
    }

    public void resetWeights() {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("weight", BASE_WEIGHT);
        db.update(TABLE_WORDS, cv, null, null);
    }

    public void decrementCooldowns() {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE words SET cooldown = CASE WHEN cooldown>0 THEN cooldown-1 ELSE 0 END");
    }

    public void clearCooldowns() {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("cooldown", 0);
        db.update(TABLE_WORDS, cv, null, null);
    }

    public void insertHistory(HistoryRecord h) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("ts", h.ts);
        cv.put("mode", h.mode);
        cv.put("target", h.target);
        cv.put("total", h.total);
        cv.put("correct", h.correct);
        cv.put("wrong", h.wrong);
        cv.put("skipped", h.skipped);
        cv.put("seconds", h.seconds);
        cv.put("interrupted", h.interrupted ? 1 : 0);
        cv.put("detail", h.detail);
        db.insert(TABLE_HISTORY, null, cv);
    }

    public List<HistoryRecord> history() {
        List<HistoryRecord> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_HISTORY, null, null, null, null, null, "id DESC");
        while (c.moveToNext()) {
            HistoryRecord h = new HistoryRecord();
            h.id = c.getInt(c.getColumnIndex("id"));
            h.ts = c.getString(c.getColumnIndex("ts"));
            h.mode = c.getString(c.getColumnIndex("mode"));
            h.target = c.getString(c.getColumnIndex("target"));
            h.total = c.getInt(c.getColumnIndex("total"));
            h.correct = c.getInt(c.getColumnIndex("correct"));
            h.wrong = c.getInt(c.getColumnIndex("wrong"));
            h.skipped = c.getInt(c.getColumnIndex("skipped"));
            h.seconds = c.getInt(c.getColumnIndex("seconds"));
            h.interrupted = c.getInt(c.getColumnIndex("interrupted")) == 1;
            h.detail = c.getString(c.getColumnIndex("detail"));
            list.add(h);
        }
        c.close();
        return list;
    }

    private JSONArray historyArray() {
        JSONArray history = new JSONArray();
        for (HistoryRecord h : history()) history.put(h.toJson());
        return history;
    }

    private void replaceHistory(JSONArray hs) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_HISTORY, null, null);
        if (hs == null) return;
        for (int i = 0; i < hs.length(); i++) {
            try {
                HistoryRecord h = HistoryRecord.fromJson(hs.getJSONObject(i));
                ContentValues cv = new ContentValues();
                cv.put("ts", h.ts);
                cv.put("mode", h.mode);
                cv.put("target", h.target);
                cv.put("total", h.total);
                cv.put("correct", h.correct);
                cv.put("wrong", h.wrong);
                cv.put("skipped", h.skipped);
                cv.put("seconds", h.seconds);
                cv.put("interrupted", h.interrupted ? 1 : 0);
                cv.put("detail", h.detail);
                db.insert(TABLE_HISTORY, null, cv);
            } catch (Exception ignored) {
            }
        }
    }

    /** 导出①单词权重：{word, weight}，若含新增词则同时带上完整词条。 */
    public JSONObject exportWeights() {
        JSONObject root = new JSONObject();
        try {
            root.put("app", "速记单词");
            root.put("type", "weights");
            root.put("version", 1);
            JSONArray arr = new JSONArray();
            JSONArray newWords = new JSONArray();
            for (Word w : allWords()) {
                JSONObject o = new JSONObject();
                o.put("word", w.word);
                o.put("weight", w.weight);
                arr.put(o);
                if ("user".equals(w.source)) newWords.put(wordToJson(w));
            }
            root.put("weights", arr);
            root.put("newWords", newWords);
        } catch (Exception e) {
            throw new RuntimeException("导出权重失败", e);
        }
        return root;
    }

    /** 导入①权重：按英文词匹配写回权重；新增词连同内容与权重一起导入，归入新增词查看。 */
    public int[] importWeights(String json) {
        int matched = 0, added = 0;
        try {
            JSONObject root = new JSONObject(json);
            JSONArray arr = root.optJSONArray("weights");
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        String name = o.optString("word");
                        double weight = o.optDouble("weight", BASE_WEIGHT);
                        if (Double.isNaN(weight) || weight < 0 || weight > 1) weight = BASE_WEIGHT;
                        Word exist = findWordByWord(name);
                        if (exist != null) {
                            ContentValues cv = new ContentValues();
                            cv.put("weight", weight);
                            db.update(TABLE_WORDS, cv, "id=?", new String[]{exist.id});
                            matched++;
                        }
                    }
                }
                JSONArray newWords = root.optJSONArray("newWords");
                if (newWords != null) {
                    for (int i = 0; i < newWords.length(); i++) {
                        Word w = wordFromJson(newWords.getJSONObject(i));
                        if (w.word == null || w.word.trim().isEmpty()) continue;
                        Word exist = findWordByWord(w.word);
                        if (exist != null) {
                            ContentValues cv = new ContentValues();
                            cv.put("weight", w.weight);
                            db.update(TABLE_WORDS, cv, "id=?", new String[]{exist.id});
                        } else {
                            w.id = "u_" + java.util.UUID.randomUUID().toString().replace("-", "");
                            w.source = "user";
                            w.modified = true;
                            w.hidden = false;
                            insertOrReplaceWord(db, w);
                            added++;
                        }
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        } catch (Exception e) {
            throw new RuntimeException("导入权重失败：" + e.getMessage(), e);
        }
        return new int[]{matched, added};
    }

    /** 导出②修改词：修改过的词 + 新增词，不导出权重。 */
    public JSONObject exportModifiedWords() {
        JSONObject root = new JSONObject();
        try {
            root.put("app", "速记单词");
            root.put("type", "modifiedWords");
            root.put("version", 1);
            JSONArray arr = new JSONArray();
            for (Word w : modifiedWords()) {
                JSONObject o = wordToJson(w);
                o.remove("weight");
                arr.put(o);
            }
            root.put("words", arr);
        } catch (Exception e) {
            throw new RuntimeException("导出修改词失败", e);
        }
        return root;
    }

    /** 导入②修改词：同名修改词覆盖内容但保留本机权重；新增词导入并权重=0.5。 */
    public int[] importModifiedWords(String json) {
        int updated = 0, added = 0;
        try {
            JSONObject root = new JSONObject(json);
            JSONArray arr = root.optJSONArray("words");
            if (arr == null) throw new Exception("文件里没有 words 列表");
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject jo = arr.getJSONObject(i);
                    Word incoming = wordFromJson(jo);
                    if (incoming.word == null || incoming.word.trim().isEmpty()) continue;
                    Word exist = findWordByWord(incoming.word);
                    if (exist != null) {
                        double keepWeight = exist.weight;
                        incoming.id = exist.id;
                        incoming.weight = keepWeight;
                        incoming.hidden = exist.hidden;
                        incoming.modified = true;
                        db.update(TABLE_WORDS, values(incoming), "id=?", new String[]{exist.id});
                        updated++;
                    } else {
                        if (findWord(incoming.id) != null) {
                            incoming.id = "u_" + java.util.UUID.randomUUID().toString().replace("-", "");
                        }
                        incoming.source = "user";
                        incoming.weight = BASE_WEIGHT;
                        incoming.modified = true;
                        incoming.hidden = false;
                        insertOrReplaceWord(db, incoming);
                        added++;
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("导入修改词失败：" + e.getMessage(), e);
        }
        return new int[]{updated, added};
    }

    /** 导出③历史记录；导入③历史记录，功能不变。 */
    public JSONObject exportHistory() {
        JSONObject root = new JSONObject();
        try {
            root.put("app", "速记单词");
            root.put("type", "history");
            root.put("version", 1);
            root.put("history", historyArray());
        } catch (Exception e) {
            throw new RuntimeException("导出历史失败", e);
        }
        return root;
    }

    public int importHistory(String json) {
        try {
            JSONObject root = new JSONObject(json);
            JSONArray hs = root.optJSONArray("history");
            if (hs == null) throw new Exception("文件里没有 history 列表");
            replaceHistory(hs);
            return hs.length();
        } catch (Exception e) {
            throw new RuntimeException("导入历史失败：" + e.getMessage(), e);
        }
    }

    public JSONObject exportData() {
        JSONObject root = new JSONObject();
        try {
            root.put("app", "速记单词");
            root.put("type", "all");
            root.put("version", 1);
            root.put("exportedAt", Prefs.nowString());
            JSONArray words = new JSONArray();
            for (Word w : allWordsForExport()) words.put(wordToJson(w));
            root.put("words", words);
            JSONArray history = new JSONArray();
            for (HistoryRecord h : history()) history.put(h.toJson());
            root.put("history", history);
            JSONObject settings = new JSONObject();
            settings.put("theme", Prefs.theme(appContext));
            settings.put("fontScale", Prefs.fontScale(appContext));
            settings.put("questionFontScale", Prefs.questionFontScale(appContext));
            settings.put("idleCap", Prefs.idleCap(appContext));
            settings.put("idleEnabled", Prefs.idleEnabled(appContext));
            settings.put("idleDelayMs", Prefs.idleDelayMs(appContext));
            settings.put("idleStepMs", Prefs.idleStepMs(appContext));
            settings.put("idleStepPercent", Prefs.idleStepPercent(appContext));
            settings.put("idleMaxSteps", Prefs.idleMaxSteps(appContext));
            settings.put("topOffset", Prefs.topOffset(appContext));
            settings.put("mainBgMode", Prefs.mainBgMode(appContext));
            settings.put("quizBgMode", Prefs.quizBgMode(appContext));
            settings.put("autoBgEnabled", Prefs.autoBgEnabled(appContext));
            settings.put("autoBgInterval", Prefs.autoBgInterval(appContext));
            settings.put("decorEnabled", Prefs.decorEnabled(appContext));
            settings.put("decorKind", Prefs.decorKind(appContext));
            settings.put("decorDensity", Prefs.decorDensity(appContext));
            settings.put("autoSpeak", Prefs.autoSpeak(appContext));
            settings.put("ttsRate", Prefs.ttsRate(appContext));
            settings.put("speakDelay", Prefs.speakDelay(appContext));
            settings.put("silenceScale", Prefs.silenceScale(appContext));
            settings.put("ttsEngine", Prefs.ttsEngine(appContext));
            settings.put("ttsVoice", Prefs.ttsVoice(appContext));
            settings.put("ttsPitch", Prefs.ttsPitch(appContext));
            settings.put("ttsQualityFirst", Prefs.ttsQualityFirst(appContext));
            settings.put("useOfflineTts", Prefs.useOfflineTts(appContext));
            settings.put("showPhonetic", Prefs.showPhonetic(appContext));
            settings.put("showMeaning", Prefs.showMeaning(appContext));
            settings.put("showExample", Prefs.showExample(appContext));
            settings.put("showSynonyms", Prefs.showSynonyms(appContext));
            settings.put("showAntonyms", Prefs.showAntonyms(appContext));
            settings.put("showSupplements", Prefs.showSupplements(appContext));
            settings.put("showOnceWrong", Prefs.showOnceWrong(appContext));
            settings.put("histMainMeaning", Prefs.histMainMeaning(appContext));
            settings.put("histMainExample", Prefs.histMainExample(appContext));
            settings.put("histMainWrong", Prefs.histMainWrong(appContext));
            settings.put("autoKeyboard", Prefs.autoKeyboard(appContext));
            settings.put("histMainDetail", Prefs.histMainDetail(appContext));
            settings.put("autoUpdate", Prefs.autoUpdate(appContext));
            root.put("settings", settings);
            JSONObject images = new JSONObject();
            images.put("main", encodeImage(new File(appContext.getFilesDir(), "bg_main.img")));
            images.put("quiz", encodeImage(new File(appContext.getFilesDir(), "bg_quiz.img")));
            root.put("backgroundImages", images);
        } catch (Exception e) {
            throw new RuntimeException("导出失败", e);
        }
        return root;
    }

    public void importData(String json, Context context) {
        try {
            JSONObject root = new JSONObject(json);
            JSONArray words = root.getJSONArray("words");
            List<Word> parsed = new ArrayList<>();
            for (int i = 0; i < words.length(); i++) parsed.add(wordFromJson(words.getJSONObject(i)));
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                db.delete(TABLE_WORDS, null, null);
                for (Word w : parsed) insertOrReplaceWord(db, w);
                db.delete(TABLE_HISTORY, null, null);
                JSONArray hs = root.optJSONArray("history");
                if (hs != null) {
                    for (int i = 0; i < hs.length(); i++) {
                        HistoryRecord h = HistoryRecord.fromJson(hs.getJSONObject(i));
                        ContentValues cv = new ContentValues();
                        cv.put("ts", h.ts);
                        cv.put("mode", h.mode);
                        cv.put("target", h.target);
                        cv.put("total", h.total);
                        cv.put("correct", h.correct);
                        cv.put("wrong", h.wrong);
                        cv.put("skipped", h.skipped);
                        cv.put("seconds", h.seconds);
                        cv.put("interrupted", h.interrupted ? 1 : 0);
                        cv.put("detail", h.detail);
                        db.insert(TABLE_HISTORY, null, cv);
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            JSONObject st = root.optJSONObject("settings");
            if (st != null) {
                Prefs.setTheme(context, st.optString("theme", "soft"));
                Prefs.setFontScale(context, st.optInt("fontScale", 100));
                Prefs.setQuestionFontScale(context, st.optInt("questionFontScale", 100));
                Prefs.setIdleCap(context, st.optInt("idleCap", 30));
                Prefs.setIdleEnabled(context, st.optBoolean("idleEnabled", true));
                Prefs.setIdleDelayMs(context, st.optInt("idleDelayMs", 10000));
                Prefs.setIdleStepMs(context, st.optInt("idleStepMs", 3000));
                Prefs.setIdleStepPercent(context, st.optInt("idleStepPercent", 5));
                // 旧备份没有 idleMaxSteps，用 idleCap/5 估算，保持历史行为一致。
                Prefs.setIdleMaxSteps(context, st.optInt("idleMaxSteps", Math.max(1, st.optInt("idleCap", 30) / 5)));
                Prefs.setTopOffset(context, st.optInt("topOffset", 24));
                Prefs.setMainBgMode(context, st.optString("mainBgMode", "default"));
                Prefs.setQuizBgMode(context, st.optString("quizBgMode", "default"));
                Prefs.setAutoBgEnabled(context, st.optBoolean("autoBgEnabled", false));
                Prefs.setAutoBgInterval(context, st.optInt("autoBgInterval", 60));
                Prefs.setDecorEnabled(context, st.optBoolean("decorEnabled", false));
                Prefs.setDecorKind(context, st.optInt("decorKind", 0));
                Prefs.setDecorDensity(context, st.optInt("decorDensity", 40));
                Prefs.setAutoSpeak(context, st.optBoolean("autoSpeak", false));
                Prefs.setTtsRate(context, st.optInt("ttsRate", 100));
                Prefs.setSpeakDelay(context, st.optInt("speakDelay", 300));
                Prefs.setSilenceScale(context, (float) st.optDouble("silenceScale", 0.2));
                Prefs.setTtsEngine(context, st.optString("ttsEngine", ""));
                Prefs.setTtsVoice(context, st.optString("ttsVoice", ""));
                Prefs.setTtsPitch(context, (float) st.optDouble("ttsPitch", 1.0));
                Prefs.setTtsQualityFirst(context, st.optBoolean("ttsQualityFirst", true));
                Prefs.setUseOfflineTts(context, st.optBoolean("useOfflineTts", true));
                Prefs.setShowPhonetic(context, st.optBoolean("showPhonetic", true));
                Prefs.setShowMeaning(context, st.optBoolean("showMeaning", true));
                Prefs.setShowExample(context, st.optBoolean("showExample", true));
                Prefs.setShowSynonyms(context, st.optBoolean("showSynonyms", true));
                Prefs.setShowAntonyms(context, st.optBoolean("showAntonyms", true));
                Prefs.setShowSupplements(context, st.optBoolean("showSupplements", true));
                Prefs.setShowOnceWrong(context, st.optBoolean("showOnceWrong", false));
                Prefs.setHistMainMeaning(context, st.optBoolean("histMainMeaning", true));
                Prefs.setHistMainExample(context, st.optBoolean("histMainExample", false));
                Prefs.setHistMainWrong(context, st.optBoolean("histMainWrong", false));
                Prefs.setAutoKeyboard(context, st.optBoolean("autoKeyboard", true));
                Prefs.setHistMainDetail(context, st.optBoolean("histMainDetail", true));
                Prefs.setAutoUpdate(context, st.optBoolean("autoUpdate", true));
            }
            JSONObject imgs = root.optJSONObject("backgroundImages");
            File mainFile = new File(appContext.getFilesDir(), "bg_main.img");
            File quizFile = new File(appContext.getFilesDir(), "bg_quiz.img");
            decodeImage(imgs == null ? "" : imgs.optString("main", ""), mainFile);
            decodeImage(imgs == null ? "" : imgs.optString("quiz", ""), quizFile);
            Prefs.setMainBgPath(context, mainFile.exists() ? mainFile.getAbsolutePath() : "");
            Prefs.setQuizBgPath(context, quizFile.exists() ? quizFile.getAbsolutePath() : "");
            // 导入的是旧备份时，重新跑一次静态数据修补（不会动权重和历史）
            Prefs.setDataFixVersion(context, 0);
            applyDataFixesIfNeeded();
        } catch (Exception e) {
            throw new RuntimeException("导入失败：" + e.getMessage(), e);
        }
    }

    private static String encodeImage(File f) {
        if (f == null || !f.exists()) return "";
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return Base64.encodeToString(bos.toByteArray(), Base64.DEFAULT);
        } catch (Exception e) {
            return "";
        }
    }

    private static void decodeImage(String b64, File f) {
        try {
            if (f.exists()) f.delete();
            if (b64 == null || b64.trim().isEmpty()) return;
            byte[] data = Base64.decode(b64, Base64.DEFAULT);
            FileOutputStream out = new FileOutputStream(f);
            out.write(data);
            out.flush();
            out.close();
        } catch (Exception ignored) {
        }
    }

    public static class HistoryRecord {
        public int id;
        public String ts;
        public String mode;
        public String target;
        public int total;
        public int correct;
        public int wrong;
        public int skipped;
        public int seconds;
        public boolean interrupted;
        public String detail;

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("ts", ts);
                o.put("mode", mode);
                o.put("target", target);
                o.put("total", total);
                o.put("correct", correct);
                o.put("wrong", wrong);
                o.put("skipped", skipped);
                o.put("seconds", seconds);
                o.put("interrupted", interrupted);
                o.put("detail", detail);
            } catch (Exception ignored) {
            }
            return o;
        }

        public static HistoryRecord fromJson(JSONObject o) {
            HistoryRecord h = new HistoryRecord();
            h.ts = o.optString("ts");
            h.mode = o.optString("mode");
            h.target = o.optString("target");
            h.total = o.optInt("total");
            h.correct = o.optInt("correct");
            h.wrong = o.optInt("wrong");
            h.skipped = o.optInt("skipped");
            h.seconds = o.optInt("seconds");
            h.interrupted = o.optBoolean("interrupted");
            h.detail = o.optString("detail");
            return h;
        }

        public String summary() {
            String type = "A".equals(mode) ? "原形辨析"
                    : ("B".equals(mode) ? "变形辨析"
                    : ("C".equals(mode) ? "中译英"
                    : ("R".equals(mode) ? "重测" : "重测复习")));
            String flag = interrupted ? "（中断）" : "";
            return ts + "  " + type + flag + "\n" + target + "  完成 " + total + " 题  正确 "
                    + correct + "  错误 " + wrong + "  不会 " + skipped + "  用时 " + seconds + " 秒";
        }
    }
}
