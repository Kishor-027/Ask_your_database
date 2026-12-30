package com.example.naturallanguagesql.service;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
public class SqlExecutionService {

    private static final int MAX_ROWS = 100;
    private static final int QUERY_TIMEOUT_SECONDS = 5;
    private static final String READONLY_USER = "NL_READONLY";

    private static final Set<String> ALLOWED_TABLES =
            Set.of("STUDENTS", "COURSES", "MARKS");

    private static final Set<String> SQL_KEYWORDS_AFTER_TABLE = Set.of(
            "WHERE", "GROUP", "HAVING", "ORDER", "LIMIT", "FETCH",
            "OFFSET", "UNION", "INTERSECT", "EXCEPT", "ON", "USING",
            "INNER", "LEFT", "RIGHT", "FULL", "CROSS", "NATURAL", "JOIN", "AS"
    );

    private static final Pattern SELECT_START_PATTERN =
            Pattern.compile("(?i)^SELECT\\b");

    private static final Pattern FROM_CLAUSE_PATTERN =
            Pattern.compile("(?is)\\bFROM\\s+(.*?)(?=\\b(?:WHERE|GROUP\\s+BY|HAVING|ORDER\\s+BY|LIMIT|FETCH|OFFSET|UNION|INTERSECT|EXCEPT)\\b|\\)|$)");

    private static final Pattern JOIN_TABLE_PATTERN =
            Pattern.compile("(?i)\\bJOIN\\s+([A-Z_][A-Z0-9_$.]*)");

    private static final Pattern BLOCKED_PATTERN = Pattern.compile(
            "(?i)\\b(INSERT|UPDATE|DELETE|MERGE|DROP|ALTER|CREATE|"
            + "TRUNCATE|GRANT|REVOKE|CALL|EXEC|EXECUTE|"
            + "RUNSCRIPT|SCRIPT|CSVREAD|CSVWRITE|FILE_READ|FILE_WRITE|"
            + "BACKUP|SHUTDOWN|SET|COMMIT|ROLLBACK|INTO|TABLE|"
            + "INFORMATION_SCHEMA|PG_CATALOG|QUERY_HISTORY)\\b"
    );

    private static final Pattern LIMIT_PATTERN =
            Pattern.compile("(?i)\\bLIMIT\\s+(\\d+)\\b");

    private static final Pattern FETCH_PATTERN =
            Pattern.compile("(?i)\\bFETCH\\s+(FIRST|NEXT)\\s+(\\d+)\\s+(ROW|ROWS)\\s+ONLY\\b");

    private static final Pattern SINGLE_QUOTED_STRING_PATTERN =
            Pattern.compile("'(?:''|[^'])*'");

    private final DataSource adminDataSource;
    private final String readOnlyPassword;

    private volatile boolean readOnlyUserReady = false;
    private volatile String jdbcUrl;

    public SqlExecutionService(DataSource adminDataSource) {
        this.adminDataSource = adminDataSource;
        byte[] randomBytes = new byte[24];
        new SecureRandom().nextBytes(randomBytes);
        this.readOnlyPassword = HexFormat.of().formatHex(randomBytes);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initializeReadOnlyUser() {
        ensureReadOnlyUser();
    }

    public List<Map<String, Object>> executeSelect(String sql) {
        String normalizedSql = validateSql(sql);
        String executableSql = enforceRowLimit(normalizedSql);

        ensureReadOnlyUser();

        List<Map<String, Object>> rows = new ArrayList<>();

        try (Connection connection =
                     DriverManager.getConnection(jdbcUrl, READONLY_USER, readOnlyPassword)) {
            connection.setReadOnly(true);

            try (Statement statement = connection.createStatement()) {
                statement.setMaxRows(MAX_ROWS);
                statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);

                try (ResultSet resultSet = statement.executeQuery(executableSql)) {
                    ResultSetMetaData metaData = resultSet.getMetaData();
                    int columnCount = metaData.getColumnCount();

                    while (resultSet.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= columnCount; i++) {
                            row.put(metaData.getColumnLabel(i), resultSet.getObject(i));
                        }
                        rows.add(row);
                    }
                }
            }
        } catch (SQLException ex) {
            throw new SqlExecutionException(
                    ex.getMessage(),
                    ex
            );
        }

        return rows;
    }

    String validateSql(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("SQL cannot be empty.");
        }

        String normalized = sql.trim();

        if (normalized.contains("--")
                || normalized.contains("/*")
                || normalized.contains("*/")) {
            throw new IllegalArgumentException(
                    "SQL comments are not allowed."
            );
        }

        // Allow stripping a single trailing semicolon produced by LLMs;
        // any remaining semicolon indicates multiple statements and is rejected.
        if (normalized.endsWith(";")) {
            normalized = normalized.substring(0, normalized.length() - 1).trim();
        }

        if (!SELECT_START_PATTERN.matcher(normalized).find()) {
            throw new IllegalArgumentException(
                    "Only SELECT queries are allowed."
            );
        }

        if (normalized.contains(";")) {
            throw new IllegalArgumentException(
                    "Multiple statements are not allowed."
            );
        }

        if (normalized.contains("@")) {
            throw new IllegalArgumentException(
                    "Database variables are not allowed."
            );
        }

        if (normalized.contains("\"")) {
            throw new IllegalArgumentException(
                    "Quoted SQL identifiers are not allowed."
            );
        }

        // Remove string literal contents so values like 'SET' or 'TABLE' don't trigger false blocks,
        // while keeping structural SQL intact for table and keyword validation.
        String structuralSql = SINGLE_QUOTED_STRING_PATTERN.matcher(normalized).replaceAll("''");
        String upper = structuralSql.toUpperCase(Locale.ROOT);

        if (BLOCKED_PATTERN.matcher(structuralSql).find()) {
            throw new IllegalArgumentException(
                    "The SQL contains a prohibited keyword or resource."
            );
        }

        if (upper.contains("INFORMATION_SCHEMA")
                || upper.contains("PG_CATALOG")
                || upper.contains("QUERY_HISTORY")) {
            throw new IllegalArgumentException(
                    "System tables and query history cannot be accessed."
            );
        }

        boolean foundAnyTable = validateReferencedTables(structuralSql);
        if (!foundAnyTable) {
            throw new IllegalArgumentException(
                    "Query must reference at least one allowed table."
            );
        }

        return normalized;
    }

    private boolean validateReferencedTables(String structuralSql) {
        boolean foundTable = false;

        // Validate every table in JOIN clauses
        Matcher joinMatcher = JOIN_TABLE_PATTERN.matcher(structuralSql);
        while (joinMatcher.find()) {
            validateTableName(joinMatcher.group(1));
            foundTable = true;
        }

        // Validate every table in FROM clauses (including comma-separated joins)
        Matcher fromMatcher = FROM_CLAUSE_PATTERN.matcher(structuralSql);
        while (fromMatcher.find()) {
            String fromBody = fromMatcher.group(1).trim();
            if (fromBody.isEmpty()) {
                continue;
            }

            // Skip subquery openings; inner SELECT has its own FROM clause matched separately
            if (fromBody.startsWith("(")) {
                continue;
            }

            String[] commaParts = fromBody.split(",");
            for (String part : commaParts) {
                String trimmed = part.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("(")) {
                    continue;
                }

                String firstToken = trimmed.split("\\s+")[0];
                if (SQL_KEYWORDS_AFTER_TABLE.contains(firstToken.toUpperCase(Locale.ROOT))) {
                    continue;
                }

                validateTableName(firstToken);
                foundTable = true;
            }
        }

        return foundTable;
    }

    private void validateTableName(String rawTableName) {
        String table = rawTableName.toUpperCase(Locale.ROOT);

        // Allow explicit PUBLIC.<ALLOWED_TABLE> only; reject all other schemas
        if (table.startsWith("PUBLIC.")) {
            table = table.substring("PUBLIC.".length());
        } else if (table.contains(".")) {
            throw new IllegalArgumentException(
                    "Access to table '" + rawTableName + "' is not allowed."
            );
        }

        if (!ALLOWED_TABLES.contains(table)) {
            throw new IllegalArgumentException(
                    "Access to table '" + rawTableName + "' is not allowed."
            );
        }
    }

    String enforceRowLimit(String sql) {
        Matcher limitMatcher = LIMIT_PATTERN.matcher(sql);
        if (limitMatcher.find()) {
            int requested = parseLimitSafely(limitMatcher.group(1));
            if (requested > MAX_ROWS) {
                return sql.substring(0, limitMatcher.start(1))
                        + MAX_ROWS
                        + sql.substring(limitMatcher.end(1));
            }
            return sql;
        }

        Matcher fetchMatcher = FETCH_PATTERN.matcher(sql);
        if (fetchMatcher.find()) {
            int requested = parseLimitSafely(fetchMatcher.group(2));
            if (requested > MAX_ROWS) {
                return sql.substring(0, fetchMatcher.start(2))
                        + MAX_ROWS
                        + sql.substring(fetchMatcher.end(2));
            }
            return sql;
        }

        return sql + " LIMIT " + MAX_ROWS;
    }

    private int parseLimitSafely(String digits) {
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException ex) {
            return MAX_ROWS + 1;
        }
    }

    private synchronized void ensureReadOnlyUser() {
        if (readOnlyUserReady) {
            return;
        }

        try (Connection admin = adminDataSource.getConnection();
             Statement statement = admin.createStatement()) {
            this.jdbcUrl = admin.getMetaData().getURL();

            statement.execute(
                    "CREATE USER IF NOT EXISTS " + READONLY_USER
                    + " PASSWORD '" + readOnlyPassword + "'"
            );
            statement.execute(
                    "ALTER USER " + READONLY_USER
                    + " SET PASSWORD '" + readOnlyPassword + "'"
            );
            statement.execute("GRANT SELECT ON PUBLIC.STUDENTS TO " + READONLY_USER);
            statement.execute("GRANT SELECT ON PUBLIC.COURSES TO " + READONLY_USER);
            statement.execute("GRANT SELECT ON PUBLIC.MARKS TO " + READONLY_USER);

            this.readOnlyUserReady = true;
        } catch (SQLException ex) {
            throw new IllegalStateException(
                    "Failed to configure restricted read-only H2 user.",
                    ex
            );
        }
    }
}
