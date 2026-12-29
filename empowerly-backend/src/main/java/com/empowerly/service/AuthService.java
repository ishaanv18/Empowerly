package com.empowerly.service;

import com.empowerly.config.JwtUtil;
import com.empowerly.dto.*;
import com.empowerly.model.MfaChallenge;
import com.empowerly.model.OTP;
import com.empowerly.model.User;
import com.empowerly.repository.MfaChallengeRepository;
import com.empowerly.repository.OTPRepository;
import com.empowerly.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

@Service
public class AuthService {

    private static final Logger logger = LoggerFactory.getLogger(AuthService.class);

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OTPRepository otpRepository;

    @Autowired
    private EmailService emailService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private MfaService mfaService;

    @Autowired
    private MfaChallengeRepository challenges;

    @Autowired
    private Attempts attempts;

    @Autowired
    private SecurityMonitoringService security;

    private static final Duration CHALLENGE_LIFE = Duration.ofMinutes(5);
    private final SecureRandom random = new SecureRandom();

    // Comma-separated emails that become admins once verified. This is how the first admin is made.
    @Value("${admin.emails:}")
    private String adminEmails;

    private boolean isAdminEmail(String email) {
        return Arrays.stream(adminEmails.split(","))
                .map(String::trim)
                .anyMatch(e -> !e.isEmpty() && e.equalsIgnoreCase(email));
    }

    @Transactional
    public String signup(SignupRequest request) {
        // Check if user already exists
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new RuntimeException("Email already registered");
        }

        // Create unverified user
        User user = new User();
        user.setName(request.getName());
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setDateOfBirth(request.getDateOfBirth());
        user.setDepartment(request.getDepartment());
        // Anyone can sign up, so the role is never taken from the request
        user.setRole(User.Role.EMPLOYEE);
        user.setVerified(false);
        user.setActive(true);

        try {
            userRepository.save(user);
        } catch (DuplicateKeyException e) {
            // Two sign-ups at the same moment: the database lets only one through
            throw new RuntimeException("Email already registered");
        }
        logger.info("User created (unverified): {}", user.getEmail());

        // Log audit trail
        auditLogService.logAction(
                user.getId(),
                "REGISTER",
                "USER",
                user.getId(),
                "User registered: " + user.getEmail(),
                Map.of("email", user.getEmail(), "department", user.getDepartment().toString(), "role",
                        user.getRole().toString()),
                null,
                null);

        // Generate and send OTP
        String otpCode = generateOTP();
        saveOTP(request.getEmail(), otpCode);

        boolean emailSent = emailService.sendOTPEmail(request.getEmail(), otpCode, request.getName());

        if (!emailSent) {
            throw new RuntimeException("Failed to send OTP email. Please try again.");
        }

        return "Signup successful! Please check your email for OTP verification.";
    }

    @Transactional
    public AuthResponse verifyOTP(OTPVerificationRequest request) {
        attempts.count("verify", request.getEmail(), 10);

        // Find OTP record
        Optional<OTP> otpOptional = otpRepository.findByEmailAndOtpCode(request.getEmail(), request.getOtp());

        if (otpOptional.isEmpty()) {
            throw new RuntimeException("Invalid OTP");
        }

        OTP otp = otpOptional.get();

        // Check if OTP is expired (handled by MongoDB TTL, but double-check)
        if (otp.getCreatedAt().plusMinutes(5).isBefore(LocalDateTime.now())) {
            throw new RuntimeException("OTP has expired");
        }

        // Find user and mark as verified
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new RuntimeException("User not found"));

        if (!user.isVerified()) {
            // Set again here, once the email is proven, so accounts left unverified by an older version
            // can't keep a role they picked for themselves
            user.setRole(isAdminEmail(user.getEmail()) ? User.Role.ADMIN : User.Role.EMPLOYEE);
        }
        user.setVerified(true);
        userRepository.save(user);

        // Delete OTP record
        otpRepository.delete(otp);

        logger.info("User verified successfully: {}", user.getEmail());

        // Log audit trail
        auditLogService.logAction(
                user.getId(),
                "OTP_VERIFY",
                "USER",
                user.getId(),
                "User verified OTP: " + user.getEmail(),
                Map.of("email", user.getEmail()),
                null,
                null);
        security.signedIn(user);

        // Generate JWT token
        String token = jwtUtil.generateToken(user.getEmail(), user.getId(), user.getRole().name());

        return new AuthResponse(token, user.getId(), user.getName(), user.getEmail(),
                user.getRole(), user.getDepartment());
    }

    public AuthResponse login(LoginRequest request) {
        String email = request.getEmail();
        User user = userRepository.findByEmail(email).orElse(null);
        // Counted per address too, so a stranger can't lock somebody else out
        String who = email.trim().toLowerCase() + "|" + Caller.limitAddress();
        try {
            attempts.count("login", who, 10);
        } catch (RuntimeException e) {
            failed(user, email, "Too many tries");
            throw e;
        }
        if (user == null) {
            failed(null, email, "No account with this email");
            throw new RuntimeException("Invalid email or password");
        }
        if (!user.isVerified()) {
            failed(user, email, "Email not verified");
            throw new RuntimeException("Please verify your email first");
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            failed(user, email, "Wrong password");
            throw new RuntimeException("Invalid email or password");
        }
        attempts.forgive("login", who); // only wrong passwords use up tries
        if (!user.isActive()) {
            failed(user, email, "Account deactivated");
            throw new RuntimeException("Account is deactivated");
        }

        if (user.isMfaEnabled()) {
            byte[] id = new byte[32];
            random.nextBytes(id);
            MfaChallenge challenge = challenges.save(new MfaChallenge(
                    Base64.getUrlEncoder().withoutPadding().encodeToString(id), user.getId(), Instant.now()));
            AuthResponse next = new AuthResponse();
            next.setMfaChallenge(challenge.getId());
            return next;
        }
        return signedIn(user);
    }

    /** Puts a failed sign-in in the audit log and on the Security page. */
    private void failed(User user, String email, String reason) {
        auditLogService.logAction(user != null ? user.getId() : "UNKNOWN", "LOGIN", "USER",
                user != null ? user.getId() : null, "Failed sign-in for " + email + ": " + reason,
                Map.of("email", email, "reason", reason), null, null, "FAILURE", reason);
        security.signInFailed(user, email, reason);
    }

    /** The second step of signing in: a code from the authenticator app, or a recovery code. */
    public AuthResponse verifyMfa(String challengeId, String code) {
        MfaChallenge challenge = challenges.findById(challengeId == null ? "" : challengeId)
                .filter(c -> c.getCreatedAt().plus(CHALLENGE_LIFE).isAfter(Instant.now()))
                .orElseThrow(() -> new RuntimeException("This took too long. Sign in again."));
        User user = userRepository.findById(challenge.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> new RuntimeException("This took too long. Sign in again."));
        // The password may have been reset since it was typed
        if (user.getSignedOutBefore() != null && challenge.getCreatedAt().isBefore(user.getSignedOutBefore())) {
            throw new RuntimeException("This took too long. Sign in again.");
        }
        try {
            // An admin may have reset it in the meantime; the password was right, so that is enough
            if (user.isMfaEnabled()) {
                mfaService.requireCode(user, code);
            }
        } catch (RuntimeException e) {
            failed(user, user.getEmail(), "Wrong two-step code");
            throw e;
        }
        challenges.delete(challenge);
        return signedIn(user);
    }

    private AuthResponse signedIn(User user) {
        String token = jwtUtil.generateToken(user.getEmail(), user.getId(), user.getRole().name());

        logger.info("User logged in successfully: {}", user.getEmail());

        // Log successful login
        auditLogService.logAction(
                user.getId(),
                "LOGIN",
                "USER",
                user.getId(),
                "User logged in: " + user.getEmail(),
                Map.of("email", user.getEmail(), "role", user.getRole().toString()),
                null,
                null);
        security.signedIn(user);

        return new AuthResponse(token, user.getId(), user.getName(), user.getEmail(),
                user.getRole(), user.getDepartment());
    }

    @Transactional
    public String resendOTP(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        if (user.isVerified()) {
            throw new RuntimeException("User is already verified");
        }

        // Delete old OTP if exists
        otpRepository.findByEmail(email).ifPresent(otpRepository::delete);

        // Generate and send new OTP
        String otpCode = generateOTP();
        saveOTP(email, otpCode);

        boolean emailSent = emailService.sendOTPEmail(email, otpCode, user.getName());

        if (!emailSent) {
            throw new RuntimeException("Failed to send OTP email. Please try again.");
        }

        return "OTP resent successfully!";
    }

    private String generateOTP() {
        int otp = 100000 + random.nextInt(900000);
        return String.valueOf(otp);
    }

    private void saveOTP(String email, String otpCode) {
        otpRepository.deleteByEmail(email); // one live code per email
        OTP otp = new OTP();
        otp.setEmail(email);
        otp.setOtpCode(otpCode);
        otp.setCreatedAt(LocalDateTime.now());
        otp.setVerified(false);

        otpRepository.save(otp);
        logger.info("OTP generated for: {}", email);
    }
}
