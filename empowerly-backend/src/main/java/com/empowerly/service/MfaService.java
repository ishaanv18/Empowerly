package com.empowerly.service;

import com.empowerly.model.User;
import com.empowerly.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Two-step sign-in with an authenticator app, and one-time recovery codes for a lost phone. */
@Service
public class MfaService {

    private static final int RECOVERY_CODES = 8;
    private static final int IV = 12;

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final Attempts attempts;
    private final AuditLogService audit;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public MfaService(UserRepository users, PasswordEncoder passwords, Attempts attempts, AuditLogService audit,
            @Value("${jwt.secret}") String serverSecret) throws GeneralSecurityException {
        this.users = users;
        this.passwords = passwords;
        this.attempts = attempts;
        this.audit = audit;
        // App secrets are stored encrypted, so a copy of the database alone can't produce codes.
        // Changing JWT_SECRET makes these and the recovery codes unreadable: an admin then has to reset each person.
        this.key = new SecretKeySpec(MessageDigest.getInstance("SHA-256")
                .digest(("empowerly-mfa|" + serverSecret).getBytes(StandardCharsets.UTF_8)), "AES");
    }

    public Map<String, Object> status(String userId) {
        User user = find(userId);
        return Map.of("enabled", user.isMfaEnabled(), "recoveryCodesLeft", user.getMfaRecoveryCodes().size());
    }

    /** Step one: make a secret for the app. Nothing changes at sign-in until a code from the app proves it works. */
    public Map<String, String> begin(String userId, String password) {
        User user = find(userId);
        if (user.isMfaEnabled()) {
            throw new RuntimeException("Two-step sign-in is already on");
        }
        checkPassword(user, password);
        byte[] secret = new byte[20];
        random.nextBytes(secret);
        user.setMfaPendingSecret(encrypt(secret));
        users.save(user);
        String shown = Totp.base32(secret);
        return Map.of("secret", shown, "uri", "otpauth://totp/Empowerly:"
                + UriUtils.encode(user.getEmail(), StandardCharsets.UTF_8) + "?secret=" + shown + "&issuer=Empowerly");
    }

    /** Step two: a right code turns it on. The recovery codes are returned once and only kept as hashes. */
    public List<String> enable(String userId, String code) {
        User user = find(userId);
        if (user.isMfaEnabled() || user.getMfaPendingSecret() == null) {
            throw new RuntimeException("Start the setup again");
        }
        attempts.count("mfa", userId, 10);
        long step = Totp.match(decrypt(user.getMfaPendingSecret()), clean(code), Instant.now(), -1);
        if (step < 0) {
            throw new RuntimeException("That code isn't right. Check your phone's clock is set automatically, then use the newest code.");
        }
        user.setMfaSecret(user.getMfaPendingSecret());
        user.setMfaPendingSecret(null);
        user.setMfaLastStep(step);
        user.setMfaEnabled(true);
        List<String> codes = freshRecoveryCodes(user);
        users.save(user);
        log(user.getId(), user, "Two-step sign-in turned on: ");
        return codes;
    }

    public List<String> replaceRecoveryCodes(String userId, String password, String code) {
        User user = find(userId);
        checkPassword(user, password);
        requireCode(user, code);
        List<String> codes = freshRecoveryCodes(user);
        users.save(user);
        log(user.getId(), user, "Recovery codes replaced: ");
        return codes;
    }

    public void disable(String userId, String password, String code) {
        User user = find(userId);
        checkPassword(user, password);
        requireCode(user, code);
        clear(user);
        log(user.getId(), user, "Two-step sign-in turned off: ");
    }

    /** For someone who lost both their phone and their recovery codes. They still need their password. */
    public void reset(String userId, String adminId) {
        if (userId.equals(adminId)) {
            throw new RuntimeException("Turn off your own two-step sign-in from Your account");
        }
        User user = find(userId);
        clear(user);
        log(adminId, user, "Two-step sign-in reset by an admin: ");
    }

    /** Accepts a code from the app or an unused recovery code, and spends it. */
    public void requireCode(User user, String typed) {
        if (!user.isMfaEnabled()) {
            throw new RuntimeException("Two-step sign-in is off");
        }
        attempts.count("mfa", user.getId(), 10);
        String code = clean(typed);
        if (code.matches("\\d{6}")) {
            long step = Totp.match(decrypt(user.getMfaSecret()), code, Instant.now(), user.getMfaLastStep());
            if (step >= 0) {
                user.setMfaLastStep(step);
                users.save(user);
                return;
            }
        } else if (user.getMfaRecoveryCodes().remove(fingerprint(code))) {
            users.save(user);
            return;
        }
        throw new RuntimeException("That code isn't right, or it has been used already");
    }

    private void clear(User user) {
        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        user.setMfaPendingSecret(null);
        user.setMfaRecoveryCodes(new ArrayList<>());
        users.save(user);
    }

    private List<String> freshRecoveryCodes(User user) {
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            byte[] bytes = new byte[7];
            random.nextBytes(bytes);
            String code = Totp.base32(bytes).substring(0, 10);
            codes.add(code.substring(0, 5) + "-" + code.substring(5));
        }
        user.setMfaRecoveryCodes(new ArrayList<>(codes.stream().map(c -> fingerprint(clean(c))).toList()));
        return codes;
    }

    private void checkPassword(User user, String password) {
        attempts.count("password", user.getId(), 10);
        if (password == null || !passwords.matches(password, user.getPassword())) {
            throw new RuntimeException("That password isn't right");
        }
    }

    private User find(String id) {
        return users.findById(id).orElseThrow(() -> new RuntimeException("User not found"));
    }

    private void log(String actor, User user, String what) {
        audit.logAction(actor, "UPDATE", "USER", user.getId(), what + user.getEmail(),
                Map.of("email", user.getEmail()), null, null);
    }

    private static String clean(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private String fingerprint(String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getEncoded(), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(code.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private String encrypt(byte[] plain) {
        try {
            byte[] iv = new byte[IV];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] sealed = cipher.doFinal(plain);
            byte[] out = Arrays.copyOf(iv, IV + sealed.length);
            System.arraycopy(sealed, 0, out, IV, sealed.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] decrypt(String stored) {
        try {
            byte[] in = Base64.getDecoder().decode(stored);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, in, 0, IV));
            return cipher.doFinal(in, IV, in.length - IV);
        } catch (GeneralSecurityException e) {
            throw new RuntimeException("Authenticator codes can't be checked right now. Ask an admin to reset your two-step sign-in.");
        }
    }
}
