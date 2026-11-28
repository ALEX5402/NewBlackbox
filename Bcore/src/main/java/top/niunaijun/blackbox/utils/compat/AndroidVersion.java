package top.niunaijun.blackbox.utils.compat;

/** Release/API boundaries, kept independent of Android for regression testing. */
public final class AndroidVersion {
    private AndroidVersion() {}

    public static boolean isAtLeast(int sdk, int previewSdk, int releaseSdk) {
        return sdk >= releaseSdk || (sdk == releaseSdk - 1 && previewSdk > 0);
    }
}
