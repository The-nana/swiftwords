package com.swiftwords.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathEffect;
import android.text.Layout;
import android.text.Spannable;
import android.text.style.LineBackgroundSpan;

/**
 * 虚线下划线：用于标记「补充偏义」，与正常释义区分开。
 *
 * 作为 LineBackgroundSpan 实现，只在被标记的 [start,end) 字符范围内，
 * 沿每一行实际文字的水平跨度绘制虚线。需要配合 Spannable 使用：
 *   spannable.setSpan(new DashedUnderlineSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
 */
public class DashedUnderlineSpan implements LineBackgroundSpan {
    private final int color;
    private final float strokeWidth;
    private final float[] intervals;
    private final int start;
    private final int end;

    public DashedUnderlineSpan(int start, int end) {
        this(Color.parseColor("#C0392B"), 1.6f, new float[]{6f, 4f}, start, end);
    }

    public DashedUnderlineSpan(int color, float strokeWidth, float[] intervals, int start, int end) {
        this.color = color;
        this.strokeWidth = strokeWidth;
        this.intervals = intervals;
        this.start = start;
        this.end = end;
    }

    @Override
    public void drawBackground(Canvas canvas, Paint paint, int left, int right,
                               int top, int baseline, int bottom,
                               CharSequence text, int start, int end, int lineNum) {
        // 只处理与标记范围相交的行
        if (end <= this.start || start >= this.end) return;

        int c = paint.getColor();
        float w = paint.getStrokeWidth();
        PathEffect pe = paint.getPathEffect();
        Paint.Style style = paint.getStyle();

        // 计算本行中实际被标记的文字水平范围
        int from = Math.max(start, this.start);
        int to = Math.min(end, this.end);
        if (from >= to) {
            restore(paint, c, w, pe, style);
            return;
        }

        float x1 = left + (from == start ? 0f : paint.measureText(text, start, from));
        float x2 = x1 + paint.measureText(text, from, to);

        paint.setColor(color);
        paint.setStrokeWidth(strokeWidth);
        paint.setStyle(Paint.Style.STROKE);
        paint.setPathEffect(new DashPathEffect(intervals, 0));

        float y = baseline + strokeWidth + 1f;
        Path path = new Path();
        path.moveTo(x1, y);
        path.lineTo(x2, y);
        canvas.drawPath(path, paint);

        restore(paint, c, w, pe, style);
    }

    private static void restore(Paint paint, int c, float w, PathEffect pe, Paint.Style style) {
        paint.setColor(c);
        paint.setStrokeWidth(w);
        paint.setStyle(style);
        paint.setPathEffect(pe);
    }
}
