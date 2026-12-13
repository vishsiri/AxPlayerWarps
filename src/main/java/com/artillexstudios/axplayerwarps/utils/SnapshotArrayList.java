package com.artillexstudios.axplayerwarps.utils;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.RandomAccess;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * An ArrayList-compatible registry with synchronized operations and snapshot traversal.
 * The concrete superclass preserves the legacy public API without exposing an unsafe list.
 * Iterators are read-only snapshots, as with the previous CopyOnWriteArrayList registry.
 */
public final class SnapshotArrayList<E> extends ArrayList<E> {
    private static final long serialVersionUID = 1L;

    public SnapshotArrayList() {
    }

    public SnapshotArrayList(Collection<? extends E> elements) {
        super(elements);
    }

    private synchronized List<E> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(this));
    }

    @Override public synchronized int size() { return super.size(); }
    @Override public synchronized boolean isEmpty() { return super.isEmpty(); }
    @Override public synchronized boolean contains(Object value) { return super.contains(value); }
    @Override public synchronized boolean containsAll(Collection<?> values) { return super.containsAll(values); }
    @Override public synchronized int indexOf(Object value) { return super.indexOf(value); }
    @Override public synchronized int lastIndexOf(Object value) { return super.lastIndexOf(value); }
    @Override public synchronized E get(int index) { return super.get(index); }
    @Override public synchronized E getFirst() { return super.getFirst(); }
    @Override public synchronized E getLast() { return super.getLast(); }
    @Override public synchronized E set(int index, E value) { return super.set(index, value); }
    @Override public synchronized boolean add(E value) { return super.add(value); }
    @Override public synchronized void add(int index, E value) { super.add(index, value); }
    @Override public synchronized void addFirst(E value) { super.addFirst(value); }
    @Override public synchronized void addLast(E value) { super.addLast(value); }
    @Override public synchronized E remove(int index) { return super.remove(index); }
    @Override public synchronized E removeFirst() { return super.removeFirst(); }
    @Override public synchronized E removeLast() { return super.removeLast(); }
    @Override public synchronized boolean remove(Object value) { return super.remove(value); }
    @Override public synchronized void clear() { super.clear(); }
    @Override public synchronized boolean addAll(Collection<? extends E> values) { return super.addAll(values); }
    @Override public synchronized boolean addAll(int index, Collection<? extends E> values) { return super.addAll(index, values); }
    @Override public synchronized boolean removeAll(Collection<?> values) { return super.removeAll(values); }
    @Override public synchronized boolean retainAll(Collection<?> values) { return super.retainAll(values); }
    @Override public synchronized boolean removeIf(Predicate<? super E> filter) { return super.removeIf(filter); }
    @Override public synchronized void replaceAll(UnaryOperator<E> operator) { super.replaceAll(operator); }
    @Override public synchronized void sort(Comparator<? super E> comparator) { super.sort(comparator); }
    @Override public synchronized Object[] toArray() { return super.toArray(); }
    @Override public synchronized <T> T[] toArray(T[] array) { return super.toArray(array); }
    @Override public synchronized void ensureCapacity(int capacity) { super.ensureCapacity(capacity); }
    @Override public synchronized void trimToSize() { super.trimToSize(); }
    @Override protected synchronized void removeRange(int fromIndex, int toIndex) { super.removeRange(fromIndex, toIndex); }
    @Override public synchronized Object clone() { return new SnapshotArrayList<>(this); }
    @Override public boolean equals(Object other) { return other == this || snapshot().equals(other); }
    @Override public int hashCode() { return snapshot().hashCode(); }
    @Override public Iterator<E> iterator() { return snapshot().iterator(); }
    @Override public ListIterator<E> listIterator() { return snapshot().listIterator(); }
    @Override public ListIterator<E> listIterator(int index) { return snapshot().listIterator(index); }
    @Override public Spliterator<E> spliterator() { return snapshot().spliterator(); }
    @Override public void forEach(Consumer<? super E> action) { snapshot().forEach(action); }

    @Override
    public synchronized List<E> subList(int fromIndex, int toIndex) {
        return new LockedView<>(super.subList(fromIndex, toIndex), this);
    }

    @Override
    public synchronized List<E> reversed() {
        return new LockedView<>(super.reversed(), this);
    }

    /** Keeps sub-list/reversed writes live and under the same lock as the registry. */
    private static final class LockedView<E> extends AbstractList<E> implements RandomAccess {
        private final List<E> delegate;
        private final Object lock;

        private LockedView(List<E> delegate, Object lock) {
            this.delegate = delegate;
            this.lock = lock;
        }

        private List<E> snapshot() {
            synchronized (lock) {
                return Collections.unmodifiableList(new ArrayList<>(delegate));
            }
        }

        @Override public int size() { synchronized (lock) { return delegate.size(); } }
        @Override public boolean isEmpty() { synchronized (lock) { return delegate.isEmpty(); } }
        @Override public E get(int index) { synchronized (lock) { return delegate.get(index); } }
        @Override public E getFirst() { synchronized (lock) { return delegate.getFirst(); } }
        @Override public E getLast() { synchronized (lock) { return delegate.getLast(); } }
        @Override public E set(int index, E value) { synchronized (lock) { return delegate.set(index, value); } }
        @Override public boolean add(E value) { synchronized (lock) { return delegate.add(value); } }
        @Override public void add(int index, E value) { synchronized (lock) { delegate.add(index, value); } }
        @Override public void addFirst(E value) { synchronized (lock) { delegate.addFirst(value); } }
        @Override public void addLast(E value) { synchronized (lock) { delegate.addLast(value); } }
        @Override public E remove(int index) { synchronized (lock) { return delegate.remove(index); } }
        @Override public E removeFirst() { synchronized (lock) { return delegate.removeFirst(); } }
        @Override public E removeLast() { synchronized (lock) { return delegate.removeLast(); } }
        @Override public boolean remove(Object value) { synchronized (lock) { return delegate.remove(value); } }
        @Override public void clear() { synchronized (lock) { delegate.clear(); } }
        @Override public boolean addAll(Collection<? extends E> values) { synchronized (lock) { return delegate.addAll(values); } }
        @Override public boolean addAll(int index, Collection<? extends E> values) { synchronized (lock) { return delegate.addAll(index, values); } }
        @Override public boolean removeAll(Collection<?> values) { synchronized (lock) { return delegate.removeAll(values); } }
        @Override public boolean retainAll(Collection<?> values) { synchronized (lock) { return delegate.retainAll(values); } }
        @Override public boolean removeIf(Predicate<? super E> filter) { synchronized (lock) { return delegate.removeIf(filter); } }
        @Override public void replaceAll(UnaryOperator<E> operator) { synchronized (lock) { delegate.replaceAll(operator); } }
        @Override public void sort(Comparator<? super E> comparator) { synchronized (lock) { delegate.sort(comparator); } }
        @Override public boolean contains(Object value) { synchronized (lock) { return delegate.contains(value); } }
        @Override public boolean containsAll(Collection<?> values) { synchronized (lock) { return delegate.containsAll(values); } }
        @Override public int indexOf(Object value) { synchronized (lock) { return delegate.indexOf(value); } }
        @Override public int lastIndexOf(Object value) { synchronized (lock) { return delegate.lastIndexOf(value); } }
        @Override public Object[] toArray() { synchronized (lock) { return delegate.toArray(); } }
        @Override public <T> T[] toArray(T[] array) { synchronized (lock) { return delegate.toArray(array); } }
        @Override public boolean equals(Object other) { return other == this || snapshot().equals(other); }
        @Override public int hashCode() { return snapshot().hashCode(); }
        @Override public Iterator<E> iterator() { return snapshot().iterator(); }
        @Override public ListIterator<E> listIterator() { return snapshot().listIterator(); }
        @Override public ListIterator<E> listIterator(int index) { return snapshot().listIterator(index); }
        @Override public Spliterator<E> spliterator() { return snapshot().spliterator(); }
        @Override public void forEach(Consumer<? super E> action) { snapshot().forEach(action); }
        @Override public List<E> subList(int fromIndex, int toIndex) {
            synchronized (lock) { return new LockedView<>(delegate.subList(fromIndex, toIndex), lock); }
        }
        @Override public List<E> reversed() {
            synchronized (lock) { return new LockedView<>(delegate.reversed(), lock); }
        }
    }
}
