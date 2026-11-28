package top.niunaijun.blackbox.utils;
import top.niunaijun.blackbox.utils.compat.*;
import java.util.*;
public final class DiagnosticTest {
 public static void main(String[] args) {
  check(!AndroidVersion.isAtLeast(32,0,33));check(AndroidVersion.isAtLeast(33,0,33));
  check(!AndroidVersion.isAtLeast(33,0,34));check(AndroidVersion.isAtLeast(34,0,34));
  check(AndroidVersion.isAtLeast(33,2,34));check(!AndroidVersion.isAtLeast(32,2,34));
  String suffix=WebViewIdentity.suffix(0,"guest","guest:remote");check(suffix.equals(WebViewIdentity.suffix(0,"guest","guest:remote")));
  check(!suffix.equals(WebViewIdentity.suffix(1,"guest","guest:remote")));check(!suffix.equals(WebViewIdentity.suffix(0,"guest","guest")));
  try { WebViewIdentity.suffix(0,"guest","../bad");throw new AssertionError(); } catch(IllegalArgumentException expected) { }
  String key=PendingIntentIdentity.key(0,"guest",Arrays.asList("b","a"),"VIEW","https://secret/token");
  check(key.equals(PendingIntentIdentity.key(0,"guest",Arrays.asList("a","b"),"VIEW","https://secret/token")));
  check(!key.equals(PendingIntentIdentity.key(1,"guest",Arrays.asList("b","a"),"VIEW","https://secret/token")));
  check(!key.equals(PendingIntentIdentity.key(0,"guest",Arrays.asList("b","a"),"VIEW","https://different/token")));check(!key.contains("secret"));
  String safe=DiagnosticRedactor.redact("open https://name:password@host/path?code=secret token=opaque cookie=session");
  check(!safe.contains("opaque")&&!safe.contains("session")&&!safe.contains("secret")&&!safe.contains("password@"));
  Throwable cause=new IllegalArgumentException("opaque-password");Throwable outer=new RuntimeException("https://host/?code=secret",cause);
  outer.addSuppressed(new IllegalStateException("cookie=secret"));String report=DiagnosticRedactor.describe(outer);
  check(report.contains("Caused by: java.lang.IllegalArgumentException"));check(report.contains("Suppressed:"));check(!report.contains("secret")&&!report.contains("opaque-password"));
  check(outer.getCause()==cause);
  System.out.println("PASS diagnostics, storage and callback identities, Android API boundaries");
 }
 private static void check(boolean value) { if(!value) throw new AssertionError(); }
}
