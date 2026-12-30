package com.example.naturallanguagesql.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.example.naturallanguagesql.dto.QueryResponse;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<QueryResponse> handleMalformedJson() {
        return ResponseEntity.badRequest().body(
                new QueryResponse(
                        null,
                        "",
                        "Invalid JSON request body.",
                        List.of(),
                        "INVALID_REQUEST"
                )
        );
    }
}
