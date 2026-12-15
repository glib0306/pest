# GPI-DOC-00 Document register and document control

| Field | Value |
|---|---|
| Document ID | GPI-DOC-00 |
| Version | 1.0 |
| Status | Released |
| Date | 2026-12-13 |
| Owner | Project lead |
| Applies to | GPI — Global Pest Intelligence, app 1.4.0 (versionCode 6), GPI Lite feature set `gpi-feat-v2` |

## 1 Scope

This register lists the documents that describe and control the GPI project. It also sets the rules for identifying, reviewing, approving, changing and keeping those documents.

The document set is **structured according to** the International Standards named for each document. It is **not a claim of conformity or certification**: only an accredited certification body can certify a management system (for example ISO 9001 or ISO/IEC 27001) after an audit. Each document states what is in place, how it is verified, and what is still missing.

## 2 Normative references

| Reference | Used for |
|---|---|
| ISO 9001:2015, clause 7.5 | Control of documented information (this register) |
| ISO/IEC/IEEE 15289:2019 | Content of life-cycle information items |
| ISO/IEC/IEEE 12207:2017 | Software life-cycle processes (configuration, verification, release) |
| ISO/IEC/IEEE 29148:2018 | Requirements specification (GPI-DOC-01) |
| ISO/IEC/IEEE 42010:2022 | Architecture description (GPI-DOC-03) |
| ISO/IEC 25010:2023 | Product quality model (GPI-DOC-04) |
| ISO/IEC/IEEE 29119-3:2021 | Test documentation (GPI-DOC-05) |
| ISO/IEC 42001:2023, ISO/IEC 23894:2023, ISO/IEC 5338:2023, ISO/IEC 5259-2:2024 | AI management, AI risk, AI life cycle, data quality (GPI-DOC-06) |
| ISO 31000:2018 | Risk management (GPI-DOC-07) |
| ISO/IEC 27001:2022, Annex A | Information security controls (GPI-DOC-08) |
| ISO 9001:2015, clause 10.2 | Nonconformity and corrective action (GPI-DOC-10) |

## 3 Register

| ID | Title | Standard followed | Version | Status |
|---|---|---|---|---|
| GPI-DOC-00 | Document register and document control | ISO 9001 7.5, ISO/IEC/IEEE 15289 | 1.0 | Released |
| GPI-DOC-01 | Software and system requirements specification | ISO/IEC/IEEE 29148 | 1.1 | Draft |
| GPI-DOC-02 | Design decision log (DEC-xx) | ISO/IEC/IEEE 42010 (architecture decisions) | 1.0 | Released |
| GPI-DOC-03 | Architecture description | ISO/IEC/IEEE 42010 | 1.0 | Released |
| GPI-DOC-04 | Product quality evaluation | ISO/IEC 25010 | 1.0 | Released |
| GPI-DOC-05 | Test plan, test specification and test report | ISO/IEC/IEEE 29119-3 | 1.1 | Draft |
| GPI-DOC-06 | AI system documentation (policy, model card, data, oversight) | ISO/IEC 42001, 23894, 5338, 5259-2 | 1.0 | Released |
| GPI-DOC-07 | Risk register | ISO 31000 | 1.0 | Released |
| GPI-DOC-08 | Information security: statement of applicability | ISO/IEC 27001 Annex A | 1.0 | Released |
| GPI-DOC-09 | Configuration management and release procedure | ISO/IEC/IEEE 12207, 828 | 1.0 | Released |
| GPI-DOC-10 | Nonconformities and corrective actions | ISO 9001 10.2 | 1.0 | Released |
| GPI-DOC-11 | Gap analysis: BioGuard IIMS SRS v1.0 against GPI | ISO/IEC/IEEE 29148 | 1.0 | Draft |
| GPI-DOC-12 | Gap analysis: AgriGuard AI specification v1.0 against GPI | ISO/IEC/IEEE 29148 | 1.0 | Draft |

**Related project documents.** These are kept under the same control:
- `README.md`, `apk/README.md`, `QR/README.md`, `proteus/README.md`, `self-study/README.md`;
- `self-study/docs/FEATURES.md`, the binding specification of the GPI Lite features and localiser;
- `apk/docs/DATA_REVIEW_NOTES.md`;
- the user guide, thesis and journal paper (`userguide.docx`, `PHDthesis.docx`, `SCIjournal.docx`).

## 4 Control rules

1. **Identification.** Each document has an ID `GPI-DOC-nn`, a version `major.minor` and a status: Draft, Released or Withdrawn.
   - A change in meaning raises the major number. Corrections raise the minor number.
2. **Storage and history.** Documents are Markdown files in `docs/iso/` of the project's git repository. Git keeps the full change history, the author and the date of every version. No separate paper copy is controlled.
3. **Review and approval.** A change is reviewed by someone other than its author where possible, and approved by the project lead before release.
   - Approval is recorded as the commit that changes the status to Released.
   - For a single-person project, the self-review is recorded in the commit message.
4. **Change together with the code.** A change to a behaviour that a requirement (GPI-DOC-01) or decision (GPI-DOC-02) describes is committed with the document change, in the same commit.
   - The identifiers used in code comments (`SRS n`, `DEC-nn`, `OFF-nnn`, `HRS nn`) must keep pointing at the right items.
5. **Obsolete documents.** Withdrawn documents stay in the register with status Withdrawn and stay in the git history. They are not deleted.
6. **External documents.** Standards are referenced by number and year; their text is not copied into the repository. Data sources for reference data are listed in the app (About → Data sources) and in the `data_sources` table.
7. **Privacy.** Documents name roles, not people. They never contain personal contact details, private keys, passwords or licence files.

## 5 Roles

| Role | Responsibility |
|---|---|
| Project lead | Approves releases and documents, owns the risk register |
| Developer | Implements, keeps code comments and documents consistent, runs the tests |
| Plant protection specialist | Reviews reference data before release; checks photo labels before AI training (the app has no expert-review screen, DEC-41) |
| Licence administrator | Holds the private signing key offline and issues licences with the QR generator |
| Hardware engineer | Builds and tests the sensor gateway and nodes |

One person may hold several roles.
