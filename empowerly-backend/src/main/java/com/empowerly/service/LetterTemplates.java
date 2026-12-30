package com.empowerly.service;

import com.empowerly.model.AppointmentLetter;
import com.empowerly.model.OfferLetter;
import com.empowerly.model.Payslip;
import com.empowerly.model.User;
import com.itextpdf.html2pdf.ConverterProperties;
import com.itextpdf.html2pdf.HtmlConverter;
import com.itextpdf.html2pdf.resolver.font.DefaultFontProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Turns a saved letter into a PDF, using the pages in resources/letters. The same record always gives the same
 * letter, so nothing has to be kept on disk. Everything a person typed is escaped.
 */
@Component
public class LetterTemplates {

    private static final Pattern SLOT = Pattern.compile("\\{\\{(\\w+)}}");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private static final Map<String, List<String>> DUTIES = Map.of(
            "FINANCE", List.of("Keep accurate and timely financial records",
                    "Prepare budgets, forecasts and financial reports",
                    "Process payments and reconcile accounts",
                    "Support audits and compliance with tax and statutory rules",
                    "Protect the company’s financial information"),
            "HR", List.of("Support hiring and help new colleagues settle in",
                    "Keep employee records accurate and up to date",
                    "Answer questions about leave, pay and company policy",
                    "Support performance reviews and employee development",
                    "Handle personal information with care and discretion"),
            "BACKEND", List.of("Design, build, test and maintain reliable server-side software",
                    "Write clean, secure and maintainable code",
                    "Take part in code reviews and technical planning",
                    "Protect data integrity and system security",
                    "Work with other teams to deliver good products"),
            "FRONTEND", List.of("Design, build, test and maintain clear and reliable user interfaces",
                    "Write clean, accessible and maintainable code",
                    "Take part in code reviews and technical planning",
                    "Keep pages fast and secure on every device",
                    "Work with other teams to deliver good products"),
            "DEVOPS", List.of("Build and maintain the systems that run and release our software",
                    "Automate builds, tests and deployments",
                    "Watch over performance, availability and cost",
                    "Protect systems and data, and plan for recovery",
                    "Work with other teams to resolve incidents"));
    private static final List<String> ANY_DUTIES = List.of("Carry out the work of your role to a high standard",
            "Work with colleagues across teams", "Follow company policies and good practice",
            "Protect the company’s information", "Help improve how the team works");

    /** Names for the lines of a payslip, in the order they are shown. */
    private static final List<Map.Entry<String, String>> LINES = List.of(Map.entry("HRA", "House rent"),
            Map.entry("DA", "Dearness"), Map.entry("Travel", "Travel"), Map.entry("Medical", "Medical"),
            Map.entry("Other", "Other"), Map.entry("Tax", "Tax"), Map.entry("PF", "Provident fund"),
            Map.entry("UnpaidLeave", "Unpaid leave"), Map.entry("HalfDays", "Half days"),
            Map.entry("Penalties", "Penalties"));

    private final String offerPage = read("letters/offer.html");
    private final String appointmentPage = read("letters/appointment.html");
    private final String payslipPage = read("letters/payslip.html");
    private final String reportPage = read("letters/report.html");
    private final String style = read("letters/style.css");
    private final String offerBand = picture("letters/offer.png");
    private final String appointmentBand = picture("letters/appointment.png");
    private final String payslipBand = picture("letters/payslip.png");
    private final String signature = picture("static/images/signature.png");
    private final String signatureOwner;

    /** @param signatureOwner first name of the person whose signature the picture is */
    public LetterTemplates(@Value("${letters.signature.owner}") String signatureOwner) {
        this.signatureOwner = signatureOwner;
    }

    public byte[] offer(OfferLetter l, User signer) {
        Map<String, String> slots = shared("EMP", l.getId(), l.getGeneratedAt(), l.getEmployeeName(), l.getEmail(),
                l.getPosition(), l.getDepartment(), l.getJoiningDate(), l.getSalary(), l.getGeneratedBy(), signer);
        slots.put("band", offerBand);
        slots.put("tint", "#ffe9d6");
        slots.put("deadline", deadline(l.getJoiningDate(), l.getGeneratedAt().toLocalDate()));
        return pdf(offerPage, slots);
    }

    public byte[] appointment(AppointmentLetter l, User signer) {
        Map<String, String> slots = shared("APT", l.getId(), l.getGeneratedAt(), l.getEmployeeName(), l.getEmail(),
                l.getPosition(), l.getDepartment(), l.getJoiningDate(), l.getSalary(), l.getGeneratedBy(), signer);
        slots.put("band", appointmentBand);
        slots.put("tint", "#dff0ff");
        slots.put("location", text(l.getWorkLocation()));
        slots.put("manager", text(l.getReportingTo()));
        return pdf(appointmentPage, slots);
    }

    public byte[] payslip(Payslip p, User person) {
        String month = EmailTemplates.monthName(p.getMonth()) + " " + p.getYear();
        double taken = p.getDeductions() == null ? 0 : p.getDeductions().values().stream().mapToDouble(v -> v).sum();
        LocalDateTime made = p.getGeneratedAt() == null ? LocalDate.of(p.getYear(), p.getMonth(), 1).atStartOfDay()
                : p.getGeneratedAt();
        Map<String, String> slots = new HashMap<>();
        slots.put("band", payslipBand);
        slots.put("tint", "#fff3c4");
        slots.put("reference", String.format("PAY/%d-%02d/%s", p.getYear(), p.getMonth(), reference(p.getId())));
        slots.put("date", DAY.format(made));
        slots.put("month", month);
        slots.put("name", text(p.getEmployeeName()));
        slots.put("email", person == null ? "" : text(person.getEmail()));
        slots.put("department", person == null || person.getDepartment() == null ? "" : department(person.getDepartment()));
        slots.put("net", money(p.getNetSalary()));
        slots.put("netWords", moneyInWords(p.getNetSalary()));
        slots.put("earned", line("Basic", "₹" + money(p.getBasicSalary())) + lines(p.getAllowances()));
        slots.put("gross", money(p.getGrossSalary()));
        slots.put("taken", lines(p.getDeductions()));
        slots.put("takenTotal", money(taken));
        slots.put("days", line("Working days in the month", p.getWorkingDays()) + line("Present", p.getPresentDays())
                + line("Half days", p.getHalfDays()) + line("Paid leave", p.getPaidLeaves())
                + line("Unpaid leave", p.getUnpaidLeaves())
                + (p.getOvertimeHours() > 0 ? line("Overtime hours, not paid extra", p.getOvertimeHours()) : ""));
        return pdf(payslipPage, slots);
    }

    public byte[] report(ReportService.Report r, LocalDate made) {
        DayCount all = r.total().days();
        Map<String, String> slots = new HashMap<>();
        slots.put("title", ReportService.title(r));
        slots.put("date", DAY.format(made));
        slots.put("payNote", text(ReportService.payNote(r)));
        slots.put("daysNote", ReportService.DAYS_NOTE);
        slots.put("boxes", box("People", r.total().people())
                + box("Attendance", all.attendance() == null ? "–" : all.attendance() + "%")
                + box("Days of leave", all.paidLeave() + all.unpaidLeave()) + box("Days with no record", all.missing())
                + box("Overtime hours", all.overtimeHours())
                + box("Net pay", r.total().pay() == null ? "–" : "₹" + rupees(Math.round(r.total().pay().net()))));
        slots.put("heads", List.of("Working days", "Present", "Half days", "Late", "Paid leave", "Unpaid leave",
                "No record", "Hours", "Overtime", "Gross pay", "Deductions", "Net pay").stream()
                .map(h -> "<th>" + h + "</th>").collect(Collectors.joining()));
        slots.put("departments", r.departments().stream()
                .map(g -> row("", ReportService.department(g.department()), g.people(), g.days(), g.pay()))
                .collect(Collectors.joining()) + row(" class=\"sum\"", "Total", r.total().people(), all, r.total().pay()));
        slots.put("people", r.people().stream()
                .map(l -> row("", l.name(), ReportService.department(l.department()), l.days(), l.pay()))
                .collect(Collectors.joining()) + row(" class=\"sum\"", "Total", "", all, r.total().pay()));
        return pdf(reportPage, slots);
    }

    private static String box(String label, Object value) {
        return "<td>" + label + "<br><strong>" + value + "</strong></td>";
    }

    private static String row(String kind, String first, Object second, DayCount d, ReportService.Pay p) {
        List<Object> cells = new ArrayList<>(d == null ? java.util.Collections.nCopies(9, "–")
                : List.of(d.working(), d.present(), d.halfDays(), d.late(), d.paidLeave(), d.unpaidLeave(), d.missing(),
                        d.hours(), d.overtimeHours()));
        cells.addAll(p == null ? List.of("–", "–", "–") : List.of(money(p.gross()), money(p.deductions()), money(p.net())));
        return "<tr" + kind + "><td class=\"l\">" + text(first) + "</td><td class=\"l\">" + second + "</td>"
                + cells.stream().map(c -> "<td>" + c + "</td>").collect(Collectors.joining()) + "</tr>";
    }

    static String department(User.Department d) {
        return switch (d.name()) {
            case "HR" -> "HR";
            case "DEVOPS" -> "DevOps";
            default -> d.name().charAt(0) + d.name().substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
        };
    }

    private static String lines(Map<String, Double> amounts) {
        if (amounts == null) {
            return "";
        }
        List<String> order = new ArrayList<>(LINES.stream().map(Map.Entry::getKey).toList());
        amounts.keySet().stream().filter(k -> !order.contains(k)).sorted().forEach(order::add);
        Map<String, String> names = LINES.stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return order.stream().filter(k -> amounts.get(k) != null && amounts.get(k) != 0)
                .map(k -> line(names.getOrDefault(k, text(k)), "₹" + money(amounts.get(k)))).collect(Collectors.joining());
    }

    private static String line(String label, Object value) {
        return "<tr><td>" + label + "</td><td class=\"n\">" + value + "</td></tr>";
    }

    /** With paise: 64,793.33. */
    static String money(double amount) {
        long paise = Math.round(Math.abs(amount) * 100);
        return (amount < 0 && paise > 0 ? "-" : "") + rupees(paise / 100) + String.format(".%02d", paise % 100);
    }

    static String moneyInWords(double amount) {
        long paise = Math.round(Math.abs(amount) * 100);
        return (amount < 0 && paise > 0 ? "Minus rupees " : "Rupees ") + inWords(paise / 100)
                + (paise % 100 == 0 ? "" : " and " + inWords(paise % 100) + " Paise") + " only";
    }

    private Map<String, String> shared(String prefix, String id, LocalDateTime made, String name, String email,
            String position, String department, LocalDate joining, Double salary, String signerName, User signer) {
        long pay = salary == null ? 0 : Math.round(salary);
        Map<String, String> slots = new HashMap<>();
        slots.put("reference", prefix + "/" + made.getYear() + "/" + reference(id));
        slots.put("date", DAY.format(made));
        slots.put("name", text(name));
        slots.put("email", text(email));
        slots.put("position", text(position));
        slots.put("department", text(department));
        slots.put("joining", DAY.format(joining));
        slots.put("salary", rupees(pay));
        slots.put("salaryWords", inWords(pay));
        slots.put("duties", DUTIES.getOrDefault(department == null ? "" : department.trim().toUpperCase(Locale.ROOT), ANY_DUTIES)
                .stream().map(d -> "<li>" + d + "</li>").collect(Collectors.joining()));
        slots.put("signer", text(signerName));
        slots.put("signerTitle", signer != null && signer.getRole() == User.Role.ADMIN ? "Administration" : "Human Resources");
        // Never put one person's signature above another person's name: others get an empty line to sign by hand
        String first = signerName == null ? "" : signerName.trim().split("\\s+")[0];
        slots.put("signature", !first.isEmpty() && first.equalsIgnoreCase(signatureOwner)
                ? "<img src=\"" + signature + "\" alt=\"Signature\">" : "");
        slots.put("contact", signer == null || signer.getEmail() == null ? ""
                : "Questions? Write to " + text(signer.getEmail()) + ". ");
        return slots;
    }

    private static String reference(String id) {
        return (id == null ? "" : id.substring(Math.max(0, id.length() - 6))).toUpperCase(Locale.ROOT);
    }

    /** A week before joining, but always leaves a few days to answer when joining is soon. */
    static String deadline(LocalDate joining, LocalDate made) {
        LocalDate day = joining.minusDays(7);
        if (day.isBefore(made.plusDays(3))) {
            day = made.plusDays(3).isBefore(joining) ? made.plusDays(3) : joining;
        }
        return day.isAfter(made) ? "on or before <strong>" + DAY.format(day) + "</strong>" : "as soon as you can";
    }

    /** Indian grouping: 12,00,000. */
    static String rupees(long n) {
        String digits = String.valueOf(n);
        if (digits.length() <= 3) {
            return digits;
        }
        int cut = digits.length() - 3;
        return digits.substring(0, cut).replaceAll("(?<=\\d)(?=(\\d\\d)+$)", ",") + "," + digits.substring(cut);
    }

    static String inWords(long n) {
        String[] small = { "Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten",
                "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen" };
        String[] tens = { "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety" };
        if (n < 20) {
            return small[(int) n];
        }
        if (n < 100) {
            return tens[(int) n / 10] + (n % 10 == 0 ? "" : " " + small[(int) n % 10]);
        }
        long size = n < 1_000 ? 100 : n < 1_00_000 ? 1_000 : n < 1_00_00_000 ? 1_00_000 : 1_00_00_000;
        String unit = size == 100 ? " Hundred" : size == 1_000 ? " Thousand" : size == 1_00_000 ? " Lakh" : " Crore";
        return inWords(n / size) + unit + (n % size == 0 ? "" : " " + inWords(n % size));
    }

    private byte[] pdf(String page, Map<String, String> slots) {
        slots.put("style", fill(style, slots));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConverterProperties how = new ConverterProperties();
        how.setFontProvider(new DefaultFontProvider(false, true, false)); // the bundled Noto fonts, which have ₹
        HtmlConverter.convertToPdf(fill(page, slots), out, how);
        return out.toByteArray();
    }

    private static String text(String typed) {
        return typed == null ? "" : HtmlUtils.htmlEscape(typed, "UTF-8");
    }

    // One pass, so a slot name typed by a person is never filled in
    private static String fill(String page, Map<String, String> slots) {
        return SLOT.matcher(page)
                .replaceAll(slot -> Matcher.quoteReplacement(slots.getOrDefault(slot.group(1), "")));
    }

    private static String read(String file) {
        return new String(bytes(file), StandardCharsets.UTF_8);
    }

    private static String picture(String file) {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes(file));
    }

    private static byte[] bytes(String file) {
        try {
            return new ClassPathResource(file).getContentAsByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
