package com.empowerly.controller;

import com.empowerly.config.JwtUtil;
import com.empowerly.dto.LeaveActionRequest;
import com.empowerly.dto.LeaveDTO;
import com.empowerly.dto.LeaveRequest;
import com.empowerly.model.Leave;
import com.empowerly.model.LeaveDays;
import com.empowerly.service.LeaveService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/leave")
@CrossOrigin(origins = "*")
public class LeaveController {

    @Autowired
    private LeaveService leaveService;

    @Autowired
    private JwtUtil jwtUtil;

    private String getUserIdFromToken(String token) {
        String jwtToken = token.replace("Bearer ", "");
        return jwtUtil.getUserIdFromToken(jwtToken);
    }

    @PostMapping("/apply")
    public ResponseEntity<?> applyLeave(
            @RequestHeader("Authorization") String token,
            @Valid @RequestBody LeaveRequest request) {
        try {
            String userId = getUserIdFromToken(token);
            Leave leave = leaveService.applyLeave(userId, request);
            return ResponseEntity.ok(leave);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @GetMapping("/my-leaves")
    public ResponseEntity<?> getMyLeaves(@RequestHeader("Authorization") String token) {
        try {
            String userId = getUserIdFromToken(token);
            List<Leave> leaves = leaveService.getMyLeaves(userId);
            return ResponseEntity.ok(leaves);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public ResponseEntity<?> getPendingLeaves(@RequestHeader("Authorization") String token) {
        try {
            List<Leave> leaves = leaveService.getPendingLeaves();
            List<LeaveDTO> leaveDTOs = leaves.stream()
                    .map(LeaveDTO::fromLeave)
                    .collect(Collectors.toList());
            return ResponseEntity.ok(leaveDTOs);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @GetMapping("/all")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public ResponseEntity<?> getAllLeaves(@RequestHeader("Authorization") String token) {
        try {
            List<Leave> leaves = leaveService.getAllLeaves();
            List<LeaveDTO> leaveDTOs = leaves.stream()
                    .map(LeaveDTO::fromLeave)
                    .collect(Collectors.toList());
            return ResponseEntity.ok(leaveDTOs);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @PostMapping("/approve/{leaveId}")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public ResponseEntity<?> approveLeave(
            @RequestHeader("Authorization") String token,
            @PathVariable String leaveId,
            @RequestBody LeaveActionRequest request) {
        try {
            String userId = getUserIdFromToken(token);
            Leave leave = leaveService.approveLeave(leaveId, userId, request.getRemarks());
            return ResponseEntity.ok(leave);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @PostMapping("/reject/{leaveId}")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public ResponseEntity<?> rejectLeave(
            @RequestHeader("Authorization") String token,
            @PathVariable String leaveId,
            @RequestBody LeaveActionRequest request) {
        try {
            String userId = getUserIdFromToken(token);
            Leave leave = leaveService.rejectLeave(leaveId, userId, request.getRemarks());
            return ResponseEntity.ok(leave);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    /** Everyone may see the yearly days. Only HR and admins may change them. */
    @GetMapping("/days")
    public List<LeaveDays> yearlyDays() {
        return leaveService.yearlyDays();
    }

    @PutMapping("/days/{year}")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public List<LeaveDays> setYearlyDays(@PathVariable int year, @RequestBody LeaveDays days, Authentication who) {
        return leaveService.setYearlyDays(year, days, who.getName());
    }

    @GetMapping("/miscounted")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public List<LeaveService.Miscounted> miscounted() {
        return leaveService.miscounted();
    }

    @PostMapping("/miscounted/{leaveId}")
    @PreAuthorize("hasAnyRole('HR', 'ADMIN')")
    public List<LeaveService.Miscounted> recount(@PathVariable String leaveId, Authentication who) {
        return leaveService.recount(leaveId, who.getName());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> refused(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @GetMapping("/{leaveId}")
    public ResponseEntity<?> getLeaveById(
            @PathVariable String leaveId,
            Authentication authentication) {
        try {
            Leave leave = leaveService.getLeaveById(leaveId);
            boolean isOwner = leave.getEmployee() != null
                    && leave.getEmployee().getId().equals(authentication.getName());
            boolean isManager = authentication.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_HR") || a.getAuthority().equals("ROLE_ADMIN"));
            if (!isOwner && !isManager) {
                return ResponseEntity.status(403).build();
            }
            return ResponseEntity.ok(leave);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @GetMapping("/balance")
    public ResponseEntity<?> getLeaveBalance(@RequestHeader("Authorization") String token) {
        try {
            String userId = getUserIdFromToken(token);
            int currentYear = java.time.LocalDate.now().getYear();
            var balance = leaveService.getLeaveBalance(userId, currentYear);
            return ResponseEntity.ok(balance);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @GetMapping("/balance/{year}")
    public ResponseEntity<?> getLeaveBalanceForYear(
            @RequestHeader("Authorization") String token,
            @PathVariable int year) {
        try {
            String userId = getUserIdFromToken(token);
            var balance = leaveService.getLeaveBalance(userId, year);
            return ResponseEntity.ok(balance);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @GetMapping("/report/{year}")
    public ResponseEntity<?> getLeaveReport(
            @RequestHeader("Authorization") String token,
            @PathVariable int year) {
        try {
            String userId = getUserIdFromToken(token);
            var report = leaveService.getLeaveReport(userId, year);
            return ResponseEntity.ok(report);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }

    @DeleteMapping("/revoke/{leaveId}")
    public ResponseEntity<?> revokeLeave(
            @RequestHeader("Authorization") String token,
            @PathVariable String leaveId) {
        try {
            String userId = getUserIdFromToken(token);
            leaveService.revokeLeave(leaveId, userId);
            Map<String, String> response = new HashMap<>();
            response.put("message", "Leave request cancelled successfully");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }
}
