import java.util.Arrays;
import java.util.Collections;
import top.niunaijun.blackbox.utils.PendingIntentIdentity;
import top.niunaijun.blackbox.utils.compat.WebViewIdentity;

/** Plain JVM regression tests: no Android stub defaults can hide failures. */
public final class WebViewAndPendingIdentityTest {
    public static void main(String[] args) {
        String initial = WebViewIdentity.suffix(0, "sample.guest", "sample.guest");
        check(initial.equals("0:sample.guest:sample.guest"), "preserve existing storage suffix");
        check(initial.equals(WebViewIdentity.suffix(0, "sample.guest", "sample.guest")), "relaunch persists storage");
        check(!initial.equals(WebViewIdentity.suffix(2, "sample.guest", "sample.guest")), "isolate nonzero user");
        check(!initial.equals(WebViewIdentity.suffix(0, "other.guest", "other.guest")), "isolate guests");
        check(!initial.equals(WebViewIdentity.suffix(0, "sample.guest", "sample.guest:remote")), "isolate guest processes");
        rejects(() -> WebViewIdentity.suffix(-1, "guest", "guest"));
        rejects(() -> WebViewIdentity.suffix(0, "guest", "../bad"));
        rejects(() -> WebViewIdentity.suffix(0, null, "guest"));
        String[] filter = {"VIEW", "example://callback?state=secret", null, "guest", "guest/Callback", null};
        String key = PendingIntentIdentity.key(0, "guest", Arrays.asList("BROWSABLE", "DEFAULT"), filter);
        check(key.length() == 64 && !key.contains("secret"), "opaque routing key");
        check(key.equals(PendingIntentIdentity.key(0, "guest", Arrays.asList("DEFAULT", "BROWSABLE"), filter)), "category ordering irrelevant");
        check(!key.equals(PendingIntentIdentity.key(2, "guest", Arrays.asList("DEFAULT", "BROWSABLE"), filter)), "pending intent users isolated");
        check(!key.equals(PendingIntentIdentity.key(0, "other", Arrays.asList("DEFAULT", "BROWSABLE"), filter)), "pending intent creators isolated");
        check(!key.equals(PendingIntentIdentity.key(0, "guest", Collections.singleton("DEFAULT"), filter)), "categories preserve filter identity");
        String[] changed = filter.clone(); changed[4] = "guest/OtherActivity";
        check(!key.equals(PendingIntentIdentity.key(0, "guest", Arrays.asList("DEFAULT", "BROWSABLE"), changed)), "targets do not collide");
        changed = filter.clone(); changed[1] = "example://callback?state=other";
        check(!key.equals(PendingIntentIdentity.key(0, "guest", Arrays.asList("DEFAULT", "BROWSABLE"), changed)), "callback states do not collide");
        check(!PendingIntentIdentity.key(0, "guest", null, "a:b", "c").equals(PendingIntentIdentity.key(0, "guest", null, "a", "b:c")), "delimiter ambiguity rejected");
        check(!PendingIntentIdentity.key(0, "guest", null, (String) null).equals(PendingIntentIdentity.key(0, "guest", null, "")), "null and empty differ");
        System.out.println("WebView and PendingIntent identity regression tests passed (17 checks)");
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static void rejects(Runnable action) { try { action.run(); throw new AssertionError("expected invalid identity rejection"); } catch (IllegalArgumentException expected) { } }
}
