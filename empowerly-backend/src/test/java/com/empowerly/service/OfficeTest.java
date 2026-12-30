package com.empowerly.service;

import com.empowerly.model.Attendance;
import com.empowerly.model.Meeting;
import com.empowerly.model.MeetingParticipant;
import com.empowerly.model.User;
import com.empowerly.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.empowerly.service.OfficeService.State.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OfficeTest {

    private final UserRepository users = mock(UserRepository.class);
    private final AttendanceRepository attendance = mock(AttendanceRepository.class);
    private final MeetingRepository meetings = mock(MeetingRepository.class);
    private final MeetingParticipantRepository guests = mock(MeetingParticipantRepository.class);
    private final OfficeService office = new OfficeService(users, attendance, meetings, guests);
    private final Map<String, User> all = new LinkedHashMap<>();

    private User person(String id, User.Role role, String manager) {
        User u = new User();
        u.setId(id);
        u.setName(id);
        u.setRole(role);
        u.setManagerId(manager);
        u.setVerified(true);
        all.put(id, u);
        return u;
    }

    private Attendance day(String id, String status) {
        Attendance a = new Attendance();
        a.setUser(all.get(id));
        a.setStatus(status);
        return a;
    }

    private MeetingParticipant guest(String id, MeetingParticipant.ParticipantStatus status, int minutesAgo) {
        MeetingParticipant p = new MeetingParticipant("m", id);
        p.setStatus(status);
        p.setJoinedAt(LocalDateTime.now().minusMinutes(minutesAgo));
        return p;
    }

    private Map<String, OfficeService.State> seenBy(String id) {
        return office.now(id).stream().collect(Collectors.toMap(OfficeService.Seat::id, OfficeService.Seat::state));
    }

    @BeforeEach
    void company() {
        person("hr", User.Role.HR, null);
        person("lead", User.Role.EMPLOYEE, "top");
        person("top", User.Role.EMPLOYEE, null);
        person("asha", User.Role.EMPLOYEE, "lead");
        person("mei", User.Role.EMPLOYEE, "lead");
        person("report", User.Role.EMPLOYEE, "asha");
        person("other", User.Role.EMPLOYEE, null);
        person("new", User.Role.EMPLOYEE, "lead").setVerified(false);
        person("gone", User.Role.EMPLOYEE, "lead").setActive(false);
        when(users.findAll()).thenReturn(List.copyOf(all.values()));
        when(users.findById(any())).thenAnswer(i -> Optional.ofNullable(all.get(i.<String>getArgument(0))));
        when(users.findByManagerId(any())).thenAnswer(i -> all.values().stream()
                .filter(u -> i.getArgument(0).equals(u.getManagerId())).toList());
    }

    @Test
    void employeesSeeOnlyTheirTeam() {
        assertEquals(Set.of("asha", "mei", "lead", "report"), seenBy("asha").keySet());
        assertEquals(Set.of("other"), seenBy("other").keySet(), "no manager does not mean everyone without a manager");
        verify(users, never()).findAll();
    }

    @Test
    void hrSeesEveryoneWhoWorksHere() {
        assertEquals(Set.of("hr", "lead", "top", "asha", "mei", "report", "other"), seenBy("hr").keySet());
    }

    @Test
    void onlyAnOpenCheckInCountsAsInAndLeaveIsJustAway() {
        when(attendance.findByCheckInTimeBetween(any(), any())).thenReturn(
                List.of(day("asha", "CHECKED_IN"), day("mei", "CHECKED_OUT"), day("report", "LEAVE")));
        assertEquals(Map.of("asha", IN, "mei", AWAY, "lead", AWAY, "report", AWAY), seenBy("asha"));
    }

    @Test
    void aCallShowsUntilLeavingAndNeverGetsStuck() {
        when(attendance.findByCheckInTimeBetween(any(), any())).thenReturn(List.of(day("mei", "CHECKED_IN")));
        Meeting m = new Meeting("Plan", "", "asha", LocalDateTime.now(), 30);
        m.setId("m");
        when(meetings.findActiveMeetings()).thenReturn(List.of(m));
        when(guests.findByMeetingIdIn(List.of("m"))).thenReturn(List.of(
                guest("asha", MeetingParticipant.ParticipantStatus.JOINED, 80),
                guest("mei", MeetingParticipant.ParticipantStatus.JOINED, 100),
                guest("lead", MeetingParticipant.ParticipantStatus.LEFT, 5),
                guest("report", MeetingParticipant.ParticipantStatus.INVITED, 5)));
        assertEquals(Map.of("asha", CALL, "mei", IN, "lead", AWAY, "report", AWAY), seenBy("asha"));
    }

    @Test
    void anAnswerHoldsNoTimesOrReasons() {
        assertEquals(List.of("id", "name", "department", "state"),
                Arrays.stream(OfficeService.Seat.class.getRecordComponents()).map(c -> c.getName()).toList());
    }
}
