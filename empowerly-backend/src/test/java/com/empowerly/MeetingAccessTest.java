package com.empowerly;

import com.empowerly.config.JwtUtil;
import com.empowerly.model.Meeting;
import com.empowerly.model.MeetingParticipant;
import com.empowerly.model.User;
import com.empowerly.repository.MeetingParticipantRepository;
import com.empowerly.repository.MeetingRepository;
import com.empowerly.repository.UserRepository;
import com.empowerly.service.AuditLogService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Meeting rules, and the live call channel over a real WebSocket. Only the database is mocked. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.data.mongodb.uri=mongodb://localhost:1/test?serverSelectionTimeoutMS=200",
        "jwt.secret=test-only-secret-test-only-secret-test-only-secret-test-only-secret",
        "cors.allowed.origins=http://localhost:5173, https://app.example.com",
        "brevo.api.key=test", "groq.api.key=test" })
@AutoConfigureMockMvc
class MeetingAccessTest {

    @Autowired MockMvc mvc;
    @Autowired JwtUtil jwt;
    @LocalServerPort int port;
    @MockBean UserRepository users;
    @MockBean MeetingRepository meetings;
    @MockBean MeetingParticipantRepository participants;
    @MockBean AuditLogService audit;

    private final WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());

    @BeforeEach
    void meeting() {
        client.setMessageConverter(new MappingJackson2MessageConverter());
        for (String id : List.of("host", "guest", "stranger")) {
            User u = new User();
            u.setId(id);
            u.setName(id);
            u.setRole(User.Role.EMPLOYEE);
            when(users.findById(id)).thenReturn(Optional.of(u));
        }
        Meeting m = new Meeting();
        m.setId("m1");
        m.setTitle("Planning");
        m.setHostId("host");
        m.setMeetingLink("the-link");
        m.setStatus(Meeting.MeetingStatus.IN_PROGRESS);
        m.setParticipantIds(new ArrayList<>(List.of("guest")));
        when(meetings.findById("m1")).thenReturn(Optional.of(m));
        when(participants.findByMeetingIdAndUserId("m1", "guest"))
                .thenReturn(Optional.of(new MeetingParticipant("m1", "guest")));
        when(participants.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @AfterEach
    void stop() {
        client.stop();
    }

    @ParameterizedTest(name = "{0} {1} {2} {3} -> {4}")
    @CsvSource(delimiter = '|', value = {
            "host    |GET |/api/meetings/m1                   |{}                          |200",
            "guest   |GET |/api/meetings/m1                   |{}                          |200",
            "stranger|GET |/api/meetings/m1                   |{}                          |403",
            "host    |POST|/api/meetings/m1/invite            |{\"userIds\":[\"stranger\"]}|200",
            "guest   |POST|/api/meetings/m1/invite            |{\"userIds\":[\"stranger\"]}|403",
            "stranger|POST|/api/meetings/m1/invite            |{\"userIds\":[\"stranger\"]}|403",
            "guest   |PUT |/api/meetings/m1/participants/guest|{\"status\":\"DECLINED\"}   |200",
            "guest   |PUT |/api/meetings/m1/participants/guest|{\"status\":\"JOINED\"}     |403",
            "host    |PUT |/api/meetings/m1/participants/guest|{\"status\":\"DECLINED\"}   |403",
            "stranger|PUT |/api/meetings/m1/participants/guest|{\"status\":\"DECLINED\"}   |403",
            "guest   |POST|/api/meetings/m1/join              |{}                          |200",
            "stranger|POST|/api/meetings/m1/join              |{}                          |403",
            "stranger|POST|/api/meetings/m1/join              |{\"meetingLink\":\"guess\"} |403",
            "stranger|POST|/api/meetings/m1/join              |{\"meetingLink\":\"the-link\"}|200"
    })
    void meetingRules(String who, String method, String path, String body, int expected) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + token(who))).andExpect(status().is(expected));
    }

    @Test
    void joiningWithoutABodyStillWorksForGuests() throws Exception {
        mvc.perform(request(HttpMethod.POST, "/api/meetings/m1/join").header("Authorization", "Bearer " + token("guest")))
                .andExpect(status().isOk());
    }

    @Test
    void membersHearEachOther() throws Exception {
        Line host = new Line(token("host")), guest = new Line(token("guest"));
        host.listen("/topic/meeting/m1");
        guest.listen("/topic/meeting/m1");
        Thread.sleep(300);
        guest.session.send("/app/meeting/m1/join", Map.of("type", "join", "from", "guest:1"));
        assertEquals("user-joined", host.heard.poll(5, TimeUnit.SECONDS).get("type"));
        assertFalse(host.dropped.isDone());
        host.session.disconnect();
        guest.session.disconnect();
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "Bearer not-a-token", "Bearer DELETED" })
    void connectingNeedsASignIn(String header) {
        String value = header.equals("Bearer DELETED") ? "Bearer " + token("deleted-user") : header;
        assertThrows(ExecutionException.class, () -> connect(value, new Line()).get(5, TimeUnit.SECONDS));
    }

    @ParameterizedTest
    @CsvSource({ "https://app.example.com,true", "http://localhost:5173,true", "https://evil.example.com,false" })
    void onlyOurSitesOpenCalls(String origin, boolean allowed) throws Exception {
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.setOrigin(origin);
        StompHeaders headers = new StompHeaders();
        headers.add("Authorization", "Bearer " + token("guest"));
        CompletableFuture<StompSession> opening = client.connectAsync("ws://localhost:" + port + "/ws/websocket",
                handshake, headers, new Line());
        if (allowed) {
            opening.get(5, TimeUnit.SECONDS).disconnect();
        } else {
            assertThrows(ExecutionException.class, () -> opening.get(5, TimeUnit.SECONDS));
        }
    }

    @ParameterizedTest
    @CsvSource({ "stranger,/topic/meeting/m1", "guest,/topic/meeting/*", "guest,/topic/**", "guest,/topic/meeting/other" })
    void outsidersCannotListen(String who, String destination) throws Exception {
        Line line = new Line(token(who));
        line.listen(destination);
        line.dropped.get(5, TimeUnit.SECONDS);
    }

    @ParameterizedTest
    @CsvSource({ "stranger,/app/meeting/m1/offer", "guest,/app/meeting/other/offer", "guest,/topic/meeting/m1" })
    void outsidersCannotSend(String who, String destination) throws Exception {
        Line host = new Line(token("host"));
        host.listen("/topic/meeting/m1");
        Thread.sleep(300);
        Line line = new Line(token(who));
        line.session.send(destination, Map.of("type", "offer", "from", "x"));
        line.dropped.get(5, TimeUnit.SECONDS);
        assertNull(host.heard.poll(500, TimeUnit.MILLISECONDS));
        host.session.disconnect();
    }

    private String token(String id) {
        return jwt.generateToken(id, id, "EMPLOYEE");
    }

    private CompletableFuture<StompSession> connect(String authorization, StompSessionHandler handler) {
        StompHeaders headers = new StompHeaders();
        if (!authorization.isEmpty()) {
            headers.add("Authorization", authorization);
        }
        return client.connectAsync("ws://localhost:" + port + "/ws/websocket", new WebSocketHttpHeaders(), headers, handler);
    }

    /** One person's connection. */
    private class Line extends StompSessionHandlerAdapter {
        final BlockingQueue<Map<String, Object>> heard = new LinkedBlockingQueue<>();
        final CompletableFuture<Void> dropped = new CompletableFuture<>();
        StompSession session;

        Line() {
        }

        Line(String token) throws Exception {
            session = connect("Bearer " + token, this).get(5, TimeUnit.SECONDS);
        }

        void listen(String destination) {
            session.subscribe(destination, this);
        }

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return Map.class;
        }

        @Override
        @SuppressWarnings("unchecked")
        public void handleFrame(StompHeaders headers, Object payload) {
            if (headers.getDestination() != null) {
                heard.add((Map<String, Object>) payload);
            }
        }

        @Override
        public void handleTransportError(StompSession session, Throwable exception) {
            dropped.complete(null);
        }
    }

    @Autowired com.empowerly.repository.AttendanceRepository attendance;

    @Test
    void browsersRememberThePermissionForTwoHours() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options("/api/meetings")
                .header("Origin", "https://app.example.com").header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Access-Control-Max-Age", "7200"));
    }

    @Test
    void realRepositoriesShareLinkedPeopleWithinACall() throws Exception {
        List<String> attached = new ArrayList<>();
        Object layer = attendance;
        while (layer instanceof org.springframework.aop.framework.Advised proxy) {
            for (var advisor : proxy.getAdvisors()) {
                attached.add(advisor.getAdvice().getClass().getName());
            }
            layer = proxy.getTargetSource().getTarget();
        }
        org.junit.jupiter.api.Assertions.assertEquals(1,
                attached.stream().filter(n -> n.contains("LinkedRecords")).count(), attached.toString());
    }
}
