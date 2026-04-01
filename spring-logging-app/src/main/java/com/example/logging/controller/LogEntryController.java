package com.example.logging.controller;

import com.example.logging.entity.LogEntry;
import com.example.logging.service.LogEntryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/logs")
public class LogEntryController {

    private final LogEntryService service;

    public LogEntryController(LogEntryService service) {
        this.service = service;
    }

    // POST /api/logs — create a new log entry
    @PostMapping
    public ResponseEntity<LogEntry> create(@Valid @RequestBody LogEntry logEntry) {
        LogEntry saved = service.save(logEntry);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    // GET /api/logs — get all log entries
    @GetMapping
    public ResponseEntity<List<LogEntry>> getAll() {
        return ResponseEntity.ok(service.findAll());
    }

    // GET /api/logs/{id} — get a single log entry by ID
    @GetMapping("/{id}")
    public ResponseEntity<LogEntry> getById(@PathVariable Long id) {
        return ResponseEntity.ok(service.findById(id));
    }

    // GET /api/logs/recent — get latest 10 log entries
    @GetMapping("/recent")
    public ResponseEntity<List<LogEntry>> getRecent() {
        return ResponseEntity.ok(service.findRecent());
    }

    // GET /api/logs/level/{level} — filter by level (INFO, ERROR, WARN, DEBUG)
    @GetMapping("/level/{level}")
    public ResponseEntity<List<LogEntry>> getByLevel(@PathVariable String level) {
        return ResponseEntity.ok(service.findByLevel(level));
    }

    // GET /api/logs/source/{source} — filter by source
    @GetMapping("/source/{source}")
    public ResponseEntity<List<LogEntry>> getBySource(@PathVariable String source) {
        return ResponseEntity.ok(service.findBySource(source));
    }

    // GET /api/logs/search?keyword=xyz — search in message
    @GetMapping("/search")
    public ResponseEntity<List<LogEntry>> search(@RequestParam String keyword) {
        return ResponseEntity.ok(service.search(keyword));
    }

    // GET /api/logs/filter?level=ERROR&source=AuthService — filter by level and/or source
    @GetMapping("/filter")
    public ResponseEntity<List<LogEntry>> filter(
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String source) {
        return ResponseEntity.ok(service.findByLevelAndSource(level, source));
    }

    // GET /api/logs/range?from=2024-01-01T00:00:00&to=2024-12-31T23:59:59
    @GetMapping("/range")
    public ResponseEntity<List<LogEntry>> getByRange(
            @RequestParam LocalDateTime from,
            @RequestParam LocalDateTime to) {
        return ResponseEntity.ok(service.findByDateRange(from, to));
    }

    // GET /api/logs/stats — count of logs grouped by level
    @GetMapping("/stats")
    public ResponseEntity<Map<String, Long>> getStats() {
        return ResponseEntity.ok(service.getCountByLevel());
    }

    // PATCH /api/logs/{id} — partially update a log entry by ID
    @PatchMapping("/{id}")
    public ResponseEntity<LogEntry> partialUpdate(@PathVariable Long id, @RequestBody LogEntry logEntry) {
        return ResponseEntity.ok(service.partialUpdateById(id, logEntry));
    }

    // PUT /api/logs/{id} — update an existing log entry by ID
    @PutMapping("/{id}")
    public ResponseEntity<LogEntry> update(@PathVariable Long id, @Valid @RequestBody LogEntry logEntry) {
        return ResponseEntity.ok(service.updateById(id, logEntry));
    }

    // DELETE /api/logs/{id} — delete a log entry by ID
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteById(@PathVariable Long id) {
        service.deleteById(id);
        return ResponseEntity.noContent().build();
    }

    // DELETE /api/logs — delete all log entries
    @DeleteMapping
    public ResponseEntity<Void> deleteAll() {
        service.deleteAll();
        return ResponseEntity.noContent().build();
    }
}
