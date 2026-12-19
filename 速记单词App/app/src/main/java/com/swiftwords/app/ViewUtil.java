package com.swiftwords.app;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.WeakHashMap;

public class ViewUtil {
    private static final WeakHashMap<TextView, Float> BASE = new WeakHashMap<>();

    public static void scaleAll(View v, Context c) {
        if (v == null) return;
        float global = Prefs.fontScale(c) / 100f;
        float question = Prefs.questionFontScale(c) / 100f;
        // 窄屏（如 480dp 宽）自动略缩字体，避免换行拥挤；平板不缩。
        float widthDp = c.getResources().getDisplayMetrics().widthPixels
                / c.getResources().getDisplayMetrics().density;
        if (widthDp < 480) {
            global *= 0.92f;
            question *= 0.92f;
        }
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            Float b = BASE.get(tv);
            if (b == null) {
                b = tv.getTextSize() / tv.getResources().getDisplayMetrics().scaledDensity;
                if (b <= 0) b = 14f;
                BASE.put(tv, b);
            }
            boolean isQuestion = "question".equals(tv.getTag());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, b * global * (isQuestion ? question : 1f));
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) scaleAll(g.getChildAt(i), c);
        }
    }

    public static void reset() {
        BASE.clear();
    }

    public static float resolve(Context c, int attr) {
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(attr, tv, true);
        return tv.data;
    }

    public static int resolveColor(Context c, int attr) {
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(attr, tv, true);
        return tv.data;
    }
}
