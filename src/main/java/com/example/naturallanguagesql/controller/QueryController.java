package com.example.naturallanguagesql.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.naturallanguagesql.dto.GeminiSqlResult;
import com.example.naturallanguagesql.dto.QueryRequest;
import com.example.naturallanguagesql.dto.QueryResponse;
import com.example.naturallanguagesql.entity.QueryHistory;
import com.example.naturallanguagesql.repository.QueryHistoryRepository;
import com.example.naturallanguagesql.service.GeminiService;
import com.example.naturallanguagesql.service.SchemaService;
import com.example.naturallanguagesql.service.SqlExecutionException;
import com.example.naturallanguagesql.service.SqlExecutionService;

@RestController
public class QueryController {

    private static final int MAX_USER_ID_LENGTH = 100;

    private final GeminiService geminiService;
    private final SchemaService schemaService;
    private final SqlExecutionService sqlExecutionService;
    private final QueryHistoryRepository historyRepository;

    public QueryController(
            GeminiService geminiService,
            SchemaService schemaService,
            SqlExecutionService sqlExecutionService,
            QueryHistoryRepository historyRepository) {
        this.geminiService = geminiService;
        this.schemaService = schemaService;
        this.sqlExecutionService = sqlExecutionService;
        this.historyRepository = historyRepository;
    }

    @PostMapping("/query")
    public ResponseEntity<QueryResponse> executeQuery(
            @RequestBody(required = false) QueryRequest request) {

        if (request == null
                || request.getQuestion() == null
                || request.getQuestion().isBlank()) {
            return ResponseEntity.badRequest().body(
                    new QueryResponse(
                            request == null ? null : request.getQuestion(),
                            "",
                            "Please provide a question.",
                            List.of(),
                            "INVALID_REQUEST"
                    )
            );
        }

        String question = request.getQuestion().trim();
        String userId = request.getUserId();

        if (userId == null || userId.isBlank()) {
            userId = "anonymous";
        } else {
            userId = userId.trim();
            if (userId.length() > MAX_USER_ID_LENGTH) {
                return ResponseEntity.badRequest().body(
                        new QueryResponse(
                                question,
                                "",
                                "userId must not exceed 100 characters.",
                                List.of(),
                                "INVALID_REQUEST"
                        )
                );
            }
        }

        String sql = "";
        String explanation = "";

        try {
            String schema = schemaService.buildPromptSchema();
            GeminiSqlResult generated =
                    geminiService.generateStructuredSql(question, schema);

            sql = generated.sql();
            explanation = generated.explanation();

            if (sql == null || sql.isBlank()) {
                saveHistory(userId, question, "", "NOT_ANSWERABLE");

                return ResponseEntity.ok(
                        new QueryResponse(
                                question,
                                "",
                                explanation,
                                List.of(),
                                "NOT_ANSWERABLE"
                        )
                );
            }

            List<Map<String, Object>> rows;
            try {
                rows = sqlExecutionService.executeSelect(sql);
            } catch (SqlExecutionException firstError) {
                // One self-correction attempt if H2 rejected the generated SQL
                String shortError = summarizeDbError(firstError.getMessage());
                GeminiSqlResult corrected = geminiService.generateCorrectedSql(
                        question,
                        schema,
                        sql,
                        shortError
                );

                sql = corrected.sql();
                explanation = corrected.explanation();

                if (sql == null || sql.isBlank()) {
                    saveHistory(userId, question, "", "NOT_ANSWERABLE");

                    return ResponseEntity.ok(
                            new QueryResponse(
                                    question,
                                    "",
                                    explanation,
                                    List.of(),
                                    "NOT_ANSWERABLE"
                            )
                    );
                }

                rows = sqlExecutionService.executeSelect(sql);
            }

            saveHistory(userId, question, sql, "SUCCESS");

            return ResponseEntity.ok(
                    new QueryResponse(
                            question,
                            sql,
                            explanation,
                            rows,
                            "SUCCESS"
                    )
            );

        } catch (IllegalArgumentException ex) {
            saveHistory(userId, question, sql, "REJECTED");

            return ResponseEntity.badRequest().body(
                    new QueryResponse(
                            question,
                            sql,
                            ex.getMessage(),
                            List.of(),
                            "REJECTED"
                    )
            );

        } catch (SqlExecutionException ex) {
            saveHistory(userId, question, sql, "ERROR");

            return ResponseEntity.status(422).body(
                    new QueryResponse(
                            question,
                            sql,
                            "Generated SQL could not be executed against the database schema.",
                            List.of(),
                            "ERROR"
                    )
            );

        } catch (IllegalStateException ex) {
            saveHistory(userId, question, sql, "ERROR");

            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(
                    new QueryResponse(
                            question,
                            sql,
                            "SQL generation failed. Check the Gemini configuration and application logs.",
                            List.of(),
                            "ERROR"
                    )
            );

        } catch (Exception ex) {
            saveHistory(userId, question, sql, "ERROR");

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    new QueryResponse(
                            question,
                            sql,
                            "Query execution failed. Check the application logs.",
                            List.of(),
                            "ERROR"
                    )
            );
        }
    }

    @GetMapping("/history")
    public List<QueryHistory> getHistory(
            @RequestParam(required = false) String userId) {

        if (userId != null && !userId.isBlank()) {
            return historyRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId.trim());
        }

        return historyRepository.findAllByOrderByCreatedAtDescIdDesc();
    }

    private void saveHistory(
            String userId,
            String question,
            String sql,
            String status) {

        historyRepository.save(
                new QueryHistory(userId, question, sql, status)
        );
    }

    private String summarizeDbError(String message) {
        if (message == null || message.isBlank()) {
            return "Unknown SQL error";
        }
        String firstLine = message.split("\\R", 2)[0];
        return firstLine.length() > 300 ? firstLine.substring(0, 300) : firstLine;
    }
}
