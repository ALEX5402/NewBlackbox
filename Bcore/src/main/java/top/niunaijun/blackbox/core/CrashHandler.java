package top.niunaijun.blackbox.core;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.utils.StartupDiagnostics;

/** Crash evidence is distinct from a startup timeout or observed Binder death. */
public class CrashHandler implements Thread.UncaughtExceptionHandler {
    private final Thread.UncaughtExceptionHandler mDefaultHandler;
    public static void create() {
        if (!(Thread.getDefaultUncaughtExceptionHandler() instanceof CrashHandler)) new CrashHandler();
    }
    public CrashHandler() {
        mDefaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(this);
    }
    @Override public void uncaughtException(Thread thread, Throwable error) {
        StartupDiagnostics.failure("crash.uncaught", "package=" + BActivityThread.getAppPackageName()
                + " user=" + BActivityThread.getUserId() + " process=" + BActivityThread.getAppProcessName(), error);
        try {
            Thread.UncaughtExceptionHandler callback = BlackBoxCore.get().getExceptionHandler();
            if (callback != null && callback != this && callback != mDefaultHandler) callback.uncaughtException(thread, error);
        } finally {
            if (mDefaultHandler != null) mDefaultHandler.uncaughtException(thread, error);
            else android.os.Process.killProcess(android.os.Process.myPid());
        }
    }
}
