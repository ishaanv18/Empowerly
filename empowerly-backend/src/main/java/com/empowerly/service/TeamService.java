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

    public List<LeaveDTO> leaves(String managerId) {
        return users.findByManagerId(managerId).stream()
                .flatMap(p -> leaves.findByEmployeeOrderByCreatedAtDesc(p).stream())
                .map((Leave l) -> LeaveDTO.fromLeave(l))
                .toList();
    }

    public List<AttendanceCorrection> corrections(String managerId) {
        List<String> ids = users.findByManagerId(managerId).stream().map(User::getId).toList();
        return corrections.findByUserIdInOrderByCreatedAtDesc(ids);
    }
}
