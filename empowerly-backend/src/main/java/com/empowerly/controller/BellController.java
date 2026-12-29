package com.empowerly.controller;

import com.empowerly.service.BellService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/** Always the notifications of whoever is signed in. */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class BellController {

    private final BellService bell;

    public record Seen(LocalDateTime upTo) {
    }

    @GetMapping
    public BellService.View view(Authentication who) {
        return bell.view(who.getName());
    }

    @PostMapping("/read")
    public BellService.View read(@RequestBody Seen seen, Authentication who) {
        if (seen.upTo() != null) {
            bell.read(who.getName(), seen.upTo());
        }
        return bell.view(who.getName());
    }
}
