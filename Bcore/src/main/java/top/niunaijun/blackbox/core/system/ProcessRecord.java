package top.niunaijun.blackbox.core.system;

import android.content.pm.ApplicationInfo;
import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Process;

import java.util.concurrent.atomic.AtomicBoolean;

import top.niunaijun.blackbox.core.IBActivityThread;
import top.niunaijun.blackbox.entity.AppConfig;
import top.niunaijun.blackbox.proxy.ProxyManifest;
import top.niunaijun.blackbox.core.system.user.BUserHandle;

public class ProcessRecord extends Binder {
    public final ApplicationInfo info;
    final public String processName;
    public volatile IBActivityThread bActivityThread;
    public volatile IInterface appThread;
    public int uid;
    public volatile int pid = -1;
    // Guest-facing app ID, consistent with PackageManagerCompat.ApplicationInfo.uid.
    // Server process maps must use getVirtualUid(), not this field.
    public int buid;
    public int bpid;
    public int callingBUid;
    public int userId;

    final ProcessInitialization initialization = new ProcessInitialization();
    final AtomicBoolean cleanupStarted = new AtomicBoolean();
    volatile boolean initializationFinished;
    volatile boolean observedDead;
    IBinder.DeathRecipient deathRecipient;

    public ProcessRecord(ApplicationInfo info, String processName) {
        this.info = info;
        this.processName = processName;
    }

    public int getCallingBUid() {
        return callingBUid;
    }

    public int getVirtualUid() {
        return BUserHandle.getUid(userId, buid);
    }

    public String getProviderAuthority() {
        return ProxyManifest.getProxyAuthorities(bpid);
    }

    public AppConfig getClientConfig() {
        AppConfig config = new AppConfig();
        config.packageName = info.packageName;
        config.processName = processName;
        config.bpid = bpid;
        config.buid = buid;
        config.uid = uid;
        config.callingBUid = callingBUid;
        config.userId = userId;
        config.token = this;
        return config;
    }

    public void kill() {
        if (pid > 0) {
            try {
                Process.killProcess(pid);
            } catch (Throwable e) {
                top.niunaijun.blackbox.utils.StartupDiagnostics.failure("process.kill.failed",
                        "package=" + getPackageName() + " user=" + userId + " process=" + processName, e);
            }
        }
    }

    public String getPackageName() {
        return info.packageName;
    }
}
