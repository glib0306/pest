package com.gpi.app.bt;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Sensor conversions (DEC-06): two-point soil moisture, LDR index, firmware status bits. */
public class CalibTest {
    private static Calib.Values soil(int dry, int wet) {
        Calib.Values v = new Calib.Values();
        v.soilDry = dry;
        v.soilWet = wet;
        return v;
    }

    @Test public void soilIsLinearBetweenDryAndWet() {
        Calib.Values v = soil(520, 260);
        assertEquals(0, Calib.soilPct(v, 520), 1e-9);
        assertEquals(100, Calib.soilPct(v, 260), 1e-9);
        assertEquals(50, Calib.soilPct(v, 390), 1e-9);
        assertEquals(25, Calib.soilPct(v, 455), 1e-9);
    }

    @Test public void soilIsClampedOutsideTheCalibration() {
        Calib.Values v = soil(520, 260);
        assertEquals(0, Calib.soilPct(v, 700), 1e-9);
        assertEquals(100, Calib.soilPct(v, 100), 1e-9);
    }

    @Test public void soilWithoutCalibrationIsNaN() {
        assertTrue(Double.isNaN(Calib.soilPct(soil(400, 400), 400)));
    }

    @Test public void lightIndexIsPercentOfFullScale() {
        assertEquals(0, Calib.lightIndex(0), 1e-9);
        assertEquals(100, Calib.lightIndex(1023), 1e-9);
        assertEquals(50, Calib.lightIndex(1023 / 2) , 0.1);
        assertEquals(0, Calib.lightIndex(-5), 1e-9);
        assertEquals(100, Calib.lightIndex(4095), 1e-9);
    }

    @Test public void statusText() {
        assertEquals("All sensors OK", Calib.statusText(0));
        assertEquals("DHT22 fault;", Calib.statusText(Calib.ST_DHT));
        assertEquals("Soil sensor out of range; SD card error;", Calib.statusText(Calib.ST_SOIL | Calib.ST_SD));
        assertEquals("DHT22 fault; Soil sensor out of range; LDR out of range; RS485 node missing; SD card error; Clock error;",
                Calib.statusText(63));
    }
}
