package com.empowerly.service;

import com.empowerly.model.*;
import com.empowerly.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/** One month for the whole company: attendance and leave as they stand now, and pay from that month's payroll. */
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final UserRepository users;
    private final AttendanceRepository attendance;
    private final LeaveRepository leaves;
    private final PayrollRepository payrolls;
    private final PayrollEntryRepository entries;
    private final WorkCalendarService calendar;
    private final LetterTemplates letters;
    private final AuditLogService audit;

    public record Pay(double gross, double deductions, double net) {
    }

    /** Days are empty for someone whose account is gone, and pay for someone who isn't in the payroll. */
    public record Line(String id, String name, User.Department department, DayCount days, Pay pay) {
    }

    /** The department is empty for the whole company, and for people whose account is gone. */
    public record Group(User.Department department, int people, DayCount days, Pay pay) {
    }

    /** @param payroll empty when no payroll has been filled for the month */
    public record Report(int year, int month, boolean finished, PayrollStatus payroll, List<Line> people,
            List<Group> departments, Group total) {
    }

    public Report month(int year, int month) {
        if (month < 1 || month > 12 || year < 2000 || year > 2100) {
            throw new IllegalArgumentException("Choose a month from 1 to 12 and a real year");
        }
        YearMonth asked = YearMonth.of(year, month);
        LocalDate today = LocalDate.now(INDIA);
        if (asked.isAfter(YearMonth.from(today))) {
            throw new IllegalArgumentException("That month hasn't started yet");
        }
        LocalDate first = asked.atDay(1), last = asked.atEndOfMonth();
        List<LocalDate> workingDays = calendar.workingDays(asked);
        Map<String, List<Attendance>> rows = attendance.findByDateBetween(first.minusDays(1), last.plusDays(1)).stream()
                .filter(a -> a.getUser() != null).collect(Collectors.groupingBy(a -> a.getUser().getId()));
        Map<String, List<Leave>> off = leaves.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                List.of(Leave.LeaveStatus.APPROVED), last, first).stream()
                .filter(l -> l.getEmployee() != null).collect(Collectors.groupingBy(l -> l.getEmployee().getId()));
        Optional<Payroll> payroll = payrolls.findByMonthAndYear(month, year);
        Map<String, PayrollEntry> pay = new LinkedHashMap<>();
        payroll.ifPresent(p -> entries.findByPayrollId(p.getId()).forEach(e -> pay.put(e.getEmployeeId(), e)));

        List<Line> people = new ArrayList<>();
        for (User u : users.findAll()) {
            PayrollEntry paid = pay.remove(u.getId());
            boolean seen = paid != null || rows.containsKey(u.getId()) || off.containsKey(u.getId());
            boolean here = u.isVerified() && u.isActive()
                    && (u.getCreatedAt() == null || !u.getCreatedAt().toLocalDate().isAfter(last));
            if (seen || here) {
                people.add(new Line(u.getId(), u.getName(), u.getDepartment(),
                        DayCount.of(off.getOrDefault(u.getId(), List.of()), rows.getOrDefault(u.getId(), List.of()),
                                workingDays, today), pay(paid)));
            }
        }
        // Paid that month, but the account has been removed since. Without them the total wouldn't match payroll
        pay.values().forEach(e -> people.add(new Line(e.getEmployeeId(), e.getEmployeeName(), null, null, pay(e))));
        people.sort(Comparator.comparing(l -> l.name() == null ? "" : l.name(), String.CASE_INSENSITIVE_ORDER));

        List<Group> departments = people.stream().collect(Collectors.groupingBy(l -> Optional.ofNullable(l.department())))
                .entrySet().stream().map(e -> group(e.getKey().orElse(null), e.getValue()))
                .sorted(Comparator.comparing(g -> g.department() == null ? "~" : g.department().name())).toList();
        boolean filled = people.stream().anyMatch(l -> l.pay() != null);
        return new Report(year, month, last.isBefore(today), filled ? payroll.get().getStatus() : null, people,
                departments, group(null, people));
    }

    public byte[] excel(int year, int month, String userId) {
        Report r = month(year, month);
        List<List<Object>> people = new ArrayList<>();
        people.add(List.of("Name", "Department", "Working days", "Present", "Half days", "Late", "Paid leave",
                "Unpaid leave", "No record", "Hours worked", "Overtime hours", "Gross pay", "Deductions", "Net pay"));
        r.people().forEach(l -> people.add(row(l.name(), department(l.department()), l.days(), l.pay())));
        people.add(row("Total", "", r.total().days(), r.total().pay()));

        List<List<Object>> groups = new ArrayList<>();
        groups.add(List.of("Department", "People", "Working days", "Present", "Half days", "Late", "Paid leave",
                "Unpaid leave", "No record", "Hours worked", "Overtime hours", "Gross pay", "Deductions", "Net pay"));
        r.departments().forEach(g -> groups.add(row(department(g.department()), g.people(), g.days(), g.pay())));
        groups.add(row("Total", r.total().people(), r.total().days(), r.total().pay()));

        List<List<Object>> about = List.of(List.of("Empowerly monthly report", title(r)), List.of("Made on",
                LocalDate.now(INDIA).toString()), List.of("Pay", payNote(r)), List.of("Days", DAYS_NOTE));
        log(userId, "Excel", r);
        return Spreadsheet.of(List.of(new Spreadsheet.Sheet("People", people, true),
                new Spreadsheet.Sheet("Departments", groups, true), new Spreadsheet.Sheet("About", about, false)));
    }

    public byte[] pdf(int year, int month, String userId) {
        Report r = month(year, month);
        byte[] file = letters.report(r, LocalDate.now(INDIA));
        log(userId, "PDF", r);
        return file;
    }

    static final String DAYS_NOTE = "Days are counted from attendance and approved leave as they are now. No record "
            + "means a working day with no check-in and no approved leave.";

    static String title(Report r) {
        return EmailTemplates.monthName(r.month()) + " " + r.year() + (r.finished() ? "" : ", so far");
    }

    static String payNote(Report r) {
        if (r.payroll() == null) {
            return "No payroll has been filled for this month, so pay is empty.";
        }
        return switch (r.payroll()) {
            case APPROVED -> "From the approved payroll.";
            case REJECTED -> "From a payroll that was rejected, so it isn't final.";
            default -> "From a payroll that isn't approved yet, so it can still change.";
        };
    }

    static String department(User.Department d) {
        return d == null ? "Account removed" : LetterTemplates.department(d);
    }

    private static List<Object> row(Object first, Object second, DayCount d, Pay p) {
        List<Object> row = new ArrayList<>(Arrays.asList(first, second));
        row.addAll(d == null ? Collections.nCopies(9, null) : List.of(d.working(), d.present(), d.halfDays(), d.late(),
                d.paidLeave(), d.unpaidLeave(), d.missing(), d.hours(), d.overtimeHours()));
        row.addAll(p == null ? Collections.nCopies(3, null) : List.of(p.gross(), p.deductions(), p.net()));
        return row;
    }

    private static Pay pay(PayrollEntry e) {
        return e == null ? null : new Pay(e.getGrossSalary(), e.getGrossSalary() - e.getNetSalary(), e.getNetSalary());
    }

    private static Group group(User.Department department, List<Line> people) {
        List<Pay> paid = people.stream().map(Line::pay).filter(Objects::nonNull).toList();
        return new Group(department, people.size(),
                DayCount.sum(people.stream().map(Line::days).filter(Objects::nonNull).toList()),
                paid.isEmpty() ? null : new Pay(paid.stream().mapToDouble(Pay::gross).sum(),
                        paid.stream().mapToDouble(Pay::deductions).sum(), paid.stream().mapToDouble(Pay::net).sum()));
    }

    /** The files hold everyone's pay, so each download leaves a trace. */
    private void log(String userId, String kind, Report r) {
        audit.logAction(userId, "REPORT_DOWNLOAD", "REPORT", r.year() + "-" + r.month(),
                "Monthly report for " + title(r) + " downloaded as " + kind,
                Map.of("month", r.month(), "year", r.year()), null, null);
    }
}
