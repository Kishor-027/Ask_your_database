package com.example.naturallanguagesql.controller;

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
import com.example.naturallanguagesql.service.GeminiService;
import com.example.naturallanguagesql.service.SchemaService;

@RestController
public class GeminiTestController {

    private final GeminiService geminiService;
    private final SchemaService schemaService;

    public GeminiTestController(GeminiService geminiService, SchemaService schemaService) {
        this.geminiService = geminiService;
        this.schemaService = schemaService;
    }

    @GetMapping("/ai-test")
    public ResponseEntity<?> testGemini(
            @RequestParam(defaultValue = "List all students") String question) {
        return handleTestRequest(question);
    }

    @PostMapping("/ai-test")
    public ResponseEntity<?> testGeminiPost(@RequestBody(required = false) QueryRequest request) {
        if (request == null || request.getQuestion() == null || request.getQuestion().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Question must not be empty."));
        }

        return handleTestRequest(request.getQuestion());
    }

    private ResponseEntity<?> handleTestRequest(String rawQuestion) {
        if (rawQuestion == null || rawQuestion.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Question must not be empty."));
        }

        String question = rawQuestion.trim();
        try {
            String schema = schemaService.buildPromptSchema();
            GeminiSqlResult result = geminiService.generateStructuredSql(question, schema);
            return ResponseEntity.ok(Map.of(
                    "question", question,
                    "sql", result.sql(),
                    "explanation", result.explanation()
            ));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of(
                            "question", question,
                            "error", ex.getMessage()
                    ));
        }
    }
}
