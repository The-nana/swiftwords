package com.swiftwords.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;

public abstract class BaseActivity extends Activity {
    private String currentTheme;
    private final Handler bgHandler = new Handler();
    private Runnable bgRunnable;

    private void applyTheme() {
        currentTheme = Prefs.theme(this);
        if ("vivid".equals(currentTheme)) setTheme(R.style.AppTheme_Vivid);
        else if ("simple".equals(currentTheme)) setTheme(R.style.AppTheme_Simple);
        else setTheme(R.style.AppTheme_Soft);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applyTheme();
        super.onCreate(savedInstanceState);
    }

    protected void setLayout(int layoutRes) {
        setContentView(layoutRes);
        applyScale();
        refreshBackground();
    }

    protected void setView(View v) {
        setContentView(v);
        applyScale();
        refreshBackground();
    }

    protected void applyScale() {
        ViewUtil.scaleAll(getWindow().getDecorView(), this);
        applyWindowMetrics();
    }

    protected void applyTopOffset() {
        applyWindowMetrics();
    }

    protected String backgroundScope() {
        return BackgroundManager.SCOPE_OTHER;
    }

    protected void refreshBackground() {
        stopAutoBackground();
        BackgroundManager.apply(this, backgroundScope());
        if (Prefs.autoBgEnabled(this)) {
            final long interval = Math.max(10, Prefs.autoBgInterval(this)) * 1000L;
            bgRunnable = new Runnable() {
                @Override
                public void run() {
                    BackgroundManager.apply(BaseActivity.this, backgroundScope());
                    bgHandler.postDelayed(this, interval);
                }
            };
            bgHandler.postDelayed(bgRunnable, interval);
        }
    }

    private void stopAutoBackground() {
        if (bgRunnable != null) {
            bgHandler.removeCallbacks(bgRunnable);
            bgRunnable = null;
        }
    }

    protected void applyWindowMetrics() {
        final View content = findViewById(android.R.id.content);
        if (content == null) return;
        final float density = getResources().getDisplayMetrics().density;
        final int topPx = Math.round(Prefs.topOffset(this) * density);
        content.post(() -> {
            int w = content.getWidth();
            if (w <= 0) return;
            int maxPx = Math.round(760 * density);
            int side = Math.max(0, (w - maxPx) / 2);
            // 小屏（如 480×640）尽量减少左右留白，把宽度让给内容。
            int widthDp = Math.round(w / density);
            if (widthDp <= 560) side = Math.min(side, Math.round(4 * density));
            content.setPadding(side, topPx, side, 0);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!currentTheme.equals(Prefs.theme(this))) recreate();
        applyWindowMetrics();
        refreshBackground();
    }

    @Override
    protected void onPause() {
        stopAutoBackground();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopAutoBackground();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyWindowMetrics();
        applyScale();
        refreshBackground();
    }

    @Override
    public void startActivity(Intent intent) {
        super.startActivity(intent);
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
    }
}
