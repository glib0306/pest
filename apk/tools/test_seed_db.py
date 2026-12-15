#!/usr/bin/env python3
"""Desktop test of the reference-data merge (assets/db/seed_merge.sql) against the app's real schema.

The schema is read from Db.java and the merge is executed the way Seed.java does it (same statement
splitting, same prune rules), on the SQLite library bundled with Python. Scenarios:
  1. new install        - every seed record arrives, counts match the seed, FTS search works
  2. repeated merge     - idempotent: no duplicates, row IDs unchanged
  3. app update         - reviewed records keep their text, user data survives, removed seed records are
                          pruned unless user data still refers to them, new records are added
Usage:  python tools/test_seed_db.py
"""
import os
import re
import shutil
import sqlite3
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
APK = os.path.dirname(HERE)
MAIN = os.path.join(APK, "app", "src", "main")
DB_JAVA = os.path.join(MAIN, "java", "com", "gpi", "app", "core", "Db.java")
SEED_DB = os.path.join(MAIN, "assets", "db", "gpi_seed.db")
ASSETS = os.path.join(MAIN, "assets")
MERGE_SQL_SOURCE = os.path.join(HERE, "seed_merge.sql")   # embedded in gpi_seed.db as meta.merge_sql

failures = []


def check(cond, msg):
    print(("  ok    " if cond else "  FAIL  ") + msg)
    if not cond:
        failures.append(msg)


# ---------------------------------------------------------------- schema from Db.java
TOKEN = re.compile(r'"((?:[^"\\]|\\.)*)"|([A-Za-z_]\w*)|(\+)|(,)|(\{)|(\})|(;)')


def java_strings(src):
    """Evaluates the String constants and the SCHEMA array of Db.java (literals, names and '+')."""
    consts = {}
    for m in re.finditer(r'static final String (\w+)\s*=\s*(.*?);\s*\n', src, re.S):
        consts[m.group(1)] = concat(m.group(2), consts)
    body = re.search(r'static final String\[\] SCHEMA = \{(.*?)\n\s*\};', src, re.S).group(1)
    items, cur = [], []
    for m in TOKEN.finditer(body):
        if m.group(4):
            items.append(cur); cur = []
        else:
            cur.append(m)
    if cur:
        items.append(cur)
    return [value(parts, consts) for parts in items if parts]


def concat(expr, consts):
    return value(list(TOKEN.finditer(expr)), consts)


def value(tokens, consts):
    out = ""
    for m in tokens:
        if m.group(1) is not None:
            out += bytes(m.group(1), "utf-8").decode("unicode_escape").encode("latin-1").decode("utf-8")
        elif m.group(2):
            out += consts[m.group(2)]
    return out


def new_app_db(path):
    with open(DB_JAVA, encoding="utf-8") as f:
        schema = java_strings(f.read())
    db = sqlite3.connect(path, isolation_level=None)
    db.execute("PRAGMA foreign_keys=ON")
    for s in schema:
        db.execute(s)
    return db


# ---------------------------------------------------------------- merge, as Seed.java runs it
def statements(script):
    out, cur = [], []
    for line in script.split("\n"):
        t = line.strip()
        if not t or t.startswith("--"):
            continue
        cur.append(line)
        if t.endswith(";"):
            out.append("\n".join(cur).strip()); cur = []
    if "".join(cur).strip():
        out.append("\n".join(cur).strip())
    return out


def try_delete(db, table, rid):
    try:
        return db.execute("DELETE FROM main.%s WHERE id=?" % table, (rid,)).rowcount > 0
    except sqlite3.IntegrityError:
        return False


def prune(db):
    for (rid,) in db.execute("SELECT id FROM main.pests WHERE verification_status='draft' AND code NOT IN (SELECT code FROM s.pests)").fetchall():
        if try_delete(db, "pests", rid):
            db.execute("DELETE FROM main.pest_fts WHERE docid=?", (rid,))
    for (rid,) in db.execute("SELECT id FROM main.varieties WHERE verification_status='draft' AND catalog_id IS NOT NULL "
                             "AND catalog_id NOT IN (SELECT catalog_id FROM s.varieties)").fetchall():
        try_delete(db, "varieties", rid)
    for (rid,) in db.execute("SELECT c.id FROM main.crops c WHERE c.code NOT IN (SELECT code FROM s.crops) AND NOT EXISTS "
                             "(SELECT 1 FROM main.varieties v WHERE v.crop_id=c.id AND IFNULL(v.verification_status,'')<>'draft')").fetchall():
        try_delete(db, "crops", rid)


def seed_meta(seed_path, key):
    s = sqlite3.connect(seed_path)
    try:
        r = s.execute("SELECT value FROM meta WHERE key=?", (key,)).fetchone()
        return r[0] if r else None
    finally:
        s.close()


def merge(db, seed_path):
    script = seed_meta(seed_path, "merge_sql")   # the app reads the script from the seed file, as here
    assert script, "merge_sql missing in seed meta"
    parts = ("\n" + script + "\n").split("\n-- #PRUNE\n")
    assert len(parts) == 2, "merge script needs exactly one PRUNE line"
    before, after = parts
    db.execute("ATTACH DATABASE ? AS s", (seed_path,))
    try:
        assert db.execute("PRAGMA s.user_version").fetchone()[0] == 4
        db.execute("BEGIN")
        try:
            for st in statements(before):
                db.execute(st)
            prune(db)
            for st in statements(after):
                db.execute(st)
            db.execute("COMMIT")
        except Exception:
            db.execute("ROLLBACK")
            raise
    finally:
        db.execute("DETACH DATABASE s")


def n(db, sql, *a):
    return db.execute(sql, a).fetchone()[0]


def seed_count(table):
    s = sqlite3.connect(SEED_DB)
    try:
        return n(s, "SELECT COUNT(*) FROM " + table)
    finally:
        s.close()


REF_TABLES = ["crops", "varieties", "crop_stages", "pests", "pest_taxonomy", "pest_names", "pest_hosts", "pest_lifecycle",
              "pest_symptoms", "control_methods", "prediction_models", "knowledge_docs", "data_sources", "variety_reactions"]


def snapshot(db):
    return {t: db.execute("SELECT * FROM main.%s ORDER BY id" % t).fetchall() for t in REF_TABLES}


def main():
    try:  # Windows consoles: never fail on a character the code page lacks
        sys.stdout.reconfigure(errors="replace")
    except AttributeError:
        pass
    print("SQLite %s" % sqlite3.sqlite_version)
    label = seed_meta(SEED_DB, "seed_label")
    with open(MERGE_SQL_SOURCE, encoding="utf-8") as f:
        check(seed_meta(SEED_DB, "merge_sql") == f.read().replace("\r\n", "\n"), "gpi_seed.db holds the current tools/seed_merge.sql")
    check(sorted(os.listdir(os.path.dirname(SEED_DB))) == ["gpi_seed.db"], "assets/db holds only the SQLite file")
    tmp = tempfile.mkdtemp(prefix="gpi_seed_test_")
    try:
        # ------------------------------------------------------------ 1. new install
        print("1. new install")
        db = new_app_db(os.path.join(tmp, "app.db"))
        merge(db, SEED_DB)
        for t in REF_TABLES:
            check(n(db, "SELECT COUNT(*) FROM main." + t) == seed_count(t), "%s: %d rows" % (t, n(db, "SELECT COUNT(*) FROM main." + t)))
        check(n(db, "SELECT COUNT(*) FROM pest_fts") == 400, "pest_fts indexes 400 organisms")
        check(n(db, "SELECT COUNT(*) FROM knowledge_fts") == n(db, "SELECT COUNT(*) FROM knowledge_docs"), "knowledge_fts complete")
        check(n(db, "SELECT value FROM app_settings WHERE key='seed_version'") == label, "seed_version = " + label)
        check(db.execute("PRAGMA foreign_key_check").fetchall() == [], "no foreign key violations")
        check(n(db, "SELECT COUNT(*) FROM pests WHERE verification_status<>'draft'") == 0, "all seeded organisms are draft")
        check(n(db, "SELECT COUNT(*) FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id IS NULL "
                    "AND h.host_name IN (SELECT code FROM crops)") == 0, "every host that is a crop is linked")
        hit = db.execute("SELECT p.scientific_name FROM pest_fts f JOIN pests p ON p.id=f.docid WHERE pest_fts MATCH 'Magnaporthe*'").fetchall()
        check(len(hit) >= 1, "FTS search finds 'Magnaporthe*' (%s)" % (hit[0][0] if hit else "-"))
        zh = n(db, "SELECT COUNT(*) FROM pest_fts WHERE pest_fts MATCH ?", "稻瘟病")
        check(zh >= 1, "FTS search finds Chinese name 稻瘟病")
        check(n(db, "SELECT COUNT(*) FROM varieties WHERE catalog_id IS NOT NULL AND (licence_price IS NULL OR licence_price < 0 "
                    "OR IFNULL(licence_currency,'')='')") == 0, "every catalog variety has a licence price and currency")
        check(n(db, "SELECT COUNT(*) FROM crop_stages WHERE crop_id IS NULL") == 31, "31 generic development stages")
        check(n(db, "SELECT COUNT(*) FROM media") == seed_count("media"), "media: %d photos" % n(db, "SELECT COUNT(*) FROM media"))
        check(n(db, "SELECT COUNT(*) FROM media WHERE kind='crop' AND key NOT IN (SELECT code FROM crops)") == 0, "every crop photo belongs to a crop")
        check(n(db, "SELECT COUNT(*) FROM media WHERE kind='variety' AND key NOT IN (SELECT CAST(catalog_id AS TEXT) FROM varieties)") == 0,
              "every variety photo belongs to a variety")
        check(n(db, "SELECT COUNT(*) FROM media WHERE kind='pest' AND key NOT IN (SELECT code FROM pests)") == 0, "every organism photo belongs to an organism")
        check(n(db, "SELECT COUNT(*) FROM media WHERE kind NOT IN ('crop','variety','pest')") == 0, "photo kinds are crop, variety or pest")
        missing = [f for (f,) in db.execute("SELECT file FROM media") if not os.path.isfile(os.path.join(ASSETS, f))]
        check(not missing, "every photo file is bundled %s" % (missing[:3] if missing else ""))
        check(n(db, "SELECT COUNT(*) FROM media WHERE IFNULL(license,'')='' OR IFNULL(source_url,'')=''") == 0, "every photo has a licence and source")

        for _ in range(2):  # Teach GPI adds a photo once per organism (SelfStudy.add uses CONFLICT_IGNORE)
            db.execute("INSERT OR IGNORE INTO self_study_samples(label, image_path, source, created_at) VALUES('APHIGO','/x/a.jpg','camera',1)")
        check(n(db, "SELECT COUNT(*) FROM self_study_samples") == 1, "self-study photos: one row per photo and organism")
        syn_seed = seed_count("pest_synonyms")
        check(syn_seed > 0 and n(db, "SELECT COUNT(*) FROM pest_synonyms WHERE origin='seed'") == syn_seed,
              "pest_synonyms: %d seeded names" % syn_seed)
        check(n(db, "SELECT COUNT(*) FROM pest_synonyms WHERE IFNULL(source,'')=''") == 0, "every synonym has a source")
        tuta = db.execute("SELECT p.code FROM pest_fts f JOIN pests p ON p.id=f.docid WHERE pest_fts MATCH 'Tuta'").fetchall()
        check(("TUTAAB",) in tuta, "FTS search finds the former name Tuta absoluta")
        db.execute("INSERT INTO pest_synonyms(pest_id, name, kind, source, origin) SELECT id, 'Userus formerus', 'synonym', "
                   "'my notes', 'user' FROM pests WHERE code='TUTAAB'")

        # ------------------------------------------------------------ 2. repeated merge
        print("2. repeated merge (idempotent)")
        before = snapshot(db)
        merge(db, SEED_DB)
        check(n(db, "SELECT COUNT(*) FROM self_study_samples") == 1, "seed merge keeps the user's self-study photos")
        check(n(db, "SELECT COUNT(*) FROM pest_synonyms WHERE origin='seed'") == syn_seed, "seeded synonyms: no duplicates")
        check(n(db, "SELECT COUNT(*) FROM pest_synonyms WHERE origin='user'") == 1, "seed merge keeps the user's own synonym")
        after = snapshot(db)
        for t in REF_TABLES:
            if t in ("pest_taxonomy", "pest_names", "pest_hosts", "pest_lifecycle", "pest_symptoms", "control_methods", "prediction_models"):
                # draft detail rows are rewritten: same content, new row IDs
                check(sorted(map(repr, (r[1:] for r in before[t]))) == sorted(map(repr, (r[1:] for r in after[t]))), "%s: same content" % t)
            else:
                check(before[t] == after[t], "%s: unchanged" % t)
        check(n(db, "SELECT COUNT(*) FROM pest_fts") == 400, "pest_fts still 400 rows")
        check(n(db, "SELECT COUNT(*) FROM media") == seed_count("media"), "media: same count")

        # ------------------------------------------------------------ 3. app update with user data
        print("3. app update: reviewed records, user data, removed and new seed records")
        rice_blast = n(db, "SELECT id FROM pests WHERE scientific_name LIKE 'Pyricularia%' OR scientific_name LIKE 'Magnaporthe%' LIMIT 1")
        db.execute("UPDATE pests SET verification_status='verified', overview='Expert text', regions='OLD' WHERE id=?", (rice_blast,))
        db.execute("DELETE FROM pest_names WHERE pest_id=? AND language='zh'", (rice_blast,))
        db.execute("DELETE FROM pest_hosts WHERE pest_id=? AND id=(SELECT MAX(id) FROM pest_hosts WHERE pest_id=?)", (rice_blast, rice_blast))
        hosts_before = n(db, "SELECT COUNT(*) FROM pest_hosts WHERE pest_id=?", rice_blast)
        # two organisms that the new seed drops: one used in a screening, one unused
        used, unused = [r[0] for r in db.execute("SELECT id FROM pests WHERE id<>? ORDER BY id LIMIT 2", (rice_blast,))]
        used_code, unused_code = (n(db, "SELECT code FROM pests WHERE id=?", i) for i in (used, unused))
        db.execute("INSERT INTO screening_records(id, started_at) VALUES(1, 0)")
        db.execute("INSERT INTO pest_counts(screening_id, pest_id, count) VALUES(1, ?, 5)", (used,))
        # a reviewed variety whose catalog ID the seed drops, and a draft one that is simply dropped
        var_kept, var_dropped = [r[0] for r in db.execute("SELECT catalog_id FROM varieties ORDER BY id LIMIT 2")]
        db.execute("UPDATE varieties SET verification_status='verified' WHERE catalog_id=?", (var_kept,))
        # a user-created organism and crop that the seed never had
        db.execute("INSERT INTO pests(code, scientific_name, category, verification_status) VALUES('user_x', 'Userus testus', 'pest', 'user')")
        db.execute("INSERT INTO crops(code, name, category) VALUES('user_crop', 'My crop', 'crop')")

        seed2 = os.path.join(tmp, "seed2.db")
        shutil.copy(SEED_DB, seed2)
        s2 = sqlite3.connect(seed2)
        for code in (used_code, unused_code):
            for t in ("pest_taxonomy", "pest_names", "pest_hosts", "pest_lifecycle", "pest_symptoms", "control_methods",
                      "prediction_models", "pest_search", "variety_reactions"):
                s2.execute("DELETE FROM %s WHERE pest_code=?" % t, (code,))
            s2.execute("DELETE FROM pests WHERE code=?", (code,))
        for cid in (var_kept, var_dropped):
            s2.execute("DELETE FROM variety_reactions WHERE catalog_id=?", (cid,))
            s2.execute("DELETE FROM varieties WHERE catalog_id=?", (cid,))
        s2.execute("INSERT INTO pests(code, scientific_name, category, regions, verification_status, last_updated) "
                   "VALUES('new_one', 'Novus organismus', 'pest', 'P', 'draft', '2027-01-01')")
        s2.execute("INSERT INTO pest_names VALUES('new_one', 'New pest', 'en', 1)")
        s2.execute("INSERT INTO pest_search(pest_code, sci, names, category) VALUES('new_one', 'Novus organismus', 'New pest', 'pest')")
        dropped_photo = s2.execute("SELECT kind, key FROM media ORDER BY kind, key LIMIT 1").fetchone()
        if dropped_photo:
            s2.execute("DELETE FROM media WHERE kind=? AND key=?", dropped_photo)
        s2.execute("UPDATE meta SET value='9.9.9 (2027-01-01)' WHERE key='seed_label'")
        s2.commit(); s2.close()

        merge(db, seed2)
        r = db.execute("SELECT verification_status, overview, regions FROM pests WHERE id=?", (rice_blast,)).fetchone()
        check(r[0] == "verified" and r[1] == "Expert text", "reviewed organism keeps its text and status")
        check(r[2] != "OLD", "reviewed organism: presence (regions) refreshed from seed")
        check(n(db, "SELECT COUNT(*) FROM pest_names WHERE pest_id=? AND language='zh'", rice_blast) >= 1, "reviewed organism: Chinese names restored")
        check(n(db, "SELECT COUNT(*) FROM pest_hosts WHERE pest_id=?", rice_blast) == hosts_before + 1, "reviewed organism: missing host added once")
        check(n(db, "SELECT COUNT(*) FROM pests WHERE id=?", used) == 1, "dropped organism still used by a screening is kept")
        check(n(db, "SELECT COUNT(*) FROM pests WHERE id=?", unused) == 0, "dropped unused organism is removed")
        check(n(db, "SELECT COUNT(*) FROM pest_fts WHERE docid=?", unused) == 0, "...and removed from search")
        check(n(db, "SELECT COUNT(*) FROM pest_counts WHERE pest_id=?", used) == 1, "screening count survives")
        check(n(db, "SELECT COUNT(*) FROM varieties WHERE catalog_id=?", var_kept) == 1, "reviewed variety dropped from seed is kept")
        check(n(db, "SELECT COUNT(*) FROM varieties WHERE catalog_id=?", var_dropped) == 0, "draft variety dropped from seed is removed")
        check(n(db, "SELECT COUNT(*) FROM pests WHERE code='user_x'") == 1, "user organism untouched")
        check(n(db, "SELECT COUNT(*) FROM pest_synonyms WHERE origin='user'") == 1, "app update keeps the user's own synonym")
        s2 = sqlite3.connect(seed2)
        codes2 = [r[0] for r in s2.execute("SELECT pest_code FROM pest_synonyms")]
        s2.close()
        present = {r[0] for r in db.execute("SELECT code FROM pests")}
        check(n(db, "SELECT COUNT(*) FROM pest_synonyms WHERE origin='seed'") == len([c for c in codes2 if c in present]),
              "seeded synonyms replaced by the new seed's")
        check(n(db, "SELECT COUNT(*) FROM pests WHERE code='new_one'") == 1, "new seed organism added")
        check(n(db, "SELECT COUNT(*) FROM pest_fts WHERE pest_fts MATCH 'Novus*'") == 1, "new organism searchable")
        check(n(db, "SELECT value FROM app_settings WHERE key='seed_version'") == "9.9.9 (2027-01-01)", "seed_version updated")
        if dropped_photo:
            check(n(db, "SELECT COUNT(*) FROM media WHERE kind=? AND key=?", *dropped_photo) == 0, "photo dropped from seed is removed")
        check(db.execute("PRAGMA foreign_key_check").fetchall() == [], "no foreign key violations")
        # the test's user organism was inserted without an index row; every other organism is indexed exactly once
        check(n(db, "SELECT COUNT(DISTINCT docid) FROM pest_fts") == n(db, "SELECT COUNT(*) FROM pest_fts")
              == n(db, "SELECT COUNT(*) FROM pests WHERE code<>'user_x'"), "every organism indexed once (%d)" % n(db, "SELECT COUNT(*) FROM pest_fts"))
        db.close()
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    print("\n%s" % ("ALL PASSED" if not failures else "%d FAILED" % len(failures)))
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
