package top.niunaijun.blackbox.utils;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import top.niunaijun.blackbox.app.configuration.ClientConfiguration;
import static org.junit.Assert.*;

public class CrashPolicyTest {
    @Test public void webViewAndContextFailuresReachOriginalHandler() throws Exception {
        Thread.UncaughtExceptionHandler saved = Thread.getDefaultUncaughtExceptionHandler();
        AtomicReference<Throwable> observed = new AtomicReference<>();
        AtomicReference<Thread> observedThread = new AtomicReference<>();
        try {
            Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
                observed.set(error); observedThread.set(thread);
            });
            Method install = SimpleCrashFix.class.getDeclaredMethod("installGlobalExceptionHandler");
            install.setAccessible(true);
            install.invoke(null);
            Throwable original = new IllegalStateException("WebView Context data directory failure");
            Thread.getDefaultUncaughtExceptionHandler().uncaughtException(Thread.currentThread(), original);
            assertSame(original, observed.get());
            assertSame(Thread.currentThread(), observedThread.get());
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(saved);
        }
    }

    @Test public void defaultConfigurationHasNoExternalLogDestination() {
        ClientConfiguration configuration = new ClientConfiguration() {
            @Override public String getHostPackageName() { return "test.host"; }
        };
        assertNull(configuration.getLogSenderChatId());
    }
}
