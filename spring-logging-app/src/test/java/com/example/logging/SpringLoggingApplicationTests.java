package com.example.logging;

import com.example.logging.entity.LogEntry;
import com.example.logging.repository.LogEntryRepository;
import com.example.logging.service.LogEntryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class SpringLoggingApplicationTests {

    @Autowired
    private LogEntryRepository repository;

    @Autowired
    private LogEntryService service;

    @Test
    void contextLoads() {
    }

    @Test
    void testSaveAndFindLog() {
        LogEntry log = new LogEntry("INFO", "Test message", "TestService");
        LogEntry saved = repository.save(log);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getLevel()).isEqualTo("INFO");
    }

    @Test
    void testFindByLevel() {
        repository.save(new LogEntry("ERROR", "Something broke", "TestService"));
        List<LogEntry> errors = service.findByLevel("ERROR");
        assertThat(errors).isNotEmpty();
        assertThat(errors).allMatch(l -> l.getLevel().equalsIgnoreCase("ERROR"));
    }

    @Test
    void testSearchByKeyword() {
        repository.save(new LogEntry("INFO", "User login successful", "AuthService"));
        List<LogEntry> results = service.search("login");
        assertThat(results).isNotEmpty();
    }
}
