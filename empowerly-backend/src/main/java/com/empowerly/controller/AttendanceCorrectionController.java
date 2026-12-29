package com.empowerly.controller;

import com.empowerly.model.AttendanceCorrection;
import com.empowerly.service.AttendanceCorrectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/attendance/corrections")
@RequiredArgsConstructor
public class AttendanceCorrectionController {

    private final AttendanceCorrectionService corrections;

    @PostMapping
    public AttendanceCorrection ask(@RequestBody AttendanceCorrectionService.Request request, Authentication who) {
        return corrections.ask(who.getName(), request);
    }

    @GetMapping("/mine")
    public List<AttendanceCorrection> mine(Authentication who) {
        return corrections.mine(who.getName());
    }

    @DeleteMapping("/{id}")
    public Map<String, String> withdraw(@PathVariable String id, Authentication who) {
        corrections.withdraw(id, who.getName());
        return Map.of("message", "Request withdrawn");
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public List<AttendanceCorrection> all() {
        return corrections.all();
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public AttendanceCorrection approve(@PathVariable String id, @RequestBody Map<String, String> body, Authentication who) {
        return corrections.answer(id, who.getName(), true, body.get("remarks"));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public AttendanceCorrection reject(@PathVariable String id, @RequestBody Map<String, String> body, Authentication who) {
        return corrections.answer(id, who.getName(), false, body.get("remarks"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> refused(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
