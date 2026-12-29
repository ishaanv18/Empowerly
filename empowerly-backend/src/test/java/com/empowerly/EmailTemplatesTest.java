package com.empowerly;

import com.empowerly.model.ContactMessage;
import com.empowerly.model.Leave;
import com.empowerly.model.User;
import com.empowerly.service.EmailTemplates;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** The emails carry the right details, and nothing a person typed can change their layout. */
class EmailTemplatesTest {

    private final EmailTemplates templates = new EmailTemplates("https://site.example/email", "https://site.example", 5);

    private static void save(String file, String page) throws IOException {
        Files.createDirectories(Path.of("target/emails"));
        Files.writeString(Path.of("target/emails", file), page); // to look at in a browser
    }

    @Test
    void codeEmail() throws IOException {
        String page = templates.code("Asha Rao", "407182");
        save("code.html", page);
        assertTrue(page.contains("Asha, your lights are on"));
        assertTrue(page.contains(">407182</strong>"));
        String windows = page.replaceAll("(?s).*?class=\"pane\"[^>]*>(\\d)<|(?s).+", "$1");
        assertEquals("407182", windows);
        assertTrue(page.contains("https://site.example/email/building.gif"));
        assertFalse(page.contains("{{"));
    }

    @Test
    void resetEmail() throws IOException {
        String page = templates.reset("Asha Rao", "530964");
        save("reset.html", page);
        assertTrue(page.contains("Asha, choose a new password"));
        assertTrue(page.contains(">530964</strong>"));
        assertTrue(page.contains("It works for 10 minutes"));
        assertFalse(page.contains("{{"));
    }

    @Test
    void contactEmail() throws IOException {
        ContactMessage m = new ContactMessage();
        m.setName("Mei <b>Lin</b>");
        m.setEmail("mei@example.com");
        m.setSubject("Costs & <script>");
        m.setMessage("Hello\nHow much is {{art}}?\r\n<a href='https://evil.example'>Click</a>");
        m.setSubmittedAt(LocalDateTime.of(2026, 12, 28, 21, 40));
        String page = templates.contact(m);
        save("contact.html", page);
        assertTrue(page.contains("Mei &lt;b&gt;Lin&lt;/b&gt;"));
        assertTrue(page.contains("Hello<br>How much is {{art}}?<br>&lt;a href="));
        assertFalse(page.contains("<script"));
        assertFalse(page.contains("<a href='https://evil"));
        assertTrue(page.contains("mailto:mei%40example.com?subject=Re%3A%20Costs%20%26%20%3Cscript%3E"));
        assertTrue(page.contains("28 December 2026, 9:40 PM"));
    }

    @Test
    void payslipEmail() throws IOException {
        String page = templates.payslip("Asha Rao", 12, 2026);
        save("payslip.html", page);
        assertTrue(page.contains("Asha, your payslip is ready"));
        assertTrue(page.contains("December 2026"));
        assertTrue(page.contains("href=\"https://site.example/app/payslips\""));
        assertEquals("DEC", page.replaceAll("(?s).*?class=\"pane\"[^>]*>(\\w)<|(?s).+", "$1"));
        assertFalse(page.contains("{{") || page.contains("₹"));
    }

    private static Leave leave(Leave.LeaveStatus status, String remark) {
        User asha = new User();
        asha.setName("Asha Rao");
        User hr = new User();
        hr.setName("Kabir <i>Mehta</i>");
        Leave l = new Leave();
        l.setEmployee(asha);
        l.setApprovedBy(hr);
        l.setStatus(status);
        l.setStartDate(LocalDate.of(2027, 1, 11));
        l.setEndDate(LocalDate.of(2027, 1, 13));
        l.calculateDuration();
        l.setHrRemarks(remark);
        return l;
    }

    @Test
    void leaveEmails() throws IOException {
        String yes = templates.leave(leave(Leave.LeaveStatus.APPROVED, "  "));
        save("leave-yes.html", yes);
        assertTrue(yes.contains("Asha, your leave is approved"));
        assertTrue(yes.contains("11 January 2027 to 13 January 2027"));
        assertTrue(yes.contains("3 days"));
        assertTrue(yes.contains("href=\"https://site.example/app/leave\""));
        assertFalse(yes.contains("{{") || yes.contains("<i>Mehta"));

        Leave refused = leave(Leave.LeaveStatus.REJECTED, "Release week.\nTry the <a href='x'>18th</a>? {{art}}");
        refused.setIsUnpaid(true);
        String no = templates.leave(refused);
        save("leave-no.html", no);
        assertTrue(no.contains("Asha, your leave was declined"));
        assertTrue(no.contains("Casual leave, unpaid"));
        assertTrue(no.contains("Release week.<br>Try the &lt;a href"));
        assertTrue(no.contains("{{art}}"));
    }

    @Test
    void namesCannotAddMarkup() {
        String page = templates.code("<a/href=//evil.example>Hi</a>", "123456");
        assertFalse(page.contains("<a/href"));
        assertTrue(templates.code(null, "123456").contains("Hello, your lights are on"));
    }
}
