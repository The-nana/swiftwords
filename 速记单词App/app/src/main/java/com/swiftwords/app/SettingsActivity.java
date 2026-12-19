package com.swiftwords.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 设置一级入口：分类列表，点击进入对应二级页面。 */
public class SettingsActivity extends BaseActivity {

    private static final String[] KEYS = {"general", "theme", "speech", "lexicon", "data", "lab", "about"};
    private static final String[] TITLES = {"常规", "主题与背景", "语音朗读", "词库与词条", "导入导出", "实验室", "关于"};
    private static final String[] SUBTITLES = {
            "字体大小、题面字号、顶部偏移",
            "主题配色、背景图片、自动切换",
            "引擎、语速、发音前等待、模型加载",
            "新增词管理、隐藏词恢复与彻底删除",
            "权重 / 修改词 / 历史 / 全部数据",
            "停顿、任意文本朗读、导出 WAV",
            "使用说明与版本信息"
    };
    private static final int[] ICONS = {
            android.R.drawable.ic_menu_manage,
            android.R.drawable.ic_menu_gallery,
            android.R.drawable.ic_btn_speak_now,
            android.R.drawable.ic_menu_edit,
            android.R.drawable.ic_menu_upload,
            android.R.drawable.ic_menu_compass,
            android.R.drawable.ic_dialog_info
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setLayout(R.layout.activity_settings_home);
        LinearLayout list = findViewById(R.id.lstSettingsCategories);
        int dp = Math.round(getResources().getDisplayMetrics().density);
        for (int i = 0; i < KEYS.length; i++) {
            final int pos = i;
            View v = getLayoutInflater().inflate(R.layout.item_settings_category, list, false);
            ((ImageView) v.findViewById(R.id.categoryIcon)).setImageResource(ICONS[i]);
            ((TextView) v.findViewById(R.id.categoryTitle)).setText(TITLES[i]);
            ((TextView) v.findViewById(R.id.categorySubtitle)).setText(SUBTITLES[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 8 * dp;
            v.setLayoutParams(lp);
            v.setOnClickListener(x -> {
                Intent intent;
                if ("lab".equals(KEYS[pos])) {
                    intent = new Intent(this, LabActivity.class);
                } else if ("lexicon".equals(KEYS[pos])) {
                    // 需求四：词库与词条直接合并进词库修改管理页，不再多一层二级菜单。
                    intent = new Intent(this, LexiconManageActivity.class);
                } else {
                    intent = new Intent(this, SettingsDetailActivity.class);
                    intent.putExtra("category", KEYS[pos]);
                }
                startActivity(intent);
            });
            list.addView(v);
        }
    }
}
