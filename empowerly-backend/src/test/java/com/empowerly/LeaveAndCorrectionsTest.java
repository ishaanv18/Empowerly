package com.empowerly;

import com.empowerly.dto.LeaveRequest;
import com.empowerly.model.*;
import com.empowerly.repository.*;
import com.empowerly.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** Leave only uses working days, and attendance only changes when someone else approves it. */
class LeaveAndCorrectionsTest {

    @Mock LeaveRepository leaves;
    @Mock UserRepository users;
    @Mock LeaveBalanceRepository balances;
    @Mock LeaveDaysRepository yearly;
    @Mock AttendanceRepository attendance;
    @Mock AuditLogService audit;
    @Mock NoticeService notices;
    @Mock WorkWeekRepository weeks;
    @Mock HolidayRepository holidays;
    @Mock AttendanceCorrectionRepository corrections;
    @InjectMocks LeaveService leaveService;

    private AttendanceCorrectionService service;
    private final LeaveBalance balance = new LeaveBalance();
    private final List<Attendance> written = new ArrayList<>();
    private final LocalDate day = LocalDate.now().minusDays(3);

    @BeforeEach
    void company() {
        MockitoAnnotations.openMocks(this);
        ReflectionTestUtils.setField(leaveService, "calendar", new WorkCalendarService(weeks, holidays, audit));
        service = new AttendanceCorrectionService(corrections, attendance, users, audit, notices);
        person("asha", User.Role.EMPLOYEE);
        person("hr", User.Role.HR);
        when(balances.findByUserAndYear(any(), anyInt())).thenReturn(Optional.of(balance));
        when(leaves.save(any())).thenAnswer(i -> {
            Leave l = i.getArgument(0);
            l.setId("leave");
            return l;
        });
        when(attendance.save(any())).thenAnswer(i -> {
            written.add(i.getArgument(0));
            return i.getArgument(0);
        });
        when(corrections.save(any())).thenAnswer(i -> {
            AttendanceCorrection c = i.getArgument(0);
            c.setId("c");
            when(corrections.findById("c")).thenReturn(Optional.of(c));
            when(corrections.findByUserIdOrderByCreatedAtDesc(c.getUserId())).thenReturn(List.of(c));
            return c;
        });
    }

    private void person(String id, User.Role role) {
        User u = new User();
        u.setId(id);
        u.setName(id);
        u.setRole(role);
        when(users.findById(id)).thenReturn(Optional.of(u));
    }

    private Leave apply(String from, String to) {
        LeaveRequest r = new LeaveRequest();
        r.setLeaveType(Leave.LeaveType.CASUAL_LEAVE);
        r.setStartDate(LocalDate.parse(from));
        r.setEndDate(LocalDate.parse(to));
        r.setReason("Trip");
        return leaveService.applyLeave("asha", r);
    }

    @Test
    void leaveSkipsWeekendsAndHolidays() {
        when(holidays.findAll()).thenReturn(List.of(new Holiday("2027-01-26", "Republic Day")));
        assertEquals(2, apply("2027-01-22", "2027-01-25").getNumberOfDays()); // Friday to Monday
        Leave l = apply("2027-01-22", "2027-01-27");
        assertEquals(3, l.getNumberOfDays());

        when(leaves.findById("leave")).thenReturn(Optional.of(l));
        leaveService.approveLeave("leave", "hr", "");
        assertEquals(3, balance.getCasualLeaveUsed());
        assertEquals(List.of("2027-01-22", "2027-01-25", "2027-01-27"),
                written.stream().map(a -> a.getDate().toString()).toList());
    }

    @Test
    void daysOffNeedNoLeave() {
        assertThrows(RuntimeException.class, () -> apply("2027-01-23", "2027-01-24"));
        assertThrows(RuntimeException.class, () -> apply("2027-01-01", "2030-01-01"));
        verify(leaves, never()).save(any());
    }

    @Test
    void olderRequestsAreCountedAgainWhenApproved() {
        balance.setCasualLeaveUsed(8); // Two left
        Leave old = new Leave();
        old.setId("leave");
        old.setEmployee(users.findById("asha").orElseThrow());
        old.setStartDate(LocalDate.parse("2027-01-22"));
        old.setEndDate(LocalDate.parse("2027-01-25"));
        old.setNumberOfDays(4);
        old.setIsUnpaid(true);
        when(leaves.findById("leave")).thenReturn(Optional.of(old));
        leaveService.approveLeave("leave", "hr", "");
        assertEquals(2, old.getNumberOfDays());
        assertFalse(old.getIsUnpaid());
        assertEquals(10, balance.getCasualLeaveUsed());
    }

    private LeaveBalance year(int year) {
        LeaveBalance b = new LeaveBalance();
        b.setYear(year);
        when(balances.findByUserAndYear(any(), org.mockito.ArgumentMatchers.eq(year))).thenReturn(Optional.of(b));
        return b;
    }

    @Test
    void leaveCountsInTheYearItIsTaken() {
        LeaveBalance old = year(2026), next = year(2027);
        old.setCasualLeaveUsed(10);
        assertFalse(apply("2027-01-04", "2027-01-05").getIsUnpaid());
        assertTrue(apply("2026-12-30", "2027-01-04").getIsUnpaid()); // Nothing left in 2026

        old.setCasualLeaveUsed(8);
        Leave l = apply("2026-12-30", "2027-01-04");
        assertFalse(l.getIsUnpaid());
        when(leaves.findById("leave")).thenReturn(Optional.of(l));
        leaveService.approveLeave("leave", "hr", "");
        assertEquals(10, old.getCasualLeaveUsed());
        assertEquals(2, next.getCasualLeaveUsed());
        assertEquals(Map.of("2026", 2, "2027", 2), l.getDaysByYear());
    }

    @Test
    void hrSetsTheYearlyDays() {
        int now = LocalDate.now().getYear();
        Map<Integer, LeaveDays> kept = new TreeMap<>();
        when(yearly.save(any())).thenAnswer(i -> {
            LeaveDays d = i.getArgument(0);
            kept.put(d.getYear(), d);
            return d;
        });
        when(yearly.findFirstByYearLessThanEqualOrderByYearDesc(any())).thenAnswer(i -> kept.entrySet().stream()
                .filter(e -> e.getKey() <= i.<Integer>getArgument(0)).map(Map.Entry::getValue).reduce((a, b) -> b));
        when(balances.findByUserAndYear(any(), anyInt())).thenReturn(Optional.empty());

        leaveService.setYearlyDays(now, new LeaveDays(null, 12, 8, 6), "hr");
        assertEquals(12, leaveService.getLeaveBalance("asha", now).getCasualLeaveTotal());
        assertEquals(10, leaveService.getLeaveBalance("asha", now + 1).getCasualLeaveTotal());
        leaveService.setYearlyDays(now + 1, new LeaveDays(null, 15, 0, 6), "hr");
        assertEquals(12, leaveService.getLeaveBalance("asha", now).getCasualLeaveTotal());
        assertEquals(15, leaveService.getLeaveBalance("asha", now + 2).getCasualLeaveTotal());
        assertEquals(10, leaveService.getLeaveBalance("asha", now - 1).getCasualLeaveTotal());
        verify(balances, never()).save(any()); // Looking never writes

        assertThrows(IllegalArgumentException.class, () -> leaveService.setYearlyDays(now - 1, new LeaveDays(null, 1, 1, 1), "hr"));
        assertThrows(IllegalArgumentException.class, () -> leaveService.setYearlyDays(now, new LeaveDays(null, -1, 1, 1), "hr"));
        assertThrows(IllegalArgumentException.class, () -> leaveService.setYearlyDays(now, new LeaveDays(null, null, 1, 1), "hr"));
    }

    @Test
    void olderLeaveInTheWrongYearIsListedAndMovedOnce() {
        int now = LocalDate.now().getYear();
        LeaveBalance current = year(now), next = year(now + 1);
        current.setCasualLeaveUsed(6);
        Leave l = new Leave();
        l.setId("leave");
        l.setEmployee(users.findById("asha").orElseThrow());
        l.setStatus(Leave.LeaveStatus.APPROVED);
        l.setStartDate(LocalDate.of(now + 1, 1, 11)); // Any whole week has five working days
        l.setEndDate(LocalDate.of(now + 1, 1, 17));
        l.setNumberOfDays(5);
        l.setCreatedAt(LocalDateTime.now());
        l.setApprovedAt(LocalDateTime.now());
        when(leaves.findById("leave")).thenReturn(Optional.of(l));
        when(leaves.findByStatusOrderByCreatedAtAsc(Leave.LeaveStatus.APPROVED)).thenReturn(List.of(l));

        assertEquals(now, leaveService.miscounted().get(0).countedIn());
        assertTrue(leaveService.recount("leave", "hr").isEmpty());
        assertEquals(1, current.getCasualLeaveUsed());
        assertEquals(5, next.getCasualLeaveUsed());
        assertThrows(IllegalArgumentException.class, () -> leaveService.recount("leave", "hr"));
        assertEquals(5, next.getCasualLeaveUsed());

        // Wrongly unpaid: becomes paid, and this year gets nothing back
        l.setDaysByYear(null);
        l.setIsUnpaid(true);
        leaveService.recount("leave", "hr");
        assertFalse(l.getIsUnpaid());
        assertEquals(1, current.getCasualLeaveUsed());
        assertEquals(10, next.getCasualLeaveUsed());

        l.setDaysByYear(null);
        l.setIsUnpaid(true);
        assertTrue(leaveService.miscounted().isEmpty()); // Doesn't fit, so unpaid is right
    }

    private AttendanceCorrection ask(LocalDate date, String in, String out) {
        return service.ask("asha", new AttendanceCorrectionService.Request(date, LocalTime.parse(in), LocalTime.parse(out), "Forgot"));
    }

    @Test
    void approvingAddsAMissingDay() {
        ask(day, "09:30", "18:45");
        assertTrue(written.isEmpty());
        service.answer("c", "hr", true, " ok ");
        Attendance a = written.get(0);
        assertEquals(day, a.getDate());
        assertEquals("asha", a.getUser().getId());
        assertEquals("PRESENT", a.getAttendanceStatus());
        assertEquals("CHECKED_OUT", a.getStatus());
        assertEquals(75, a.getOvertimeMinutes());
        assertThrows(IllegalArgumentException.class, () -> service.answer("c", "hr", true, ""));
        assertEquals(1, written.size());
    }

    @Test
    void approvingReplacesWrongTimesAndKeepsTheOldOnesInTheAuditLog() {
        Attendance open = new Attendance();
        open.setId("row");
        open.setDate(day);
        open.setCheckInTime(day.atTime(10, 20));
        open.setStatus("CHECKED_OUT");
        open.setAutoClosed(true);
        when(attendance.findByUserAndCheckInTimeBetween(any(), any(), any())).thenReturn(List.of(open));
        ask(day, "10:20", "13:00");
        service.answer("c", "hr", true, null);
        assertEquals("row", written.get(0).getId());
        assertEquals("HALF_DAY", written.get(0).getAttendanceStatus());
        assertFalse(written.get(0).getAutoClosed());
        ArgumentCaptor<java.util.Map<String, Object>> details = ArgumentCaptor.forClass(java.util.Map.class);
        verify(audit).logAction(eq("hr"), eq("CORRECTION_APPROVE"), any(), any(), any(), details.capture(), any(), any());
        assertTrue(details.getValue().get("before").toString().startsWith(LocalDateTime.of(day, LocalTime.of(10, 20)).toString()));
    }

    private static String eq(String s) {
        return org.mockito.ArgumentMatchers.eq(s);
    }

    @Test
    void decliningChangesNothing() {
        ask(day, "09:30", "18:00");
        assertEquals(Leave.LeaveStatus.REJECTED, service.answer("c", "hr", false, "No").getStatus());
        assertTrue(written.isEmpty());
    }

    @Test
    void nobodyApprovesTheirOwnOrTouchesSomeoneElses() {
        ask(day, "09:30", "18:00");
        assertThrows(IllegalArgumentException.class, () -> service.answer("c", "asha", true, ""));
        assertThrows(IllegalArgumentException.class, () -> service.withdraw("c", "hr"));
        assertTrue(written.isEmpty());
        verify(corrections, never()).delete(any());
        service.withdraw("c", "asha");
        verify(corrections).delete(any());
    }

    @Test
    void impossibleRequestsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> ask(LocalDate.now(), "09:00", "17:00"));
        assertThrows(IllegalArgumentException.class, () -> ask(LocalDate.now().minusDays(61), "09:00", "17:00"));
        assertThrows(IllegalArgumentException.class, () -> ask(day, "17:00", "09:00"));
        ask(day, "09:00", "17:00");
        assertThrows(IllegalArgumentException.class, () -> ask(day, "09:00", "17:00"));

        Attendance leave = new Attendance();
        leave.setStatus("LEAVE");
        when(attendance.findByUserAndCheckInTimeBetween(any(), any(), any())).thenReturn(List.of(leave));
        assertThrows(IllegalArgumentException.class, () -> service.answer("c", "hr", true, ""));
        assertThrows(IllegalArgumentException.class, () -> ask(day.minusDays(1), "09:00", "17:00"));
        assertTrue(written.isEmpty());
    }
}
