# GPI (Global Pest Intelligence) License Generator (QR licences bound to a Machine ID)

This is a Windows desktop app (Electron) that issues **signed QR licences** for the GPI Android app. Each licence works only on the phone whose **Machine ID** it carries. The generator saves the licence as a **`.bmp`** image that the app opens directly. Everything runs offline.

```
 phone (GPI app)                         office PC (GPI License Generator)
 QR License → Device: Machine ID  ─────►  Machine ID + crop/varieties + parts/modules + dates
                                          signed with the RSA-2048 private key
 QR License → Import → Open QR    ◄─────  GPI-…_1A2B3C4D.bmp   (activated on import, this phone only)
 license file (.bmp)
```

## Folder

| Path | Contents |
|---|---|
| `GPI License Generator-win32-x64/GPI License Generator.exe` | The program, built with `npm run pack`. **Not in git**: the build is about 220 MB, and GitHub's limit is 100 MB per file. |
| `generator/` | Source: Electron main process (`main.js`), user interface (`renderer/`), licence format, checks and signing (`lib/license.js`), scanner-safety check for the QR layout (`lib/qrcheck.js`), BMP writer (`lib/bmp.js`), command line (`cli.js`) and self-test. |
| `generator/catalog.json` | Crops and varieties with their licence catalogue IDs and licence prices. Generated from the app's seed by `tools/make_catalog.py`. |
| `generator/lib/price.js` | Licence cost: the sum of the prices of the varieties in the licence scope |
| `generator/lib/package.js`, `generator/pkg.js` | Signed update packages (`.gpipkg`): building, signing self-check, verifying; command line |
| `dev-keys/` | Development keys. **Only the public halves are in git.** Keep the `*_private_pkcs8.b64` files on the issuing PC only. |
| `output/` | Default save folder for `.bmp` files, the matching `.txt` files and `issued_licenses.csv`. Not in git, because it holds customer data. |

## Building (Node 12 or later)

```
cd QR/generator
npm install
npm start            # run without packaging
npm run selftest     # sign + verify a licence and an activation with dev key 1, input checks, BMP writer, QR layout
npm run pack         # -> QR/GPI License Generator-win32-x64/GPI License Generator.exe
```

The project uses Electron 22, which is the newest Electron that supports Node 12, and electron-packager 15.

After changing the app's crop/variety seed or its prices (`apk/data/seed/prices.json`), run `python QR/tools/make_catalog.py` and then rebuild.

**Licence cost.** Each variety in the list shows its price, and the form shows the cost of the current scope: the ticked varieties, or every variety of the crop when none are ticked, or every variety of the category for "All". The cost is shown when the licence is signed and written to the `price` column of `issued_licenses.csv` (older logs get the column added to their header).

## Issuing a licence

1. On the phone, open **GPI → QR License → Device**. Copy or share the Machine ID, which looks like `GPI1M:1A2B-3C4D-…`.
2. In the generator:
   - Paste the Machine ID; it is checked as you type.
   - Choose the scope: category, crop, specific varieties (none ticked means all varieties), parts (pests, diseases, weeds), modules, and the validity period.
   - There is no licence ID or owner to fill in: the licence ID is made automatically from the date, time and Machine ID (`GPI-yyMMddHHmmss-XXXX`) and shown under the QR. The owner is left empty.
3. Press **Generate QR license**, then **Save .bmp**. The licence text is also saved as `.txt`, and every issue is logged in `issued_licenses.csv`; see the **Issued** tab.
4. Send the `.bmp` to the phone by USB, Bluetooth or a messenger.
5. In the app, either:
   - tap **QR License → Import → Open QR license file**, or
   - tap the `.bmp` in a file manager and choose *GPI license import*.

   You can also scan the QR on screen with the camera.

**Checks before a QR is shown:**
- Every field is validated first: real calendar dates (2026-02-30 is refused), category, variety IDs, module bits, text lengths, and that single varieties have a crop.
- Every signature is verified with the public key built into the app, the same check the phone makes.
- The generator warns if the licence ID was already issued to another Machine ID.
- **Scanner-safe layout.** The app reads `.bmp` files with ZXing. In a pixel-perfect picture, some QR mask patterns leave spots in the data that look exactly like the corner squares. ZXing can then pick a wrong corner, and import fails even though the code is valid. Before this fix, this affected about half of the generated codes. The generator now checks each mask on the exact pixels it will save, using a port of ZXing's finder-pattern test (`lib/qrcheck.js`), and uses a mask without such spots. It tries error correction M first, then Q, then L. The phone reads every combination.

**Security:** the window never handles key files, signed text or save paths. The main process keeps the key it found, signs, and saves by a token for the result it signed. File names are sanitised, and *Show in folder* reveals only files saved in the current session.

**Signing key:** licences are always signed with key 1. The generator finds `dev-keys/gpi_license_key1_private_pkcs8.b64` next to the program; if it is missing, **Generate QR license** explains where to put it. Before signing, it checks that the key matches the public key built into the app. A licence signed with a key that doesn't match would be rejected on the phone, so the generator refuses to sign with it.

## Command line

```
node cli.js --machine GPI1M:1A2B-…-F809 --category 0 --crop rice --varieties 1004,1005 --until 2027-12-31 --out lic.bmp
node cli.js --activate "GPI1A:<license id>:<device id>" --out act.bmp
node cli.js --help
```

The command line uses the same checks, the same licence ID rule (`GPI-yyMMddHHmmss-XXXX`), the same QR layout and the same `.bmp` + `.txt` output as the window. `--owner` (optional) and `--activate` (activation codes for older device-limited licences) remain available only on the command line. Unknown options are refused. `--parts` takes the letters `p`, `d` and `w`.

## Signed update packages (DEC-44)

A `.gpipkg` file updates phones offline. The user opens it in the app under **Data management → 📦 Signed update packages**. There are four types:

| Type | Input | What the app does |
|---|---|---|
| `revocations` | CSV `license_id, day` | Marks those licences revoked |
| `registrations` | CSV `product_name, active_ingredient, moa_group, registration_no, target_pests, crops, phi_days, rei_hours, valid_until, pollinator_risk, pollinator_source`, plus `--country` | Replaces that country's registered-product list |
| `knowledge` | CSV or JSON `title, category, body, source` | Adds or updates library documents |
| `resistance` | CSV `pest_code, moa_system, moa_group, country, first_year, active_ingredient, note, source` (`moa_system` HRAC, FRAC or IRAC; group and source required), optional `--country` | Replaces the earlier package cases (of that country, if given); cases the user entered are kept |

Make packages in the window (**Update packages** tab) or on the command line:

```
node pkg.js --type registrations --in products.csv --seq 3 --country CN --valid-until 2027-12-31
node pkg.js --verify packages/PKG-....gpipkg
node pkg.js --selfcheck
```

- **Format:** `GPIPKG1:` + Base64(version ‖ key ID ‖ JSON manifest ‖ SHA256withRSA signature). The key is the licence key.
- **Signing self-check:** before every package, the generator signs a random test message and verifies it with the public key built into the app. It refuses to sign if the private key does not match. After signing, it reads the package back and verifies it.
- **Sequence numbers:** `--seq` must be higher than the last package of the same scope (type, or type and country). The app refuses replayed or older packages, and expired ones (`--valid-until`).
- The window saves packages to `<output folder>/packages/` and logs them in `issued_packages.csv`.
- **Testing:**
  - `test/selftest.js` builds, verifies and tampers with packages of each type; a changed byte fails;
  - the app side compiles, but **installing a package on a real phone has not been tested yet**.

## Licence format

Licences use the format `GPI1:` + Base64(payload ‖ SHA256withRSA signature).

The payload is **version 2**, which is the v1 layout plus the Machine ID:
- version, key ID, licence ID, owner, category, crop
- variety catalogue IDs, modules, region (always empty; kept so existing apps parse the payload)
- issue day, expiry day, device limit
- **Machine ID**: 32 hex characters, the SHA-256 of the phone's ANDROID_ID plus the package name

The app's `LicenseCodec` checks the following:
1. **Signature.** It verifies the signature with its built-in public keys.
2. **Machine ID on import.** It compares the Machine ID with its own ID and rejects licences issued for another phone.
3. **Machine ID on every check.** It compares again each time a licence's status is checked, so a database copied to another phone shows the licence as *Wrong device*.

**Testing:**
- Generated `.bmp` files were decoded with ZXing 3.3.3, the same decoder and settings as the app (`QrUtil.decode`: HybridBinarizer + TRY_HARDER, no PURE_BARCODE):
  - 40 licences and 1 activation from the command line;
  - 1 licence from the window, caption included.
- All of them decoded, matched their `.txt` and had valid signatures.
- The ZXing port in `lib/qrcheck.js` was checked against Java ZXing on 320 test codes:
  - every mask it marks as safe decoded (167 of 167);
  - the masks it rejects include all 50 that failed.
- The packaged `.exe` was smoke-tested (`GPI_SMOKE=<png>`, plus `GPI_SMOKE_SAVE=<scratch folder>` to also save). It found the key, signed a licence, verified it, and saved the `.bmp`, `.txt` and log row.
- **Not yet tested:** the new import path on a real phone.

## Before production

- [ ] Generate new RSA-2048 key pairs. Put the public keys in `LicenseCodec.KEYS` (app) and `APP_PUBLIC_KEYS` (`lib/license.js`), and keep the private keys offline with a backup.
- [ ] Release-build the app. Debug builds have `DEV_UNLOCK` on, which unlocks everything without a licence.
- [ ] Note the Machine ID's limits: it changes after a factory reset, and on Android 8+ it also changes if the app's signing key changes. Users then need a new licence.
