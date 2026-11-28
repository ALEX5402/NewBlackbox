package top.niunaijun.blackbox.utils.compat;

import android.content.pm.PackageInfo;
import android.os.Build;
import android.webkit.WebView;

import top.niunaijun.blackbox.utils.StartupDiagnostics;

/** Supported, process-wide WebView setup. This is not a constructor or provider hook. */
public final class WebViewCompat {
    private static String preparedSuffix;

    private WebViewCompat() { }

    public static synchronized void prepare(int userId, String packageName, String processName) {
        // Keep the existing identity: changing it strands cookies and login storage.
        String suffix = WebViewIdentity.suffix(userId, packageName, processName);
        if (suffix.equals(preparedSuffix)) return;
        if (preparedSuffix != null) {
            throw new IllegalStateException("A process cannot change WebView storage identity");
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Must precede guest class loading, Application.attachBaseContext, and providers.
            // A late call fails startup; sharing another guest's storage is not a fallback.
            WebView.setDataDirectorySuffix(suffix);
            preparedSuffix = suffix;
            StartupDiagnostics.event("webview_storage", "configured user=" + userId
                    + " package=" + packageName + " process=" + processName);
        } else {
            StartupDiagnostics.event("webview_storage", "API<28: suffix isolation unavailable");
        }
    }

    public static void reportProvider() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            PackageInfo provider = WebView.getCurrentWebViewPackage();
            StartupDiagnostics.event("webview_provider", provider == null ? "unavailable"
                    : provider.packageName + " version=" + provider.versionName);
        } catch (RuntimeException error) {
            // Query failure is diagnostic; actual WebView creation retains the real exception.
            StartupDiagnostics.failure("webview_provider_query", "system-selected provider", error);
        }
    }
}
