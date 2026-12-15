package com.gpi.app.itest;

import com.gpi.app.core.Db;
import com.gpi.app.core.Locations;
import com.gpi.app.core.Row;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** Plots inside fields (AgriGuard): the location tree farm → field → plot and what each scope counts. */
public class PlotsDeviceTest {
    private Db db;
    private long farm, field, plot, other;

    private long add(Long parent, String type, String name) {
        if (parent == null) db.exec("INSERT INTO field_locations(type, name, created_at) VALUES(?, ?, 0)", type, name);
        else db.exec("INSERT INTO field_locations(parent_id, type, name, created_at) VALUES(?, ?, ?, 0)", parent, type, name);
        return db.num("SELECT MAX(id) FROM field_locations");
    }

    private void screening(long loc) {
        db.exec("INSERT INTO screening_records(uuid, field_id, started_at) VALUES(lower(hex(randomblob(8))), ?, ?)", loc, System.currentTimeMillis());
    }

    private long count(long scope) {
        return db.num("SELECT COUNT(*) FROM screening_records WHERE field_id IN " + Locations.UNDER, scope);
    }

    @Before public void setUp() {
        db = Db.get(TestContext.fresh());
        farm = add(null, "farm", "North farm");
        field = add(farm, "field", "Rice field");
        plot = add(field, "plot", "Plot A");
        other = add(farm, "greenhouse", "Greenhouse 1");
        screening(plot);
        screening(field);
        screening(other);
    }

    @After public void tearDown() { Db.reset(); }

    @Test public void pathAndFarm() {
        assertEquals("North farm / Rice field / Plot A", Locations.path(db, plot));
        assertEquals("North farm / Rice field", Locations.path(db, field));
        assertEquals("North farm", Locations.path(db, farm));
        Row p = db.row("SELECT * FROM field_locations WHERE id=?", plot);
        assertEquals(farm, Locations.farmOf(db, p).l("id"));
        assertEquals(farm, Locations.farmOf(db, db.row("SELECT * FROM field_locations WHERE id=?", farm)).l("id"));
    }

    @Test public void aScopeCountsWhatIsUnderIt() {
        assertEquals(3, count(farm));     // the field, its plot and the greenhouse
        assertEquals(2, count(field));    // the field and its plot
        assertEquals(1, count(plot));
        assertEquals(1, count(other));
        // the same with the id written in (farm map)
        String u = Locations.under(farm);
        assertEquals(3, db.num("SELECT COUNT(*) FROM screening_records WHERE field_id IN " + u));
    }

    @Test public void deletingAFieldDeletesItsPlotsAndKeepsTheScreenings() {
        db.exec("DELETE FROM field_locations WHERE id=?", field);
        assertNull(db.row("SELECT * FROM field_locations WHERE id=?", plot));
        assertEquals(3, db.num("SELECT COUNT(*) FROM screening_records"));
        assertEquals(1, count(farm));     // only the greenhouse's screening still has a place on the farm
    }
}
