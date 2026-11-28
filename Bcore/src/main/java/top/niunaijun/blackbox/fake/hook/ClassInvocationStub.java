package top.niunaijun.blackbox.fake.hook;

import android.text.TextUtils;
import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import top.niunaijun.blackbox.utils.MethodParameterUtils;


public abstract class ClassInvocationStub implements InvocationHandler, IInjectHook {
    public static final String TAG = ClassInvocationStub.class.getSimpleName();

    private final Map<String, MethodHook> mMethodHookMap = new HashMap<>();
    private Object mBase;
    private Object mProxyInvocation;
    private boolean onlyProxy;
    private boolean mInjectionComplete;

    protected abstract Object getWho();

    protected abstract void inject(Object baseInvocation, Object proxyInvocation);

    protected void onBindMethod() {

    }

    protected Object getProxyInvocation() {
        return mProxyInvocation;
    }

    protected Object getBase() {
        return mBase;
    }

    protected void onlyProxy(boolean o) {
        onlyProxy = o;
    }

    public final boolean hasInjectionTarget() {
        return mBase != null && mProxyInvocation != null;
    }

    public final boolean isInjectionComplete() {
        return mInjectionComplete;
    }

    @Override
    public synchronized void injectHook() {
        if (mInjectionComplete && !isBadEnv()) return;
        mInjectionComplete = false;
        Object target = getWho();
        if (target == mProxyInvocation) target = mBase;
        if (target == null) {
            mBase = null;
            mProxyInvocation = null;
            return; // HookManager records SKIPPED_NO_TARGET, never installed.
        }
        mBase = target;
        Class<?>[] interfaces = MethodParameterUtils.getAllInterface(mBase.getClass());
        if (interfaces.length == 0) throw new IllegalStateException("Injection target implements no proxy interfaces");
        mProxyInvocation = Proxy.newProxyInstance(mBase.getClass().getClassLoader(), interfaces, this);
        mMethodHookMap.clear();
        onBindMethod();
        for (Class<?> declaredClass : getClass().getDeclaredClasses()) initAnnotation(declaredClass);
        ScanClass scanClass = getClass().getAnnotation(ScanClass.class);
        if (scanClass != null) {
            for (Class<?> aClass : scanClass.value()) {
                for (Class<?> declaredClass : aClass.getDeclaredClasses()) initAnnotation(declaredClass);
            }
        }
        // Do not expose a partially configured proxy to other threads.
        if (!onlyProxy) inject(mBase, mProxyInvocation);
        mInjectionComplete = true;
    }

    protected void initAnnotation(Class<?> clazz) {
        ProxyMethod proxyMethod = clazz.getAnnotation(ProxyMethod.class);
        if (proxyMethod != null) {
            final String name = proxyMethod.value();
            if (!TextUtils.isEmpty(name)) {
                try {
                    addMethodHook(name, (MethodHook) clazz.newInstance());
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Cannot create hook " + clazz.getName(), failure);
                }
            }
        }
        ProxyMethods proxyMethods = clazz.getAnnotation(ProxyMethods.class);
        if (proxyMethods != null) {
            String[] value = proxyMethods.value();
            for (String name : value) {
                try {
                    addMethodHook(name, (MethodHook) clazz.newInstance());
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Cannot create hook " + clazz.getName(), failure);
                }
            }
        }
    }

    protected void addMethodHook(MethodHook methodHook) {
        mMethodHookMap.put(methodHook.getMethodName(), methodHook);
    }

    protected void addMethodHook(String name, MethodHook methodHook) {
        mMethodHookMap.put(name, methodHook);
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {











        MethodHook methodHook = mMethodHookMap.get(method.getName());
        if (methodHook == null || !methodHook.isEnable()) {
            try {
                return method.invoke(mBase, args);
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            }
        }

        Object result = methodHook.beforeHook(mBase, method, args);
        if (result != null) {
            return result;
        }
        result = methodHook.hook(mBase, method, args);
        result = methodHook.afterHook(result);
        return result;
    }
}
