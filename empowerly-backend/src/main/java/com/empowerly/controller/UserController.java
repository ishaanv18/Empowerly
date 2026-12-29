package com.empowerly.controller;

import com.empowerly.model.User;
import com.empowerly.repository.UserRepository;
import com.empowerly.service.MfaService;
import com.empowerly.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class UserController {

    private final UserRepository userRepository;
    private final UserService userService;
    private final MfaService mfaService;

    @GetMapping
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public ResponseEntity<List<User>> getAllUsers() {
        List<User> users = userRepository.findAll();
        return ResponseEntity.ok(users);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN') or #id == authentication.name")
    public ResponseEntity<User> getUserById(@PathVariable String id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("User not found"));
        return ResponseEntity.ok(user);
    }

    /**
     * Change someone's role. This is the only way to make a person HR, since sign-up always creates employees.
     */
    @PutMapping("/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> changeRole(
            @PathVariable String id,
            @RequestBody Map<String, String> request,
            Authentication authentication) {
        try {
            User.Role role = User.Role.valueOf(String.valueOf(request.get("role")));
            return ResponseEntity.ok(userService.changeRole(id, role, authentication.getName()));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    /** Lets that manager answer this person's leave and corrections. Leave managerId out to clear it. */
    @PutMapping("/{id}/manager")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public ResponseEntity<?> setManager(
            @PathVariable String id,
            @RequestBody Map<String, String> request,
            Authentication authentication) {
        try {
            return ResponseEntity.ok(userService.setManager(id, request.get("managerId"), authentication.getName()));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    /** Turns off two-step sign-in for someone who lost their phone and recovery codes. */
    @DeleteMapping("/{id}/mfa")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> resetMfa(@PathVariable String id, Authentication authentication) {
        try {
            mfaService.reset(id, authentication.getName());
            return ResponseEntity.ok(Map.of("message", "Two-step sign-in was reset"));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<String> deleteUser(@PathVariable String id) {
        // Use UserService to delete user and all associated data
        userService.deleteUserAndAllData(id);
        return ResponseEntity.ok("User and all associated data deleted successfully");
    }
}
