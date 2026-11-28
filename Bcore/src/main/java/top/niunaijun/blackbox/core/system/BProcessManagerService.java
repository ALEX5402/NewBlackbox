package top.niunaijun.blackbox.core.system;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Process;
import android.os.RemoteException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.IBActivityThread;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.core.system.notification.BNotificationManagerService;
import top.niunaijun.blackbox.core.system.pm.BPackageManagerService;
import top.niunaijun.blackbox.core.system.user.BUserHandle;
import top.niunaijun.blackbox.entity.AppConfig;
import top.niunaijun.blackbox.proxy.ProxyManifest;
import top.niunaijun.blackbox.utils.FileUtils;
import top.niunaijun.blackbox.utils.StartupDiagnostics;
import top.niunaijun.blackbox.utils.compat.ApplicationThreadCompat;
import top.niunaijun.blackbox.utils.compat.BundleCompat;
import top.niunaijun.blackbox.utils.provider.ProviderCall;

public class BProcessManagerService implements ISystemService {
    public static final String TAG = "BProcessManager";
    private static final long PROCESS_INIT_TIMEOUT_MS = 30_000;

    public static BProcessManagerService sBProcessManagerService = new BProcessManagerService();
    private final ProcessRegistry<ProcessRecord> mProcesses = new ProcessRegistry<>();
    private final Object mProcessLock = new Object();
    // At most FREE_COUNT tasks can exist: each task owns a reserved stub slot.
    private final ExecutorService mInitializationExecutor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "AetherBox-process-init");
        thread.setDaemon(true);
        return thread;
    });

    public static BProcessManagerService get() {
        return sBProcessManagerService;
    }

    public ProcessRecord startProcessLocked(String packageName, String processName, int userId, int bpid, int callingPid) {
        ApplicationInfo info = BPackageManagerService.get().getApplicationInfo(packageName, 0, userId);
        if (info == null) return null;
        int appId = BPackageManagerService.get().getAppId(packageName);
        int virtualUid = BUserHandle.getUid(userId, appId);
        int callingAppId = getBUidByPidOrPackageName(callingPid, packageName);
        // Framework IPC must not run while holding mProcessLock.
        Set<Integer> observedSlots = getObservedSlots();
        ProcessRecord record;
        boolean initialize = false;
        synchronized (mProcessLock) {
            record = mProcesses.get(virtualUid, processName);
            if (record == null) {
                if (bpid == -1) bpid = mProcesses.firstAvailableSlot(ProxyManifest.FREE_COUNT, observedSlots);
                if (bpid < 0 || bpid >= ProxyManifest.FREE_COUNT || mProcesses.isSlotReserved(bpid)) {
                    throw new IllegalStateException("No available virtual process slot");
                }
                record = new ProcessRecord(info, processName);
                record.uid = Process.myUid();
                record.bpid = bpid;
                record.buid = appId;
                record.callingBUid = callingAppId;
                record.userId = userId;
                mProcesses.reserve(record.getVirtualUid(), processName, bpid, record);
                initialize = true;
            }
        }
        final ProcessRecord app = record;
        if (initialize) {
            StartupDiagnostics.event("process.reserve", describe(app));
            try {
                mInitializationExecutor.execute(() -> initializeProcess(app));
            } catch (RuntimeException error) {
                app.initialization.fail(error);
                app.initializationFinished = true;
                cleanupProcess(app, true);
            }
        }
        try {
            if (!app.initialization.await(PROCESS_INIT_TIMEOUT_MS)) {
                if (app.initialization.isStarting()) {
                    app.initialization.fail(new TimeoutException("Virtual process attachment timed out"));
                    StartupDiagnostics.failure("process.attach.timeout", describe(app), app.initialization.failure());
                }
                // Binder calls cannot safely be cancelled. Keep the slot quarantined until the
                // worker returns, so a late response cannot attach a different guest in that slot.
                if (app.initializationFinished) cleanupProcess(app, true);
                return null;
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            StartupDiagnostics.failure("process.wait.interrupted", describe(app), error);
            return null;
        }
        if (app.bActivityThread == null || !app.bActivityThread.asBinder().isBinderAlive()) {
            onProcessDie(app);
            return null;
        }
        synchronized (mProcessLock) {
            return app.initialization.isReady() && mProcesses.contains(app) ? app : null;
        }
    }

    private void initializeProcess(ProcessRecord record) {
        try {
            if (!record.initialization.isStarting()) return;
            StartupDiagnostics.event("process.attach.begin", describe(record));
            AppConfig appConfig = record.getClientConfig();
            Bundle bundle = new Bundle();
            bundle.putParcelable(AppConfig.KEY, appConfig);
            // Use the throwing API so the actual attachment failure is retained.
            Bundle response = ProviderCall.call(record.getProviderAuthority(), BlackBoxCore.getContext(),
                    "_Black_|_init_process_", null, bundle, 5);
            if (response == null) throw new IllegalStateException("Process provider returned no initialization response");
            record.pid = response.getInt("_Black_|_pid_", -1);
            if (record.pid <= 0) record.pid = getPid(BlackBoxCore.getContext(), ProxyManifest.getProcessName(record.bpid));
            IBinder appThread = BundleCompat.getBinder(response, "_Black_|_client_");
            if (appThread == null || !appThread.isBinderAlive()) {
                throw new IllegalStateException("Process provider returned no live application thread");
            }
            attachClient(record, appThread);
            if (!record.initialization.isStarting()) return;
            createProc(record);
            if (record.initialization.ready()) StartupDiagnostics.event("process.attach.ready", describe(record));
        } catch (Throwable error) {
            record.initialization.fail(error);
            StartupDiagnostics.failure("process.attach.failed", describe(record), error);
        } finally {
            record.initializationFinished = true;
            if (!record.initialization.isReady()) cleanupProcess(record, true);
        }
    }

    private void attachClient(final ProcessRecord app, final IBinder appThread) throws RemoteException {
        IBActivityThread activityThread = IBActivityThread.Stub.asInterface(appThread);
        if (activityThread == null) throw new IllegalStateException("Invalid application thread interface");
        IBinder.DeathRecipient recipient = () -> onProcessDie(app);
        app.deathRecipient = recipient;
        appThread.linkToDeath(recipient, 0);
        app.bActivityThread = activityThread;
        IBinder frameworkThread = activityThread.getActivityThread();
        IInterface applicationThread = frameworkThread == null ? null : ApplicationThreadCompat.asInterface(frameworkThread);
        if (applicationThread == null) throw new IllegalStateException("Process returned no framework application thread");
        app.appThread = applicationThread;
        if (!appThread.isBinderAlive()) throw new IllegalStateException("Process died during attachment");
    }

    public void onProcessDie(ProcessRecord record) {
        record.observedDead = true;
        record.initialization.fail(new IllegalStateException("Remote virtual process terminated"));
        // Binder death alone does not identify a crash, ANR, or an OS low-memory kill.
        StartupDiagnostics.event("process.death.observed", describe(record));
        if (record.initializationFinished) cleanupProcess(record, false);
    }

    private void cleanupProcess(ProcessRecord record, boolean kill) {
        if (!record.initializationFinished || !record.cleanupStarted.compareAndSet(false, true)) return;
        record.initialization.fail(new IllegalStateException("Virtual process stopped"));
        // killProcess only requests termination. Do not recycle a slot while its old Binder
        // is still alive, even if ActivityManager cannot enumerate processes on this OS.
        if (kill && !record.observedDead && record.bActivityThread != null) {
            record.kill();
            long deadline = android.os.SystemClock.elapsedRealtime() + 1_000;
            while (!record.observedDead && record.bActivityThread.asBinder().isBinderAlive()
                    && android.os.SystemClock.elapsedRealtime() < deadline) {
                android.os.SystemClock.sleep(20);
            }
            if (!record.observedDead && record.bActivityThread.asBinder().isBinderAlive()) {
                record.cleanupStarted.set(false);
                StartupDiagnostics.event("process.stop.awaiting-death", describe(record));
                // Keep the death recipient and reservation. A late death callback finishes cleanup.
                if (record.observedDead) cleanupProcess(record, false);
                return;
            }
        }
        try {
            if (record.bActivityThread != null && record.deathRecipient != null) {
                record.bActivityThread.asBinder().unlinkToDeath(record.deathRecipient, 0);
            }
            if (kill && !record.observedDead && record.bActivityThread == null) record.kill();
            removeProc(record);
        } catch (Throwable error) {
            StartupDiagnostics.failure("process.cleanup.failed", describe(record), error);
        } finally {
            synchronized (mProcessLock) {
                // The reservation remains until filesystem cleanup is complete. Delayed cleanup
                // therefore cannot delete a newly launched process's /proc emulation directory.
                mProcesses.release(record);
            }
        }
        try {
            BNotificationManagerService.get().deletePackageNotification(record.getPackageName(), record.userId);
        } catch (Throwable error) {
            StartupDiagnostics.failure("process.notifications.cleanup.failed", describe(record), error);
        }
        StartupDiagnostics.event("process.released", describe(record));
    }

    private Set<Integer> getObservedSlots() {
        Set<Integer> result = new HashSet<>();
        for (ActivityManager.RunningAppProcessInfo process : getRunningProcesses(BlackBoxCore.getContext())) {
            int slot = parseBPid(process.processName);
            if (slot >= 0 && slot < ProxyManifest.FREE_COUNT) result.add(slot);
        }
        return result;
    }

    public void restartAppProcess(String packageName, String processName, int userId) {
        int callingPid = Binder.getCallingPid();
        if (findProcessByPid(callingPid) != null) return;
        int bpid = parseBPid(getProcessName(BlackBoxCore.getContext(), callingPid));
        if (bpid < 0 || bpid >= ProxyManifest.FREE_COUNT) {
            throw new IllegalStateException("Cannot identify requesting virtual process slot");
        }
        startProcessLocked(packageName, processName, userId, bpid, callingPid);
    }

    private int parseBPid(String stubProcessName) {
        if (stubProcessName == null) return -1;
        String prefix = BlackBoxCore.getHostPkg() + ":p";
        if (stubProcessName.startsWith(prefix)) {
            try {
                return Integer.parseInt(stubProcessName.substring(prefix.length()));
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }
        return -1;
    }

    public ProcessRecord findProcessRecord(String packageName, String processName, int userId) {
        int virtualUid = BUserHandle.getUid(userId, BPackageManagerService.get().getAppId(packageName));
        synchronized (mProcessLock) {
            ProcessRecord record = mProcesses.get(virtualUid, processName);
            return record != null && record.initialization.isReady() ? record : null;
        }
    }

    public void killAllByPackageName(String packageName) {
        List<ProcessRecord> records;
        synchronized (mProcessLock) {
            records = mProcesses.snapshot();
        }
        for (ProcessRecord record : records) {
            if (packageName.equals(record.getPackageName())) stopProcess(record);
        }
    }

    public void killPackageAsUser(String packageName, int userId) {
        int virtualUid = BUserHandle.getUid(userId, BPackageManagerService.get().getAppId(packageName));
        List<ProcessRecord> records;
        synchronized (mProcessLock) {
            records = mProcesses.forUid(virtualUid);
        }
        for (ProcessRecord record : records) stopProcess(record);
    }

    private void stopProcess(ProcessRecord record) {
        record.initialization.fail(new IllegalStateException("Virtual process stopped by request"));
        if (record.initializationFinished) cleanupProcess(record, true);
        // An in-flight attachment is cancelled logically; its worker performs final cleanup.
    }

    public List<ProcessRecord> getPackageProcessAsUser(String packageName, int userId) {
        int virtualUid = BUserHandle.getUid(userId, BPackageManagerService.get().getAppId(packageName));
        synchronized (mProcessLock) {
            List<ProcessRecord> ready = new ArrayList<>();
            for (ProcessRecord record : mProcesses.forUid(virtualUid)) {
                if (record.initialization.isReady()) ready.add(record);
            }
            return ready;
        }
    }

    // Historical name: this guest API returns an app ID; user identity is carried separately.
    public int getBUidByPidOrPackageName(int pid, String packageName) {
        ProcessRecord callingProcess = findProcessByPid(pid);
        return callingProcess == null ? BPackageManagerService.get().getAppId(packageName)
                : BUserHandle.getAppId(callingProcess.buid);
    }

    public int getUserIdByCallingPid(int callingPid) {
        ProcessRecord callingProcess = findProcessByPid(callingPid);
        return callingProcess == null ? 0 : callingProcess.userId;
    }

    public ProcessRecord findProcessByPid(int pid) {
        if (pid <= 0) return null;
        synchronized (mProcessLock) {
            for (ProcessRecord record : mProcesses.snapshot()) {
                if (record.pid == pid && !record.cleanupStarted.get()) return record;
            }
            return null;
        }
    }

    private static List<ActivityManager.RunningAppProcessInfo> getRunningProcesses(Context context) {
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> processes = manager == null ? null : manager.getRunningAppProcesses();
            return processes == null ? Collections.emptyList() : processes;
        } catch (RuntimeException error) {
            StartupDiagnostics.failure("process.enumeration.failed", "", error);
            return Collections.emptyList();
        }
    }

    private static String getProcessName(Context context, int pid) {
        for (ActivityManager.RunningAppProcessInfo process : getRunningProcesses(context)) {
            if (process.pid == pid) return process.processName;
        }
        return null;
    }

    public static int getPid(Context context, String processName) {
        for (ActivityManager.RunningAppProcessInfo process : getRunningProcesses(context)) {
            if (processName.equals(process.processName)) return process.pid;
        }
        return -1;
    }

    private static String describe(ProcessRecord record) {
        return "package=" + record.getPackageName() + " user=" + record.userId
                + " process=" + record.processName + " slot=" + record.bpid + " pid=" + record.pid;
    }

    private static void createProc(ProcessRecord record) throws IOException {
        File cmdline = new File(BEnvironment.getProcDir(record.bpid), "cmdline");
        FileUtils.writeToFile(record.processName.getBytes(StandardCharsets.UTF_8), cmdline);
    }

    private static void removeProc(ProcessRecord record) {
        FileUtils.deleteDir(BEnvironment.getProcDir(record.bpid));
    }

    @Override
    public void systemReady() {
        FileUtils.deleteDir(BEnvironment.getProcDir());
    }
}
