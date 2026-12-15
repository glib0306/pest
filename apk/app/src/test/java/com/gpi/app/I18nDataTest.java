package com.gpi.app;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * The Chinese interface texts (assets/i18n/zh.tsv, built by tools/i18n_build.py). A Chinese text whose format
 * specifiers differ from the English one makes String.format throw or show the wrong number, so they must match.
 */
public class I18nDataTest {
    /** %s, %d, %.1f, %1$s, %% ... A bare "%" followed by a word (as in "50% and") is plain text, not a specifier. */
    static final Pattern SPEC = Pattern.compile("%(\\d+\\$)?[-0,+]*\\d*(\\.\\d+)?[sdfx%]");

    static List<String> lines() throws Exception {
        File f = new File("src/main/assets/i18n/zh.tsv");
        if (!f.exists()) f = new File("app/src/main/assets/i18n/zh.tsv");
        assertTrue("zh.tsv not found from " + new File(".").getAbsolutePath(), f.exists());
        return Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
    }

    static List<String> specs(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = SPEC.matcher(s);
        while (m.find()) out.add(m.group());
        return out;
    }

    @Test public void wellFormedWithoutDuplicates() throws Exception {
        Set<String> keys = new HashSet<>();
        int n = 0;
        for (String l : lines()) {
            if (l.isEmpty() || l.startsWith("#")) continue;
            String[] p = l.split("\t", -1);
            assertEquals("three columns: " + l, 3, p.length);
            assertFalse("empty English", p[0].trim().isEmpty());
            assertFalse("empty Chinese for " + p[0], p[1].trim().isEmpty());
            assertTrue("kind full or frag: " + l, p[2].equals("full") || p[2].equals("frag"));
            assertTrue("duplicate key: " + p[0], keys.add(p[0]));
            n++;
        }
        assertTrue("only " + n + " texts", n > 1000);
    }

    @Test public void formatSpecifiersMatch() throws Exception {
        StringBuilder bad = new StringBuilder();
        for (String l : lines()) {
            if (l.isEmpty() || l.startsWith("#")) continue;
            String[] p = l.split("\t", -1);
            if (!specs(p[0]).equals(specs(p[1]))) bad.append('\n').append(p[0]).append(" -> ").append(p[1]);
        }
        if (bad.length() > 0) fail("format specifiers differ:" + bad);
    }

    @Test public void specifierPatternSkipsPlainPercent() {
        assertEquals(0, specs("Used when at least 50% and more").size());
        assertEquals(0, specs("% severity index").size());
        assertEquals(4, specs("(%.1f %s vs %d%%)").size());
    }
}
