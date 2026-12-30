package com.example.naturallanguagesql;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.naturallanguagesql.service.SchemaService;

@RestController
public class SchemaController {

    private final SchemaService schemaService;

    public SchemaController(SchemaService schemaService) {
        this.schemaService = schemaService;
    }

    @GetMapping("/schema")
    public List<Map<String, Object>> getSchema() {
        return schemaService.getAllowedSchemaRows();
    }
}
