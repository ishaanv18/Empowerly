package com.empowerly;

import com.empowerly.config.JwtUtil;
import com.empowerly.model.*;
import com.empowerly.repository.*;
import com.empowerly.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Sign-ins reach the Security page and the audit log, through the real web layer. Storage is kept in memory. */
@SpringBootTest(properties = {
        "spring.data.mongodb.uri=mongodb://localhost:1/test?serverSelectionTimeoutMS=200",
        "jwt.secret=test-only-secret-test-only-secret-test-only-secret-test-only-secret",
        "brevo.api.key=test", "groq.api.key=test" })
@AutoConfigureMockMvc
class SecurityWatchTest {

    private static final String RIGHT = "Right1pass!";

    @Autowired MockMvc mvc;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtUtil jwt;
    @Autowired AuditLogService auditLog;
    @MockBean UserRepository users;
    @MockBean LoginAttemptRepository logins;
    @MockBean SecurityAlertRepository alerts;
    @MockBean SessionRecordRepository sessions;
    @MockBean AuditLogRepository audits;
    @MockBean BellService bell;
    @MockBean Attempts attempts;

    private final ObjectMapper json = new ObjectMapper();
    private final List<LoginAttempt> tries = new ArrayList<>();
    private final Map<String, SecurityAlert> raised = new LinkedHashMap<>();
    private final List<SessionRecord> seen = new ArrayList<>();
    private final List<AuditLog> log = new ArrayList<>();
    private User me;
    private User hr;

    @BeforeEach
    void setUp() {
        me = person("me", User.Role.EMPLOYEE);
        hr = person("hr", User.Role.HR);
        when(logins.save(any())).thenAnswer(i -> { LoginAttempt a = i.getArgument(0); if (tries.stream().noneMatch(t -> t == a)) tries.add(a); return a; });
        when(logins.findByEmailAndSuccessFalseAndLoginTimeAfter(any(), any())).thenAnswer(i -> tries.stream()
                .filter(a -> !a.isSuccess() && a.getEmail().equals(i.getArgument(0)) && a.getLoginTime().isAfter(i.getArgument(1))).toList());
        when(logins.existsByEmailAndSuccessTrueAndDevice(any(), any())).thenAnswer(i -> tries.stream()
                .anyMatch(a -> a.isSuccess() && a.getEmail().equals(i.getArgument(0)) && i.getArgument(1).equals(a.getDevice())));
        when(logins.existsByEmailAndSuccessTrueAndDeviceNotNull(any())).thenAnswer(i -> tries.stream()
                .anyMatch(a -> a.isSuccess() && a.getEmail().equals(i.getArgument(0)) && a.getDevice() != null));
        when(logins.findTop200ByOrderByLoginTimeDesc()).thenAnswer(i -> tries);
        when(alerts.save(any())).thenAnswer(i -> {
            SecurityAlert a = i.getArgument(0);
            if (a.getId() == null) a.setId("a" + raised.size());
            raised.put(a.getId(), a);
            return a;
        });
        when(alerts.findById(any())).thenAnswer(i -> Optional.ofNullable(raised.get(i.<String>getArgument(0))));
        when(alerts.findAll(any(Sort.class))).thenAnswer(i -> new ArrayList<>(raised.values()));
        when(alerts.findFirstByUserNameAndAlertTypeAndStatusOrderByDetectedAtDesc(any(), any(), any())).thenAnswer(i -> raised.values().stream()
                .filter(a -> a.getUserName().equals(i.getArgument(0)) && a.getAlertType().equals(i.getArgument(1)) && a.getStatus().equals(i.getArgument(2)))
                .reduce((x, y) -> y));
        when(sessions.save(any())).thenAnswer(i -> { seen.add(i.getArgument(0)); return i.getArgument(0); });
        when(audits.save(any())).thenAnswer(i -> { log.add(i.getArgument(0)); return i.getArgument(0); });
    }

    private User person(String id, User.Role role) {
        User u = new User();
        u.setId(id);
        u.setName("Name of " + id);
        u.setEmail(id + "@test.com");
        u.setPassword(passwords.encode(RIGHT));
        u.setRole(role);
        u.setVerified(true);
        when(users.findById(id)).thenReturn(Optional.of(u));
        when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        return u;
    }

    private MockHttpServletResponse call(String method, String path, User as, Map<String, String> body) throws Exception {
        var r = request(HttpMethod.valueOf(method), path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)).header("CF-Connecting-IP", "203.0.113.7")
                .header("X-Forwarded-For", "1.1.1.1").header("User-Agent", "Test browser");
        if (as != null) r.header("Authorization", "Bearer " + jwt.generateToken(as.getEmail(), as.getId(), as.getRole().name()));
        return mvc.perform(r).andReturn().getResponse();
    }

    private void signIn(String email, String password, int status) throws Exception {
        assertEquals(status, call("POST", "/api/auth/login", null, Map.of("email", email, "password", password)).getStatus());
    }

    private List<SecurityAlert> bursts() {
        return raised.values().stream().filter(a -> a.getAlertType().equals("MULTIPLE_FAILURES")).toList();
    }

    @Test
    void wrongPasswordsShowUpInSecurity() throws Exception {
        signIn(me.getEmail(), "wrong", 400);
        signIn(me.getEmail(), "wrong", 400);
        assertTrue(bursts().isEmpty());
        signIn(me.getEmail(), "wrong", 400);
        assertEquals(1, bursts().size(), "the third try raises the alert");
        signIn(me.getEmail(), "wrong", 400);
        signIn(me.getEmail(), "wrong", 400);
        assertEquals(1, bursts().size(), "one alert per burst");
        assertTrue(bursts().get(0).getDescription().startsWith("5 failed sign-ins in 10 minutes"));
        assertEquals("CRITICAL", bursts().get(0).getSeverity());

        JsonNode page = json.readTree(call("GET", "/api/security/alerts", hr, Map.of()).getContentAsString());
        assertEquals(me.getEmail(), page.get(0).get("userName").asText());
        JsonNode list = json.readTree(call("GET", "/api/security/login-attempts", hr, Map.of()).getContentAsString());
        assertEquals(5, list.size());
        assertEquals("Wrong password", list.get(0).get("failureReason").asText());
        assertEquals("203.0.113.7", list.get(0).get("ipAddress").asText());
    }

    @Test
    void eachWrongPasswordIsOneAuditEntryWithTheRightReason() throws Exception {
        signIn(me.getEmail(), "wrong", 400);
        assertEquals(1, log.size());
        AuditLog a = log.get(0);
        assertEquals("Name of me", a.getUserName());
        assertEquals("FAILURE", a.getStatus());
        assertEquals("Wrong password", a.getErrorMessage());
        assertEquals("203.0.113.7", a.getIpAddress());
        assertEquals("Test browser", a.getUserAgent());
    }

    @Test
    void unknownEmailsAreWatchedInAnyLetterCase() throws Exception {
        signIn("Ghost@test.com", "x", 400);
        signIn("ghost@test.com", "x", 400);
        signIn("GHOST@test.com", "x", 400);
        assertEquals(1, bursts().size());
        assertTrue(bursts().get(0).getDescription().contains("no account"));
        assertEquals("No account with this email", log.get(0).getErrorMessage());
    }

    @Test
    void aNewBurstAfterReviewRaisesANewAlert() throws Exception {
        for (int i = 0; i < 3; i++) signIn(me.getEmail(), "wrong", 400);
        assertEquals(200, call("PUT", "/api/security/alerts/" + bursts().get(0).getId() + "/review", hr, Map.of()).getStatus());
        signIn(me.getEmail(), "wrong", 400);
        assertEquals(2, bursts().size());
    }

    @Test
    void tooManyTriesAreStoppedAndRecorded() throws Exception {
        doThrow(new RuntimeException("Too many wrong passwords.")).when(attempts).password("me@test.com|203.0.113.7");
        signIn(me.getEmail(), RIGHT, 400);
        assertEquals("Blocked after 3 wrong passwords", tries.get(0).getFailureReason());
    }

    @Test
    void signingInAndOutIsRecordedForTheRightPerson() throws Exception {
        signIn(me.getEmail(), RIGHT, 200);
        assertTrue(tries.get(0).isSuccess());
        assertEquals(204, call("POST", "/api/security/sign-out", me, Map.of("userId", "hr", "ipAddress", "9.9.9.9")).getStatus());
        assertEquals(List.of("LOGIN", "LOGOUT"), seen.stream().map(SessionRecord::getAction).toList());
        assertEquals("me", seen.get(1).getUserId());
        assertEquals("203.0.113.7", seen.get(1).getIpAddress());
        assertTrue(log.stream().anyMatch(a -> a.getAction().equals("LOGOUT") && a.getUserId().equals("me")));
    }

    private void signInFrom(String device, String agent, String password) throws Exception {
        var r = request(HttpMethod.POST, "/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", me.getEmail(), "password", password))).header("User-Agent", agent);
        if (device != null) r.header("X-Device", device);
        assertEquals(password.equals(RIGHT) ? 200 : 400, mvc.perform(r).andReturn().getResponse().getStatus());
    }

    @Test
    void onlyANewBrowserRingsTheBell() throws Exception {
        String windows = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36";
        String iphone = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 Version/18.0 Mobile/15E148 Safari/604.1";
        String home = "a".repeat(32), stranger = "b".repeat(32), phone = "c".repeat(32);
        signInFrom(home, windows, RIGHT);
        signInFrom(home, windows + " updated", RIGHT);
        signInFrom(stranger, windows, "wrong");
        verifyNoInteractions(bell);

        // The same kind of browser as at home, but not the same one
        signInFrom(stranger, windows, RIGHT);
        verify(bell).tell(List.of("me"), "New sign-in from Chrome on Windows. Not you? Reset your password", "/app/account");
        signInFrom(stranger, windows, RIGHT);
        verifyNoMoreInteractions(bell);
        signInFrom(phone, iphone, RIGHT);
        verify(bell).tell(List.of("me"), "New sign-in from Safari on iPhone. Not you? Reset your password", "/app/account");
        // Hiding which browser it is doesn't keep it quiet
        signInFrom(null, "curl/8", RIGHT);
        signInFrom("<b>made up</b>", "curl/8", RIGHT);
        verify(bell, times(2)).tell(List.of("me"), "New sign-in from a browser. Not you? Reset your password", "/app/account");

        assertFalse(call("GET", "/api/security/login-attempts", hr, Map.of()).getContentAsString().contains(home), "HR never sees the browser's name");
    }

    @Test
    void aRecordingProblemNeverBlocksSigningIn() throws Exception {
        when(logins.existsByEmailAndSuccessTrueAndDeviceNotNull(any())).thenThrow(new RuntimeException("down"));
        when(logins.save(any())).thenThrow(new RuntimeException("down"));
        when(sessions.save(any())).thenThrow(new RuntimeException("down"));
        when(audits.save(any())).thenThrow(new RuntimeException("down"));
        signIn(me.getEmail(), RIGHT, 200);
        signIn(me.getEmail(), "wrong", 400);
    }

    @Test
    void resolvingWorksWithoutANoteAndMissingAlertsAreNotFound() throws Exception {
        for (int i = 0; i < 3; i++) signIn(me.getEmail(), "wrong", 400);
        assertEquals(200, call("PUT", "/api/security/alerts/" + bursts().get(0).getId() + "/resolve", hr, Map.of()).getStatus());
        assertEquals("RESOLVED", bursts().get(0).getStatus());
        assertEquals(404, call("PUT", "/api/security/alerts/none/review", hr, Map.of()).getStatus());
        // The audit log names the person who did it
        assertEquals("Name of hr", log.get(log.size() - 1).getUserName());
    }

    @Test
    void auditEntriesNameThePersonSignedInInsteadOfTheirRole() {
        var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
        try {
            context.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("hr", null, List.of()));
            auditLog.logAction("HR", "SALARY_UPDATE", "SALARY_STRUCTURE", "1", "x", Map.of(), null, null);
            context.setAuthentication(null);
            auditLog.logAction("SYSTEM", "ALERT_GENERATE", "SECURITY_ALERT", "1", "x", Map.of(), null, null);
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
        assertEquals("Name of hr", log.get(0).getUserName());
        assertEquals("hr", log.get(0).getUserId());
        assertEquals("System", log.get(1).getUserName());
    }

    @Test
    void employeesCannotReadSecurity() throws Exception {
        for (String p : List.of("alerts", "login-attempts", "sessions", "stats")) {
            assertEquals(403, call("GET", "/api/security/" + p, me, Map.of()).getStatus());
        }
    }

    @ParameterizedTest
    @CsvSource({ "22:59,false", "23:00,true", "04:59,true", "05:00,false" })
    void lateNightIsElevenToFive(LocalTime time, boolean unusual) {
        assertEquals(unusual, SecurityMonitoringService.unusualHour(time));
    }
}
