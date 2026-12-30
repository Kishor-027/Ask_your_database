package com.example.naturallanguagesql.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.example.naturallanguagesql.dto.GeminiSqlResult;

import tools.jackson.databind.ObjectMapper;

class GeminiServiceParsingTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesCleanJson() {
        GeminiSqlResult result = GeminiService.parseSqlResponse(
                mapper,
                "{\"sql\":\"SELECT * FROM STUDENTS\",\"explanation\":\"Lists all students.\"}"
        );
        assertEquals("SELECT * FROM STUDENTS", result.sql());
        assertEquals("Lists all students.", result.explanation());
    }

    @Test
    void parsesMarkdownFencedJson() {
        String raw = """
                ```json
                {"sql": "SELECT ID FROM COURSES", "explanation": "Lists course IDs."}
                ```
                """;
        GeminiSqlResult result = GeminiService.parseSqlResponse(mapper, raw);
        assertEquals("SELECT ID FROM COURSES", result.sql());
    }

    @Test
    void extractsJsonSurroundedByProse() {
        String raw = "Here is the query: {\"sql\":\"SELECT COUNT(*) FROM MARKS\",\"explanation\":\"Counts marks.\"} Hope this helps!";
        GeminiSqlResult result = GeminiService.parseSqlResponse(mapper, raw);
        assertEquals("SELECT COUNT(*) FROM MARKS", result.sql());
    }

    @Test
    void allowsEmptySqlWhenExplanationPresent() {
        GeminiSqlResult result = GeminiService.parseSqlResponse(
                mapper,
                "{\"sql\":\"\",\"explanation\":\"Cannot delete records.\"}"
        );
        assertEquals("", result.sql());
        assertEquals("Cannot delete records.", result.explanation());
    }

    @Test
    void rejectsMalformedOrIncompleteResponses() {
        assertThrows(IllegalStateException.class, () -> GeminiService.parseSqlResponse(mapper, ""));
        assertThrows(IllegalStateException.class, () -> GeminiService.parseSqlResponse(mapper, "not json"));
        assertThrows(IllegalStateException.class, () -> GeminiService.parseSqlResponse(mapper, "{\"sql\":\"SELECT 1\"}"));
        assertThrows(IllegalStateException.class, () -> GeminiService.parseSqlResponse(mapper, "{\"sql\":123,\"explanation\":\"bad\"}"));
        assertThrows(IllegalStateException.class, () -> GeminiService.parseSqlResponse(mapper, "{\"sql\":\"\",\"explanation\":\"\"}"));
    }
}
