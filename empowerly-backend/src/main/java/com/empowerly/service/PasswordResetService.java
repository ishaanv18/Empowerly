package com.empowerly.service;

import com.empowerly.model.PasswordReset;
import com.empowerly.model.User;
import com.empowerly.repository.PasswordResetRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
public class PasswordResetService {

    public static final Duration CODE_LIFE = Duration.ofMinutes(10);
    private static final Logger logger = LoggerFactory.getLogger(PasswordResetService.class);
    // The same rule as SignupRequest
    private static final String STRONG = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&])[A-Za-z\\d@$!%*?&]{8,}$";

    private final UserRepository users;
    private final PasswordResetRepository resets;
    private final PasswordEncoder passwords;
    private final EmailService email;
    private final Attempts attempts;
    private final AuditLogService audit;
    private final SecureRandom random = new SecureRandom();

    /**
     * Emails a code if the account exists. The caller always gets the same answer in the same time, so this
     * can't be used to find out who has an account.
     */
    public void request(String address) {
        String to = address == null ? "" : address.trim();
        attempts.count("forgot", to, 3);
        CompletableFuture.runAsync(() -> {
            try {
                users.findByEmail(to).filter(User::isActive).ifPresent(user -> {
                    String code = String.valueOf(100000 + random.nextInt(900000));
                    resets.save(new PasswordReset(to, passwords.encode(code), Instant.now()));
                    email.sendResetEmail(to, code, user.getName());
                });
            } catch (Exception e) {
                logger.error("Could not start a password reset", e);
            }
        });
    }

    public void reset(String address, String code, String newPassword) {
        String to = address == null ? "" : address.trim();
        if (newPassword == null || !newPassword.matches(STRONG)) {
            throw new RuntimeException("Use 8 or more letters and numbers, with upper and lower case and one of @ $ ! % * ? &");
        }
        attempts.count("reset", to, 5);
        PasswordReset waiting = resets.findById(to)
                .filter(r -> r.getCreatedAt().plus(CODE_LIFE).isAfter(Instant.now()))
                .filter(r -> code != null && passwords.matches(code.trim(), r.getCodeHash()))
                .orElseThrow(() -> new RuntimeException("That code is wrong or has expired"));
        User user = users.findByEmail(to).filter(User::isActive)
                .orElseThrow(() -> new RuntimeException("That code is wrong or has expired"));
        resets.delete(waiting);
        user.setPassword(passwords.encode(newPassword));
        // Signs out every device, in case someone else was using the account. Sign-in tokens count in whole seconds.
        user.setSignedOutBefore(Instant.now().truncatedTo(ChronoUnit.SECONDS));
        users.save(user);
        attempts.clearPasswords(Caller.passwordKey(to));
        audit.logAction(user.getId(), "UPDATE", "USER", user.getId(), "Password reset by email: " + to,
                Map.of("email", to), null, null);
    }
}
