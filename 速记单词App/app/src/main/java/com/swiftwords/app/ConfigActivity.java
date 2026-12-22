package com.swiftwords.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class ConfigActivity extends BaseActivity {
    private String mode;
    private String kind;
    private int value;
    private final List<Button> timeButtons = new ArrayList<>();
    private final List<Button> countButtons = new ArrayList<>();
    private Button selectedButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_config);
        mode = getIntent().getStringExtra("mode");
        if (mode == null) mode = "A";
        String title = "A".equals(mode) ? "原形辨析"
                : ("B".equals(mode) ? "变形辨析"
                : ("C".equals(mode) ? "中译英" : "日期复习"));
        ((TextView) findViewById(R.id.txtTitle)).setText(title);

        int[] times = {1, 5, 10, 20};
        int[] counts = {10, 20, 50, 100};
        ViewGroup timeRow = findViewById(R.id.rowTime);
        ViewGroup countRow = findViewById(R.id.rowCount);
        for (int i = 0; i < times.length; i++) {
            Button b = makeButton(times[i] + "分钟", times[i], true);
            timeRow.addView(b);
            timeButtons.add(b);
        }
        Button customTime = makeButton("自定义", 0, true);
        timeRow.addView(customTime);
        timeButtons.add(customTime);
        for (int c : counts) {
            Button b = makeButton(c + "个", c, false);
            countRow.addView(b);
            countButtons.add(b);
        }
        Button customCount = makeButton("自定义", 0, false);
        countRow.addView(customCount);
        countButtons.add(customCount);

        findViewById(R.id.btnStart).setOnClickListener(v -> start());
        highlight();
    }

    private Button makeButton(String text, int val, boolean isTime) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setBackgroundResource(R.drawable.chip_bg);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(4, 12, 4, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(4, 4, 4, 4);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            if (val > 0) {
                kind = isTime ? "time" : "count";
                value = val;
                selectedButton = b;
                highlight();
            } else {
                askCustom(isTime, b);
            }
        });
        return b;
    }

    private void askCustom(boolean isTime, Button target) {
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint(isTime ? "分钟数" : "题目数量");
        input.setBackgroundResource(R.drawable.input_bg);
        input.setSingleLine(true);
        input.setMinHeight(48);
        input.setPadding(20, 14, 20, 14);
        input.setTextColor(ViewUtil.resolveColor(this, R.attr.textColorCustom));
        input.setHintTextColor(ViewUtil.resolveColor(this, R.attr.textSubColor));
        new AlertDialog.Builder(this)
                .setTitle(isTime ? "自定义时长" : "自定义题量")
                .setView(input)
                .setPositiveButton("确定", (d, w) -> {
                    try {
                        int n = Integer.parseInt(input.getText().toString().trim());
                        if (n <= 0) throw new NumberFormatException();
                        kind = isTime ? "time" : "count";
                        value = n;
                        selectedButton = target;
                        highlight();
                        Toast.makeText(this, isTime ? n + " 分钟" : n + " 题", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(this, "请输入正整数", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void highlight() {
        int normalText = ViewUtil.resolveColor(this, R.attr.textColorCustom);
        for (Button b : timeButtons) {
            boolean on = b == selectedButton;
            b.setBackgroundResource(on ? R.drawable.chip_selected : R.drawable.chip_bg);
            b.setTextColor(on ? 0xFFFFFFFF : normalText);
        }
        for (Button b : countButtons) {
            boolean on = b == selectedButton;
            b.setBackgroundResource(on ? R.drawable.chip_selected : R.drawable.chip_bg);
            b.setTextColor(on ? 0xFFFFFFFF : normalText);
        }
        TextView choice = findViewById(R.id.txtChoice);
        if (choice != null) {
            choice.setText(kind == null ? "尚未选择" :
                    ("time".equals(kind) ? "已选择：时长 " + value + " 分钟" : "已选择：题量 " + value + " 题"));
        }
        applyScale();
    }

    private void start() {
        if (kind == null || value <= 0) {
            Toast.makeText(this, "请先选择时长或题量", Toast.LENGTH_SHORT).show();
            return;
        }
        QuizSession.clear(this);
        Intent i = new Intent(this, QuizActivity.class);
        i.putExtra("sessionId", java.util.UUID.randomUUID().toString());
        i.putExtra("mode", mode);
        i.putExtra("kind", kind);
        i.putExtra("value", value);
        String[] poolWords = getIntent().getStringArrayExtra("poolWords");
        if (poolWords != null) i.putExtra("poolWords", poolWords);
        startActivity(i);
        finish();
    }
}
