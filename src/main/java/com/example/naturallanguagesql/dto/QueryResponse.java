
package com.example.naturallanguagesql.dto;

import java.util.List;
import java.util.Map;

public class QueryResponse {

    private String question;
    private String sql;
    private String explanation;
    private List<Map<String, Object>> result;
    private String status;

    public QueryResponse(
            String question,
            String sql,
            String explanation,
            List<Map<String, Object>> result,
            String status) {
        this.question = question;
        this.sql = sql;
        this.explanation = explanation;
        this.result = result;
        this.status = status;
    }

    public String getQuestion() {
        return question;
    }

    public String getSql() {
        return sql;
    }

    public String getExplanation() {
        return explanation;
    }

    public List<Map<String, Object>> getResult() {
        return result;
    }

    public String getStatus() {
        return status;
    }
}
