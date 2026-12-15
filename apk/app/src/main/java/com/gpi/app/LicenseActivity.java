package com.gpi.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseCodec;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.license.QrUtil;

import java.io.InputStream;
import java.util.List;

/** QR license + license information (SRS 12; DEC-25..31). Verification is fully offline. */
public class LicenseActivity extends BaseActivity {
    private int tab = 0;
    private boolean expectActivation = false;
    private LinearLayout tabBody;
    private LicenseCodec.License pending;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("QR License", NAV_NONE);
        if ("info".equals(getIntent().getStringExtra("mode"))) tab = 3;
        LinearLayout body = scrollBody();
        body.addView(Ui.tabs(this, new String[]{"Licenses", "Import", "Activation", "Device"}, tab, i -> { tab = i; show(); }));
        tabBody = Ui.v(this);
        body.addView(tabBody);
        show();
        if (b == null) handleIncoming(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleIncoming(i);
    }

    /** A QR file opened from a file manager or shared from another app (e.g. a .bmp from the License Generator). */
    private void handleIncoming(Intent i) {
        if (i == null) return;
        Uri u = null;
        if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData();
        else if (Intent.ACTION_SEND.equals(i.getAction())) u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u != null) decodeQrFile(u);
    }

    private void openQrFile(boolean activation) {
        expectActivation = activation;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/bmp", "image/x-ms-bmp", "image/x-bmp", "image/*", "application/octet-stream"});
        try {
            startActivityForResult(i, REQ_FILE);
        } catch (android.content.ActivityNotFoundException e) {
            Photo.gallery(this);
        }
    }

    /** Reads a QR image (BMP, PNG, JPG, WebP) and handles the license or activation it contains. */
    private void decodeQrFile(Uri u) {
        Bitmap b = null;
        try (InputStream in = getContentResolver().openInputStream(u)) {
            if (in != null) b = BitmapFactory.decodeStream(in);
        } catch (Exception | OutOfMemoryError e) {
            b = null;
        }
        if (b == null) { Ui.info(this, "Cannot open file", "The file is not a readable image. Use the .bmp (or .png) QR file from the license provider."); return; }
        handleQrText(QrUtil.decode(b));
    }

    private void handleQrText(String text) {
        if (text == null) { Ui.info(this, "No QR code found", "No GPI QR code was found in the image. For a photo: hold the phone steady, fill the frame with the QR code and avoid glare."); return; }
        if (text.startsWith(LicenseCodec.ACT_RESP)) { tab = 2; show(); verifyActivation(text); }
        else if (text.startsWith(LicenseCodec.MACHINE)) Ui.info(this, "Machine ID QR", "This QR holds a Machine ID, not a license. Give it to the license provider; they return a license QR for that phone.");
        else if (expectActivation) verifyActivation(text);
        else { tab = 1; verifyLicense(text); }
    }

    /** Machine ID card: the value the license provider needs to make a license for this phone. */
    private void machineCard(boolean withQr) {
        LinearLayout c = Ui.card(this, tabBody);
        c.addView(Ui.text(this, "📱 Machine ID of this phone", 15, Ui.TEXT, true));
        TextView id = Ui.text(this, LicenseManager.machineId(this), 15, Ui.GREEN_DARK, true);
        id.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        id.setTextIsSelectable(true);
        c.addView(id);
        c.addView(Ui.muted(this, "Send this Machine ID to your license provider. They create a QR license (.bmp) for this phone only. Open the file here or scan it."));
        if (withQr) {
            try {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(QrUtil.encode(LicenseManager.machineIdText(this), 480));
                LinearLayout.LayoutParams lp = Ui.lp(dp(180), dp(180));
                lp.gravity = Gravity.CENTER_HORIZONTAL;
                c.addView(iv, lp);
            } catch (Exception ignored) { }
        }
        LinearLayout h = Ui.h(this);
        h.addView(Ui.button(this, "Copy", false, v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("GPI Machine ID", LicenseManager.machineIdText(this)));
            Ui.toast(this, "Machine ID copied");
        }), Ui.weight(1));
        h.addView(Ui.button(this, "Share", true, v -> {
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType("text/plain");
            s.putExtra(Intent.EXTRA_SUBJECT, "GPI license request");
            s.putExtra(Intent.EXTRA_TEXT, "Please issue a GPI license for this phone.\nMachine ID: " + LicenseManager.machineIdText(this));
            startActivity(Intent.createChooser(s, "Send Machine ID"));
        }), Ui.weight(1));
        c.addView(h);
    }

    private void show() {
        tabBody.removeAllViews();
        switch (tab) {
            case 0: licenses(); break;
            case 1: importTab(); break;
            case 2: activation(); break;
            default: device();
        }
    }

    private void licenses() {
        List<Row> all = LicenseManager.all(this);
        if (all.isEmpty()) {
            LinearLayout c = Ui.card(this, tabBody);
            c.addView(Ui.body(this, "No licenses on this device."));
            c.addView(Ui.muted(this, "A license is bought per crop variety. It opens that variety's pests, diseases and weeds, with screening, prediction, sensors, reports and the farm map. Send your Machine ID (Import tab) to your license provider to get one. Your own records always stay viewable and exportable."));
            c.addView(Ui.button(this, "Import a license", true, v -> { tab = 1; show(); }));
        }
        Db db = Db.get(this);
        for (Row l : all) {
            LinearLayout c = Ui.card(this, tabBody);
            String st = LicenseManager.status(this, l);
            LinearLayout h = Ui.h(this);
            h.addView(Ui.text(this, "🔐 " + l.s("license_id"), 16, Ui.TEXT, true), Ui.weight(1));
            boolean ok = "Valid".equals(st), bad = "Expired".equals(st) || "Revoked".equals(st) || "Wrong device".equals(st);
            h.addView(Ui.chip(this, st, ok ? Ui.GREEN_LIGHT : bad ? Ui.RED_LIGHT : Ui.AMBER_LIGHT, ok ? Ui.GREEN : bad ? Ui.RED : Ui.AMBER));
            c.addView(h);
            if (l.has("owner")) c.addView(Ui.kv(this, "Owner", l.s("owner")));
            c.addView(Ui.kv(this, "Category", LicenseCodec.categoryName(l.i("category"))));
            c.addView(Ui.kv(this, "Crop", "*".equals(l.s("crop")) ? "All crops in category" : l.s("crop")));
            long nv = db.num("SELECT COUNT(*) FROM license_varieties WHERE license_row_id=?", l.l("id"));
            StringBuilder vs = new StringBuilder();
            for (Row v : db.rows("SELECT lv.catalog_id, v.name FROM license_varieties lv LEFT JOIN varieties v ON v.catalog_id=lv.catalog_id WHERE lv.license_row_id=? LIMIT 12", l.l("id"))) {
                if (vs.length() > 0) vs.append(", ");
                vs.append(v.has("name") ? v.s("name") : "#" + v.s("catalog_id"));
            }
            c.addView(Ui.kv(this, "Varieties", nv == 0 ? "All varieties of the crop/category" : nv + ": " + vs + (nv > 12 ? "…" : "")));
            c.addView(Ui.kv(this, "Parts", LicenseManager.partList(l.i("modules"))));
            c.addView(Ui.kv(this, "Modules", LicenseManager.moduleList(l.i("modules"))));
            c.addView(Ui.kv(this, "Valid", LicenseManager.day(l.l("issue_day")) + " → " + LicenseManager.day(l.l("expiry_day"))));
            String act = l.s("activation_raw");
            if (act != null && act.startsWith(LicenseCodec.MACHINE))
                c.addView(Ui.kv(this, "Machine", LicenseCodec.groupMachineId(LicenseCodec.normalizeMachineId(act)) + ("Wrong device".equals(st) ? " (not this phone)" : " (this phone)")));
            else
                c.addView(Ui.kv(this, "Device limit", l.l("device_limit") == 0 ? "Not device-bound" : l.s("device_limit") + (l.l("activated") == 1 ? " · activated on this device" : " · activation needed")));
            c.addView(Ui.kv(this, "Signing key", "Key " + l.s("key_id") + " (RSA-2048, SHA-256)"));
            final String lid = l.s("license_id");
            if (l.l("device_limit") > 0 && l.l("activated") == 0)
                c.addView(Ui.button(this, "Activate on this device", true, v -> { tab = 2; show(); }));
            c.addView(Ui.button(this, "Remove from device", false, v -> Ui.confirm(this, "Remove license " + lid + "?", "You can import it again later.", () -> {
                db.exec("DELETE FROM licenses WHERE license_id=?", lid);
                db.audit("license.remove", lid);
                show();
            })));
        }
    }

    private void importTab() {
        if (pending == null) machineCard(false);
        LinearLayout c = Ui.card(this, tabBody);
        c.addView(Ui.text(this, "Import a GPI license", 16, Ui.TEXT, true));
        c.addView(Ui.muted(this, "The license is verified on this phone with the built-in public key. No internet is used."));
        c.addView(Ui.button(this, "🗂️ Open QR license file (.bmp)", true, v -> openQrFile(false)));
        c.addView(Ui.button(this, "📷 Scan QR with camera", false, v -> { expectActivation = false; Photo.camera(this); }));
        c.addView(Ui.button(this, "🖼️ QR image from gallery", false, v -> { expectActivation = false; Photo.gallery(this); }));
        c.addView(Ui.button(this, "📋 Paste license text", false, v -> Ui.input(this, "License text", "GPI1:…", clip(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, this::verifyLicense)));
        if (pending != null) showPending();
    }

    private String clip() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) return "";
        CharSequence t = cm.getPrimaryClip().getItemAt(0).getText();
        return t == null ? "" : t.toString();
    }

    private void verifyLicense(String text) {
        try {
            LicenseCodec.License l = LicenseCodec.parseLicense(text);
            String bind = LicenseManager.bindingError(this, l);
            if (bind != null) throw new LicenseCodec.LicenseException(bind);
            pending = l;
            show();
        } catch (LicenseCodec.LicenseException e) {
            pending = null;
            Ui.info(this, "License rejected", e.getMessage());
            Db.get(this).audit("license.reject", e.getMessage());
        }
    }

    private void showPending() {
        LicenseCodec.License l = pending;
        LinearLayout c = Ui.card(this, tabBody);
        c.addView(Ui.chip(this, "✓ Signature verified", Ui.GREEN_LIGHT, Ui.GREEN));
        c.addView(Ui.kv(this, "License ID", l.id));
        if (l.owner != null && !l.owner.isEmpty()) c.addView(Ui.kv(this, "Owner", l.owner));
        c.addView(Ui.kv(this, "Category", LicenseCodec.categoryName(l.category)));
        c.addView(Ui.kv(this, "Crop", l.crop));
        c.addView(Ui.kv(this, "Varieties", l.varieties.length == 0 ? "All" : l.varieties.length + " variety IDs"));
        c.addView(Ui.kv(this, "Parts", LicenseManager.partList(l.modules)));
        c.addView(Ui.kv(this, "Modules", LicenseManager.moduleList(l.modules)));
        c.addView(Ui.kv(this, "Valid", LicenseManager.day(l.issueDay) + " → " + LicenseManager.day(l.expiryDay)));
        if (l.machineBound()) {
            c.addView(Ui.kv(this, "Machine ID", LicenseCodec.groupMachineId(l.machineId)));
            c.addView(Ui.chip(this, "✓ Issued for this phone: activates on save", Ui.GREEN_LIGHT, Ui.GREEN));
        } else c.addView(Ui.kv(this, "Device limit", String.valueOf(l.deviceLimit)));
        long today = Prefs.todayEpochDay(this);
        if (today > l.expiryDay) c.addView(Ui.chip(this, "Expired: will be stored but not active", Ui.RED_LIGHT, Ui.RED));
        c.addView(Ui.button(this, "Save license", true, v -> {
            LicenseManager.save(this, pending);
            String id = pending.id;
            boolean needsAct = pending.deviceLimit > 0 && !pending.machineBound();
            pending = null;
            Ui.toast(this, "License " + id + " saved." + (needsAct ? " Activate it on this device next." : ""));
            tab = needsAct ? 2 : 0;
            show();
        }));
    }

    private void activation() {
        Db db = Db.get(this);
        List<Row> need = db.rows("SELECT * FROM licenses WHERE device_limit>0 AND activated=0 ORDER BY imported_at DESC");
        LinearLayout c = Ui.card(this, tabBody);
        c.addView(Ui.text(this, "Device activation", 16, Ui.TEXT, true));
        c.addView(Ui.muted(this, "1. Show this request QR to the license administrator (GPI License Studio).\n2. The Studio checks the device limit and returns a signed activation QR.\n3. Scan it here. Everything stays offline."));
        if (need.isEmpty()) c.addView(Ui.body(this, "No license is waiting for activation."));
        for (Row l : need) {
            String req = LicenseManager.activationRequest(this, l.s("license_id"));
            LinearLayout q = Ui.card(this, tabBody);
            q.setGravity(Gravity.CENTER_HORIZONTAL);
            q.addView(Ui.text(this, l.s("license_id"), 16, Ui.TEXT, true));
            try {
                Bitmap bmp = QrUtil.encode(req, 600);
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(bmp);
                q.addView(iv, Ui.lp(dp(240), dp(240)));
            } catch (Exception e) {
                q.addView(Ui.muted(this, "QR error: " + e.getMessage()));
            }
            TextView t = Ui.muted(this, req);
            t.setTextIsSelectable(true);
            q.addView(t);
            q.addView(Ui.button(this, "Copy request text", false, v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("GPI activation request", req));
                Ui.toast(this, "Copied");
            }));
        }
        if (!need.isEmpty()) {
            LinearLayout s = Ui.card(this, tabBody);
            s.addView(Ui.button(this, "📷 Scan activation QR", true, v -> { expectActivation = true; Photo.camera(this); }));
            s.addView(Ui.button(this, "🗂️ Open activation QR file (.bmp)", false, v -> openQrFile(true)));
            s.addView(Ui.button(this, "📋 Paste activation text", false, v -> Ui.input(this, "Activation text", "GPI1R:…", clip(), InputType.TYPE_CLASS_TEXT, this::verifyActivation)));
        }
    }

    private void verifyActivation(String text) {
        try {
            LicenseCodec.Activation a = LicenseCodec.parseActivation(text);
            String err = LicenseManager.activate(this, a);
            if (err != null) Ui.info(this, "Activation rejected", err);
            else { Ui.toast(this, "License " + a.licenseId + " activated."); tab = 0; show(); }
        } catch (LicenseCodec.LicenseException e) {
            Ui.info(this, "Activation rejected", e.getMessage());
        }
    }

    private void device() {
        machineCard(true);
        LinearLayout c = Ui.card(this, tabBody);
        c.addView(Ui.text(this, "License information", 16, Ui.TEXT, true));
        c.addView(Ui.kv(this, "App version", BuildConfig.VERSION_NAME + " (" + (BuildConfig.DEBUG ? "debug" : "release") + ")"));
        c.addView(Ui.kv(this, "Public keys", "Key 1 (current), key 2 (next) · RSA-2048"));
        c.addView(Ui.kv(this, "Licensed modules", LicenseManager.moduleList(LicenseManager.licensedModules(this))));
        c.addView(Ui.kv(this, "Device clock", Prefs.clockTampered(this) ? "⚠ Clock is more than 24 h behind the latest time seen (" + Ui.time(Prefs.maxSeen(this)) + "). Licensed modules are paused until it is corrected." : "OK"));
        c.addView(Ui.kv(this, "Revocations", Db.get(this).num("SELECT COUNT(*) FROM license_revocations") + " entries (updated by offline packages)"));
        if (BuildConfig.DEV_UNLOCK)
            c.addView(Ui.chip(this, "Development build: modules are unlocked for testing", Ui.AMBER_LIGHT, Ui.AMBER));
        LinearLayout f = Ui.card(this, tabBody);
        f.addView(Ui.text(this, "Free modules", 15, Ui.TEXT, true));
        f.addView(Ui.muted(this, "Pest encyclopedia, pest search, AI identification, knowledge center, data export, settings."));
        f.addView(Ui.text(this, "Licensed modules", 15, Ui.TEXT, true));
        f.addView(Ui.muted(this, "Variety intelligence, screening, prediction, sensors, reports, maps. Your own data always stays viewable and exportable."));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE) {
            if (res == RESULT_OK && data != null && data.getData() != null) decodeQrFile(data.getData());
            return;
        }
        String p = Photo.result(this, req, res, data);
        if (p == null) return;
        Bitmap b = ImageTools.load(p, 1600);
        String text = b == null ? null : QrUtil.decode(b);
        new java.io.File(p).delete();
        handleQrText(text);
    }

    private static final int REQ_FILE = 5101;
}
