package com.empowerly;

import com.empowerly.model.*;
import com.empowerly.repository.*;
import com.empowerly.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** Ben reports to Asha, Asha to Carl. Dana is a colleague with no say over any of them. */
class TeamTest {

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

    private AttendanceCorrectionService correctionService;
    private UserService userService;
    private User asha, ben, carl, dana;

    @BeforeEach
    void company() {
        MockitoAnnotations.openMocks(this);
        ReflectionTestUtils.setField(leaveService, "userRepository", users);
        ReflectionTestUtils.setField(leaveService, "calendar", new WorkCalendarService(weeks, holidays, audit));
        correctionService = new AttendanceCorrectionService(corrections, attendance, users, audit, notices);
        userService = mock(UserService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(userService, "userRepository", users);
        ReflectionTestUtils.setField(userService, "auditLogService", audit);
        when(balances.findByUserAndYear(any(), anyInt())).thenReturn(Optional.of(new LeaveBalance()));
        when(leaves.save(any())).thenAnswer(i -> i.getArgument(0));
        when(users.save(any())).thenAnswer(i -> i.getArgument(0));
        when(corrections.save(any())).thenAnswer(i -> i.getArgument(0));
        carl = person("carl", null);
        asha = person("asha", "carl");
        ben = person("ben", "asha");
        dana = person("dana", null);
    }

    private User person(String id, String manager) {
        User u = new User();
        u.setId(id);
        u.setName(id);
        u.setEmail(id + "@test.com");
        u.setRole(User.Role.EMPLOYEE);
        u.setVerified(true);
        u.setManagerId(manager);
        when(users.findById(id)).thenReturn(Optional.of(u));
        return u;
    }

    private Leave leaveOf(User who) {
        Leave l = new Leave();
        l.setId("leave");
        l.setEmployee(who);
        l.setLeaveType(Leave.LeaveType.CASUAL_LEAVE);
        l.setStartDate(LocalDate.parse("2027-01-04"));
        l.setEndDate(LocalDate.parse("2027-01-05"));
        l.setNumberOfDays(2);
        l.setIsUnpaid(false);
        when(leaves.findById("leave")).thenReturn(Optional.of(l));
        return l;
    }

    @Test
    void onlyTheDirectManagerAnswersLeave() {
        Leave l = leaveOf(ben);
        for (String other : List.of("ben", "carl", "dana")) {
            assertThrows(RuntimeException.class, () -> leaveService.approveLeave("leave", other, ""));
            assertThrows(RuntimeException.class, () -> leaveService.rejectLeave("leave", other, "No"));
        }
        assertEquals(Leave.LeaveStatus.PENDING, l.getStatus());
        verify(attendance, never()).save(any());

        leaveService.approveLeave("leave", "asha", "");
        assertEquals(Leave.LeaveStatus.APPROVED, l.getStatus());
        assertEquals(asha, l.getApprovedBy());
        verify(notices).leaveAnswered(l);
    }

    @Test
    void onlyTheDirectManagerAnswersCorrections() {
        LocalDate day = LocalDate.now().minusDays(2);
        AttendanceCorrection c = new AttendanceCorrection();
        c.setId("c");
        c.setUserId("ben");
        c.setUserName("ben");
        c.setDate(day);
        c.setCheckInTime(day.atTime(9, 0));
        c.setCheckOutTime(day.atTime(17, 0));
        when(corrections.findById("c")).thenReturn(Optional.of(c));
        for (String other : List.of("ben", "carl", "dana")) {
            assertThrows(IllegalArgumentException.class, () -> correctionService.answer("c", other, true, ""));
            assertThrows(IllegalArgumentException.class, () -> correctionService.answer("c", other, false, "No"));
        }
        verify(attendance, never()).save(any());
        assertEquals("asha", correctionService.answer("c", "asha", true, "").getAnsweredBy());
        verify(attendance).save(any());
    }

    @Test
    void aFormerManagerLosesTheirSay() {
        leaveOf(ben);
        userService.setManager("ben", "dana", "hr");
        assertThrows(RuntimeException.class, () -> leaveService.approveLeave("leave", "asha", ""));
        leaveService.approveLeave("leave", "dana", "");
        userService.setManager("ben", " ", "hr");
        assertNull(ben.getManagerId());
    }

    private Leave on(User who, Leave.LeaveStatus status) {
        Leave l = leaveOf(who);
        l.setStatus(status);
        l.setReason("private");
        return l;
    }

    @Test
    void theCalendarShowsTeammatesButKeepsWaitingRequestsPrivate() {
        User eve = person("eve", "asha");
        User hr = person("hr", null);
        hr.setRole(User.Role.HR);
        List<Leave> all = List.of(on(carl, Leave.LeaveStatus.APPROVED), on(asha, Leave.LeaveStatus.APPROVED),
                on(ben, Leave.LeaveStatus.PENDING), on(eve, Leave.LeaveStatus.APPROVED), on(dana, Leave.LeaveStatus.APPROVED));
        YearMonth month = YearMonth.of(2027, 1);
        when(leaves.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(),
                org.mockito.ArgumentMatchers.eq(LocalDate.parse("2027-01-31")),
                org.mockito.ArgumentMatchers.eq(LocalDate.parse("2027-01-01")))).thenReturn(all);
        TeamService team = new TeamService(users, leaves, corrections);
        java.util.function.Function<String, List<String>> seenBy = id -> team.away(id, month).stream()
                .map(a -> a.name() + (a.waiting() ? "?" : "")).toList();
        assertEquals(List.of("asha", "eve"), seenBy.apply("eve")); // not that ben asked
        assertEquals(List.of("asha", "ben?", "eve"), seenBy.apply("ben"));
        assertEquals(List.of("asha", "ben?", "carl", "eve"), seenBy.apply("asha"));
        assertEquals(List.of("dana"), seenBy.apply("dana"));
        assertEquals(List.of("asha", "ben?", "carl", "dana", "eve"), seenBy.apply("hr"));
    }

    @Test
    void loopsAndUnconfirmedManagersAreRefused() {
        assertThrows(RuntimeException.class, () -> userService.setManager("ben", "ben", "hr"));
        assertThrows(RuntimeException.class, () -> userService.setManager("asha", "ben", "hr"));
        assertThrows(RuntimeException.class, () -> userService.setManager("carl", "ben", "hr"));
        dana.setVerified(false);
        assertThrows(RuntimeException.class, () -> userService.setManager("ben", "dana", "hr"));
        assertEquals("carl", asha.getManagerId());
        assertNull(carl.getManagerId());
        verify(users, never()).save(any());
    }

    @Test
    void theTeamPageShowsOnlyDirectReportsAndNoPrivateDetails() {
        when(users.findByManagerId("asha")).thenReturn(List.of(ben));
        Leave l1 = leaveOf(ben);
        when(leaves.findByEmployeeInOrderByCreatedAtDesc(List.of(ben))).thenReturn(List.of(l1));
        TeamService team = new TeamService(users, leaves, corrections);
        TeamService.Team view = team.view("asha");
        assertEquals("carl", view.manager());
        assertEquals(List.of("ben"), view.members().stream().map(TeamService.Member::id).toList());
        assertEquals(List.of("ben"), team.leaves("asha").stream().map(l -> l.getEmployeeId()).toList());
        team.corrections("asha");
        verify(corrections).findByUserIdInOrderByCreatedAtDesc(List.of("ben"));
        assertTrue(team.view("dana").members().isEmpty());
        assertTrue(team.leaves("dana").isEmpty());
    }
}
