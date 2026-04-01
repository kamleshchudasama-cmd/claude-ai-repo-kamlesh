package com.example.logging.controller;

import com.example.logging.service.LogExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/logs/export")
public class LogExportController {

    private final LogExportService exportService;

    public LogExportController(LogExportService exportService) {
        this.exportService = exportService;
    }

    // GET /api/logs/export?format=csv&level=ERROR&source=AuthService&from=...&to=...
    @GetMapping
    public ResponseEntity<byte[]> export(
            @RequestParam(defaultValue = "csv") String format,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) LocalDateTime from,
            @RequestParam(required = false) LocalDateTime to) {

        record ExportResult(byte[] content, String filename, MediaType mediaType) {}

        var result = switch (format.toLowerCase()) {
            case "json" -> new ExportResult(
                exportService.exportAsJson(level, source, from, to),
                "logs.json",
                MediaType.APPLICATION_JSON
            );
            default -> new ExportResult(
                exportService.exportAsCsv(level, source, from, to),
                "logs.csv",
                MediaType.parseMediaType("text/csv")
            );
        };

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + result.filename() + "\"")
                .contentType(result.mediaType())
                .contentLength(result.content().length)
                .body(result.content());
    }
}
