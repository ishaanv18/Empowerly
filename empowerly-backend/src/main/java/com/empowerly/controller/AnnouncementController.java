package com.empowerly.controller;

import com.empowerly.model.Announcement;
import com.empowerly.model.User;
import com.empowerly.service.AnnouncementService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Everyone reads the news meant for them. Only HR and admins may post or delete it. */
@RestController
@RequestMapping("/api/announcements")
@RequiredArgsConstructor
public class AnnouncementController {

    private final AnnouncementService announcements;

    public record Draft(String title, String text, User.Department department) {
    }

    @GetMapping
    public List<Announcement> view(Authentication who) {
        return announcements.view(who.getName());
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public Announcement post(@RequestBody Draft draft, Authentication who) {
        return announcements.post(draft.title(), draft.text(), draft.department(), who.getName());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public void remove(@PathVariable String id, Authentication who) {
        announcements.remove(id, who.getName());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> refused(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
