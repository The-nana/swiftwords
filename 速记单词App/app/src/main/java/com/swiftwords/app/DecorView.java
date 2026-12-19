package com.swiftwords.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** 背景小物件：固定位置绘制，不拦截触摸，可开关。 */
public class DecorView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int kind = 0;
    private int density = 40;

    public DecorView(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        paint.setColor(0xFF8E9AFF);
    }

    public void configure(int kind, int density, int color) {
        this.kind = kind;
        this.density = density;
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        int count = 6 + Math.round(density * 0.55f);
        for (int i = 0; i < count; i++) {
            float fx = frac(i * 0.6180339f + 0.137f);
            float fy = frac(i * 0.4142135f + 0.319f);
            float x = fx * w;
            float y = fy * h;
            float r = 3 + (i % 9) + density / 22f;
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(24 + (i % 4) * 8);
            if (kind == 0) {
                canvas.drawCircle(x, y, r, paint);
            } else if (kind == 1) {
                drawStar(canvas, x, y, r * 1.5f);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f);
                canvas.drawCircle(x, y, r * 1.6f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(x + r * 0.5f, y - r * 0.5f, r * 0.35f, paint);
            }
        }
    }

    private void drawStar(Canvas c, float cx, float cy, float r) {
        Path p = new Path();
        for (int k = 0; k < 10; k++) {
            double a = -Math.PI / 2 + k * Math.PI / 5;
            float rr = (k % 2 == 0) ? r : r * 0.45f;
            float x = (float) (cx + Math.cos(a) * rr);
            float y = (float) (cy + Math.sin(a) * rr);
            if (k == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.close();
        c.drawPath(p, paint);
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }
}
