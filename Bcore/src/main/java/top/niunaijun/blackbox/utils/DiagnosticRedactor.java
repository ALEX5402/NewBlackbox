package top.niunaijun.blackbox.utils;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.regex.Pattern;

/** Conservative logging boundary. The original throwable is retained by the caller, not serialized. */
public final class DiagnosticRedactor {
    private static final Pattern URL = Pattern.compile("(?i)\\b[a-z][a-z0-9+.-]*://[^\\s<>]+ ".trim());
    private static final Pattern SECRET = Pattern.compile(
            "(?i)(authorization|cookie|set-cookie|password|passwd|access_token|refresh_token|id_token|token|code|state|secret)\\s*[:=]\\s*[^\\r\\n]*");

    private DiagnosticRedactor() { }

    public static String redact(String text) {
        if (text == null) return "";
        String safe = URL.matcher(text).replaceAll("[redacted-url]");
        return SECRET.matcher(safe).replaceAll("$1=[redacted]").replace('\r', ' ').replace('\n', ' ');
    }

    /** Exception messages may contain arbitrary credentials, response bodies or full authentication URLs. */
    public static String describe(Throwable throwable) {
        StringBuilder result = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        append(result, throwable, "", seen, 0);
        return result.toString();
    }

    private static void append(StringBuilder result, Throwable error, String prefix, Set<Throwable> seen, int depth) {
        if (error == null || !seen.add(error) || depth > 16) return;
        result.append(prefix).append(error.getClass().getName()).append(" [message omitted]\n");
        StackTraceElement[] frames = error.getStackTrace();
        for (int i = 0; i < Math.min(frames.length, 48); i++) {
            result.append("  at ").append(redact(frames[i].toString())).append('\n');
        }
        for (Throwable suppressed : error.getSuppressed()) append(result, suppressed, "Suppressed: ", seen, depth + 1);
        append(result, error.getCause(), "Caused by: ", seen, depth + 1);
    }
}
