package io.github.novaes7be.leaktrace.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class WeakIdentityMapTest {

    @Test
    void comparesKeysByIdentityNotEquality() {
        WeakIdentityMap<String> map = new WeakIdentityMap<>();
        String first = new String("mesmo-conteudo");
        String second = new String("mesmo-conteudo");

        map.put(first, "a");

        assertEquals("a", map.get(first));
        assertNull(map.get(second));
        assertNull(map.get(null));
    }

    @Test
    void putReplacesAndRemoveDeletes() {
        WeakIdentityMap<String> map = new WeakIdentityMap<>();
        Object key = new Object();

        assertNull(map.put(key, "a"));
        assertEquals("a", map.put(key, "b"));
        assertEquals(1, map.size());
        assertEquals("b", map.remove(key));
        assertEquals(0, map.size());
        assertNull(map.remove(null));
    }

    @Test
    void entryDisappearsAfterKeyIsCollected() throws InterruptedException {
        WeakIdentityMap<String> map = new WeakIdentityMap<>();
        Object keep = new Object();
        map.put(keep, "fica");
        map.put(new Object(), "some");

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (map.size() > 1 && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(20);
        }

        assertEquals(1, map.size());
        assertEquals("fica", map.get(keep));
    }

    @Test
    void isSafeUnderConcurrentAccess() throws Exception {
        WeakIdentityMap<Integer> map = new WeakIdentityMap<>();
        int threads = 8;
        int perThread = 2_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<List<Object>>> results = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            results.add(pool.submit(() -> {
                start.await();
                List<Object> keys = new ArrayList<>();
                for (int i = 0; i < perThread; i++) {
                    Object key = new Object();
                    keys.add(key);
                    map.put(key, i);
                    assertEquals(i, map.get(key));
                }
                return keys;
            }));
        }
        start.countDown();
        List<Object> all = new ArrayList<>();
        for (Future<List<Object>> result : results) {
            all.addAll(result.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertEquals(threads * perThread, map.size());
        assertTrue(all.stream().allMatch(key -> map.get(key) != null));
    }
}
