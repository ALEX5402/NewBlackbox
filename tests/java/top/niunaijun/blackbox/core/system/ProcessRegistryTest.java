package top.niunaijun.blackbox.core.system;
import java.util.*;
public final class ProcessRegistryTest {
 public static void main(String[] args) throws Exception {
  ProcessRegistry<Object> registry=new ProcessRegistry<>(); Object user0=new Object(), user1=new Object();
  registry.reserve(10001,"guest",0,user0); registry.reserve(110001,"guest",1,user1);
  check(registry.get(10001,"guest")==user0 && registry.get(110001,"guest")==user1);
  check(registry.firstAvailableSlot(4,Collections.singleton(2))==3);
  try { registry.reserve(210001,"guest",1,new Object()); throw new AssertionError(); } catch(IllegalStateException expected) { }
  check(registry.release(user1)); check(registry.get(10001,"guest")==user0); check(registry.get(110001,"guest")==null);
  Object replacement=new Object();registry.reserve(110001,"guest",1,replacement);
  check(!registry.release(user1)); check(registry.get(110001,"guest")==replacement);
  check(registry.forUid(110001).size()==1);registry.forUid(110001).clear();check(registry.contains(replacement));
  ProcessInitialization failed=new ProcessInitialization(); Throwable original=new IllegalStateException("attach");
  failed.fail(original); check(!failed.await(10)); check(!failed.ready());check(failed.failure()==original);
  ProcessInitialization timeout=new ProcessInitialization();check(!timeout.await(10));timeout.fail(original);check(!timeout.ready());
  ProcessInitialization ready=new ProcessInitialization();check(ready.ready());check(ready.await(10));ready.fail(original);check(!ready.isReady());
  System.out.println("PASS ProcessRegistry: nonzero users, death, replacement, slots, failed/late attachment");
 }
 private static void check(boolean value) { if(!value) throw new AssertionError(); }
}
