package com.cachebreak.structures;

import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * A generic resizable array implementation.
 *
 * @param <E> element type
 */
public class DynamicArray<E> implements Iterable<E> {

    private static final int DEFAULT_CAPACITY = 10;

    private Object[] elements;
    private int size;

    public DynamicArray() {
        this(DEFAULT_CAPACITY);
    }

    public DynamicArray(int initialCapacity) {
        if (initialCapacity < 0) {
            throw new IllegalArgumentException(
                    "Initial capacity cannot be negative"
            );
        }

        this.elements = new Object[initialCapacity];
        this.size = 0;
    }

    public void add(E element) {
        Objects.requireNonNull(element, "Null elements are not allowed");

        ensureCapacity(size + 1);
        elements[size] = element;
        size++;
    }

    @SuppressWarnings("unchecked")
    public E get(int index) {
        checkIndex(index);
        return (E) elements[index];
    }

    public void set(int index, E element) {
        Objects.requireNonNull(element, "Null elements are not allowed");

        checkIndex(index);
        elements[index] = element;
    }

    @SuppressWarnings("unchecked")
    public E remove(int index) {
        checkIndex(index);

        E removedElement = (E) elements[index];

        int elementsToMove = size - index - 1;

        if (elementsToMove > 0) {
            System.arraycopy(
                    elements,
                    index + 1,
                    elements,
                    index,
                    elementsToMove
            );
        }

        size--;
        elements[size] = null;

        return removedElement;
    }

    public int size() {
        return size;
    }

    public void clear() {
        elements = new Object[elements.length];
        size = 0;
    }

    public void resize(int newCapacity) {
        if (newCapacity < 0) {
            throw new IllegalArgumentException(
                    "Capacity cannot be negative"
            );
        }

        if (newCapacity < size) {
            throw new IllegalArgumentException(
                    "Capacity cannot be smaller than current size"
            );
        }

        Object[] resizedElements = new Object[newCapacity];

        System.arraycopy(
                elements,
                0,
                resizedElements,
                0,
                size
        );

        elements = resizedElements;
    }

    private void ensureCapacity(int requiredCapacity) {
        if (requiredCapacity <= elements.length) {
            return;
        }

        int currentCapacity = elements.length;
        int newCapacity = currentCapacity == 0
                ? 1
                : currentCapacity * 2;

        if (newCapacity < requiredCapacity) {
            newCapacity = requiredCapacity;
        }

        Object[] expandedElements = new Object[newCapacity];

        System.arraycopy(
                elements,
                0,
                expandedElements,
                0,
                size
        );

        elements = expandedElements;
    }

    private void checkIndex(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException(
                    "Index: " + index + ", Size: " + size
            );
        }
    }

    @Override
    public Iterator<E> iterator() {
        return new Iterator<>() {

            private int currentIndex = 0;

            @Override
            public boolean hasNext() {
                return currentIndex < size;
            }

            @Override
            @SuppressWarnings("unchecked")
            public E next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }

                return (E) elements[currentIndex++];
            }
        };
    }
}
