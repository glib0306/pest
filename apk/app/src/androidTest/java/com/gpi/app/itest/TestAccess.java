package com.gpi.app.itest;

import android.content.Context;

/** Lets device tests in other packages use the isolated test context (TestContext is package-private). */
public final class TestAccess {
    private TestAccess() {}

    public static Context freshContext() { return TestContext.fresh(); }
}
