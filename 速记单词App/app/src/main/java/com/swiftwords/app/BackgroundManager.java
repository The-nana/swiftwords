package com.swiftwords.app;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class BackgroundManager {
    public static final String SCOPE_MAIN = "main";
    public static final String SCOPE_QUIZ = "quiz";
    public static final String SCOPE_OTHER = "other";

    public static void apply(Activity activity, String scope) {
        if (activity == null || activity.getWindow() == null) return;
        View decor = activity.getWindow().getDecorView();
        Drawable bg = choose(activity, scope);
        decor.setBackground(bg);
        applyDecor(activity, decor);
    }

    private static Drawable choose(Activity a, String scope) {
        if (Prefs.autoBgEnabled(a)) {
            List<String> choices = new ArrayList<>();
            choices.add("grad_soft");
            choices.add("grad_vivid");
            choices.add("grad_simple");
            if (hasImage(Prefs.mainBgPath(a))) choices.add(SCOPE_MAIN);
            if (hasImage(Prefs.quizBgPath(a))) choices.add(SCOPE_QUIZ);
            int interval = Math.max(10, Prefs.autoBgInterval(a));
            int idx = (int) ((System.currentTimeMillis() / 1000L / interval) % choices.size());
            String pick = choices.get(Math.max(0, idx));
            if (SCOPE_MAIN.equals(pick)) return image(a, Prefs.mainBgPath(a));
            if (SCOPE_QUIZ.equals(pick)) return image(a, Prefs.quizBgPath(a));
            return gradient(pick);
        }
        if (SCOPE_MAIN.equals(scope) && "image".equals(Prefs.mainBgMode(a))
                && hasImage(Prefs.mainBgPath(a))) {
            return image(a, Prefs.mainBgPath(a));
        }
        if (SCOPE_QUIZ.equals(scope) && "image".equals(Prefs.quizBgMode(a))
                && hasImage(Prefs.quizBgPath(a))) {
            return image(a, Prefs.quizBgPath(a));
        }
        return gradient(Prefs.theme(a));
    }

    private static boolean hasImage(String path) {
        return path != null && path.length() > 0 && new File(path).exists();
    }

    private static Drawable gradient(String theme) {
        int[] colors;
        if ("vivid".equals(theme)) {
            colors = new int[]{0xFFFFE8D6, 0xFFFFF8E1, 0xFFDDF7F0};
        } else if ("simple".equals(theme)) {
            colors = new int[]{0xFFFFFFFF, 0xFFFAFAFA, 0xFFFFFFFF};
        } else {
            colors = new int[]{0xFFF6F2FF, 0xFFFDF7FA, 0xFFEFF7FB};
        }
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
    }

    private static Drawable image(Activity a, String path) {
        try {
            DisplayMetrics dm = new DisplayMetrics();
            a.getWindowManager().getDefaultDisplay().getMetrics(dm);
            int targetW = Math.max(320, dm.widthPixels);
            int targetH = Math.max(480, dm.heightPixels);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            int sample = 1;
            while (bounds.outWidth / sample > targetW * 2
                    || bounds.outHeight / sample > targetH * 2) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap src = BitmapFactory.decodeFile(path, opts);
            if (src == null) return gradient(Prefs.theme(a));
            float scale = Math.max(targetW * 1f / src.getWidth(), targetH * 1f / src.getHeight());
            int sw = Math.max(1, Math.round(src.getWidth() * scale));
            int sh = Math.max(1, Math.round(src.getHeight() * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(src, sw, sh, true);
            int left = Math.max(0, (sw - targetW) / 2);
            int top = Math.max(0, (sh - targetH) / 2);
            Bitmap crop = Bitmap.createBitmap(scaled, left, top,
                    Math.min(targetW, sw - left), Math.min(targetH, sh - top));
            Resources res = a.getResources();
            return new BitmapDrawable(res, crop);
        } catch (Exception e) {
            return gradient(Prefs.theme(a));
        }
    }

    private static void applyDecor(Activity a, View decor) {
        if (!(decor instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) decor;
        DecorView view = null;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (child instanceof DecorView) {
                view = (DecorView) child;
                break;
            }
        }
        if (!Prefs.decorEnabled(a)) {
            if (view != null) vg.removeView(view);
            return;
        }
        if (view == null) {
            view = new DecorView(a);
            view.setId(R.id.bg_decor_view);
            view.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            vg.addView(view, 0);
        } else if (vg.indexOfChild(view) != 0) {
            vg.removeView(view);
            vg.addView(view, 0);
        }
        int color = ViewUtil.resolveColor(a, R.attr.colorAccentCustom);
        view.configure(Prefs.decorKind(a), Prefs.decorDensity(a), color);
    }
}
