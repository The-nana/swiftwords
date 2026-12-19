package com.swiftwords.app;

import android.app.AlertDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 新增/编辑单词的统一弹窗。编辑时不改单词拼写，只改释义、例句、权重和错词。 */
public final class WordDialog {

    public interface OnSaved {
        void onSaved(Word word);
    }

    private static final Pattern POS = Pattern.compile(
            "(?<![A-Za-z])(n|v|vt|vi|adj|adv|prep|conj|pron|art|num|int|phr|aux|abbr|det|excl)\\.\\s*",
            Pattern.CASE_INSENSITIVE);

    private WordDialog() {
    }

    public static void showAdd(Context context, Db db, String prefillWord, OnSaved onSaved) {
        show(context, db, null, prefillWord, onSaved);
    }

    public static void showEdit(Context context, Db db, Word word, OnSaved onSaved) {
        show(context, db, word, null, onSaved);
    }

    private static void show(Context context, Db db, Word word, String prefillWord, OnSaved onSaved) {
        boolean edit = word != null;
        final Word[] saved = {word};
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_word_edit, null);
        EditText wordInput = view.findViewById(R.id.edtWord);
        EditText phoneticInput = view.findViewById(R.id.edtPhonetic);
        EditText meaningInput = view.findViewById(R.id.edtMeaning);
        EditText exampleInput = view.findViewById(R.id.edtExample);
        EditText translationInput = view.findViewById(R.id.edtExampleTranslation);
        LinearLayout boxWeight = view.findViewById(R.id.boxWeight);
        LinearLayout boxWrong = view.findViewById(R.id.boxWrong);
        SeekBar seek = view.findViewById(R.id.seekEditWeight);
        TextView weightLabel = view.findViewById(R.id.txtEditWeightValue);
        EditText weightNumber = view.findViewById(R.id.edtEditWeightNumber);
        EditText wrongInputs = view.findViewById(R.id.edtWrongInputs);

        final double[] chosen = {Db.BASE_WEIGHT};
        if (edit) {
            wordInput.setVisibility(View.GONE);
            phoneticInput.setText(word.phonetic == null ? "" : word.phonetic);
            meaningInput.setText(containsCjk(word.meaningRaw) ? word.meaningRaw : word.meaningText());
            exampleInput.setText(word.example == null ? "" : word.example);
            translationInput.setText(word.exampleTranslation == null ? "" : word.exampleTranslation);
            boxWeight.setVisibility(View.VISIBLE);
            boxWrong.setVisibility(View.VISIBLE);
            chosen[0] = word.weight;
            seek.setProgress((int) (word.weight * 100));
            weightLabel.setText((int) (word.weight * 100) + "%");
            weightNumber.setText(String.valueOf((int) (word.weight * 100)));
            StringBuilder joined = new StringBuilder();
            for (String s : word.wrongInputs) {
                if (joined.length() > 0) joined.append("，");
                joined.append(s);
            }
            wrongInputs.setText(joined.toString());
        } else {
            wordInput.setVisibility(View.VISIBLE);
            if (prefillWord != null) wordInput.setText(prefillWord);
            boxWeight.setVisibility(View.GONE);
            boxWrong.setVisibility(View.GONE);
            chosen[0] = Db.BASE_WEIGHT;
        }

        final boolean[] syncing = {false};
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean f) {
                if (syncing[0]) return;
                chosen[0] = p / 100.0;
                weightLabel.setText(p + "%");
                syncing[0] = true;
                weightNumber.setText(String.valueOf(p));
                weightNumber.setSelection(weightNumber.length());
                syncing[0] = false;
            }

            public void onStartTrackingTouch(SeekBar s) {
            }

            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        weightNumber.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (syncing[0]) return;
                try {
                    double p = Double.parseDouble(s.toString().trim());
                    p = Math.max(0, Math.min(100, p));
                    chosen[0] = p / 100.0;
                    weightLabel.setText((int) p + "%");
                    syncing[0] = true;
                    seek.setProgress((int) p);
                    syncing[0] = false;
                } catch (Exception ignored) {
                }
            }

            public void afterTextChanged(android.text.Editable s) {
            }
        });

        ViewUtil.scaleAll(view, context);
        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(edit ? "编辑：" + word.word : "新增单词")
                .setView(view)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null);
        if (edit) {
            builder.setNeutralButton("删除", null);
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            if (edit) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                String kind = "user".equals(word.source) ? "新增词" : "内置词";
                String tip = "user".equals(word.source)
                        ? "确定删除这个新增词？此操作不可撤销。"
                        : "确定删除这个内置词？它会先隐藏起来，可在「设置 → 词库与词条 → 恢复隐藏词」里恢复。";
                new AlertDialog.Builder(context)
                        .setTitle("删除" + kind + "：" + word.word)
                        .setMessage(tip)
                        .setPositiveButton("确定删除", (dd, ww) -> {
                            String msg = db.deleteWord(word);
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
                            dialog.dismiss();
                            if (onSaved != null) onSaved.onSaved(null);
                        })
                        .setNegativeButton("取消", null)
                        .show();
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String enteredWord = wordInput.getText().toString().trim();
                    String meaning = meaningInput.getText().toString().trim();
                    if (!edit && enteredWord.isEmpty()) {
                        Toast.makeText(context, "请输入英文单词", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!edit && !enteredWord.matches("[A-Za-z][A-Za-z' .-]*")) {
                        Toast.makeText(context, "单词只能输入英文字母、空格、连字符或撇号", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (meaning.isEmpty()) {
                        Toast.makeText(context, "请输入正确意义", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!edit && db.findWordByWord(enteredWord) != null) {
                        Toast.makeText(context, "词库中已有这个单词", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String phonetic = phoneticInput.getText().toString().trim();
                    String example = exampleInput.getText().toString().trim();
                    String translation = translationInput.getText().toString().trim();

                    if (edit) {
                        word.phonetic = phonetic;
                        word.meaningRaw = meaning;
                        word.meanings = parseMeanings(meaning);
                        word.example = example;
                        word.exampleTranslation = translation;
                        word.weight = chosen[0];
                        word.modified = true;
                        word.wrongInputs.clear();
                        for (String s : wrongInputs.getText().toString().split("[,，;；]")) {
                            if (!s.trim().isEmpty()) word.wrongInputs.add(s.trim());
                        }
                        word.invalidateDisplayCache();
                        db.updateWord(word);
                    } else {
                        Word w = new Word();
                        w.id = "u_" + UUID.randomUUID().toString().replace("-", "");
                        w.word = enteredWord;
                        w.phonetic = phonetic;
                        w.baseId = null;
                        w.isBase = true;
                        w.meanings = parseMeanings(meaning);
                        w.meaningRaw = meaning;
                        w.example = example;
                        w.exampleTranslation = translation;
                        w.pos = firstPos(meaning);
                        w.source = "user";
                        w.day = 0;
                        w.weight = Db.BASE_WEIGHT;
                        w.modified = true;
                        w.wrongInputs = new ArrayList<>();
                        w.cooldown = 0;
                        db.insertWord(w);
                        saved[0] = w;
                    }
                    dialog.dismiss();
                    Toast.makeText(context, edit ? "已保存" : "已新增", Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.onSaved(saved[0]);
                });
        });
        dialog.show();
    }

    static List<String> parseMeanings(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        String stripped = POS.matcher(raw).replaceAll("");
        for (String part : stripped.split("[；;，,、/\\n]+")) {
            String text = part.replaceAll("[（）()《》【】\\[\\]！!？?]", "")
                    .replace("\u3000", " ")
                    .trim();
            if (!text.isEmpty() && !out.contains(text)) out.add(text);
        }
        if (out.isEmpty()) out.add(raw.trim());
        return out;
    }

    static String firstPos(String raw) {
        if (raw == null) return "";
        Matcher m = POS.matcher(raw);
        if (!m.find()) return "";
        String p = m.group(1).toLowerCase(Locale.ROOT);
        return "vt".equals(p) || "vi".equals(p) ? "v" : p;
    }

    private static boolean containsCjk(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') return true;
        }
        return false;
    }
}

