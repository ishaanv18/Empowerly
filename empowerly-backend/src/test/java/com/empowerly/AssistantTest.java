package com.empowerly;

import com.empowerly.config.JwtUtil;
import com.empowerly.model.TokenUsage;
import com.empowerly.model.User;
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

    @Autowired MockMvc mvc;
    @Autowired JwtUtil jwt;
    @MockBean UserRepository users;
    @MockBean TokenUsageRepository usage;

    @DynamicPropertySource
    static void fakeGroq(DynamicPropertyRegistry properties) throws IOException {
        groq = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        groq.createContext("/", exchange -> {
            calls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] answer = """
                    {"choices":[{"message":{"content":"Open Leave and choose Apply."}}],
                     "usage":{"prompt_tokens":40,"completion_tokens":8}}""".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        groq.start();
        properties.add("groq.api.url", () -> "http://127.0.0.1:" + groq.getAddress().getPort() + "/");
    }

    @AfterAll
    static void stop() {
        groq.stop(0);
    }

    @BeforeEach
    void person() {
        calls.set(0);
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
                .andExpect(status().isOk()).andExpect(jsonPath("$.response").value(containsString("daily limit")));
        assertEquals(0, calls.get());
    }
}
