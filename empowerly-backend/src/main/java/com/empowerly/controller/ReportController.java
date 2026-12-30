package com.empowerly.controller;

import com.empowerly.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** Everyone's attendance and pay for a month, so only for HR and admins. */
@RestController
@RequestMapping("/api/reports/{year}/{month}")
@PreAuthorize("hasAnyRole('HR', 'ADMIN')")
@RequiredArgsConstructor
public class ReportController {

    private static final MediaType EXCEL = MediaType
            .parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReportService reports;

    @GetMapping
    public ReportService.Report view(@PathVariable int year, @PathVariable int month) {
        return reports.month(year, month);
    }

    @GetMapping("/excel")
    public ResponseEntity<byte[]> excel(@PathVariable int year, @PathVariable int month, Authentication who) {
        return ResponseEntity.ok().contentType(EXCEL).body(reports.excel(year, month, who.getName()));
    }

    @GetMapping("/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable int year, @PathVariable int month, Authentication who) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).body(reports.pdf(year, month, who.getName()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> refused(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
