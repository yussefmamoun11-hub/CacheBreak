package com.cachebreak.server;

/**
 * Strict parser for attack requests:
 * {"attackerValue":"attacker.example"}
 */
final class AttackRequestParser {

    private AttackRequestParser() { }

    static String parse(String json) {
        if (json == null) {
            throw new IllegalArgumentException("JSON body cannot be null");
        }

        Cursor cursor = new Cursor(json);
        cursor.skipWhitespace();
        cursor.expect('{');
        cursor.skipWhitespace();

        String key = cursor.readString();
        if (!"attackerValue".equals(key)) {
            throw new IllegalArgumentException("Expected attackerValue property");
        }

        cursor.skipWhitespace();
        cursor.expect(':');
        cursor.skipWhitespace();

        String value = cursor.readString();

        cursor.skipWhitespace();
        cursor.expect('}');
        cursor.skipWhitespace();

        if (!cursor.isAtEnd()) {
            throw new IllegalArgumentException("Unexpected trailing JSON content");
        }

        if (value.isBlank()) {
            throw new IllegalArgumentException("Attacker value cannot be blank");
        }

        if (value.length() > 200 || value.contains("\r") || value.contains("\n")) {
            throw new IllegalArgumentException("Invalid attacker value");
        }

        return value;
    }

    private static final class Cursor {
        private final String input;
        private int index;

        private Cursor(String input) {
            this.input = input;
        }

        private void skipWhitespace() {
            while (index < input.length()) {
                char value = input.charAt(index);
                if (value == ' ' || value == '\t' || value == '\n' || value == '\r') {
                    index++;
                } else {
                    return;
                }
            }
        }

        private void expect(char expected) {
            if (index >= input.length() || input.charAt(index) != expected) {
                throw new IllegalArgumentException("Malformed attack JSON");
            }
            index++;
        }

        private String readString() {
            expect('"');
            StringBuilder result = new StringBuilder();

            while (index < input.length()) {
                char value = input.charAt(index++);

                if (value == '"') {
                    return result.toString();
                }

                if (value < 0x20) {
                    throw new IllegalArgumentException("Control character in JSON string");
                }

                if (value != '\\') {
                    result.append(value);
                    continue;
                }

                if (index >= input.length()) {
                    throw new IllegalArgumentException("Incomplete JSON escape");
                }

                char escaped = input.charAt(index++);

                switch (escaped) {
                    case '"' -> result.append('"');
                    case '\\' -> result.append('\\');
                    case '/' -> result.append('/');
                    case 'b' -> result.append('\b');
                    case 'f' -> result.append('\f');
                    case 'n' -> result.append('\n');
                    case 'r' -> result.append('\r');
                    case 't' -> result.append('\t');
                    case 'u' -> result.append(readUnicodeEscape());
                    default -> throw new IllegalArgumentException("Invalid JSON escape");
                }
            }

            throw new IllegalArgumentException("Unterminated JSON string");
        }

        private char readUnicodeEscape() {
            if (index + 4 > input.length()) {
                throw new IllegalArgumentException("Incomplete Unicode escape");
            }

            int value = 0;

            for (int count = 0; count < 4; count++) {
                int digit = Character.digit(input.charAt(index++), 16);

                if (digit < 0) {
                    throw new IllegalArgumentException("Invalid Unicode escape");
                }

                value = (value << 4) | digit;
            }

            return (char) value;
        }

        private boolean isAtEnd() {
            return index == input.length();
        }
    }
}