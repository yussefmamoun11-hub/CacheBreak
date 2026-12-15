package com.cachebreak.structures;

import org.junit.jupiter.api.Test;

import java.util.Iterator;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;

class DynamicArrayTest {

    @Test
    void newArrayShouldBeEmpty() {
        DynamicArray<Integer> array = new DynamicArray<>();

        assertEquals(0, array.size());
    }

    @Test
    void shouldAddAndGetElements() {
        DynamicArray<String> array = new DynamicArray<>();

        array.add("Alpha");
        array.add("Beta");

        assertEquals(2, array.size());
        assertEquals("Alpha", array.get(0));
        assertEquals("Beta", array.get(1));
    }

    @Test
    void shouldGrowAutomaticallyWhenCapacityIsReached() {
        DynamicArray<Integer> array = new DynamicArray<>(2);

        array.add(10);
        array.add(20);
        array.add(30);

        assertEquals(3, array.size());
        assertEquals(10, array.get(0));
        assertEquals(20, array.get(1));
        assertEquals(30, array.get(2));
    }

    @Test
    void shouldSupportZeroInitialCapacity() {
        DynamicArray<Integer> array = new DynamicArray<>(0);

        array.add(42);

        assertEquals(1, array.size());
        assertEquals(42, array.get(0));
    }

    @Test
    void shouldSetElementAtValidIndex() {
        DynamicArray<String> array = new DynamicArray<>();

        array.add("Old");
        array.set(0, "New");

        assertEquals("New", array.get(0));
    }

    @Test
    void shouldRemoveElementAndShiftRemainingElements() {
        DynamicArray<String> array = new DynamicArray<>();

        array.add("A");
        array.add("B");
        array.add("C");

        assertEquals("B", array.remove(1));
        assertEquals(2, array.size());
        assertEquals("A", array.get(0));
        assertEquals("C", array.get(1));
    }

    @Test
    void shouldRemoveFirstAndLastElements() {
        DynamicArray<Integer> array = new DynamicArray<>();

        array.add(1);
        array.add(2);
        array.add(3);

        assertEquals(1, array.remove(0));
        assertEquals(3, array.remove(1));
        assertEquals(1, array.size());
        assertEquals(2, array.get(0));
    }

    @Test
    void shouldClearAllElements() {
        DynamicArray<Integer> array = new DynamicArray<>();

        array.add(1);
        array.add(2);
        array.clear();

        assertEquals(0, array.size());
    }

    @Test
    void shouldResizeAndPreserveElements() {
        DynamicArray<Integer> array = new DynamicArray<>(5);

        array.add(10);
        array.add(20);

        array.resize(3);

        assertEquals(2, array.size());
        assertEquals(10, array.get(0));
        assertEquals(20, array.get(1));
    }

    @Test
    void shouldRejectResizeBelowCurrentSize() {
        DynamicArray<Integer> array = new DynamicArray<>();

        array.add(1);
        array.add(2);

        assertThrows(
                IllegalArgumentException.class,
                () -> array.resize(1)
        );
    }

    @Test
    void shouldRejectNegativeCapacity() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DynamicArray<Integer>(-1)
        );

        DynamicArray<Integer> array = new DynamicArray<>();

        assertThrows(
                IllegalArgumentException.class,
                () -> array.resize(-1)
        );
    }

    @Test
    void shouldRejectNullElements() {
        DynamicArray<String> array = new DynamicArray<>();

        assertThrows(
                NullPointerException.class,
                () -> array.add(null)
        );
    }

    @Test
    void shouldRejectNullWhenSettingElement() {
        DynamicArray<String> array = new DynamicArray<>();
        array.add("Value");

        assertThrows(
                NullPointerException.class,
                () -> array.set(0, null)
        );
    }

    @Test
    void shouldRejectInvalidIndexes() {
        DynamicArray<String> array = new DynamicArray<>();
        array.add("Value");

        assertThrows(
                IndexOutOfBoundsException.class,
                () -> array.get(-1)
        );

        assertThrows(
                IndexOutOfBoundsException.class,
                () -> array.get(1)
        );

        assertThrows(
                IndexOutOfBoundsException.class,
                () -> array.set(1, "Invalid")
        );

        assertThrows(
                IndexOutOfBoundsException.class,
                () -> array.remove(1)
        );
    }

    @Test
    void shouldSupportEnhancedForLoop() {
        DynamicArray<Integer> array = new DynamicArray<>();

        array.add(1);
        array.add(2);
        array.add(3);

        int sum = 0;

        for (Integer value : array) {
            sum += value;
        }

        assertEquals(6, sum);
    }

    @Test
    void iteratorShouldThrowWhenNoElementsRemain() {
        DynamicArray<String> array = new DynamicArray<>();
        array.add("Value");

        Iterator<String> iterator = array.iterator();

        assertEquals("Value", iterator.next());
        assertFalse(iterator.hasNext());

        assertThrows(
                NoSuchElementException.class,
                iterator::next
        );
    }

    @Test
    void shouldAllowResizingEmptyArrayToZeroAndGrowingAgain() {
        DynamicArray<Integer> array = new DynamicArray<>(5);

        array.resize(0);
        array.add(99);

        assertEquals(1, array.size());
        assertEquals(99, array.get(0));
    }
}
