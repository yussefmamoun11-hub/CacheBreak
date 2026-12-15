package com.cachebreak.structures;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DoublyLinkedListTest {

    @Test
    void newListShouldBeEmpty() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();

        assertTrue(list.isEmpty());
        assertEquals(0, list.size());
        assertNull(list.getFirst());
        assertNull(list.getLast());
    }

    @Test
    void addFirstShouldInsertAtHead() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();

        list.addFirst(10);
        list.addFirst(20);
        list.addFirst(30);

        assertEquals(3, list.size());
        assertEquals(30, list.getFirst());
        assertEquals(10, list.getLast());
    }

    @Test
    void addFirstShouldRejectNull() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();

        assertThrows(NullPointerException.class, () -> list.addFirst(null));
        assertTrue(list.isEmpty());
    }

    @Test
    void removeShouldDeleteHead() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        var first = list.addFirst(10);
        list.addFirst(20);

        assertTrue(list.remove(first));
        assertEquals(20, list.getFirst());
        assertEquals(20, list.getLast());
        assertEquals(1, list.size());
    }

    @Test
    void removeShouldDeleteMiddleNode() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        list.addFirst(30);
        var middle = list.addFirst(20);
        list.addFirst(10);

        assertTrue(list.remove(middle));
        assertEquals(10, list.getFirst());
        assertEquals(30, list.getLast());
        assertEquals(2, list.size());
    }

    @Test
    void removeShouldDeleteTail() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        var tail = list.addFirst(10);
        list.addFirst(20);

        assertTrue(list.remove(tail));
        assertEquals(20, list.getFirst());
        assertEquals(20, list.getLast());
        assertEquals(1, list.size());
    }

    @Test
    void removeShouldHandleOnlyNode() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        var node = list.addFirst(10);

        assertTrue(list.remove(node));
        assertTrue(list.isEmpty());
        assertNull(list.getFirst());
        assertNull(list.getLast());
    }

    @Test
    void removeShouldRejectNullAndForeignNodes() {
        DoublyLinkedList<Integer> first = new DoublyLinkedList<>();
        DoublyLinkedList<Integer> second = new DoublyLinkedList<>();

        var node = first.addFirst(10);

        assertFalse(first.remove(null));
        assertFalse(second.remove(node));
        assertEquals(1, first.size());
        assertTrue(second.isEmpty());
    }

    @Test
    void removeSameNodeTwiceShouldReturnFalse() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        var node = list.addFirst(10);

        assertTrue(list.remove(node));
        assertFalse(list.remove(node));
        assertTrue(list.isEmpty());
    }

    @Test
    void removeLastShouldRemoveTail() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        list.addFirst(10);
        list.addFirst(20);
        list.addFirst(30);

        assertEquals(10, list.removeLast());
        assertEquals(20, list.getLast());
        assertEquals(2, list.size());
    }

    @Test
    void removeLastOnEmptyListShouldReturnNull() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();

        assertNull(list.removeLast());
        assertTrue(list.isEmpty());
    }

    @Test
    void moveToFrontShouldMoveTailToHead() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        var tail = list.addFirst(30);
        list.addFirst(20);
        list.addFirst(10);

        list.moveToFront(tail);

        assertEquals(30, list.getFirst());
        assertEquals(20, list.getLast());
        assertEquals(3, list.size());
    }

    @Test
    void moveToFrontShouldMoveMiddleNodeToHead() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        list.addFirst(30);
        var middle = list.addFirst(20);
        list.addFirst(10);

        list.moveToFront(middle);

        assertEquals(20, list.getFirst());
        assertEquals(30, list.getLast());
        assertEquals(3, list.size());
    }

    @Test
    void moveHeadToFrontShouldNotChangeList() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        var head = list.addFirst(20);
        list.addFirst(10);

        list.moveToFront(head);

        assertEquals(20, list.getFirst());
        assertEquals(10, list.getLast());
        assertEquals(2, list.size());
    }

    @Test
    void moveToFrontShouldRejectForeignNode() {
        DoublyLinkedList<Integer> first = new DoublyLinkedList<>();
        DoublyLinkedList<Integer> second = new DoublyLinkedList<>();

        var node = first.addFirst(10);

        assertThrows(IllegalArgumentException.class,
                () -> second.moveToFront(node));
        assertEquals(1, first.size());
        assertTrue(second.isEmpty());
    }

    @Test
    void repeatedMovesAndEvictionsShouldPreserveOrder() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();

        var one = list.addFirst(1);
        var two = list.addFirst(2);
        var three = list.addFirst(3);

        list.moveToFront(one);
        assertEquals(1, list.getFirst());
        assertEquals(2, list.getLast());

        assertEquals(2, list.removeLast());
        assertEquals(1, list.getFirst());
        assertEquals(3, list.getLast());

        list.moveToFront(three);
        assertEquals(3, list.getFirst());
        assertEquals(1, list.getLast());
        assertEquals(2, list.size());
    }

    @Test
    void nodeShouldExposeItsElement() {
        DoublyLinkedList<Integer> list = new DoublyLinkedList<>();
        var node = list.addFirst(42);

        assertEquals(42, node.getElement());

        list.remove(node);
        assertNull(node.getElement());
    }
}
