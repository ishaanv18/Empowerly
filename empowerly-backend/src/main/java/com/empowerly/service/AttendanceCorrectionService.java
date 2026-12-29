package com.empowerly.service;

import com.empowerly.model.Attendance;
import com.empowerly.model.AttendanceCorrection;
import com.empowerly.model.Leave;
import com.empowerly.model.User;
import com.empowerly.repository.AttendanceCorrectionRepository;
import com.empowerly.repository.AttendanceRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Attendance itself only changes when HR or an admin approves, and never by the person who asked. */
@Service
@RequiredArgsConstructor
public class AttendanceCorrectionService {

    static final int DAYS_BACK = 60;

    private final AttendanceCorrectionRepository corrections;
    private final AttendanceRepository attendance;
    private final UserRepository users;
    private final AuditLogService audit;
    private final NoticeService notices;

    public record Request(LocalDate date, LocalTime checkIn, LocalTime checkOut, String reason) {
    }

    public AttendanceCorrection ask(String userId, Request r) {
        User user = users.findById(userId).orElseThrow(() -> new IllegalArgumentException("User not found"));
        String reason = r.reason() == null ? "" : r.reason().trim();
        if (r.date() == null || r.checkIn() == null || r.checkOut() == null || reason.isEmpty()) {
            throw new IllegalArgumentException("Fill in the day, both times and the reason");
        }
        if (reason.length() > 500) {
            throw new IllegalArgumentException("Keep the reason under 500 characters");
        }
        LocalDate today = LocalDate.now();
        if (!r.date().isBefore(today) || r.date().isBefore(today.minusDays(DAYS_BACK))) {
            throw new IllegalArgumentException("Choose a day from the past " + DAYS_BACK + " days, before today");
        }
        if (!r.checkOut().isAfter(r.checkIn())) {
            throw new IllegalArgumentException("Check-out has to be after check-in");
        }
        refuseLeaveDays(rows(user, r.date()));
        boolean waiting = corrections.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .anyMatch(c -> c.getStatus() == Leave.LeaveStatus.PENDING && c.getDate().equals(r.date()));
        if (waiting) {
            throw new IllegalArgumentException("You already have a request waiting for that day");
        }

        AttendanceCorrection c = new AttendanceCorrection();
        c.setUserId(userId);
        c.setUserName(user.getName());
        c.setDate(r.date());
        c.setCheckInTime(r.date().atTime(r.checkIn()));
        c.setCheckOutTime(r.date().atTime(r.checkOut()));
        c.setReason(reason);
        c.setCreatedAt(LocalDateTime.now());
        c = corrections.save(c);
        log(userId, "CORRECTION_REQUEST", c, "Attendance correction asked for", "nothing changed yet");
        notices.correctionAsked(c, user);
        return c;
    }

    public List<AttendanceCorrection> mine(String userId) {
        return corrections.findByUserIdOrderByCreatedAtDesc(userId);
    }

    public List<AttendanceCorrection> all() {
        return corrections.findAllByOrderByCreatedAtDesc();
    }

    public void withdraw(String id, String userId) {
        AttendanceCorrection c = waiting(id);
        if (!c.getUserId().equals(userId)) {
            throw new IllegalArgumentException("Request not found");
        }
        corrections.delete(c);
        log(userId, "CORRECTION_CANCEL", c, "Attendance correction withdrawn", "nothing changed");
    }

    public AttendanceCorrection answer(String id, String staffId, boolean yes, String remark) {
        AttendanceCorrection c = waiting(id);
        if (c.getUserId().equals(staffId)) {
            throw new IllegalArgumentException("Someone else has to answer your own request");
        }
        User staff = users.findById(staffId).orElseThrow(() -> new IllegalArgumentException("User not found"));
        User person = users.findById(c.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("That account no longer exists"));
        if (!TeamService.mayAnswer(staff, person)) {
            throw new IllegalArgumentException("Only HR, an admin or this person's manager can answer");
        }
        String before = yes ? apply(c, person) : "nothing changed";
        c.setStatus(yes ? Leave.LeaveStatus.APPROVED : Leave.LeaveStatus.REJECTED);
        c.setRemark(remark == null ? "" : remark.trim());
        c.setAnsweredBy(staff.getName());
        c.setAnsweredAt(LocalDateTime.now());
        c = corrections.save(c);
        log(staffId, yes ? "CORRECTION_APPROVE" : "CORRECTION_REJECT", c,
                "Attendance correction " + (yes ? "approved" : "declined") + " for " + c.getUserName(), before);
        notices.correctionAnswered(c);
        return c;
    }

    /** Writes the new times, and returns the old ones for the audit log. */
    private String apply(AttendanceCorrection c, User person) {
        List<Attendance> rows = rows(person, c.getDate());
        refuseLeaveDays(rows);
        Optional<Attendance> old = rows.stream().findFirst();
        String before = old.map(a -> a.getCheckInTime() + " to " + a.getCheckOutTime()).orElse("no record");
        Attendance a = old.orElseGet(Attendance::new);
        a.setUser(person);
        a.setDate(c.getDate());
        a.setCheckInTime(c.getCheckInTime());
        a.setCheckOutTime(c.getCheckOutTime());
        a.setStatus("CHECKED_OUT");
        a.setAutoClosed(false);
        a.checkIfLate();
        a.calculateDuration();
        a.calculateOvertime();
        a.calculateAttendanceStatus();
        attendance.save(a);
        return before;
    }

    private List<Attendance> rows(User user, LocalDate day) {
        return attendance.findByUserAndCheckInTimeBetween(user, day.atStartOfDay().minusNanos(1_000_000),
                day.plusDays(1).atStartOfDay());
    }

    private static void refuseLeaveDays(List<Attendance> rows) {
        if (rows.stream().anyMatch(a -> "LEAVE".equals(a.getStatus()))) {
            throw new IllegalArgumentException("That day is approved leave, so its times can't be changed");
        }
    }

    private AttendanceCorrection waiting(String id) {
        AttendanceCorrection c = corrections.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Request not found"));
        if (c.getStatus() != Leave.LeaveStatus.PENDING) {
            throw new IllegalArgumentException("This request has already been answered");
        }
        return c;
    }

    private void log(String userId, String action, AttendanceCorrection c, String what, String before) {
        audit.logAction(userId, action, "ATTENDANCE", c.getId(), what, Map.of("date", c.getDate().toString(),
                "before", before, "asked", c.getCheckInTime() + " to " + c.getCheckOutTime()), null, null);
    }
}
