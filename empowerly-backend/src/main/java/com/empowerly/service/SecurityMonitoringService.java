package com.empowerly.service;

import com.empowerly.model.LoginAttempt;
import com.empowerly.model.SecurityAlert;
import com.empowerly.model.SessionRecord;
import com.empowerly.model.User;
import com.empowerly.repository.LoginAttemptRepository;
import com.empowerly.repository.SecurityAlertRepository;
import com.empowerly.repository.SessionRecordRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SecurityMonitoringService {

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final SessionRecordRepository sessionRecordRepository;
    private final LoginAttemptRepository loginAttemptRepository;
    private final SecurityAlertRepository securityAlertRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final BellService bell;

    private static final Logger logger = LoggerFactory.getLogger(SecurityMonitoringService.class);

    // ==================== RECORDING ====================

    /** Recording must never stop anybody from signing in or out, so problems are only logged. */
    private void safely(Runnable work) {
        try {
            work.run();
        } catch (Exception e) {
            logger.error("Could not record a sign-in event: {}", e.getMessage());
        }
    }

    public void signInFailed(User user, String email, String reason) {
        safely(() -> {
            // Saved first, so this try is part of the count
            save(user, email, false, reason);
            checkMultipleFailedAttempts(user, key(email));
        });
    }

    public void signedIn(User user) {
        // Looked up before this sign-in is saved, or every browser would already be known
        safely(() -> {
            if (newBrowser(key(user.getEmail()), Caller.device())) {
                bell.tell(List.of(user.getId()), "New sign-in from " + Caller.browserName()
                        + ". Not you? Reset your password", "/app/account");
            }
        });
        safely(() -> {
            LoginAttempt attempt = save(user, user.getEmail(), true, null);
            analyzeLoginPattern(attempt, user);
        });
        recordSession(user, "LOGIN");
    }

    /** Someone whose browsers are not known yet hears nothing, so the first sign-in is never an alarm. */
    private boolean newBrowser(String email, String device) {
        return loginAttemptRepository.existsByEmailAndSuccessTrueAndDeviceNotNull(email)
                && (device == null || !loginAttemptRepository.existsByEmailAndSuccessTrueAndDevice(email, device));
    }

    public void signedOut(String userId) {
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) return;
        recordSession(user, "LOGOUT");
        auditLogService.logAction(userId, "LOGOUT", "USER", userId, "User signed out: " + user.getEmail(),
                Map.of("email", user.getEmail()), null, null);
    }

    private void recordSession(User user, String action) {
        safely(() -> {
            SessionRecord record = new SessionRecord();
            record.setUserId(user.getId());
            record.setUserName(user.getName());
            record.setUserRole(user.getRole() != null ? user.getRole().toString() : null);
            record.setAction(action);
            record.setActionType("ACCOUNT");
            record.setIpAddress(Caller.address());
            record.setUserAgent(Caller.browser());
            record.setTimestamp(LocalDateTime.now());
            sessionRecordRepository.save(record);
        });
    }

    private static String key(String email) {
        return email.trim().toLowerCase();
    }

    private LoginAttempt save(User user, String email, boolean success, String reason) {
        LoginAttempt attempt = new LoginAttempt();
        attempt.setEmail(key(email));
        attempt.setUserId(user != null ? user.getId() : null);
        attempt.setSuccess(success);
        attempt.setFailureReason(reason);
        attempt.setIpAddress(Caller.address());
        attempt.setUserAgent(Caller.browser());
        attempt.setDevice(Caller.device());
        attempt.setLoginTime(LocalDateTime.now());
        return loginAttemptRepository.save(attempt);
    }

    public List<SessionRecord> getSessionHistory(String userId, LocalDateTime start, LocalDateTime end) {
        if (start != null && end != null) {
            return sessionRecordRepository.findByUserIdAndTimestampBetweenOrderByTimestampDesc(userId, start, end);
        }
        return sessionRecordRepository.findByUserIdOrderByTimestampDesc(userId);
    }

    public List<SessionRecord> getAllSessions(LocalDateTime start, LocalDateTime end) {
        if (start != null && end != null) {
            return sessionRecordRepository.findByTimestampBetweenOrderByTimestampDesc(start, end);
        }
        return sessionRecordRepository.findTop200ByOrderByTimestampDesc();
    }

    // ==================== LOGIN PATTERN ANALYSIS ====================

    public static boolean unusualHour(LocalTime t) {
        return t.getHour() >= 23 || t.getHour() < 5;
    }

    private void analyzeLoginPattern(LoginAttempt attempt, User user) {
        if (!unusualHour(attempt.getLoginTime().toLocalTime())) return;
        attempt.setUnusual(true);
        attempt.setUnusualReason("Between 11 pm and 5 am");
        loginAttemptRepository.save(attempt);
        // One alert a night is enough, however often they sign in
        if (waiting(attempt.getEmail(), "UNUSUAL_TIME", Duration.ofHours(12)) == null) {
            generateAlert(user.getId(), attempt.getEmail(), "UNUSUAL_TIME", "WARNING",
                    user.getName() + " signed in at " + attempt.getLoginTime().format(CLOCK)
                            + ". Sign-ins between 11 pm and 5 am are flagged.");
        }
    }

    private void checkMultipleFailedAttempts(User user, String email) {
        int failures = loginAttemptRepository.findByEmailAndSuccessFalseAndLoginTimeAfter(
                email, LocalDateTime.now().minusMinutes(10)).size();
        if (failures < 3) return;
        String what = failures + " failed sign-ins in 10 minutes"
                + (user == null ? ", for an email that has no account" : "")
                + (Caller.address() == null ? "." : ". Latest address: " + Caller.address() + ".");
        SecurityAlert open = waiting(email, "MULTIPLE_FAILURES", Duration.ofHours(1));
        if (open == null) {
            generateAlert(user != null ? user.getId() : null, email, "MULTIPLE_FAILURES", "CRITICAL", what);
        } else {
            // The same burst: keep one alert up to date instead of adding one per try
            open.setDescription(what);
            open.setDetectedAt(LocalDateTime.now());
            securityAlertRepository.save(open);
        }
    }

    /** An unanswered alert of this kind for this email, if it is recent. */
    private SecurityAlert waiting(String email, String type, Duration within) {
        return securityAlertRepository
                .findFirstByUserNameAndAlertTypeAndStatusOrderByDetectedAtDesc(email, type, "NEW")
                .filter(a -> a.getDetectedAt().isAfter(LocalDateTime.now().minus(within)))
                .orElse(null);
    }

    public List<LoginAttempt> getLoginHistory(LocalDateTime start, LocalDateTime end) {
        if (start != null && end != null) {
            return loginAttemptRepository.findByLoginTimeBetweenOrderByLoginTimeDesc(start, end);
        }
        return loginAttemptRepository.findTop200ByOrderByLoginTimeDesc();
    }

    public List<LoginAttempt> getUnusualLogins() {
        return loginAttemptRepository.findByIsUnusualTrueOrderByLoginTimeDesc();
    }

    // ==================== ALERT MANAGEMENT ====================

    public SecurityAlert generateAlert(String userId, String userName, String alertType,
            String severity, String description) {
        SecurityAlert alert = new SecurityAlert();
        alert.setUserId(userId);
        alert.setUserName(userName);
        alert.setAlertType(alertType);
        alert.setSeverity(severity);
        alert.setDescription(description);
        alert.setDetectedAt(LocalDateTime.now());
        alert.setStatus("NEW");

        SecurityAlert savedAlert = securityAlertRepository.save(alert);

        auditLogService.logAction(
                "SYSTEM",
                "ALERT_GENERATE",
                "SECURITY_ALERT",
                savedAlert.getId(),
                "Security alert generated: " + alertType,
                Map.of("severity", severity, "description", description, "targetUser",
                        userName != null ? userName : "Unknown"),
                null,
                null);

        return savedAlert;
    }

    public List<SecurityAlert> getActiveAlerts() {
        return securityAlertRepository.findByStatusOrderByDetectedAtDesc("NEW");
    }

    public List<SecurityAlert> getAllAlerts() {
        return securityAlertRepository.findAll(Sort.by(Sort.Direction.DESC, "detectedAt"));
    }

    public List<SecurityAlert> getAlertsBySeverity(String severity) {
        return securityAlertRepository.findBySeverityOrderByDetectedAtDesc(severity);
    }

    public SecurityAlert reviewAlert(String alertId, String adminId) {
        SecurityAlert alert = securityAlertRepository.findById(alertId).orElse(null);
        if (alert != null) {
            alert.setStatus("REVIEWED");
            alert.setReviewedBy(adminId);
            alert.setReviewedAt(LocalDateTime.now());
            SecurityAlert savedAlert = securityAlertRepository.save(alert);

            auditLogService.logAction(
                    adminId,
                    "ALERT_REVIEW",
                    "SECURITY_ALERT",
                    savedAlert.getId(),
                    "Security alert reviewed",
                    Map.of("alertType", savedAlert.getAlertType()),
                    null,
                    null);

            return savedAlert;
        }
        return null;
    }

    public SecurityAlert resolveAlert(String alertId, String adminId, String note) {
        String resolution = note == null ? "" : note;
        SecurityAlert alert = securityAlertRepository.findById(alertId).orElse(null);
        if (alert != null) {
            alert.setStatus("RESOLVED");
            alert.setReviewedBy(adminId);
            alert.setResolvedAt(LocalDateTime.now());
            alert.setResolution(resolution);
            SecurityAlert savedAlert = securityAlertRepository.save(alert);

            auditLogService.logAction(
                    adminId,
                    "ALERT_RESOLVE",
                    "SECURITY_ALERT",
                    savedAlert.getId(),
                    "Security alert resolved",
                    Map.of("resolution", resolution),
                    null,
                    null);

            return savedAlert;
        }
        return null;
    }

    // ==================== STATISTICS ====================

    public Map<String, Object> getSecurityStats() {
        long totalSessions = sessionRecordRepository.count();
        long totalLogins = loginAttemptRepository.count();
        long unusualLogins = loginAttemptRepository.findByIsUnusualTrueOrderByLoginTimeDesc().size();
        long activeAlerts = securityAlertRepository.findByStatusOrderByDetectedAtDesc("NEW").size();
        long criticalAlerts = securityAlertRepository.findByStatusAndSeverityOrderByDetectedAtDesc("NEW", "CRITICAL")
                .size();

        return Map.of(
                "totalSessions", totalSessions,
                "totalLogins", totalLogins,
                "unusualLogins", unusualLogins,
                "activeAlerts", activeAlerts,
                "criticalAlerts", criticalAlerts,
                "failedLogins", loginAttemptRepository.countBySuccessFalseAndLoginTimeAfter(LocalDateTime.now().minusHours(24)));
    }
}
