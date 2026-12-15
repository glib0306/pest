-- GPI reference-data merge.
-- Stored inside assets/db/gpi_seed.db (meta.merge_sql) by tools/build_seed_db.py, so the app ships one SQLite file.
-- Run by Seed.java with that file attached as "s", in one transaction, whenever its meta.seed_label differs from
-- app_settings.seed_version (new install, app update, restored backup).
-- Idempotent: existing records are matched by natural key (crop code, pest code, variety catalog ID,
-- document title, source code). Seeded records are 'draft' and are refreshed; reviewed records and
-- user data are kept. A line holding only the PRUNE mark splits the script: there Seed.java removes
-- draft records that the seed no longer contains (records still referenced by user data are kept).
-- Statements end with ";" at the end of a line. Must run on SQLite 3.8.10 (Android 6): no UPSERT,
-- UPDATE ... FROM, row values or window functions.

DROP TABLE IF EXISTS temp.seed_redo;
DROP TABLE IF EXISTS temp.seed_fresh;

-- ---------------------------------------------------------------- crops
UPDATE main.crops SET
  catalog_no      = (SELECT x.catalog_no      FROM s.crops x WHERE x.code = crops.code),
  name            = (SELECT x.name            FROM s.crops x WHERE x.code = crops.code),
  scientific_name = (SELECT x.scientific_name FROM s.crops x WHERE x.code = crops.code),
  family          = (SELECT x.family          FROM s.crops x WHERE x.code = crops.code),
  category        = (SELECT x.category        FROM s.crops x WHERE x.code = crops.code),
  subcategory     = (SELECT x.subcategory     FROM s.crops x WHERE x.code = crops.code),
  origin          = (SELECT x.origin          FROM s.crops x WHERE x.code = crops.code),
  season          = (SELECT x.season          FROM s.crops x WHERE x.code = crops.code),
  overview        = (SELECT x.overview        FROM s.crops x WHERE x.code = crops.code),
  emoji           = (SELECT x.emoji           FROM s.crops x WHERE x.code = crops.code),
  name_zh         = (SELECT x.name_zh         FROM s.crops x WHERE x.code = crops.code)
WHERE code IN (SELECT code FROM s.crops);

INSERT INTO main.crops(code, catalog_no, name, scientific_name, family, category, subcategory, origin, season, overview, emoji, name_zh)
SELECT code, catalog_no, name, scientific_name, family, category, subcategory, origin, season, overview, emoji, name_zh
FROM s.crops WHERE code NOT IN (SELECT code FROM main.crops WHERE code IS NOT NULL) ORDER BY rowid;

-- development stages: generic ones per category and crop-specific ones, only where none exist yet
INSERT INTO main.crop_stages(crop_id, category, stage_order, name)
SELECT NULL, x.category, x.stage_order, x.name FROM s.crop_stages x
WHERE x.crop_code IS NULL
  AND x.category NOT IN (SELECT category FROM main.crop_stages WHERE crop_id IS NULL AND category IS NOT NULL)
ORDER BY x.rowid;

INSERT INTO main.crop_stages(crop_id, category, stage_order, name)
SELECT c.id, x.category, x.stage_order, x.name FROM s.crop_stages x JOIN main.crops c ON c.code = x.crop_code
WHERE c.id NOT IN (SELECT crop_id FROM main.crop_stages WHERE crop_id IS NOT NULL)
ORDER BY x.rowid;

-- ---------------------------------------------------------------- varieties (stable catalog IDs, DEC-25)
INSERT OR IGNORE INTO main.varieties(crop_id, catalog_id, name, variety_type, origin, notes, source, verification_status)
SELECT c.id, x.catalog_id, x.name, x.variety_type, x.origin, x.notes, x.source, 'draft'
FROM s.varieties x JOIN main.crops c ON c.code = x.crop_code ORDER BY x.rowid;

UPDATE main.varieties SET
  name         = (SELECT x.name         FROM s.varieties x WHERE x.catalog_id = varieties.catalog_id),
  variety_type = (SELECT x.variety_type FROM s.varieties x WHERE x.catalog_id = varieties.catalog_id),
  origin       = (SELECT x.origin       FROM s.varieties x WHERE x.catalog_id = varieties.catalog_id),
  notes        = (SELECT x.notes        FROM s.varieties x WHERE x.catalog_id = varieties.catalog_id),
  source       = (SELECT x.source       FROM s.varieties x WHERE x.catalog_id = varieties.catalog_id)
WHERE verification_status = 'draft' AND catalog_id IN (SELECT catalog_id FROM s.varieties);

-- licence prices are price-list data, not reviewed content: refreshed for every catalog variety
UPDATE main.varieties SET
  licence_price    = (SELECT x.licence_price    FROM s.varieties x WHERE x.catalog_id = varieties.catalog_id),
  licence_currency = (SELECT x.licence_currency FROM s.varieties x WHERE x.catalog_id = varieties.catalog_id)
WHERE catalog_id IN (SELECT catalog_id FROM s.varieties);

-- ---------------------------------------------------------------- pests, diseases and weeds
-- Draft records that are still in the seed are rewritten: drop their seeded detail rows first.
CREATE TEMP TABLE seed_redo AS
SELECT p.id AS id FROM main.pests p WHERE p.verification_status = 'draft' AND p.code IN (SELECT code FROM s.pests);

DELETE FROM main.pest_taxonomy  WHERE pest_id IN (SELECT id FROM temp.seed_redo);
DELETE FROM main.pest_names     WHERE pest_id IN (SELECT id FROM temp.seed_redo);
DELETE FROM main.pest_hosts     WHERE pest_id IN (SELECT id FROM temp.seed_redo);
DELETE FROM main.pest_lifecycle WHERE pest_id IN (SELECT id FROM temp.seed_redo);
DELETE FROM main.pest_symptoms  WHERE pest_id IN (SELECT id FROM temp.seed_redo);
DELETE FROM main.control_methods   WHERE verification_status = 'draft' AND pest_id IN (SELECT id FROM temp.seed_redo);
DELETE FROM main.prediction_models WHERE verification_status = 'draft' AND pest_id IN (SELECT id FROM temp.seed_redo);
DELETE FROM main.pest_fts WHERE docid IN (SELECT id FROM temp.seed_redo);

UPDATE main.pests SET
  regions           = (SELECT x.regions           FROM s.pests x WHERE x.code = pests.code),
  eppo_code         = (SELECT x.eppo_code         FROM s.pests x WHERE x.code = pests.code),
  action_threshold  = (SELECT x.action_threshold  FROM s.pests x WHERE x.code = pests.code),
  countries         = (SELECT x.countries         FROM s.pests x WHERE x.code = pests.code),
  quarantine        = (SELECT x.quarantine        FROM s.pests x WHERE x.code = pests.code),
  scientific_name   = (SELECT x.scientific_name   FROM s.pests x WHERE x.code = pests.code),
  authority         = (SELECT x.authority         FROM s.pests x WHERE x.code = pests.code),
  category          = (SELECT x.category          FROM s.pests x WHERE x.code = pests.code),
  order_name        = (SELECT x.order_name        FROM s.pests x WHERE x.code = pests.code),
  family            = (SELECT x.family            FROM s.pests x WHERE x.code = pests.code),
  tags              = (SELECT x.tags              FROM s.pests x WHERE x.code = pests.code),
  overview          = (SELECT x.overview          FROM s.pests x WHERE x.code = pests.code),
  identification    = (SELECT x.identification    FROM s.pests x WHERE x.code = pests.code),
  lifecycle_summary = (SELECT x.lifecycle_summary FROM s.pests x WHERE x.code = pests.code),
  distribution      = (SELECT x.distribution      FROM s.pests x WHERE x.code = pests.code),
  seasonal          = (SELECT x.seasonal          FROM s.pests x WHERE x.code = pests.code),
  environment       = (SELECT x.environment       FROM s.pests x WHERE x.code = pests.code),
  damage            = (SELECT x.damage            FROM s.pests x WHERE x.code = pests.code),
  monitoring        = (SELECT x.monitoring        FROM s.pests x WHERE x.code = pests.code),
  prevention        = (SELECT x.prevention        FROM s.pests x WHERE x.code = pests.code),
  sources           = (SELECT x.sources           FROM s.pests x WHERE x.code = pests.code),
  last_updated      = (SELECT x.last_updated      FROM s.pests x WHERE x.code = pests.code)
WHERE id IN (SELECT id FROM temp.seed_redo);

INSERT INTO main.pests(code, regions, eppo_code, action_threshold, countries, quarantine, scientific_name, authority, category,
  order_name, family, tags, overview, identification, lifecycle_summary, distribution, seasonal, environment, damage, monitoring,
  prevention, sources, verification_status, last_updated)
SELECT code, regions, eppo_code, action_threshold, countries, quarantine, scientific_name, authority, category,
  order_name, family, tags, overview, identification, lifecycle_summary, distribution, seasonal, environment, damage, monitoring,
  prevention, sources, 'draft', last_updated
FROM s.pests WHERE code NOT IN (SELECT code FROM main.pests WHERE code IS NOT NULL) ORDER BY rowid;

-- All draft records in the seed (rewritten and new) receive their detail rows.
CREATE TEMP TABLE seed_fresh AS
SELECT p.id AS id, p.code AS code FROM main.pests p WHERE p.verification_status = 'draft' AND p.code IN (SELECT code FROM s.pests);
CREATE INDEX temp.idx_seed_fresh ON seed_fresh(code);

INSERT INTO main.pest_taxonomy(pest_id, rank, name, rank_order)
SELECT f.id, x.rank, x.name, x.rank_order FROM s.pest_taxonomy x JOIN temp.seed_fresh f ON f.code = x.pest_code ORDER BY x.rowid;

INSERT INTO main.pest_names(pest_id, name, language, is_primary)
SELECT f.id, x.name, x.language, x.is_primary FROM s.pest_names x JOIN temp.seed_fresh f ON f.code = x.pest_code ORDER BY x.rowid;

INSERT INTO main.pest_hosts(pest_id, crop_id, host_name, host_status)
SELECT f.id, (SELECT c.id FROM main.crops c WHERE c.code = x.host_name), x.host_name, x.host_status
FROM s.pest_hosts x JOIN temp.seed_fresh f ON f.code = x.pest_code ORDER BY x.rowid;

INSERT INTO main.pest_lifecycle(pest_id, stage_order, stage, description)
SELECT f.id, x.stage_order, x.stage, x.description FROM s.pest_lifecycle x JOIN temp.seed_fresh f ON f.code = x.pest_code ORDER BY x.rowid;

INSERT INTO main.pest_symptoms(pest_id, plant_part, symptom)
SELECT f.id, x.plant_part, x.symptom FROM s.pest_symptoms x JOIN temp.seed_fresh f ON f.code = x.pest_code ORDER BY x.rowid;

INSERT INTO main.control_methods(pest_id, method_type, title, description, region, evidence_source, effectiveness,
  environmental_impact, human_safety, resistance_mgmt, restrictions, verification_status)
SELECT f.id, x.method_type, x.title, x.description, x.region, x.evidence_source, x.effectiveness,
  x.environmental_impact, x.human_safety, x.resistance_mgmt, x.restrictions, 'draft'
FROM s.control_methods x JOIN temp.seed_fresh f ON f.code = x.pest_code ORDER BY x.rowid;

INSERT INTO main.prediction_models(pest_id, name, param, min_v, max_v, weight, description, source, verification_status)
SELECT f.id, x.name, x.param, x.min_v, x.max_v, x.weight, x.description, x.source, 'draft'
FROM s.prediction_models x JOIN temp.seed_fresh f ON f.code = x.pest_code ORDER BY x.rowid;

INSERT INTO main.pest_fts(docid, sci, names, category, taxonomy, hosts, symptoms, damage, distribution, seasonal)
SELECT f.id, x.sci, x.names, x.category, x.taxonomy, x.hosts, x.symptoms, x.damage, x.distribution, x.seasonal
FROM s.pest_search x JOIN temp.seed_fresh f ON f.code = x.pest_code ORDER BY x.rowid;

-- Other scientific names (DEC-68) are reference data with their own source, for every organism in the seed:
-- the seeded ones are replaced as a whole, the user's own are kept.
DELETE FROM main.pest_synonyms WHERE origin = 'seed';
INSERT INTO main.pest_synonyms(pest_id, name, kind, note, source, origin)
SELECT p.id, x.name, x.kind, x.note, x.source, 'seed' FROM s.pest_synonyms x JOIN main.pests p ON p.code = x.pest_code ORDER BY x.rowid;

-- Reviewed records keep their text: refresh presence and quarantine status, add Chinese names and new hosts.
UPDATE main.pests SET
  regions    = (SELECT x.regions    FROM s.pests x WHERE x.code = pests.code),
  countries  = (SELECT x.countries  FROM s.pests x WHERE x.code = pests.code),
  quarantine = (SELECT x.quarantine FROM s.pests x WHERE x.code = pests.code)
WHERE IFNULL(verification_status, '') <> 'draft' AND code IN (SELECT code FROM s.pests);

INSERT INTO main.pest_names(pest_id, name, language, is_primary)
SELECT p.id, x.name, x.language, x.is_primary FROM main.pests p JOIN s.pest_names x ON x.pest_code = p.code AND x.language = 'zh'
WHERE IFNULL(p.verification_status, '') <> 'draft'
  AND NOT EXISTS (SELECT 1 FROM main.pest_names y WHERE y.pest_id = p.id AND y.language = 'zh')
ORDER BY x.rowid;

INSERT INTO main.pest_hosts(pest_id, crop_id, host_name, host_status)
SELECT p.id, (SELECT c.id FROM main.crops c WHERE c.code = x.host_name), x.host_name, x.host_status
FROM main.pests p JOIN s.pest_hosts x ON x.pest_code = p.code
WHERE IFNULL(p.verification_status, '') <> 'draft'
  AND NOT EXISTS (SELECT 1 FROM main.pest_hosts y WHERE y.pest_id = p.id AND y.host_name = x.host_name)
ORDER BY x.rowid;

-- ---------------------------------------------------------------- library, sources, variety reactions
INSERT INTO main.knowledge_docs(title, category, body, source)
SELECT title, category, body, source FROM s.knowledge_docs
WHERE title NOT IN (SELECT title FROM main.knowledge_docs WHERE title IS NOT NULL) ORDER BY rowid;

INSERT INTO main.knowledge_fts(docid, title, body)
SELECT id, title, body FROM main.knowledge_docs WHERE id NOT IN (SELECT docid FROM main.knowledge_fts);

INSERT INTO main.data_sources(code, name, url, license, notes)
SELECT code, name, url, license, notes FROM s.data_sources
WHERE code NOT IN (SELECT code FROM main.data_sources WHERE code IS NOT NULL) ORDER BY rowid;

INSERT OR IGNORE INTO main.variety_reactions(variety_id, pest_id, reaction, note, source)
SELECT v.id, p.id, x.reaction, x.note, x.source
FROM s.variety_reactions x JOIN main.varieties v ON v.catalog_id = x.catalog_id JOIN main.pests p ON p.code = x.pest_code
ORDER BY x.rowid;

-- #PRUNE

-- ---------------------------------------------------------------- host links and version
-- free-text hosts left behind by removed crops, then link hosts to crops that now exist
UPDATE main.pest_hosts SET crop_id = NULL WHERE crop_id IS NOT NULL AND crop_id NOT IN (SELECT id FROM main.crops);
UPDATE main.pest_hosts SET crop_id = (SELECT c.id FROM main.crops c WHERE c.code = pest_hosts.host_name)
WHERE crop_id IS NULL AND host_name IN (SELECT code FROM main.crops WHERE code IS NOT NULL);

-- ---------------------------------------------------------------- reference photos (replaced as a whole)
DELETE FROM main.media;
INSERT INTO main.media(kind, key, file, title, author, license, license_url, source_url)
SELECT kind, key, file, title, author, license, license_url, source_url FROM s.media ORDER BY kind, key;

INSERT OR REPLACE INTO main.app_settings(key, value) SELECT 'seed_version', value FROM s.meta WHERE key = 'seed_label';

DROP TABLE IF EXISTS temp.seed_redo;
DROP TABLE IF EXISTS temp.seed_fresh;
