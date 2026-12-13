package com.artillexstudios.axplayerwarps.compat;

import com.artillexstudios.axplayerwarps.utils.SnapshotArrayList;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SnapshotArrayListTest {
    @Test
    void readsArraysAndEqualitySeeTheSameContentsAsLegacyArrayLists() {
        var registry = new SnapshotArrayList<>(List.of(1, 2, 3));
        var plain = new ArrayList<>(List.of(1, 2, 3));
        assertEquals(plain, registry);
        assertEquals(registry, plain);
        assertEquals(plain.hashCode(), registry.hashCode());
        assertArrayEquals(new Integer[]{1, 2, 3}, registry.toArray(Integer[]::new));
        assertEquals(1, registry.getFirst());
        assertEquals(3, registry.getLast());
        assertEquals(1, registry.indexOf(2));
        assertEquals(1, registry.lastIndexOf(2));
        assertTrue(registry.containsAll(List.of(1, 3)));
        assertFalse(registry.isEmpty());
    }

    @Test
    void indexedAndBulkMutationsUpdateTheRegistry() {
        var registry = new SnapshotArrayList<Integer>();
        registry.add(2);
        registry.addFirst(1);
        registry.addLast(4);
        registry.add(2, 3);
        registry.addAll(List.of(5, 6));
        registry.addAll(0, List.of(-1, 0));
        assertEquals(-1, registry.removeFirst());
        assertEquals(6, registry.removeLast());
        assertEquals(0, registry.remove(0));
        assertTrue(registry.remove(Integer.valueOf(5)));
        assertEquals(List.of(1, 2, 3, 4), registry);
        registry.set(0, 7);
        registry.replaceAll(value -> value * 2);
        registry.sort(Integer::compareTo);
        assertEquals(List.of(4, 6, 8, 14), registry);
        assertTrue(registry.removeIf(value -> value > 10));
        assertTrue(registry.removeAll(List.of(4)));
        assertTrue(registry.retainAll(List.of(8)));
        registry.ensureCapacity(100);
        registry.trimToSize();
        assertEquals(List.of(8), registry);
        registry.clear();
        assertTrue(registry.isEmpty());
    }

    @Test
    void subListsAndReversedViewsWriteThroughToTheRegistry() {
        var registry = new SnapshotArrayList<>(List.of(1, 2, 3, 4));
        var view = registry.subList(1, 3);
        view.set(0, 20);
        view.add(30);
        assertEquals(List.of(1, 20, 3, 30, 4), registry);
        view.subList(1, 3).clear();
        assertEquals(List.of(1, 20, 4), registry);
        view.replaceAll(value -> value + 1);
        assertEquals(List.of(1, 21, 4), registry);
        assertTrue(view.removeIf(value -> value > 20));
        assertEquals(List.of(1, 4), registry);
        registry.reversed().addFirst(5);
        assertEquals(List.of(1, 4, 5), registry);
        assertEquals(List.of(5, 4, 1), registry.reversed());
    }

    @Test
    void traversalUsesReadOnlySnapshotsWhileClonesAreIndependent() {
        var registry = new SnapshotArrayList<>(Arrays.asList(1, null, 3));
        var iterator = registry.iterator();
        var listIterator = registry.listIterator(1);
        var stream = registry.stream();
        var clone = (List<?>) registry.clone();
        registry.clear();
        assertEquals(1, iterator.next());
        assertThrows(UnsupportedOperationException.class, iterator::remove);
        assertNull(listIterator.next());
        assertThrows(UnsupportedOperationException.class, () -> listIterator.set(4));
        assertEquals(Arrays.asList(1, null, 3), stream.toList());
        assertEquals(Arrays.asList(1, null, 3), clone);
        clone.clear();
        assertTrue(registry.isEmpty());
    }

    @Test
    void parallelWritersDoNotLoseEntriesAndReadersCanTraverseSnapshots() throws Exception {
        var registry = new SnapshotArrayList<Integer>();
        try (var executor = Executors.newFixedThreadPool(4)) {
            List<java.util.concurrent.Future<?>> tasks = new ArrayList<>();
            for (int writer = 0; writer < 3; writer++) {
                int offset = writer * 1000;
                tasks.add(executor.submit(() -> {
                    for (int i = 0; i < 1000; i++) registry.add(offset + i);
                }));
            }
            tasks.add(executor.submit(() -> {
                for (int i = 0; i < 200; i++) registry.parallelStream().forEach(value -> { });
            }));
            for (var task : tasks) task.get(15, TimeUnit.SECONDS);
        }
        assertEquals(3000, registry.size());
        assertEquals(3000, registry.stream().distinct().count());
    }
}
