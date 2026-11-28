package top.niunaijun.blackbox.app;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class StartupGateTest {
 public static void main(String[] args) throws Exception {
  StartupGate gate=new StartupGate();
  check(gate.request("0:guest:main")); check(!gate.request("0:guest:main")); check(gate.start());
  AtomicInteger released=new AtomicInteger(); CountDownLatch waiting=new CountDownLatch(4);
  Thread[] threads=new Thread[4]; Throwable original=new IllegalStateException("original");
  for(int i=0;i<threads.length;i++) { threads[i]=new Thread(()-> { waiting.countDown(); try { gate.await(2000); throw new AssertionError(); } catch(StartupGate.StartupException ex) { if(ex.getCause()==original) released.incrementAndGet(); } catch(InterruptedException ex) { throw new AssertionError(ex); }}); threads[i].start(); }
  check(waiting.await(1,TimeUnit.SECONDS)); check(gate.fail(original));
  for(Thread thread:threads) { thread.join(3000); check(!thread.isAlive()); }
  check(released.get()==4); check(!gate.succeed());
  try { gate.request("0:guest:main"); throw new AssertionError(); } catch(StartupGate.StartupException expected) { check(expected.getCause()==original); }
  StartupGate timeout=new StartupGate(); timeout.request("1:guest:main"); timeout.start();
  try { timeout.await(20); throw new AssertionError(); } catch(StartupGate.StartupException expected) { check(expected.getCause() instanceof TimeoutException); }
  check(!timeout.succeed());
  StartupGate fresh=new StartupGate(); fresh.request("1:guest:main"); fresh.start(); check(fresh.succeed()); fresh.await(20); check(!fresh.fail(original));
  try { fresh.request("0:guest:main"); throw new AssertionError(); } catch(IllegalStateException expected) { }
  System.out.println("PASS StartupGate: waiter release, cause, timeout, terminal failure, fresh process, user identity");
 }
 private static void check(boolean value) { if(!value) throw new AssertionError(); }
}
