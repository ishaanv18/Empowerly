package com.empowerly;

import com.empowerly.config.JwtUtil;
import com.empowerly.model.Feedback;
import com.empowerly.model.FeedbackReply;
import com.empowerly.model.Leave;
import com.empowerly.model.OTP;
import com.empowerly.model.User;
import com.empowerly.repository.FeedbackRepository;
import com.empowerly.repository.OTPRepository;
import com.empowerly.repository.UserRepository;
import com.empowerly.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Who may call what. The database, email and business services are mocked; the security setup is real. */
@SpringBootTest(properties = {
        "spring.data.mongodb.uri=mongodb://localhost:1/test?serverSelectionTimeoutMS=200",
        "jwt.secret=test-only-secret-test-only-secret-test-only-secret-test-only-secret",
        "brevo.api.key=test", "groq.api.key=test",
        "admin.emails=boss@test.com" })
@AutoConfigureMockMvc
class AccessControlTest {

    @Autowired MockMvc mvc;
    @Autowired JwtUtil jwt;
    @MockBean UserRepository users;
    @MockBean OTPRepository otps;
    @MockBean FeedbackRepository feedback;
    @MockBean EmailService email;
    @MockBean AuditLogService audit;
    @MockBean PayrollService payroll;
    @MockBean com.empowerly.service.ReportService reports;
    @MockBean com.empowerly.service.AnnouncementService announcements;
    @MockBean com.empowerly.service.OfficeService office;
    @MockBean WorkCalendarService calendar;
    @MockBean AttendanceCorrectionService corrections;
    @MockBean TeamService team;
    @MockBean BellService bell;
    @MockBean PerformanceReviewService reviews;
    @MockBean LeaveService leaves;
    @MockBean AttendanceService attendance;
    @MockBean ContactService contact;
    @MockBean AdminService admin;
    @MockBean UserService userService;
    @MockBean Attempts attempts;

    @BeforeEach
    void people() {
        for (User.Role r : User.Role.values()) {
            when(users.findById(r.name())).thenReturn(Optional.of(person(r.name(), r)));
        }
        when(users.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static User person(String id, User.Role role) {
        User u = new User();
        u.setId(id);
        u.setName(id);
        u.setEmail(id + "@test.com");
        u.setPassword("$2a$10$secret-hash");
        u.setRole(role);
        u.setVerified(true);
        return u;
    }

    private MockHttpServletRequestBuilder as(String id, String method, String path) {
        MockHttpServletRequestBuilder r = request(HttpMethod.valueOf(method), path)
                .contentType(MediaType.APPLICATION_JSON).content("{}");
        return id == null ? r : r.header("Authorization", "Bearer " + jwt.generateToken(id, id, id));
    }

    @ParameterizedTest(name = "{0} {1} needs {2}")
    @CsvSource({
            "GET,/api/users,HR", "GET,/api/users/x,HR", "PUT,/api/users/x/manager,HR", "DELETE,/api/users/x,ADMIN", "DELETE,/api/users/x/mfa,ADMIN",
            "GET,/api/admin/stats,HR", "GET,/api/attendance/all,HR", "GET,/api/attendance/corrections,HR",
            "POST,/api/attendance/corrections/x/approve,HR", "POST,/api/attendance/corrections/x/reject,HR",
            "GET,/api/leave/all,HR", "GET,/api/leave/pending,HR",
            "POST,/api/leave/approve/x,HR", "POST,/api/leave/reject/x,HR",
            "POST,/api/announcements,HR", "DELETE,/api/announcements/x,HR",
            "GET,/api/reports/2026/11,HR", "GET,/api/reports/2026/11/excel,HR", "GET,/api/reports/2026/11/pdf,HR",
            "GET,/api/payroll,HR", "POST,/api/payroll,HR", "GET,/api/payroll/x,HR", "DELETE,/api/payroll/x,HR",
            "GET,/api/payroll/x/entries,HR", "POST,/api/payroll/x/generate,HR", "POST,/api/payroll/x/submit,HR",
            "PUT,/api/payroll/entry/x,HR", "POST,/api/payroll/salary-structure,HR",
            "GET,/api/payroll/salary-structures,HR", "GET,/api/payroll/salary-structure/x,HR",
            "POST,/api/payroll/x/approve,ADMIN", "PUT,/api/calendar/days-off,HR",
            "PUT,/api/leave/days/2027,HR", "GET,/api/leave/miscounted,HR", "POST,/api/leave/miscounted/x,HR",
            "PUT,/api/calendar/holidays/2027-01-26,HR", "DELETE,/api/calendar/holidays/2027-01-26,HR", "POST,/api/payroll/x/reject,ADMIN",
            "POST,/api/reviews/cycles,HR", "PUT,/api/reviews/cycles/x/publish,HR", "PUT,/api/reviews/cycles/x/close,HR",
            "PUT,/api/reviews/cycles/x/reopen,HR", "PUT,/api/reviews/cycles/x/extend,HR",
            "DELETE,/api/reviews/cycles/x,HR", "GET,/api/reviews/cycle/x,HR", "PUT,/api/reviews/x/evaluate,HR",
            "PUT,/api/reviews/x/approve,HR", "PUT,/api/reviews/x/reject,HR", "GET,/api/reviews/all,HR",
            "POST,/api/reviews/fix-data,ADMIN",
            "GET,/api/contact/messages,ADMIN", "GET,/api/contact/messages/unsent,ADMIN",
            "DELETE,/api/contact/messages/x,ADMIN"
    })
    void onlyTheRightRolesGetIn(String method, String path, String lowest) throws Exception {
        when(users.findById("x")).thenReturn(Optional.of(person("x", User.Role.EMPLOYEE)));
        when(payroll.getSalaryStructureByEmployee("x")).thenReturn(new com.empowerly.model.SalaryStructure());

        mvc.perform(as(null, method, path)).andExpect(status().isForbidden());
        mvc.perform(as("EMPLOYEE", method, path)).andExpect(status().isForbidden());
        mvc.perform(as("HR", method, path)).andExpect(lowest.equals("HR") ? status().isOk() : status().isForbidden());
        mvc.perform(as("ADMIN", method, path)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({ "/api/reviews/cycles", "/api/payroll/payslips/my", "/api/users/EMPLOYEE", "/api/leave/my-leaves", "/api/leave/days",
            "/api/team", "/api/team/office", "/api/team/leaves", "/api/team/corrections",
            "/api/team/calendar?year=2027&month=1", "/api/announcements", "/api/notifications" })
    void employeesKeepTheirOwnPages(String path) throws Exception {
        mvc.perform(as("EMPLOYEE", "GET", path)).andExpect(status().isOk());
    }

    @Test
    void passwordHashesStayOnTheServer() throws Exception {
        when(users.findAll()).thenReturn(List.of(person("x", User.Role.EMPLOYEE)));
        mvc.perform(as("ADMIN", "GET", "/api/users")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").value("x@test.com"))
                .andExpect(content().string(not(containsString("secret-hash"))));
    }

    @Test
    void aTokenCannotClaimMoreThanTheStoredRole() throws Exception {
        mvc.perform(get("/api/users").header("Authorization",
                "Bearer " + jwt.generateToken("EMPLOYEE", "EMPLOYEE", "ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void anotherPersonsLeaveIsPrivate() throws Exception {
        Leave leave = new Leave();
        leave.setEmployee(person("someone-else", User.Role.EMPLOYEE));
        when(leaves.getLeaveById("x")).thenReturn(leave);
        mvc.perform(as("EMPLOYEE", "GET", "/api/leave/x")).andExpect(status().isForbidden());
        mvc.perform(as("HR", "GET", "/api/leave/x")).andExpect(status().isOk());
        leave.setEmployee(person("EMPLOYEE", User.Role.EMPLOYEE));
        mvc.perform(as("EMPLOYEE", "GET", "/api/leave/x")).andExpect(status().isOk());
    }

    @Test
    void publicFeedbackHidesWhatBelongsToTheSender() throws Exception {
        Feedback f = new Feedback();
        f.setSubject("Chairs");
        f.setAnonymousToken("TOKEN123");
        FeedbackReply open = new FeedbackReply();
        open.setContent("Ordered");
        f.getPublicReplies().add(open);
        FeedbackReply secret = new FeedbackReply();
        secret.setContent("for your eyes only");
        f.setPrivateReply(secret);
        when(feedback.findAllByOrderBySubmittedAtDesc()).thenReturn(List.of(f));
        mvc.perform(as("EMPLOYEE", "GET", "/api/feedback/public")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Ordered")))
                .andExpect(content().string(not(containsString("TOKEN123"))))
                .andExpect(content().string(not(containsString("for your eyes only"))));
    }

    @Test
    void theContactFormStaysPublic() throws Exception {
        mvc.perform(as(null, "POST", "/api/contact/submit")).andExpect(status().isOk());
    }

    @Test
    void signUpIgnoresARequestedRole() throws Exception {
        when(email.sendOTPEmail(anyString(), anyString(), anyString())).thenReturn(true);
        when(users.save(any())).thenAnswer(i -> {
            User u = i.getArgument(0);
            u.setId("new");
            return u;
        });
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Eve","email":"eve@test.com","password":"Passw0rd!","dateOfBirth":"1990-01-01",
                 "department":"HR","role":"ADMIN"}""")).andExpect(status().isOk());
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertEquals(User.Role.EMPLOYEE, saved.getValue().getRole());
    }

    @ParameterizedTest
    @CsvSource({ "Boss@test.com,ADMIN", "eve@test.com,EMPLOYEE" })
    void verifyingSetsTheRole(String address, String expected) throws Exception {
        OTP otp = new OTP();
        otp.setCreatedAt(LocalDateTime.now());
        // An account left unverified by the old sign-up, which had picked ADMIN for itself
        User pending = person("p", User.Role.ADMIN);
        pending.setEmail(address);
        pending.setVerified(false);
        when(otps.findByEmailAndOtpCode(address, "123456")).thenReturn(Optional.of(otp));
        when(users.findByEmail(address)).thenReturn(Optional.of(pending));
        mvc.perform(post("/api/auth/verify-otp").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + address + "\",\"otp\":\"123456\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value(expected));
    }

    @Test
    void onlyAdminsChangeRoles() throws Exception {
        when(userService.changeRole("x", User.Role.HR, "ADMIN")).thenReturn(person("x", User.Role.HR));
        for (String who : List.of("EMPLOYEE", "HR")) {
            mvc.perform(as(who, "PUT", "/api/users/x/role").content("{\"role\":\"HR\"}")).andExpect(status().isForbidden());
        }
        mvc.perform(as("ADMIN", "PUT", "/api/users/x/role").content("{\"role\":\"HR\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("HR"));
    }
}
