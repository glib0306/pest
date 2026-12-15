# GPI-DOC-08 Information security: statement of applicability

| Field | Value |
|---|---|
| Document ID | GPI-DOC-08 |
| Version | 1.0 |
| Status | Released |
| Date | 2026-12-13 |
| Standard followed | ISO/IEC 27001:2022, Annex A (controls from ISO/IEC 27002:2022) |

## 1 Scope

This statement covers the GPI product (app, firmware, licence generator, training project) and how it is developed and released. It lists the Annex A controls relevant to a small offline product, with the following for each:
- whether the control applies;
- how it is implemented;
- the evidence;
- any gap.

Controls for a whole organisation (HR screening, physical premises and so on) are out of scope for this product document. They would be covered by an organisation's own information security management system. This statement is not a certificate.

## 2 Controls

| Control | Applies | Implementation | Evidence | Gap |
|---|---|---|---|---|
| 5.9 Inventory of information and assets | Yes | Document register; asset list in GPI-DOC-03 §8 and GPI-DOC-09 §2 | GPI-DOC-00, 09 | — |
| 5.12 Classification of information | Yes | Classes: public (code, public keys, docs), confidential (private licence keys, issued licence log, training photos), personal/user (farm data on device) | `.gitignore` excludes `QR/dev-keys/*private*`, `QR/output/`, `self-study/data/` | — |
| 5.14 Information transfer | Yes | No network; files only (OFF-010); backups encrypted | `DataActivity.java`, `Crypto.java` | CSV/PDF exports are plain by design |
| 5.15 / 8.2 / 8.3 Access control | Yes | Local users and roles with PBKDF2 PINs (DEC-15); licence gating of modules (DEC-30); optional app lock with the admin PIN after a chosen time away (DEC-67) | `SettingsActivity.java`, `BaseActivity.java`, `Lock.java`, `LockActivity.java` | The app lock does not encrypt the database; the device lock screen is the user's responsibility |
| 5.17 Authentication information | Yes | PINs stored only as salted PBKDF2 hashes | `Crypto.java` | — |
| 5.34 Privacy and protection of PII | Yes | No location permission; optional marks on the farm photo only (DEC-58), no network, no accounts; `allowBackup=false` | `AndroidManifest.xml`, `Db.java` v6 | — |
| 8.5 Secure authentication (licences) | Yes | RSA-2048 SHA256withRSA, device binding (machine ID), activation, revocation, clock guard | `LicenseCodec.java`, `LicenseManager.java`, `selftest.js` | — |
| 8.7 Protection against malware | Partly | Minimal permissions; models verified by checksum before use; no code loaded at run time | `ModelRegistry.java` | — |
| 8.9 Configuration management | Yes | Git baselines, pinned tool versions | GPI-DOC-09 | — |
| 8.12 Data leakage prevention | Yes | No INTERNET permission; FileProvider for shared files only | Manifest | — |
| 8.13 Information backup | Yes | Encrypted backup, restore with safety copy | `DataActivity.java` | User must make backups |
| 8.15 Logging | Yes | `audit_log` table, shown in Data management | `Db.java`, `DataActivity.java` | — |
| 8.24 Use of cryptography | Yes | AES-256-GCM, PBKDF2 (20,000 iterations, HMAC-SHA1), RSA-2048, SHA-256, CRC (integrity only, not security) | `Crypto.java`, `LicenseCodec.java` | **Development keys in use; replace before production (NC-01).** PBKDF2 iteration count is modest for today's hardware; consider raising it with a new backup format version |
| 8.25 Secure development life cycle | Yes | Requirements → decisions → code comments → tests; review before release | GPI-DOC-01, 02, 05, 09 | No static security analysis tool yet |
| 8.26 Application security requirements | Yes | Requirements SRS-12-xx, SRS-14-01, OFF-xxx | GPI-DOC-01 | — |
| 8.28 Secure coding | Partly | Parameterised SQL queries; input checks in the licence generator | `selftest.js` | No formal coding standard document |
| 8.29 Security testing | Partly | Licence forgery, wrong key and tampered model are tested | `selftest.js`, `test_selfstudy.py` | No penetration test |
| 8.32 Change management | Yes | GPI-DOC-09 release procedure | — | — |
| 8.33 Test information | Yes | Tests use synthetic data and development keys only | tests | — |

## 3 Key management procedure (control 8.24)

1. Generate two new RSA-2048 key pairs on an offline PC with a standard tool (for example OpenSSL); the generator has no key tool of its own. Store each private key as Base64 PKCS#8 and each public key as Base64 X.509, using the same file names as the development keys. Never commit private keys; `.gitignore` already excludes `QR/dev-keys/*private*`.
2. Put the production public keys in `LicenseCodec.KEYS` (app) as key 1 (current) and key 2 (next), and in `APP_PUBLIC_KEYS` (`QR/generator/lib/license.js`). Rebuild and release the app and the generator (`QR/README.md`, "Before production").
3. Store the private keys encrypted, with two offline copies held by the licence administrator.
4. **Rotation.** Start signing with key 2, then release an app that has a new key 2 and keeps the old key 2 as key 1. Licences signed with key 1 stay valid until they expire.
5. **Compromise.** Revoke the affected licences, rotate immediately, and record a nonconformity (GPI-DOC-10).
