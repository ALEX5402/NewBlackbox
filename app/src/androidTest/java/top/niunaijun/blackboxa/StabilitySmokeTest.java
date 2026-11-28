package top.niunaijun.blackboxa;

import android.content.Intent;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.FileInputStream;
import java.util.Properties;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.entity.pm.InstallResult;
import static org.junit.Assert.*;

/** Run on an unlocked physical device after installing the normal diagnostic APK. */
@RunWith(AndroidJUnit4.class)
public class StabilitySmokeTest {
    private static final String GUEST = "dev.aetherbox.diagnostic";

    @Test public void coldLaunchResumeAndUserIsolation() throws Exception {
        BlackBoxCore core = BlackBoxCore.get();
        for (int user : new int[]{0, 1}) {
            core.createUser(user);
            if (!core.isInstalled(GUEST, user)) {
                InstallResult result = core.installPackageAsUser(GUEST, user);
                assertTrue("Install diagnostic user " + user + ": " + result.msg, result.success);
            }
        }
        String firstIdentity = null;
        int previousPid = -1;
        int previousCreates = -1;
        for (int cycle = 0; cycle < 20; cycle++) {
            core.stopPackage(GUEST, 0);
            SystemClock.sleep(500);
            long requestedAt = SystemClock.elapsedRealtime();
            assertTrue("Launch request rejected at cycle " + cycle, core.launchApk(GUEST, 0));
            Properties marker = awaitFresh(0, requestedAt, previousCreates, -1);
            int pid = integer(marker, "pid");
            assertTrue("Expected a fresh process at cycle " + cycle, previousPid != pid);
            String identity = marker.getProperty("instance");
            if (firstIdentity == null) firstIdentity = identity;
            assertEquals("Persistent data changed on cold launch", firstIdentity, identity);
            previousPid = pid;
            previousCreates = integer(marker, "creates");
        }
        Properties before = read(0);
        for (int cycle = 0; cycle < 20; cycle++) {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            InstrumentationRegistry.getInstrumentation().getTargetContext().startActivity(home);
            SystemClock.sleep(500);
            long requestedAt = SystemClock.elapsedRealtime();
            assertTrue(core.launchApk(GUEST, 0));
            Properties after = awaitFresh(0, requestedAt, -1, integer(before, "resumes"));
            assertEquals("Resume unexpectedly recreated process", before.getProperty("pid"), after.getProperty("pid"));
            assertEquals("Resume unexpectedly recreated activity", before.getProperty("creates"), after.getProperty("creates"));
            before = after;
        }
        long requestedAt = SystemClock.elapsedRealtime();
        assertTrue(core.launchApk(GUEST, 1));
        Properties user1 = awaitFresh(1, requestedAt, -1, -1);
        assertNotEquals("Virtual users share guest data", firstIdentity, user1.getProperty("instance"));
        core.stopPackage(GUEST, 1);
        assertEquals(firstIdentity, read(0).getProperty("instance"));
    }

    private Properties awaitFresh(int user, long requestedAt, int oldCreates, int oldResumes) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 35_000;
        while (SystemClock.elapsedRealtime() < deadline) {
            Properties marker = read(user);
            if ("resumed".equals(marker.getProperty("stage"))
                    && Long.parseLong(marker.getProperty("uptime", "-1")) >= requestedAt
                    && integer(marker, "creates") > oldCreates && integer(marker, "resumes") > oldResumes) return marker;
            SystemClock.sleep(100);
        }
        throw new AssertionError("No fresh resumed marker for virtual user " + user + " within 35 seconds");
    }
    private Properties read(int user) throws Exception {
        Properties marker = new Properties();
        File file = new File(BEnvironment.getDataDir(GUEST, user), "files/aetherbox-diagnostic-main.properties");
        if (file.isFile()) try (FileInputStream stream = new FileInputStream(file)) { marker.load(stream); }
        return marker;
    }
    private int integer(Properties marker, String key) { return Integer.parseInt(marker.getProperty(key, "-1")); }
}
