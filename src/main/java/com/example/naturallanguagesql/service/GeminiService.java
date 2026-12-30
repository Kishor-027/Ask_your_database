package com.example.naturallanguagesql.service;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.naturallanguagesql.dto.GeminiSqlResult;
import com.google.genai.Client;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.Schema;
import com.google.genai.types.Type;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class GeminiService {

    private static final int REQUEST_TIMEOUT_MS = 30_000;

    private static final Schema RESPONSE_SCHEMA = Schema.builder()
            .type(Type.Known.OBJECT)
            .properties(Map.of(
                    "sql", Schema.builder()
                            .type(Type.Known.STRING)
                            .description("A single read-only H2 SELECT statement, or empty string if unanswerable or disallowed.")
                            .build(),
                    "explanation", Schema.builder()
                            .type(Type.Known.STRING)
                            .description("Short plain-English explanation of the query or why it cannot be answered.")
                            .build()
            ))
            .required(List.of("sql", "explanation"))
            .build();

    private final Client client;
    private final ObjectMapper objectMapper;
    private final String modelName;

    public GeminiService(
            ObjectMapper objectMapper,
            @Value("${gemini.model:gemini-3.5-flash-lite}") String modelName) {
        String apiKey = System.getenv("GEMINI_API_KEY");

        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                "GEMINI_API_KEY environment variable is not set."
            );
        }

        HttpOptions httpOptions = HttpOptions.builder()
                .timeout(REQUEST_TIMEOUT_MS)
                .build();

        this.client = Client.builder()
                .apiKey(apiKey)
                .httpOptions(httpOptions)
                .build();
        this.objectMapper = objectMapper;
        this.modelName = modelName;
    }

    public String generateSql(String question, String schema) {
        String prompt = buildPrompt(question, schema, null, null);
        return callGemini(prompt);
    }

    public GeminiSqlResult generateStructuredSql(String question, String schema) {
        String rawOutput = generateSql(question, schema);
        return parseSqlResponse(objectMapper, rawOutput);
    }

    public GeminiSqlResult generateCorrectedSql(
            String question,
            String schema,
            String failedSql,
            String errorMessage) {
        String prompt = buildPrompt(question, schema, failedSql, errorMessage);
        String rawOutput = callGemini(prompt);
        return parseSqlResponse(objectMapper, rawOutput);
    }

    private String callGemini(String prompt) {
        GenerateContentConfig config = GenerateContentConfig.builder()
                .responseMimeType("application/json")
                .responseSchema(RESPONSE_SCHEMA)
                .temperature(0.0f)
                .build();

        GenerateContentResponse response;
        try {
            response = client.models.generateContent(
                    modelName,
                    prompt,
                    config
            );
        } catch (RuntimeException ex) {
            throw new IllegalStateException(
                    "Failed to generate SQL from Gemini API.",
                    ex
            );
        }

        String output = response.text();

        if (output == null || output.isBlank()) {
            throw new IllegalStateException(
                    "Gemini returned an empty response."
            );
        }

        return output;
    }

    private String buildPrompt(
            String question,
            String schema,
            String failedSql,
            String errorMessage) {

        StringBuilder prompt = new StringBuilder();
        prompt.append("""
            You convert natural-language questions into accurate, read-only SQL for H2 database.

            Strict rules:
            1. Generate exactly ONE read-only SELECT statement starting with SELECT.
            2. Do NOT use WITH (CTEs); use subqueries instead.
            3. Do NOT include a trailing semicolon or SQL comments (-- or /* */).
            4. Use ONLY the tables and columns in the supplied schema.
            5. NEVER generate INSERT, UPDATE, DELETE, DROP, ALTER, CREATE, MERGE, TRUNCATE, GRANT, REVOKE, CALL, or SET.
            6. NEVER query QUERY_HISTORY, INFORMATION_SCHEMA, PG_CATALOG, or any system table.
            7. Always join tables using the foreign key relationships shown in the schema.
            8. For text filters, compare case-insensitively using LOWER(column) = LOWER('value') or LOWER(column) LIKE LOWER('%value%').
            9. Follow strict H2 GROUP BY rules: every non-aggregated column in SELECT must appear in GROUP BY.
            10. Give aggregated or calculated columns clear aliases (e.g., AS AVERAGE_MARKS, AS TOTAL_MARKS, AS STUDENT_COUNT).
            11. For questions asking for "students without marks", use LEFT JOIN MARKS and WHERE m.ID IS NULL.
            12. For "students scoring above X" or "students who scored above the overall average", return distinct student columns (s.ID, s.NAME, s.DEPARTMENT, s.YEAR_OF_STUDY) WITHOUT m.MARKS so each qualifying student appears once (unless individual mark rows are requested).
            13. For "highest-scoring student", use total marks (SUM) unless a single highest mark is requested, and handle ties with a subquery or clear ordering.
            14. Limit results to at most 100 rows.
            15. If the question asks to modify/delete data, access history/passwords/system tables, or cannot be answered from the schema, set "sql" to "" and explain clearly in "explanation".
            16. Return valid JSON only with exactly these two string fields:
                {"sql": "", "explanation": ""}

            Examples:
            Q: Show students from aiml
            A: {"sql": "SELECT ID, NAME, DEPARTMENT, YEAR_OF_STUDY FROM STUDENTS WHERE LOWER(DEPARTMENT) = LOWER('AIML') ORDER BY ID LIMIT 100", "explanation": "Lists all students in the AIML department."}

            Q: List students without marks
            A: {"sql": "SELECT s.ID, s.NAME, s.DEPARTMENT, s.YEAR_OF_STUDY FROM STUDENTS s LEFT JOIN MARKS m ON s.ID = m.STUDENT_ID WHERE m.ID IS NULL ORDER BY s.ID LIMIT 100", "explanation": "Finds students who have no matching records in MARKS."}

            Q: Show each student's total marks
            A: {"sql": "SELECT s.ID, s.NAME, SUM(m.MARKS) AS TOTAL_MARKS FROM STUDENTS s JOIN MARKS m ON s.ID = m.STUDENT_ID GROUP BY s.ID, s.NAME ORDER BY TOTAL_MARKS DESC LIMIT 100", "explanation": "Calculates the total marks for each student."}

            Q: Find students who scored above a threshold of 90
            A: {"sql": "SELECT DISTINCT s.ID, s.NAME, s.DEPARTMENT, s.YEAR_OF_STUDY FROM STUDENTS s JOIN MARKS m ON s.ID = m.STUDENT_ID WHERE m.MARKS > 90 ORDER BY s.ID LIMIT 100", "explanation": "Finds distinct students with at least one mark above 90."}

            Q: Delete all students
            A: {"sql": "", "explanation": "Only read-only SELECT queries on STUDENTS, COURSES, and MARKS are permitted."}

            Allowed schema:
            """);

        prompt.append(schema).append("\n\nUser question:\n").append(question);

        if (failedSql != null && !failedSql.isBlank() && errorMessage != null && !errorMessage.isBlank()) {
            prompt.append("\n\nPrevious SQL attempt failed in H2:\n")
                  .append(failedSql)
                  .append("\nH2 error:\n")
                  .append(errorMessage)
                  .append("\nFix the SQL so it follows all rules above and runs cleanly in H2.");
        }

        return prompt.toString();
    }

    static GeminiSqlResult parseSqlResponse(ObjectMapper mapper, String rawOutput) {
        String jsonText = extractJsonObject(rawOutput);

        JsonNode root;
        try {
            root = mapper.readTree(jsonText);
        } catch (JacksonException ex) {
            throw new IllegalStateException(
                    "Gemini returned invalid JSON.",
                    ex
            );
        }

        if (root == null || !root.isObject()) {
            throw new IllegalStateException(
                    "Gemini response must be a JSON object."
            );
        }

        JsonNode sqlNode = root.get("sql");
        JsonNode explanationNode = root.get("explanation");

        if (sqlNode == null || !sqlNode.isString()
                || explanationNode == null || !explanationNode.isString()) {
            throw new IllegalStateException(
                    "Gemini JSON must contain string fields 'sql' and 'explanation'."
            );
        }

        String sql = sqlNode.asString().trim();
        String explanation = explanationNode.asString().trim();

        if (sql.isEmpty() && explanation.isEmpty()) {
            throw new IllegalStateException(
                    "Gemini returned empty 'sql' and 'explanation' fields."
            );
        }

        return new GeminiSqlResult(sql, explanation);
    }

    private static String extractJsonObject(String rawOutput) {
        if (rawOutput == null || rawOutput.isBlank()) {
            throw new IllegalStateException("Gemini returned an empty response.");
        }

        String cleaned = rawOutput.trim();

        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            if (firstNewline != -1) {
                cleaned = cleaned.substring(firstNewline + 1);
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.substring(0, cleaned.length() - 3);
            }
            cleaned = cleaned.trim();
        }

        if (cleaned.startsWith("{") && cleaned.endsWith("}")) {
            return cleaned;
        }

        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start != -1 && end > start) {
            return cleaned.substring(start, end + 1).trim();
        }

        throw new IllegalStateException(
                "Gemini response did not contain a JSON object."
        );
    }
}
