package com.empowerly;

import com.empowerly.config.DatabaseRules;
import com.empowerly.model.ContactMessage;
import com.empowerly.model.Conversation;
import com.empowerly.model.OTP;
import com.empowerly.model.User;
import com.empowerly.repository.ContactMessageRepository;
import com.empowerly.service.ContactService;
import com.empowerly.service.EmailService;
import com.empowerly.service.EmailTemplates;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.index.IndexDefinition;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Contact emails report what really happened, and the database rules are added safely. No database is used. */
class HousekeepingTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final IndexOperations users = mock(IndexOperations.class);
    private final IndexOperations codes = mock(IndexOperations.class);
    private final IndexOperations chats = mock(IndexOperations.class);

    @BeforeEach
    void collections() {
        when(mongo.indexOps(User.class)).thenReturn(users);
        when(mongo.indexOps(OTP.class)).thenReturn(codes);
        when(mongo.indexOps(Conversation.class)).thenReturn(chats);
    }

    private void sharedEmails(Document... found) {
        when(mongo.aggregate(any(Aggregation.class), eq(User.class), eq(Document.class)))
                .thenReturn(new AggregationResults<>(List.of(found), new Document()));
    }

    @Test
    void addsTheRules() {
        sharedEmails();
        new DatabaseRules(mongo).apply();
        ArgumentCaptor<IndexDefinition> user = ArgumentCaptor.forClass(IndexDefinition.class);
        verify(users).ensureIndex(user.capture());
        assertEquals(new Document("email", 1), user.getValue().getIndexKeys());
        assertEquals(true, user.getValue().getIndexOptions().get("unique"));
        ArgumentCaptor<IndexDefinition> code = ArgumentCaptor.forClass(IndexDefinition.class);
        verify(codes, times(2)).ensureIndex(code.capture());
        assertEquals(300L, ((Number) code.getAllValues().get(0).getIndexOptions().get("expireAfterSeconds")).longValue());
        assertEquals(true, code.getAllValues().get(1).getIndexOptions().get("unique"));
        verify(chats).ensureIndex(any());
        // Only expired codes may ever be removed
        verify(mongo).remove(any(org.springframework.data.mongodb.core.query.Query.class), eq(OTP.class));
    }

    @Test
    void leavesDuplicateAccountsAloneAndCarriesOn() {
        sharedEmails(new Document("_id", "twice@example.com"));
        new DatabaseRules(mongo).apply();
        verify(users, never()).ensureIndex(any());
        verify(codes, times(2)).ensureIndex(any());
    }

    @Test
    void aDatabaseProblemNeverStopsTheApp() {
        when(mongo.aggregate(any(Aggregation.class), eq(User.class), eq(Document.class)))
                .thenThrow(new RuntimeException("down"));
        when(codes.ensureIndex(any())).thenThrow(new RuntimeException("conflict"));
        assertDoesNotThrow(() -> new DatabaseRules(mongo).apply());
        verify(chats).ensureIndex(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void contactMessagesRecordWhetherTheEmailWent(boolean went) {
        ContactMessageRepository messages = mock(ContactMessageRepository.class);
        EmailService email = mock(EmailService.class);
        when(messages.save(any())).thenAnswer(call -> call.getArgument(0));
        when(email.sendEmail(any(), any(), any())).thenReturn(went);
        ContactService service = new ContactService();
        ReflectionTestUtils.setField(service, "contactMessageRepository", messages);
        ReflectionTestUtils.setField(service, "emailService", email);
        ReflectionTestUtils.setField(service, "templates", new EmailTemplates("https://site.example/email", "https://site.example", 5));
        ReflectionTestUtils.setField(service, "adminEmail", "admin@example.com");
        ContactMessage message = new ContactMessage();
        message.setSubject("Hi");
        message.setSubmittedAt(java.time.LocalDateTime.now());
        assertEquals(went, service.submitContactForm(message).isEmailSent());
        verify(email).sendEmail(any(), any(), any());
    }
}
