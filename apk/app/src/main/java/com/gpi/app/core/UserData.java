package com.gpi.app.core;

import android.content.ContentValues;
import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The user's own notes on dictionary entries and their search history (BioGuard SRS DIC-009/010/030/034/035).
 * Notes are keyed by the entry's stable code (pests.code), not its row id, so they survive reference-data updates
 * (DIC-018). Both tables are user data: kept by every reference merge and included in backups.
 */
public final class UserData {
    private UserData() {}

    // Tables: Db.USER_NOTES and Db.SEARCH_HISTORY.
    /** Searches kept; older ones are dropped. */
    static final int HISTORY_MAX = 50;

    public static String note(Context c, String pestCode) {
        return pestCode == null ? null : Db.get(c).str("SELECT body FROM user_notes WHERE pest_code=?", pestCode);
    }

    /** Saves the note; an empty text deletes it. */
    public static void saveNote(Context c, String pestCode, String body) {
        Db db = Db.get(c);
        String t = body == null ? "" : body.trim();
        if (t.isEmpty()) { db.exec("DELETE FROM user_notes WHERE pest_code=?", pestCode); return; }
        long now = System.currentTimeMillis();
        if (db.num("SELECT COUNT(*) FROM user_notes WHERE pest_code=?", pestCode) > 0) {
            db.exec("UPDATE user_notes SET body=?, updated_at=? WHERE pest_code=?", t, now, pestCode);
        } else {
            ContentValues v = new ContentValues();
            v.put("pest_code", pestCode);
            v.put("body", t);
            v.put("created_at", now);
            v.put("updated_at", now);
            db.insert("user_notes", v);
        }
    }

    /** Records a search that led somewhere (an entry was opened from its results). */
    public static void recordSearch(Context c, String query) {
        if (query == null) return;
        String q = query.trim().replaceAll("\\s+", " ");
        if (q.length() < 2) return;
        Db db = Db.get(c);
        long now = System.currentTimeMillis();
        String key = q.toLowerCase(Locale.ROOT);
        if (db.num("SELECT COUNT(*) FROM search_history WHERE lower(query)=?", key) > 0)
            db.exec("UPDATE search_history SET uses=uses+1, last_used=? WHERE lower(query)=?", now, key);
        else {
            ContentValues v = new ContentValues();
            v.put("query", q);
            v.put("last_used", now);
            db.insert("search_history", v);
        }
        db.exec("DELETE FROM search_history WHERE query NOT IN (SELECT query FROM search_history ORDER BY last_used DESC LIMIT " + HISTORY_MAX + ")");
    }

    /** Most recent searches first. */
    public static List<String> recentSearches(Context c, int n) {
        List<String> out = new ArrayList<>();
        for (Row r : Db.get(c).rows("SELECT query FROM search_history ORDER BY last_used DESC LIMIT " + Math.max(1, n))) out.add(r.s("query"));
        return out;
    }

    public static void clearHistory(Context c) { Db.get(c).exec("DELETE FROM search_history"); }
}
