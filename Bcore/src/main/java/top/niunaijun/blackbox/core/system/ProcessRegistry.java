package top.niunaijun.blackbox.core.system;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Process identity and slot reservations. All access is guarded by the service's process lock. */
final class ProcessRegistry<T> {
    private final Map<Integer, Map<String, T>> byUid = new HashMap<>();
    private final IdentityHashMap<T, Entry> entries = new IdentityHashMap<>();

    T get(int virtualUid, String processName) {
        Map<String, T> processes = byUid.get(virtualUid);
        return processes == null ? null : processes.get(processName);
    }

    boolean contains(T record) {
        return entries.containsKey(record);
    }

    boolean isSlotReserved(int slot) {
        for (Entry entry : entries.values()) {
            if (entry.slot == slot) return true;
        }
        return false;
    }

    int firstAvailableSlot(int slotCount, Set<Integer> observedSlots) {
        for (int slot = 0; slot < slotCount; slot++) {
            if (!isSlotReserved(slot) && !observedSlots.contains(slot)) return slot;
        }
        return -1;
    }

    void reserve(int virtualUid, String processName, int slot, T record) {
        if (slot < 0 || isSlotReserved(slot) || get(virtualUid, processName) != null
                || entries.containsKey(record)) {
            throw new IllegalStateException("Process identity or slot already reserved");
        }
        Map<String, T> processes = byUid.get(virtualUid);
        if (processes == null) {
            processes = new HashMap<>();
            byUid.put(virtualUid, processes);
        }
        processes.put(processName, record);
        entries.put(record, new Entry(virtualUid, processName, slot));
    }

    /** Identity comparison prevents a delayed death callback from removing a replacement. */
    boolean release(T record) {
        Entry entry = entries.remove(record);
        if (entry == null) return false;
        Map<String, T> processes = byUid.get(entry.virtualUid);
        if (processes != null && processes.get(entry.processName) == record) {
            processes.remove(entry.processName);
            if (processes.isEmpty()) byUid.remove(entry.virtualUid);
        }
        return true;
    }

    List<T> forUid(int virtualUid) {
        Map<String, T> processes = byUid.get(virtualUid);
        return processes == null ? new ArrayList<>() : new ArrayList<>(processes.values());
    }

    List<T> snapshot() {
        return new ArrayList<>(entries.keySet());
    }

    private static final class Entry {
        final int virtualUid;
        final String processName;
        final int slot;

        Entry(int virtualUid, String processName, int slot) {
            this.virtualUid = virtualUid;
            this.processName = processName;
            this.slot = slot;
        }
    }
}
