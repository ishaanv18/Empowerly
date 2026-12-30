package com.empowerly.service;

import com.empowerly.model.Meeting;
import com.empowerly.model.MeetingParticipant;
import com.empowerly.model.User;
import com.empowerly.repository.AttendanceRepository;
import com.empowerly.repository.MeetingParticipantRepository;
import com.empowerly.repository.MeetingRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Who is in right now. Gives no times and no reasons: someone on leave is simply away. */
@Service
@RequiredArgsConstructor
public class OfficeService {

    /** Closing the browser can leave a person marked as joined, so a call stops counting this long after it should end. */
    static final int GRACE_MINUTES = 60;

    private final UserRepository users;
    private final AttendanceRepository attendance;
    private final MeetingRepository meetings;
    private final MeetingParticipantRepository guests;

    public enum State { IN, CALL, AWAY }

    public record Seat(String id, String name, User.Department department, State state) {
    }

    /** HR and admins see everyone. Others see themselves, their manager, people with the same manager and their reports. */
    public List<Seat> now(String userId) {
        User me = users.findById(userId).orElseThrow(() -> new RuntimeException("User not found"));
        LocalDateTime now = LocalDateTime.now();
        Set<String> in = attendance.findByCheckInTimeBetween(LocalDate.now().atStartOfDay(),
                        LocalDateTime.of(LocalDate.now(), LocalTime.MAX)).stream()
                .filter(a -> "CHECKED_IN".equals(a.getStatus()) && a.getUser() != null)
                .map(a -> a.getUser().getId()).collect(Collectors.toSet());
        Set<String> calling = calling(now);
        return visible(me).stream()
                .filter(u -> u.isVerified() && u.isActive())
                .map(u -> new Seat(u.getId(), u.getName(), u.getDepartment(), calling.contains(u.getId()) ? State.CALL
                        : in.contains(u.getId()) ? State.IN : State.AWAY))
                .sorted(Comparator.comparing(Seat::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
    }

    private Collection<User> visible(User me) {
        if (me.getRole() != User.Role.EMPLOYEE) return users.findAll();
        Stream<User> above = me.getManagerId() == null ? Stream.empty() : Stream.concat(
                users.findById(me.getManagerId()).stream(), users.findByManagerId(me.getManagerId()).stream());
        return Stream.of(Stream.of(me), above, users.findByManagerId(me.getId()).stream())
                .flatMap(Function.identity())
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a)).values();
    }

    private Set<String> calling(LocalDateTime now) {
        Map<String, Meeting> live = meetings.findActiveMeetings().stream()
                .collect(Collectors.toMap(Meeting::getId, Function.identity()));
        if (live.isEmpty()) return Set.of();
        return guests.findByMeetingIdIn(List.copyOf(live.keySet())).stream()
                .filter(g -> g.getStatus() == MeetingParticipant.ParticipantStatus.JOINED && g.getJoinedAt() != null)
                .filter(g -> {
                    Integer planned = live.get(g.getMeetingId()).getDuration();
                    return g.getJoinedAt().plusMinutes((planned == null ? 0 : planned) + GRACE_MINUTES).isAfter(now);
                })
                .map(MeetingParticipant::getUserId).collect(Collectors.toSet());
    }
}
