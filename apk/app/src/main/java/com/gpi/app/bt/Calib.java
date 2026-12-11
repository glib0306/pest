package com.gpi.app.bt;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;

/**
 * Sensor calibration (DEC-06): firmware sends raw values, the app converts them.
 * Soil: two-point calibration (dry air / water) -> relative moisture %.
 * LDR: relative light index 0-100 %, never reported as lux.
 */
public final class Calib {
    private Calib() {}

    // status bits from firmware (register 4)
    public static final int ST_DHT = 1, ST_SOIL = 2, ST_LDR = 4, ST_BUS = 8, ST_SD = 16, ST_RTC = 32;

    public static class Values {
        public int soilDry, soilWet;
        public double tempOffset, rhOffset;
        public boolean custom;
    }

    public static Values forNode(Context c, long gatewayId, int node) {
        Values v = new Values();
        Row r = Db.get(c).row("SELECT * FROM sensor_calibrations WHERE gateway_id=? AND node_address=?", gatewayId, node);
        if (r != null) {
            v.soilDry = r.i("soil_dry");
            v.soilWet = r.i("soil_wet");
            v.tempOffset = r.d("temp_offset");
            v.rhOffset = r.d("rh_offset");
            if (Double.isNaN(v.tempOffset)) v.tempOffset = 0;
            if (Double.isNaN(v.rhOffset)) v.rhOffset = 0;
            v.custom = true;
        } else {
            // Typical capacitive sensor values at 5 V: defaults only, calibrate each sensor.
            v.soilDry = (int) Prefs.getF(c, "soil_dry_default", 520);
            v.soilWet = (int) Prefs.getF(c, "soil_wet_default", 260);
        }
        return v;
    }

    public static double soilPct(Values v, int raw) {
        if (v.soilDry == v.soilWet) return Double.NaN;
        double p = (v.soilDry - raw) * 100.0 / (v.soilDry - v.soilWet);
        return Math.max(0, Math.min(100, p));
    }

    public static double lightIndex(int raw) {
        return Math.max(0, Math.min(100, raw * 100.0 / 1023.0));
    }

    public static String statusText(int st) {
        if (st == 0) return "All sensors OK";
        StringBuilder sb = new StringBuilder();
        if ((st & ST_DHT) != 0) sb.append("DHT22 fault; ");
        if ((st & ST_SOIL) != 0) sb.append("Soil sensor out of range; ");
        if ((st & ST_LDR) != 0) sb.append("LDR out of range; ");
        if ((st & ST_BUS) != 0) sb.append("RS485 node missing; ");
        if ((st & ST_SD) != 0) sb.append("SD card error; ");
        if ((st & ST_RTC) != 0) sb.append("Clock error; ");
        return sb.toString().trim();
    }
}
