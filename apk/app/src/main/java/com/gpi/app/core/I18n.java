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
        cfg.fontScale = cfg.fontScale * textScale(base);   // the app's own text size on top of the phone's
        boolean dark = dark(base);                         // the app's own theme, independent of the phone's dark mode
        cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        Ui.applyTheme(theme(base));
        return base.createConfigurationContext(cfg);
    }

    /** App text sizes (Settings → Text size), multiplied with the phone's font size. */
    public static final String[] TEXT_SIZES = {"Small", "Normal", "Large", "Extra large"};
    public static final float[] TEXT_SCALES = {0.9f, 1f, 1.15f, 1.3f};

    /** Settings → Theme: light (default) or dark. */
    public static boolean dark(Context c) { return "dark".equals(Prefs.get(c, "theme", "light")); }

    /** Settings → Theme: "light", "dark" or "contrast". */
    public static String theme(Context c) { return Prefs.get(c, "theme", "light"); }

    public static float textScale(Context c) {
        try { return Math.max(0.8f, Math.min(1.5f, Float.parseFloat(Prefs.get(c, "text_scale", "1")))); } catch (Exception e) { return 1f; }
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
            // pieces that themselves span lines first: they can never match a single line
            for (String[] f : frags) if (f[0].indexOf('\n') >= 0 && s.contains(f[0])) s = replacePiece(s, f[0], f[1]);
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
        if ((t = decorated(s)) != null) return t;
        String out = s;                                     // joined texts: translate the known pieces
        for (String[] f : frags) if (out.contains(f[0])) out = replacePiece(out, f[0], f[1]);
        return out;
    }

    /**
     * Replaces a known piece of a joined text, but not where it is part of other English: inside a word
     * ("Japan" in "Japanese") or, for a piece of one or two words, inside an English sentence ("Key" in "Key pests include…",
     * " field" in a field named "Test field"). Reference data (descriptions, names, sources) is English and is
     * shown whole rather than half translated.
     */
    static String replacePiece(String text, String en, String zh) {
        boolean oneWord = en.trim().split("\\s+").length <= 2;   // short pieces ("Key", " in use") are the ambiguous ones
        StringBuilder b = null;
        int from = 0, at;
        while ((at = text.indexOf(en, from)) >= 0) {
            int end = at + en.length();
            if (allowed(text, at, end, en, oneWord)) {
                if (b == null) b = new StringBuilder(text.length());
                b.append(text, from, at).append(zh);
            } else {
                if (b == null) b = new StringBuilder(text.length());
                b.append(text, from, end);
            }
            from = end;
        }
        if (b == null) return text;
        return b.append(text, from, text.length()).toString();
    }

    /** Leading emoji or symbols, a known label, then a count " (12)", " ▾", ":" or "." — e.g. "🌽 Field crops (88)". */
    private static final java.util.regex.Pattern DECOR =
            java.util.regex.Pattern.compile("^([^A-Za-z]*?)([A-Za-z][^()▾]*?)((?: \\(\\d+\\))?(?: ▾)?[:.]?)$");

    static String decorated(String s) {
        java.util.regex.Matcher m = DECOR.matcher(s);
        if (!m.matches() || (m.group(1).isEmpty() && m.group(3).isEmpty())) return null;
        String t = full.get(m.group(2));
        return t == null ? null : m.group(1) + t + m.group(3);
    }

    private static boolean latin(char ch) { return ch < 128 && Character.isLetter(ch); }

    private static boolean allowed(String text, int at, int end, String en, boolean oneWord) {
        // glued to letters: part of a longer word
        if (latin(en.charAt(0)) && at > 0 && latin(text.charAt(at - 1))) return false;
        char last = en.charAt(en.length() - 1);
        if (latin(last) && end < text.length() && (latin(text.charAt(end)) || text.charAt(end) == '\'')) return false;
        if (!oneWord) return true;
        // the word before: an English word separated by spaces means the piece is inside a sentence or a name
        int p = at - 1;
        while (p >= 0 && text.charAt(p) == ' ') p--;
        if (p >= 0 && p < at - 1 + (en.charAt(0) == ' ' ? 1 : 0) && latin(text.charAt(p))) return false;
        // the word after: a lowercase English word that goes on (space or punctuation) continues the sentence
        int n = end;
        while (n < text.length() && text.charAt(n) == ' ') n++;
        if (n > end || (n == end && last == ' ')) {
            int w = n;
            while (w < text.length() && text.charAt(w) >= 'a' && text.charAt(w) <= 'z') w++;
            if (w > n && (w == text.length() || " ,.;:)".indexOf(text.charAt(w)) >= 0)) return false;
        }
        return true;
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
