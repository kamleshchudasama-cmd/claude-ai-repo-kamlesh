package com.example.logging.service;

import com.example.logging.entity.LogEntry;
import com.example.logging.repository.LogEntryRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class LogExportService {

    private final LogEntryRepository repository;
    private final ObjectMapper objectMapper;

    public LogExportService(LogEntryRepository repository) {
        this.repository = repository;
        this.objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    public byte[] exportAsCsv(String level, String source, LocalDateTime from, LocalDateTime to) {
        List<LogEntry> logs = repository.findByFilters(level, source, from, to);
        String header = "id,level,message,source,createdAt";
        String rows = logs.stream()
            .map(log -> String.join(",",
                String.valueOf(log.getId()),
                escapeCsv(log.getLevel()),
                escapeCsv(log.getMessage()),
                escapeCsv(log.getSource()),
                String.valueOf(log.getCreatedAt())))
            .collect(Collectors.joining("\n"));
        return (header + "\n" + rows).getBytes();
    }

    public byte[] exportAsJson(String level, String source, LocalDateTime from, LocalDateTime to) {
        List<LogEntry> logs = repository.findByFilters(level, source, from, to);
        try {
            return objectMapper.writeValueAsBytes(logs);
        } catch (IOException e) {
            throw new RuntimeException("Failed to serialize logs to JSON", e);
        }
    }

    private String escapeCsv(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
