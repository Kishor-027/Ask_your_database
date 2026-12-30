
package com.example.naturallanguagesql.dto;

public class QueryRequest {

    private String question;
    private String userId;

    public QueryRequest() {
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }
}
