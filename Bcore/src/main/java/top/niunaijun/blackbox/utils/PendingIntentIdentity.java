package top.niunaijun.blackbox.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.TreeSet;

/** Stable, non-secret routing key with the same relevant distinctions as Intent.filterEquals. */
public final class PendingIntentIdentity {
    private PendingIntentIdentity() { }

    public static String key(int userId, String creator, Collection<String> categories, String... fields) {
        StringBuilder canonical = new StringBuilder();
        append(canonical, Integer.toString(userId));
        append(canonical, creator);
        for (String field : fields) append(canonical, field);
        if (categories != null) {
            for (String category : new TreeSet<>(categories)) append(canonical, category);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder();
            for (byte value : digest) key.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
            return key.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static void append(StringBuilder result, String value) {
        result.append(value == null ? -1 : value.length()).append(':');
        if (value != null) result.append(value);
    }
}
