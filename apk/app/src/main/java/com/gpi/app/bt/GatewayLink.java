package com.gpi.app.bt;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;

import com.gpi.app.core.Crc16;
import com.gpi.app.core.Db;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Bluetooth Classic SPP link to an HC-05 gateway (SRS 9, 20; DEC-11, DEC-12).
 * Protocol: one JSON object per line, CRC-16/CCITT-FALSE over every character before ,"c":" .
 *   gateway -> phone: rd (reading), hb (heartbeat), ns (node status), info, ack, err
 *   phone -> gateway: info, set_time, set_interval, scan_nodes, get_hist
 */
public final class GatewayLink {
    public interface Listener { void onLinkEvent(String type, JSONObject msg); }

    public static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    public static final int DISCONNECTED = 0, CONNECTING = 1, CONNECTED = 2;
    static final Charset ASCII = Charset.forName("US-ASCII");

    @SuppressLint("StaticFieldLeak")   // holds only the application context (see get), which lives as long as the app
    private static GatewayLink inst;
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Long> lastAlert = new HashMap<>();

    private volatile int state = DISCONNECTED;
    private volatile BluetoothSocket sock;
    private volatile OutputStream out;
    private volatile String deviceName = "", deviceAddr = "", lastError = "";
    private volatile long gatewayId = -1, lastRx = 0;
    private final java.util.concurrent.atomic.AtomicInteger seq = new java.util.concurrent.atomic.AtomicInteger(1);   // send() runs on UI and link threads
    public volatile int rxLines = 0, crcErrors = 0;

    public static synchronized GatewayLink get(Context c) {
        if (inst == null) inst = new GatewayLink(c.getApplicationContext());
        return inst;
    }

    private GatewayLink(Context c) { app = c; }

    public int state() { return state; }
    public String deviceName() { return deviceName; }
    public String lastError() { return lastError; }
    public long lastRx() { return lastRx; }
    public long gatewayId() { return gatewayId; }

    public void addListener(Listener l) { listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }

    private void emit(final String type, final JSONObject msg) {
        main.post(() -> { for (Listener l : listeners) l.onLinkEvent(type, msg); });
    }

    public void connect(final BluetoothDevice d) {
        disconnect();
        state = CONNECTING;
        lastError = "";
        deviceName = d.getName() == null ? d.getAddress() : d.getName();
        deviceAddr = d.getAddress();
        emit("state", null);
        new Thread(() -> {
            BluetoothSocket s = null;
            try {
                BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                if (a != null) a.cancelDiscovery();
                try {
                    s = d.createRfcommSocketToServiceRecord(SPP);
                    s.connect();
                } catch (IOException first) {
                    // HC-05 modules sometimes need the fixed RFCOMM channel 1.
                    try { if (s != null) s.close(); } catch (IOException ignored) { }
                    s = (BluetoothSocket) d.getClass().getMethod("createRfcommSocket", int.class).invoke(d, 1);
                    s.connect();
                }
                sock = s;
                out = s.getOutputStream();
                state = CONNECTED;
                gatewayId = registerGateway(deviceName, deviceAddr);
                emit("state", null);
                JSONObject t = new JSONObject();
                t.put("ts", System.currentTimeMillis() / 1000);
                send("set_time", t);
                send("info", null);
                Row last = Db.get(app).row("SELECT MAX(ts) m FROM sensor_readings WHERE gateway_id=?", gatewayId);
                JSONObject h = new JSONObject();
                h.put("from", last == null ? 0 : last.l("m"));
                send("get_hist", h);
                readLoop(s.getInputStream());
            } catch (Exception e) {
                lastError = e.getMessage() == null ? e.toString() : e.getMessage();
            } finally {
                try { if (s != null) s.close(); } catch (IOException ignored) { }
                sock = null;
                out = null;
                state = DISCONNECTED;
                emit("state", null);
            }
        }, "gpi-bt").start();
    }

    public void disconnect() {
        BluetoothSocket s = sock;
        if (s != null) try { s.close(); } catch (IOException ignored) { }
    }

    private void readLoop(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        byte[] buf = new byte[256];
        int n;
        while ((n = in.read(buf)) > 0) {
            for (int i = 0; i < n; i++) {
                char ch = (char) (buf[i] & 0xFF);
                if (ch == '\n') {
                    handle(line.toString().trim());
                    line.setLength(0);
                } else if (ch != '\r') {
                    if (line.length() < 512) line.append(ch); else line.setLength(0);
                }
            }
        }
    }

    /** Builds and sends one command line with sequence number and CRC. */
    public void send(String type, JSONObject extra) {
        try {
            JSONObject o = extra == null ? new JSONObject() : new JSONObject(extra.toString());
            o.put("q", seq.getAndIncrement());
            String body = "{\"t\":\"" + type + "\"";
            String rest = o.toString();
            if (rest.length() > 2) body += "," + rest.substring(1, rest.length() - 1);
            final String line = body + ",\"c\":\"" + Crc16.hex(body) + "\"}\n";
            writer.execute(() -> {
                OutputStream os = out;
                if (os == null) return;
                try { os.write(line.getBytes(ASCII)); os.flush(); } catch (IOException e) { lastError = e.getMessage(); }
            });
        } catch (Exception e) {
            lastError = e.getMessage();
        }
    }

    /** Parses and stores one received line. Public so it can be unit-tested with recorded lines. */
    public void handle(String line) {
        if (line.isEmpty()) return;
        int i = line.lastIndexOf(",\"c\":\"");
        if (i < 0 || line.length() < i + 10) { crcErrors++; emit("crc", null); return; }
        String prefix = line.substring(0, i);
        String crc = line.substring(i + 6, i + 10);
        if (!Crc16.hex(prefix).equalsIgnoreCase(crc)) { crcErrors++; emit("crc", null); return; }
        try {
            JSONObject o = new JSONObject(line);
            rxLines++;
            lastRx = System.currentTimeMillis();
            String t = o.optString("t");
            Db db = Db.get(app);
            // all writes of one line in one transaction: one commit instead of up to five (history sync sends many lines)
            SQLiteDatabase w = db.w();
            w.beginTransaction();
            try {
                if (gatewayId > 0) db.exec("UPDATE sensor_gateways SET last_seen=? WHERE id=?", lastRx, gatewayId);
                switch (t) {
                    case "rd": storeReading(o); break;
                    case "ns": nodeStatus(o); break;
                    case "info":
                        if (gatewayId > 0) db.exec("UPDATE sensor_gateways SET serial=?, firmware=? WHERE id=?", o.optString("gw"), o.optString("fw"), gatewayId);
                        break;
                    case "err":
                        db.alert("Warning", "Gateway " + deviceName, "Gateway error", o.optString("m", "Error code " + o.optInt("e")));
                        break;
                    default: break;
                }
                w.setTransactionSuccessful();
            } finally { w.endTransaction(); }
            emit(t, o);
        } catch (Exception e) {
            crcErrors++;
        }
    }

    private long registerGateway(String name, String addr) {
        Db db = Db.get(app);
        long id = db.num("SELECT id FROM sensor_gateways WHERE bt_address=?", addr);
        long now = System.currentTimeMillis();
        if (id == 0) {
            ContentValues v = new ContentValues();
            v.put("bt_name", name);
            v.put("bt_address", addr);
            v.put("registered_at", now);
            v.put("last_seen", now);
            id = db.insert("sensor_gateways", v);
            db.audit("sensor.gateway.register", name + " " + addr);
        } else {
            db.exec("UPDATE sensor_gateways SET bt_name=?, last_seen=? WHERE id=?", name, now, id);
        }
        return id;
    }

    private void ensureNode(Db db, int node, long now) {
        ContentValues v = new ContentValues();
        v.put("gateway_id", gatewayId);
        v.put("node_address", node);
        v.put("name", node == 0 ? "Gateway sensors" : "Node " + node);
        v.put("status", "online");
        v.put("last_seen", now);
        db.w().insertWithOnConflict("sensor_nodes", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private void storeReading(JSONObject o) {
        if (gatewayId <= 0) return;
        Db db = Db.get(app);
        long now = System.currentTimeMillis();
        int node = o.optInt("n", 0);
        long ts = o.optLong("ts", 0);
        if (ts < 1600000000L) ts = now / 1000;  // gateway clock not set yet: use phone time
        int st = o.optInt("st", 0);
        Calib.Values cal = Calib.forNode(app, gatewayId, node);
        ContentValues v = new ContentValues();
        v.put("gateway_id", gatewayId);
        v.put("node_address", node);
        v.put("ts", ts);
        Double temp = null, rh = null, soil = null;
        if (o.has("T") && (st & Calib.ST_DHT) == 0) { temp = o.optInt("T") / 10.0 + cal.tempOffset; v.put("temp_c", temp); }
        if (o.has("H") && (st & Calib.ST_DHT) == 0) { rh = Math.min(100, Math.max(0, o.optInt("H") / 10.0 + cal.rhOffset)); v.put("rh", rh); }
        // raw values are always kept; derived values only when the firmware reports the sensor as healthy
        if (o.has("S")) {
            int raw = o.optInt("S");
            v.put("soil_raw", raw);
            double p = (st & Calib.ST_SOIL) == 0 ? Calib.soilPct(cal, raw) : Double.NaN;
            if (!Double.isNaN(p)) { soil = p; v.put("soil_pct", p); }
        }
        if (o.has("L")) {
            int raw = o.optInt("L");
            v.put("light_raw", raw);
            if ((st & Calib.ST_LDR) == 0) v.put("light_idx", Calib.lightIndex(raw));
        }
        v.put("status_bits", st);
        v.put("received_at", now);
        db.w().insertWithOnConflict("sensor_readings", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        ensureNode(db, node, now);
        db.exec("UPDATE sensor_nodes SET status='online', last_seen=? WHERE gateway_id=? AND node_address=?", now, gatewayId, node);
        if (ts * 1000 > now - 15 * 60000L) checkAlerts(db, node, temp, rh, soil, st);
    }

    private void nodeStatus(JSONObject o) {
        if (gatewayId <= 0) return;
        Db db = Db.get(app);
        int node = o.optInt("n");
        boolean on = o.optInt("on", 1) == 1;
        ensureNode(db, node, System.currentTimeMillis());
        db.exec("UPDATE sensor_nodes SET status=? WHERE gateway_id=? AND node_address=?", on ? "online" : "offline", gatewayId, node);
        if (!on) rateAlert(db, "off" + node, "Warning", "Sensor node offline", "Node " + node + " stopped answering on the RS485 bus. Check cable, power and address switch.");
    }

    private void checkAlerts(Db db, int node, Double temp, Double rh, Double soil, int st) {
        String where = com.gpi.app.core.I18n.tr(app, node == 0 ? "gateway sensors" : "node ") + (node == 0 ? "" : String.valueOf(node));
        if ((st & Calib.ST_DHT) != 0) rateAlert(db, "dht" + node, "Warning", "Temperature/humidity sensor fault", fmt("DHT22 on %s is not responding.", where));
        float tMax = Prefs.getF(app, "alert_temp_max", 35), tMin = Prefs.getF(app, "alert_temp_min", 5);
        float rhMax = Prefs.getF(app, "alert_rh_max", 90), soilMin = Prefs.getF(app, "alert_soil_min", 20);
        if (temp != null && temp > tMax) rateAlert(db, "tmax" + node, "High", "High temperature", fmt("%.1f °C on %s (limit %.0f °C).", temp, where, tMax));
        if (temp != null && temp < tMin) rateAlert(db, "tmin" + node, "High", "Low temperature", fmt("%.1f °C on %s (limit %.0f °C).", temp, where, tMin));
        if (rh != null && rh > rhMax) rateAlert(db, "rh" + node, "Moderate", "High humidity", fmt("%.0f %% RH on %s (limit %.0f %%). Humid conditions can favour some pests and diseases.", rh, where, rhMax));
        if (soil != null && soil < soilMin) rateAlert(db, "soil" + node, "Moderate", "Dry soil", fmt("Relative soil moisture %.0f %% on %s (limit %.0f %%).", soil, where, soilMin));
    }

    /** An alert text in the app language (the pattern is translated before the numbers go in), numbers with a dot. */
    private String fmt(String pattern, Object... args) {
        return String.format(java.util.Locale.US, com.gpi.app.core.I18n.tr(app, pattern), args);
    }

    private void rateAlert(Db db, String key, String level, String title, String msg) {
        long now = System.currentTimeMillis();
        Long last = lastAlert.get(key);
        if (last != null && now - last < 30 * 60000L) return;
        lastAlert.put(key, now);
        db.alert(level, "Sensors: " + deviceName, title, msg);
    }

    /** Most recent stored reading for a gateway node, or the newest from any node when node < 0. */
    public static Row latest(Context c, long gatewayId, int node) {
        Db db = Db.get(c);
        if (gatewayId <= 0) return db.row("SELECT * FROM sensor_readings ORDER BY ts DESC LIMIT 1");
        if (node < 0) return db.row("SELECT * FROM sensor_readings WHERE gateway_id=? ORDER BY ts DESC LIMIT 1", gatewayId);
        return db.row("SELECT * FROM sensor_readings WHERE gateway_id=? AND node_address=? ORDER BY ts DESC LIMIT 1", gatewayId, node);
    }
}
