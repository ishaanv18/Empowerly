package com.empowerly;

import com.empowerly.model.AttendanceCorrection;
import com.empowerly.model.Leave;
import com.empowerly.model.Meeting;
import com.empowerly.model.Notification;
import com.empowerly.model.User;
import com.empowerly.repository.NotificationRepository;
import com.empowerly.repository.UserRepository;
import com.empowerly.service.BellService;
import com.empowerly.service.EmailService;
import com.empowerly.service.EmailTemplates;
import com.empowerly.service.NoticeService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NoticeTest {

    private static User person(String email, boolean verified) {
        User u = new User();
        u.setName(email);
        u.setEmail(email);
        u.setVerified(verified);
        return u;
    }

    @Test
    void oneFailureDoesNotStopTheRestAndUnverifiedAddressesAreSkipped() throws InterruptedException {
        EmailService email = mock(EmailService.class);
        when(email.sendEmail(eq("a@x.test"), any(), any())).thenThrow(new RuntimeException("down"));
        NoticeService notices = new NoticeService(email, new EmailTemplates("art", "site", 5), mock(BellService.class),
                mock(UserRepository.class));
        notices.payslipsReady(List.of(person("a@x.test", true), person("b@x.test", false), person("c@x.test", true)), 12, 2026);
        notices.finish();
        verify(email).sendEmail(eq("c@x.test"), eq("Your December 2026 payslip is ready"), contains("payslip is ready"));
        verify(email, never()).sendEmail(eq("b@x.test"), any(), any());
    }

    private final BellService bell = mock(BellService.class);
    private final UserRepository users = mock(UserRepository.class);
    private final NoticeService notices = new NoticeService(mock(EmailService.class), new EmailTemplates("art", "site", 5), bell, users);

    private User known(String id, User.Role role, String manager) {
        User u = person(id, true);
        u.setId(id);
        u.setRole(role);
        u.setManagerId(manager);
        when(users.findById(id)).thenReturn(Optional.of(u));
        return u;
    }

    private static Leave leave(User who) {
        Leave l = new Leave();
        l.setEmployee(who);
        l.setStartDate(LocalDate.parse("2027-01-08"));
        l.setEndDate(LocalDate.parse("2027-01-12"));
        return l;
    }

    @Test
    void requestsGoToTheManagerOrElseToStaffButNeverToThePersonAsking() {
        User hr = known("hr", User.Role.HR, null);
        User boss = known("boss", User.Role.ADMIN, null);
        when(users.findByRole(User.Role.HR)).thenReturn(List.of(hr));
        when(users.findByRole(User.Role.ADMIN)).thenReturn(List.of(boss));
        known("asha", User.Role.EMPLOYEE, null);

        notices.leaveAsked(leave(known("ben", User.Role.EMPLOYEE, "asha")));
        verify(bell).tell(List.of("asha"), "ben asked for leave, 8 Jan to 12 Jan", "/app/team");
        notices.leaveAsked(leave(hr));
        verify(bell).tell(List.of("boss"), "hr asked for leave, 8 Jan to 12 Jan", "/app/leave-requests");

        AttendanceCorrection c = new AttendanceCorrection();
        c.setUserId("cy");
        c.setDate(LocalDate.parse("2026-12-24"));
        notices.correctionAsked(c, known("cy", User.Role.EMPLOYEE, "gone"));
        verify(bell).tell(List.of("hr", "boss"), "cy asked to correct 24 Dec", "/app/team-attendance?show=corrections");
        c.setStatus(Leave.LeaveStatus.APPROVED);
        notices.correctionAnswered(c);
        verify(bell).tell(List.of("cy"), "Your correction for 24 Dec is approved", "/app/attendance");
    }

    @Test
    void aBrokenBellNeverStopsTheRequest() {
        when(users.findById(any())).thenThrow(new RuntimeException("down"));
        User ben = person("ben", true);
        ben.setManagerId("asha");
        assertDoesNotThrow(() -> notices.leaveAsked(leave(ben)));
        Meeting m = new Meeting();
        m.setHostId("asha");
        m.setParticipantIds(List.of("ben"));
        assertDoesNotThrow(() -> notices.meetingPlanned(m));
        NotificationRepository store = mock(NotificationRepository.class);
        when(store.saveAll(any())).thenThrow(new RuntimeException("down"));
        assertDoesNotThrow(() -> new BellService(store).tell(List.of("ben"), "Hi", "/app"));
    }

    @Test
    void readingLeavesNewerOnesUnread() {
        Notification old = new Notification(), fresh = new Notification();
        LocalDateTime seen = LocalDateTime.parse("2026-12-29T10:00:00");
        old.setCreatedAt(seen);
        fresh.setCreatedAt(seen.plusSeconds(1));
        NotificationRepository store = mock(NotificationRepository.class);
        when(store.findByUserIdAndReadFalse("ben")).thenReturn(List.of(old, fresh));
        new BellService(store).read("ben", seen);
        assertTrue(old.isRead());
        assertFalse(fresh.isRead());
        verify(store).saveAll(List.of(old));
    }
}
