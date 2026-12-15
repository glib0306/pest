package com.gpi.app.core;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.widget.ImageView;

import com.gpi.app.R;

import java.util.HashMap;
import java.util.Map;

/**
 * Vector line icons (Material Symbols, Apache-2.0, apk/third_party/material-symbols) in place of emoji.
 * Screens keep writing short emoji markers ("📷  Scan"); every text that passes through {@link Ui} gets the
 * matching icon, tinted in the text colour. Emoji without an icon (fruit, animals in category grids) stay.
 */
public final class Icons {
    private Icons() {}

    private static final Map<String, Integer> MAP = new HashMap<>();

    static {
        put(R.drawable.mi_home, "🏠");
        put(R.drawable.mi_bug_report, "🐛", "🕷", "🐞");
        put(R.drawable.mi_coronavirus, "🍄", "🦠");
        put(R.drawable.mi_grass, "🌿");
        put(R.drawable.mi_potted_plant, "🌾");
        put(R.drawable.mi_sensors, "📡");
        put(R.drawable.mi_photo_camera, "📷", "📸");
        put(R.drawable.mi_photo_library, "🖼");
        put(R.drawable.mi_menu_book, "📖", "📚");
        put(R.drawable.mi_sanitizer, "🧴");
        put(R.drawable.mi_sell, "💲");
        put(R.drawable.mi_school, "🎓");
        put(R.drawable.mi_movie, "🎬");
        put(R.drawable.mi_smartphone, "📱");
        put(R.drawable.mi_person, "👤");
        put(R.drawable.mi_qr_code_2, "🔐");
        put(R.drawable.mi_folder, "🗂");
        put(R.drawable.mi_save, "💽");
        put(R.drawable.mi_inventory_2, "🗄");
        put(R.drawable.mi_sync, "🔄");
        put(R.drawable.mi_memory, "🔌");
        put(R.drawable.mi_trending_up, "🔮");
        put(R.drawable.mi_eco, "🍃");
        put(R.drawable.mi_remove, "➖");
        put(R.drawable.mi_cancel, "❌");
        put(R.drawable.mi_fact_check, "🩺");
        put(R.drawable.mi_search, "🔍");
        put(R.drawable.mi_manage_search, "🔎");
        put(R.drawable.mi_fact_check, "📋");
        put(R.drawable.mi_science, "🧪");
        put(R.drawable.mi_trending_up, "📈");
        put(R.drawable.mi_show_chart, "📉");
        put(R.drawable.mi_qr_code_2, "🔳");
        put(R.drawable.mi_analytics, "📊");
        put(R.drawable.mi_map, "🗺");
        put(R.drawable.mi_calendar_month, "📅", "🗓");
        put(R.drawable.mi_psychology, "🧠");
        put(R.drawable.mi_memory, "🤖", "📟");
        put(R.drawable.mi_agriculture, "🏡");
        put(R.drawable.mi_eco, "🌱");
        put(R.drawable.mi_biotech, "🧬");
        put(R.drawable.mi_local_florist, "🌸");
        put(R.drawable.mi_track_changes, "🎯");
        put(R.drawable.mi_location_on, "📍");
        put(R.drawable.mi_warning, "⚠");
        put(R.drawable.mi_lock, "🔒");
        put(R.drawable.mi_lock_open, "🔓");
        put(R.drawable.mi_check_circle, "✅", "✓", "✔");
        put(R.drawable.mi_notifications, "🔔");
        put(R.drawable.mi_save, "💾");
        put(R.drawable.mi_add_circle, "➕", "＋");
        put(R.drawable.mi_description, "📄", "🧾");
        put(R.drawable.mi_sync, "↺", "🔄");
        put(R.drawable.mi_download, "⬇", "📥");
        put(R.drawable.mi_upload_file, "📤");
        put(R.drawable.mi_schedule, "⏱");
        put(R.drawable.mi_bluetooth, "🔗");
        put(R.drawable.mi_shield, "🛡");
        put(R.drawable.mi_thermostat, "🌡");
        put(R.drawable.mi_water_drop, "💧");
        put(R.drawable.mi_light_mode, "☀");
        put(R.drawable.mi_wb_sunny, "🔆");
        put(R.drawable.mi_tune, "🔢");
        put(R.drawable.mi_hub, "🛰");
        put(R.drawable.mi_crop, "✂");
        put(R.drawable.mi_auto_awesome, "✨");
        put(R.drawable.mi_delete, "🗑");
        put(R.drawable.mi_energy_savings_leaf, "🍂");
        put(R.drawable.mi_pest_control, "🪤", "🪲");
        put(R.drawable.mi_snail, "🐌");
        put(R.drawable.mi_raven, "🐦");
        put(R.drawable.mi_star_fill, "★");
        put(R.drawable.mi_star, "☆");
        put(R.drawable.mi_more_vert, "⋮");
        put(R.drawable.mi_info, "ℹ");
        put(R.drawable.mi_settings, "⚙");
        put(R.drawable.mi_folder, "📁");
        put(R.drawable.mi_language, "🌐", "🌍");
        put(R.drawable.mi_inventory_2, "📦");
        put(R.drawable.mi_pest_control_rodent, "🐀");
        put(R.drawable.mi_labs, "🧫");
        put(R.drawable.mi_straighten, "📏");
        put(R.drawable.mi_cycle, "🔁");
        put(R.drawable.mi_edit, "📝");
        put(R.drawable.mi_mic, "🎤");
        put(R.drawable.mi_volume_up, "🔊");
        put(R.drawable.mi_history, "🕘");
        put(R.drawable.mi_info, "📌");
        put(R.drawable.mi_visibility, "👁");
        put(R.drawable.mi_share, "📤");
    }

    private static void put(int res, String... keys) { for (String k : keys) MAP.put(k, res); }

    /** Icon for one emoji (variation selectors ignored), or 0. */
    public static int of(String emoji) {
        if (emoji == null) return 0;
        Integer r = MAP.get(emoji.replace("️", "").trim());
        return r == null ? 0 : r;
    }

    public static Drawable drawable(Context c, int res, int color, int sizePx) {
        Drawable d = c.getDrawable(res).mutate();
        d.setTint(color);
        d.setBounds(0, 0, sizePx, sizePx);
        return d;
    }

    public static ImageView view(Context c, int res, int color, float sizeDp) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(drawable(c, res, color, Ui.dp(c, sizeDp)));
        iv.setLayoutParams(Ui.lp(Ui.dp(c, sizeDp), Ui.dp(c, sizeDp)));
        return iv;
    }

    /**
     * Replaces every mapped emoji in s by its icon (tinted, sized to the text). Spaces right after a leading icon
     * are reduced to one. Returns s unchanged when it contains no mapped emoji.
     */
    public static CharSequence apply(Context c, CharSequence s, int color, float textSp) {
        if (s == null || s.length() == 0) return s;
        String str = s.toString();
        SpannableStringBuilder b = null;
        int size = Math.round(textSp * 1.25f * c.getResources().getDisplayMetrics().scaledDensity);
        int i = 0;
        StringBuilder plain = new StringBuilder();
        java.util.List<int[]> spans = new java.util.ArrayList<>();
        while (i < str.length()) {
            int cp = str.codePointAt(i);
            int n = Character.charCount(cp);
            int end = i + n;
            while (end < str.length() && str.charAt(end) == '️') end++;
            int res = cp > 0x2000 ? of(str.substring(i, end)) : 0;
            if (res != 0) {
                spans.add(new int[]{plain.length(), res});
                plain.append('⁣');                               // invisible placeholder for the icon
                i = end;
                if (spans.size() == 1 && plain.length() == 1) {       // leading icon: one space after it
                    while (i < str.length() && str.charAt(i) == ' ') i++;
                    if (i < str.length()) plain.append(' ');
                }
                continue;
            }
            plain.append(str, i, end);
            i = end;
        }
        if (spans.isEmpty()) return s;
        b = new SpannableStringBuilder(plain);
        for (int[] sp : spans)
            b.setSpan(new CenteredImageSpan(drawable(c, sp[1], color, size)), sp[0], sp[0] + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return b;
    }

    /** ImageSpan centred on the text line (ALIGN_CENTER needs API 29). */
    static final class CenteredImageSpan extends ImageSpan {
        CenteredImageSpan(Drawable d) { super(d); }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            Drawable d = getDrawable();
            if (fm != null) {
                Paint.FontMetricsInt pm = paint.getFontMetricsInt();
                int h = d.getBounds().height();
                int mid = (pm.descent + pm.ascent) / 2;
                fm.ascent = Math.min(pm.ascent, mid - h / 2);
                fm.descent = Math.max(pm.descent, mid + h / 2);
                fm.top = fm.ascent;
                fm.bottom = fm.descent;
            }
            return d.getBounds().right;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            Drawable d = getDrawable();
            Paint.FontMetricsInt pm = paint.getFontMetricsInt();
            int mid = y + (pm.descent + pm.ascent) / 2;
            canvas.save();
            canvas.translate(x, mid - d.getBounds().height() / 2f);
            d.draw(canvas);
            canvas.restore();
        }
    }
}
