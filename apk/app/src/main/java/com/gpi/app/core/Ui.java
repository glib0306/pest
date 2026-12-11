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

    /** GPI design system 2.0: deep forest + emerald, lime accent, warm neutral canvas. */
    public static final int GREEN_DARK = 0xFF0B3D2E, GREEN = 0xFF13795B, GREEN_MID = 0xFF22A06B, GREEN_LIGHT = 0xFFE4F3EC,
            BG = 0xFFF4F6F2, TEXT = 0xFF14211B, MUTED = 0xFF65746C, WHITE = 0xFFFFFFFF, BORDER = 0xFFE1E8E3,
            BLUE = 0xFF2457C5, BLUE_LIGHT = 0xFFE8EFFC, RED = 0xFFC8372D, RED_LIGHT = 0xFFFDECEA,
            AMBER = 0xFF946200, AMBER_LIGHT = 0xFFFFF4D6, ORANGE = 0xFFD9590B, ORANGE_LIGHT = 0xFFFFEEE2,
            GREY_LIGHT = 0xFFEEF2EF, LIME = 0xFFC5F26A, TEAL = 0xFF0E7C86, INK = 0xFF0F1A15;
    /** Accent colours of the three parts: pests, diseases, weeds. */
    public static final int PEST = 0xFFE07A1F, PEST_LIGHT = 0xFFFFF0E3, DISEASE = 0xFF7C4DDB, DISEASE_LIGHT = 0xFFF1EBFD,
            WEED = 0xFF1E9E52, WEED_LIGHT = 0xFFE5F6EC;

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
        t.setText(I18n.tr(c, s));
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
        cv.setCardBackgroundColor(WHITE);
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
        TextView t = text(c, emoji, sizeDp * 0.45f, TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(bg, dp(c, sizeDp * 0.34f)));
        t.setLayoutParams(lp(dp(c, sizeDp), dp(c, sizeDp)));
        return t;
    }

    public static Button button(Context c, String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(I18n.tr(c, s));
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTypeface(MEDIUM);
        b.setTextColor(primary ? WHITE : GREEN_DARK);
        b.setBackground(primary
                ? ripple(gradient(GREEN, GREEN_MID, GradientDrawable.Orientation.TL_BR, dp(c, 16)), 0x40FFFFFF)
                : ripple(round(GREEN_LIGHT, dp(c, 16)), 0x2013795B));
        b.setStateListAnimator(null);
        if (primary) b.setElevation(dp(c, 2));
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
        a.setLayoutParams(margins(weight(1), c, 4, 6, 4, 6));
        b.setLayoutParams(margins(weight(1), c, 4, 6, 4, 6));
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
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = h(c);
        row.setPadding(dp(c, 4), dp(c, 6), dp(c, 4), dp(c, 6));
        final List<TextView> views = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = text(c, labels[i], 14, TEXT, true);
            t.setPadding(dp(c, 16), dp(c, 9), dp(c, 16), dp(c, 9));
            t.setSingleLine(true);
            LinearLayout.LayoutParams p = wrap();
            p.setMargins(0, 0, dp(c, 8), 0);
            row.addView(t, p);
            views.add(t);
            t.setOnClickListener(v -> {
                styleTabs(c, views, idx);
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
            t.setBackground(on ? round(GREEN_DARK, dp(c, 40)) : outline(WHITE, BORDER, dp(c, 1), dp(c, 40)));
            t.setElevation(on ? dp(c, 2) : 0);
        }
    }

    public static EditText edit(Context c, String hint, int inputType) {
        EditText e = new EditText(c);
        e.setHint(I18n.tr(c, hint));
        e.setInputType(inputType);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setBackground(outline(WHITE, BORDER, dp(c, 1), dp(c, 14)));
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
        EditText e = edit(c, "🔍  " + I18n.tr(c, hint), InputType.TYPE_CLASS_TEXT);
        e.setBackground(outline(WHITE, BORDER, dp(c, 1), dp(c, 40)));
        e.setElevation(dp(c, 1));
        e.setPadding(dp(c, 18), dp(c, 13), dp(c, 18), dp(c, 13));
        e.setSingleLine(true);
        return e;
    }

    /** A labelled selector row ("Farm / Location  >  value"). */
    public static LinearLayout selector(Context c, String emoji, String label, String value, View.OnClickListener l) {
        LinearLayout r = row(c, emoji, label, value == null || value.isEmpty() ? "Tap to select" : value, "›", l);
        return r;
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

    public static void toast(Context c, String s) { Toast.makeText(c, I18n.tr(c, s), Toast.LENGTH_LONG).show(); }

    public static void pick(Context c, String title, String[] items, OnPick cb) {
        new AlertDialog.Builder(c).setTitle(I18n.tr(c, title)).setItems(I18n.tr(c, items), (d, w) -> cb.pick(w))
                .setNegativeButton(I18n.tr(c, "Cancel"), null).show();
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
