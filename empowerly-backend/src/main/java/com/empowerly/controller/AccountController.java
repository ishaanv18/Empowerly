package com.empowerly.controller;

import com.empowerly.service.MfaService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Supplier;

/** What people manage about their own sign-in. Always acts on the signed-in person. */
@RestController
@RequestMapping("/api/account/mfa")
@RequiredArgsConstructor
public class AccountController {

    private final MfaService mfa;

    @GetMapping
    public ResponseEntity<?> status(Authentication me) {
        return answer(() -> mfa.status(me.getName()));
    }

    @PostMapping("/setup")
    public ResponseEntity<?> setup(@RequestBody Map<String, String> body, Authentication me) {
        return answer(() -> mfa.begin(me.getName(), body.get("password")));
    }

    @PostMapping("/enable")
    public ResponseEntity<?> enable(@RequestBody Map<String, String> body, Authentication me) {
        return answer(() -> Map.of("recoveryCodes", mfa.enable(me.getName(), body.get("code"))));
    }

    @PostMapping("/recovery-codes")
    public ResponseEntity<?> recoveryCodes(@RequestBody Map<String, String> body, Authentication me) {
        return answer(() -> Map.of("recoveryCodes",
                mfa.replaceRecoveryCodes(me.getName(), body.get("password"), body.get("code"))));
    }

    @PostMapping("/disable")
    public ResponseEntity<?> disable(@RequestBody Map<String, String> body, Authentication me) {
        return answer(() -> {
            mfa.disable(me.getName(), body.get("password"), body.get("code"));
            return Map.of("message", "Two-step sign-in is off");
        });
    }

    private static ResponseEntity<?> answer(Supplier<Object> work) {
        try {
            return ResponseEntity.ok(work.get());
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }
}
