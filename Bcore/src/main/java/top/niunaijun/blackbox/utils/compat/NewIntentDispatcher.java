package top.niunaijun.blackbox.utils.compat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

/** Exact ActivityThread contracts: Android 14/15 take an ActivityClientRecord, not a Binder. */
public final class NewIntentDispatcher {
    private NewIntentDispatcher() { }

    public static void deliver(Object thread, Class<?> tokenType, Object token,
                               Object activityRecord, List<?> intents) throws ReflectiveOperationException {
        Class<?> type = thread.getClass();
        Method method = activityRecord == null ? null
                : find(type, "handleNewIntent", activityRecord.getClass(), List.class);
        if (method != null) {
            invoke(method, thread, activityRecord, intents);
            return;
        }
        method = find(type, "handleNewIntent", tokenType, List.class);
        if (method != null) {
            invoke(method, thread, token, intents);
            return;
        }
        method = find(type, "performNewIntents", tokenType, List.class, boolean.class);
        if (method != null) {
            invoke(method, thread, token, intents, true);
            return;
        }
        method = find(type, "performNewIntents", tokenType, List.class);
        if (method != null) {
            invoke(method, thread, token, intents);
            return;
        }
        throw new NoSuchMethodException("No compatible ActivityThread new-intent contract or activity record");
    }

    private static Method find(Class<?> type, String name, Class<?>... parameters) {
        try { return type.getDeclaredMethod(name, parameters); }
        catch (NoSuchMethodException absent) { return null; }
    }

    private static void invoke(Method method, Object receiver, Object... args) throws ReflectiveOperationException {
        method.setAccessible(true);
        try { method.invoke(receiver, args); }
        catch (InvocationTargetException wrapped) {
            Throwable cause = wrapped.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw wrapped;
        }
    }
}
