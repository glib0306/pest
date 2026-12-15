package com.gpi.app;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ContentValues;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.bt.Calib;
import com.gpi.app.bt.GatewayLink;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Csv;
import com.gpi.app.core.Db;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.widget.LineChartView;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Sensor monitoring and device management (SRS 9; HRS 16-20). */
public class SensorActivity extends BaseActivity implements GatewayLink.Listener {
    private int tab = 0, node = -1, range = 1;
    private LinearLayout tabBody;
    private GatewayLink link;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Sensors (Arduino Nano)", NAV_SENSORS);
        link = GatewayLink.get(this);
        addAction("🔔", "Alerts", v -> open(AlertsActivity.class));
        if ("devices".equals(getIntent().getStringExtra("mode"))) tab = 2;
        LinearLayout body = scrollBody();
        if (!requireModule(LicenseManager.M_SENSORS, body)) return;
        body.addView(Ui.tileTabs(this, new String[]{"📡 Live", "📈 History", "🔗 Devices", "⚙ Calibration"}, 4, tab, i -> { tab = i; show(); }));
        tabBody = Ui.v(this);
        body.addView(tabBody);
    }

    @Override protected void onResume() { super.onResume(); link.addListener(this); if (tabBody != null) show(); }
    @Override protected void onPause() { super.onPause(); link.removeListener(this); }

    @Override
    public void onLinkEvent(String type, JSONObject msg) {
        if (tabBody == null) return;
        if ("state".equals(type) || ("rd".equals(type) && tab == 0) || "ns".equals(type) || "info".equals(type)) show();
    }

    private void show() {
        tabBody.removeAllViews();
        switch (tab) {
            case 0: live(); break;
            case 1: history(); break;
            case 2: devices(); break;
            default: calibration();
        }
    }

    // ---------- live ----------
    private void live() {
        Db db = Db.get(this);
        LinearLayout hero = Ui.h(this);
        hero.setBackground(Ui.gradient(Ui.GREEN_DARK, Ui.GREEN_MID, android.graphics.drawable.GradientDrawable.Orientation.TL_BR, dp(20)));
        hero.setPadding(dp(16), dp(16), dp(16), dp(16));
        android.widget.ImageView hi = com.gpi.app.core.Icons.view(this, com.gpi.app.R.drawable.mi_sensors, Ui.WHITE, 46);
        hero.addView(hi);
        LinearLayout ht = Ui.v(this);
        ht.setPadding(dp(14), 0, 0, 0);
        ht.addView(Ui.text(this, "Field & Greenhouse Environment Monitoring", 17, Ui.WHITE, true));
        ht.addView(Ui.text(this, "Real-time · Offline · Local data", 13, 0xFFD3EEDA, false));
        hero.addView(ht, Ui.weight(1));
        LinearLayout.LayoutParams hp = Ui.match();
        hp.setMargins(dp(4), dp(6), dp(4), dp(6));
        tabBody.addView(hero, hp);
        LinearLayout c = Ui.card(this, tabBody);
        LinearLayout h = Ui.h(this);
        int st = link.state();
        String state = st == GatewayLink.CONNECTED ? "Connected (offline Bluetooth)" : st == GatewayLink.CONNECTING ? "Connecting…" : "Not connected";
        h.addView(com.gpi.app.core.Icons.view(this, st == GatewayLink.CONNECTED ? com.gpi.app.R.drawable.mi_check_circle_fill : com.gpi.app.R.drawable.mi_bluetooth,
                st == GatewayLink.CONNECTED ? Ui.GREEN : Ui.MUTED, 34));
        LinearLayout m = Ui.v(this);
        m.setPadding(dp(10), 0, 0, 0);
        m.addView(Ui.text(this, "Device: " + (link.deviceName().isEmpty() ? "—" : link.deviceName()), 15, Ui.TEXT, true));
        m.addView(Ui.text(this, "Status: " + state, 14, st == GatewayLink.CONNECTED ? Ui.GREEN : Ui.MUTED, true));
        if (!link.lastError().isEmpty() && st == GatewayLink.DISCONNECTED) m.addView(Ui.muted(this, "Last error: " + link.lastError()));
        if (st == GatewayLink.CONNECTED) m.addView(Ui.muted(this, "Lines received " + link.rxLines + " · CRC errors " + link.crcErrors + " · last " + Ui.time(link.lastRx())));
        h.addView(m, Ui.weight(1));
        c.addView(h);
        if (st == GatewayLink.DISCONNECTED) c.addView(Ui.button(this, "🔗 Connect gateway", true, v -> chooseDevice()));
        else c.addView(Ui.button(this, "Disconnect", false, v -> link.disconnect()));

        // node chips
        long gw = link.gatewayId() > 0 ? link.gatewayId() : db.num("SELECT id FROM sensor_gateways ORDER BY last_seen DESC LIMIT 1");
        List<Row> nodes = db.rows("SELECT * FROM sensor_nodes WHERE gateway_id=? ORDER BY node_address", gw);
        if (!nodes.isEmpty()) {
            List<String> labels = new ArrayList<>();
            labels.add("Latest");
            int sel = 0;
            for (int i = 0; i < nodes.size(); i++) {
                Row n = nodes.get(i);
                labels.add((n.l("node_address") == 0 ? "Gateway" : "Node " + n.l("node_address")) + ("offline".equals(n.s("status")) ? " ⚠" : ""));
                if (n.i("node_address") == node) sel = i + 1;
            }
            tabBody.addView(Ui.tabs(this, labels.toArray(new String[0]), sel, i -> { node = i == 0 ? -1 : nodes.get(i - 1).i("node_address"); show(); }));
        }
        Row r = GatewayLink.latest(this, gw, node);
        if (r == null) {
            LinearLayout e = Ui.card(this, tabBody);
            e.addView(Ui.body(this, "No readings yet."));
            e.addView(Ui.muted(this, "1. Power the GPI gateway.\n2. Pair it in Android Bluetooth settings (default name HC-05 or GPI-GW-xxxx).\n3. Tap Connect gateway and choose it.\nReadings are stored on this phone and work fully offline."));
            return;
        }
        LinearLayout g1 = Ui.h(this), g2 = Ui.h(this);
        tileVal(g1, "🌡️", "Temperature", Ui.fmt(r.d("temp_c"), 1) + " °C", Ui.RED);
        tileVal(g1, "💧", "Humidity", Ui.fmt(r.d("rh"), 1) + " %", Ui.BLUE);
        tileVal(g1, "🌱", "Soil moisture", Ui.fmt(r.d("soil_pct"), 1) + " %", Ui.GREEN);
        tileVal(g2, "☀️", "Light index", Ui.fmt(r.d("light_idx"), 0) + " %", Ui.ORANGE);
        tileVal(g2, "🔢", "Soil raw", r.s("soil_raw"), Ui.MUTED);
        tileVal(g2, "🔆", "LDR raw", r.s("light_raw"), Ui.MUTED);
        tabBody.addView(g1);
        tabBody.addView(g2);
        List<Row> day = db.rows("SELECT ts, temp_c, rh FROM sensor_readings WHERE gateway_id=? AND node_address=? AND ts>=? ORDER BY ts",
                gw, r.l("node_address"), System.currentTimeMillis() / 1000 - 86400L);
        if (day.size() > 1) {
            LinearLayout tc = Ui.card(this, tabBody);
            tc.addView(Ui.text(this, "Last 24 hours", 15, Ui.TEXT, true));
            LineChartView chart = new LineChartView(this);
            LineChartView.Series ts = new LineChartView.Series("Temp (°C)", 0xFFE53935);
            LineChartView.Series hs = new LineChartView.Series("Humidity (%)", 0xFF1E88E5);
            int stp = Math.max(1, day.size() / 300);
            for (int i = 0; i < day.size(); i += stp) {
                Row x = day.get(i);
                ts.add(x.l("ts") * 1000, x.d("temp_c"));
                hs.add(x.l("ts") * 1000, x.d("rh"));
            }
            List<LineChartView.Series> ss = new ArrayList<>();
            ss.add(ts); ss.add(hs);
            chart.setSeries(ss);
            chart.setRange(0, 100);
            tc.addView(chart, Ui.lp(-1, dp(180)));
        }
        LinearLayout d = Ui.card(this, tabBody);
        d.addView(Ui.kv(this, "Last update", Ui.time(r.l("ts") * 1000)));
        d.addView(Ui.kv(this, "Source", r.l("node_address") == 0 ? "Gateway sensors" : "Node " + r.l("node_address")));
        d.addView(Ui.kv(this, "Sensor status", Calib.statusText(r.i("status_bits"))));
        d.addView(Ui.muted(this, "Soil moisture is relative (two-point calibration). Light is a relative LDR index, not lux. Raw values are stored next to calibrated values."));
        if (st == GatewayLink.CONNECTED) {
            d.addView(Ui.buttonRow(this,
                    Ui.button(this, "⏱ Sync time", false, v -> { try { JSONObject o = new JSONObject(); o.put("ts", System.currentTimeMillis() / 1000); link.send("set_time", o); Ui.toast(this, "Time sent"); } catch (Exception ignored) { } }),
                    Ui.button(this, "🔎 Scan nodes", false, v -> { link.send("scan_nodes", null); Ui.toast(this, "Scanning RS485 bus…"); })));
            d.addView(Ui.button(this, "⬇ Download stored history", false, v -> {
                try { JSONObject o = new JSONObject(); o.put("from", Db.get(this).num("SELECT MAX(ts) FROM sensor_readings WHERE gateway_id=?", link.gatewayId())); link.send("get_hist", o); Ui.toast(this, "History requested"); } catch (Exception ignored) { }
            }));
        }
    }

    private void tileVal(LinearLayout row, String emoji, String label, String value, int color) {
        LinearLayout t = Ui.v(this);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(Ui.SURFACE, dp(16)));
        t.setElevation(dp(0.8f));
        t.setPadding(dp(4), dp(14), dp(4), dp(14));
        TextView e = Ui.text(this, emoji, 24, color, false);
        e.setGravity(Gravity.CENTER);
        t.addView(e);
        TextView l = Ui.text(this, label, 13, Ui.TEXT, true);
        l.setGravity(Gravity.CENTER);
        t.addView(l);
        TextView v = Ui.text(this, value, 17, color, true);
        v.setGravity(Gravity.CENTER);
        t.addView(v);
        LinearLayout.LayoutParams p = Ui.weight(1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        row.addView(t, p);
    }

    private void chooseDevice() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) { Ui.toast(this, "This device has no Bluetooth."); return; }
        if (!a.isEnabled()) { startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return; }
        Set<BluetoothDevice> bonded = a.getBondedDevices();
        final List<BluetoothDevice> list = new ArrayList<>(bonded);
        if (list.isEmpty()) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(com.gpi.app.core.I18n.tr(this, "No paired devices"))
                    .setMessage(com.gpi.app.core.I18n.tr(this, "Pair the GPI gateway first: Android Settings → Bluetooth → pair new device (HC-05 default PIN 1234; change it during setup)."))
                    .setPositiveButton(com.gpi.app.core.I18n.tr(this, "Open Bluetooth settings"), (d, w) -> {
                        try { startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); }
                        catch (Exception e) { Ui.toast(this, "Open Bluetooth in the phone's Settings."); }
                    })
                    .setNegativeButton(com.gpi.app.core.I18n.tr(this, "Close"), null)
                    .show();
            return;
        }
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) {
            String n = list.get(i).getName();
            names[i] = (n == null ? "Unnamed" : n) + "\n" + list.get(i).getAddress();
        }
        Ui.pick(this, "Paired devices", names, i -> link.connect(list.get(i)));
    }

    // ---------- history ----------
    private void history() {
        String[] ranges = {"6 hours", "24 hours", "7 days", "30 days"};
        long[] spans = {6 * 3600L, 24 * 3600L, 7 * 86400L, 30 * 86400L};
        tabBody.addView(Ui.tabs(this, ranges, range, i -> { range = i; show(); }));
        long since = System.currentTimeMillis() / 1000 - spans[range];
        String nodeSql = node >= 0 ? " AND node_address=" + node : "";
        List<Row> rows = Db.get(this).rows("SELECT ts, temp_c, rh, soil_pct, light_idx, node_address FROM sensor_readings WHERE ts>=?" + nodeSql + " ORDER BY ts", since);
        LinearLayout c = Ui.card(this, tabBody);
        c.addView(Ui.text(this, (node < 0 ? "All nodes" : node == 0 ? "Gateway" : "Node " + node) + " · " + rows.size() + " readings", 15, Ui.TEXT, true));
        LineChartView chart = new LineChartView(this);
        LineChartView.Series t = new LineChartView.Series("Temp (°C)", 0xFFE53935);
        LineChartView.Series h = new LineChartView.Series("Humidity (%)", 0xFF1E88E5);
        LineChartView.Series s = new LineChartView.Series("Soil (%)", 0xFF43A047);
        int step = Math.max(1, rows.size() / 400);
        for (int i = 0; i < rows.size(); i += step) {
            Row r = rows.get(i);
            long ms = r.l("ts") * 1000;
            t.add(ms, r.d("temp_c"));
            h.add(ms, r.d("rh"));
            s.add(ms, r.d("soil_pct"));
        }
        List<LineChartView.Series> all = new ArrayList<>();
        all.add(t); all.add(h); all.add(s);
        chart.setSeries(all);
        chart.setRange(0, 100);
        c.addView(chart, Ui.lp(-1, dp(260)));
        if (!rows.isEmpty()) {
            double tmin = Double.MAX_VALUE, tmax = -Double.MAX_VALUE, hsum = 0;
            int hn = 0;
            for (Row r : rows) {
                double tv = r.d("temp_c");
                if (!Double.isNaN(tv)) { tmin = Math.min(tmin, tv); tmax = Math.max(tmax, tv); }
                double hv = r.d("rh");
                if (!Double.isNaN(hv)) { hsum += hv; hn++; }
            }
            c.addView(Ui.kv(this, "Temperature range", tmin == Double.MAX_VALUE ? "—" : String.format(Locale.US, "%.1f – %.1f °C", tmin, tmax)));
            c.addView(Ui.kv(this, "Mean humidity", hn == 0 ? "—" : String.format(Locale.US, "%.0f %%", hsum / hn)));
        }
        tabBody.addView(Ui.button(this, "⬇ Export CSV", false, v -> {
            try {
                File f = new File(Paths.exports(this), "sensor_readings_" + System.currentTimeMillis() + ".csv");
                int n = Csv.write(Db.get(this), f, "SELECT g.bt_name gateway, r.node_address, datetime(r.ts,'unixepoch') utc_time, r.temp_c, r.rh, r.soil_raw, r.soil_pct, r.light_raw, r.light_idx, r.status_bits FROM sensor_readings r JOIN sensor_gateways g ON g.id=r.gateway_id WHERE r.ts>=? ORDER BY r.ts", since);
                Ui.toast(this, n + " rows exported to " + f.getName());
            } catch (Exception e) { Ui.toast(this, "Export failed: " + e.getMessage()); }
        }));
    }

    // ---------- devices ----------
    private void devices() {
        Db db = Db.get(this);
        List<Row> gws = db.rows("SELECT g.*, f.name fname FROM sensor_gateways g LEFT JOIN field_locations f ON f.id=g.field_id ORDER BY g.last_seen DESC");
        if (gws.isEmpty()) {
            Ui.card(this, tabBody).addView(Ui.muted(this, "No gateways registered. A gateway is registered automatically the first time it connects."));
        }
        for (Row g : gws) {
            LinearLayout c = Ui.card(this, tabBody);
            c.addView(Ui.text(this, "📟 " + g.s("bt_name"), 17, Ui.TEXT, true));
            c.addView(Ui.kv(this, "Serial", g.s("serial")));
            c.addView(Ui.kv(this, "Address", g.s("bt_address")));
            c.addView(Ui.kv(this, "Firmware", g.s("firmware")));
            c.addView(Ui.kv(this, "Registered", Ui.time(g.l("registered_at"))));
            c.addView(Ui.kv(this, "Last seen", Ui.time(g.l("last_seen"))));
            c.addView(Ui.kv(this, "Field", g.has("fname") ? g.s("fname") : "Not assigned"));
            final long gid = g.l("id");
            c.addView(Ui.button(this, "Assign to field", false, v -> Pickers.farm(this, farm -> Pickers.field(this, farm.l("id"), f -> {
                db.exec("UPDATE sensor_gateways SET field_id=? WHERE id=?", f.l("id"), gid);
                db.audit("sensor.gateway.assign", gid + " -> " + f.s("name"));
                show();
            }, this::show), this::show)));
            for (Row n : db.rows("SELECT * FROM sensor_nodes WHERE gateway_id=? ORDER BY node_address", gid)) {
                boolean on = !"offline".equals(n.s("status"));
                final long nid = n.l("id");
                LinearLayout r = Ui.row(this, n.l("node_address") == 0 ? "📟" : "🛰️", n.s("name") + " (address " + n.s("node_address") + ")",
                        "Last seen " + Ui.time(n.l("last_seen")), null, v -> Ui.input(this, "Rename node", "Name", n.s("name"), InputType.TYPE_CLASS_TEXT, name -> {
                            if (name.isEmpty()) return;
                            db.exec("UPDATE sensor_nodes SET name=? WHERE id=?", name, nid);
                            show();
                        }));
                r.addView(Ui.chip(this, on ? "Online" : "Offline", on ? Ui.GREEN_LIGHT : Ui.RED_LIGHT, on ? Ui.GREEN : Ui.RED));
                c.addView(r);
            }
        }
        LinearLayout info = Ui.card(this, tabBody);
        info.addView(Ui.text(this, "Supported configurations", 15, Ui.TEXT, true));
        info.addView(Ui.muted(this, "A: standalone Bluetooth device (gateway only)\nB: gateway + up to 8 RS485 nodes (addresses 1–8 by DIP switch)\nC: several gateways and networks; connect to one gateway at a time."));
    }

    // ---------- calibration ----------
    private void calibration() {
        Db db = Db.get(this);
        List<Row> nodes = db.rows("SELECT n.*, g.bt_name FROM sensor_nodes n JOIN sensor_gateways g ON g.id=n.gateway_id ORDER BY g.id, n.node_address");
        LinearLayout i = Ui.card(this, tabBody);
        i.addView(Ui.text(this, "Two-point soil calibration", 15, Ui.TEXT, true));
        i.addView(Ui.muted(this, "1. Hold the sensor in dry air → capture DRY.\n2. Put it in water up to the line → capture WET.\nRelative moisture % = (dry − raw) / (dry − wet) × 100."));
        if (nodes.isEmpty()) i.addView(Ui.muted(this, "No nodes yet."));
        for (Row n : nodes) {
            final long gid = n.l("gateway_id");
            final int addr = n.i("node_address");
            Calib.Values cv = Calib.forNode(this, gid, addr);
            LinearLayout c = Ui.card(this, tabBody);
            c.addView(Ui.text(this, n.s("bt_name") + " · " + n.s("name"), 15, Ui.TEXT, true));
            c.addView(Ui.kv(this, "Soil dry / wet", cv.soilDry + " / " + cv.soilWet + (cv.custom ? "" : " (defaults)")));
            c.addView(Ui.kv(this, "Temp / RH offset", Ui.fmt(cv.tempOffset, 1) + " °C / " + Ui.fmt(cv.rhOffset, 1) + " %"));
            Row last = GatewayLink.latest(this, gid, addr);
            c.addView(Ui.kv(this, "Current soil raw", last == null ? "—" : last.s("soil_raw")));
            c.addView(Ui.buttonRow(this,
                    Ui.button(this, "Capture DRY", false, v -> captureSoil(gid, addr, true)),
                    Ui.button(this, "Capture WET", false, v -> captureSoil(gid, addr, false))));
            c.addView(Ui.button(this, "Set temperature / humidity offsets", false, v ->
                    Ui.input(this, "Offsets", "temp,rh  e.g. -0.5,2", Ui.fmt(cv.tempOffset, 1) + "," + Ui.fmt(cv.rhOffset, 1), InputType.TYPE_CLASS_TEXT, s -> {
                        try {
                            String[] p = s.split(",");
                            saveCal(gid, addr, null, null, Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim()));
                        } catch (Exception e) { Ui.toast(this, "Use the format temp,rh"); }
                    })));
        }
    }

    private void captureSoil(long gid, int addr, boolean dry) {
        Row last = GatewayLink.latest(this, gid, addr);
        if (last == null || !last.has("soil_raw")) { Ui.toast(this, "No soil reading from this node yet."); return; }
        if (System.currentTimeMillis() - last.l("ts") * 1000 > 10 * 60000L) { Ui.toast(this, "Latest reading is older than 10 minutes. Connect the gateway first."); return; }
        int raw = last.i("soil_raw");
        saveCal(gid, addr, dry ? raw : null, dry ? null : raw, null, null);
        Ui.toast(this, (dry ? "DRY" : "WET") + " = " + raw);
    }

    private void saveCal(long gid, int addr, Integer dry, Integer wet, Double tOff, Double rhOff) {
        Db db = Db.get(this);
        Calib.Values cur = Calib.forNode(this, gid, addr);
        ContentValues v = new ContentValues();
        v.put("gateway_id", gid);
        v.put("node_address", addr);
        v.put("soil_dry", dry != null ? dry : cur.soilDry);
        v.put("soil_wet", wet != null ? wet : cur.soilWet);
        v.put("temp_offset", tOff != null ? tOff : cur.tempOffset);
        v.put("rh_offset", rhOff != null ? rhOff : cur.rhOffset);
        v.put("updated_at", System.currentTimeMillis());
        db.w().insertWithOnConflict("sensor_calibrations", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        db.audit("sensor.calibrate", gid + "/" + addr);
        show();
    }
}
