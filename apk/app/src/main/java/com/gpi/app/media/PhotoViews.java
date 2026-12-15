package com.gpi.app.media;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.gpi.app.core.I18n;
import com.gpi.app.core.Ui;
import com.gpi.app.data.ReferencePhoto;

/** Views for bundled reference photos: a header banner with its label and credit, and list thumbnails. */
public final class PhotoViews {
    private PhotoViews() {}

    /**
     * Full-width photo with rounded corners. A representative photo carries the label
     * "Representative photo: &lt;crop&gt;"; the ⓘ button shows author, license and source.
     */
    public static View banner(Context c, ReferencePhoto p, int heightDp) {
        FrameLayout f = new FrameLayout(c);
        int h = Ui.dp(c, heightDp);
        int w = c.getResources().getDisplayMetrics().widthPixels;
        f.setBackground(Ui.round(Ui.GREEN_LIGHT, Ui.dp(c, 20)));
        f.setClipToOutline(true);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setContentDescription(p.title);
        f.addView(iv, new FrameLayout.LayoutParams(-1, h));
        ImageLoader.get(c).load(iv, p.source, w, h);

        View scrim = new View(c);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0x99000000, 0x00000000}));
        f.addView(scrim, new FrameLayout.LayoutParams(-1, h / 2, Gravity.BOTTOM));

        LinearLayout bar = Ui.h(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(c, 10);
        bar.setPadding(pad, pad, pad, pad);
        if (p.representative) {
            TextView rep = Ui.text(c, I18n.tr(c, "Representative photo") + ": " + I18n.tr(c, p.cropName), 12, Ui.WHITE, true);
            rep.setBackground(Ui.round(0x8C000000, Ui.dp(c, 40)));
            rep.setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4));
            bar.addView(rep);
        }
        bar.addView(new View(c), Ui.weight(1));
        TextView info = Ui.text(c, "ⓘ", 16, Ui.WHITE, true);
        info.setGravity(Gravity.CENTER);
        info.setBackground(Ui.round(0x8C000000, Ui.dp(c, 40)));
        info.setContentDescription("Photo credit");
        info.setOnClickListener(v -> credit(c, p));
        bar.addView(info, Ui.lp(Ui.dp(c, 30), Ui.dp(c, 30)));
        f.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        f.setOnLongClickListener(v -> { credit(c, p); return true; });

        LinearLayout.LayoutParams lp = Ui.match();
        lp.setMargins(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4));
        f.setLayoutParams(lp);
        return f;
    }

    /**
     * Square thumbnail for list rows; falls back to the emoji badge when there is no photo.
     * Representative photos carry a small "Example" tag (the crop's photo, not the variety's).
     */
    public static View thumb(Context c, ReferencePhoto p, String emoji, int sizeDp) {
        if (p == null) return Ui.badge(c, emoji == null || emoji.isEmpty() ? "🌱" : emoji, Ui.GREEN_LIGHT, sizeDp);
        int s = Ui.dp(c, sizeDp);
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.round(Ui.GREEN_LIGHT, Ui.dp(c, sizeDp * 0.28f)));
        f.setClipToOutline(true);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setContentDescription(p.title);
        f.addView(iv, new FrameLayout.LayoutParams(s, s));
        ImageLoader.get(c).load(iv, p.source, s, s);
        if (p.representative) {
            TextView t = Ui.text(c, "Example", 9, Ui.WHITE, true);           // crop photo, not this variety; fits small thumbnails
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setBackgroundColor(0x99000000);
            f.addView(t, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        }
        f.setLayoutParams(Ui.lp(s, s));
        return f;
    }

    /** Author, license and source of a photo. Links are shown as text: GPI has no internet access. */
    public static void credit(Context c, ReferencePhoto p) {
        LinearLayout box = Ui.v(c);
        int pad = Ui.dp(c, 20);
        box.setPadding(pad, Ui.dp(c, 8), pad, 0);
        if (p.representative) box.addView(Ui.banner(c, "info", "This is a photo of the crop (" + p.cropName + "), not of this variety."));
        box.addView(Ui.kv(c, "Title", p.title));
        box.addView(Ui.kv(c, "Author", p.author.isEmpty() ? "Unknown" : p.author));
        box.addView(Ui.kv(c, "License", p.license));
        if (!p.licenseUrl.isEmpty()) box.addView(selectable(c, Ui.kv(c, "License text", p.licenseUrl)));
        if (!p.sourceUrl.isEmpty()) box.addView(selectable(c, Ui.kv(c, "Source", p.sourceUrl)));
        new AlertDialog.Builder(c).setTitle(I18n.tr(c, "Photo credit")).setView(box).setPositiveButton(I18n.tr(c, "Close"), null).show();
    }

    private static View selectable(Context c, View kv) {
        if (kv instanceof LinearLayout) {
            LinearLayout l = (LinearLayout) kv;
            for (int i = 0; i < l.getChildCount(); i++)
                if (l.getChildAt(i) instanceof TextView) ((TextView) l.getChildAt(i)).setTextIsSelectable(true);
        }
        return kv;
    }
}
