package com.example.api.util;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Thread-safe bounded LRU tracker that invokes an eviction callback when capacity is exceeded.
 */
public class LruKeyTracker {

    private final Map<String, Boolean> lruMap;
    private final Consumer<String> onEvict;

    public LruKeyTracker(int maxEntries, Consumer<String> onEvict) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive");
        }
        this.onEvict = onEvict;
        this.lruMap = new LinkedHashMap<>(16, 0.75f, true);
        this.maxEntries = maxEntries;
    }

    private final int maxEntries;

    public synchronized void recordAccess(String key) {
        lruMap.put(key, Boolean.TRUE);
        if (lruMap.size() > maxEntries) {
            String eldestKey = lruMap.keySet().iterator().next();
            lruMap.remove(eldestKey);
            if (onEvict != null) {
                onEvict.accept(eldestKey);
            }
        }
    }

    public synchronized int size() {
        return lruMap.size();
    }
}
