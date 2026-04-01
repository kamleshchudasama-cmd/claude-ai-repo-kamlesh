package com.example.logging.service;

import com.example.logging.entity.LogEntry;
import com.example.logging.exception.ResourceNotFoundException;
import com.example.logging.repository.LogEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("LogEntryService - partialUpdateById")
class LogEntryServicePartialUpdateTest {

    @Mock
    private LogEntryRepository repository;

    @InjectMocks
    private LogEntryService service;

    record LogEntryFixture(Long id, String level, String message, String source) {
        LogEntry toEntity() {
            var entry = new LogEntry(level, message, source);
            entry.setId(id);
            return entry;
        }
    }

    private LogEntryFixture existing;
    private LogEntry existingEntity;

    @BeforeEach
    void setUp() {
        existing = new LogEntryFixture(1L, "INFO", "Original message", "auth-service");
        existingEntity = existing.toEntity();
    }

    // ─── Happy Path ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("updates all fields when all update values are non-null")
    void updatesAllFields_whenAllNonNull() {
        var updates = new LogEntry("ERROR", "Updated message", "payment-service");

        when(repository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(repository.save(existingEntity)).thenReturn(existingEntity);

        var result = service.partialUpdateById(1L, updates);

        assertThat(result.getLevel()).isEqualTo("ERROR");
        assertThat(result.getMessage()).isEqualTo("Updated message");
        assertThat(result.getSource()).isEqualTo("payment-service");
        verify(repository).save(existingEntity);
    }

    @Test
    @DisplayName("returns saved entity from repository")
    void returnsSavedEntityFromRepository() {
        var updates = new LogEntry("WARN", "New message", "new-source");
        var saved = new LogEntry("WARN", "New message", "new-source");
        saved.setId(1L);

        when(repository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(repository.save(existingEntity)).thenReturn(saved);

        var result = service.partialUpdateById(1L, updates);

        assertThat(result).isSameAs(saved);
    }

    // ─── Partial Updates (conditional branches) ───────────────────────────────

    @Test
    @DisplayName("skips level update when level is null")
    void skipsLevelUpdate_whenLevelIsNull() {
        var updates = new LogEntry(null, "Updated message", "new-source");

        when(repository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(repository.save(existingEntity)).thenReturn(existingEntity);

        var result = service.partialUpdateById(1L, updates);

        assertThat(result.getLevel()).isEqualTo("INFO");
        assertThat(result.getMessage()).isEqualTo("Updated message");
        assertThat(result.getSource()).isEqualTo("new-source");
    }

    @Test
    @DisplayName("skips message update when message is null")
    void skipsMessageUpdate_whenMessageIsNull() {
        var updates = new LogEntry("ERROR", null, "new-source");

        when(repository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(repository.save(existingEntity)).thenReturn(existingEntity);

        var result = service.partialUpdateById(1L, updates);

        assertThat(result.getMessage()).isEqualTo("Original message");
        assertThat(result.getLevel()).isEqualTo("ERROR");
        assertThat(result.getSource()).isEqualTo("new-source");
    }

    @Test
    @DisplayName("skips source update when source is null")
    void skipsSourceUpdate_whenSourceIsNull() {
        var updates = new LogEntry("ERROR", "Updated message", null);

        when(repository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(repository.save(existingEntity)).thenReturn(existingEntity);

        var result = service.partialUpdateById(1L, updates);

        assertThat(result.getSource()).isEqualTo("auth-service");
        assertThat(result.getLevel()).isEqualTo("ERROR");
        assertThat(result.getMessage()).isEqualTo("Updated message");
    }

    // ─── All-null input ───────────────────────────────────────────────────────

    @Test
    @DisplayName("does not modify any field when all update values are null")
    void doesNotModifyAnyField_whenAllUpdatesAreNull() {
        var updates = new LogEntry(null, null, null);

        when(repository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(repository.save(existingEntity)).thenReturn(existingEntity);

        var result = service.partialUpdateById(1L, updates);

        assertThat(result.getLevel()).isEqualTo("INFO");
        assertThat(result.getMessage()).isEqualTo("Original message");
        assertThat(result.getSource()).isEqualTo("auth-service");
        verify(repository).save(existingEntity);
    }

    // ─── Exception Scenarios ─────────────────────────────────────────────────

    @Test
    @DisplayName("throws ResourceNotFoundException when id does not exist")
    void throwsResourceNotFoundException_whenIdNotFound() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        var updates = new LogEntry("ERROR", "msg", "src");

        assertThatThrownBy(() -> service.partialUpdateById(99L, updates))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("does not call save when findById throws")
    void doesNotCallSave_whenEntityNotFound() {
        when(repository.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.partialUpdateById(1L, new LogEntry("INFO", "m", "s")))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(repository, never()).save(any());
    }

    // ─── Boundary / Edge Cases ────────────────────────────────────────────────

    @Test
    @DisplayName("allows empty string values to overwrite existing fields (blank guard missing)")
    void allowsEmptyStringToOverwrite() {
        var updates = new LogEntry("", "", "");

        when(repository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(repository.save(existingEntity)).thenReturn(existingEntity);

        var result = service.partialUpdateById(1L, updates);

        assertThat(result.getLevel()).isEqualTo("");
        assertThat(result.getMessage()).isEqualTo("");
        assertThat(result.getSource()).isEqualTo("");
    }

    @Test
    @DisplayName("calls findById exactly once")
    void callsFindByIdExactlyOnce() {
        var updates = new LogEntry("WARN", "msg", "src");

        when(repository.findById(1L)).thenReturn(Optional.of(existingEntity));
        when(repository.save(existingEntity)).thenReturn(existingEntity);

        service.partialUpdateById(1L, updates);

        verify(repository, times(1)).findById(1L);
    }
}
