package com.empowerly.service;

import com.empowerly.model.AttendanceCorrection;
import com.empowerly.model.Leave;
import com.empowerly.model.Meeting;
import com.empowerly.model.User;
import com.empowerly.repository.UserRepository;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Tells people about things that happened, behind the bell in the app and sometimes by email too.
 * Emails are sent one at a time in the background, so a slow or failing email
 * service never holds up or undoes the approval that caused it.
 */
@Service
@RequiredArgsConstructor
public class NoticeService {

    private static final Logger logger = LoggerFactory.getLogger(NoticeService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH);

    private final EmailService email;
    private final EmailTemplates templates;
    private final BellService bell;
    private final UserRepository users;
    private final ExecutorService queue = Executors.newSingleThreadExecutor();

    public void payslipsReady(List<User> people, int month, int year) {
        String subject = "Your " + EmailTemplates.monthName(month) + " " + year + " payslip is ready";
        bell.tell(people.stream().map(User::getId).toList(), subject, "/app/payslips");
        people.forEach(p -> send(p, subject, () -> templates.payslip(p.getName(), month, year)));
    }

    public void leaveAnswered(Leave leave) {
        boolean yes = leave.getStatus() == Leave.LeaveStatus.APPROVED;
        bell.tell(List.of(leave.getEmployee().getId()), "Your leave for " + days(leave) + (yes ? " is approved" : " was declined"),
                "/app/leave");
        send(leave.getEmployee(), yes ? "Your leave is approved" : "Your leave was declined", () -> templates.leave(leave));
    }

    public void leaveAsked(Leave leave) {
        asked(leave.getEmployee(), "asked for leave, " + days(leave), "/app/leave-requests");
    }

    public void correctionAsked(AttendanceCorrection c, User person) {
        asked(person, "asked to correct " + DAY.format(c.getDate()), "/app/team-attendance?show=corrections");
    }

    public void correctionAnswered(AttendanceCorrection c) {
        bell.tell(List.of(c.getUserId()), "Your correction for " + DAY.format(c.getDate())
                + (c.getStatus() == Leave.LeaveStatus.APPROVED ? " is approved" : " was declined"), "/app/attendance");
    }

    public void meetingPlanned(Meeting meeting) {
        if (meeting.getParticipantIds() == null || meeting.getParticipantIds().isEmpty()) {
            return;
        }
        try {
            String host = users.findById(meeting.getHostId()).map(User::getName).orElse("Someone");
            // Only people who exist: the list comes from the browser
            bell.tell(users.findAllById(meeting.getParticipantIds()).stream().map(User::getId).toList(),
                    host + " invited you to " + shorten(meeting.getTitle()) + ", " + TIME.format(meeting.getScheduledTime()),
                    "/app/meetings");
        } catch (Exception e) {
            logger.error("Could not tell people about a meeting", e);
        }
    }

    /** Goes to the person's manager. Without one, to everyone in HR and every admin. */
    private void asked(User person, String what, String staffPage) {
        try {
            String text = person.getName() + " " + what;
            Optional<User> manager = Optional.ofNullable(person.getManagerId()).flatMap(users::findById);
            if (manager.isPresent()) {
                bell.tell(List.of(manager.get().getId()), text, "/app/team");
            } else {
                bell.tell(Stream.of(User.Role.HR, User.Role.ADMIN).flatMap(r -> users.findByRole(r).stream())
                        .map(User::getId).filter(id -> !id.equals(person.getId())).toList(), text, staffPage);
            }
        } catch (Exception e) {
            logger.error("Could not pass on a request", e);
        }
    }

    private static String days(Leave l) {
        return l.getStartDate().equals(l.getEndDate()) ? DAY.format(l.getStartDate())
                : DAY.format(l.getStartDate()) + " to " + DAY.format(l.getEndDate());
    }

    private static String shorten(String title) {
        return title == null ? "a meeting" : title.length() > 80 ? title.substring(0, 80) + "…" : title;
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
