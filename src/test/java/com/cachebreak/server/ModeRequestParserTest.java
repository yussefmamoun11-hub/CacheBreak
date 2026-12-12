package com.cachebreak.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModeRequestParserTest {

    @Test
    void parsesValidModeRequestWithWhitespace() {
        assertEquals("SECURE", ModeRequestParser.parse(" { \"mode\" : \"SECURE\" } "));
    }

    @Test
    void decodesJsonUnicodeEscape() {
        assertEquals("SECURE", ModeRequestParser.parse("{\"mode\":\"\\u0053ECURE\"}"));
    }

    @Test
    void rejectsNullBody() {
        assertThrows(IllegalArgumentException.class, () -> ModeRequestParser.parse(null));
    }

    @Test
    void rejectsEmptyAndNonObjectBodies() {
        assertThrows(IllegalArgumentException.class, () -> ModeRequestParser.parse(""));
        assertThrows(IllegalArgumentException.class, () -> ModeRequestParser.parse("null"));
    }

    @Test
    void rejectsMissingModeProperty() {
        assertThrows(IllegalArgumentException.class,
                () -> ModeRequestParser.parse("{\"other\":\"SECURE\"}"));
    }

    @Test
    void rejectsDuplicateOrAdditionalProperties() {
        assertThrows(IllegalArgumentException.class,
                () -> ModeRequestParser.parse("{\"mode\":\"SECURE\",\"mode\":\"VULNERABLE\"}"));
        assertThrows(IllegalArgumentException.class,
                () -> ModeRequestParser.parse("{\"mode\":\"SECURE\",\"extra\":true}"));
    }

    @Test
    void rejectsMalformedEscapesAndUnterminatedStrings() {
        assertThrows(IllegalArgumentException.class,
                () -> ModeRequestParser.parse("{\"mode\":\"SEC\\qRE\"}"));
        assertThrows(IllegalArgumentException.class,
                () -> ModeRequestParser.parse("{\"mode\":\"SECURE}"));
    }

    @Test
    void rejectsTrailingContentAndBlankMode() {
        assertThrows(IllegalArgumentException.class,
                () -> ModeRequestParser.parse("{\"mode\":\"SECURE\"} garbage"));
        assertThrows(IllegalArgumentException.class,
                () -> ModeRequestParser.parse("{\"mode\":\"  \"}"));
    }
}