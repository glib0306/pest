package com.gpi.app.core;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads text aloud with the phone's own text-to-speech engine (BioGuard SRS USA accessibility). Works offline when
 * the engine has the voice installed; nothing is sent anywhere by GPI. Reference texts are English, so they are read
 * with an English voice.
 *
 * The reading speed is a setting (Settings → Reading speed). The text is read in sentence-sized parts; when reading
 * is stopped, the part being read is remembered per text key, so the next start resumes there. A text whose content
 * changed starts again from the beginning, and a text read to the end starts from the beginning next time.
 */
public final class Speech {
    /** Settings → Reading speed. */
    public static final String[] SPEEDS = {"Slow", "Normal", "Fast", "Very fast"};
    public static final float[] RATES = {0.75f, 1f, 1.25f, 1.5f};
    private static final int PART = 400;   // characters per part: short enough to resume close to where reading stopped

    private final Context ctx;
    private TextToSpeech tts;
    private boolean ready;
    private String pendingKey, pendingText;
    private String key;
    private int hash, total;

    public Speech(Context c) { ctx = c; }

    public static float rate(Context c) { return Prefs.getF(c, "speech_rate", 1f); }

    public static int speedIndex(Context c) {
        float r = rate(c);
        for (int i = 0; i < RATES.length; i++) if (Math.abs(RATES[i] - r) < 0.01f) return i;
        return 1;
    }

    public static void setRate(Context c, float r) { Prefs.sp(c).edit().putFloat("speech_rate", r).apply(); }

    public boolean speaking() { return tts != null && tts.isSpeaking(); }

    /** Starts reading text (resuming at the remembered part for this key), or stops if already reading. */
    public void toggle(String textKey, String text) {
        if (speaking()) { tts.stop(); return; }
        if (tts == null) {
            pendingKey = textKey;
            pendingText = text;
            tts = new TextToSpeech(ctx.getApplicationContext(), status -> {
                if (status != TextToSpeech.SUCCESS) { fail("No text-to-speech engine on this phone. Install one in Android settings (Accessibility → Text-to-speech)."); return; }
                int r = tts.setLanguage(Locale.ENGLISH);
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) { fail("The English voice is not installed. Add it in Android settings (Accessibility → Text-to-speech)."); return; }
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { remember(id, false); }
                    @Override public void onDone(String id) { remember(id, true); }
                    @Override @SuppressWarnings("deprecation") public void onError(String id) { }
                });
                ready = true;
                if (pendingText != null) speak(pendingKey, pendingText);
                pendingText = null;
            });
            return;
        }
        if (ready) speak(textKey, text); else { pendingKey = textKey; pendingText = text; }
    }

    /** Splits text at sentence ends into parts of at most PART characters (longer sentences are cut). */
    static List<String> parts(String text, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder chunk = new StringBuilder();
        for (String p : text.split("(?<=[.;:!?])\\s+")) {
            if (chunk.length() > 0 && chunk.length() + p.length() + 1 > max) { out.add(chunk.toString().trim()); chunk.setLength(0); }
            while (p.length() > max) { out.add(p.substring(0, max)); p = p.substring(max); }
            chunk.append(p).append(' ');
        }
        if (chunk.toString().trim().length() > 0) out.add(chunk.toString().trim());
        return out;
    }

    private void speak(String textKey, String text) {
        key = textKey;
        hash = text.hashCode();
        List<String> ps = parts(text, Math.min(PART, TextToSpeech.getMaxSpeechInputLength()));
        total = ps.size();
        int from = 0;
        String saved = Prefs.get(ctx, "speech_pos_" + key, "");   // "<hash>:<part>"
        if (saved.startsWith(hash + ":")) {
            try { from = Integer.parseInt(saved.substring(saved.indexOf(':') + 1)); } catch (NumberFormatException ignored) { }
        }
        if (from >= total) from = 0;
        if (from > 0) Ui.toast(ctx, "Reading from where you stopped");
        tts.setSpeechRate(rate(ctx));
        for (int i = from; i < total; i++)
            tts.speak(ps.get(i), i == from ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, key + "#" + hash + "#" + i);
    }

    /** Remembers the part being read; after the last part the text starts from the beginning next time. */
    private void remember(String id, boolean done) {
        int a = id.lastIndexOf('#'), b = id.lastIndexOf('#', a - 1);
        if (a < 0 || b < 0) return;
        String k = id.substring(0, b), h = id.substring(b + 1, a);
        int i;
        try { i = Integer.parseInt(id.substring(a + 1)); } catch (NumberFormatException e) { return; }
        if (done && k.equals(key) && i == total - 1) Prefs.sp(ctx).edit().remove("speech_pos_" + k).apply();
        else if (!done) Prefs.put(ctx, "speech_pos_" + k, h + ":" + i);
    }

    private void fail(String msg) {
        if (ctx instanceof android.app.Activity) ((android.app.Activity) ctx).runOnUiThread(() -> Ui.toast(ctx, msg));
        shutdown();
    }

    public void shutdown() {
        if (tts != null) { tts.stop(); tts.shutdown(); }
        tts = null;
        ready = false;
    }
}
