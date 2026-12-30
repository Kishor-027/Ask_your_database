package com.example.naturallanguagesql.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class SchemaService {

    public static final List<String> ALLOWED_TABLES =
            List.of("STUDENTS", "COURSES", "MARKS");

    private final JdbcTemplate jdbcTemplate;

    public SchemaService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Map<String, Object>> getAllowedSchemaRows() {
        String sql = """
            SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE
            FROM INFORMATION_SCHEMA.COLUMNS
            WHERE TABLE_SCHEMA = 'PUBLIC'
              AND TABLE_NAME IN ('STUDENTS', 'COURSES', 'MARKS')
            ORDER BY TABLE_NAME, ORDINAL_POSITION
            """;

        return jdbcTemplate.queryForList(sql);
    }

    public String buildPromptSchema() {
        List<Map<String, Object>> rows = getAllowedSchemaRows();
        Map<String, List<String>> columnsByTable = new LinkedHashMap<>();

        for (Map<String, Object> row : rows) {
            String table = String.valueOf(row.get("TABLE_NAME"));
            String column = String.valueOf(row.get("COLUMN_NAME"));
            String dataType = String.valueOf(row.get("DATA_TYPE"));
            columnsByTable
                    .computeIfAbsent(table, k -> new ArrayList<>())
                    .add(column + " " + dataType);
        }

        StringBuilder schema = new StringBuilder();
        schema.append("Tables and columns (H2 SQL):\n");
        for (Map.Entry<String, List<String>> entry : columnsByTable.entrySet()) {
            schema.append("- ")
                  .append(entry.getKey())
                  .append("(")
                  .append(String.join(", ", entry.getValue()))
                  .append(")\n");
        }

        schema.append("""

            Relationships (foreign keys):
            - MARKS.STUDENT_ID -> STUDENTS.ID
            - MARKS.COURSE_ID -> COURSES.ID

            Notes on data values (case-sensitive in H2):
            """);

        appendDistinctValues(
                schema,
                "STUDENTS.DEPARTMENT values",
                "SELECT DISTINCT DEPARTMENT FROM STUDENTS WHERE DEPARTMENT IS NOT NULL ORDER BY DEPARTMENT"
        );
        appendDistinctValues(
                schema,
                "STUDENTS.YEAR_OF_STUDY values",
                "SELECT DISTINCT YEAR_OF_STUDY FROM STUDENTS WHERE YEAR_OF_STUDY IS NOT NULL ORDER BY YEAR_OF_STUDY"
        );
        appendDistinctValues(
                schema,
                "COURSES.COURSE_NAME values",
                "SELECT DISTINCT COURSE_NAME FROM COURSES WHERE COURSE_NAME IS NOT NULL ORDER BY COURSE_NAME"
        );
        appendDistinctValues(
                schema,
                "COURSES.CREDITS values",
                "SELECT DISTINCT CREDITS FROM COURSES WHERE CREDITS IS NOT NULL ORDER BY CREDITS"
        );

        schema.append("- STUDENTS.NAME values are mixed-case names; compare with LOWER(NAME) or exact casing.\n");
        schema.append("- MARKS.MARKS stores numeric scores (e.g., 0 to 100).\n");

        return schema.toString();
    }

    private void appendDistinctValues(StringBuilder target, String label, String query) {
        List<Object> values = jdbcTemplate.queryForList(query, Object.class);
        if (!values.isEmpty()) {
            String formatted = values.stream()
                    .map(v -> v instanceof String ? "'" + v + "'" : String.valueOf(v))
                    .limit(20)
                    .collect(Collectors.joining(", "));
            target.append("- ").append(label).append(": ").append(formatted).append("\n");
        }
    }
}
