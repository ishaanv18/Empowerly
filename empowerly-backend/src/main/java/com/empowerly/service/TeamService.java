package com.empowerly.service;

import com.empowerly.dto.LeaveDTO;
import com.empowerly.model.AttendanceCorrection;
import com.empowerly.model.Leave;
import com.empowerly.model.User;
import com.empowerly.repository.AttendanceCorrectionRepository;
import com.empowerly.repository.LeaveRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

/** What a manager sees: the people who report straight to them, and what those people asked for. */
@Service
@RequiredArgsConstructor
public class TeamService {

    private final UserRepository users;
    private final LeaveRepository leaves;
    private final AttendanceCorrectionRepository corrections;

    public record Member(String id, String name, String email, User.Department department) {
        static Member of(User u) {
            return new Member(u.getId(), u.getName(), u.getEmail(), u.getDepartment());
        }
    }

    /** The manager is only a name, and null when there is none. */
    public record Team(String manager, List<Member> members) {
    }

    /** Leaves out the type and reason on purpose: colleagues only need to know who is away. */
    public record Away(String personId, String name, LocalDate start, LocalDate end, boolean waiting) {
    }

    /** HR and admins can answer anyone's requests, a manager only those of their own people. */
    static boolean mayAnswer(User who, User person) {
        return who.getRole() == User.Role.HR || who.getRole() == User.Role.ADMIN
                || (who.getId() != null && who.getId().equals(person.getManagerId()));
    }

    public Team view(String userId) {
        String manager = users.findById(userId).map(User::getManagerId).flatMap(users::findById)
                .map(User::getName).orElse(null);
        return new Team(manager, users.findByManagerId(userId).stream().map(Member::of)
                .sorted(Comparator.comparing(Member::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList());
    }

    /**
     * HR and admins see everyone. Others see their manager, the people who share that manager and their own reports.
     * Requests still waiting only show to those who can answer them, and to the person who asked.
     */
    public List<Away> away(String userId, YearMonth month) {
        User me = users.findById(userId).orElseThrow(() -> new RuntimeException("User not found"));
        return leaves.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        List.of(Leave.LeaveStatus.APPROVED, Leave.LeaveStatus.PENDING), month.atEndOfMonth(), month.atDay(1))
                .stream()
                .filter(l -> l.getEmployee() != null && l.getEmployee().getId() != null)
                .filter(l -> {
                    User p = l.getEmployee();
                    boolean open = p.getId().equals(userId) || mayAnswer(me, p);
                    return open || (l.getStatus() == Leave.LeaveStatus.APPROVED && sameTeam(me, p));
                })
                .map(l -> new Away(l.getEmployee().getId(), l.getEmployee().getName(), l.getStartDate(), l.getEndDate(),
                        l.getStatus() == Leave.LeaveStatus.PENDING))
                .sorted(Comparator.comparing(Away::start).thenComparing(Away::name, Comparator.nullsLast(String::compareTo)))
                .toList();
    }

    private static boolean sameTeam(User me, User other) {
        return me.getManagerId() != null
                && (me.getManagerId().equals(other.getId()) || me.getManagerId().equals(other.getManagerId()));
    }

    public List<LeaveDTO> leaves(String managerId) {
        List<User> people = users.findByManagerId(managerId);
        return people.isEmpty() ? List.of() : leaves.findByEmployeeInOrderByCreatedAtDesc(people).stream()
                .map((Leave l) -> LeaveDTO.fromLeave(l))
                .toList();
    }

    public List<AttendanceCorrection> corrections(String managerId) {
        List<String> ids = users.findByManagerId(managerId).stream().map(User::getId).toList();
        return corrections.findByUserIdInOrderByCreatedAtDesc(ids);
    }
}
