package com.empowerly.service;

import com.empowerly.model.Leave;
import com.empowerly.model.User;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Emails people about things that happened. Sent one at a time in the background, so a slow or failing email
 * service never holds up or undoes the approval that caused it.
 */
@Service
@RequiredArgsConstructor
public class NoticeService {

    private static final Logger logger = LoggerFactory.getLogger(NoticeService.class);

    private final EmailService email;
    private final EmailTemplates templates;
    private final ExecutorService queue = Executors.newSingleThreadExecutor();

    public void payslipsReady(List<User> people, int month, int year) {
        String subject = "Your " + EmailTemplates.monthName(month) + " " + year + " payslip is ready";
        people.forEach(p -> send(p, subject, () -> templates.payslip(p.getName(), month, year)));
    }

    public void leaveAnswered(Leave leave) {
        boolean yes = leave.getStatus() == Leave.LeaveStatus.APPROVED;
        send(leave.getEmployee(), yes ? "Your leave is approved" : "Your leave was declined", () -> templates.leave(leave));
    }

    private void send(User person, String subject, java.util.function.Supplier<String> page) {
        if (person == null || person.getEmail() == null || !person.isVerified()) {
            return;
        }
        try {
            queue.execute(() -> {
                try {
                    email.sendEmail(person.getEmail(), subject, page.get());
                } catch (Exception e) {
                    logger.error("Could not send \"{}\"", subject, e);
                }
            });
        } catch (Exception e) {
            logger.error("Could not queue \"{}\"", subject, e);
        }
    }

    /** Gives waiting emails a moment to leave before the server stops. */
    @PreDestroy
    public void finish() throws InterruptedException {
        queue.shutdown();
        if (!queue.awaitTermination(20, TimeUnit.SECONDS)) {
            logger.warn("Stopped with {} emails unsent", queue.shutdownNow().size());
        }
    }
}
