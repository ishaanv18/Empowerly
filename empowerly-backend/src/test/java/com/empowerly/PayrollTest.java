package com.empowerly;

import com.empowerly.dto.PayrollEntryResponse;
import com.empowerly.dto.UpdatePayrollEntryRequest;
import com.empowerly.model.*;
import com.empowerly.repository.*;
import com.empowerly.service.AuditLogService;
import com.empowerly.service.LetterTemplates;
import com.empowerly.service.NoticeService;
import com.empowerly.service.PayrollService;
import com.empowerly.service.WorkCalendarService;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** November 2026 starts on a Sunday and has 21 weekdays. */
class PayrollTest {

    private static final YearMonth NOV = YearMonth.of(2026, 11);

    private final PayrollRepository payrolls = mock(PayrollRepository.class);
    private final PayrollEntryRepository entries = mock(PayrollEntryRepository.class);
    private final SalaryStructureRepository salaries = mock(SalaryStructureRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final AttendanceRepository attendance = mock(AttendanceRepository.class);
    private final LeaveRepository leaves = mock(LeaveRepository.class);
    private final WorkWeekRepository weeks = mock(WorkWeekRepository.class);
    private final HolidayRepository holidays = mock(HolidayRepository.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final WorkCalendarService calendar = new WorkCalendarService(weeks, holidays, audit);
    private final PayslipRepository payslips = mock(PayslipRepository.class);
    private final NoticeService notices = mock(NoticeService.class);
    private final PayrollService service = new PayrollService(payrolls, entries, salaries, payslips, users, audit,
            attendance, leaves, calendar, notices, new LetterTemplates("Ishaan"));

    private final Map<String, PayrollEntry> saved = new LinkedHashMap<>();
    private final List<Attendance> days = new ArrayList<>();
    private final List<Leave> off = new ArrayList<>();
    private final Payroll run = new Payroll();

    @BeforeEach
    void company() {
        User asha = new User();
        asha.setId("asha");
        asha.setName("Asha");
        SalaryStructure pay = new SalaryStructure();
        pay.setBasicSalary(21000);
        pay.setHra(9000);
        run.setId("nov");
        run.setYear(2026);
        run.setMonth(11);
        run.setStatus(PayrollStatus.DRAFT);
        when(users.findAll()).thenReturn(List.of(asha));
        when(salaries.findAllActiveByEmployeeId(any(), any())).thenReturn(List.of(pay));
        when(salaries.findActiveByEmployeeId(any(), any())).thenReturn(Optional.of(pay));
        when(payrolls.findById("nov")).thenReturn(Optional.of(run));
        when(payrolls.save(any())).thenAnswer(i -> i.getArgument(0));
        when(attendance.findDaysByUserAndDateBetween(any(), any(), any())).thenReturn(days);
        when(leaves.findDatesByEmployeeAndStatus(any(), eq(Leave.LeaveStatus.APPROVED))).thenReturn(off);
        when(entries.findByPayrollId("nov")).thenAnswer(i -> new ArrayList<>(saved.values()));
        when(entries.findById(any())).thenAnswer(i -> Optional.ofNullable(saved.get((String) i.getArgument(0))));
        when(entries.save(any())).thenAnswer(i -> keep(i.getArgument(0)));
        when(entries.saveAll(any())).thenAnswer(i -> {
            ((Iterable<PayrollEntry>) i.getArgument(0)).forEach(this::keep);
            return List.of();
        });
        doAnswer(i -> {
            ((Iterable<PayrollEntry>) i.getArgument(0)).forEach(e -> saved.remove(e.getId()));
            return null;
        }).when(entries).deleteAll(any());
    }

    private PayrollEntry keep(PayrollEntry e) {
        saved.put(e.getId(), e);
        return e;
    }

    private Attendance worked(LocalDate day, String status, long overtime) {
        Attendance a = new Attendance();
        a.setDate(day);
        a.setStatus("CHECKED_OUT");
        a.setAttendanceStatus(status);
        a.setOvertimeMinutes(overtime);
        days.add(a);
        return a;
    }

    private void leave(int from, int to, boolean unpaid) {
        Leave l = new Leave();
        l.setStartDate(NOV.atDay(from));
        l.setEndDate(NOV.atDay(to));
        l.setIsUnpaid(unpaid);
        off.add(l);
        // Approving leave writes a row for every day, weekends included
        for (int d = from; d <= to; d++) {
            worked(NOV.atDay(d), "LEAVE", 0).setStatus("LEAVE");
        }
    }

    private PayrollEntryResponse fill() {
        service.generatePayrollEntries("nov");
        List<PayrollEntryResponse> lines = service.getPayrollEntries("nov");
        assertEquals(1, lines.size());
        return lines.get(0);
    }

    @Test
    void countsRealDaysAndCutsOnlyWhatWasAgreed() {
        worked(NOV.atDay(2), "PRESENT", 90);
        worked(NOV.atDay(3), "LATE", 0);
        worked(NOV.atDay(4), "HALF_DAY", 0);
        worked(NOV.atDay(7), "PRESENT", 0); // A Saturday
        worked(NOV.atDay(5), "PRESENT", 600).setAutoClosed(true); // Forgot to check out
        leave(12, 16, true); // Thursday to Monday: three working days
        leave(17, 17, false);

        PayrollEntryResponse e = fill();
        assertEquals(21, e.getWorkingDays());
        assertEquals(3, e.getPresentDays());
        assertEquals(1, e.getHalfDays());
        assertEquals(3, e.getUnpaidLeaves());
        assertEquals(1, e.getPaidLeaves());
        assertEquals(13, e.getMissingDays());
        assertEquals(1.5, e.getOvertimeHours());
        // Basic 21,000 over 21 days is 1,000 a day: three unpaid days and one half day
        assertEquals(3000, e.getDeductions().get("UnpaidLeave"), 0.001);
        assertEquals(500, e.getDeductions().get("HalfDays"), 0.001);
        assertEquals(30000 - 3500, e.getNetSalary(), 0.001);
        assertEquals(e.getNetSalary(), run.getTotalAmount(), 0.001);
    }

    @Test
    void missingDaysAloneNeverCutPay() {
        PayrollEntryResponse e = fill();
        assertEquals(21, e.getMissingDays());
        assertEquals(30000, e.getNetSalary(), 0.001);
    }

    @Test
    void daysStillToComeAreNotMissing() {
        YearMonth next = YearMonth.now(ZoneId.of("Asia/Kolkata")).plusMonths(1);
        run.setYear(next.getYear());
        run.setMonth(next.getMonthValue());
        PayrollEntryResponse e = fill();
        assertEquals(0, e.getMissingDays());
        assertTrue(e.getWorkingDays() > 15);
    }

    @Test
    void fillingTwiceListsPeopleOnceAndReplacesOldLines() {
        PayrollEntry old = new PayrollEntry();
        old.setId("made-by-the-old-version");
        old.setEmployeeId("asha");
        keep(old);
        fill();
        fill();
        assertEquals(1, run.getTotalEmployees());
        assertEquals(30000, run.getTotalAmount(), 0.001);
    }

    @Test
    void editingALineUpdatesTheTotalAndStopsOnceSent() {
        String id = fill().getId();
        UpdatePayrollEntryRequest edit = new UpdatePayrollEntryRequest();
        edit.setBasicSalary(21000);
        edit.setAllowances(Map.of("HRA", 9000.0));
        edit.setWorkingDays(21);
        edit.setUnpaidLeaves(2);
        edit.setMissingDays(19);
        assertEquals(28000, service.updatePayrollEntry(id, edit).getNetSalary(), 0.001);
        assertEquals(28000, run.getTotalAmount(), 0.001);
        edit.setWorkingDays(0);
        assertEquals(30000, service.updatePayrollEntry(id, edit).getNetSalary(), 0.001);

        run.setStatus(PayrollStatus.APPROVED);
        assertThrows(RuntimeException.class, () -> service.updatePayrollEntry(id, edit));
    }

    @Test
    void approvingTellsPeopleAndGivesThemTheirOwnPdf() throws IOException {
        User asha = users.findAll().get(0);
        asha.setEmail("asha@example.com");
        asha.setDepartment(User.Department.BACKEND);
        when(users.findAllById(List.of("asha"))).thenReturn(List.of(asha));
        when(users.findById("asha")).thenReturn(Optional.of(asha));
        List<Payslip> made = new ArrayList<>();
        when(payslips.save(any())).thenAnswer(i -> {
            Payslip p = i.getArgument(0);
            p.setId("6770a1b2c3d4e5f6a7b8c9d0");
            made.add(p);
            return p;
        });
        worked(NOV.atDay(4), "HALF_DAY", 0);
        worked(NOV.atDay(5), "PRESENT", 90);
        leave(16, 17, true);
        fill();
        verifyNoInteractions(notices);
        run.setStatus(PayrollStatus.PENDING_APPROVAL);
        service.approvePayroll("nov", "boss", new com.empowerly.dto.ApprovePayrollRequest());
        verify(notices).payslipsReady(List.of(asha), 11, 2026);

        when(payslips.findById("p")).thenReturn(Optional.of(made.get(0)));
        assertTrue(service.getPayslipPdf("p", "someone-else").isEmpty());
        assertTrue(service.getPayslipPdf("gone", "asha").isEmpty());
        byte[] pdf = service.getPayslipPdf("p", "asha").orElseThrow();
        Files.createDirectories(Path.of("target/letters"));
        Files.write(Path.of("target/letters/payslip.pdf"), pdf);
        String page;
        try (PdfDocument doc = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdf)))) {
            assertEquals(1, doc.getNumberOfPages());
            page = PdfTextExtractor.getTextFromPage(doc.getPage(1)).replaceAll("\\s+", " ");
        }
        for (String part : List.of("November 2026", "₹27,500.00", "Rupees Twenty Seven Thousand Five Hundred only",
                "House rent", "₹9,000.00", "Unpaid leave", "₹2,000.00", "₹500.00", "PAY/2026-11/B8C9D0", "Backend")) {
            assertTrue(page.contains(part), part + " in " + page);
        }
        assertFalse(page.contains("{{"));
    }

    @Test
    void oddAmountsAreStillReadable() {
        run.setStatus(PayrollStatus.APPROVED);
        Payslip p = new Payslip();
        p.setId("x");
        p.setEmployeeId("asha");
        p.setMonth(2);
        p.setYear(2026);
        p.setNetSalary(-1250.505);
        when(payslips.findById("p")).thenReturn(Optional.of(p));
        assertTrue(service.getPayslipPdf("p", "asha").orElseThrow().length > 1000);
    }

    @Test
    void theCalendarFollowsTheCompanysChoices() {
        when(holidays.findAll()).thenReturn(List.of(new Holiday("2026-11-09", "Festival"), new Holiday("2026-11-08", "On a Sunday")));
        assertEquals(20, calendar.workingDays(NOV).size());

        WorkWeek week = new WorkWeek();
        week.setDaysOff(Map.of(DayOfWeek.SUNDAY, WorkWeek.EVERY, DayOfWeek.SATURDAY, List.of(2, 4)));
        when(weeks.findById(WorkWeek.ID)).thenReturn(Optional.of(week));
        List<LocalDate> working = calendar.workingDays(NOV);
        assertEquals(22, working.size());
        assertTrue(working.contains(NOV.atDay(7)) && working.contains(NOV.atDay(21)));
        assertFalse(working.contains(NOV.atDay(14)) || working.contains(NOV.atDay(28)));
    }

    @Test
    void impossibleCalendarsAreRefused() {
        Map<DayOfWeek, List<Integer>> all = new HashMap<>();
        for (DayOfWeek d : DayOfWeek.values()) {
            all.put(d, WorkWeek.EVERY);
        }
        assertThrows(IllegalArgumentException.class, () -> calendar.setDaysOff(all, "hr"));
        assertThrows(IllegalArgumentException.class, () -> calendar.setDaysOff(Map.of(DayOfWeek.MONDAY, List.of(6)), "hr"));
        assertThrows(IllegalArgumentException.class, () -> calendar.addHoliday(NOV.atDay(1), "  ", "hr"));
        verify(weeks, never()).save(any());
        verify(holidays, never()).save(any());
    }
}
