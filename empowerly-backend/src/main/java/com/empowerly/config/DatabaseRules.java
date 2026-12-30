package com.empowerly.config;

import com.empowerly.model.Attendance;
import com.empowerly.model.AttendanceCorrection;
import com.empowerly.model.Leave;
import com.empowerly.model.LeaveBalance;
import com.empowerly.model.LoginAttempt;
import com.empowerly.model.Meeting;
import com.empowerly.model.MeetingParticipant;
import com.empowerly.model.Message;
import com.empowerly.model.Notification;
import com.empowerly.model.PayrollEntry;
import com.empowerly.model.Payslip;
import com.empowerly.model.PerformanceReview;
import com.empowerly.model.TokenUsage;
import com.empowerly.model.SessionRecord;
import com.empowerly.model.Conversation;
import com.empowerly.model.MfaChallenge;
import com.empowerly.model.OTP;
import com.empowerly.model.PasswordReset;
import com.empowerly.model.User;
import com.empowerly.service.Attempts;
import com.empowerly.service.PasswordResetService;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Spring no longer creates the indexes written on the models, so the ones the app relies on are made here.
 * A rule that can't be added is logged and skipped: it must never stop the app from starting.
 *
 * AuditLog's index is left out on purpose. It deletes entries older than 15 days, so creating it would
 * erase existing history.
 */
@Component
@RequiredArgsConstructor
public class DatabaseRules {

    private static final Logger logger = LoggerFactory.getLogger(DatabaseRules.class);
    private static final Duration CODE_LIFE = Duration.ofMinutes(5);
    private static final Duration SIGN_INS_KEPT = Duration.ofDays(90);

    private final MongoTemplate mongo;

    @EventListener(ApplicationReadyEvent.class)
    public void apply() {
        add("one account per email", () -> {
            int shared = emailsUsedTwice();
            if (shared > 0) {
                throw new IllegalStateException(shared + " email(s) have more than one account; remove the extras first");
            }
            mongo.indexOps(User.class).ensureIndex(new Index("email", Sort.Direction.ASC).unique());
        });
        add("sign-up codes expire", () -> {
            // These no longer work, and leftovers could break the one-code-per-email rule below
            mongo.remove(Query.query(Criteria.where("createdAt").lt(LocalDateTime.now().minus(CODE_LIFE))), OTP.class);
            mongo.indexOps(OTP.class).ensureIndex(new Index("createdAt", Sort.Direction.ASC).expire(CODE_LIFE));
        });
        add("one sign-up code per email",
                () -> mongo.indexOps(OTP.class).ensureIndex(new Index("email", Sort.Direction.ASC).unique()));
        add("password reset codes expire", () -> mongo.indexOps(PasswordReset.class).ensureIndex(
                new Index("createdAt", Sort.Direction.ASC).expire(PasswordResetService.CODE_LIFE)));
        add("two-step sign-ins expire", () -> mongo.indexOps(MfaChallenge.class).ensureIndex(
                new Index("createdAt", Sort.Direction.ASC).expire(CODE_LIFE)));
        add("old attempt counts expire", () -> mongo.indexOps(Attempts.COLLECTION).ensureIndex(
                new Index("expiresAt", Sort.Direction.ASC).expire(Duration.ZERO)));
        add("sign-in history is kept for 90 days", () -> mongo.indexOps(LoginAttempt.class).ensureIndex(
                new Index("loginTime", Sort.Direction.ASC).expire(SIGN_INS_KEPT)));
        add("fast count of failed sign-ins", () -> mongo.indexOps(LoginAttempt.class).ensureIndex(
                new Index("email", Sort.Direction.ASC).on("loginTime", Sort.Direction.DESC)));
        add("session history is kept for 90 days", () -> mongo.indexOps(SessionRecord.class).ensureIndex(
                new Index("timestamp", Sort.Direction.ASC).expire(SIGN_INS_KEPT)));
        add("fast chat lookup",
                () -> mongo.indexOps(Conversation.class).ensureIndex(new Index("participantIds", Sort.Direction.ASC)));
        fast(Message.class, "conversationId", "timestamp");
        fast(Message.class, "receiverId", "isRead");
        fast(Attendance.class, "user", "checkInTime");
        fast(Attendance.class, "checkInTime");
        fast(Attendance.class, "date");
        fast(Leave.class, "employee", "createdAt");
        fast(Leave.class, "status", "createdAt");
        fast(LeaveBalance.class, "user", "year");
        fast(Meeting.class, "hostId");
        fast(Meeting.class, "participantIds");
        fast(Meeting.class, "meetingLink");
        fast(MeetingParticipant.class, "meetingId", "userId");
        fast(MeetingParticipant.class, "userId");
        fast(Notification.class, "userId", "createdAt");
        fast(AttendanceCorrection.class, "userId", "createdAt");
        fast(PerformanceReview.class, "cycleId", "employeeId");
        fast(PayrollEntry.class, "payrollId");
        fast(Payslip.class, "employeeId");
        fast(TokenUsage.class, "user", "date");
    }

    /** Without an index the database reads every record to find a few. */
    private void fast(Class<?> records, String... fields) {
        add("fast lookup of " + records.getSimpleName() + " by " + String.join(" and ", fields), () -> {
            Index index = new Index();
            for (String field : fields) {
                index.on(field, Sort.Direction.ASC);
            }
            mongo.indexOps(records).ensureIndex(index);
        });
    }

    private int emailsUsedTwice() {
        return mongo.aggregate(Aggregation.newAggregation(
                Aggregation.group("email").count().as("accounts"),
                Aggregation.match(Criteria.where("accounts").gt(1))), User.class, Document.class)
                .getMappedResults().size();
    }

    private void add(String rule, Runnable work) {
        try {
            work.run();
            logger.info("Database rule on: {}", rule);
        } catch (Exception e) {
            logger.error("Database rule NOT on: {}. {}", rule, e.getMessage());
        }
    }
}
