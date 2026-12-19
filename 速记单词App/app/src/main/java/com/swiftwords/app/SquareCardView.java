package com.swiftwords.app;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** 始终保持正方形的卡片容器，用于主界面大方块布局。 */
public class SquareCardView extends FrameLayout {
    public SquareCardView(Context context) {
        super(context);
    }

    public SquareCardView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public SquareCardView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int mode = MeasureSpec.getMode(widthMeasureSpec);
        // 权重布局首轮可能为 UNSPECIFIED / 0，强行取 0 会导致图标反复抖动。
        if (width <= 0 || mode == MeasureSpec.UNSPECIFIED) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            return;
        }
        int exact = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
        super.onMeasure(exact, exact);
    }
}
