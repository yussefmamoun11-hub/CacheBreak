package com.cachebreak.structures;

import java.util.Objects;
import java.util.ArrayList;
import java.util.List;

public class DoublyLinkedList<E> {

    public static final class Node<E> {
        private E element;
        private Node<E> previous;
        private Node<E> next;
        private DoublyLinkedList<E> owner;

        private Node(E element, DoublyLinkedList<E> owner) {
            this.element = element;
            this.owner = owner;
        }

        public E getElement() {
            return element;
        }
    }

    private Node<E> head;
    private Node<E> tail;
    private int size;

    public Node<E> addFirst(E element) {
        Objects.requireNonNull(element, "Element cannot be null");

        Node<E> node = new Node<>(element, this);
        node.next = head;

        if (head != null) {
            head.previous = node;
        } else {
            tail = node;
        }

        head = node;
        size++;
        return node;
    }

    public boolean remove(Node<E> node) {
        if (node == null || node.owner != this) {
            return false;
        }

        unlink(node);
        return true;
    }

    public E removeLast() {
        if (tail == null) {
            return null;
        }

        E element = tail.element;
        unlink(tail);
        return element;
    }

    public void moveToFront(Node<E> node) {
        if (node == null || node.owner != this) {
            throw new IllegalArgumentException("Node does not belong to this list");
        }

        if (node == head) {
            return;
        }

        unlinkLinksOnly(node);

        node.previous = null;
        node.next = head;
        head.previous = node;
        head = node;
    }

    public E getFirst() {
        return head == null ? null : head.element;
    }

    public E getLast() {
        return tail == null ? null : tail.element;
    }

    /**
     * Returns an immutable snapshot ordered from head to tail.
     * The head is the most recently used element in the cache.
     */
    public List<E> snapshot() {
        List<E> snapshot = new ArrayList<>(size);
        Node<E> current = head;

        while (current != null) {
            snapshot.add(current.element);
            current = current.next;
        }

        return List.copyOf(snapshot);
    }
    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    private void unlink(Node<E> node) {
        unlinkLinksOnly(node);
        node.owner = null;
        node.element = null;
        node.previous = null;
        node.next = null;
        size--;
    }

    private void unlinkLinksOnly(Node<E> node) {
        if (node.previous == null) {
            head = node.next;
        } else {
            node.previous.next = node.next;
        }

        if (node.next == null) {
            tail = node.previous;
        } else {
            node.next.previous = node.previous;
        }
    }
}
