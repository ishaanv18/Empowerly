package com.empowerly;

import com.empowerly.config.JwtUtil;
import com.empowerly.model.MfaChallenge;
import com.empowerly.model.PasswordReset;
import com.empowerly.model.User;
import com.empowerly.repository.MfaChallengeRepository;
import com.empowerly.repository.PasswordResetRepository;
import com.empowerly.repository.UserRepository;
import com.empowerly.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Password reset and two-step sign-in, through the real web layer. Storage is kept in memory. */
@SpringBootTest(properties = {
        "spring.data.mongodb.uri=mongodb://localhost:1/test?serverSelectionTimeoutMS=200",
        "jwt.secret=test-only-secret-test-only-secret-test-only-secret-test-only-secret",
        "brevo.api.key=test", "groq.api.key=test" })
@AutoConfigureMockMvc
class SignInSafetyTest {

    private static final String OLD = "Old-pass1!".replace("-", "");
    private static final String NEW = "Newpass2!";

    @Autowired MockMvc mvc;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtUtil jwt;
    @MockBean UserRepository users;
    @MockBean PasswordResetRepository resets;
    @MockBean MfaChallengeRepository challenges;
    @MockBean Attempts attempts;
    @MockBean EmailService email;
    @MockBean AuditLogService audit;
    @MockBean SecurityMonitoringService security;

    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, PasswordReset> savedResets = new HashMap<>();
    private final Map<String, MfaChallenge> savedChallenges = new HashMap<>();
    private final Map<String, Integer> tries = new HashMap<>();
    private User me;

    @BeforeEach
    void setUp() {
        me = person("me", User.Role.EMPLOYEE);
        User boss = person("boss", User.Role.ADMIN);
        for (User u : List.of(me, boss)) {
            when(users.findById(u.getId())).thenReturn(Optional.of(u));
            when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        }
        when(users.save(any())).thenAnswer(i -> i.getArgument(0));
        when(resets.save(any())).thenAnswer(i -> { PasswordReset r = i.getArgument(0); savedResets.put(r.getEmail(), r); return r; });
        when(resets.findById(any())).thenAnswer(i -> Optional.ofNullable(savedResets.get(i.<String>getArgument(0))));
        doAnswer(i -> savedResets.remove(i.<PasswordReset>getArgument(0).getEmail())).when(resets).delete(any());
        when(challenges.save(any())).thenAnswer(i -> { MfaChallenge c = i.getArgument(0); savedChallenges.put(c.getId(), c); return c; });
        when(challenges.findById(any())).thenAnswer(i -> Optional.ofNullable(savedChallenges.get(i.<String>getArgument(0))));
        doAnswer(i -> savedChallenges.remove(i.<MfaChallenge>getArgument(0).getId())).when(challenges).delete(any());
        doAnswer(i -> {
            if (tries.merge(i.getArgument(0) + ":" + i.getArgument(1), 1, Integer::sum) > i.<Integer>getArgument(2)) {
                throw new RuntimeException("Too many tries. Wait 15 minutes and try again.");
            }
            return null;
        }).when(attempts).count(any(), any(), anyInt());
        doAnswer(i -> {
            if (tries.merge("login:" + i.getArgument(0), 1, Integer::sum) > Attempts.WRONG_PASSWORDS) throw new RuntimeException("Too many wrong passwords.");
            return null;
        }).when(attempts).password(any());
        doAnswer(i -> tries.remove("login:" + i.getArgument(0))).when(attempts).clearPasswords(any());
    }

    private User person(String id, User.Role role) {
        User u = new User();
        u.setId(id);
        u.setName(id);
        u.setEmail(id + "@test.com");
        u.setPassword(passwords.encode(OLD));
        u.setRole(role);
        u.setVerified(true);
        return u;
    }

    private MockHttpServletResponse call(String method, String path, String token, Map<String, String> body) throws Exception {
        var r = request(HttpMethod.valueOf(method), path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body));
        return mvc.perform(token == null ? r : r.header("Authorization", "Bearer " + token)).andReturn().getResponse();
    }

    private JsonNode ok(MockHttpServletResponse r) throws Exception {
        assertEquals(200, r.getStatus(), r.getContentAsString());
        return json.readTree(r.getContentAsString());
    }

    private String refused(MockHttpServletResponse r) throws Exception {
        assertEquals(400, r.getStatus());
        return json.readTree(r.getContentAsString()).get("error").asText();
    }

    private JsonNode login(String password) throws Exception {
        return ok(call("POST", "/api/auth/login", null, Map.of("email", me.getEmail(), "password", password)));
    }

    private String emailedCode() throws Exception {
        ok(call("POST", "/api/auth/forgot-password", null, Map.of("email", me.getEmail())));
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(email, timeout(5000)).sendResetEmail(eq(me.getEmail()), code.capture(), any());
        return code.getValue();
    }

    private MockHttpServletResponse reset(String code, String password) throws Exception {
        return call("POST", "/api/auth/reset-password", null, Map.of("email", me.getEmail(), "code", code, "password", password));
    }

    private static byte[] unbase32(String s) {
        java.math.BigInteger n = java.math.BigInteger.ZERO;
        for (char c : s.toCharArray()) n = n.shiftLeft(5).or(java.math.BigInteger.valueOf("ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c)));
        byte[] raw = n.toByteArray();
        byte[] out = new byte[20];
        for (int i = 0; i < 20; i++) out[19 - i] = raw.length - 1 - i >= 0 ? raw[raw.length - 1 - i] : 0;
        return out;
    }

    private byte[] secret;

    /** Turns it on with the code from one step ago, leaving the current one unused. */
    private List<String> turnOn(String token) throws Exception {
        JsonNode setup = ok(call("POST", "/api/account/mfa/setup", token, Map.of("password", OLD)));
        secret = unbase32(setup.get("secret").asText());
        assertTrue(setup.get("uri").asText().startsWith("otpauth://totp/Empowerly:me%40test.com?secret="));
        JsonNode on = ok(call("POST", "/api/account/mfa/enable", token, Map.of("code", code(-1))));
        List<String> codes = new ArrayList<>();
        on.get("recoveryCodes").forEach(c -> codes.add(c.asText()));
        return codes;
    }

    private String code(int offset) {
        return Totp.at(secret, Totp.step(Instant.now()) + offset);
    }

    private MockHttpServletResponse second(String challenge, String code) throws Exception {
        return call("POST", "/api/auth/mfa", null, Map.of("challenge", challenge, "code", code));
    }

    // ---- password guessing ----

    @Test
    void threeWrongPasswordsBlockEvenTheRightOne() throws Exception {
        for (int i = 0; i < 2; i++) refused(call("POST", "/api/auth/login", null, Map.of("email", me.getEmail(), "password", "wrong")));
        login(OLD); // a right one starts the count again
        for (int i = 0; i < 3; i++) {
            assertEquals("Invalid email or password", refused(call("POST", "/api/auth/login", null, Map.of("email", me.getEmail(), "password", "wrong"))));
        }
        assertTrue(refused(call("POST", "/api/auth/login", null, Map.of("email", me.getEmail(), "password", OLD))).startsWith("Too many wrong passwords"));
        // Proving the email is theirs unblocks it
        ok(reset(emailedCode(), NEW));
        login(NEW);
    }

    // ---- password reset ----

    @Test
    void resetChangesThePasswordOnceAndSignsOutEveryDevice() throws Exception {
        String before = login(OLD).get("token").asText();
        assertEquals(200, call("GET", "/api/account/mfa", before, Map.of()).getStatus());
        Thread.sleep(1100); // sign-in times are stored in whole seconds
        String code = emailedCode();
        assertFalse(savedResets.get(me.getEmail()).getCodeHash().contains(code));
        ok(reset(code, NEW));
        assertEquals(401, call("GET", "/api/account/mfa", before, Map.of()).getStatus());
        refused(call("POST", "/api/auth/login", null, Map.of("email", me.getEmail(), "password", OLD)));
        String after = login(NEW).get("token").asText();
        assertEquals(200, call("GET", "/api/account/mfa", after, Map.of()).getStatus());
        refused(reset(code, "Another3!"));
    }

    @Test
    void askingNeverRevealsWhoHasAnAccount() throws Exception {
        String known = call("POST", "/api/auth/forgot-password", null, Map.of("email", me.getEmail())).getContentAsString();
        String unknown = call("POST", "/api/auth/forgot-password", null, Map.of("email", "nobody@test.com")).getContentAsString();
        assertEquals(known, unknown);
        verify(email, timeout(5000)).sendResetEmail(eq(me.getEmail()), any(), any());
        verify(email, after(300).never()).sendResetEmail(eq("nobody@test.com"), any(), any());
        assertEquals(refused(reset("000000", NEW)), refused(call("POST", "/api/auth/reset-password", null,
                Map.of("email", "nobody@test.com", "code", "000000", "password", NEW))));
    }

    @Test
    void codesCannotBeGuessedOrUsedLate() throws Exception {
        String code = emailedCode();
        String wrong = code.equals("111111") ? "222222" : "111111";
        for (int i = 0; i < 5; i++) assertTrue(refused(reset(wrong, NEW)).contains("wrong or has expired"));
        assertTrue(refused(reset(code, NEW)).contains("Too many tries"));
        tries.clear();
        savedResets.get(me.getEmail()).setCreatedAt(Instant.now().minusSeconds(601));
        assertTrue(refused(reset(code, NEW)).contains("expired"));
        assertTrue(passwords.matches(OLD, me.getPassword()));
    }

    @Test
    void weakPasswordsAndFloodsAreRefused() throws Exception {
        String code = emailedCode();
        refused(reset(code, "short"));
        ok(reset(code, NEW));
        ok(call("POST", "/api/auth/forgot-password", null, Map.of("email", me.getEmail())));
        ok(call("POST", "/api/auth/forgot-password", null, Map.of("email", me.getEmail())));
        refused(call("POST", "/api/auth/forgot-password", null, Map.of("email", me.getEmail())));
    }

    // ---- two-step sign-in ----

    @Test
    void aPasswordAloneIsNotEnough() throws Exception {
        List<String> recovery = turnOn(login(OLD).get("token").asText());
        assertEquals(8, new HashSet<>(recovery).size());
        JsonNode first = login(OLD);
        assertTrue(first.get("token").isNull());
        String challenge = first.get("mfaChallenge").asText();
        assertEquals(403, call("GET", "/api/account/mfa", challenge, Map.of()).getStatus());
        String now = code(0);
        String token = ok(second(challenge, now.substring(0, 3) + " " + now.substring(3))).get("token").asText();
        assertEquals(200, call("GET", "/api/account/mfa", token, Map.of()).getStatus());
        refused(second(challenge, code(1)));
        refused(second(login(OLD).get("mfaChallenge").asText(), now)); // seen over a shoulder
    }

    @Test
    void recoveryCodesWorkOnce() throws Exception {
        String token = login(OLD).get("token").asText();
        String code = turnOn(token).get(3);
        ok(second(login(OLD).get("mfaChallenge").asText(), code.toLowerCase()));
        refused(second(login(OLD).get("mfaChallenge").asText(), code));
        assertEquals(7, ok(call("GET", "/api/account/mfa", token, Map.of())).get("recoveryCodesLeft").asInt());
    }

    @Test
    void newChallengesDoNotGiveMoreGuesses() throws Exception {
        turnOn(login(OLD).get("token").asText());
        tries.clear();
        for (int i = 0; i < 10; i++) refused(second(login(OLD).get("mfaChallenge").asText(), "ABCDE-FGHIJ"));
        assertTrue(refused(second(login(OLD).get("mfaChallenge").asText(), code(0))).contains("Too many tries"));
    }

    @Test
    void challengesExpire() throws Exception {
        turnOn(login(OLD).get("token").asText());
        String challenge = login(OLD).get("mfaChallenge").asText();
        savedChallenges.get(challenge).setCreatedAt(Instant.now().minusSeconds(301));
        assertTrue(refused(second(challenge, code(0))).contains("too long"));
        refused(second("made-up", code(0)));
    }

    @Test
    void aResetPasswordStillNeedsTheCode() throws Exception {
        turnOn(login(OLD).get("token").asText());
        ok(reset(emailedCode(), NEW));
        assertTrue(login(NEW).get("token").isNull());
    }

    @Test
    void aStolenSessionCannotTurnItOffOrOn() throws Exception {
        String token = login(OLD).get("token").asText();
        refused(call("POST", "/api/account/mfa/setup", token, Map.of("password", "guess")));
        turnOn(token);
        refused(call("POST", "/api/account/mfa/setup", token, Map.of("password", OLD)));
        refused(call("POST", "/api/account/mfa/disable", token, Map.of("password", "guess", "code", code(0))));
        refused(call("POST", "/api/account/mfa/disable", token, Map.of("password", OLD, "code", "000")));
        assertTrue(me.isMfaEnabled());
        ok(call("POST", "/api/account/mfa/disable", token, Map.of("password", OLD, "code", code(0))));
        assertFalse(login(OLD).get("token").isNull());
    }

    @Test
    void secretsStayOnTheServer() throws Exception {
        String recovery = turnOn(login(OLD).get("token").asText()).get(0);
        String shown = call("GET", "/api/users/me", login2(), Map.of()).getContentAsString();
        assertTrue(shown.contains("\"mfaEnabled\":true"));
        for (String hidden : List.of("mfaSecret", "mfaPendingSecret", "mfaRecoveryCodes", "mfaLastStep", "signedOutBefore", "password")) {
            assertFalse(shown.contains(hidden), hidden);
        }
        assertFalse(me.getMfaRecoveryCodes().toString().contains(recovery.replace("-", "")));
        assertFalse(me.getMfaSecret().contains(Totp.base32(secret)));
    }

    private String login2() throws Exception {
        return ok(second(login(OLD).get("mfaChallenge").asText(), code(0))).get("token").asText();
    }

    @Test
    void onlyAnAdminCanHelpSomeoneWhoLostEverything() throws Exception {
        String mine = login(OLD).get("token").asText();
        turnOn(mine);
        assertEquals(403, call("DELETE", "/api/users/me/mfa", mine, Map.of()).getStatus());
        String boss = jwt.generateToken("boss", "boss", "ADMIN");
        refused(call("DELETE", "/api/users/boss/mfa", boss, Map.of()));
        ok(call("DELETE", "/api/users/me/mfa", boss, Map.of()));
        assertFalse(login(OLD).get("token").isNull());
    }

    // ---- the parts ----

    @ParameterizedTest
    @CsvSource({ "59,287082", "1111111109,081804", "1234567890,005924", "2000000000,279037" })
    void codesMatchThePublishedStandard(long time, String expected) {
        assertEquals(expected, Totp.at("12345678901234567890".getBytes(), Totp.step(Instant.ofEpochSecond(time))));
    }

    @Test
    void theFourthPasswordIsRefusedForFifteenMinutes() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        int[] n = { 0 };
        when(mongo.findAndModify(any(), any(), any(), eq(Document.class), any())).thenAnswer(i -> new Document("count", ++n[0])
                .append("expiresAt", Date.from(Instant.now().plusSeconds(890))));
        Attempts real = new Attempts(mongo);
        for (int i = 0; i < 3; i++) real.password("a|1");
        assertTrue(assertThrows(RuntimeException.class, () -> real.password("a|1")).getMessage().contains("in 15 minutes"));
        // Refused tries must not make the wait longer
        verify(mongo, times(3)).updateFirst(any(), any(org.springframework.data.mongodb.core.query.Update.class), eq(Attempts.COLLECTION));
    }

    @Test
    void theCounterStopsAfterTheLimit() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        int[] n = { 0 };
        when(mongo.findAndModify(any(), any(), any(), eq(Document.class), any())).thenAnswer(i -> new Document("count", ++n[0]));
        Attempts real = new Attempts(mongo);
        for (int i = 0; i < 5; i++) real.count("reset", "a", 5);
        assertThrows(RuntimeException.class, () -> real.count("reset", "a", 5));
    }
}
