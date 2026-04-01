package com.example.logging.repository;

import com.example.logging.entity.LogEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface LogEntryRepository extends JpaRepository<LogEntry, Long> {

    // Find all logs by level (e.g. INFO, ERROR)
    List<LogEntry> findByLevelIgnoreCase(String level);

    // Find all logs by source
    List<LogEntry> findBySourceIgnoreCase(String source);

    // Find logs containing keyword in message
    List<LogEntry> findByMessageContainingIgnoreCase(String keyword);

    // Find logs between two timestamps
    List<LogEntry> findByCreatedAtBetween(LocalDateTime from, LocalDateTime to);

    // Find latest N logs ordered by date
    List<LogEntry> findTop10ByOrderByCreatedAtDesc();

    // Count logs by level
    @Query("SELECT l.level, COUNT(l) FROM LogEntry l GROUP BY l.level")
    List<Object[]> countByLevel();

    // Find logs by level and source
    @Query("SELECT l FROM LogEntry l WHERE (:level IS NULL OR UPPER(l.level) = UPPER(:level)) AND (:source IS NULL OR UPPER(l.source) = UPPER(:source)) ORDER BY l.createdAt DESC")
    List<LogEntry> findByLevelAndSource(@Param("level") String level, @Param("source") String source);

    // Find logs with all optional filters combined (used for export)
    @Query("SELECT l FROM LogEntry l WHERE " +
           "(:level IS NULL OR UPPER(l.level) = UPPER(:level)) AND " +
           "(:source IS NULL OR UPPER(l.source) = UPPER(:source)) AND " +
           "(:from IS NULL OR l.createdAt >= :from) AND " +
           "(:to IS NULL OR l.createdAt <= :to) " +
           "ORDER BY l.createdAt DESC")
    List<LogEntry> findByFilters(@Param("level") String level, @Param("source") String source,
                                 @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
