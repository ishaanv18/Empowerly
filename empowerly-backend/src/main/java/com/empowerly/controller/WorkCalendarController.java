package com.empowerly.controller;

import com.empowerly.service.WorkCalendarService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Everyone may see the calendar. Only HR and admins may change it. */
@RestController
@RequestMapping("/api/calendar")
@RequiredArgsConstructor
public class WorkCalendarController {

    private final WorkCalendarService calendar;

    @GetMapping
    public WorkCalendarService.View view() {
        return calendar.view();
    }

    @PutMapping("/days-off")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public WorkCalendarService.View daysOff(@RequestBody Map<DayOfWeek, List<Integer>> daysOff, Authentication who) {
        return calendar.setDaysOff(daysOff, who.getName());
    }

    @PutMapping("/holidays/{date}")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public WorkCalendarService.View addHoliday(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody Map<String, String> body, Authentication who) {
        return calendar.addHoliday(date, body.get("name"), who.getName());
    }

    @DeleteMapping("/holidays/{date}")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public WorkCalendarService.View removeHoliday(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date, Authentication who) {
        return calendar.removeHoliday(date, who.getName());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> refused(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
