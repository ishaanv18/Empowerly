package com.empowerly.service;

import com.empowerly.dto.LeaveRequest;
import com.empowerly.model.Attendance;
import com.empowerly.model.Leave;
import com.empowerly.model.LeaveBalance;
import com.empowerly.model.LeaveDays;
import com.empowerly.model.User;
import com.empowerly.repository.AttendanceRepository;
import com.empowerly.repository.LeaveBalanceRepository;
import com.empowerly.repository.LeaveDaysRepository;
import com.empowerly.repository.LeaveRepository;
import com.empowerly.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Service
public class LeaveService {

    private static final Logger logger = LoggerFactory.getLogger(LeaveService.class);

    @Autowired
    private LeaveRepository leaveRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LeaveBalanceRepository leaveBalanceRepository;

    @Autowired
    private LeaveDaysRepository leaveDays;

    @Autowired
    private AttendanceRepository attendanceRepository;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private NoticeService notices;

    @Autowired
    private WorkCalendarService calendar;

    @Transactional
    public Leave applyLeave(String userId, LeaveRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // Validate dates
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new RuntimeException("End date cannot be before start date");
        }

        if (request.getEndDate().isAfter(request.getStartDate().plusYears(1))) {
            throw new RuntimeException("Leave can't be longer than a year");
        }

        // Check for overlapping leaves
        if (hasOverlappingLeaves(user, request.getStartDate(), request.getEndDate())) {
            throw new RuntimeException("You already have a leave request for these dates");
        }

        Leave leave = new Leave();
        leave.setEmployee(user);
        leave.setLeaveType(request.getLeaveType() != null ? request.getLeaveType() : Leave.LeaveType.CASUAL_LEAVE);
        leave.setStartDate(request.getStartDate());
        leave.setEndDate(request.getEndDate());
        leave.setReason(request.getReason());
        leave.setStatus(Leave.LeaveStatus.PENDING);

        // Weekly days off and holidays don't use up leave
        List<LocalDate> workingDays = calendar.workingDays(leave.getStartDate(), leave.getEndDate());
        leave.setNumberOfDays(workingDays.size());
        if (leave.getNumberOfDays() == 0) {
            throw new RuntimeException("Those are already days off, so you don't need leave");
        }

        // Each day counts against the year it falls in
        if (!fits(user, leave.getLeaveType(), workingDays)) {
            leave.setIsUnpaid(true);
            logger.warn("Insufficient leave balance for user: {}. Marking as unpaid.", user.getEmail());
        }

        Leave saved = leaveRepository.save(leave);
        logger.info("Leave application submitted by: {} for dates {} to {} ({} days, type: {}, unpaid: {})",
                user.getEmail(), request.getStartDate(), request.getEndDate(),
                leave.getNumberOfDays(), leave.getLeaveType(), leave.getIsUnpaid());

        // Log audit trail
        auditLogService.logAction(
                user.getId(),
                "LEAVE_APPLY",
                "LEAVE",
                saved.getId(),
                "Leave application submitted",
                Map.of(
                        "startDate", leave.getStartDate().toString(),
                        "endDate", leave.getEndDate().toString(),
                        "type", leave.getLeaveType().toString(),
                        "days", leave.getNumberOfDays(),
                        "reason", leave.getReason()),
                null,
                null);

        notices.leaveAsked(saved);
        return saved;
    }

    public List<Leave> getMyLeaves(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        return leaveRepository.findByEmployeeOrderByCreatedAtDesc(user);
    }

    public List<Leave> getPendingLeaves() {
        return leaveRepository.findByStatusOrderByCreatedAtAsc(Leave.LeaveStatus.PENDING);
    }

    public List<Leave> getAllLeaves() {
        return leaveRepository.findAll();
    }

    @Transactional
    public Leave approveLeave(String leaveId, String hrUserId, String remarks) {
        Leave leave = leaveRepository.findById(leaveId)
                .orElseThrow(() -> new RuntimeException("Leave not found"));

        User hrUser = userRepository.findById(hrUserId)
                .orElseThrow(() -> new RuntimeException("HR user not found"));

        if (!TeamService.mayAnswer(hrUser, leave.getEmployee())) {
            throw new RuntimeException("Only HR, an admin or this person's manager can approve their leave");
        }

        if (leave.getStatus() != Leave.LeaveStatus.PENDING) {
            throw new RuntimeException("Leave is already " + leave.getStatus());
        }

        leave.setStatus(Leave.LeaveStatus.APPROVED);
        leave.setHrRemarks(remarks);
        leave.setApprovedBy(hrUser);
        leave.setApprovedAt(LocalDateTime.now());

        // The calendar, the yearly days or the balance may have changed since they asked, so it may now fit
        List<LocalDate> workingDays = calendar.workingDays(leave.getStartDate(), leave.getEndDate());
        if (unpaid(leave) && fits(leave.getEmployee(), leave.getLeaveType(), workingDays)) {
            leave.setIsUnpaid(false);
        }
        count(leave, workingDays);

        // Mark attendance as LEAVE for approved dates
        markAttendanceForLeave(leave, workingDays);

        Leave saved = leaveRepository.save(leave);
        logger.info("Leave approved by: {} for employee: {} ({} days deducted from {})",
                hrUser.getEmail(), leave.getEmployee().getEmail(),
                leave.getNumberOfDays(), leave.getLeaveType());

        // Log audit trail
        auditLogService.logAction(
                hrUserId,
                "LEAVE_APPROVE",
                "LEAVE",
                leave.getId(),
                "Leave approved for " + leave.getEmployee().getName(),
                Map.of(
                        "employeeId", leave.getEmployee().getId(),
                        "startDate", leave.getStartDate().toString(),
                        "endDate", leave.getEndDate().toString(),
                        "days", leave.getNumberOfDays(),
                        "type", leave.getLeaveType().toString()),
                null,
                null);

        notices.leaveAnswered(saved);
        return saved;
    }

    @Transactional
    public Leave rejectLeave(String leaveId, String hrUserId, String remarks) {
        Leave leave = leaveRepository.findById(leaveId)
                .orElseThrow(() -> new RuntimeException("Leave not found"));

        User hrUser = userRepository.findById(hrUserId)
                .orElseThrow(() -> new RuntimeException("HR user not found"));

        if (!TeamService.mayAnswer(hrUser, leave.getEmployee())) {
            throw new RuntimeException("Only HR, an admin or this person's manager can reject their leave");
        }

        if (leave.getStatus() != Leave.LeaveStatus.PENDING) {
            throw new RuntimeException("Leave is already " + leave.getStatus());
        }

        leave.setStatus(Leave.LeaveStatus.REJECTED);
        leave.setHrRemarks(remarks);
        leave.setApprovedBy(hrUser);
        leave.setApprovedAt(LocalDateTime.now());

        Leave saved = leaveRepository.save(leave);
        logger.info("Leave rejected by: {} for employee: {}", hrUser.getEmail(), leave.getEmployee().getEmail());

        // Log audit trail
        auditLogService.logAction(
                hrUserId,
                "LEAVE_REJECT",
                "LEAVE",
                leave.getId(),
                "Leave rejected for " + leave.getEmployee().getName(),
                Map.of(
                        "employeeId", leave.getEmployee().getId(),
                        "startDate", leave.getStartDate().toString(),
                        "reason", remarks),
                null,
                null);

        notices.leaveAnswered(saved);
        return saved;
    }

    @Transactional
    public void revokeLeave(String leaveId, String userId) {
        Leave leave = leaveRepository.findById(leaveId)
                .orElseThrow(() -> new RuntimeException("Leave request not found"));

        // Verify the leave belongs to the user
        if (!leave.getEmployee().getId().equals(userId)) {
            throw new RuntimeException("You can only cancel your own leave requests");
        }

        // Only pending leaves can be revoked
        if (leave.getStatus() != Leave.LeaveStatus.PENDING) {
            throw new RuntimeException("Only pending leave requests can be cancelled");
        }

        // Delete the leave request
        leaveRepository.delete(leave);
        logger.info("Leave request cancelled by user: {} for leave ID: {}", userId, leaveId);

        // Log audit trail
        auditLogService.logAction(
                userId,
                "LEAVE_CANCEL",
                "LEAVE",
                leaveId,
                "Leave request cancelled",
                Map.of(
                        "startDate", leave.getStartDate().toString(),
                        "endDate", leave.getEndDate().toString()),
                null,
                null);
    }

    public Leave getLeaveById(String leaveId) {
        return leaveRepository.findById(leaveId)
                .orElseThrow(() -> new RuntimeException("Leave not found"));
    }

    public LeaveBalance getLeaveBalance(String userId, int year) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        return getOrCreateLeaveBalance(user, year);
    }

    public Map<String, Object> getLeaveReport(String userId, int year) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        LeaveBalance balance = getOrCreateLeaveBalance(user, year);
        List<Leave> leaves = leaveRepository.findByEmployeeOrderByCreatedAtDesc(user);

        // Filter leaves for the specified year
        List<Leave> yearLeaves = leaves.stream()
                .filter(l -> l.getStartDate().getYear() <= year && l.getEndDate().getYear() >= year)
                .toList();

        Map<String, Object> report = new HashMap<>();
        report.put("leaveBalance", balance);
        report.put("leaveHistory", yearLeaves);
        report.put("totalLeaveTaken",
                balance.getCasualLeaveUsed() + balance.getSickLeaveUsed() + balance.getPaidLeaveUsed());
        report.put("totalLeaveRemaining",
                balance.getRemainingCasualLeave() + balance.getRemainingSickLeave() + balance.getRemainingPaidLeave());

        long approvedCount = yearLeaves.stream().filter(l -> l.getStatus() == Leave.LeaveStatus.APPROVED).count();
        long rejectedCount = yearLeaves.stream().filter(l -> l.getStatus() == Leave.LeaveStatus.REJECTED).count();
        long pendingCount = yearLeaves.stream().filter(l -> l.getStatus() == Leave.LeaveStatus.PENDING).count();

        report.put("approvedCount", approvedCount);
        report.put("rejectedCount", rejectedCount);
        report.put("pendingCount", pendingCount);

        return report;
    }

    /** Only saved once something is counted, so looking at a balance never writes one. */
    private LeaveBalance getOrCreateLeaveBalance(User user, int year) {
        LeaveBalance balance = leaveBalanceRepository.findByUserAndYear(user, year).orElseGet(() -> {
            LeaveBalance fresh = new LeaveBalance();
            fresh.setUser(user);
            fresh.setYear(year);
            return fresh;
        });
        leaveDays.findFirstByYearLessThanEqualOrderByYearDesc(year).ifPresent(d -> {
            balance.setCasualLeaveTotal(d.getCasual());
            balance.setSickLeaveTotal(d.getSick());
            balance.setPaidLeaveTotal(d.getPaid());
        });
        return balance;
    }

    private static boolean unpaid(Leave leave) {
        return Boolean.TRUE.equals(leave.getIsUnpaid());
    }

    private static Map<Integer, Integer> byYear(List<LocalDate> days) {
        return days.stream().collect(Collectors.groupingBy(LocalDate::getYear, TreeMap::new,
                Collectors.summingInt(d -> 1)));
    }

    /** Leave is paid or unpaid as a whole, so every year it touches needs enough days left. */
    private boolean fits(User user, Leave.LeaveType type, List<LocalDate> days) {
        return byYear(days).entrySet().stream()
                .allMatch(e -> getOrCreateLeaveBalance(user, e.getKey()).hasAvailableLeave(type, e.getValue()));
    }

    /** Takes paid leave off the balance of each year it falls in, and notes how it was counted. */
    private void count(Leave leave, List<LocalDate> days) {
        Map<String, Integer> counted = new TreeMap<>();
        byYear(days).forEach((year, n) -> {
            counted.put(String.valueOf(year), n);
            if (!unpaid(leave)) {
                LeaveBalance balance = getOrCreateLeaveBalance(leave.getEmployee(), year);
                balance.deductLeave(leave.getLeaveType(), n);
                leaveBalanceRepository.save(balance);
            }
        });
        leave.setNumberOfDays(days.size());
        leave.setDaysByYear(counted);
    }

    /** The days everyone gets this year and next. */
    public List<LeaveDays> yearlyDays() {
        int year = LocalDate.now().getYear();
        return List.of(yearlyDays(year), yearlyDays(year + 1));
    }

    private LeaveDays yearlyDays(int year) {
        LeaveBalance usual = new LeaveBalance();
        return leaveDays.findFirstByYearLessThanEqualOrderByYearDesc(year)
                .map(d -> new LeaveDays(year, d.getCasual(), d.getSick(), d.getPaid()))
                .orElseGet(() -> new LeaveDays(year, usual.getCasualLeaveTotal(), usual.getSickLeaveTotal(),
                        usual.getPaidLeaveTotal()));
    }

    public List<LeaveDays> setYearlyDays(int year, LeaveDays chosen, String hrUserId) {
        int now = LocalDate.now().getYear();
        if (year != now && year != now + 1) {
            throw new IllegalArgumentException("You can only change this year or next year");
        }
        for (Integer n : new Integer[] { chosen.getCasual(), chosen.getSick(), chosen.getPaid() }) {
            if (n == null || n < 0 || n > 100) {
                throw new IllegalArgumentException("Use a whole number of days from 0 to 100");
            }
        }
        // Next year follows this one until it's set, so fix it first or changing this year would change it too
        LeaveDays next = yearlyDays(now + 1);
        if (year == now) {
            leaveDays.save(next);
        }
        leaveDays.save(new LeaveDays(year, chosen.getCasual(), chosen.getSick(), chosen.getPaid()));
        auditLogService.logAction(hrUserId, "LEAVE_DAYS_UPDATE", "LEAVE", String.valueOf(year),
                "Yearly leave changed for " + year,
                Map.of("casual", chosen.getCasual(), "sick", chosen.getSick(), "paid", chosen.getPaid()), null, null);
        return yearlyDays();
    }

    /** Approved leave from before days were counted in the year they fall in. */
    public record Miscounted(String id, String name, Leave.LeaveType leaveType, LocalDate startDate, LocalDate endDate,
            int numberOfDays, boolean unpaid, int countedIn) {
    }

    public List<Miscounted> miscounted() {
        return leaveRepository.findByStatusOrderByCreatedAtAsc(Leave.LeaveStatus.APPROVED).stream()
                .filter(this::isMiscounted)
                .map(l -> new Miscounted(l.getId(), l.getEmployee().getName(), l.getLeaveType(), l.getStartDate(),
                        l.getEndDate(), l.getNumberOfDays(), unpaid(l), countedIn(l)))
                .toList();
    }

    /** Paid leave came off the year of approval. Unpaid leave was measured against the year it was asked for. */
    private static int countedIn(Leave leave) {
        boolean asked = unpaid(leave) && leave.getCreatedAt() != null;
        return (asked ? leave.getCreatedAt() : leave.getApprovedAt()).getYear();
    }

    private boolean isMiscounted(Leave leave) {
        LocalDate today = LocalDate.now();
        if (leave.getDaysByYear() != null || leave.getApprovedAt() == null || leave.getEmployee() == null
                || leave.getEndDate().getYear() < today.getYear()) {
            return false;
        }
        int year = countedIn(leave);
        if (leave.getStartDate().getYear() == year && leave.getEndDate().getYear() == year) {
            return false;
        }
        // Months that are over have usually been paid already, so unpaid leave in them stays as it is
        return !unpaid(leave) || (!leave.getStartDate().isBefore(today.withDayOfMonth(1))
                && fits(leave.getEmployee(), leave.getLeaveType(),
                        calendar.workingDays(leave.getStartDate(), leave.getEndDate())));
    }

    @Transactional
    public List<Miscounted> recount(String leaveId, String hrUserId) {
        Leave leave = getLeaveById(leaveId);
        if (leave.getStatus() != Leave.LeaveStatus.APPROVED || !isMiscounted(leave)) {
            throw new IllegalArgumentException("This leave is already counted in the right year");
        }
        int from = countedIn(leave);
        if (unpaid(leave)) {
            leave.setIsUnpaid(false);
        } else {
            LeaveBalance old = getOrCreateLeaveBalance(leave.getEmployee(), from);
            old.deductLeave(leave.getLeaveType(), -leave.getNumberOfDays());
            leaveBalanceRepository.save(old);
        }
        count(leave, calendar.workingDays(leave.getStartDate(), leave.getEndDate()));
        leaveRepository.save(leave);
        auditLogService.logAction(hrUserId, "LEAVE_RECOUNT", "LEAVE", leaveId,
                "Leave counted again for " + leave.getEmployee().getName(),
                Map.of("wasCountedIn", from, "nowCountedIn", leave.getDaysByYear().toString()), null, null);
        return miscounted();
    }

    private boolean hasOverlappingLeaves(User user, LocalDate startDate, LocalDate endDate) {
        List<Leave> existingLeaves = leaveRepository.findByEmployeeOrderByCreatedAtDesc(user);

        return existingLeaves.stream()
                .filter(l -> l.getStatus() != Leave.LeaveStatus.REJECTED)
                .anyMatch(l -> {
                    return !(endDate.isBefore(l.getStartDate()) || startDate.isAfter(l.getEndDate()));
                });
    }

    private void markAttendanceForLeave(Leave leave, List<LocalDate> workingDays) {
        for (LocalDate currentDate : workingDays) {
            // Create attendance record for each leave day
            Attendance attendance = new Attendance();
            attendance.setUser(leave.getEmployee());
            attendance.setDate(currentDate);
            attendance.setCheckInTime(LocalDateTime.of(currentDate, LocalTime.of(9, 0)));
            attendance.setCheckOutTime(LocalDateTime.of(currentDate, LocalTime.of(17, 0)));
            attendance.setStatus("LEAVE");
            attendance.setAttendanceStatus("LEAVE");
            attendance.setDurationMinutes(480L); // 8 hours
            attendance.setTotalWorkHours(8.0);
            attendance.setIsLate(false);
            attendance.setIsOvertime(false);
            attendance.setOvertimeMinutes(0L);

            attendanceRepository.save(attendance);
            logger.debug("Marked attendance as LEAVE for user: {} on date: {}",
                    leave.getEmployee().getEmail(), currentDate);
        }
    }
}
