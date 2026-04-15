package com.example.logging.service;

import com.example.logging.entity.LogEntry;
import com.example.logging.repository.LogEntryRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("LogEntryService - save")
class LogEntryServiceSaveTest {

    @Mock
    private LogEntryRepository repository;

    @InjectMocks
    private LogEntryService service;

    @Test
    @DisplayName("throws IllegalArgumentException when logEntry is null")
    void throwsIllegalArgumentException_whenLogEntryIsNull() {
        assertThatThrownBy(() -> service.save(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("LogEntry must not be null");

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("delegates to repository when logEntry is valid")
    void delegatesToRepository_whenLogEntryIsValid() {
        var logEntry = new LogEntry("INFO", "test message", "auth-service");
        when(repository.save(logEntry)).thenReturn(logEntry);

        var result = service.save(logEntry);

        assertThat(result).isSameAs(logEntry);
        verify(repository, times(1)).save(logEntry);
    }
}
