package com.empowerly.service;

import com.empowerly.model.ContactMessage;
import com.empowerly.model.Leave;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Month;
import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills the email pages in resources/email. The pictures come from the website, so it must be deployed too.
 * Everything a person typed is escaped, so nobody can put their own links or layout in our emails.
 */
@Component
public class EmailTemplates {

    private static final Pattern SLOT = Pattern.compile("\\{\\{(\\w+)}}");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMMM yyyy, h:mm a", Locale.ENGLISH);

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final String FONT = "'Instrument Sans','Segoe UI',Helvetica,Arial,sans-serif";
    private static final String REMARK = "<tr><td class=\"pad\" style=\"padding:14px 36px 8px;\"><div style=\"background:#f3f1ea;"
            + "border-radius:5px;padding:20px 22px;font:400 16px/26px " + FONT
            + ";color:#14163a;word-break:break-word;\">REMARK</div></td></tr>";

    private final String codePage = read("code.html");
    private final String resetPage = read("reset.html");
    private final String contactPage = read("contact.html");
    private final String payslipPage = read("payslip.html");
    private final String leavePage = read("leave.html");
    private final String art;
    private final String site;
    private final int minutes;

    public EmailTemplates(@Value("${email.art.url}") String art, @Value("${site.url}") String site,
            @Value("${otp.expiry.minutes}") int minutes) {
        this.art = art;
        this.site = site;
        this.minutes = minutes;
    }

    public String code(String fullName, String code) {
        return codeEmail(codePage, "You received this because this address was used to sign up.", fullName, code,
                minutes);
    }

    public String reset(String fullName, String code) {
        return codeEmail(resetPage, "You received this because a password reset was asked for with this address.",
                fullName, code, (int) PasswordResetService.CODE_LIFE.toMinutes());
    }

    private String codeEmail(String page, String footer, String fullName, String code, int life) {
        Map<String, String> slots = shared(footer);
        slots.put("name", text(firstName(fullName)));
        slots.put("code", text(code));
        slots.put("minutes", String.valueOf(life));
        for (int i = 0; i < code.length(); i++) {
            slots.put("d" + (i + 1), text(code.substring(i, i + 1)));
        }
        return fill(page, slots);
    }

    public String contact(ContactMessage message) {
        Map<String, String> slots = shared("Sent by the contact form on the Empowerly website.");
        slots.put("name", text(message.getName()));
        slots.put("email", text(message.getEmail()));
        slots.put("emailLink", link(message.getEmail()));
        slots.put("subject", text(message.getSubject()));
        slots.put("replySubject", link("Re: " + (message.getSubject() == null ? "" : message.getSubject())));
        slots.put("message", text(message.getMessage()).replaceAll("\\R", "<br>"));
        slots.put("sent", message.getSubmittedAt() == null ? "" : WHEN.format(message.getSubmittedAt()));
        return fill(contactPage, slots);
    }

    /** The amounts are left out: email is easy to forward or see over a shoulder. */
    public String payslip(String fullName, int month, int year) {
        Map<String, String> slots = shared("You received this because your company pays you through Empowerly.");
        String name = monthName(month);
        slots.put("name", text(firstName(fullName)));
        slots.put("month", name + " " + year);
        for (int i = 0; i < 3; i++) {
            slots.put("d" + (i + 1), name.substring(i, i + 1).toUpperCase(Locale.ENGLISH));
        }
        slots.put("link", site + "/app/payslips");
        slots.put("button", "See your payslip");
        return fill(payslipPage, slots);
    }

    public String leave(Leave leave) {
        boolean yes = leave.getStatus() == Leave.LeaveStatus.APPROVED;
        Map<String, String> slots = shared("You received this because you asked for leave in Empowerly.");
        String type = switch (leave.getLeaveType()) {
            case CASUAL_LEAVE -> "Casual leave";
            case SICK_LEAVE -> "Sick leave";
            case PAID_LEAVE -> "Paid leave";
        } + (Boolean.TRUE.equals(leave.getIsUnpaid()) ? ", unpaid" : "");
        String dates = leave.getStartDate().equals(leave.getEndDate()) ? DAY.format(leave.getStartDate())
                : DAY.format(leave.getStartDate()) + " to " + DAY.format(leave.getEndDate());
        slots.put("title", yes ? "Your leave is approved" : "Your leave was declined");
        slots.put("headline", yes ? "your leave is approved" : "your leave was declined");
        slots.put("name", text(firstName(leave.getEmployee().getName())));
        slots.put("type", type);
        slots.put("dates", dates);
        slots.put("rows", row("Type", type) + row("Dates", dates) + row("Length", leave.getNumberOfDays() == 1 ? "1 day"
                : leave.getNumberOfDays() + " days") + (leave.getApprovedBy() == null ? ""
                        : row("Answered by", text(leave.getApprovedBy().getName()))));
        String remark = leave.getHrRemarks() == null ? "" : leave.getHrRemarks().trim();
        slots.put("remark", remark.isEmpty() ? "" : REMARK.replace("REMARK", text(remark).replaceAll("\\R", "<br>")));
        slots.put("link", site + "/app/leave");
        slots.put("button", "Open your leave page");
        return fill(leavePage, slots);
    }

    static String monthName(int month) {
        return Month.of(month).getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }

    private static String row(String label, String safe) {
        return "<tr><td valign=\"top\" width=\"96\" style=\"padding:7px 12px 7px 0;font:400 14px/22px " + FONT
                + ";color:#575a7d;\">" + label + "</td><td valign=\"top\" style=\"padding:7px 0;font:600 15px/22px " + FONT
                + ";color:#14163a;word-break:break-word;\">" + safe + "</td></tr>";
    }

    private Map<String, String> shared(String footer) {
        Map<String, String> slots = new HashMap<>();
        slots.put("art", art);
        slots.put("year", String.valueOf(Year.now().getValue()));
        slots.put("footer", footer);
        return slots;
    }

    private static String firstName(String fullName) {
        String first = fullName == null ? "" : fullName.trim().split("\\s+")[0];
        return first.isEmpty() || first.length() > 30 ? "Hello" : first;
    }

    private static String text(String typed) {
        return typed == null ? "" : HtmlUtils.htmlEscape(typed, "UTF-8");
    }

    private static String link(String typed) {
        return typed == null ? "" : UriUtils.encode(typed, StandardCharsets.UTF_8);
    }

    // One pass, so a slot name typed by a person is never filled in
    private static String fill(String page, Map<String, String> slots) {
        return SLOT.matcher(page)
                .replaceAll(slot -> Matcher.quoteReplacement(slots.getOrDefault(slot.group(1), "")));
    }

    private static String read(String file) {
        try {
            return new ClassPathResource("email/" + file).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
