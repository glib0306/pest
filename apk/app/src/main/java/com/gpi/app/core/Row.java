package com.gpi.app.core;

import java.util.HashMap;

/** One database row as text values, with typed getters. */
public class Row extends HashMap<String, String> {
    public String s(String k) { String v = get(k); return v == null ? "" : v; }
    public boolean has(String k) { String v = get(k); return v != null && !v.isEmpty(); }
    public long l(String k) { try { return Long.parseLong(get(k)); } catch (Exception e) { try { return (long) Double.parseDouble(get(k)); } catch (Exception e2) { return 0; } } }
    public int i(String k) { return (int) l(k); }
    public double d(String k) { try { return Double.parseDouble(get(k)); } catch (Exception e) { return Double.NaN; } }
}
