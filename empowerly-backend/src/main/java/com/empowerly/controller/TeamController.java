package com.empowerly.controller;

import com.empowerly.dto.LeaveDTO;
import com.empowerly.model.AttendanceCorrection;
import com.empowerly.service.AttendanceCorrectionService;
import com.empowerly.service.LeaveService;
import com.empowerly.service.OfficeService;
import com.empowerly.service.TeamService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

/** Open to anyone signed in: every answer is about their own team, and the services check that again. */
@RestController
@RequestMapping("/api/team")
@RequiredArgsConstructor
public class TeamController {

    private final TeamService team;
    private final LeaveService leaves;
    private final AttendanceCorrectionService corrections;
    private final OfficeService office;

    @GetMapping
    public TeamService.Team view(Authentication who) {
        return team.view(who.getName());
    }

    /** Who is in, away or in a call at this moment. */
    @GetMapping("/office")
    public List<OfficeService.Seat> office(Authentication who) {
        return office.now(who.getName());
    }

    @GetMapping("/calendar")
    public List<TeamService.Away> calendar(@RequestParam int year, @RequestParam int month, Authentication who) {
        return team.away(who.getName(), YearMonth.of(year, month));
    }

    @GetMapping("/leaves")
    public List<LeaveDTO> leaves(Authentication who) {
        return team.leaves(who.getName());
    }

    @PostMapping("/leaves/{id}/approve")
    public LeaveDTO approveLeave(@PathVariable String id, @RequestBody Map<String, String> body, Authentication who) {
        return LeaveDTO.fromLeave(leaves.approveLeave(id, who.getName(), remark(body)));
    }

    @PostMapping("/leaves/{id}/reject")
    public LeaveDTO rejectLeave(@PathVariable String id, @RequestBody Map<String, String> body, Authentication who) {
        return LeaveDTO.fromLeave(leaves.rejectLeave(id, who.getName(), remark(body)));
    }

    @GetMapping("/corrections")
    public List<AttendanceCorrection> corrections(Authentication who) {
        return team.corrections(who.getName());
    }

    @PostMapping("/corrections/{id}/approve")
    public AttendanceCorrection approve(@PathVariable String id, @RequestBody Map<String, String> body, Authentication who) {
        return corrections.answer(id, who.getName(), true, remark(body));
    }

    @PostMapping("/corrections/{id}/reject")
    public AttendanceCorrection reject(@PathVariable String id, @RequestBody Map<String, String> body, Authentication who) {
        return corrections.answer(id, who.getName(), false, remark(body));
    }

    private static String remark(Map<String, String> body) {
        return body.getOrDefault("remarks", "");
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, String>> refused(RuntimeException e) {
        return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
    }
}
