package com.gpi.app.core;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.cardview.widget.CardView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Small programmatic view kit so every screen shares one visual style. */
public final class Ui {
    private Ui() {}

    /**
     * GPI design system 3.0: leaf green on a light canvas, vector line icons (see {@link Icons}). Not final: {@link #applyTheme}
     * switches them to the dark palette before any view is made. WHITE stays white (text and icons on colour); card and
     * field backgrounds use SURFACE.
     */
    public static int SURFACE = 0xFFFFFFFF;
    public static int GREEN_DARK = 0xFF0E4D26, GREEN = 0xFF1B7A35, GREEN_MID = 0xFF2E9B48, GREEN_LIGHT = 0xFFE7F4EA,
            BG = 0xFFF3F6F2, TEXT = 0xFF15201A, MUTED = 0xFF5F6D64, WHITE = 0xFFFFFFFF, BORDER = 0xFFDFE7E1,
            BLUE = 0xFF2457C5, BLUE_LIGHT = 0xFFE8EFFC, RED = 0xFFC8372D, RED_LIGHT = 0xFFFDECEA,
            AMBER = 0xFF946200, AMBER_LIGHT = 0xFFFFF4D6, ORANGE = 0xFFB74B09, ORANGE_LIGHT = 0xFFFFEEE2,
            GREY_LIGHT = 0xFFEEF2EF, LIME = 0xFFC5F26A, TEAL = 0xFF0E7C86, INK = 0xFF0F1A15;
    /**
     * Coloured backgrounds that carry white text (buttons, selected tabs, filled chips): the same green in both themes,
     * so white text keeps a contrast of at least 4.5:1 (WCAG 2.1, GPI-DOC-05 TS-UNIT ContrastTest).
     */
    public static int FILL = 0xFF1B7A35;
    private static boolean dark;

    public static boolean isDark() { return dark; }

    /** Settings → Theme: "light", "dark" or "contrast" (high contrast for outdoor use, BioGuard USA-006). */
    private static String theme = "light";

    public static String theme() { return theme; }

    public static void applyTheme(boolean d) { applyTheme(d ? "dark" : "light"); }

    /** Switches the palette (Settings → Theme). Called before the first view of every activity. */
    public static void applyTheme(String t) {
        if (!"dark".equals(t) && !"contrast".equals(t)) t = "light";
        if (t.equals(theme)) return;
        theme = t;
        boolean d = "dark".equals(t);
        dark = d;
        FILL = 0xFF1B7A35;
        if ("contrast".equals(t)) {
            // black text on white; every text colour at least 7:1 on its background (WCAG 2.1 AAA, ContrastTest)
            SURFACE = 0xFFFFFFFF; BG = 0xFFFFFFFF; TEXT = 0xFF000000; MUTED = 0xFF333333; BORDER = 0xFF6B6B6B; GREY_LIGHT = 0xFFEFEFEF;
            GREEN = 0xFF0A4A1E; GREEN_MID = 0xFF1B7A35; GREEN_LIGHT = 0xFFE7F4EA; BLUE = 0xFF16357F; BLUE_LIGHT = 0xFFE8EFFC;
            RED = 0xFF861A12; RED_LIGHT = 0xFFFDECEA; AMBER = 0xFF573A00; AMBER_LIGHT = 0xFFFFF4D6; ORANGE = 0xFF732D00; ORANGE_LIGHT = 0xFFFFEEE2;
            TEAL = 0xFF04474D; INK = 0xFF000000; FILL = 0xFF0A4A1E;
            PEST = 0xFF663300; PEST_LIGHT = 0xFFFFF0E3; DISEASE = 0xFF45208A; DISEASE_LIGHT = 0xFFF1EBFD; WEED = 0xFF0A4A22; WEED_LIGHT = 0xFFE5F6EC;
        } else if (d) {
            SURFACE = 0xFF1A221D; BG = 0xFF0F1512; TEXT = 0xFFE4ECE6; MUTED = 0xFF9DABA2; BORDER = 0xFF2F3B34; GREY_LIGHT = 0xFF252F29;
            GREEN = 0xFF45B05F; GREEN_MID = 0xFF4CB866; GREEN_LIGHT = 0xFF173823; BLUE = 0xFF6F9CF2; BLUE_LIGHT = 0xFF1B2846;
            RED = 0xFFEE6B60; RED_LIGHT = 0xFF3D1F1C; AMBER = 0xFFE5AE45; AMBER_LIGHT = 0xFF372C12; ORANGE = 0xFFF2924F; ORANGE_LIGHT = 0xFF3B2416;
            TEAL = 0xFF35B9C4; INK = 0xFFE4ECE6;
            PEST = 0xFFF29A48; PEST_LIGHT = 0xFF382515; DISEASE = 0xFFA889F2; DISEASE_LIGHT = 0xFF2A2240; WEED = 0xFF3CC174; WEED_LIGHT = 0xFF15321F;
        } else {
            SURFACE = 0xFFFFFFFF; BG = 0xFFF3F6F2; TEXT = 0xFF15201A; MUTED = 0xFF5F6D64; BORDER = 0xFFDFE7E1; GREY_LIGHT = 0xFFEEF2EF;
            GREEN = 0xFF1B7A35; GREEN_MID = 0xFF2E9B48; GREEN_LIGHT = 0xFFE7F4EA; BLUE = 0xFF2457C5; BLUE_LIGHT = 0xFFE8EFFC;
            RED = 0xFFC8372D; RED_LIGHT = 0xFFFDECEA; AMBER = 0xFF946200; AMBER_LIGHT = 0xFFFFF4D6; ORANGE = 0xFFB74B09; ORANGE_LIGHT = 0xFFFFEEE2;
            TEAL = 0xFF0E7C86; INK = 0xFF0F1A15;
            PEST = 0xFFA45917; PEST_LIGHT = 0xFFFFF0E3; DISEASE = 0xFF7C4DDB; DISEASE_LIGHT = 0xFFF1EBFD; WEED = 0xFF177C40; WEED_LIGHT = 0xFFE5F6EC;
        }
    }

    /** Accent colours of the three parts: pests, diseases, weeds. */
    public static int PEST = 0xFFA45917, PEST_LIGHT = 0xFFFFF0E3, DISEASE = 0xFF7C4DDB, DISEASE_LIGHT = 0xFFF1EBFD,
            WEED = 0xFF177C40, WEED_LIGHT = 0xFFE5F6EC;

    public static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    public static final Typeface BLACK = Typeface.create("sans-serif-black", Typeface.NORMAL);

    public static int partColor(String part) { return "disease".equals(part) ? DISEASE : "weed".equals(part) ? WEED : PEST; }
    public static int partLight(String part) { return "disease".equals(part) ? DISEASE_LIGHT : "weed".equals(part) ? WEED_LIGHT : PEST_LIGHT; }

    /** Linear gradient with rounded corners (tl, tr, br, bl in px). */
    public static GradientDrawable gradient(int from, int to, GradientDrawable.Orientation o, float... radii) {
        GradientDrawable g = new GradientDrawable(o, new int[]{from, to});
        if (radii.length == 1) g.setCornerRadius(radii[0]);
        else if (radii.length == 4) g.setCornerRadii(new float[]{radii[0], radii[0], radii[1], radii[1], radii[2], radii[2], radii[3], radii[3]});
        return g;
    }

    /** Ripple feedback over a background. */
    public static android.graphics.drawable.Drawable ripple(android.graphics.drawable.Drawable bg, int rippleColor) {
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(rippleColor), bg, bg);
    }

    public interface OnPick { void pick(int index); }
    public interface OnText { void text(String value); }

    /**
     * Green gradient header for a feature screen: a white line icon in a soft tile, the title, one tag line
     * ("Local AI · Offline · ...") and an optional sentence. Added to the parent with screen margins.
     */
    public static LinearLayout hero(Context c, LinearLayout parent, int iconRes, String title, String tagline, String sentence) {
        LinearLayout hero = v(c);
        hero.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        hero.setBackground(gradient(GREEN_DARK, GREEN_MID, GradientDrawable.Orientation.TL_BR, dp(c, 22)));
        hero.setPadding(dp(c, 16), dp(c, 20), dp(c, 16), dp(c, 18));
        android.widget.ImageView ic = Icons.view(c, iconRes, WHITE, 54);
        ic.setBackground(round(0x33FFFFFF, dp(c, 18)));
        ic.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        hero.addView(ic, lp(dp(c, 74), dp(c, 74)));
        TextView t = text(c, title, 22, WHITE, true);
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(0, dp(c, 10), 0, 0);
        hero.addView(t);
        TextView t2 = text(c, tagline, 14, 0xFFD3EEDA, false);
        t2.setGravity(android.view.Gravity.CENTER);
        hero.addView(t2);
        if (sentence != null) {
            TextView s = text(c, sentence, 12.5f, 0xFFBFE3C9, false);
            s.setGravity(android.view.Gravity.CENTER);
            s.setPadding(0, dp(c, 6), 0, 0);
            hero.addView(s);
        }
        LinearLayout.LayoutParams hp = match();
        hp.setMargins(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 8));
        parent.addView(hero, hp);
        return hero;
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable outline(int fill, int stroke, int strokePx, float radiusPx) {
        GradientDrawable g = round(fill, radiusPx);
        g.setStroke(strokePx, stroke);
        return g;
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(Icons.apply(c, I18n.tr(c, s), color, sp));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(sp >= 17 ? Typeface.DEFAULT_BOLD : MEDIUM);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    public static TextView title(Context c, CharSequence s) { return text(c, s, 17.5f, TEXT, true); }
    public static TextView body(Context c, CharSequence s) { return text(c, s, 14.5f, TEXT, false); }
    public static TextView muted(Context c, CharSequence s) { return text(c, s, 13, MUTED, false); }

    public static TextView italic(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = text(c, s, sp, color, false);
        t.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD_ITALIC : Typeface.ITALIC);
        return t;
    }

    public static LinearLayout v(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout h(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    public static LinearLayout.LayoutParams match() { return lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    public static LinearLayout.LayoutParams wrap() { return lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    public static LinearLayout.LayoutParams weight(float w) { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w); }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, Context c, int l, int t, int r, int b) {
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    /** Adds a rounded card to parent and returns its vertical content box. */
    public static LinearLayout card(Context c, ViewGroup parent) {
        CardView cv = new CardView(c);
        cv.setRadius(dp(c, 20));
        cv.setCardElevation(dp(c, 1.2f));
        cv.setCardBackgroundColor(SURFACE);
        cv.setForeground(c.getDrawable(selectable(c)));
        LinearLayout inner = v(c);
        int p = dp(c, 16);
        inner.setPadding(p, p, p, p);
        cv.addView(inner);
        LinearLayout.LayoutParams lp = match();
        lp.setMargins(dp(c, 4), dp(c, 7), dp(c, 4), dp(c, 7));
        parent.addView(cv, lp);
        return inner;
    }

    public static TextView chip(Context c, String s, int bg, int fg) {
        TextView t = text(c, s, 12.5f, fg, true);
        t.setBackground(round(bg, dp(c, 40)));
        t.setPadding(dp(c, 11), dp(c, 4), dp(c, 11), dp(c, 4));
        t.setSingleLine(true);
        LinearLayout.LayoutParams p = wrap();
        p.setMargins(0, dp(c, 2), dp(c, 6), dp(c, 2));
        t.setLayoutParams(p);
        return t;
    }

    public static TextView badge(Context c, String emoji, int bg, int sizeDp) {
        TextView t = text(c, emoji, sizeDp * 0.45f, GREEN, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(bg, dp(c, sizeDp * 0.34f)));
        t.setLayoutParams(lp(dp(c, sizeDp), dp(c, sizeDp)));
        return t;
    }

    /** Outlined red button for a destructive action (delete), so it does not look like the next step. */
    public static Button dangerButton(Context c, String s, View.OnClickListener l) {
        Button b = button(c, s, false, l);
        b.setText(Icons.apply(c, I18n.tr(c, s), RED, 15));
        b.setTextColor(RED);
        b.setBackground(ripple(outline(SURFACE, RED, dp(c, 1.5f), dp(c, 14)), 0x20C62828));
        return b;
    }

    public static Button button(Context c, String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(Icons.apply(c, I18n.tr(c, s), primary ? WHITE : GREEN, 15));
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(MEDIUM);
        b.setTextColor(primary ? WHITE : GREEN);
        b.setBackground(primary
                ? ripple(round(FILL, dp(c, 14)), 0x40FFFFFF)
                : ripple(outline(SURFACE, GREEN, dp(c, 1.5f), dp(c, 14)), 0x201B7A35));
        b.setStateListAnimator(null);
        if (primary) b.setElevation(dp(c, 1.5f));
        b.setMinHeight(dp(c, 50));
        b.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = match();
        p.setMargins(dp(c, 4), dp(c, 6), dp(c, 4), dp(c, 6));
        b.setLayoutParams(p);
        return b;
    }

    /** Two buttons side by side. */
    public static LinearLayout buttonRow(Context c, Button a, Button b) {
        LinearLayout r = h(c);
        // both buttons as tall as the taller one, so a label on two lines does not leave the row uneven
        LinearLayout.LayoutParams pa = margins(weight(1), c, 4, 6, 4, 6), pb = margins(weight(1), c, 4, 6, 4, 6);
        pa.height = ViewGroup.LayoutParams.MATCH_PARENT;
        pb.height = ViewGroup.LayoutParams.MATCH_PARENT;
        a.setLayoutParams(pa);
        b.setLayoutParams(pb);
        r.addView(a);
        r.addView(b);
        return r;
    }

    public static View kv(Context c, String k, CharSequence v) {
        LinearLayout r = h(c);
        r.setGravity(Gravity.TOP);
        r.setPadding(0, dp(c, 4), 0, dp(c, 4));
        TextView kt = text(c, k, 13.5f, MUTED, true);
        r.addView(kt, weight(0.42f));
        TextView vt = body(c, v == null || v.length() == 0 ? "—" : v);
        r.addView(vt, weight(0.58f));
        return r;
    }

    public static TextView section(Context c, String s) {
        TextView t = text(c, s, 18, TEXT, true);
        t.setPadding(dp(c, 8), dp(c, 16), dp(c, 8), dp(c, 4));
        return t;
    }

    public static View space(Context c, int dpH) {
        View v = new View(c);
        v.setLayoutParams(lp(1, dp(c, dpH)));
        return v;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(BORDER);
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        p.setMargins(0, dp(c, 6), 0, dp(c, 6));
        v.setLayoutParams(p);
        return v;
    }

    /** A tappable list row: emoji badge, title, subtitle and an optional right-hand text. */
    public static LinearLayout row(Context c, String emoji, CharSequence title, CharSequence sub, String right, View.OnClickListener l) {
        return rowWith(c, emoji == null ? null : badge(c, emoji, GREEN_LIGHT, 46), title, sub, right, l);
    }

    /** A tappable list row with any leading view (for example a photo thumbnail). */
    public static LinearLayout rowWith(Context c, View lead, CharSequence title, CharSequence sub, String right, View.OnClickListener l) {
        LinearLayout r = h(c);
        r.setPadding(dp(c, 4), dp(c, 9), dp(c, 4), dp(c, 9));
        r.setGravity(Gravity.CENTER_VERTICAL);
        if (lead != null) r.addView(lead);
        LinearLayout mid = v(c);
        mid.setPadding(dp(c, 12), 0, dp(c, 6), 0);
        mid.addView(text(c, title, 15.5f, TEXT, true));
        if (sub != null && sub.length() > 0) mid.addView(muted(c, sub));
        r.addView(mid, weight(1));
        if (right != null) r.addView(text(c, right, 13.5f, GREEN, true));
        if (l != null) {
            r.setOnClickListener(l);
            r.setBackgroundResource(selectable(c));
        }
        return r;
    }

    public static int selectable(Context c) {
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return tv.resourceId;
    }

    public static int selectableBorderless(Context c) {
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        return tv.resourceId;
    }

    /** Horizontal pill tabs. Returns the scroll container; cb gets the selected index. */
    public static HorizontalScrollView tabs(final Context c, String[] labels, int selected, final OnPick cb) {
        final HorizontalScrollView sv = scrollingRow(c);
        LinearLayout row = h(c);
        row.setPadding(dp(c, 4), dp(c, 6), dp(c, 4), dp(c, 6));
        final List<TextView> views = new ArrayList<>();
        // when all labels fit the screen width the tabs share it (nothing hidden off screen); else they scroll
        float need = 0;
        for (String l : labels) need += text(c, l, 14, TEXT, true).getPaint().measureText(I18n.tr(c, l)) + dp(c, 26);
        final boolean even = need <= c.getResources().getDisplayMetrics().widthPixels - dp(c, 40);
        if (even) sv.setFillViewport(true);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = text(c, labels[i], 14, TEXT, true);
            t.setTag(I18n.tr(c, labels[i]));
            t.setPadding(dp(c, even ? 8 : 16), dp(c, 9), dp(c, even ? 8 : 16), dp(c, 9));
            t.setSingleLine(true);
            t.setGravity(Gravity.CENTER);
            // weighted by label width, so a longer label ("Activation") gets the room it needs and none is clipped
            LinearLayout.LayoutParams p = even ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, t.getPaint().measureText(I18n.tr(c, labels[i])) + dp(c, 26)) : wrap();
            p.setMargins(0, 0, i == labels.length - 1 && even ? 0 : dp(c, even ? 6 : 8), 0);
            row.addView(t, p);
            views.add(t);
            t.setOnClickListener(v -> {
                styleTabs(c, views, idx);
                centre(sv, v);
                cb.pick(idx);
            });
        }
        styleTabs(c, views, selected);
        sv.addView(row);
        return sv;
    }

    private static void styleTabs(Context c, List<TextView> views, int sel) {
        for (int i = 0; i < views.size(); i++) {
            TextView t = views.get(i);
            boolean on = i == sel;
            t.setTextColor(on ? WHITE : TEXT);
            if (t.getTag() instanceof String) t.setText(Icons.apply(c, (String) t.getTag(), on ? WHITE : GREEN, 14));
            t.setBackground(on ? round(FILL, dp(c, 12)) : round(SURFACE, dp(c, 12)));
            t.setElevation(on ? dp(c, 1.5f) : 0);
        }
    }

    public static EditText edit(Context c, String hint, int inputType) {
        EditText e = new EditText(c);
        e.setHint(I18n.tr(c, hint));
        e.setInputType(inputType);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setBackground(outline(SURFACE, BORDER, dp(c, 1), dp(c, 14)));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        LinearLayout.LayoutParams p = match();
        p.setMargins(0, dp(c, 4), 0, dp(c, 4));
        e.setLayoutParams(p);
        return e;
    }

    public static EditText numberEdit(Context c, String hint) {
        return edit(c, hint, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
    }

    /** Search box with a magnifier. */
    public static EditText search(Context c, String hint) {
        EditText e = edit(c, hint, InputType.TYPE_CLASS_TEXT);
        e.setBackground(outline(SURFACE, BORDER, dp(c, 1), dp(c, 40)));
        e.setElevation(dp(c, 1));
        e.setCompoundDrawablesRelative(Icons.drawable(c, com.gpi.app.R.drawable.mi_search, GREEN, dp(c, 22)), null, null, null);
        e.setCompoundDrawablePadding(dp(c, 10));
        e.setPadding(dp(c, 16), dp(c, 13), dp(c, 18), dp(c, 13));
        e.setSingleLine(true);
        return e;
    }

    /** A labelled selector row ("Farm / Location  >  value"). */
    public static LinearLayout selector(Context c, String emoji, String label, String value, View.OnClickListener l) {
        LinearLayout r = row(c, emoji, label, value == null || value.isEmpty() ? "Tap to select" : value, "›", l);
        return r;
    }

    /**
     * Icon tabs (icon above the label, the selected one on a green tile), as on the detail screens.
     * items[i] = {emoji marker, label}.
     */
    /** A sideways scrolling row whose edges fade, so a tab cut off at the edge reads as "more this way". */
    private static HorizontalScrollView scrollingRow(Context c) {
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setHorizontalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(dp(c, 28));
        return sv;
    }

    /** Scrolls a tapped tab to the middle, which also brings its neighbours (the next tabs) into view. */
    private static void centre(HorizontalScrollView sv, View tab) {
        sv.smoothScrollTo(Math.max(0, tab.getLeft() - (sv.getWidth() - tab.getWidth()) / 2), 0);
    }

    public static HorizontalScrollView iconTabs(final Context c, String[][] items, int selected, final OnPick cb) {
        final HorizontalScrollView sv = scrollingRow(c);
        LinearLayout row = h(c);
        row.setPadding(dp(c, 2), dp(c, 6), dp(c, 2), dp(c, 6));
        final List<LinearLayout> cells = new ArrayList<>();
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            LinearLayout cell = v(c);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
            cell.setMinimumWidth(dp(c, 72));
            cell.setTag(items[i]);
            cells.add(cell);
            LinearLayout.LayoutParams p = wrap();
            p.setMargins(0, 0, dp(c, 6), 0);
            row.addView(cell, p);
            cell.setOnClickListener(v -> { styleIconTabs(c, cells, idx); centre(sv, v); cb.pick(idx); });
        }
        styleIconTabs(c, cells, selected);
        sv.addView(row);
        return sv;
    }

    private static void styleIconTabs(Context c, List<LinearLayout> cells, int sel) {
        for (int i = 0; i < cells.size(); i++) {
            LinearLayout cell = cells.get(i);
            String[] it = (String[]) cell.getTag();
            boolean on = i == sel;
            int fg = on ? WHITE : GREEN;
            cell.removeAllViews();
            int res = Icons.of(it[0]);
            if (res != 0) cell.addView(Icons.view(c, res, fg, 24));
            else { TextView e = text(c, it[0], 18, fg, false); e.setGravity(Gravity.CENTER); cell.addView(e); }
            TextView l = text(c, it[1], 12.5f, on ? WHITE : TEXT, on);
            l.setGravity(Gravity.CENTER);
            l.setSingleLine(true);
            l.setPadding(0, dp(c, 3), 0, 0);
            cell.addView(l);
            // wide enough for the whole label, also in bold when selected (labels were cut, e.g. "Sympton")
            float tw = l.getPaint().measureText(l.getText().toString()) * 1.12f;
            cell.setMinimumWidth(Math.max(dp(c, 72), Math.round(tw) + dp(c, 26)));
            l.setMinWidth(Math.round(tw));
            cell.setBackground(on ? round(FILL, dp(c, 14)) : round(SURFACE, dp(c, 14)));
            cell.setElevation(on ? dp(c, 1.5f) : 0);
        }
    }

    /**
     * Grid of selectable tiles (icon or emoji, name, count in brackets), cols per row; the selected tile is green.
     * items[i] = {emoji marker, name, count ("" for none)}; colors[i] = icon colour when not selected.
     */
    public static LinearLayout tileGrid(final Context c, String[][] items, int[] colors, int cols, int selected, final OnPick cb) {
        final LinearLayout grid = v(c);
        grid.setPadding(0, dp(c, 6), 0, dp(c, 2));
        final List<LinearLayout> cells = new ArrayList<>();
        LinearLayout row = null;
        for (int i = 0; i < items.length; i++) {
            if (i % cols == 0) { row = h(c); grid.addView(row, match()); }
            final int idx = i;
            LinearLayout cell = v(c);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(c, 2), dp(c, 8), dp(c, 2), dp(c, 8));
            cell.setTag(new Object[]{items[i][0], items[i][1], items[i].length > 2 ? items[i][2] : "", colors[i]});
            // match_parent: all tiles of a row get the height of the tallest (a name may take two lines)
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
            row.addView(cell, lp);
            cells.add(cell);
            cell.setOnClickListener(v -> { styleTiles(c, cells, idx); cb.pick(idx); });
        }
        // fillers are Space views (a plain View takes all the height it is offered and pushed the list off screen);
        // they stay match_parent like the tiles, else the row sizes itself from the fillers alone and collapses to 0
        while (row != null && row.getChildCount() < cols) row.addView(new android.widget.Space(c), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        styleTiles(c, cells, selected);
        return grid;
    }

    /**
     * Section switch as equal tiles, all visible at once: labels are "emoji name" (e.g. "📡 Live"). Used where scrolling
     * tabs hid the last sections off screen.
     */
    public static LinearLayout tileTabs(Context c, String[] labels, int cols, int selected, OnPick cb) {
        String[][] items = new String[labels.length][];
        int[] colors = new int[labels.length];
        for (int i = 0; i < labels.length; i++) {
            int sp = labels[i].indexOf(' ');
            items[i] = new String[]{labels[i].substring(0, sp), labels[i].substring(sp + 1), ""};
            colors[i] = GREEN;
        }
        return tileGrid(c, items, colors, cols, selected, cb);
    }

    private static void styleTiles(Context c, List<LinearLayout> cells, int sel) {
        for (int i = 0; i < cells.size(); i++) {
            LinearLayout cell = cells.get(i);
            Object[] t = (Object[]) cell.getTag();
            boolean on = i == sel;
            cell.removeAllViews();
            int res = Icons.of((String) t[0]);
            if (res != 0) cell.addView(Icons.view(c, res, on ? WHITE : (Integer) t[3], 26));
            else {
                TextView e = new TextView(c);
                e.setText((String) t[0]);
                e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
                e.setGravity(Gravity.CENTER);
                cell.addView(e);
            }
            TextView n = text(c, (String) t[1], 12, on ? WHITE : TEXT, true);
            n.setGravity(Gravity.CENTER);
            n.setMaxLines(2);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cell.addView(n);
            if (!((String) t[2]).isEmpty()) {
                TextView cnt = text(c, "(" + t[2] + ")", 11.5f, on ? 0xDDFFFFFF : MUTED, false);
                cnt.setGravity(Gravity.CENTER);
                cell.addView(cnt);
            }
            cell.setBackground(on ? round(FILL, dp(c, 14)) : round(SURFACE, dp(c, 14)));
            cell.setElevation(on ? dp(c, 2) : dp(c, 0.5f));
        }
    }

    /** Banner box: kind = info / warn / danger / ok. */
    public static TextView banner(Context c, String kind, CharSequence s) {
        int bg = "warn".equals(kind) ? AMBER_LIGHT : "danger".equals(kind) ? RED_LIGHT : "ok".equals(kind) ? GREEN_LIGHT : BLUE_LIGHT;
        int fg = "warn".equals(kind) ? AMBER : "danger".equals(kind) ? RED : "ok".equals(kind) ? GREEN_DARK : BLUE;
        TextView t = text(c, s, 13.5f, fg, false);
        t.setBackground(round(bg, dp(c, 14)));
        t.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        LinearLayout.LayoutParams p = match();
        p.setMargins(dp(c, 4), dp(c, 6), dp(c, 4), dp(c, 6));
        t.setLayoutParams(p);
        return t;
    }

    /** Section header with an optional action link on the right. */
    public static LinearLayout sectionHeader(Context c, String title, String action, View.OnClickListener l) {
        LinearLayout r = h(c);
        r.setPadding(dp(c, 8), dp(c, 18), dp(c, 8), dp(c, 6));
        r.addView(text(c, title, 18, TEXT, true), weight(1));
        if (action != null) {
            TextView a = text(c, action, 13.5f, GREEN, true);
            a.setPadding(dp(c, 8), dp(c, 4), 0, dp(c, 4));
            a.setOnClickListener(l);
            r.addView(a);
        }
        return r;
    }

    /**
     * A source line as shown to the user. Seed sources marked "(citation)" are summaries whose full reference has not
     * been added yet: say so plainly instead of showing the bare marker (no reference is made up). GPI's own design
     * documents are shown as the user guide, without internal decision numbers.
     */
    /**
     * Body text as shown to the user: GPI's own decision and requirement numbers (DEC-34, SRS 5) are internal
     * references and are dropped, so a sentence reads the same without them.
     */
    public static String plain(String s) {
        if (s == null) return "";
        return s.replaceAll("\\s*\\((?:DEC|SRS)[ -]?\\d+[^)]*\\)", "").replaceAll("  +", " ").trim();
    }

    public static String source(String s) {
        if (s == null) return "";
        if (s.matches(".*\\b(DEC|SRS)[ -]?\\d.*")) return "GPI user guide";
        if (s.contains("(citation)")) return s.replace(" (citation)", "").replace("(citation)", "").trim() + " (summary; full reference not yet added)";
        return s;
    }

    public static void toast(Context c, String s) { Toast.makeText(c, I18n.tr(c, s), Toast.LENGTH_LONG).show(); }

    public static void pick(Context c, String title, String[] items, OnPick cb) {
        if (items.length > 12) { searchPick(c, title, items, cb); return; }
        new AlertDialog.Builder(c).setTitle(I18n.tr(c, title)).setItems(I18n.tr(c, items), (d, w) -> cb.pick(w))
                .setNegativeButton(I18n.tr(c, "Cancel"), null).show();
    }

    /**
     * A long list (crops, varieties, 400 organisms) with a search box on top: typing filters the list in the shown
     * language and in English, so "tomato", "番茄" or a scientific name all find the entry.
     */
    private static void searchPick(Context c, String title, String[] items, OnPick cb) {
        final String[] shown = I18n.tr(c, items);
        final List<Integer> idx = new ArrayList<>();
        final List<String> visible = new ArrayList<>();
        for (int i = 0; i < shown.length; i++) { idx.add(i); visible.add(shown[i]); }
        LinearLayout box = v(c);
        box.setPadding(dp(c, 16), dp(c, 4), dp(c, 16), 0);
        EditText q = search(c, "Search…");
        box.addView(q, margins(new LinearLayout.LayoutParams(-1, -2), c, 0, 0, 0, 6));
        // rows get air and a hairline; text after a line break (e.g. a scientific name) is a smaller, muted second line
        final android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<String>(c, android.R.layout.simple_list_item_1, visible) {
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                TextView tv = (TextView) super.getView(pos, convert, parent);
                String s = getItem(pos);
                int nl = s == null ? -1 : s.indexOf('\n');
                if (nl > 0) {
                    android.text.SpannableString sp = new android.text.SpannableString(s);
                    sp.setSpan(new android.text.style.RelativeSizeSpan(0.82f), nl, s.length(), 0);
                    sp.setSpan(new android.text.style.ForegroundColorSpan(MUTED), nl, s.length(), 0);
                    tv.setText(sp);
                }
                tv.setPadding(dp(c, 8), dp(c, 9), dp(c, 8), dp(c, 9));
                return tv;
            }
        };
        android.widget.ListView lv = new android.widget.ListView(c);
        lv.setAdapter(ad);
        lv.setDivider(new android.graphics.drawable.ColorDrawable(BORDER));
        lv.setDividerHeight(1);
        box.addView(lv, new LinearLayout.LayoutParams(-1, dp(c, 380)));
        final AlertDialog dlg = new AlertDialog.Builder(c).setTitle(I18n.tr(c, title)).setView(box)
                .setNegativeButton(I18n.tr(c, "Cancel"), null).create();
        lv.setOnItemClickListener((parent, view, pos, id) -> { dlg.dismiss(); cb.pick(idx.get(pos)); });
        q.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int n) {}
            public void onTextChanged(CharSequence s, int a, int b, int n) {}
            public void afterTextChanged(android.text.Editable e) {
                String t = e.toString().trim().toLowerCase(Locale.ROOT);
                idx.clear();
                visible.clear();
                for (int i = 0; i < shown.length; i++)
                    if (t.isEmpty() || shown[i].toLowerCase(Locale.ROOT).contains(t) || items[i].toLowerCase(Locale.ROOT).contains(t)) { idx.add(i); visible.add(shown[i]); }
                ad.notifyDataSetChanged();
            }
        });
        dlg.show();
    }

    public static void input(Context c, String title, String hint, String init, int inputType, OnText cb) {
        EditText e = edit(c, hint, inputType);
        if (init != null) e.setText(init);
        LinearLayout box = v(c);
        box.setPadding(dp(c, 20), dp(c, 8), dp(c, 20), 0);
        box.addView(e);
        new AlertDialog.Builder(c).setTitle(I18n.tr(c, title)).setView(box)
                .setPositiveButton(I18n.tr(c, "OK"), (d, w) -> cb.text(e.getText().toString().trim()))
                .setNegativeButton(I18n.tr(c, "Cancel"), null).show();
    }

    public static void confirm(Context c, String title, String msg, Runnable ok) {
        new AlertDialog.Builder(c).setTitle(I18n.tr(c, title)).setMessage(I18n.tr(c, msg))
                .setPositiveButton(I18n.tr(c, "OK"), (d, w) -> ok.run()).setNegativeButton(I18n.tr(c, "Cancel"), null).show();
    }

    public static void info(Context c, String title, CharSequence msg) {
        new AlertDialog.Builder(c).setTitle(I18n.tr(c, title)).setMessage(I18n.tr(c, msg)).setPositiveButton(I18n.tr(c, "Close"), null).show();
    }

    /** Colors {background, foreground} for a risk/level word. */
    public static int[] levelColors(String level) {
        if (level == null) return new int[]{GREY_LIGHT, MUTED};
        String l = level.toLowerCase(Locale.US);
        if (l.startsWith("crit")) return new int[]{RED_LIGHT, RED};
        if (l.startsWith("high") || l.startsWith("warn")) return new int[]{ORANGE_LIGHT, ORANGE};
        if (l.startsWith("mod") || l.startsWith("med")) return new int[]{AMBER_LIGHT, AMBER};
        if (l.startsWith("low") || l.startsWith("info") || l.startsWith("valid") || l.startsWith("ok")) return new int[]{GREEN_LIGHT, GREEN};
        return new int[]{GREY_LIGHT, MUTED};
    }

    public static TextView levelChip(Context c, String level) {
        int[] col = levelColors(level);
        return chip(c, level == null ? "—" : level, col[0], col[1]);
    }

    public static String time(long ms) {
        if (ms <= 0) return "—";
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(ms));
    }

    public static String date(long ms) {
        if (ms <= 0) return "—";
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ms));
    }

    public static String fmt(double v, int decimals) {
        if (Double.isNaN(v)) return "—";
        return String.format(Locale.US, "%." + decimals + "f", v);
    }

    public static String cap(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
