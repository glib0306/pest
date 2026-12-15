package com.gpi.app.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Pieces of joined texts in Chinese (I18n.replacePiece). The English examples are the ones the screen walk on the
 * emulator found garbled (GPI-DOC-05 TS-SCREENS): reference data and names must stay whole.
 */
public class I18nPieceTest {
    private static String r(String text, String en, String zh) { return I18n.replacePiece(text, en, zh); }

    @Test public void notInsideAWord() {
        assertEquals("Japanese-origin japonica", r("Japanese-origin japonica", "Japan", "日本"));
        assertEquals("one of China's largest", r("one of China's largest", "China", "中国"));
        assertEquals("日本 (1984)", r("Japan (1984)", "Japan", "日本"));
    }

    @Test public void notInsideAnEnglishSentence() {
        assertEquals("Key pests include planthoppers", r("Key pests include planthoppers", "Key ", "密钥 "));
        assertEquals("depending on varieties and season", r("depending on varieties and season", " varieties", " 个品种"));
        assertEquals("leaf blast field resistance", r("leaf blast field resistance", " field", " 个田块"));
        assertEquals("All pests, diseases", r("All pests, diseases", "All ", "全部 "));
        assertEquals("No biological control in use.", r("No biological control in use.", " in use", " 在用"));
    }

    @Test public void notInsideAName() {
        assertEquals("Test farm / Test field", r("Test farm / Test field", " field", " 个田块"));
    }

    @Test public void joinedInterfaceTextsAreStillTranslated() {
        assertEquals("3 个田块", r("3 field", " field", " 个田块"));
        assertEquals("12 个品种 · rice", r("12 varieties · rice", " varieties", " 个品种"));
        assertEquals("来源: EPPO Global Database", r("Source: EPPO Global Database", "Source: ", "来源: "));
        assertEquals("状态: 在线", r("状态: Online", "Online", "在线"));
        assertEquals("Wuchang, Heilongjiang, 中国 · Aromatic", r("Wuchang, Heilongjiang, China · Aromatic", "China", "中国"));
        assertEquals("删除 Test farm?", r("Delete Test farm?", "Delete ", "删除 "));
        assertEquals("删除 gpi_backup_1.gpibk?", r("Delete gpi_backup_1.gpibk?", "Delete ", "删除 "));
    }

    @Test public void labelsWithAnEmojiOrACount() throws Exception {
        java.lang.reflect.Field f = I18n.class.getDeclaredField("full");
        f.setAccessible(true);
        Object saved = f.get(null);
        java.util.Map<String, String> m = new java.util.HashMap<>();
        m.put("Field crops", "大田作物");
        m.put("All entries", "全部条目");
        f.set(null, m);
        try {
            assertEquals("🌽 大田作物 (88)", I18n.decorated("🌽 Field crops (88)"));
            assertEquals("大田作物 (18)", I18n.decorated("Field crops (18)"));
            assertEquals("全部条目 ▾", I18n.decorated("All entries ▾"));
            assertEquals(null, I18n.decorated("Field crops"));                     // plain: the full lookup handles it
            assertEquals(null, I18n.decorated("Spodoptera frugiperda (J.E. Smith, 1797)"));
            assertEquals(null, I18n.decorated("🌽 Vegetables (3)"));               // no translation known
        } finally {
            f.set(null, saved);
        }
    }

    @Test public void severalPiecesAreTranslated() {
        String t = r("3 fields drawn on the map. 2 fields drawn on the map.", " fields drawn on the map.", " 个田块已在地图上绘制。");
        assertEquals("3 个田块已在地图上绘制。 2 个田块已在地图上绘制。", t);
    }
}
