package com.gpi.app.core;

import android.content.Context;
import android.content.res.Configuration;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Interface language: English (default) or Simplified Chinese. The UI is built in code, so every text passes
 * through {@link #tr} in the shared Ui helpers. Chinese texts come from assets/i18n/zh.tsv (English key TAB Chinese),
 * generated from the sources by apk/tools/i18n_extract.py. Texts joined at run time ("License " + id + " saved.")
 * are translated piece by piece. Reference content (pest, disease and weed records) stays in English, with the
 * Chinese names shown next to the English ones.
 */
public final class I18n {
    private I18n() {}

    public static final String EN = "en", ZH = "zh";
    private static final String PREF = "ui_lang";

    private static Map<String, String> full;
    private static List<String[]> frags;          // {english piece, chinese}, longest first
    private static final Map<String, String> cache = Collections.synchronizedMap(new LinkedHashMap<String, String>(512, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 3000; }
    });
    private static volatile String current;

    public static String lang(Context c) {
        if (current == null) current = ZH.equals(Prefs.get(c, PREF, EN)) ? ZH : EN;
        return current;
    }

    public static boolean zh(Context c) { return ZH.equals(lang(c)); }

    public static void setLang(Context c, String l) {
        Prefs.put(c, PREF, ZH.equals(l) ? ZH : EN);
        current = null;
        cache.clear();
    }

    /** Context with the matching locale, so system dialogs and pickers follow the app language. */
    public static Context wrap(Context base) {
        Locale loc = zh(base) ? Locale.SIMPLIFIED_CHINESE : Locale.ENGLISH;
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(loc);
        return base.createConfigurationContext(cfg);
    }

    public static CharSequence tr(Context c, CharSequence s) {
        return s instanceof String ? tr(c, (String) s) : s;
    }

    public static String tr(Context c, String s) {
        if (s == null || s.isEmpty() || !zh(c)) return s;
        String hit = cache.get(s);
        if (hit != null) return hit;
        load(c);
        String out = translate(s);
        cache.put(s, out);
        return out;
    }

    public static String[] tr(Context c, String[] items) {
        if (items == null || !zh(c)) return items;
        String[] out = new String[items.length];
        for (int i = 0; i < items.length; i++) out[i] = tr(c, items[i]);
        return out;
    }

    private static String translate(String s) {
        String t = full.get(s);
        if (t != null) return t;
        if (s.indexOf('\n') >= 0) {                         // multi-line texts: line by line
            String[] lines = s.split("\n", -1);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) b.append('\n');
                b.append(translate(lines[i]));
            }
            return b.toString();
        }
        String trimmed = s.trim();                          // the same text with extra spaces around it
        if (!trimmed.equals(s) && (t = full.get(trimmed)) != null) return s.replace(trimmed, t);
        String out = s;                                     // joined texts: translate the known pieces
        for (String[] f : frags) if (out.contains(f[0])) out = out.replace(f[0], f[1]);
        return out;
    }

    private static synchronized void load(Context c) {
        if (full != null) return;
        Map<String, String> m = new HashMap<>(3000);
        List<String[]> fr = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("i18n/zh.tsv"), Charset.forName("UTF-8")))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') continue;
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                String en = unescape(line.substring(0, tab));
                String rest = line.substring(tab + 1);
                int tab2 = rest.indexOf('\t');
                String zh = unescape(tab2 >= 0 ? rest.substring(0, tab2) : rest);
                boolean frag = (tab2 >= 0 && rest.substring(tab2 + 1).startsWith("frag"))
                        || !en.equals(en.trim());                 // a piece with spaces around it is always joined
                if (zh.isEmpty()) continue;
                m.put(en, zh);
                // pieces of joined texts; at least 4 characters so short words inside names are left alone
                if (frag && en.length() >= 4) fr.add(new String[]{en, zh});
            }
        } catch (Exception ignored) { }
        Collections.sort(fr, (a, b) -> b[0].length() - a[0].length());
        frags = fr;
        full = m;
    }

    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                b.append(n == 'n' ? '\n' : n == 't' ? '\t' : n);
            } else b.append(ch);
        }
        return b.toString();
    }
}
