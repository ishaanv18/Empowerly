package com.empowerly.service;

import com.empowerly.model.*;
import com.empowerly.repository.*;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** November 2026 has 21 weekdays. */
class ReportTest {

    private static final YearMonth NOV = YearMonth.of(2026, 11);

    private final UserRepository users = mock(UserRepository.class);
    private final AttendanceRepository attendance = mock(AttendanceRepository.class);
    private final LeaveRepository leaves = mock(LeaveRepository.class);
    private final PayrollRepository payrolls = mock(PayrollRepository.class);
    private final PayrollEntryRepository entries = mock(PayrollEntryRepository.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final ReportService reports = new ReportService(users, attendance, leaves, payrolls, entries,
            new WorkCalendarService(mock(WorkWeekRepository.class), mock(HolidayRepository.class), audit),
            new LetterTemplates("Ishaan"), audit);

    private final User asha = person("asha", "Asha Rao", User.Department.BACKEND);
    private final User ben = person("ben", "=Ben & <b>Co</b>", User.Department.BACKEND);
    private final User hana = person("hana", "Hana", User.Department.HR);
    private final Payroll run = new Payroll();

    private static User person(String id, String name, User.Department department) {
        User u = new User();
        u.setId(id);
        u.setName(name);
        u.setDepartment(department);
        u.setVerified(true);
        u.setCreatedAt(LocalDateTime.of(2026, 1, 1, 9, 0));
        return u;
    }

    private static Attendance worked(User who, int day, String status, double hours, long overtime) {
        Attendance a = new Attendance();
        a.setUser(who);
        a.setDate(NOV.atDay(day));
        a.setStatus("CHECKED_OUT");
        a.setAttendanceStatus(status);
        a.setTotalWorkHours(hours);
        a.setOvertimeMinutes(overtime);
        return a;
    }

    private static Leave leave(User who, LocalDate from, LocalDate to, boolean unpaid) {
        Leave l = new Leave();
        l.setEmployee(who);
        l.setStartDate(from);
        l.setEndDate(to);
        l.setIsUnpaid(unpaid);
        return l;
    }

    private static PayrollEntry paid(String id, String name, double gross, double net) {
        PayrollEntry e = new PayrollEntry();
        e.setEmployeeId(id);
        e.setEmployeeName(name);
        e.setGrossSalary(gross);
        e.setNetSalary(net);
        return e;
    }

    @BeforeEach
    void company() {
        User unverified = person("u", "Unverified", User.Department.HR);
        unverified.setVerified(false);
        User later = person("l", "Joined in December", User.Department.HR);
        later.setCreatedAt(LocalDateTime.of(2026, 12, 1, 9, 0));
        when(users.findAll()).thenReturn(List.of(hana, ben, asha, unverified, later));
        Attendance forgot = worked(asha, 5, "PRESENT", 14, 360);
        forgot.setAutoClosed(true);
        Attendance onLeave = worked(asha, 12, "LEAVE", 0, 0);
        onLeave.setStatus("LEAVE");
        when(attendance.findByDateBetween(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 12, 1))).thenReturn(List.of(
                worked(asha, 2, "PRESENT", 9.5, 90), worked(asha, 3, "LATE", 8, 0), worked(asha, 4, "HALF_DAY", 3, 0),
                worked(asha, 7, "PRESENT", 2, 0), forgot, onLeave, worked(null, 2, "PRESENT", 8, 0),
                worked(ben, 2, "PRESENT", 8, 0)));
        when(leaves.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(List.of(Leave.LeaveStatus.APPROVED),
                NOV.atDay(30), NOV.atDay(1))).thenReturn(List.of(
                        leave(asha, NOV.atDay(12), NOV.atDay(16), false),
                        leave(ben, NOV.atDay(30), LocalDate.of(2026, 12, 4), true)));
        run.setId("nov");
        run.setStatus(PayrollStatus.APPROVED);
        when(payrolls.findByMonthAndYear(11, 2026)).thenReturn(Optional.of(run));
        when(entries.findByPayrollId("nov")).thenReturn(List.of(paid("asha", "Asha Rao", 100000, 90000),
                paid("ben", "Ben", 50000.5, 45000.25), paid("gone", "Left Last Week", 20000, 18000)));
    }

    private ReportService.Line line(ReportService.Report r, String id) {
        return r.people().stream().filter(l -> l.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void countsEveryonesMonthAndMatchesThePayrollTotal() {
        ReportService.Report r = reports.month(2026, 11);
        assertEquals(List.of("ben", "asha", "hana", "gone"), r.people().stream().map(ReportService.Line::id).toList());
        // Saturday the 7th adds hours but no day. The day closed by the system counts, but its hours don't
        assertEquals(new DayCount(21, 3, 1, 1, 3, 0, 14, 22.5, 1.5), line(r, "asha").days());
        assertEquals(19, line(r, "asha").days().attendance()); // 3.5 of 18
        assertEquals(new DayCount(21, 1, 0, 0, 0, 1, 19, 8, 0), line(r, "ben").days());
        assertEquals(0, line(r, "hana").days().attendance());
        assertNull(line(r, "hana").pay());
        assertNull(line(r, "gone").days());
        assertEquals(10000, line(r, "asha").pay().deductions());

        assertEquals(153000.25, r.total().pay().net(), 0.001);
        assertEquals(4, r.total().people());
        assertEquals(14 + 19 + 21, r.total().days().missing());
        assertEquals(Arrays.asList(User.Department.BACKEND, User.Department.HR, null),
                r.departments().stream().map(ReportService.Group::department).toList());
        assertEquals(135000.25, r.departments().get(0).pay().net(), 0.001);
        assertNull(r.departments().get(1).pay());
        assertEquals(PayrollStatus.APPROVED, r.payroll());
        assertTrue(r.finished());
    }

    @Test
    void theCurrentMonthCountsNoFutureDaysAndNeedsNoPayroll() {
        YearMonth now = YearMonth.now(ZoneId.of("Asia/Kolkata"));
        ReportService.Report r = reports.month(now.getYear(), now.getMonthValue());
        assertFalse(r.finished() && r.people().isEmpty());
        assertNull(r.payroll());
        assertNull(r.total().pay());
        assertTrue(line(r, "asha").days().missing() < LocalDate.now(ZoneId.of("Asia/Kolkata")).getDayOfMonth());
        assertTrue(ReportService.payNote(r).startsWith("No payroll"));
    }

    @Test
    void monthsThatDontExistOrHaventStartedAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> reports.month(2026, 13));
        assertThrows(IllegalArgumentException.class, () -> reports.month(1, 1));
        YearMonth next = YearMonth.now(ZoneId.of("Asia/Kolkata")).plusMonths(1);
        assertThrows(IllegalArgumentException.class, () -> reports.excel(next.getYear(), next.getMonthValue(), "hr"));
        verifyNoInteractions(audit);
    }

    @Test
    void excelHoldsRealNumbersAndKeepsNamesAsText() throws Exception {
        byte[] file = reports.excel(2026, 11, "hr");
        Files.write(Path.of("target", "report.xlsx"), file);
        Map<String, String> parts = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                byte[] part = zip.readAllBytes();
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(part));
                parts.put(e.getName(), new String(part, StandardCharsets.UTF_8));
            }
        }
        String people = parts.get("xl/worksheets/sheet1.xml");
        assertTrue(people.contains("<c r=\"A2\" s=\"0\" t=\"inlineStr\"><is><t xml:space=\"preserve\">=Ben &amp; &lt;b&gt;Co&lt;/b&gt;</t>"));
        assertFalse(people.contains("<f>"));
        assertTrue(people.contains("<c r=\"N6\" s=\"3\"><v>153000.25</v></c>"), people);
        assertTrue(parts.get("xl/worksheets/sheet3.xml").contains("From the approved payroll."));
        verify(audit).logAction(eq("hr"), eq("REPORT_DOWNLOAD"), eq("REPORT"), any(), contains("Excel"), any(), any(), any());
    }

    @Test
    void pdfShowsEveryoneAndRepeatsTheHeadingOnLongReports() throws Exception {
        List<User> many = new ArrayList<>(List.of(asha, ben, hana));
        for (int i = 0; i < 60; i++) {
            many.add(person("p" + i, "Person " + i, User.Department.DEVOPS));
        }
        when(users.findAll()).thenReturn(many);
        run.setStatus(PayrollStatus.DRAFT);
        byte[] file = reports.pdf(2026, 11, "hr");
        Files.write(Path.of("target", "report.pdf"), file);
        StringBuilder text = new StringBuilder();
        try (PdfDocument pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(file)))) {
            assertTrue(pdf.getNumberOfPages() > 2);
            for (int i = 1; i <= pdf.getNumberOfPages(); i++) {
                String page = PdfTextExtractor.getTextFromPage(pdf.getPage(i));
                assertTrue(page.contains("Net pay"), "page " + i);
                text.append(page);
            }
        }
        for (String part : List.of("November 2026", "=Ben & <b>Co</b>", "Person 59", "DevOps", "Account removed",
                "1,53,000.25", "isn't approved yet")) {
            assertTrue(text.toString().contains(part), part);
        }
        verify(audit).logAction(eq("hr"), eq("REPORT_DOWNLOAD"), eq("REPORT"), any(), contains("PDF"), any(), any(), any());
    }
}
