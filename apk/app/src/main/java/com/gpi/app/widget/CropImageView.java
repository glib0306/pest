package com.gpi.app.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Shows a photo fitted to the view; in crop mode the user drags corners or moves the crop box. */
public class CropImageView extends View {
    private Bitmap bmp;
    private final RectF img = new RectF();
    private RectF crop;
    private boolean cropMode;
    private int drag = -1;
    private float lx, ly;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint dim = new Paint();
    private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float touch;

    public CropImageView(Context c) {
        super(c);
        dim.setColor(0x99000000);
        frame.setColor(0xFFFFFFFF);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(3 * c.getResources().getDisplayMetrics().density);
        touch = 36 * c.getResources().getDisplayMetrics().density;
    }

    public void setBitmap(Bitmap b) { bmp = b; crop = null; cropMode = false; invalidate(); }
    public Bitmap getBitmap() { return bmp; }
    public boolean isCropMode() { return cropMode; }

    public void setCropMode(boolean on) {
        cropMode = on;
        crop = null;
        invalidate();
    }

    private void fit() {
        if (bmp == null) return;
        float vw = getWidth(), vh = getHeight();
        float s = Math.min(vw / bmp.getWidth(), vh / bmp.getHeight());
        float w = bmp.getWidth() * s, h = bmp.getHeight() * s;
        img.set((vw - w) / 2, (vh - h) / 2, (vw + w) / 2, (vh + h) / 2);
        if (cropMode && crop == null) {
            crop = new RectF(img);
            crop.inset(img.width() * 0.1f, img.height() * 0.1f);
        }
    }

    /** Crop rectangle in bitmap pixel coordinates. */
    public Rect cropRect() {
        if (bmp == null || crop == null) return null;
        float s = bmp.getWidth() / img.width();
        return new Rect(Math.round((crop.left - img.left) * s), Math.round((crop.top - img.top) * s),
                Math.round((crop.right - img.left) * s), Math.round((crop.bottom - img.top) * s));
    }

    @Override
    protected void onDraw(Canvas cv) {
        cv.drawColor(0xFF101810);
        if (bmp == null) return;
        fit();
        cv.drawBitmap(bmp, null, img, paint);
        if (cropMode && crop != null) {
            cv.drawRect(img.left, img.top, img.right, crop.top, dim);
            cv.drawRect(img.left, crop.bottom, img.right, img.bottom, dim);
            cv.drawRect(img.left, crop.top, crop.left, crop.bottom, dim);
            cv.drawRect(crop.right, crop.top, img.right, crop.bottom, dim);
            cv.drawRect(crop, frame);
            float r = touch / 4;
            Paint fill = handle;
            fill.setColor(0xFF66BB6A);
            cv.drawCircle(crop.left, crop.top, r, fill);
            cv.drawCircle(crop.right, crop.top, r, fill);
            cv.drawCircle(crop.left, crop.bottom, r, fill);
            cv.drawCircle(crop.right, crop.bottom, r, fill);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!cropMode || crop == null) return false;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                float[][] corners = {{crop.left, crop.top}, {crop.right, crop.top}, {crop.left, crop.bottom}, {crop.right, crop.bottom}};
                drag = -1;
                for (int i = 0; i < 4; i++) if (Math.hypot(x - corners[i][0], y - corners[i][1]) < touch) { drag = i; break; }
                if (drag < 0 && crop.contains(x, y)) drag = 4;
                lx = x; ly = y;
                getParent().requestDisallowInterceptTouchEvent(true);
                return drag >= 0;
            case MotionEvent.ACTION_MOVE:
                float min = touch * 1.5f;
                if (drag == 4) {
                    float dx = Math.max(img.left - crop.left, Math.min(img.right - crop.right, x - lx));
                    float dy = Math.max(img.top - crop.top, Math.min(img.bottom - crop.bottom, y - ly));
                    crop.offset(dx, dy);
                } else if (drag >= 0) {
                    float cx = Math.max(img.left, Math.min(img.right, x)), cy = Math.max(img.top, Math.min(img.bottom, y));
                    if (drag == 0 || drag == 2) crop.left = Math.min(cx, crop.right - min); else crop.right = Math.max(cx, crop.left + min);
                    if (drag == 0 || drag == 1) crop.top = Math.min(cy, crop.bottom - min); else crop.bottom = Math.max(cy, crop.top + min);
                }
                lx = x; ly = y;
                invalidate();
                return true;
            default:
                if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();   // end of a drag, for accessibility services
                drag = -1;
                return true;
        }
    }

    @Override
    public boolean performClick() { return super.performClick(); }

    /** The corner handles of the crop frame (made once, not on every frame). */
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
}
