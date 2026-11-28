package top.niunaijun.blackbox.utils.compat;

/** Stable storage identity; deliberately excludes the OS PID and recyclable process slot. */
public final class WebViewIdentity {
    private WebViewIdentity() { }

    public static String suffix(int userId, String packageName, String processName) {
        if (userId < 0 || packageName == null || packageName.isEmpty()
                || processName == null || processName.isEmpty()
                || packageName.indexOf('/') >= 0 || processName.indexOf('/') >= 0) {
            throw new IllegalArgumentException("Invalid WebView storage identity");
        }
        return userId + ":" + packageName + ":" + processName;
    }
}
