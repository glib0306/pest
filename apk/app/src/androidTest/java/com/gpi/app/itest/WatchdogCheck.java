package com.gpi.app.itest;

import org.junit.Test;

/**
 * Checks the runner's watchdog: this test stalls on purpose, so the run must end after GpiTestRunner.STALL_MS with
 * "STALLED" and the thread stacks. Not part of the normal run (not in GpiTestRunner.ALL); start it by name:
 *   adb shell am instrument -w -e class com.gpi.app.itest.WatchdogCheck com.gpi.app.test/com.gpi.app.itest.GpiTestRunner
 */
public class WatchdogCheck {
    @Test public void stallsOnPurpose() throws InterruptedException {
        Thread.sleep(GpiTestRunner.STALL_MS + 20000);
    }
}
