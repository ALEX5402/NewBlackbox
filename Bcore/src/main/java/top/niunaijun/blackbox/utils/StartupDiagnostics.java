package top.niunaijun.blackbox.utils;

import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

public final class StartupDiagnostics {
    public static final String TAG = "AetherBoxStartup";
    private StartupDiagnostics() { }

    public static void event(String stage, String detail) {
        Log.i(TAG, prefix(stage, detail));
    }

    public static void failure(String stage, String detail, Throwable error) {
        Log.e(TAG, prefix(stage, detail) + "\n" + DiagnosticRedactor.describe(error));
    }

    private static String prefix(String stage, String detail) {
        return "time=" + SystemClock.elapsedRealtime() + " pid=" + Process.myPid()
                + " stage=" + DiagnosticRedactor.redact(stage) + " " + DiagnosticRedactor.redact(detail);
    }
}
