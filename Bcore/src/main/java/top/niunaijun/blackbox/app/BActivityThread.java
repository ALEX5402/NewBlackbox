package top.niunaijun.blackbox.app;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.app.Service;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.ContentProviderClient;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import android.content.res.Resources;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Looper;
import android.os.RemoteException;
import android.os.StrictMode;
import android.text.TextUtils;
import android.util.Log;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.security.Security;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import black.android.app.ActivityThreadAppBindDataContext;
import black.android.app.BRActivity;
import black.android.app.BRActivityManagerNative;
import black.android.app.BRActivityThread;
import black.android.app.BRActivityThreadActivityClientRecord;
import black.android.app.BRActivityThreadAppBindData;
import black.android.app.BRContextImpl;
import black.android.app.BRLoadedApk;
import black.android.app.BRService;
import black.android.app.LoadedApk;
import black.android.content.BRBroadcastReceiver;
import black.android.content.BRContentProviderClient;
import black.android.graphics.BRCompatibility;
import black.android.security.net.config.BRNetworkSecurityConfigProvider;
import black.com.android.internal.content.BRReferrerIntent;
import black.dalvik.system.BRVMRuntime;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.configuration.AppLifecycleCallback;
import top.niunaijun.blackbox.app.dispatcher.AppServiceDispatcher;
import top.niunaijun.blackbox.core.CrashHandler;
import top.niunaijun.blackbox.core.IBActivityThread;
import top.niunaijun.blackbox.core.IOCore;
import top.niunaijun.blackbox.core.NativeCore;
import top.niunaijun.blackbox.core.env.VirtualRuntime;
import top.niunaijun.blackbox.core.system.user.BUserHandle;
import top.niunaijun.blackbox.entity.AppConfig;
import top.niunaijun.blackbox.entity.am.ReceiverData;

import top.niunaijun.blackbox.fake.delegate.AppInstrumentation;
import top.niunaijun.blackbox.fake.delegate.ContentProviderDelegate;

import top.niunaijun.blackbox.fake.hook.HookManager;
import top.niunaijun.blackbox.fake.service.HCallbackProxy;
import top.niunaijun.blackbox.utils.Reflector;
import top.niunaijun.blackbox.utils.SafeContextWrapper;
import top.niunaijun.blackbox.utils.GlobalContextWrapper;
import top.niunaijun.blackbox.utils.Slog;
import top.niunaijun.blackbox.utils.StartupDiagnostics;
import top.niunaijun.blackbox.utils.compat.WebViewCompat;
import top.niunaijun.blackbox.utils.compat.NewIntentDispatcher;
import top.niunaijun.blackbox.utils.compat.ActivityManagerCompat;
import top.niunaijun.blackbox.utils.compat.BuildCompat;
import top.niunaijun.blackbox.utils.compat.ContextCompat;
import top.niunaijun.blackbox.utils.compat.StrictModeCompat;
import top.niunaijun.blackbox.core.system.JarManager;


public class BActivityThread extends IBActivityThread.Stub {
    public static final String TAG = "BActivityThread";

    private static volatile BActivityThread sBActivityThread;
    private volatile AppBindData mBoundApplication;
    private volatile Application mInitialApplication;
    private static final long STARTUP_TIMEOUT_MS = 30_000;
    private final StartupGate mStartup = new StartupGate();
    private final AtomicBoolean mStartupAborted = new AtomicBoolean();
    private volatile String mStartupStage = "queued";
    private AppConfig mAppConfig;
    private final List<ProviderInfo> mProviders = new ArrayList<>();
    private final Handler mH = BlackBoxCore.get().getHandler();
    private static final Object mConfigLock = new Object();

    public static boolean isThreadInit() {
        return sBActivityThread != null;
    }

    public static BActivityThread currentActivityThread() {
        if (sBActivityThread == null) {
            synchronized (BActivityThread.class) {
                if (sBActivityThread == null) {
                    sBActivityThread = new BActivityThread();
                }
            }
        }
        return sBActivityThread;
    }

    public static AppConfig getAppConfig() {
        synchronized (mConfigLock) {
            return currentActivityThread().mAppConfig;
        }
    }

    public static List<ProviderInfo> getProviders() {
        return currentActivityThread().mProviders;
    }

    public static String getAppProcessName() {
        if (getAppConfig() != null) {
            return getAppConfig().processName;
        } else if (currentActivityThread().mBoundApplication != null) {
            return currentActivityThread().mBoundApplication.processName;
        } else {
            return null;
        }
    }

    public static String getAppPackageName() {
        if (getAppConfig() != null) {
            return getAppConfig().packageName;
        } else if (currentActivityThread().mInitialApplication != null) {
            return currentActivityThread().mInitialApplication.getPackageName();
        } else {
            return null;
        }
    }

    public static Application getApplication() {
        return currentActivityThread().mInitialApplication;
    }

    public static int getAppPid() {
        return getAppConfig() == null ? -1 : getAppConfig().bpid;
    }

    public static int getBUid() {
        return getAppConfig() == null ? BUserHandle.AID_APP_START : getAppConfig().buid;
    }

    public static int getBAppId() {
        return BUserHandle.getAppId(getBUid());
    }

    public static int getCallingBUid() {
        return getAppConfig() == null ? BlackBoxCore.getHostUid() : getAppConfig().callingBUid;
    }

    public static int getUid() {
        return getAppConfig() == null ? -1 : getAppConfig().uid;
    }

    public static int getUserId() {
        return getAppConfig() == null ? 0 : getAppConfig().userId;
    }

    public void initProcess(AppConfig appConfig) {
        if (appConfig == null || appConfig.packageName == null || appConfig.processName == null) {
            throw new IllegalArgumentException("A complete guest process identity is required");
        }
        synchronized (mConfigLock) {
            if (mAppConfig != null && (!mAppConfig.packageName.equals(appConfig.packageName)
                    || !mAppConfig.processName.equals(appConfig.processName)
                    || mAppConfig.userId != appConfig.userId || mAppConfig.bpid != appConfig.bpid)) {
                throw new IllegalStateException("A virtual process cannot be reassigned to another guest");
            }
            mAppConfig = appConfig;
        }
    }

    public boolean isInit() {
        return mStartup.state() == StartupGate.State.SUCCEEDED;
    }

    public Service createService(ServiceInfo serviceInfo, IBinder token) {
        if (!BActivityThread.currentActivityThread().isInit()) {
            BActivityThread.currentActivityThread().bindApplication(serviceInfo.packageName, serviceInfo.processName);
        }
        ClassLoader classLoader = BRLoadedApk.get(mBoundApplication.info).getClassLoader();
        Service service;
        try {
            service = (Service) classLoader.loadClass(serviceInfo.name).newInstance();
        } catch (ClassNotFoundException e) {
            
            if (serviceInfo.name.contains("google.android.gms") || 
                serviceInfo.name.contains("google.android.location")) {
                Slog.w(TAG, "Google Play Services class not found, skipping: " + serviceInfo.name);
                return null;
            }
            e.printStackTrace();
            Slog.e(TAG, "Unable to instantiate service " + serviceInfo.name
                    + ": " + e.toString());
            return null;
        } catch (Exception e) {
            e.printStackTrace();
            Slog.e(TAG, "Unable to instantiate service " + serviceInfo.name
                    + ": " + e.toString());
            return null;
        }

        try {
            Context context = BlackBoxCore.getContext().createPackageContext(
                    serviceInfo.packageName,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY
            );
            BRContextImpl.get(context).setOuterContext(service);
            BRService.get(service).attach(
                    context,
                    BlackBoxCore.mainThread(),
                    serviceInfo.name,
                    token,
                    mInitialApplication,
                    BRActivityManagerNative.get().getDefault()
            );
            ContextCompat.fix(context);
            service.onCreate();
            return service;
        } catch (Exception e) {
            
            if (serviceInfo.name.contains("google.android.gms") || 
                serviceInfo.name.contains("google.android.location")) {
                Slog.w(TAG, "Google Play Services service creation failed, skipping: " + serviceInfo.name);
                return null;
            }
            Slog.w(TAG, "Service creation failed, but continuing: " + serviceInfo.name + " - " + e.getMessage());
            return null;
        }
    }

    public JobService createJobService(ServiceInfo serviceInfo) {
        if (!BActivityThread.currentActivityThread().isInit()) {
            BActivityThread.currentActivityThread().bindApplication(serviceInfo.packageName, serviceInfo.processName);
        }
        ClassLoader classLoader = BRLoadedApk.get(mBoundApplication.info).getClassLoader();
        JobService service;
        try {
            service = (JobService) classLoader.loadClass(serviceInfo.name).newInstance();
        } catch (ClassNotFoundException e) {
            
            if (serviceInfo.name.contains("google.android.gms") || 
                serviceInfo.name.contains("google.android.location")) {
                Slog.w(TAG, "Google Play Services JobService class not found, skipping: " + serviceInfo.name);
                return null;
            }
            e.printStackTrace();
            Slog.e(TAG, "Unable to create JobService " + serviceInfo.name
                    + ": " + e.toString());
            return null;
        } catch (Exception e) {
            e.printStackTrace();
            Slog.e(TAG, "Unable to create JobService " + serviceInfo.name
                    + ": " + e.toString());
            return null;
        }

        try {
            Context context = BlackBoxCore.getContext().createPackageContext(
                    serviceInfo.packageName,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY
            );
            BRContextImpl.get(context).setOuterContext(service);
            BRService.get(service).attach(
                    context,
                    BlackBoxCore.mainThread(),
                    serviceInfo.name,
                    BActivityThread.currentActivityThread().getActivityThread(),
                    mInitialApplication,
                    BRActivityManagerNative.get().getDefault()
            );
            ContextCompat.fix(context);
            service.onCreate();
            service.onBind(null);
            return service;
        } catch (Exception e) {
            
            if (serviceInfo.name.contains("google.android.gms") || 
                serviceInfo.name.contains("google.android.location")) {
                Slog.w(TAG, "Google Play Services JobService creation failed, skipping: " + serviceInfo.name);
                return null;
            }
            Slog.w(TAG, "JobService creation failed, but continuing: " + serviceInfo.name + " - " + e.getMessage());
            return null;
        }
    }

    public void bindApplication(final String packageName, final String processName) {
        AppConfig config = getAppConfig();
        if (config == null || !config.packageName.equals(packageName) || !config.processName.equals(processName)) {
            throw new IllegalStateException("Bind request does not match the configured guest process");
        }
        boolean first = mStartup.request(getUserId() + ":" + packageName + ":" + processName);
        if (first) {
            // A separate watchdog also bounds startup initiated directly on the main thread.
            Thread watchdog = new Thread(() -> {
                try {
                    mStartup.await(STARTUP_TIMEOUT_MS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (StartupGate.StartupException failure) {
                    abortStartup(packageName, processName, failure);
                }
            }, "AetherBox-startup-watchdog");
            watchdog.setDaemon(true);
            watchdog.start();
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (mStartup.state() == StartupGate.State.RUNNING) {
                throw new IllegalStateException("Reentrant guest binding before Application.onCreate completed");
            }
            runBinding(packageName, processName);
            return;
        }
        if (first && !mH.post(() -> runBinding(packageName, processName))) {
            mStartup.fail(new IllegalStateException("Main looper rejected guest binding"));
        }
        try {
            mStartup.await(STARTUP_TIMEOUT_MS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            mStartup.fail(interrupted);
            abortStartup(packageName, processName, interrupted);
            throw new StartupGate.StartupException(interrupted);
        } catch (StartupGate.StartupException failure) {
            abortStartup(packageName, processName, failure);
            throw failure;
        }
    }

    private void runBinding(String packageName, String processName) {
        try {
            if (!mStartup.start()) return;
            performBindApplication(packageName, processName);
            if (!mStartup.succeed()) mStartup.throwIfFailed();
            startupStage("complete", packageName, processName);
        } catch (Throwable failure) {
            mStartup.fail(failure); // Publish the original cause and release every waiter before cleanup.
            abortStartup(packageName, processName, failure);
            throw new StartupGate.StartupException(failure);
        }
    }

    /** Kept as an entry point for integrations; all entry points share the same state machine. */
    public void handleBindApplication(String packageName, String processName) {
        bindApplication(packageName, processName);
    }

    private String startupIdentity(String packageName, String processName) {
        return "package=" + packageName + " user=" + getUserId() + " process=" + processName;
    }

    private void startupStage(String stage, String packageName, String processName) {
        mStartup.throwIfFailed();
        mStartupStage = stage;
        StartupDiagnostics.event(stage, startupIdentity(packageName, processName));
    }

    private void abortStartup(String packageName, String processName, Throwable failure) {
        if (!mStartupAborted.compareAndSet(false, true)) return;
        mBoundApplication = null;
        mInitialApplication = null;
        StartupDiagnostics.failure("bind-failed:" + mStartupStage,
                startupIdentity(packageName, processName) + " state=FAILED restart=fresh-process", failure);
        // LoadedApk, providers, native hooks and guest static initializers cannot be rolled back safely.
        // Binder death lets the server remove the failed process; never reuse this partially bound process.
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void performBindApplication(String packageName, String processName) throws Throwable {
        startupStage("hooks", packageName, processName);
        HookManager.get().checkAll();
        if (!HookManager.get().areCriticalHooksInstalled()) {
            throw new IllegalStateException("A critical virtualization hook failed verification");
        }
        CrashHandler.create();
        startupStage("package", packageName, processName);
        PackageInfo packageInfo = BlackBoxCore.getBPackageManager().getPackageInfo(packageName,
                PackageManager.GET_PROVIDERS, getUserId());
        if (packageInfo == null || packageInfo.applicationInfo == null) {
            throw new IllegalStateException("Guest package metadata is unavailable");
        }
        ApplicationInfo applicationInfo = packageInfo.applicationInfo;
        mProviders.clear();
        if (packageInfo.providers != null) mProviders.addAll(Arrays.asList(packageInfo.providers));

        startupStage("webview-storage", packageName, processName);
        WebViewCompat.prepare(getUserId(), packageName, processName);
        WebViewCompat.reportProvider();

        startupStage("context", packageName, processName);
        Object boundApplication = BRActivityThread.getWithException(BlackBoxCore.mainThread()).mBoundApplication();
        Context packageContext = BlackBoxCore.getContext().createPackageContext(packageName,
                Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
        Object loadedApk = BRContextImpl.getWithException(packageContext).mPackageInfo();
        if (boundApplication == null || loadedApk == null) {
            throw new IllegalStateException("Required framework application state is unavailable");
        }
        BRLoadedApk.getWithException(loadedApk)._set_mSecurityViolation(false);
        BRLoadedApk.getWithException(loadedApk)._set_mApplicationInfo(applicationInfo);

        int targetSdkVersion = applicationInfo.targetSdkVersion;
        if (targetSdkVersion < Build.VERSION_CODES.GINGERBREAD) {
            StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder(StrictMode.getThreadPolicy()).permitNetwork().build());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && targetSdkVersion < Build.VERSION_CODES.N) {
            StrictModeCompat.disableDeathOnFileUriExposure();
        }
        VirtualRuntime.setupRuntime(processName, applicationInfo);
        BRVMRuntime.getWithException(BRVMRuntime.getWithException().getRuntime()).setTargetSdkVersion(targetSdkVersion);
        if (BuildCompat.isS()) BRCompatibility.getWithException().setTargetSdkVersion(targetSdkVersion);

        startupStage("native-init", packageName, processName);
        NativeCore.init(Build.VERSION.SDK_INT);
        startupStage("io-redirect", packageName, processName);
        IOCore.get().enableRedirect(packageContext);

        AppBindData bindData = new AppBindData();
        bindData.appInfo = applicationInfo;
        bindData.processName = processName;
        bindData.info = loadedApk;
        bindData.providers = new ArrayList<>(mProviders);
        ActivityThreadAppBindDataContext frameworkData = BRActivityThreadAppBindData.getWithException(boundApplication);
        frameworkData._set_instrumentationName(new ComponentName(packageName, Instrumentation.class.getName()));
        frameworkData._set_appInfo(applicationInfo);
        frameworkData._set_info(loadedApk);
        frameworkData._set_processName(processName);
        frameworkData._set_providers(bindData.providers);

        startupStage("network-security", packageName, processName);
        if (BRNetworkSecurityConfigProvider.getRealClass() != null) {
            Security.removeProvider("AndroidNSSP");
            BRNetworkSecurityConfigProvider.getWithException().install(packageContext);
        }
        startupStage("application-create", packageName, processName);
        onBeforeCreateApplication(packageName, processName, packageContext);
        // The throwing reflection API retains constructor/attachBaseContext failures and their causes.
        Application application = BRLoadedApk.getWithException(loadedApk).makeApplication(false, null);
        if (application == null) throw new IllegalStateException("LoadedApk.makeApplication returned null");
        mInitialApplication = application;
        BRActivityThread.getWithException(BlackBoxCore.mainThread())._set_mInitialApplication(application);
        ContextCompat.fix((Context) BRActivityThread.getWithException(BlackBoxCore.mainThread()).getSystemContext());
        ContextCompat.fix(application);
        startupStage("providers", packageName, processName);
        installProviders(application, processName, bindData.providers);
        startupStage("application-onCreate", packageName, processName);
        onBeforeApplicationOnCreate(packageName, processName, application);
        AppInstrumentation.get().callApplicationOnCreate(application);
        onAfterApplicationOnCreate(packageName, processName, application);
        HookManager.get().checkEnv(HCallbackProxy.class);
        if (!HookManager.get().areCriticalHooksInstalled()) {
            throw new IllegalStateException("Guest initialization replaced a critical hook");
        }
        mStartup.throwIfFailed();
        mBoundApplication = bindData; // Success is published only after required initialization finishes.
    }

    public static Context createPackageContext(ApplicationInfo info) {
        try {
            return BlackBoxCore.getContext().createPackageContext(info.packageName,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    
    private void installProviders(Context context, String processName, List<ProviderInfo> providers) throws Throwable {
        long origId = Binder.clearCallingIdentity();
        try {
            for (ProviderInfo providerInfo : providers) {
                if (processName.equals(providerInfo.processName) || providerInfo.multiprocess) {
                    StartupDiagnostics.event("provider-create", "package=" + context.getPackageName()
                            + " user=" + getUserId() + " process=" + processName + " provider=" + providerInfo.name);
                    installProvider(BlackBoxCore.mainThread(), context, providerInfo, null);
                }
            }
            ContentProviderDelegate.init();
        } finally {
            Binder.restoreCallingIdentity(origId);
        }
    }

    public Object getPackageInfo() {
        return mBoundApplication.info;
    }

    public static void installProvider(Object mainThread, Context context, ProviderInfo providerInfo, Object holder) throws Throwable {
        Method installProvider = Reflector.findMethodByFirstName(mainThread.getClass(), "installProvider");
        if (installProvider == null) throw new NoSuchMethodException("ActivityThread.installProvider");
        installProvider.setAccessible(true);
        try {
            installProvider.invoke(mainThread, context, holder, providerInfo, false, true, true);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }



    @Override
    public IBinder getActivityThread() {
        return BRActivityThread.get(BlackBoxCore.mainThread()).getApplicationThread();
    }

    @Override
    public void bindApplication() {
        if (!isInit()) {
            bindApplication(getAppPackageName(), getAppProcessName());
        }
    }

    @Override
    public void stopService(Intent intent) {
        AppServiceDispatcher.get().stopService(intent);
    }

    @Override
    public void restartJobService(String selfId) throws RemoteException {

    }

    @Override
    public IBinder acquireContentProviderClient(ProviderInfo providerInfo) throws RemoteException {
        if (!isInit()) {
            bindApplication(BActivityThread.getAppConfig().packageName, BActivityThread.getAppConfig().processName);
        }
        String[] split = providerInfo.authority.split(";");
        for (String auth : split) {
            ContentProviderClient contentProviderClient = BlackBoxCore.getContext()
                    .getContentResolver().acquireContentProviderClient(auth);
            IInterface iInterface = BRContentProviderClient.get(contentProviderClient).mContentProvider();
            if (iInterface == null)
                continue;
            return iInterface.asBinder();
        }
        return null;
    }

    @Override
    public IBinder peekService(Intent intent) {
        return AppServiceDispatcher.get().peekService(intent);
    }

    @Override
    public void finishActivity(final IBinder token) {
        mH.post(() -> {
            Map<IBinder, Object> activities = BRActivityThread.get(BlackBoxCore.mainThread()).mActivities();
            if (activities.isEmpty())
                return;
            Object clientRecord = activities.get(token);
            if (clientRecord == null)
                return;
            Activity activity = getActivityByToken(token);

            while (activity.getParent() != null) {
                activity = activity.getParent();
            }

            int resultCode = BRActivity.get(activity).mResultCode();
            Intent resultData = BRActivity.get(activity).mResultData();
            ActivityManagerCompat.finishActivity(token, resultCode, resultData);
            BRActivity.get(activity)._set_mFinished(true);
        });
    }

    @Override
    public void handleNewIntent(final IBinder token, final Intent intent) {
        if (!mH.post(() -> {
            try {
                intent.setExtrasClassLoader(mInitialApplication.getClassLoader());
                Intent newIntent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1
                        ? BRReferrerIntent.getWithException()._new(intent, BlackBoxCore.getHostPkg()) : intent;
                if (newIntent == null) throw new IllegalStateException("Unable to create callback referrer intent");
                Object mainThread = BlackBoxCore.mainThread();
                Object activityRecord = BRActivityThread.getWithException(mainThread).getActivityClient(token);
                // Android 14/15 use (ActivityClientRecord,List), unlike the old Binder contract.
                NewIntentDispatcher.deliver(mainThread, IBinder.class, token,
                        activityRecord, Collections.singletonList(newIntent));
                StartupDiagnostics.event("new_intent_delivered", "package=" + getAppPackageName()
                        + " user=" + getUserId() + " process=" + getAppProcessName());
            } catch (Throwable failure) {
                StartupDiagnostics.failure("new_intent_failed", "package=" + getAppPackageName()
                        + " user=" + getUserId() + " process=" + getAppProcessName(), failure);
                throw new IllegalStateException("Unable to deliver guest activity callback", failure);
            }
        })) {
            throw new IllegalStateException("Main thread rejected guest callback delivery");
        }
    }

    @Override
    public void scheduleReceiver(ReceiverData data) throws RemoteException {
        if (!isInit()) {
            bindApplication();
        }
        mH.post(() -> {
            BroadcastReceiver mReceiver = null;
            Intent intent = data.intent;
            ActivityInfo activityInfo = data.activityInfo;
            BroadcastReceiver.PendingResult pendingResult = data.data.build();

            try {
                Context baseContext = mInitialApplication.getBaseContext();
                ClassLoader classLoader = baseContext.getClassLoader();
                intent.setExtrasClassLoader(classLoader);

                mReceiver = (BroadcastReceiver) classLoader.loadClass(activityInfo.name).newInstance();
                BRBroadcastReceiver.get(mReceiver).setPendingResult(pendingResult);
                mReceiver.onReceive(baseContext, intent);
                BroadcastReceiver.PendingResult finish = BRBroadcastReceiver.get(mReceiver).getPendingResult();
                if (finish != null) {
                    finish.finish();
                }
                BlackBoxCore.getBActivityManager().finishBroadcast(data.data);
            } catch (Throwable throwable) {
                throwable.printStackTrace();
                Slog.e(TAG,
                        "Error receiving broadcast " + intent
                                + " in " + mReceiver);
            }
        });
    }

    public static Activity getActivityByToken(IBinder token) {
        Map<IBinder, Object> iBinderObjectMap =
                BRActivityThread.get(BlackBoxCore.mainThread()).mActivities();
        return BRActivityThreadActivityClientRecord.get(iBinderObjectMap.get(token)).activity();
    }

    private void onBeforeCreateApplication(String packageName, String processName, Context context) {
        for (AppLifecycleCallback appLifecycleCallback : BlackBoxCore.get().getAppLifecycleCallbacks()) {
            appLifecycleCallback.beforeCreateApplication(packageName, processName, context, BActivityThread.getUserId());
        }
    }

    private void onBeforeApplicationOnCreate(String packageName, String processName, Application application) {
        for (AppLifecycleCallback appLifecycleCallback : BlackBoxCore.get().getAppLifecycleCallbacks()) {
            appLifecycleCallback.beforeApplicationOnCreate(packageName, processName, application, BActivityThread.getUserId());
        }
    }

    private void onAfterApplicationOnCreate(String packageName, String processName, Application application) {
        for (AppLifecycleCallback appLifecycleCallback : BlackBoxCore.get().getAppLifecycleCallbacks()) {
            appLifecycleCallback.afterApplicationOnCreate(packageName, processName, application, BActivityThread.getUserId());
        }
    }

    
    public static void ensureActivityContext(Activity activity) {
        if (activity == null) {
            return;
        }
        
        try {
            
            Context currentContext = activity.getBaseContext();
            if (currentContext != null) {
                Slog.d(TAG, "Activity already has context: " + activity.getClass().getName());
                return;
            }
            
            Slog.w(TAG, "Activity has null context, ensuring valid context: " + activity.getClass().getName());
            
            
            Context validContext = null;
            try {
                validContext = getApplication();
                if (validContext == null) {
                    validContext = BlackBoxCore.getContext();
                }
            } catch (Exception e) {
                Slog.w(TAG, "Could not get application context: " + e.getMessage());
                validContext = BlackBoxCore.getContext();
            }
            
            if (validContext != null) {
                
                try {
                    Context packageContext = validContext.createPackageContext(
                        activity.getPackageName(),
                        Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY
                    );
                    
                    
                    java.lang.reflect.Method attachBaseContext = Activity.class.getDeclaredMethod("attachBaseContext", Context.class);
                    attachBaseContext.setAccessible(true);
                    attachBaseContext.invoke(activity, packageContext);
                    Slog.d(TAG, "Successfully attached package context to activity: " + activity.getClass().getName());
                } catch (Exception e) {
                    Slog.w(TAG, "Could not attach base context to activity: " + e.getMessage());
                }
            }
        } catch (Exception e) {
            Slog.e(TAG, "Error ensuring activity context: " + e.getMessage());
        }
    }

    
    public static void hookActivityThread() {
        try {
            
            Object activityThread = BlackBoxCore.mainThread();
            if (activityThread != null) {
                
                Instrumentation instrumentation = BRActivityThread.get(activityThread).mInstrumentation();
                if (instrumentation != null) {
                    Slog.d(TAG, "Found ActivityThread instrumentation, ensuring it's our AppInstrumentation");
                    
                    
                    if (!(instrumentation instanceof AppInstrumentation)) {
                        Slog.w(TAG, "ActivityThread instrumentation is not our AppInstrumentation, attempting to replace");
                        
                        
                        try {
                            AppInstrumentation appInstrumentation = AppInstrumentation.get();
                            appInstrumentation.injectHook();
                            Slog.d(TAG, "Successfully replaced ActivityThread instrumentation with AppInstrumentation");
                        } catch (Exception e) {
                            Slog.w(TAG, "Could not replace ActivityThread instrumentation: " + e.getMessage());
                        }
                    } else {
                        Slog.d(TAG, "ActivityThread instrumentation is already our AppInstrumentation");
                    }
                } else {
                    Slog.w(TAG, "ActivityThread instrumentation is null");
                }
            } else {
                Slog.w(TAG, "ActivityThread is null");
            }
        } catch (Exception e) {
            Slog.e(TAG, "Error hooking ActivityThread: " + e.getMessage());
        }
    }

    
    public static class AppBindData {
        String processName;
        ApplicationInfo appInfo;
        List<ProviderInfo> providers;
        Object info;
    }
}
