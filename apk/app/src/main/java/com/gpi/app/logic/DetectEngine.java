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
 *   (plant part + words)  ·  AI leaf symptom (words of the symptom the LeafSymptom model saw)  ·
 *   environment fit from live sensor data (the organism's risk rules).
 * Weights are re-normalised over the evidence that is actually available, and every candidate
 * carries readable evidence lines so the user can judge the result. Nothing is guessed: with no
 * evidence at all the list is empty.
 */
public final class DetectEngine {
    private DetectEngine() {}

    /** Highest score for a candidate whose only evidence is the AI leaf symptom (just below "Possible"). */
    static final double SYMPTOM_ONLY_MAX = 0.29;
    /** Below this an image-model probability is not evidence that the organism is in the photo (DEC-56). */
    static final float AI_MIN = 0.05f;
    /** Highest score labelled "Possible" (label() says "Good match" from 0.5). */
    static final double POSSIBLE_MAX = 0.49;
    static final double W_AI = 0.45, W_HOST = 0.25, W_SYM = 0.15, W_ENV = 0.15, W_AISYM = 0.10;
    /** AI symptoms below this confidence are not used. */
    static final float AISYM_MIN = 0.5f;
    /** Weight factor for AI evidence from a model not validated on real field photos. */
    static final double UNVALIDATED = 0.5;

    /** A symptom seen by the LeafSymptom model: its title, search words and confidence. */
    public static class Symptom {
        public String title, keywords;
        public float conf;
        public Symptom(String t, String k, float c) { title = t; keywords = k; conf = c; }
    }

    public static class Inputs {
        public Long cropId, varietyId;
        public String part;            // pest / disease / weed, or null for all
        public String plantPart;       // leaf, stem, root, fruit, ... or null
        public String text;            // free words: symptoms, colours, shapes
        public RiskEngine.Inputs env = new RiskEngine.Inputs();
        public Map<String, Float> ai = new HashMap<>();   // pest code or scientific name -> confidence
        public List<Symptom> aiSymptoms = new ArrayList<>();
        public boolean aiValidated, aiSymptomsValidated;   // field-validated models count in full
        /** The crop is the photo's unsure answer (DEC-54 "please check"): a leaf symptom on it names no organism. */
        public boolean cropUnsure;
    }

    public static class Candidate {
        public long pestId;
        public String name, commonName, category;
        public double score;
        /** Score before the context-only cap, used to order candidates that the cap made equal. */
        public double raw;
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

        // AI leaf symptoms: organisms whose description mentions the symptom words
        android.util.LongSparseArray<Symptom> aiSymHits = new android.util.LongSparseArray<>();
        for (Symptom sy : in.aiSymptoms) {
            if (sy.conf < AISYM_MIN || sy.keywords == null) continue;
            for (String word : sy.keywords.trim().split("\\s+")) {
                String q = Db.ftsQuery(word);
                if (q == null) continue;
                for (Row r : db.rows("SELECT docid FROM pest_fts WHERE pest_fts MATCH ?", q)) {
                    Symptom old = aiSymHits.get(r.l("docid"));
                    if (old == null || old.conf < sy.conf) aiSymHits.put(r.l("docid"), sy);
                }
            }
        }
        boolean haveAiSym = aiSymHits.size() > 0;

        java.util.Set<Long> textHits = new java.util.HashSet<>();
        if (haveText) for (Row r : db.rows("SELECT docid FROM pest_fts WHERE pest_fts MATCH ?", fts)) textHits.add(r.l("docid"));

        // Evidence tables are read once per ranking instead of once per organism (was ~3 queries × pool size).
        android.util.LongSparseArray<String> reactions = new android.util.LongSparseArray<>();
        if (in.cropId != null && in.varietyId != null)
            for (Row r : db.rows("SELECT pest_id, reaction FROM variety_reactions WHERE variety_id=?", in.varietyId)) reactions.put(r.l("pest_id"), r.get("reaction"));
        java.util.Set<Long> partHits = new java.util.HashSet<>();
        if (havePart)
            for (Row r : db.rows("SELECT DISTINCT pest_id FROM pest_symptoms WHERE plant_part LIKE ?", "%" + in.plantPart + "%")) partHits.add(r.l("pest_id"));
        android.util.LongSparseArray<List<Row>> rules = haveEnv ? RiskEngine.rulesByPest(c) : null;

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
            double wAi = in.aiValidated ? W_AI : W_AI * UNVALIDATED;
            if (haveAi) {
                wsum += wAi;
                if (conf != null) {
                    sum += wAi * conf;
                    k.aiConf = conf;
                    k.evidence.add(conf >= AI_MIN ? String.format(Locale.US, "• AI image match %.0f%%", conf * 100)
                            : String.format(Locale.US, "• The photo does not match it (AI %.0f%%)", conf * 100));
                }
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

            // AI leaf symptom
            Symptom as = aiSymHits.get(id);
            double wAiSym = in.aiSymptomsValidated ? W_AISYM : W_AISYM * UNVALIDATED;
            if (haveAiSym) {
                wsum += wAiSym;
                if (as != null) { sum += wAiSym * as.conf; k.evidence.add(String.format(Locale.US, "• AI saw %s (%.0f%%)", as.title.toLowerCase(Locale.ROOT), as.conf * 100)); }
            }

            // keep only candidates with some positive evidence (environment alone never proposes an organism;
            // an AI symptom alone does not either, unless nothing else narrows the list)
            boolean aiHit = k.aiConf != null && k.aiConf >= AI_MIN;
            boolean positive = aiHit || isHost || sym > 0 || (as != null && in.cropId == null && !havePart && !haveText);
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
            k.raw = k.score;
            // Evidence that this organism is present: an image match, the affected part or the description, or the AI
            // leaf symptom on a crop it attacks. Without it the candidate rests on context only: a leaf symptom shared
            // by dozens of organisms, or being a known pest of the crop (a prior, true of every major pest at once;
            // DEC-56). All such candidates tie and their order is only alphabetical, so they stay "Weak" and no
            // organism is named from them.
            boolean presence = aiHit || sym > 0 || (as != null && isHost && !in.cropUnsure);
            if (!presence) k.score = Math.min(k.score, SYMPTOM_ONLY_MAX);
            // when the only sign of presence comes from models not validated on field photos, the candidate stays at
            // most "Possible", as the models themselves do (DEC-40): the rest of its score is the crop prior
            boolean checked = (aiHit && in.aiValidated) || sym > 0 || (as != null && isHost && in.aiSymptomsValidated && !in.cropUnsure);
            if (presence && !checked) k.score = Math.min(k.score, POSSIBLE_MAX);
            out.add(k);
        }
        // highest score first; ties in a fixed order so the list and the "too close" check are stable
        Collections.sort(out, (a, b) -> {
            int s = Double.compare(b.score, a.score);
            if (s == 0) s = Double.compare(b.raw, a.raw);   // e.g. major pests of the crop before minor ones
            return s != 0 ? s : a.name.compareTo(b.name);
        });
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    /** Words for a fused score. */
    public static String label(double s) {
        return s >= 0.75 ? "Strong match" : s >= 0.5 ? "Good match" : s >= 0.3 ? "Possible" : "Weak";
    }
}
