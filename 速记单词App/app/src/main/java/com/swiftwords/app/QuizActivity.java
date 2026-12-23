package com.swiftwords.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputFilter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class QuizActivity extends BaseActivity {

    @Override
    protected String backgroundScope() {
        return BackgroundManager.SCOPE_QUIZ;
    }

    private Db db;
    private String mode;
    private String kind;
    private int targetValue;
    private boolean timeMode;
    /** 历史记录重测：全部题目、不计权重、不改冷却、历史标注为重测。 */
    private boolean retest;
    private int retestIndex;
    private List<Word> pool;
    private String[] poolWords;
    private Word current;
    private Word baseWord;
    private final Random random = new Random();
    private long startTime, endTime, questionStartTime;
    private int answered, correct, wrong, skipped;
    private int idleSteps;
    private double startWeight;
    private boolean answeredCurrent, revealedByHint, finished;
    private String sessionId;
    private String lastResult;
    private boolean reviewPaused;
    private long pauseAt;
    private final StringBuilder detail = new StringBuilder();
    private final Handler handler = new Handler();
    private Runnable ticker;
    private Speech speech;
    private String ttsProblem = "";
    private boolean speakRequestedByUser;

    private TextView txtWeight, txtProgress, txtWord, txtPhonetic, txtBase, txtMark, txtAnswer, txtExample, txtCountdown;
    private TextView txtVariants;
    private LinearLayout answerCard, variantCard;
    private EditText edtAnswer;
    private Button btnDontKnow, btnCheck, btnNext, btnShowBase;
    private ImageButton btnQuizReview;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_quiz);
        db = Db.get(this);
        db.ensureSeeded();
        sessionId = getIntent().getStringExtra("sessionId");
        if (sessionId == null || sessionId.isEmpty()) sessionId = UUID.randomUUID().toString();
        mode = getIntent().getStringExtra("mode");
        poolWords = getIntent().getStringArrayExtra("poolWords");
        kind = getIntent().getStringExtra("kind");
        targetValue = getIntent().getIntExtra("value", 10);
        retest = getIntent().getBooleanExtra("retest", false);
        if (mode == null) mode = "A";
        timeMode = "time".equals(kind) && !retest;
        if (retest && poolWords != null) {
            mode = "H";
            targetValue = poolWords.length;
        }

        txtWeight = findViewById(R.id.txtWeight);
        txtProgress = findViewById(R.id.txtProgress);
        txtWord = findViewById(R.id.txtWord);
        txtPhonetic = findViewById(R.id.txtPhonetic);
        txtBase = findViewById(R.id.txtBase);
        txtMark = findViewById(R.id.txtMark);
        txtAnswer = findViewById(R.id.txtAnswer);
        txtExample = findViewById(R.id.txtExample);
        txtCountdown = findViewById(R.id.txtCountdown);
        txtVariants = findViewById(R.id.txtVariants);
        answerCard = findViewById(R.id.answerCard);
        variantCard = findViewById(R.id.variantCard);
        edtAnswer = findViewById(R.id.edtAnswer);
        btnDontKnow = findViewById(R.id.btnDontKnow);
        btnCheck = findViewById(R.id.btnCheck);
        btnNext = findViewById(R.id.btnNext);
        btnShowBase = findViewById(R.id.btnShowBase);

        edtAnswer.setFilters(new InputFilter[]{
                "C".equals(mode) ? englishFilter() : chineseOnlyFilter()});
        edtAnswer.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_SEARCH
                    || enter) {
                checkAnswer();
                return true;
            }
            return false;
        });
        txtProgress.setText(timeMode ? "正在答第 1 题" : "正在答第 1 题 / 共 " + targetValue + " 题");
        btnShowBase.setVisibility("B".equals(mode) ? View.VISIBLE : View.GONE);

        btnCheck.setOnClickListener(v -> checkAnswer());
        btnDontKnow.setOnClickListener(v -> skipAnswer());
        btnNext.setOnClickListener(v -> nextQuestion());
        btnShowBase.setOnClickListener(v -> showBase(true));
        ((ImageButton) findViewById(R.id.btnQuizSettings)).setOnClickListener(v -> openWordSettings());
        btnQuizReview = findViewById(R.id.btnQuizReview);
        if (btnQuizReview != null) btnQuizReview.setOnClickListener(v -> openReview());
        findViewById(R.id.btnSpeak).setOnClickListener(v -> speakWord());
        findViewById(R.id.btnSpeak).setVisibility("C".equals(mode) ? View.GONE : View.VISIBLE);

        speech = new Speech(this, reason -> {
            ttsProblem = reason;
            if (speakRequestedByUser && !isFinishing()) {
                speakRequestedByUser = false;
                showSpeechDialog(reason);
            }
        });

        startTime = System.currentTimeMillis();
        if (timeMode) endTime = startTime + targetValue * 60_000L;
        txtCountdown.setVisibility(timeMode ? View.VISIBLE : View.GONE);
        if (timeMode) updateCountdown();
        if (!restoreSession()) {
            buildPool();
            if (retest) {
                // 全部重测词逐个测试一遍，题量就是实际命中的词数，不进配置页。
                retestIndex = 0;
                targetValue = pool.size();
                txtProgress.setText("正在答第 1 题 / 共 " + targetValue + " 题");
            }
            showQuestion();
        }
        ticker = new Runnable() {
            @Override
            public void run() {
                if (finished || reviewPaused) return;
                if (timeMode) {
                    updateCountdown();
                    if (System.currentTimeMillis() >= endTime) {
                        finishTest(false);
                        return;
                    }
                }
                applyIdleWeight();
                handler.postDelayed(this, 1000);
            }
        };
        handler.postDelayed(ticker, 1000);
    }

    private InputFilter chineseOnlyFilter() {
        return (source, start, end, dest, dstart, dend) -> {
            StringBuilder sb = new StringBuilder();
            for (int i = start; i < end; i++) {
                char c = source.charAt(i);
                if ((c >= '\u4e00' && c <= '\u9fff') || c == '…') sb.append(c);
            }
            return sb.length() == end - start ? null : sb.toString();
        };
    }

    private InputFilter englishFilter() {
        return (source, start, end, dest, dstart, dend) -> {
            StringBuilder sb = new StringBuilder();
            for (int i = start; i < end; i++) {
                char c = source.charAt(i);
                if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                        || c == '\'' || c == '-' || c == ' ') sb.append(c);
            }
            return sb.length() == end - start ? null : sb.toString();
        };
    }

    private void buildPool() {
        List<Word> all = db.allWords();
        pool = new ArrayList<>();
        if ("H".equals(mode) && poolWords != null && poolWords.length > 0) {
            for (String name : poolWords) {
                Word w = db.findWordByWord(name);
                if (w != null) pool.add(w);
            }
        } else if ("A".equals(mode) || "C".equals(mode)) {
            for (Word w : all) if (w.isBase) pool.add(w);
        } else {
            for (Word w : all) if (!w.isBase) pool.add(w);
        }
        if (pool.isEmpty()) pool = all;
    }

    private Word pickWord() {
        if (retest) {
            if (pool.isEmpty()) return null;
            return pool.get(Math.min(retestIndex++, pool.size() - 1));
        }
        List<Word> avail = new ArrayList<>();
        if ("C".equals(mode)) {
            avail.addAll(pool);
        } else {
            for (Word w : pool) if (w.cooldown <= 0) avail.add(w);
            if (avail.isEmpty()) avail = pool;
        }
        if ("C".equals(mode)) return avail.get(random.nextInt(avail.size()));
        double total = 0;
        for (Word w : avail) total += Math.max(0.0001, w.weight);
        double r = random.nextDouble() * total;
        double acc = 0;
        for (Word w : avail) {
            acc += Math.max(0.0001, w.weight);
            if (r <= acc) return w;
        }
        return avail.get(avail.size() - 1);
    }

    private void showQuestion() {
        if (timeMode && System.currentTimeMillis() >= endTime) {
            finishTest(false);
            return;
        }
        answeredCurrent = false;
        revealedByHint = false;
        idleSteps = 0;
        lastResult = null;
        current = pickWord();
        if (current == null) {
            finishTest(false);
            return;
        }
        startWeight = current.weight;
        questionStartTime = System.currentTimeMillis();
        if (!noWeight()) {
            current.cooldown = 1 + random.nextInt(2);
            db.updateWord(current);
        }

        baseWord = null;
        if ("B".equals(mode) && current.baseId != null) baseWord = db.findWord(current.baseId);
        renderQuestion();
        saveSession();
    }

    private void renderQuestion() {
        if ("C".equals(mode)) {
            String cn = "";
            for (String m : current.allMeanings()) {
                String t = m == null ? "" : m.trim();
                if (t.isEmpty()) continue;
                boolean hasCjk = t.matches(".*[\\u4e00-\\u9fff].*");
                if (hasCjk && (cn.isEmpty() || t.length() < cn.length())) cn = t;
            }
            txtWord.setText(cn.isEmpty() ? current.word : cn);
            txtPhonetic.setVisibility(View.GONE);
        } else {
            txtWord.setText(current.word);
            String phonetic = current.phonetic == null ? "" : current.phonetic.trim();
            txtPhonetic.setText(phonetic);
            txtPhonetic.setVisibility(phonetic.isEmpty() ? View.GONE : View.VISIBLE);
        }
        txtBase.setText("");
        txtBase.setVisibility(View.INVISIBLE);
        btnShowBase.setVisibility("B".equals(mode) && baseWord != null ? View.VISIBLE : View.INVISIBLE);

        edtAnswer.setText("");
        edtAnswer.setEnabled(true);
        edtAnswer.setVisibility(View.VISIBLE);
        setInputPadding(12);
        txtMark.setText("");
        txtMark.setBackground(null);
        txtMark.setVisibility(View.INVISIBLE);
        answerCard.setVisibility(View.GONE);
        if (variantCard != null) variantCard.setVisibility(View.GONE);
        txtAnswer.setText("");
        txtExample.setText("");
        txtExample.setVisibility(View.GONE);
        btnNext.setVisibility(View.GONE);
        btnDontKnow.setVisibility(View.VISIBLE);
        btnCheck.setVisibility(View.VISIBLE);
        updateWeightLabel();
        int n = answered + 1;
        txtProgress.setText(timeMode ? "正在答第 " + n + " 题"
                : "正在答第 " + n + " 题 / 共 " + targetValue + " 题");
        applyScale();
        focusAnswer();
        if (Prefs.autoSpeak(this) && !"C".equals(mode)) {
            handler.postDelayed(() -> {
                if (!finished && !answeredCurrent && current != null) speech.speak(current.word);
            }, Prefs.speakDelay(this));
        }
    }

    private void updateWeightLabel() {
        if (current == null) return;
        txtWeight.setText(String.format(Locale.getDefault(), "权重 %.3f", current.weight));
    }

    /** 屏幕旋转 / 进程重建时恢复同一场测试，避免题库刷新、计时归零。 */
    private boolean restoreSession() {
        JSONObject o = QuizSession.load(this);
        if (o == null) return false;
        if (!sessionId.equals(o.optString("sessionId"))) return false;
        if (!mode.equals(o.optString("mode")) || timeMode != o.optBoolean("timeMode")
                || retest != o.optBoolean("retest") || targetValue != o.optInt("targetValue")) return false;
        try {
            pool = new ArrayList<>();
            JSONArray ids = o.optJSONArray("poolIds");
            if (ids != null) {
                for (int i = 0; i < ids.length(); i++) {
                    Word w = db.findWord(ids.getString(i));
                    if (w != null) pool.add(w);
                }
            }
            if (pool.isEmpty()) return false;
            answered = o.optInt("answered");
            correct = o.optInt("correct");
            wrong = o.optInt("wrong");
            skipped = o.optInt("skipped");
            retestIndex = o.optInt("retestIndex");
            idleSteps = o.optInt("idleSteps");
            startWeight = o.optDouble("startWeight", 0.5);
            startTime = o.optLong("startTime", System.currentTimeMillis());
            endTime = o.optLong("endTime", startTime);
            questionStartTime = o.optLong("questionStartTime", System.currentTimeMillis());
            answeredCurrent = o.optBoolean("answeredCurrent");
            revealedByHint = o.optBoolean("revealedByHint");
            lastResult = o.optString("lastResult", "");
            detail.setLength(0);
            detail.append(o.optString("detail", ""));
            current = db.findWord(o.optString("currentId", ""));
            if (current == null) return false;
            baseWord = ("B".equals(mode) && current.baseId != null) ? db.findWord(current.baseId) : null;
            if (retest) targetValue = pool.size();
            txtProgress.setText(timeMode ? "正在答第 " + (answered + 1) + " 题"
                    : "正在答第 " + (answered + 1) + " 题 / 共 " + targetValue + " 题");
            if (answeredCurrent) {
                edtAnswer.setText(o.optString("input", ""));
                Result r = "WRONG".equals(lastResult) ? Result.WRONG
                        : ("SKIP".equals(lastResult) ? Result.SKIP : Result.OK);
                showResult(r);
                if (revealedByHint && baseWord != null) {
                    txtBase.setText("原形：" + baseWord.word);
                    txtBase.setVisibility(View.VISIBLE);
                    btnShowBase.setVisibility(View.INVISIBLE);
                }
            } else {
                renderQuestion();
                edtAnswer.setText(o.optString("input", ""));
                if (revealedByHint && baseWord != null) {
                    txtBase.setText("原形：" + baseWord.word);
                    txtBase.setVisibility(View.VISIBLE);
                    btnShowBase.setVisibility(View.INVISIBLE);
                }
            }
            updateCountdown();
            return true;
        } catch (Exception e) {
            QuizSession.clear(this);
            return false;
        }
    }

    private void saveSession() {
        if (finished) return;
        try {
            JSONObject o = new JSONObject();
            o.put("sessionId", sessionId);
            o.put("mode", mode);
            o.put("kind", kind);
            o.put("targetValue", targetValue);
            o.put("timeMode", timeMode);
            o.put("retest", retest);
            o.put("retestIndex", retestIndex);
            o.put("answered", answered);
            o.put("correct", correct);
            o.put("wrong", wrong);
            o.put("skipped", skipped);
            o.put("idleSteps", idleSteps);
            o.put("startWeight", startWeight);
            o.put("startTime", startTime);
            o.put("endTime", endTime);
            o.put("questionStartTime", questionStartTime);
            o.put("answeredCurrent", answeredCurrent);
            o.put("revealedByHint", revealedByHint);
            o.put("lastResult", lastResult == null ? "" : lastResult);
            o.put("detail", detail.toString());
            o.put("input", edtAnswer == null ? "" : edtAnswer.getText().toString());
            JSONArray ids = new JSONArray();
            if (pool != null) for (Word w : pool) ids.put(w.id);
            o.put("poolIds", ids);
            o.put("currentId", current == null ? "" : current.id);
            QuizSession.save(this, o);
        } catch (Exception ignored) {
        }
    }

    /** 计时模式：底部倒计时；输入法弹出时这一行会被键盘遮住。 */
    private void updateCountdown() {
        if (!timeMode || txtCountdown == null) return;
        long remain = Math.max(0, endTime - System.currentTimeMillis());
        int total = (int) ((remain + 999) / 1000);
        int minutes = total / 60;
        int seconds = total % 60;
        txtCountdown.setText(String.format(Locale.getDefault(), "倒计时 %02d:%02d", minutes, seconds));
        int color = ViewUtil.resolveColor(this,
                total <= 60 ? R.attr.dangerColor : R.attr.textSubColor);
        txtCountdown.setTextColor(color);
    }

    /** 中译英与历史重测都不参与任何权重、冷却计算。 */
    private boolean noWeight() {
        return "C".equals(mode) || retest;
    }

    private void focusAnswer() {
        edtAnswer.post(() -> {
            if (!Prefs.autoKeyboard(this)) {
                edtAnswer.clearFocus();
                hideKeyboard();
                return;
            }
            edtAnswer.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(edtAnswer, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(edtAnswer.getWindowToken(), 0);
    }

    private void applyIdleWeight() {
        if (answeredCurrent || current == null || finished || noWeight()) return;
        if (!Prefs.idleEnabled(this)) return;
        long delayMs = Prefs.idleDelayMs(this);
        long stepMs = Prefs.idleStepMs(this);
        int maxSteps = Prefs.idleMaxSteps(this);
        double stepPercent = Prefs.idleStepPercent(this) / 100.0;
        long elapsed = System.currentTimeMillis() - questionStartTime;
        if (elapsed <= delayMs) return;
        int steps = (int) ((elapsed - delayMs) / stepMs);
        boolean changed = false;
        while (idleSteps < steps && idleSteps < maxSteps) {
            double inc = (1 - startWeight) * stepPercent;
            current.weight = Math.min(1, current.weight + inc);
            idleSteps++;
            changed = true;
        }
        if (changed) {
            db.updateWeight(current.id, current.weight);
            updateWeightLabel();
            saveSession();
        }
    }

    private void showBase(boolean countWeight) {
        if (baseWord == null) return;
        if (countWeight && !revealedByHint && !answeredCurrent && !noWeight()) {
            current.weight = Math.min(1, current.weight + (1 - current.weight) * 0.2);
            db.updateWord(current);
            updateWeightLabel();
        }
        revealedByHint = true;
        txtBase.setText("原形：" + baseWord.word);
        txtBase.setVisibility(View.VISIBLE);
        btnShowBase.setVisibility(View.INVISIBLE);
        saveSession();
    }

    private void checkAnswer() {
        if (answeredCurrent || current == null) return;
        String raw = edtAnswer.getText().toString();
        String input = "C".equals(mode) ? englishNormal(raw) : AnswerMatcher.normalize(raw);
        boolean ok = "C".equals(mode)
                ? englishMatchesByMeaning(input, current)
                : matchesChinese(input);
        if ("B".equals(mode) && baseWord != null) showBase(false);
        applyIdleWeight();
        answeredCurrent = true;
        boolean weightFrozen = noWeight();
        if (ok) {
            if (!weightFrozen) current.weight = Math.max(0, current.weight * 0.8);
            correct++;
            detail.append(current.word).append(" 正确\n");
            lastResult = "OK";
            showResult(Result.OK);
        } else {
            if (!input.isEmpty() && !current.wrongInputs.contains(input)) current.wrongInputs.add(input);
            if (!weightFrozen) current.weight = Math.min(1, current.weight + (1 - current.weight) * 0.5);
            wrong++;
            detail.append(current.word).append(" 错误：").append(input).append("\n");
            lastResult = "WRONG";
            showResult(Result.WRONG);
        }
        if (!weightFrozen) db.updateWord(current);
        updateWeightLabel();
        saveSession();
    }

    private boolean matchesChinese(String input) {
        List<String> accepted = new ArrayList<>(current.allMeanings());
        accepted.addAll(current.allSynonyms());
        return AnswerMatcher.matches(input, accepted);
    }

    private static String englishNormal(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US)
                .replaceAll("[^a-z' -]", "").replaceAll("\\s+", " ").trim();
    }

    /**
     * 中译英判题：题面是中文，正确答案英文词。
     * 先判词形与英文同义词；再按“中文义相同”判——如题面“人”，
     * human / person / people 的中文义都是“人”，输入任一都算对。
     */
    private boolean englishMatchesByMeaning(String input, Word answer) {
        if (input.isEmpty() || answer == null) return false;
        if (englishMatches(input, answer.word)) return true;
        Word typed = db.findWordByWord(input);
        if (typed == null || typed.word.equalsIgnoreCase(answer.word)) return false;
        List<String> a = answer.allMeanings();
        List<String> b = typed.allMeanings();
        for (String x : a) {
            String nx = AnswerMatcher.normalize(x);
            if (nx.isEmpty()) continue;
            for (String y : b) {
                String ny = AnswerMatcher.normalize(y);
                if (ny.isEmpty()) continue;
                if (AnswerMatcher.matches(nx, java.util.Collections.singletonList(ny))) return true;
            }
        }
        return false;
    }

    private static boolean englishMatches(String input, String word) {
        if (input.isEmpty() || word == null) return false;
        String a = EnglishSynonyms.canonical(englishNormal(input));
        String b = EnglishSynonyms.canonical(englishNormal(word));
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        // 高质量英文同义词也判对：如书店答案 bookstore，输入 bookshop 也算对。
        if (EnglishSynonyms.areSynonyms(a, b)) return true;
        return inflectionForms(a).contains(b) || inflectionForms(b).contains(a);
    }

    /** 常见屈折变化；双向比较，避免答案 stopped 时输入 stop 被判错。 */
    private static Set<String> inflectionForms(String b) {
        Set<String> forms = new HashSet<>();
        forms.add(b + "s");
        forms.add(b + "es");
        forms.add(b + "d");
        forms.add(b + "ed");
        forms.add(b + "ing");
        if (b.endsWith("e")) {
            forms.add(b.substring(0, b.length() - 1) + "ing");
            forms.add(b.substring(0, b.length() - 1) + "ed");
        }
        if (b.endsWith("y") && b.length() > 2) {
            forms.add(b.substring(0, b.length() - 1) + "ies");
            forms.add(b.substring(0, b.length() - 1) + "ied");
        }
        if (b.length() > 2 && b.charAt(b.length() - 1) == b.charAt(b.length() - 2)
                && !"aeiou".contains(String.valueOf(b.charAt(b.length() - 1)))) {
            forms.add(b.substring(0, b.length() - 1) + "ed");
            forms.add(b.substring(0, b.length() - 1) + "ing");
        }
        return forms;
    }

    private void skipAnswer() {
        if (answeredCurrent || current == null) return;
        applyIdleWeight();
        answeredCurrent = true;
        boolean weightFrozen = noWeight();
        if (!weightFrozen) current.weight = Math.min(1, current.weight + (1 - current.weight) * 0.6);
        skipped++;
        if (!weightFrozen) db.updateWord(current);
        detail.append(current.word).append(" 不会\n");
        lastResult = "SKIP";
        updateWeightLabel();
        showResult(Result.SKIP);
        saveSession();
    }

    private enum Result {OK, WRONG, SKIP}

    private void showResult(Result result) {
        switch (result) {
            case OK:
                txtMark.setText("✓");
                txtMark.setBackgroundResource(R.drawable.badge_ok);
                txtMark.setTextColor(0xFFFFFFFF);
                break;
            case WRONG:
                txtMark.setText("✗");
                txtMark.setBackgroundResource(R.drawable.badge_wrong);
                txtMark.setTextColor(0xFFFFFFFF);
                break;
            default:
                txtMark.setText("—");
                txtMark.setBackgroundResource(R.drawable.badge_skip);
                txtMark.setTextColor(0xFFFFFFFF);
                break;
        }
        txtMark.setVisibility(View.VISIBLE);
        setInputPadding(50);
        txtAnswer.setText(meaningSpan());
        CharSequence example = exampleSpan();
        txtExample.setText(example);
        txtExample.setVisibility(example == null ? View.GONE : View.VISIBLE);
        answerCard.setVisibility(View.VISIBLE);
        updateVariantCard();
        btnNext.setVisibility(View.VISIBLE);
        btnDontKnow.setVisibility(View.GONE);
        btnCheck.setVisibility(View.GONE);
        edtAnswer.setEnabled(false);
        // 收起键盘，让释义和例句有足够空间完整显示；下一题会自动重新聚焦并弹出键盘。
        hideKeyboard();
        applyScale();
    }

    private void setInputPadding(int rightDp) {
        float density = getResources().getDisplayMetrics().density;
        edtAnswer.setPadding(Math.round(12 * density), edtAnswer.getPaddingTop(),
                Math.round(rightDp * density), edtAnswer.getPaddingBottom());
    }

    /** 原型辨析答案框下方：仅列出该词的变形词与正确翻译，与答案同时出现。 */
    private void updateVariantCard() {
        if (variantCard == null || txtVariants == null) return;
        if (!"A".equals(mode) || current == null) {
            variantCard.setVisibility(View.GONE);
            return;
        }
        List<Word> variants = db.variantsWithRelated(current);
        if (variants.isEmpty()) {
            variantCard.setVisibility(View.GONE);
            return;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        appendLabel(sb, "变形词");
        // 两列对齐：英文靠左，中文释义从同一列开始；按最长变形词动态计算列宽。
        android.graphics.Paint paint = txtVariants.getPaint();
        float maxWordWidth = 0f;
        for (Word v : variants) {
            if (v.word != null) maxWordWidth = Math.max(maxWordWidth, paint.measureText(v.word));
        }
        int indent = Math.round(maxWordWidth)
                + Math.round(14 * getResources().getDisplayMetrics().density);
        for (Word v : variants) {
            sb.append('\n');
            int start = sb.length();
            sb.append(v.word).append('\t');
            String[] lines = v.meaningDisplay().split("\\n");
            if (lines.length == 0) lines = new String[]{""};
            sb.append(lines[0]);
            for (int i = 1; i < lines.length; i++) sb.append("\n\t").append(lines[i]);
            sb.setSpan(new android.text.style.TabStopSpan.Standard(indent),
                    start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        txtVariants.setText(sb);
        variantCard.setVisibility(View.VISIBLE);
    }

    /** 释义：标题一行，按词性换行显示。 */
    private CharSequence meaningSpan() {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if ("C".equals(mode)) {
            appendLabel(sb, "正确答案");
            sb.append('\n').append(current.word).append('\n').append(current.meaningDisplay());
            // 题面中文意义的英文同义词：意思相近即可，输入它们也判对。
            List<String> enSyn = EnglishSynonyms.synonymsFor(current.word);
            if (!enSyn.isEmpty()) {
                StringBuilder line = new StringBuilder("英文同义词：");
                for (int i = 0; i < enSyn.size(); i++) {
                    if (i > 0) line.append("、");
                    line.append(enSyn.get(i));
                }
                sb.append('\n').append(line);
            }
        } else {
            appendLabel(sb, "正确翻译");
            sb.append('\n').append(current.meaningDisplay());
        }
        // 近义词、反义词与偏义随正确翻译一起出现，偏义带虚线下划线。
        WordDisplay.appendExtras(sb, current, WordDisplay.checked(this));
        return sb;
    }

    /** 例句：英文一行、中文一行；变形词没有自己的例句时回退到原型例句。 */
    private CharSequence exampleSpan() {
        Word source = exampleSource();
        if (source == null || !source.hasExample()) return null;
        SpannableStringBuilder sb = new SpannableStringBuilder();
        appendLabel(sb, source == current ? "例句" : "原型例句");
        sb.append('\n');
        int start = sb.length();
        sb.append(source.exampleSentence());
        sb.setSpan(new StyleSpan(Typeface.ITALIC), start, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        String cn = source.exampleTranslationText();
        if (!cn.isEmpty()) sb.append('\n').append(cn);
        return sb;
    }

    private Word exampleSource() {
        if (current == null) return null;
        if (current.hasExample()) return current;
        if (baseWord != null && baseWord.hasExample()) return baseWord;
        return null;
    }

    private void appendLabel(SpannableStringBuilder sb, String label) {
        int start = sb.length();
        sb.append(label);
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int color = ViewUtil.resolveColor(this, R.attr.colorAccentCustom);
        sb.setSpan(new ForegroundColorSpan(color), start, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void nextQuestion() {
        if (finished) return;
        answered++;
        if (!timeMode && answered >= targetValue) {
            finishTest(false);
            return;
        }
        showQuestion();
    }

    private void speakWord() {
        if (current == null) return;
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            Toast.makeText(this, "媒体音量为 0，请先调大音量", Toast.LENGTH_SHORT).show();
        }
        speakRequestedByUser = true;
        // 保持一小段时间，让 TTS 的异步错误回调也能弹出提示；自动朗读不会触发弹窗。
        handler.postDelayed(() -> speakRequestedByUser = false, 2000);
        boolean started = speech.speak(current.word);
        if (!started) {
            speakRequestedByUser = false;
            if (speech.isUnavailable()) {
                showSpeechDialog(speech.reason());
            } else {
                Toast.makeText(this, "语音引擎正在准备，稍后会朗读", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showSpeechDialog(String reason) {
        new AlertDialog.Builder(this)
                .setTitle("朗读不可用")
                .setMessage((reason == null || reason.isEmpty() ? "系统语音引擎没有响应。" : reason)
                        + "\n\n请在系统「文字转语音」设置中确认：\n"
                        + "1. 已安装并选中一个语音引擎；\n"
                        + "2. 已下载英语语音数据；\n"
                        + "3. 媒体音量不为 0。")
                .setPositiveButton("打开语音设置", (d, w) -> Speech.openTtsSettings(this))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void openWordSettings() {
        if (current == null) return;
        View v = getLayoutInflater().inflate(R.layout.dialog_word_weight, null);
        SeekBar sb = v.findViewById(R.id.seekWeight);
        TextView label = v.findViewById(R.id.txtWeightValue);
        EditText number = v.findViewById(R.id.edtWeightNumber);
        sb.setProgress((int) (current.weight * 100));
        label.setText((int) (current.weight * 100) + "%");
        number.setText(String.valueOf((int) (current.weight * 100)));
        final double[] chosen = {current.weight};
        final boolean[] syncing = {false};
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean f) {
                if (syncing[0]) return;
                chosen[0] = p / 100.0;
                label.setText(p + "%");
                syncing[0] = true;
                number.setText(String.valueOf(p));
                number.setSelection(number.length());
                syncing[0] = false;
            }

            public void onStartTrackingTouch(SeekBar s) {
            }

            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        number.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (syncing[0]) return;
                try {
                    double p = Double.parseDouble(s.toString().trim());
                    p = Math.max(0, Math.min(100, p));
                    chosen[0] = p / 100.0;
                    label.setText((int) p + "%");
                    syncing[0] = true;
                    sb.setProgress((int) p);
                    syncing[0] = false;
                } catch (Exception ignored) {
                }
            }

            public void afterTextChanged(android.text.Editable s) {
            }
        });
        new AlertDialog.Builder(this)
                .setTitle("调节本词权重")
                .setView(v)
                .setPositiveButton("保存", (d, w) -> {
                    current.weight = chosen[0];
                    startWeight = current.weight;
                    db.updateWeight(current.id, current.weight);
                    updateWeightLabel();
                    saveSession();
                })
                .setNegativeButton("取消", null)
                .setNeutralButton("退出测试", (d, w) -> finishTest(true))
                .show();
    }

    private void finishTest(boolean interrupted) {
        if (finished) return;
        finished = true;
        handler.removeCallbacks(ticker);
        if (interrupted && current != null && !answeredCurrent && !noWeight()) {
            // 只回滚尚未作答的当前题，已回答的题目权重照常保留。
            current.weight = startWeight;
            db.updateWeight(current.id, current.weight);
            current.cooldown = Math.max(0, current.cooldown - 1);
            db.updateWord(current);
            updateWeightLabel();
        }
        if (interrupted) {
            showRetentionDialog();
        } else {
            finalizeTest(false);
        }
    }

    private void showRetentionDialog() {
        hideKeyboard();
        String msg = "当前已完成 " + answered + " 题，正确 " + correct
                + "、错误 " + wrong + "、不会 " + skipped + "。\n"
                + "继续测试会回到当前题目，本题权重不会计入；也可以结束并查看汇总。";
        new AlertDialog.Builder(this)
                .setTitle("要结束本次测试吗？")
                .setMessage(msg)
                .setPositiveButton("继续测试", (d, w) -> resumeTest())
                .setNegativeButton("结束并查看汇总", (d, w) -> finalizeTest(true))
                .setCancelable(false)
                .show();
    }

    private void resumeTest() {
        finished = false;
        handler.removeCallbacks(ticker);
        if (timeMode) updateCountdown();
        if (!answeredCurrent) {
            edtAnswer.setEnabled(true);
            focusAnswer();
        }
        handler.postDelayed(ticker, 1000);
    }

    private void finalizeTest(boolean interrupted) {
        finished = true;
        handler.removeCallbacks(ticker);
        QuizSession.clear(this);
        if (btnQuizReview != null) btnQuizReview.setEnabled(false);
        if (!retest) db.decrementCooldowns();
        int seconds = (int) ((System.currentTimeMillis() - startTime) / 1000);
        Db.HistoryRecord h = new Db.HistoryRecord();
        h.ts = Prefs.nowString();
        h.mode = retest ? "R" : mode;
        h.target = retest ? ("重测 · 全部 " + targetValue + " 题")
                : (timeMode ? ("时长 " + targetValue + " 分钟") : ("题量 " + targetValue + " 题"));
        h.total = answered;
        h.correct = correct;
        h.wrong = wrong;
        h.skipped = skipped;
        h.seconds = seconds;
        h.interrupted = interrupted;
        h.detail = detail.toString();
        // 本轮一道题都没答就退出，不写入历史记录，避免产生空记录。
        if (answered > 0) db.insertHistory(h);

        hideKeyboard();

        View rv = getLayoutInflater().inflate(R.layout.dialog_result, null);
        int attempts = correct + wrong + skipped;
        int pct = attempts == 0 ? 0 : (int) Math.round(correct * 100.0 / attempts);
        String title;
        String rateText;
        int icon;
        if (pct >= 80) {
            title = "表现优秀！";
            rateText = "正确率 " + pct + "% · 继续保持";
            icon = R.drawable.ic_trophy;
        } else if (pct >= 50) {
            title = "表现良好";
            rateText = "正确率 " + pct + "% · 再接再厉";
            icon = R.drawable.ic_star;
        } else {
            title = "还需多练习";
            rateText = "正确率 " + pct + "% · 慢慢来，会越来越熟";
            icon = R.drawable.ic_book;
        }
        if (interrupted) title = title + "（已中断）";
        ((ImageView) rv.findViewById(R.id.imgResult)).setImageResource(icon);
        ((TextView) rv.findViewById(R.id.txtResultTitle)).setText(title);
        ((TextView) rv.findViewById(R.id.txtResultRate)).setText(rateText);
        ((TextView) rv.findViewById(R.id.txtTotalTime)).setText("总耗时\n" + Prefs.formatSeconds(seconds));
        ((TextView) rv.findViewById(R.id.txtTotalCount)).setText("完成题目\n" + answered + " 题");
        ((TextView) rv.findViewById(R.id.txtCorrect)).setText("正确\n" + correct);
        ((TextView) rv.findViewById(R.id.txtWrong)).setText("错误\n" + wrong);
        ((TextView) rv.findViewById(R.id.txtSkipped)).setText("不会\n" + skipped);
        setBarWeight(rv, R.id.barCorrect, correct);
        setBarWeight(rv, R.id.barWrong, wrong);
        setBarWeight(rv, R.id.barSkipped, skipped);
        ViewUtil.scaleAll(rv, this);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(rv)
                .setCancelable(false)
                .create();
        rv.findViewById(R.id.btnResultDone).setOnClickListener(v -> finish());
        dialog.show();
    }

    private void setBarWeight(View root, int id, int value) {
        View bar = root.findViewById(id);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, value));
        bar.setLayoutParams(lp);
    }

    private static final Pattern DETAIL_LINE = Pattern.compile("^(.+?)\\s+(正确|错误：(.*)|不会)$");

    /** 从本轮明细中提取已答题目：{单词, 结果, 错写输入}，顺序即作答顺序。 */
    private List<String[]> reviewItems() {
        List<String[]> items = new ArrayList<>();
        for (String line : detail.toString().split("\n")) {
            Matcher m = DETAIL_LINE.matcher(line.trim());
            if (!m.matches()) continue;
            String status = m.group(2);
            String input = m.group(3) == null ? "" : m.group(3);
            items.add(new String[]{m.group(1), status, input});
        }
        return items;
    }

    private void pauseReviewTimer() {
        if (reviewPaused) return;
        reviewPaused = true;
        pauseAt = System.currentTimeMillis();
        handler.removeCallbacks(ticker);
        hideKeyboard();
    }

    private void resumeReviewTimer() {
        if (!reviewPaused) return;
        reviewPaused = false;
        long delta = System.currentTimeMillis() - pauseAt;
        endTime += delta;
        questionStartTime += delta;
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, 1000);
        if (timeMode) updateCountdown();
    }

    /** 左下角菜单：只回看已答题目，显示正确释义；不提供跳转到后续题目的入口。 */
    private void openReview() {
        if (finished || current == null) return;
        final List<String[]> items = reviewItems();
        if (items.isEmpty()) {
            Toast.makeText(this, "还没有已答题目", Toast.LENGTH_SHORT).show();
            return;
        }
        pauseReviewTimer();
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            String[] it = items.get(i);
            String mark = "正确".equals(it[1]) ? "✓" : ("不会".equals(it[1]) ? "—" : "✗");
            labels[i] = (i + 1) + ". " + mark + "  " + it[0]
                    + (it[2].isEmpty() ? "" : "  （作答：" + it[2] + "）");
        }
        new AlertDialog.Builder(this)
                .setTitle("已答题目回看 · 共 " + items.size() + " 题")
                .setItems(labels, (d, which) -> showReviewWord(items.get(which)))
                .setNegativeButton("关闭", null)
                .setOnDismissListener(d -> resumeReviewTimer())
                .show();
    }

    private void showReviewWord(String[] item) {
        Word w = db.findWordByWord(item[0]);
        if (w == null) return;
        View v = getLayoutInflater().inflate(R.layout.dialog_review_word, null);
        ((TextView) v.findViewById(R.id.txtRvWord)).setText(w.word);
        ((TextView) v.findViewById(R.id.txtRvPhonetic)).setText(w.phonetic == null ? "" : w.phonetic);
        ((TextView) v.findViewById(R.id.txtRvResult)).setText(
                "正确".equals(item[1]) ? "✓ 正确" : ("不会".equals(item[1]) ? "— 不会" : "✗ 错误"));
        TextView inp = v.findViewById(R.id.txtRvInput);
        if (item[2] != null && !item[2].isEmpty()) {
            inp.setText("你的作答：" + item[2]);
            inp.setVisibility(View.VISIBLE);
        }
        ((TextView) v.findViewById(R.id.txtRvAnswerTitle)).setText(
                "C".equals(mode) ? "正确答案" : "正确翻译");
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if ("C".equals(mode)) sb.append(w.word).append('\n').append(w.meaningDisplay());
        else sb.append(w.meaningDisplay());
        WordDisplay.appendExtras(sb, w, WordDisplay.checked(this));
        ((TextView) v.findViewById(R.id.txtRvAnswer)).setText(sb);
        Word ex = w.hasExample() ? w : (w.baseId != null ? db.findWord(w.baseId) : null);
        TextView txtEx = v.findViewById(R.id.txtRvExample);
        if (ex != null && ex.hasExample()) {
            StringBuilder es = new StringBuilder("例句：").append(ex.exampleSentence());
            String cn = ex.exampleTranslationText();
            if (!cn.isEmpty()) es.append('\n').append(cn);
            txtEx.setText(es);
            txtEx.setVisibility(View.VISIBLE);
        }
        if ("A".equals(mode)) {
            List<Word> variants = db.variantsWithRelated(w);
            if (!variants.isEmpty()) {
                StringBuilder vs = new StringBuilder("变形词");
                for (Word vw : variants) vs.append('\n').append(vw.word).append("  ").append(vw.meaningDisplay());
                ((TextView) v.findViewById(R.id.txtRvVariants)).setText(vs);
                v.findViewById(R.id.txtRvVariants).setVisibility(View.VISIBLE);
            }
        }
        ViewUtil.scaleAll(v, this);
        new AlertDialog.Builder(this).setView(v).setPositiveButton("关闭", null).show();
    }

    @Override
    protected void onPause() {
        saveSession();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        // 旋转重建不算退出，保留缓存；真正离开答题页时清理缓存。
        if (!isChangingConfigurations()) QuizSession.clear(this);
        if (speech != null) speech.shutdown();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        finishTest(true);
    }
}
