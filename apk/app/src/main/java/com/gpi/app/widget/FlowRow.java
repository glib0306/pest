package com.gpi.app.widget;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Lays its children out left to right and starts a new line when one does not fit (chips, tags). */
public class FlowRow extends ViewGroup {
    public FlowRow(Context c) { super(c); }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int max = MeasureSpec.getSize(wSpec);
        boolean bounded = MeasureSpec.getMode(wSpec) != MeasureSpec.UNSPECIFIED;
        int x = 0, y = 0, line = 0, widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            measureChildWithMargins(v, wSpec, 0, hSpec, 0);
            MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
            int w = v.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
            int h = v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
            if (bounded && x > 0 && x + w > max) { y += line; x = 0; line = 0; }
            x += w;
            line = Math.max(line, h);
            widest = Math.max(widest, x);
        }
        int width = bounded && MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY ? max : Math.min(widest, bounded ? max : widest);
        setMeasuredDimension(width + getPaddingLeft() + getPaddingRight(), resolveSize(y + line + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int max = r - l - getPaddingRight();
        int x = getPaddingLeft(), y = getPaddingTop(), line = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
            int w = v.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
            int h = v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
            if (x > getPaddingLeft() && x + w > max) { y += line; x = getPaddingLeft(); line = 0; }
            v.layout(x + lp.leftMargin, y + lp.topMargin, x + lp.leftMargin + v.getMeasuredWidth(), y + lp.topMargin + v.getMeasuredHeight());
            x += w;
            line = Math.max(line, h);
        }
    }

    @Override protected LayoutParams generateDefaultLayoutParams() { return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT); }
    @Override public LayoutParams generateLayoutParams(android.util.AttributeSet a) { return new MarginLayoutParams(getContext(), a); }
    @Override protected LayoutParams generateLayoutParams(LayoutParams p) { return p instanceof MarginLayoutParams ? new MarginLayoutParams((MarginLayoutParams) p) : new MarginLayoutParams(p); }
    @Override protected boolean checkLayoutParams(LayoutParams p) { return p instanceof MarginLayoutParams; }
}
