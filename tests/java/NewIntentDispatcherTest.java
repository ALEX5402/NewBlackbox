import java.util.Collections;
import java.util.List;
import top.niunaijun.blackbox.utils.compat.NewIntentDispatcher;

public final class NewIntentDispatcherTest {
    static final class Token { }
    static final class Record { }
    static final class Modern {
        Record received; List<?> intents;
        public void handleNewIntent(Record record, List<?> value) { received = record; intents = value; }
    }
    static final class Q {
        Token received;
        public void handleNewIntent(Token token, List<?> value) { received = token; }
    }
    static final class Legacy {
        boolean called;
        public void performNewIntents(Token token, List<?> value, boolean andPause) { called = andPause; }
    }
    static final class Old {
        boolean called;
        public void performNewIntents(Token token, List<?> value) { called = true; }
    }
    static final RuntimeException original = new IllegalStateException("guest onNewIntent failure");
    static final class Broken {
        public void handleNewIntent(Record record, List<?> value) { throw original; }
        public void performNewIntents(Token token, List<?> value) { throw new AssertionError("must not fall back after guest failure"); }
    }
    public static void main(String[] args) throws Exception {
        Token token = new Token(); Record record = new Record(); List<String> intents = Collections.singletonList("callback");
        Modern modern = new Modern(); NewIntentDispatcher.deliver(modern, Token.class, token, record, intents);
        check(modern.received == record && modern.intents == intents, "modern contract takes actual activity record");
        Q q = new Q(); NewIntentDispatcher.deliver(q, Token.class, token, record, intents); check(q.received == token, "Q token contract");
        Legacy legacy = new Legacy(); NewIntentDispatcher.deliver(legacy, Token.class, token, record, intents); check(legacy.called, "NMR1 legacy contract");
        Old old = new Old(); NewIntentDispatcher.deliver(old, Token.class, token, record, intents); check(old.called, "old legacy contract");
        try { NewIntentDispatcher.deliver(new Modern(), Token.class, token, null, intents); throw new AssertionError("missing record silently accepted"); }
        catch (NoSuchMethodException expected) { }
        try { NewIntentDispatcher.deliver(new Object(), Token.class, token, record, intents); throw new AssertionError("unknown contract silently accepted"); }
        catch (NoSuchMethodException expected) { }
        try { NewIntentDispatcher.deliver(new Broken(), Token.class, token, record, intents); throw new AssertionError("guest exception swallowed"); }
        catch (RuntimeException failure) { check(failure == original, "original guest failure preserved"); }
        System.out.println("New-intent dispatch regression tests passed (7 cases)");
    }
    static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
