package top.niunaijun.blackbox.fake.hook;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClassInvocationStubTest {
    public interface Service { String value(); void fail(); }
    private final IllegalStateException original = new IllegalStateException("original failure");
    public class RealService implements Service {
        public String value() { return "real"; }
        public void fail() { throw original; }
    }
    private static class Hook extends ClassInvocationStub {
        Object target;
        Hook(Object target) { this.target = target; }
        protected Object getWho() { return target; }
        protected void inject(Object base, Object proxy) { target = proxy; }
        public boolean isBadEnv() { return target != getProxyInvocation(); }
    }
    @Test public void missingTargetCannotReportInstalled() {
        Hook hook = new Hook(null); hook.injectHook();
        assertFalse(hook.hasInjectionTarget()); assertFalse(hook.isInjectionComplete());
    }
    @Test public void proxyKeepsBaseAndOriginalExceptionAcrossReinjection() {
        Hook hook = new Hook(new RealService()); hook.injectHook(); Object first = hook.target;
        assertTrue(hook.isInjectionComplete()); assertEquals("real", ((Service)first).value());
        hook.injectHook(); assertSame(first, hook.target);
        try { ((Service)hook.target).fail(); fail(); } catch(IllegalStateException error) { assertSame(original,error); }
        hook.target = new RealService(); assertTrue(hook.isBadEnv()); hook.injectHook();
        assertFalse(hook.isBadEnv()); assertEquals("real", ((Service)hook.target).value());
    }
    @Test public void nonInterfaceTargetFailsExplicitly() {
        Hook hook = new Hook(new Object());
        try { hook.injectHook(); fail(); } catch(IllegalStateException expected) { assertFalse(hook.isInjectionComplete()); }
    }
}
