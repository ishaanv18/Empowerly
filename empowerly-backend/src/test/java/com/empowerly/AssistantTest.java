package com.empowerly;

import com.empowerly.config.JwtUtil;
import com.empowerly.model.TokenUsage;
import com.empowerly.model.User;
import com.empowerly.repository.SkillSuggestionRepository;
import com.empowerly.repository.TokenUsageRepository;
import com.empowerly.repository.UserRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The assistant answers signed-in people and counts their use. A local server plays the part of Groq. */
@SpringBootTest(properties = {
        "spring.data.mongodb.uri=mongodb://localhost:1/test?serverSelectionTimeoutMS=200",
        "jwt.secret=test-only-secret-test-only-secret-test-only-secret-test-only-secret",
        "brevo.api.key=test", "groq.api.key=test" })
@AutoConfigureMockMvc
class AssistantTest {

    private static final AtomicInteger calls = new AtomicInteger();
    private static HttpServer groq;
    private static volatile String sent, reply;
    private static volatile int status;

    @Autowired MockMvc mvc;
    @Autowired JwtUtil jwt;
    @MockBean UserRepository users;
    @MockBean TokenUsageRepository usage;
    @MockBean SkillSuggestionRepository plans;

    @DynamicPropertySource
    static void fakeGroq(DynamicPropertyRegistry properties) throws IOException {
        groq = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        groq.createContext("/", exchange -> {
            calls.incrementAndGet();
            sent = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] answer = reply.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        groq.start();
        properties.add("groq.api.url", () -> "http://127.0.0.1:" + groq.getAddress().getPort() + "/");
    }

    private static String says(String content) {
        return "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"" + content.replace("\"", "\\\"")
                + "\"}}],\"usage\":{\"prompt_tokens\":40,\"completion_tokens\":8}}";
    }

    private org.springframework.test.web.servlet.ResultActions as(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + jwt.generateToken("me", "me", "EMPLOYEE")));
    }

    @Test
    void makesASkillPlanEvenWhenTheAnswerLeavesThingsOut() throws Exception {
        reply = says("{\"skills\":[\"SQL\",\"Testing\"],\"courses\":[{\"title\":\"Learn SQL\"}]}");
        as("/api/skills/generate", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestedSkills[1]").value("Testing"))
                .andExpect(jsonPath("$.recommendedCourses[0].title").value("Learn SQL"));
        assertTrue(sent.contains("\"model\":\"openai/gpt-oss-120b\""));
        assertTrue(sent.contains("\"response_format\":{\"type\":\"json_object\"}"));
        assertTrue(sent.contains("\"reasoning_effort\":\"low\""));
    }

    @Test
    void suggestsAQuote() throws Exception {
        reply = says("\"Small steps count.\"");
        as("/api/motivation/generate-quote", "{\"category\":\"LEARNING\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.quote").value("Small steps count."));
    }

    @Test
    void knowsTheRealRulesAndOnlyTellsStaffAboutStaffPages() throws Exception {
        ask2().andExpect(status().isOk());
        assertTrue(sent.contains("10, 7 and 5 unless changed"));
        assertTrue(sent.contains("there is no mobile app"));
        assertTrue(sent.contains("The person asking is an employee"));
        assertFalse(sent.contains("New payroll run"));
        users.findById("me").get().setRole(User.Role.HR);
        mvc.perform(ask().header("Authorization", "Bearer " + jwt.generateToken("me", "me", "HR"))).andExpect(status().isOk());
        assertTrue(sent.contains("New payroll run"));
        assertTrue(sent.contains("The person asking is in HR"));
    }

    @Test
    void saysWhatWentWrongInPlainWords() throws Exception {
        status = 400;
        reply = "{\"error\":{\"code\":\"model_decommissioned\",\"message\":\"The model has been decommissioned\"}}";
        as("/api/skills/generate", "").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value(containsString("isn't available right now")));
        as("/api/motivation/generate-quote", "{}").andExpect(jsonPath("$.error").value(containsString("isn't available")));
        status = 429;
        as("/api/skills/generate", "").andExpect(jsonPath("$.error").value(containsString("busy")));
        status = 200;
        reply = says("Sorry, no JSON today");
        as("/api/skills/generate", "").andExpect(jsonPath("$.error").value(containsString("couldn't be read")));
        reply = says("");
        ask2().andExpect(jsonPath("$.response").value(containsString("didn't finish")));
    }

    private org.springframework.test.web.servlet.ResultActions ask2() throws Exception {
        return as("/api/chatbot/ask", "{\"message\":\"Hi\"}");
    }

    @AfterAll
    static void stop() {
        groq.stop(0);
    }

    @BeforeEach
    void person() {
        calls.set(0);
        status = 200;
        reply = says("Open Leave and choose Apply.");
        when(plans.save(any())).thenAnswer(i -> i.getArgument(0));
        User u = new User();
        u.setId("me");
        u.setRole(User.Role.EMPLOYEE);
        when(users.findById("me")).thenReturn(Optional.of(u));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder ask() {
        return post("/api/chatbot/ask").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"How do I ask for leave?\"}");
    }

    @Test
    void answersSignedInPeopleAndRecordsUse() throws Exception {
        mvc.perform(ask().header("Authorization", "Bearer " + jwt.generateToken("me", "me", "EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.response").value("Open Leave and choose Apply."));
        ArgumentCaptor<TokenUsage> saved = ArgumentCaptor.forClass(TokenUsage.class);
        verify(usage).save(saved.capture());
        assertEquals(48, saved.getValue().getTotalTokens());
    }

    @Test
    void strangersCannotSpendTheAiAllowance() throws Exception {
        mvc.perform(ask()).andExpect(status().isForbidden());
        assertEquals(0, calls.get());
    }

    @Test
    void stopsAtTheDailyLimit() throws Exception {
        TokenUsage spent = new TokenUsage();
        spent.setTotalTokens(1_000_000);
        when(usage.findByUserAndDate(any(), any())).thenReturn(List.of(spent));
        mvc.perform(ask().header("Authorization", "Bearer " + jwt.generateToken("me", "me", "EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.response").value(containsString("today's AI allowance")));
        assertEquals(0, calls.get());
    }
}
