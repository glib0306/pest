package com.gpi.app.logic;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Detection = evidence fusion. Ranks pests, diseases and weeds for a photo/observation by combining:
 *   AI image score (when a verified model ran)  ·  host match (crop, major/minor)  ·  symptom match
 *   (plant part + words)  ·  environment fit from live sensor data (the organism's risk rules).
 * Weights are re-normalised over the evidence that is actually available, and every candidate
 * carries readable evidence lines so the user can judge the result. Nothing is guessed: with no
 * evidence at all the list is empty.
 */
public final class DetectEngine {
    private DetectEngine() {}

    static final double W_AI = 0.45, W_HOST = 0.25, W_SYM = 0.15, W_ENV = 0.15;

    public static class Inputs {
        public Long cropId, varietyId;
        public String part;            // pest / disease / weed, or null for all
        public String plantPart;       // leaf, stem, root, fruit, ... or null
        public String text;            // free words: symptoms, colours, shapes
        public RiskEngine.Inputs env = new RiskEngine.Inputs();
        public Map<String, Float> ai = new HashMap<>();   // pest code or scientific name -> confidence
    }

    public static class Candidate {
        public long pestId;
        public String name, commonName, category;
        public double score;
        public Float aiConf;
        public List<String> evidence = new ArrayList<>();
    }

    public static List<Candidate> rank(Context c, Inputs in, int limit) {
        Db db = Db.get(c);
        boolean haveAi = !in.ai.isEmpty();
        boolean haveEnv = in.env.temp != null || in.env.rh != null || in.env.soil != null || in.env.light != null;
        String fts = Db.ftsQuery(in.text == null ? "" : in.text);
        boolean haveText = fts != null;
        boolean havePart = in.plantPart != null;

        // candidate pool: hosts of the crop, AI labels, text matches; else everything in the part
        StringBuilder sql = new StringBuilder("SELECT p.id, p.code, p.scientific_name, p.category, " +
                "(SELECT group_concat(name,' · ') FROM (SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 ORDER BY n.language)) cn");
        List<Object> args = new ArrayList<>();
        if (in.cropId != null) { sql.append(", (SELECT host_status FROM pest_hosts h WHERE h.pest_id=p.id AND h.crop_id=? LIMIT 1) hs"); args.add(in.cropId); }
        sql.append(" FROM pests p WHERE 1=1 ");
        if (in.part != null) sql.append("AND p.category IN ").append(Pickers.catSql(in.part)).append(' ');
        List<Row> pool = db.rows(sql.toString(), args.toArray());

        java.util.Set<Long> textHits = new java.util.HashSet<>();
        if (haveText) for (Row r : db.rows("SELECT docid FROM pest_fts WHERE pest_fts MATCH ?", fts)) textHits.add(r.l("docid"));

        // Evidence tables are read once per ranking instead of once per organism (was ~3 queries × pool size).
        Map<Long, String> reactions = new HashMap<>();
        if (in.cropId != null && in.varietyId != null)
            for (Row r : db.rows("SELECT pest_id, reaction FROM variety_reactions WHERE variety_id=?", in.varietyId)) reactions.put(r.l("pest_id"), r.get("reaction"));
        java.util.Set<Long> partHits = new java.util.HashSet<>();
        if (havePart)
            for (Row r : db.rows("SELECT DISTINCT pest_id FROM pest_symptoms WHERE plant_part LIKE ?", "%" + in.plantPart + "%")) partHits.add(r.l("pest_id"));
        Map<Long, List<Row>> rules = haveEnv ? RiskEngine.rulesByPest(c) : null;

        List<Candidate> out = new ArrayList<>();
        for (Row p : pool) {
            long id = p.l("id");
            Candidate k = new Candidate();
            k.pestId = id;
            k.name = p.s("scientific_name");
            k.commonName = p.s("cn");
            k.category = p.s("category");
            double sum = 0, wsum = 0;

            // AI
            Float conf = in.ai.get(p.s("code"));
            if (conf == null) conf = in.ai.get(k.name);
            if (conf != null) conf = conf.isNaN() ? null : Math.max(0f, Math.min(1f, conf));
            if (haveAi) {
                wsum += W_AI;
                if (conf != null) { sum += W_AI * conf; k.aiConf = conf; k.evidence.add(String.format(Locale.US, "• AI image match %.0f%%", conf * 100)); }
            }
            // host
            boolean isHost = false;
            if (in.cropId != null) {
                wsum += W_HOST;
                String hs = p.s("hs");
                if ("major".equals(hs)) { sum += W_HOST; isHost = true; k.evidence.add("• Major " + Pickers.partWord(Pickers.partOf(k.category)) + " of this crop"); }
                else if (p.has("hs")) { sum += W_HOST * 0.6; isHost = true; k.evidence.add("• Recorded on this crop (minor)"); }
                String re = reactions.get(id);
                if (re != null) k.evidence.add("• Variety reaction: " + re);
            }
            // symptoms: plant part and description each count half when both were given
            double sym = 0;
            if (havePart && partHits.contains(id)) { sym += 0.5; k.evidence.add("• Affects the " + in.plantPart); }
            if (haveText && textHits.contains(id)) { sym += 0.5; k.evidence.add("• Matches your description"); }
            if (havePart || haveText) { wsum += W_SYM; sum += W_SYM * Math.min(1, sym * (havePart && haveText ? 1 : 2)); }

            // keep only candidates with some positive evidence (environment alone never proposes an organism)
            boolean positive = (k.aiConf != null) || isHost || sym > 0;
            if (!positive) continue;

            // environment
            if (haveEnv) {
                Double fit = RiskEngine.envFit(rules.get(id), in.env, null);
                if (fit != null) {
                    wsum += W_ENV;
                    sum += W_ENV * fit;
                    k.evidence.add(String.format(Locale.US, "• Current conditions %s (%.0f%% of rules met)", fit >= 0.67 ? "favour it" : fit >= 0.34 ? "partly favour it" : "do not favour it", fit * 100));
                }
            }
            k.score = wsum > 0 ? Math.max(0, Math.min(1, sum / wsum)) : 0;
            out.add(k);
        }
        // highest score first; ties in a fixed order so the list and the "too close" check are stable
        Collections.sort(out, (a, b) -> {
            int s = Double.compare(b.score, a.score);
            return s != 0 ? s : a.name.compareTo(b.name);
        });
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    /** Words for a fused score. */
    public static String label(double s) {
        return s >= 0.75 ? "Strong match" : s >= 0.5 ? "Good match" : s >= 0.3 ? "Possible" : "Weak";
    }
}
