package com.gpi.app.data;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Row;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The queries behind the home screen's "Today" summary. Times are epoch milliseconds unless noted. */
public final class TodayRepo {
    public static final long DAY = 86400000L;

    private TodayRepo() {}

    /** Latest sensor reading (ts in seconds), or null. */
    public static Row latestReading(Context c) {
        return Db.get(c).row("SELECT * FROM sensor_readings ORDER BY ts DESC LIMIT 1");
    }

    /**
     * Crops the user is working with: crops of their fields, crops screened or forecast in the last 60 days,
     * and crops with a licensed variety.
     */
    public static Set<Long> cropsInFocus(Context c, Set<Long> licensedVarietyIds) {
        Db db = Db.get(c);
        long since = System.currentTimeMillis() - 60 * DAY;
        Set<Long> ids = new LinkedHashSet<>();
        for (Row r : db.rows("SELECT DISTINCT crop_id FROM field_locations WHERE crop_id IS NOT NULL " +
                "UNION SELECT DISTINCT crop_id FROM screening_records WHERE crop_id IS NOT NULL AND started_at>=? " +
                "UNION SELECT DISTINCT crop_id FROM prediction_records WHERE crop_id IS NOT NULL AND created_at>=?", since, since))
            ids.add(r.l("crop_id"));
        if (!licensedVarietyIds.isEmpty()) {
            StringBuilder in = new StringBuilder();
            for (Long v : licensedVarietyIds) in.append(in.length() == 0 ? "" : ",").append(v);
            for (Row r : db.rows("SELECT DISTINCT crop_id FROM varieties WHERE id IN (" + in + ")")) ids.add(r.l("crop_id"));
        }
        return ids;
    }

    /** Organisms hosted by the given crops. */
    public static Set<Long> pestsOf(Context c, Set<Long> cropIds) {
        Set<Long> out = new LinkedHashSet<>();
        if (cropIds.isEmpty()) return out;
        StringBuilder in = new StringBuilder();
        for (Long v : cropIds) in.append(in.length() == 0 ? "" : ",").append(v);
        for (Row r : Db.get(c).rows("SELECT DISTINCT pest_id FROM pest_hosts WHERE crop_id IN (" + in + ")")) out.add(r.l("pest_id"));
        return out;
    }

    /** Organisms counted in a screening in the last 30 days. */
    public static Set<Long> recentlyCounted(Context c) {
        Set<Long> out = new LinkedHashSet<>();
        for (Row r : Db.get(c).rows("SELECT DISTINCT pc.pest_id FROM pest_counts pc JOIN screening_records s ON s.id=pc.screening_id " +
                "WHERE pc.pest_id IS NOT NULL AND s.started_at>=?", System.currentTimeMillis() - 30 * DAY))
            out.add(r.l("pest_id"));
        return out;
    }

    /**
     * Screenings whose follow-up date has passed in the last 30 days and whose field has not been screened since.
     */
    public static List<Row> overdueFollowups(Context c) {
        long now = System.currentTimeMillis();
        return Db.get(c).rows("SELECT s.id, s.followup_date, s.risk_level, c.name crop, f.name field FROM screening_records s " +
                "LEFT JOIN crops c ON c.id=s.crop_id LEFT JOIN field_locations f ON f.id=s.field_id " +
                "WHERE s.followup_date>0 AND s.followup_date<? AND s.followup_date>=? " +
                "AND NOT EXISTS (SELECT 1 FROM screening_records n WHERE n.id<>s.id AND n.started_at>s.started_at " +
                "AND ((s.field_id IS NULL AND n.field_id IS NULL AND n.crop_id IS s.crop_id) OR n.field_id=s.field_id)) " +
                "ORDER BY s.followup_date", now, now - 30 * DAY);
    }

    /** Planned treatments whose date is today or earlier (or that have no date). */
    public static List<Row> treatmentsDue(Context c) {
        return Db.get(c).rows("SELECT t.id, t.planned_date, t.product, t.method_type, p.scientific_name pest, c.name crop FROM treatments t " +
                "LEFT JOIN pests p ON p.id=t.pest_id LEFT JOIN crops c ON c.id=t.crop_id " +
                "WHERE t.status='planned' AND (t.planned_date IS NULL OR t.planned_date<?) ORDER BY t.planned_date", endOfToday());
    }

    /** Applied treatments at least 7 days old that have not been evaluated. */
    public static List<Row> treatmentsToEvaluate(Context c) {
        return Db.get(c).rows("SELECT t.id, t.applied_date, t.product, t.method_type, p.scientific_name pest FROM treatments t " +
                "LEFT JOIN pests p ON p.id=t.pest_id WHERE t.status='applied' AND t.applied_date<? ORDER BY t.applied_date",
                System.currentTimeMillis() - 7 * DAY);
    }

    /** Treatments whose pre-harvest interval is still running. */
    public static List<Row> phiRunning(Context c) {
        return Db.get(c).rows("SELECT t.id, t.applied_date, t.phi_days, t.product, c.name crop, f.name field FROM treatments t " +
                "LEFT JOIN crops c ON c.id=t.crop_id LEFT JOIN field_locations f ON f.id=t.field_id " +
                "WHERE t.status IN ('applied','evaluated') AND t.phi_days>0 AND t.applied_date + t.phi_days*86400000 > ? " +
                "ORDER BY t.applied_date + t.phi_days*86400000 DESC", System.currentTimeMillis());
    }

    public static long openAlerts(Context c) {
        return Db.get(c).num("SELECT COUNT(*) FROM alert_records WHERE acknowledged=0");
    }

    public static Row newestOpenAlert(Context c) {
        return Db.get(c).row("SELECT * FROM alert_records WHERE acknowledged=0 ORDER BY CASE lower(level) WHEN 'critical' THEN 0 WHEN 'high' THEN 1 WHEN 'warning' THEN 2 ELSE 3 END, created_at DESC LIMIT 1");
    }

    public static long pendingReviews(Context c) {
        return Db.get(c).num("SELECT COUNT(*) FROM expert_reviews WHERE status='pending'");
    }

    /** Registered gateways; last_seen is epoch milliseconds. */
    public static List<Row> gateways(Context c) {
        return Db.get(c).rows("SELECT * FROM sensor_gateways ORDER BY last_seen DESC");
    }

    public static long endOfToday() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, 23);
        k.set(java.util.Calendar.MINUTE, 59);
        k.set(java.util.Calendar.SECOND, 59);
        return k.getTimeInMillis();
    }
}
