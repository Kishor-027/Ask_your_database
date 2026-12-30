
package com.example.naturallanguagesql.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.naturallanguagesql.entity.QueryHistory;

public interface QueryHistoryRepository
        extends JpaRepository<QueryHistory, Long> {

    List<QueryHistory> findAllByOrderByCreatedAtDescIdDesc();

    List<QueryHistory> findByUserIdOrderByCreatedAtDescIdDesc(String userId);
}
