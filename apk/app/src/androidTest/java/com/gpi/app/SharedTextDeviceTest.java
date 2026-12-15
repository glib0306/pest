package com.gpi.app;

import android.content.Intent;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** Text selected or shared in another app opens an encyclopedia search (BioGuard DIC-032). */
public class SharedTextDeviceTest {
    private static Intent process(CharSequence t) { return new Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, t); }

    @Test public void selectedTextBecomesTheQuery() {
        assertEquals("Spodoptera frugiperda", SplashActivity.sharedText(process("  Spodoptera frugiperda  ")));
    }

    @Test public void sharedTextFirstLineOnly() {
        Intent in = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Fall armyworm\nseen on maize today");
        assertEquals("Fall armyworm", SplashActivity.sharedText(in));
    }

    @Test public void longTextIsCut() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 30; i++) b.append("word ");
        assertEquals(100, SplashActivity.sharedText(process(b)).length() + 1);   // cut at 100, then the space trimmed
    }

    @Test public void normalStartAndEmptyTextAreNotSearches() {
        assertNull(SplashActivity.sharedText(new Intent(Intent.ACTION_MAIN)));
        assertNull(SplashActivity.sharedText(process("   ")));
        assertNull(SplashActivity.sharedText(null));
    }
}
