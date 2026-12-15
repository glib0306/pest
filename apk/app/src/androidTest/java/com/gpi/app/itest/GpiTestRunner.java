package com.gpi.app.itest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;

import org.junit.runner.Description;
import org.junit.runner.JUnitCore;
import org.junit.runner.Request;
import org.junit.runner.Result;
import org.junit.runner.notification.Failure;
import org.junit.runner.notification.RunListener;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Runs the device tests with plain JUnit 4 inside the app's process (GPI-DOC-05 TS-DEVICE). The usual AndroidX
 * test runner is not in the offline Gradle cache, so this small Instrumentation stands in for it:
 *
 *   gradlew installDebug installDebugAndroidTest --offline
 *   adb shell am instrument -w com.gpi.app.test/com.gpi.app.itest.GpiTestRunner
 *   adb shell am instrument -w -e class com.gpi.app.itest.BackupDeviceTest com.gpi.app.test/com.gpi.app.itest.GpiTestRunner
 *   adb shell am instrument -w -e class 'com.gpi.app.itest.ScreenDeviceTest$Chinese' -e shots 1 com.gpi.app.test/com.gpi.app.itest.GpiTestRunner
 *
 * The tests use their own database, settings and folders (TestContext): the app's data is not touched.
 */
public class GpiTestRunner extends Instrumentation {
    static final Class<?>[] ALL = {com.gpi.app.SharedTextDeviceTest.class, com.gpi.app.SuggestionsDeviceTest.class, DbDeviceTest.class, PackageInstallDeviceTest.class, BackupDeviceTest.class, PlotsDeviceTest.class, ScreenDeviceTest.English.class, ScreenDeviceTest.Chinese.class};

    private static Context target;
    private static GpiTestRunner instance;
    private String only;
    private static Bundle args;

    /** An -e argument of am instrument, or null. */
    static String arg(String name) { return args == null ? null : args.getString(name); }

    /** The app under test (its assets, package and data folder). */
    static Context target() { return target; }

    static GpiTestRunner instance() { return instance; }

    /** A line in the run's output (am instrument). */
    void note(String line) { lastProgress = System.currentTimeMillis(); report(line); }

    /** Longest a test may go without progress (a note, a test start or end) before the watchdog stops the run. */
    static final long STALL_MS = 30000;
    private volatile long lastProgress = System.currentTimeMillis();
    private volatile boolean done;

    /**
     * A hung test (for example a screen whose main thread never becomes idle) would keep am instrument waiting and,
     * on the emulator, has blocked the system until its watchdog restarted Android. This thread reports every
     * thread's stack, ends the run as failed and ends the process instead.
     */
    private void startWatchdog() {
        Thread w = new Thread(() -> {
            while (!done) {
                try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
                if (!done && System.currentTimeMillis() - lastProgress > STALL_MS) {
                    StringBuilder b = new StringBuilder("STALLED: no progress for " + STALL_MS / 1000 + " s. Thread stacks:\n");
                    for (java.util.Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
                        StackTraceElement[] st = e.getValue();
                        if (st.length == 0) continue;
                        b.append('"').append(e.getKey().getName()).append("\" ").append(e.getKey().getState()).append('\n');
                        for (int i = 0; i < Math.min(st.length, 25); i++) b.append("    at ").append(st[i]).append('\n');
                    }
                    done = true;
                    finish(Activity.RESULT_CANCELED, result(b.toString()));
                    android.os.Process.killProcess(android.os.Process.myPid());
                }
            }
        }, "gpi-test-watchdog");
        w.setDaemon(true);
        w.start();
    }

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        GpiTestRunner.args = args;
        only = args == null ? null : args.getString("class");
        start();
    }

    @Override public void onStart() {
        super.onStart();
        target = getTargetContext();
        instance = this;
        startWatchdog();
        final StringBuilder out = new StringBuilder();
        Result r;
        try {
            Class<?>[] classes = only == null ? ALL : new Class<?>[]{Class.forName(only)};
            JUnitCore core = new JUnitCore();
            core.addListener(new RunListener() {
                @Override public void testStarted(Description d) { note("started " + d.getDisplayName()); }
                @Override public void testFinished(Description d) { lastProgress = System.currentTimeMillis(); }
                @Override public void testFailure(Failure f) {
                    StringWriter sw = new StringWriter();
                    f.getException().printStackTrace(new PrintWriter(sw));
                    String trace = sw.toString();
                    out.append("FAIL ").append(f.getDescription().getDisplayName()).append('\n')
                       .append(trace.length() > 1500 ? trace.substring(0, 1500) : trace).append('\n');
                }
            });
            r = core.run(Request.classes(classes));
        } catch (Throwable t) {
            out.append("RUNNER ERROR ").append(t).append('\n');
            done = true;
            finish(Activity.RESULT_CANCELED, result(out.toString()));
            return;
        }
        out.append(r.wasSuccessful() ? "OK" : "FAILURES").append(": ").append(r.getRunCount()).append(" tests, ")
           .append(r.getFailureCount()).append(" failed, ").append(r.getIgnoreCount()).append(" ignored, ")
           .append(r.getRunTime()).append(" ms\n");
        if (done) return;                                   // the watchdog already ended the run
        done = true;
        finish(r.wasSuccessful() ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result(out.toString()));
    }

    private void report(String line) {
        Bundle b = new Bundle();
        b.putString(Instrumentation.REPORT_KEY_STREAMRESULT, line + "\n");
        sendStatus(0, b);
    }

    private static Bundle result(String text) {
        Bundle b = new Bundle();
        b.putString(Instrumentation.REPORT_KEY_STREAMRESULT, text);
        return b;
    }
}
