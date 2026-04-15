package com.example.logging.service;

import com.example.logging.entity.LogEntry;
import com.example.logging.exception.ResourceNotFoundException;
import com.example.logging.repository.LogEntryRepository;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class LogEntryService {

    private final LogEntryRepository repository;

    public LogEntryService(LogEntryRepository repository) {
        this.repository = repository;
    }

    public LogEntry save(@NonNull LogEntry logEntry) {
        return repository.save(logEntry);
    }

    public List<LogEntry> findAll() {
        return repository.findAll();
    }

    public LogEntry findById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Log entry not found with id: " + id));
    }

    public List<LogEntry> findByLevel(String level) {
        return repository.findByLevelIgnoreCase(level);
    }

    public List<LogEntry> findBySource(String source) {
        return repository.findBySourceIgnoreCase(source);
    }

    public List<LogEntry> search(String keyword) {
        return repository.findByMessageContainingIgnoreCase(keyword);
    }

    public List<LogEntry> findRecent() {
        return repository.findTop10ByOrderByCreatedAtDesc();
    }

    public List<LogEntry> findByDateRange(LocalDateTime from, LocalDateTime to) {
        return repository.findByCreatedAtBetween(from, to);
    }

    public List<LogEntry> findByLevelAndSource(String level, String source) {
        return repository.findByLevelAndSource(level, source);
    }

    public Map<String, Long> getCountByLevel() {
        return repository.countByLevel()
                .stream()
                .collect(Collectors.toMap(
                        row -> (String) row[0],
                        row -> (Long) row[1]
                ));
    }

    public LogEntry partialUpdateById(Long id, LogEntry updates) {
        LogEntry existing = findById(id);
        if (Objects.nonNull(updates.getLevel())) existing.setLevel(updates.getLevel());
        if (Objects.nonNull(updates.getMessage())) existing.setMessage(updates.getMessage());
        if (Objects.nonNull(updates.getSource())) existing.setSource(updates.getSource());
        return repository.save(existing);
    }

    public LogEntry updateById(Long id, LogEntry updates) {
        LogEntry existing = findById(id);
        existing.setLevel(updates.getLevel());
        existing.setMessage(updates.getMessage());
        existing.setSource(updates.getSource());
        return repository.save(existing);
    }

    public void deleteById(Long id) {
        findById(id); // throws ResourceNotFoundException if not found
        repository.deleteById(id);
    }

    public void deleteAll() {
        repository.deleteAll();
    }
}
